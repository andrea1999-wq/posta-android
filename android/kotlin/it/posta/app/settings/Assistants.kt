package it.posta.app

import android.graphics.*
import android.text.InputType
import android.view.*
import android.widget.*
import org.json.*

/**
 * The assistants (Claude and others) that can use Posta, each with its permissions: like
 * web/src/settings/components/AssistantSettings.tsx.
 */
internal class Assistants(private val s: Screen, private val body: LinearLayout) {
    private val v = s.v
    private val grants =
        listOf(
            Triple("mail:read", s.tr("Leggere la posta"), null),
            Triple(
                "mail:organize",
                s.tr("Riordinarla"),
                s.tr("segna, archivia, sposta, cestina; mai elimina per sempre"),
            ),
            Triple("mail:draft", s.tr("Preparare bozze"), s.tr("le rileggi e le spedisci tu")),
            Triple("mail:send", s.tr("Spedire da solo"), s.tr("ricevi un avviso e hai un minuto per fermarlo")),
            Triple("calendar:read", s.tr("Leggere i calendari"), null),
            Triple("calendar:write", s.tr("Creare e cambiare eventi"), null),
        )
    private val who = v.tab()
    private val doneAll = v.tab().apply { visibility = View.GONE }

    init {
        body.addView(
            v.explain(
                    s.tr(
                        "Un assistente come Claude può leggere la tua posta e i calendari, solo con i permessi che scegli tu. Quello che legge arriva a chi lo gestisce: per Claude, ad Anthropic."
                    )
                )
                .apply { layoutParams = spot(side = v.dp(8), below = v.dp(12)) }
        )
        if (Mail.prefs.has("assistantDirect"))
            body.addView(
                v.tab(
                    v.chosen(s.tr("Risposta diretta"), Mail.prefs.optBoolean("assistantDirect")) {
                        Preferences.change(s, "assistantDirect", it)
                    },
                    v.explain(
                        s.tr(
                            "Il testo che chiedi all'assistente finisce subito nel messaggio, senza ripassare dalla sua chat; con “Annulla” torna il tuo. Spenta, Posta te lo propone e decidi tu. Non parte mai niente da solo."
                        )
                    ),
                )
            )
        body.addView(who)
        body.addView(doneAll)
        who.addView(v.spin())
        readFrom()
    }

    private fun label(id: String) = Mail.mailboxes.find { it.id == id }?.label ?: s.tr("casella tolta")

    private fun readFrom() {
        s.perform(
            { Api.obj(s, "GET", "/api/assistants") },
            {
                who.removeAllViews()
                who.addView(v.caption(Api.explain(s, it), 14, hue = v.col.danger))
            },
        ) { j ->
            who.removeAllViews()
            val url = j.optString("url")
            for ((i, t) in j.optJSONArray("tokens").subjects().withIndex()) {
                if (i > 0)
                    who.addView(v.line().apply { layoutParams = spot(FULL, 1, above = v.dp(12), below = v.dp(12)) })
                val expires = t.str("expiresAt")?.let(::instant)
                val mailboxes = t.optJSONArray("accounts")
                who.addView(v.caption(t.optString("name"), 16.5, true))
                who.addView(
                    v.explain(
                        t.optJSONArray("scopes")
                            .strings()
                            .mapNotNull { k -> grants.find { it.first == k }?.second }
                            .joinToString(" · ")
                    )
                )
                t.str("site")?.takeIf { it.isNotEmpty() }?.let { who.addView(v.explain(s.tr("collegato da {0}", it))) }
                who.addView(
                    v.explain(
                        listOf(
                                mailboxes?.strings()?.joinToString(", ", transform = ::label)
                                    ?: s.tr("Tutte le caselle"),
                                if (expires == null) s.tr("senza scadenza")
                                else if (expires < System.currentTimeMillis()) s.tr("scaduta")
                                else s.tr("scade il {0}", When.formatted(s, "dMMMyyyy", expires)),
                                t.str("lastUsed")?.let {
                                    s.tr("usata {0} da {1}", When.short(s, instant(it)), t.optString("lastIp"))
                                } ?: s.tr("mai usata"),
                            )
                            .joinToString(" · ")
                    )
                )
                who.addView(
                    v.button(s.tr("Scollega"), false, red = true, tall = 40) {
                            s.ask(
                                s.tr("Scollega"),
                                s.tr("Scollegare {0}?", t.optString("name")),
                                s.tr("Scollega"),
                                true,
                            ) {
                                s.perform({
                                    Api.text(s, "DELETE", "/api/assistants/" + Api.escape(t.optString("id")))
                                }) {
                                    readFrom()
                                }
                            }
                        }
                        .apply { layoutParams = spot(CORRECT, above = v.dp(10)) }
                )
            }
            who.addView(
                v.button(s.tr("Collega un assistente"), glyph = R.drawable.i_assistant) { newAssistant(url) }
                    .apply { layoutParams = spot(CORRECT, above = if (who.childCount > 0) v.dp(16) else 0) }
            )
            // Only a server that lets an assistant connect by itself says so (1.41.0).
            if (j.optBoolean("keyless")) {
                who.addView(
                    v.labelOf(s.tr("Senza chiave")).apply { layoutParams = spot(above = v.dp(18), below = v.dp(8)) }
                )
                who.addView(copyOut(url))
                who.addView(
                    v.explain(
                        s.tr(
                            "Per ChatGPT, Claude e gli altri assistenti che chiedono il permesso da soli: aggiungi questo indirizzo come connettore (MCP) e scegli OAuth. Ti portano qui a dire che cosa possono fare, senza copiare chiavi."
                        )
                    )
                )
            }
        }
        s.perform({ Api.listing(s, "/api/assistants/activity") }, {}) { register(it, false) }
    }

