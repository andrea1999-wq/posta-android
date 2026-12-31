package it.posta.app

import android.text.*
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.*
import android.widget.*
import org.json.*

/**
 * Google's and Microsoft's sign-ins, set once by the server's manager: as in
 * web/src/settings/components/ServerSignIns.tsx.
 */
internal class ServerSignIns(private val s: SettingsScreen, private val place: LinearLayout) {
    private val v = s.v
    private val body = v.stack(0)
    private var known: List<JSONObject>? = null
    private var sources: List<JSONObject>? = null
    /** Drive for big files: ok, off, missing, unknown. */
    private var drive: String? = null
    private var mistake: String? = null
    private var busy = false
    /** What is being typed, and for whom. */
    private var isOpen: String? = null
    private var keyName = ""
    private var secret = ""

    init {
        place.addView(body)
        redraw()
        s.perform(
            { Api.listing(s, "/api/server/oauth") },
            {
                mistake = Api.explain(s, it)
                redraw()
            },
        ) { l ->
            known = l
            redraw()
            if (l.any { it.optString("provider") == "google" && it.str("clientId") != null }) {
                calendars()
                checkDrive()
            }
        }
    }

    private fun calendars() =
        s.perform({ Api.listing(s, "/api/calendars") }, {}) {
            sources = it
            redraw()
        }

    /** An older server doesn't have it: nothing is said. */
    private fun checkDrive(said: Boolean = false) =
        s.perform({ Api.obj(s, "GET", "/api/drives/check").optString("google") }, {}) {
            drive = it
            redraw()
            if (said && it == "off") s.notice(s.tr("L’API di Google Drive è spenta."))
        }

    private fun submit(method: String, who: String, store: JSONObject? = null) {
        if (busy) return
        busy = true
        mistake = null
        s.hideKeyboard()
        redraw()
        s.perform(
            {
                JSONArray(Api.text(s, method, "/api/server/oauth/$who", store)).subjects() to
                    Api.obj(s, "GET", "/api/me")
            },
            {
                busy = false
                mistake = Api.explain(s, it)
                redraw()
            },
        ) { (l, me) ->
            busy = false
            Mail.me = me
            known = l
            isOpen = null
            keyName = ""
            secret = ""
            if (who == "google") {
                drive = null
                calendars()
                checkDrive()
            }
            s.signInsChanged()
        }
    }

    private fun redraw() {
        body.removeAllViews()
        val l = known
        if (l == null) {
            body.addView(mistake?.let { v.caption(it, 15, hue = v.col.danger) } ?: v.spin())
            return
        }
        for (a in l) body.addView(one(a))
        mistake?.let {
            body.addView(
                v.caption(it, 14.5, hue = v.col.danger).apply { layoutParams = spot(side = v.dp(8), below = v.dp(12)) }
            )
        }
    }

