package it.posta.app

import android.text.InputType
import android.view.View
import org.json.*

/** The connected calendars, and how to connect more. */
internal class Calendars(
    private val s: Screen,
    private var sources: List<JSONObject>,
    private val changedAll: (List<JSONObject>) -> Unit,
) {
    private val v = s.v
    private val f = Sheet(s, s.tr("Calendari"), whole = true)

    init {
        if (sources.isEmpty()) chosen() else list()
        f.openUp()
    }

    private fun putIn(l: List<JSONObject>) {
        sources = l
        changedAll(l)
    }

    private fun perform(method: String, route: String, body: JSONObject? = null) =
        s.perform({ JSONArray(Api.text(s, method, route, body, 90_000)).subjects() }) {
            putIn(it)
            if (it.isEmpty()) f.shut() else list()
        }

    private fun list() {
        f.emptyOut()
        f.heading(s.tr("Calendari"))
        f.beforeClosing = { false }
        for (x in sources) {
            val id = Api.escape(x.getString("id"))
            val kind = x.optString("kind")
            val user = x.optString("user")
            val label = x.optString("name")
            val place =
                (if (kind == "google") user else x.optString("host") + if (user.isEmpty()) "" else " · $user") +
                    if (kind == "ics") " · " + s.tr("sola lettura") else ""
            val c =
                v.tab(
                    v.row(
                        v.stack(
                                0,
                                v.caption(label, 17, true, rows = 1),
                                v.caption(place, 13, hue = v.col.muted, rows = 1),
                            )
                            .apply { layoutParams = spot(0, bulk = 1f) },
                        v.glyph(R.drawable.i_refresh, s.tr("Cerca calendari nuovi"), inner = 18) {
                            perform("POST", "/api/calendar-sources/$id/refresh")
                        },
                        v.glyph(R.drawable.i_delete, s.tr("Scollega"), inner = 18) {
                            s.ask(
                                s.tr("Scollega"),
                                s.tr("Scollegare {0}? Gli eventi restano dove sono, qui non si vedranno più.", label),
                                s.tr("Scollega"),
                                true,
                            ) {
                                perform("DELETE", "/api/calendar-sources/$id")
                            }
                        },
                    )
                )
            val l = x.optJSONArray("calendars").subjects().map(::Agenda)
            if (l.isEmpty()) c.addView(v.explain(s.tr("Nessun calendario.")))
            for (a in l) c.addView(
                v.row(
                        View(s).apply {
                            background = v.rounded(a.hue, 99)
                            layoutParams = spot(v.dp(22), v.dp(22))
                            contentDescription = s.tr("Colore di {0}", a.label)
                            setOnClickListener { edit(a) }
                        },
                        v.caption(a.label, 16, rows = 1).apply {
                            layoutParams = spot(0, bulk = 1f, side = v.dp(12))
                            setOnClickListener { edit(a) }
                        },
                    )
                    .apply {
                        if (!a.writable) addView(v.figure(R.drawable.i_padlock, v.col.muted, 14))
                        addView(
                            v.chosen("", a.isSeen) { yes -> save(a, a.label, a.store.optString("color"), yes) }
                                .apply {
                                    contentDescription = s.tr("Mostra {0}", a.label)
                                    layoutParams = spot(v.dp(62))
                                }
                        )
                        minimumHeight = v.dp(48)
                    }
            )
            f.body.addView(c)
        }
        f.body.addView(
            v.explain(s.tr("Gli eventi restano sul loro servizio: Posta li legge al momento.")).apply {
                setPadding(v.dp(8), 0, v.dp(8), 0)
            }
        )
        f.push(v.button(s.tr("Collega un calendario"), glyph = R.drawable.i_plus) { chosen() })
    }

    private fun save(a: Agenda, label: String, hue: String, yes: Boolean) =
        perform(
            "PUT",
            "/api/calendars/" + Api.escape(a.id),
            JSONObject().put("name", label).put("color", hue).put("visible", yes),
        )

    private fun edit(a: Agenda) {
        val g = Sheet(s, a.label)
        var shade = a.store.optString("color")
        val label =
            v.inputField(s.tr("Nome"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply {
                setText(a.label)
                isSingleLine = true
            }
        g.body.addView(v.labelOf(s.tr("Nome")))
        g.body.addView(label)
        g.body.addView(v.labelOf(s.tr("Colore")).apply { layoutParams = spot(above = v.dp(16), below = v.dp(4)) })
        g.body.addView(v.palette(s, shade, emptyList()) { shade = it })
        g.push(
            v.button(s.tr("Salva")) {
                val n = label.text.toString().trim()
                if (n.isNotEmpty()) {
                    g.shut()
                    save(a, n, shade, a.isSeen)
                }
            }
        )
        g.openUp()
    }

    // ---- connecting -----------------------------------------------------------------------------------

    private class ServiceOf(
        val label: String,
        val kind: String,
        val url: String? = null,
        val domains: List<String> = emptyList(),
        val note: String? = null,
        val site: String? = null,
    )

    /** The same as SERVICES in web/src/calendar/services.ts. */
    private val services =
        listOf(
            ServiceOf(
                "iCloud",
                "caldav",
                "https://caldav.icloud.com/",
                listOf("icloud.com", "me.com", "mac.com"),
                s.tr("Serve una password specifica per le app, da creare su account.apple.com."),
            ),
            ServiceOf(
                "Google",
                "ics",
                null,
                listOf("gmail.com", "googlemail.com"),
                s.tr(
                    "Sola lettura. In Google Calendar, dal computer: Impostazioni del calendario, «Integra calendario», copia l’«Indirizzo segreto in formato iCal»."
                ),
                "google",
            ),
            ServiceOf(
                s.tr("Outlook e Microsoft 365"),
                "ics",
                null,
                listOf("outlook.com", "outlook.it", "hotmail.com", "hotmail.it", "live.com", "live.it", "msn.com"),
                s.tr(
                    "Sola lettura. In Outlook sul web: Impostazioni, Calendario, «Calendari condivisi», «Pubblica un calendario», copia il collegamento ICS. L’azienda può averlo disattivato."
                ),
            ),
            ServiceOf(
                "Yahoo",
                "caldav",
                "https://caldav.calendar.yahoo.com/",
                Providers.YAHOO,
                s.tr("Serve una password per le app."),
            ),
            ServiceOf(
                "Infomaniak",
                "caldav",
                "https://sync.infomaniak.com/",
                listOf("ik.me", "ikmail.com", "etik.com"),
                s.tr(
                    "Il nome utente e la password per le app sono nella pagina «Sincronizza» del calendario Infomaniak."
                ),
            ),
            ServiceOf(
                "Nextcloud",
                "caldav",
                note =
                    s.tr(
                        "Scrivi l’indirizzo del tuo Nextcloud; serve una password per le app, da Impostazioni, Sicurezza."
                    ),
            ),
            ServiceOf(
                "Fastmail",
                "caldav",
                "https://caldav.fastmail.com/dav/calendars",
                listOf("fastmail.com", "fastmail.fm"),
                s.tr("Serve una password per le app."),
            ),
            ServiceOf(
                "GMX",
                "caldav",
                "https://caldav.gmx.net/begenda/dav/users/",
                listOf("gmx.de", "gmx.net", "gmx.at", "gmx.ch"),
            ),
            ServiceOf("WEB.DE", "caldav", "https://caldav.web.de/begenda/dav/users/", listOf("web.de")),
            ServiceOf("Posteo", "caldav", "https://posteo.de:8443/", listOf("posteo.de", "posteo.net")),
            ServiceOf("Aruba", "caldav", "https://syncdav.aruba.it/"),
            ServiceOf("AOL", "caldav", "https://caldav.aol.com/", listOf("aol.com")),
            ServiceOf(s.tr("Altro CalDAV"), "caldav"),
            ServiceOf(
                s.tr("Indirizzo iCal (.ics)"),
                "ics",
                note = s.tr("Sola lettura: festività, turni, calendari pubblicati."),
            ),
        )

    private fun back() {
        f.beforeClosing = {
            if (sources.isEmpty()) false
            else {
                list()
                true
            }
        }
    }

    private fun chosen() {
        f.emptyOut()
        f.heading(s.tr("Collega un calendario"))
        back()
        f.body.addView(
            v.grid(
                services.map { x -> x.label to { form(x, false) } },
                services.map { x ->
                    Logos.full(
                        if (x.label.startsWith("Outlook")) "outlook" else x.label.lowercase().filter { it.isLetter() }
                    )
                },
            )
        )
    }

    private fun form(x: ServiceOf, withAddress: Boolean) {
        f.emptyOut()
        f.heading(x.label)
        f.inTop()
        f.beforeClosing = {
            chosen()
            true
        }
        fun belongsTo(a: Mailbox) = a.email.substringAfter('@').lowercase() in x.domains
        val c = v.tab()
        f.body.addView(c)
        if (x.site != null && x.site in Mail.signIns && !withAddress) {
            // An address is suggested only if there is no doubt about which one.
            val email =
                Mail.mailboxes.filter { it.store.str("oauth") == x.site || belongsTo(it) }.singleOrNull()?.email ?: ""
            c.addView(
                FromTheSite(
                        f,
                        x.site,
                        { JSONObject().put("email", email).put("displayName", "").put("color", "") },
                        calendars = true,
                    ) { a, _ ->
                        if (a != null) s.notice(a)
                        perform("GET", "/api/calendars")
                    }
                    .view
            )
            c.addView(
                v.button(s.tr("Usa l’indirizzo segreto iCal, in sola lettura"), false, bare = true) { form(x, true) }
                    .apply { layoutParams = spot(above = v.dp(8)) }
            )
            return
        }
        x.note?.let { c.addView(v.explain(it).apply { layoutParams = spot(below = v.dp(12)) }) }
        if (x.site != null && x.site !in Mail.signIns)
            c.addView(
                v.explain(
                        s.tr(
                            "Così vedi soltanto gli appuntamenti. Per modificarli serve l’accesso con Google: lo accende chi gestisce questo server, da Impostazioni, Accessi."
                        )
                    )
                    .apply { layoutParams = spot(below = v.dp(12)) }
            )
        val caption = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val url =
            v.inputField(
                if (x.kind == "ics") "https://…/basic.ics" else "https://cloud.example.com",
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_URI or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            )
        val user =
            v.inputField(s.tr("Nome utente"), caption).apply {
                if (x.kind == "caldav") setText(Mail.mailboxes.find(::belongsTo)?.email)
            }
        val word = v.inputField("Password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val label = v.inputField(x.label, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        fun down(n: String, w: View) {
            c.addView(
                v.labelOf(n).apply {
                    layoutParams = spot(above = v.dp(if (c.childCount == 0) 0 else 12), below = v.dp(7))
                }
            )
            c.addView(w)
        }
        if (x.url == null) {
            down(if (x.kind == "ics") s.tr("Indirizzo del calendario") else s.tr("Indirizzo del server"), url)
            if (x.kind == "ics")
                c.addView(
                    v.explain(
                        s.tr("Chi ha questo indirizzo legge il calendario: Posta lo tiene cifrato e non lo mostra più.")
                    )
                )
        }
        if (x.kind == "caldav") {
            down(s.tr("Nome utente"), user)
            down("Password", word)
        }
        down(s.tr("Nome (facoltativo)"), label)
        lateinit var ok: android.widget.TextView
        ok =
            v.button(s.tr("Collega")) {
                val ics = x.kind == "ics"
                val j =
                    JSONObject()
                        .put("kind", x.kind)
                        .put("name", label.text.toString().trim().ifEmpty { x.label })
                        .put("url", x.url ?: url.text.toString().trim())
                        .put("user", if (ics) "" else user.text.toString().trim())
                        .put("password", if (ics) "" else word.text.toString())
                ok.isEnabled = false
                ok.text = s.tr("Mi collego…")
                s.hideKeyboard()
                s.perform(
                    { JSONArray(Api.text(s, "POST", "/api/calendar-sources", j, 90_000)).subjects() },
                    {
                        ok.isEnabled = true
                        ok.text = s.tr("Collega")
                        s.showError(it)
                    },
                ) {
                    putIn(it)
                    list()
                }
            }
        f.push(ok)
    }
}