    private fun newAssistant(url: String) {
        val f = Sheet(s, s.tr("Collega un assistente"), whole = true)
        val scopes = linkedSetOf("mail:read", "mail:draft", "calendar:read")
        val mailboxes = Mail.mailboxes.mapTo(LinkedHashSet()) { it.id }
        var all = true
        var days: Int? = 90
        val label =
            v.inputField("", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS).apply {
                setText("Claude")
                isSingleLine = true
                contentDescription = s.tr("Nome")
            }
        val warned =
            v.caption(
                    s.tr(
                        "Attenzione: una mail scritta apposta può provare a dare ordini all'assistente. Con questo permesso potrebbe spedire a tuo nome. Le bozze sono più sicure."
                    ),
                    14,
                    hue = v.col.danger,
                )
                .apply { visibility = View.GONE }
        f.body.addView(v.tab(v.labelOf(s.tr("Nome")), label))
        f.body.addView(
            v.tab(v.labelOf(s.tr("Può"))).apply {
                for ((k, n, note) in grants) {
                    addView(
                        v.chosen(n, k in scopes) { yes ->
                            if (yes) scopes += k else scopes -= k
                            if (k == "mail:send") warned.visibility = if (yes) View.VISIBLE else View.GONE
                        }
                    )
                    if (note != null) addView(v.explain(note).apply { layoutParams = spot(below = v.dp(6)) })
                }
                addView(warned)
            }
        )
        if (Mail.mailboxes.size > 1)
            f.body.addView(
                v.tab(v.labelOf(s.tr("Caselle"))).apply {
                    val mailboxList = v.stack(0).apply { visibility = View.GONE }
                    for (c in Mail.mailboxes) mailboxList.addView(
                        v.chosen(c.label, true) { yes -> if (yes) mailboxes += c.id else mailboxes -= c.id }
                    )
                    addView(
                        v.chosen(s.tr("Tutte, anche quelle che aggiungerai"), true) {
                            all = it
                            mailboxList.visibility = if (it) View.GONE else View.VISIBLE
                        }
                    )
                    addView(mailboxList)
                }
            )
        val durations =
            listOf(
                30 to s.tr("30 giorni"),
                90 to s.tr("3 mesi"),
                365 to s.tr("Un anno"),
                null to s.tr("Senza scadenza"),
            )
        f.body.addView(
            v.tab(
                v.labelOf(s.tr("Vale per")),
                v.dropdown(durations[1].second, s.tr("Vale per")) { t ->
                    s.choose(
                        s.tr("Vale per"),
                        durations.map { (g, n) ->
                            Screen.Entry(n, chosen = g == days) {
                                days = g
                                t.text = n
                            }
                        },
                    )
                },
            )
        )
        val p =
            v.inputField(
                    s.tr("La tua password di Posta"),
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    View.AUTOFILL_HINT_PASSWORD,
                )
                .apply { contentDescription = s.tr("La tua password di Posta") }
        f.body.addView(v.tab(p))
        f.push(
            v.button(s.tr("Annulla"), false) { f.shut() },
            v.button(s.tr("Crea la chiave")) {
                if (scopes.isEmpty() || !all && mailboxes.isEmpty()) {
                    s.notice(s.tr("Scegli almeno un permesso e una casella."))
                    return@button
                }
                s.hideKeyboard()
                val j =
                    JSONObject()
                        .put("name", label.text.toString().trim())
                        .put("scopes", JSONArray(scopes.toList()))
                        .put("accounts", if (all) JSONObject.NULL else JSONArray(mailboxes.toList()))
                        .put("days", days ?: JSONObject.NULL)
                        .put("password", p.text.toString())
                s.perform({ Api.obj(s, "POST", "/api/assistants", j) }) { r ->
                    readFrom()
                    keyName(f, r.optString("token"), url)
                }
            },
        )
        f.openUp()
    }