    private fun one(a: JSONObject): View {
        val who = a.optString("provider")
        val google = who == "google"
        val client = a.str("clientId")
        val label = FromTheSite.NAMES.getValue(who)
        val calendarMissing = google && client != null && sources?.none { it.optString("kind") == "google" } == true
        val c =
            v.tab(
                v.row(
                    ImageView(s).apply {
                        setImageResource(if (google) R.drawable.i_google else R.drawable.i_microsoft)
                        imageTintList = android.content.res.ColorStateList.valueOf(v.col.caption)
                        layoutParams = spot(v.dp(22), v.dp(22))
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    v.caption(
                            if (google) s.tr("Google (Gmail e calendari)")
                            else s.tr("Microsoft (Outlook, Hotmail, 365)"),
                            16,
                            true,
                        )
                        .apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) } },
                )
            )
        val driveMissing = google && client != null && drive in listOf("off", "missing")
        val (status, shade) =
            if (calendarMissing) s.tr("Acceso, manca il calendario") to v.col.notification
            else if (driveMissing) s.tr("Acceso, manca Google Drive") to v.col.notification
            else if (client != null) s.tr("Acceso") to v.col.success else s.tr("Da configurare") to v.col.notification
        c.addView(
            v.row(
                    v.figure(
                        if (client != null && !calendarMissing && !driveMissing) R.drawable.i_done
                        else R.drawable.i_warning,
                        shade,
                        15,
                    ),
                    v.caption(status, 14, true, shade).apply { setPadding(v.dp(7), 0, 0, 0) },
                )
                .apply { layoutParams = spot(above = v.dp(8)) }
        )
        if (calendarMissing) c.addView(calendarsNotice(s, client))
        if (driveMissing)
            c.addView(
                driveNotice(s, client, drive == "off") {
                    if (drive == "off") checkDrive(true) else BigFiles(s).linkUpGoogle { checkDrive() }
                }
            )
        if (client != null) {
            if (a.optBoolean("fixed")) c.addView(v.explain(s.tr("Deciso dalla configurazione del server.")))
            else
                c.addView(
                    v.button(s.tr("Spegni"), false, red = true, tall = 42) {
                            s.ask(
                                s.tr("Spegni"),
                                s.tr(
                                    "Spegnere l'accesso con {0}? Per riaccenderlo servono di nuovo i dati dell'app.",
                                    label,
                                ),
                                s.tr("Spegni"),
                                true,
                            ) {
                                submit("DELETE", who)
                            }
                        }
                        .apply {
                            layoutParams = spot(CORRECT, above = v.dp(12))
                            isEnabled = !busy
                        }
                )
            return c
        }
        c.addView(
            v.explain(
                if (google)
                    s.tr(
                        "Senza, le caselle Gmail si collegano solo con una password per le app, e i calendari di Google solo in lettura."
                    )
                else
                    s.tr(
                        "Senza, le caselle Outlook, Hotmail e Microsoft 365 non si possono collegare: Microsoft non accetta più le password."
                    )
            )
        )
        if (isOpen != who) {
            c.addView(
                v.button(s.tr("Configura"), false, tall = 42) {
                        isOpen = who
                        keyName = ""
                        secret = ""
                        mistake = null
                        redraw()
                    }
                    .apply { layoutParams = spot(CORRECT, above = v.dp(12)) }
            )
            return c
        }
        setupSteps(c, a, google)
        lateinit var ok: TextView
        fun ready() {
            val yes = !busy && if (google) keyName.isNotBlank() && secret.isNotBlank() else idMicrosoft(keyName)
            ok.isEnabled = yes
            ok.alpha = if (yes) 1f else .45f
        }
        val caption = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        if (google)
            c.addView(
                v.button(s.tr("Carica il file JSON"), false, tall = 42) {
                        s.chooseFile { t ->
                            val r = readGoogle(t, a.optString("redirect"))
                            if (r.first == null) {
                                mistake = s.tr(r.second, a.optString("redirect"))
                            } else {
                                mistake = null
                                keyName = r.first!!
                                secret = r.second
                            }
                            redraw()
                        }
                    }
                    .apply { layoutParams = spot(CORRECT, above = v.dp(12)) }
            )
        val nameId = if (google) s.tr("ID client") else s.tr("ID applicazione")
        c.addView(
            v.inputField(if (google) nameId else "00000000-0000-0000-0000-000000000000", caption).apply {
                setText(keyName)
                isSingleLine = true
                contentDescription = nameId
                whenChanged {
                    keyName = it
                    ready()
                }
            },
            spot(above = v.dp(12)),
        )
        if (google)
            c.addView(
                v.inputField(
                        s.tr("Segreto del client"),
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    )
                    .apply {
                        setText(secret)
                        isSingleLine = true
                        contentDescription = s.tr("Segreto del client")
                        whenChanged {
                            secret = it
                            ready()
                        }
                    },
                spot(above = v.dp(8)),
            )
        ok =
            v.button(s.tr("Accendi"), tall = 42) {
                submit(
                    "PUT",
                    who,
                    JSONObject().put("clientId", keyName.trim()).put("secret", if (google) secret.trim() else ""),
                )
            }
        c.addView(
            v.row(
                    v.button(s.tr("Annulla"), false, tall = 42) {
                            isOpen = null
                            mistake = null
                            redraw()
                        }
                        .apply { layoutParams = spot(0, bulk = 1f) },
                    ok.apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(8) } },
                )
                .apply { layoutParams = spot(above = v.dp(12)) }
        )
        ready()
        return c
    }

    /** The steps on Google's or Microsoft's site, with the names one reads there. */
    private fun setupSteps(c: LinearLayout, a: JSONObject, google: Boolean) {
        val wayBack = a.optString("redirect")
        val base = wayBack.substringBefore("/auth/")
        var n = 0
        fun pace(t: CharSequence) {
            n++
            c.addView(pace(s, n, t))
        }
        fun toCopy(t: String) =
            c.addView(
                v.row(
                        v.caption(t, 13).apply {
                            typeface = android.graphics.Typeface.MONOSPACE
                            setTextIsSelectable(true)
                            layoutParams = spot(0, bulk = 1f)
                        },
                        v.glyph(R.drawable.i_copy, s.tr("Copia"), measured = 38, inner = 17) { s.copyOut(t) },
                    )
                    .apply {
                        background = v.rounded(v.col.surface2, 12)
                        setPadding(v.dp(12), v.dp(2), v.dp(2), v.dp(2))
                        layoutParams = spot(above = v.dp(6)).apply { marginStart = v.dp(24) }
                    }
            )
        if (!google) {
            pace(
                links(
                    s,
                    s.tr("Apri {0} e premi «Nuova registrazione»."),
                    s.tr("Entra, Registrazioni app") to
                        "https://entra.microsoft.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade",
                )
            )
            pace(s.tr("Compila il modulo così, poi premi «Registra»:"))
            for ((k, x) in
                listOf(
                    s.tr("Nome") to "Posta",
                    s.tr("Tipi di account supportati") to
                        s.tr("Qualsiasi tenant Entra ID + account Microsoft personali"),
                    s.tr("URI di reindirizzamento, la tendina") to
                        s.tr("Client pubblico/nativo (per dispositivi mobili e desktop)"),
                )) c.addView(
                v.stack(0, v.caption(k, 12.5, hue = v.col.muted), v.caption(x, 14, true)).apply {
                    background = v.rounded(0, 10, v.col.border)
                    setPadding(v.dp(12), v.dp(7), v.dp(12), v.dp(7))
                    layoutParams = spot(above = v.dp(6)).apply { marginStart = v.dp(24) }
                }
            )
            c.addView(
                v.caption(s.tr("URI di reindirizzamento, l'indirizzo"), 12.5, hue = v.col.muted).apply {
                    layoutParams = spot(above = v.dp(8)).apply { marginStart = v.dp(24) }
                }
            )
            toCopy(wayBack)
            pace(
                s.tr(
                    "Nella pagina che si apre copia «ID applicazione (client)» e incollalo qui sotto. Non servono né un segreto né le «Autorizzazioni API»: Posta le chiede quando colleghi la casella."
                )
            )
            c.addView(
                v.caption(s.tr("Qualcosa non torna?"), 13.5, true, v.col.text2).apply {
                    layoutParams = spot(above = v.dp(12))
                }
            )
            c.addView(
                v.explain(
                    s.tr(
                        "Hai già registrato l'app senza indirizzo: aprila, poi «Gestisci», «Autenticazione», «Aggiungi URI di reindirizzamento», «Applicazioni per dispositivi mobili e desktop». Non «Web»."
                    )
                )
            )
            c.addView(
                v.explain(
                    s.tr(
                        "Entra non ti lascia registrare app: serve un account di lavoro che possa farlo, o uno personale con Azure attivo."
                    )
                )
            )
            return
        }
        pace(
            links(
                s,
                s.tr("Apri {0}, crea un progetto e premi «Inizia». Nome: Posta. Email: la tua. Pubblico: Esterno."),
                "Google Auth Platform" to "https://console.cloud.google.com/auth/overview",
            )
        )
        pace(
            s.tr(
                "In «Branding», senza logo, metti nell'ordine la pagina iniziale, la privacy e i termini qui sotto. Come dominio autorizzato va il tuo, senza la parte prima (example.com)."
            )
        )
        for (p in listOf("informazioni", "privacy", "condizioni")) toCopy("$base/$p")
        pace(
            s.tr("In «Pubblico» premi «Pubblica app»: finché resta in prova, Google scollega le caselle ogni 7 giorni.")
        )
        pace(s.tr("In «Client» crea un client di tipo «Applicazione web» con questo URI di reindirizzamento:"))
        toCopy(wayBack)
        pace(
            s.tr(
                "Scarica subito il file JSON, perché Google mostra il segreto una volta sola, e caricalo qui sotto. Poi cancellalo dal dispositivo."
            )
        )
        pace(
            links(
                s,
                s.tr(
                    "Per avere anche i calendari apri {0} e {1} e premi «Abilita» in tutte e due: senza, funziona solo la posta."
                ),
                api("calendar-json", "Google Calendar API", null),
                api("caldav", "CalDAV API", null),
            )
        )
        pace(
            links(
                s,
                s.tr("Per mandare i file troppo grandi con un link apri {0} e premi «Abilita»."),
                api("drive", "Google Drive API", null),
            )
        )
    }

    companion object {
        fun idMicrosoft(t: String) =
            Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}", RegexOption.IGNORE_CASE).matches(t.trim())

        /**
         * The JSON file of a "Web application" client, exactly as Google gives it: id and secret, or null and what is
         * wrong.
         */
        fun readGoogle(caption: String, wayBack: String): Pair<String?, String> {
            val w =
                try {
                    JSONObject(caption).optJSONObject("web")
                } catch (e: JSONException) {
                    null
                }
            val id = w?.str("client_id")
            val secret = w?.str("client_secret")
            if (id.isNullOrEmpty() || secret.isNullOrEmpty())
                return null to "Non è il file giusto: serve il JSON di un client «Applicazione web», con il segreto."
            if (wayBack !in w.optJSONArray("redirect_uris").strings())
                return null to
                    "In questo client manca l'URI di reindirizzamento {0}: aggiungilo su Google e scarica di nuovo il file."
            return id to secret
        }

        /**
         * Google's client IDs start with the project number: the links open the right project, not the last one used.
         */
        fun project(client: String?) = Regex("^(\\d+)-").find(client ?: "")?.groupValues?.get(1)

        private fun api(which: String, label: String, project: String?) =
            label to
                "https://console.cloud.google.com/apis/library/$which.googleapis.com" +
                    if (project == null) "" else "?project=$project"

        private fun pace(s: Screen, n: Int, t: CharSequence) =
            s.v
                .row(
                    s.v.caption("$n.", 14, true, s.v.col.muted).apply { minWidth = s.v.dp(24) },
                    s.v.caption(t, 14, hue = s.v.col.text2).apply {
                        if (t is Spanned) movementMethod = LinkMovementMethod.getInstance()
                        setLinkTextColor(s.v.col.accent)
                        layoutParams = spot(0, bulk = 1f)
                    },
                )
                .apply {
                    gravity = Gravity.TOP
                    layoutParams = spot(above = s.v.dp(10))
                }

        /** Puts links in place of {0}, {1}… */
        private fun links(s: Screen, t: String, vararg l: Pair<String, String>): CharSequence {
            val b = SpannableStringBuilder(t)
            l.forEachIndexed { i, (label, u) ->
                val p = b.indexOf("{$i}")
                if (p >= 0) {
                    b.replace(p, p + 3, label)
                    b.setSpan(
                        object : ClickableSpan() {
                            override fun onClick(x: View) {
                                s.openInTheBrowser(u)
                            }
                        },
                        p,
                        p + label.length,
                        0,
                    )
                }
            }
            return b
        }

        /**
         * Google sign-in alone is enough for mail, not for calendars: what to do stays in sight until one is connected.
         */
        fun calendarsNotice(s: Screen, client: String?): View {
            val v = s.v
            val p = project(client)
            val c =
                v.stack(
                    0,
                    v.caption(s.tr("Manca il calendario di Google."), 15, true),
                    v.explain(
                        s.tr(
                            "L’accesso per la posta è a posto, ma per vedere e modificare gli appuntamenti servono altri tre passi:"
                        )
                    ),
                    pace(
                        s,
                        1,
                        links(s, s.tr("Apri {0} e premi «Abilita»."), api("calendar-json", "Google Calendar API", p)),
                    ),
                    pace(s, 2, links(s, s.tr("Apri {0} e premi «Abilita»."), api("caldav", "CalDAV API", p))),
                    pace(
                        s,
                        3,
                        s.tr(
                            "Aspetta un paio di minuti, poi collega Google da Calendario, «Gestisci i calendari»: scegli il tuo account e lascia tutte le spunte."
                        ),
                    ),
                    v.caption(s.tr("Non funziona?"), 13.5, true, v.col.text2).apply {
                        layoutParams = spot(above = v.dp(12))
                    },
                    v.explain(
                        s.tr("Vedi «Gestisci» invece di «Abilita»: quell’API è già attiva, passa al passo dopo.")
                    ),
                    v.explain(
                        if (p != null)
                            s.tr(
                                "Google dice che non hai accesso al progetto: in alto a destra scegli l’account con cui hai preparato l’accesso."
                            )
                        else s.tr("In alto controlla che sia scelto lo stesso progetto in cui hai preparato l’accesso.")
                    ),
                    v.explain(
                        s.tr(
                            "Posta dice che un’API è spenta: controlla i primi due passi, aspetta qualche minuto e riprova."
                        )
                    ),
                )
            return c.apply {
                background = v.rounded(v.col.veiled(v.col.notification, .12f), 18)
                v.dp(14).let { setPadding(it, it, it, it) }
                layoutParams = spot(above = v.dp(12))
            }
        }

        /**
         * Google Drive for big files: it stays in sight until its API is on and Drive is connected, then it goes away.
         */
        fun driveNotice(s: Screen, client: String?, off: Boolean, perform: () -> Unit): View {
            val v = s.v
            return v.stack(
                    0,
                    v.caption(s.tr(if (off) "L’API di Google Drive è spenta." else "Manca Google Drive."), 15, true),
                    v.explain(s.tr("Serve per mandare con un link i file troppo grandi per una mail:")),
                    pace(
                        s,
                        1,
                        links(
                            s,
                            s.tr("Apri {0} e premi «Abilita»."),
                            api("drive", "Google Drive API", project(client)),
                        ),
                    ),
                    pace(
                        s,
                        2,
                        s.tr(
                            if (off) "Aspetta un paio di minuti, poi premi «Ricontrolla»."
                            else
                                "Aspetta un paio di minuti, poi premi qui sotto, scegli il tuo account e lascia tutte le spunte."
                        ),
                    ),
                    v.button(
                            if (off) s.tr("Ricontrolla") else s.tr("Collega {0}", "Google Drive"),
                            false,
                            tall = 42,
                            perform = perform,
                        )
                        .apply { layoutParams = spot(CORRECT, above = v.dp(12)) },
                )
                .apply {
                    background = v.rounded(v.col.veiled(v.col.notification, .12f), 18)
                    v.dp(14).let { setPadding(it, it, it, it) }
                    layoutParams = spot(above = v.dp(12))
                }
        }

        /** Google warns that the app isn't verified: said before going there. */
        fun googleNotice(s: Screen): View =
            s.v
                .stack(
                    0,
                    s.v.caption(s.tr("Google dirà che l’app non è verificata o non è sicura: è normale."), 14, true),
                    s.v.explain(
                        s.tr(
                            "L’app l’ha creata chi gestisce questo server e Google non l’ha controllata. Se ti fidi di chi lo gestisce, vai avanti così:"
                        )
                    ),
                    pace(s, 1, s.tr("Premi «Avanzate», in piccolo sotto l’avviso.")),
                    pace(
                        s,
                        2,
                        s.tr(
                            "Premi «Apri Posta (non sicura)». Al posto di Posta può esserci un altro nome, quello dato all’app."
                        ),
                    ),
                    pace(s, 3, s.tr("Lascia tutte le spunte e premi «Continua».")),
                )
                .apply { layoutParams = spot(above = s.v.dp(12)) }
    }
}