    /** A text to copy, with its button. */
    private fun copyOut(t: String) =
        v.row(
                v.caption(t, 14.5).apply {
                    typeface = Typeface.MONOSPACE
                    setTextIsSelectable(true)
                    layoutParams = spot(0, bulk = 1f)
                },
                v.button(s.tr("Copia"), false, tall = 40) { s.copyOut(t) }
                    .apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } },
            )
            .apply { layoutParams = spot(below = v.dp(12)) }

    private fun keyName(f: Sheet, ticket: String, url: String) {
        f.emptyOut()
        f.inTop()
        f.beforeClosing = {
            s.notice(s.tr("Prima copia la chiave, poi tocca “L'ho copiata”."))
            true
        }
        f.body.addView(
            v.tab(
                v.caption(s.tr("Fatto. Copia la chiave adesso: non la rivedrai più."), 16, true).apply {
                    layoutParams = spot(below = v.dp(10))
                },
                copyOut(ticket),
                v.labelOf(s.tr("Indirizzo")),
                copyOut(url),
                v.explain(
                    s.tr(
                        "Su claude.ai: Connettori, «Aggiungi connettore personalizzato», incolla l'indirizzo e scegli «API key» con la chiave. Se non c'è, scegli «No sign-in» e fra le «Request headers» metti {0} con valore {1}, uno spazio e la chiave.",
                        "Authorization",
                        "Bearer",
                    )
                ),
            )
        )
        f.push(v.button(s.tr("L'ho copiata")) { f.shut() })
    }

    private fun register(l: List<JSONObject>, showAll: Boolean) {
        doneAll.removeAllViews()
        doneAll.visibility = if (l.isEmpty()) View.GONE else View.VISIBLE
        if (l.isEmpty()) return
        doneAll.addView(v.labelOf(s.tr("Che cosa hanno fatto")))
        doneAll.addView(
            v.listing(
                (if (showAll) l else l.take(8)).map { e ->
                    v.stack(
                        0,
                        v.caption(
                            describe(e) +
                                if (e.optInt("times") > 1) " " + s.tr("({0} volte)", e.optInt("times")) else "",
                            15,
                            hue = if (e.optBoolean("failed")) v.col.danger else v.col.caption,
                        ),
                        v.caption(
                            listOfNotNull(
                                    e.str("assistant"),
                                    e.str("mailbox")?.takeIf { it.isNotEmpty() },
                                    When.short(s, instant(e.str("at"))),
                                )
                                .joinToString(" · "),
                            13,
                            hue = v.col.muted,
                        ),
                    )
                }
            )
        )
        if (!showAll && l.size > 8)
            doneAll.addView(
                v.button(s.tr("Mostra tutto"), false, tall = 42) { register(l, true) }
                    .apply { layoutParams = spot(CORRECT) }
            )
    }

    /** A line of the log in words: "Archived 3 messages". */
    private fun describe(e: JSONObject): String {
        val no = e.optBoolean("failed")
        val what = e.optString("detail")
        val deed = what.substringBefore(':')
        val n = what.substringAfter(':', "")
        fun d(yes: String, tried: String) = if (no) tried else yes
        return when (val k = e.optString("tool")) {
            "list_mailboxes" ->
                d(
                    s.tr("Ha guardato l'elenco delle caselle"),
                    s.tr("Ha provato a guardare l'elenco delle caselle, senza riuscirci"),
                )
            "search_messages" -> d(s.tr("Ha cercato messaggi"), s.tr("Ha provato a cercare messaggi, senza riuscirci"))
            "read_message" ->
                d(s.tr("Ha letto un messaggio"), s.tr("Ha provato a leggere un messaggio, senza riuscirci"))
            "check_message" ->
                d(s.tr("Ha controllato un messaggio"), s.tr("Ha provato a controllare un messaggio, senza riuscirci"))
            "update_messages" ->
                if (no) s.tr("Ha provato a riordinare messaggi, senza riuscirci") else reordering(deed, n)
            "create_draft" ->
                d(s.tr("Ha preparato una bozza"), s.tr("Ha provato a preparare una bozza, senza riuscirci"))
            "get_writing_request" ->
                d(
                    s.tr("Ha letto che cosa gli chiedevi di scrivere"),
                    s.tr("Ha provato a leggere che cosa gli chiedevi di scrivere, senza riuscirci"),
                )
            "answer_writing_request" ->
                d(s.tr("Ti ha consegnato un testo"), s.tr("Ha provato a consegnarti un testo, senza riuscirci"))
            "send_message" ->
                d(
                    if (what.isEmpty()) s.tr("Ha messo in uscita un messaggio")
                    else s.tr("Ha messo in uscita un messaggio per {0}", what),
                    s.tr("Ha provato a spedire un messaggio, senza riuscirci"),
                )
            "list_calendars" ->
                d(
                    s.tr("Ha guardato l'elenco dei calendari"),
                    s.tr("Ha provato a guardare l'elenco dei calendari, senza riuscirci"),
                )
            "list_events" -> d(s.tr("Ha letto gli eventi"), s.tr("Ha provato a leggere gli eventi, senza riuscirci"))
            "create_event" -> d(s.tr("Ha creato un evento"), s.tr("Ha provato a creare un evento, senza riuscirci"))
            "update_event" -> d(s.tr("Ha cambiato un evento"), s.tr("Ha provato a cambiare un evento, senza riuscirci"))
            "delete_event" ->
                d(s.tr("Ha eliminato un evento"), s.tr("Ha provato a eliminare un evento, senza riuscirci"))
            else -> d(k, s.tr("Ha provato a usare {0}, senza riuscirci", k))
        }
    }

    private fun reordering(deed: String, n: String) =
        when (deed) {
            "mark_read" ->
                if (n == "1") s.tr("Ha segnato letto un messaggio") else s.tr("Ha segnato letti {0} messaggi", n)
            "mark_unread" ->
                if (n == "1") s.tr("Ha segnato da leggere un messaggio")
                else s.tr("Ha segnato da leggere {0} messaggi", n)
            "star" ->
                if (n == "1") s.tr("Ha contrassegnato un messaggio") else s.tr("Ha contrassegnato {0} messaggi", n)
            "unstar" ->
                if (n == "1") s.tr("Ha tolto il contrassegno a un messaggio")
                else s.tr("Ha tolto il contrassegno a {0} messaggi", n)
            "archive" -> if (n == "1") s.tr("Ha archiviato un messaggio") else s.tr("Ha archiviato {0} messaggi", n)
            "trash" ->
                if (n == "1") s.tr("Ha messo nel cestino un messaggio")
                else s.tr("Ha messo nel cestino {0} messaggi", n)
            "move" -> if (n == "1") s.tr("Ha spostato un messaggio") else s.tr("Ha spostato {0} messaggi", n)
            else -> s.tr("Ha riordinato messaggi")
        }
}
