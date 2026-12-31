package it.posta.app

import android.content.Intent
import android.view.View
import android.widget.LinearLayout
import org.json.*

/**
 * The section "Firme" of the settings: the signatures, the templates, and which goes where. As SignatureSettings.tsx
 * and WhereUsed.tsx on the site.
 */
internal class SignatureSettings(private val s: SettingsScreen, private val place: LinearLayout) {
    private val v = s.v
    private val view = v.stack(0).also(place::addView)
    /** Whose choices are being seen: empty for all mailboxes. */
    private var mailbox = ""
    private val all
        get() = Signatures.all

    init {
        redraw()
        s.perform({ Signatures.load(s) }, { s.notice(s.tr("Non riesco a leggere le firme.")) }) {
            view.post { redraw() }
        }
    }

    private fun redraw() {
        view.removeAllViews()
        fun heading(t: String) = v.caption(t, 17, true).apply { layoutParams = spot(below = v.dp(10)) }
        fun more(t: String, template: Boolean) =
            v.button(t, glyph = R.drawable.i_plus, tall = 42) { add(template) }.apply { layoutParams = spot(CORRECT) }
        val (templates, mine) = all.partition(Signatures::template)
        view.addView(
            v.tab(
                heading(s.tr("Le tue firme")),
                if (mine.isEmpty()) v.explain(s.tr("Nessuna firma")).apply { layoutParams = spot(below = v.dp(10)) }
                else v.listing(mine.map(::row)),
                more(s.tr("Nuova firma"), false),
            )
        )
        view.addView(whereUsed(heading(s.tr("Quale usare"))))
        val c = v.tab(heading(s.tr("I tuoi modelli")))
        if (templates.isNotEmpty()) c.addView(v.listing(templates.map(::row)))
        c.addView(more(s.tr("Nuovo modello"), true))
        c.addView(
            v.explain(
                s.tr(
                    "Un modello è un punto di partenza: lo trovi, insieme a quelli già pronti, quando modifichi una firma. Anche una firma si può salvare come modello."
                )
            )
        )
        view.addView(c)
        if (Mail.me?.optBoolean("manager") == true && Signatures.officeKnown)
            view.addView(
                v.tab(
                    heading(s.tr("Firme per tutti")),
                    v.explain(
                        s.tr("Le decidi tu per tutta l’azienda, e il server le mette in ogni messaggio che parte.")
                    ),
                    v.button(s.tr("Apri nel browser"), false, R.drawable.i_people, tall = 42) {
                            s.openInTheBrowser(Store.base(s) + "/?settings=firme")
                        }
                        .apply { layoutParams = spot(CORRECT, above = v.dp(10)) },
                )
            )
    }

    private fun name(id: String) = Mail.mailboxes.find { it.id == id }?.let { it.label.ifBlank { it.email } }.orEmpty()

    /** "in uso in Lavoro, Casa". */
    private fun usedBy(x: JSONObject): String {
        val u = Signatures.using()
        val l =
            Mail.mailboxes.filter { m ->
                listOf(false, true).any { Signatures.chosen(all, u, m.id, it)?.optString("id") == x.optString("id") }
            }
        return if (l.isEmpty()) s.tr("non usata")
        else if (l.size > 1 && l.size == Mail.mailboxes.size) s.tr("in uso ovunque")
        else s.tr("in uso in {0}", l.joinToString(", ") { name(it.id) })
    }

    private fun row(x: JSONObject): View {
        val template = Signatures.template(x)
        val n = x.optString("name")
        val whose = x.str("accountId")?.let { s.tr("Solo per {0}", name(it)) } ?: s.tr("Per tutte le caselle")
        val describe = v.caption(Signatures.plainText(x), 13, hue = v.col.muted, rows = 1)
        val names =
            if (template) v.stack(0, v.caption(n, 15.5, true, rows = 1), describe)
            else
                v.stack(
                    0,
                    v.caption(n, 15.5, true, rows = 1),
                    v.caption("$whose · ${usedBy(x)}", 13, hue = v.col.text2),
                    describe,
                )
        return v.row(
                names.apply { layoutParams = spot(0, bulk = 1f) },
                v.glyph(R.drawable.i_more, s.tr("Altro per {0}", n), inner = 18) { menu(x) },
            )
            .apply {
                setOnClickListener { edit(x) }
                accessibilityDelegate = Ui.PUSH
            }
    }

    private fun menu(x: JSONObject) {
        val copies = { to: String? -> save(Signatures.copy(x, to) { s.tr("{0} (copia)", it) }) }
        s.choose(
            x.optString("name"),
            listOfNotNull(
                Screen.Entry(s.tr("Modifica"), R.drawable.i_write) { edit(x) },
                Screen.Entry(s.tr("Copia"), R.drawable.i_copy) {
                    if (Signatures.template(x)) copies(x.str("accountId")) else pick(copies)
                },
                if (Signatures.template(x)) null
                else
                    Screen.Entry(s.tr("Sposta"), R.drawable.i_move) {
                        pick { to -> save(JSONObject(x.toString()).put("accountId", to ?: JSONObject.NULL)) }
                    },
                Screen.Entry(s.tr("Elimina"), R.drawable.i_delete, red = true) {
                    s.ask(s.tr("Eliminare “{0}”?", x.optString("name")), "", s.tr("Elimina"), true) {
                        val id = x.optString("id")
                        s.perform({
                            Api.text(s, "DELETE", "/api/signatures/" + Api.escape(id))
                            Signatures.put(id, null)
                        }) {
                            redraw()
                        }
                    }
                },
            ),
        )
    }

    private fun pick(done: (String?) -> Unit) =
        s.choose(
            s.tr("Casella"),
            listOf(Screen.Entry(s.tr("Tutte le caselle"), R.drawable.i_mailboxes) { done(null) }) +
                Mail.mailboxes.map { Screen.Entry(name(it.id), R.drawable.i_inbox) { done(it.id) } },
        )

    private fun save(x: JSONObject, then: (JSONObject) -> Unit = {}) =
        s.perform({ Signatures.save(s, x) }) {
            redraw()
            then(it)
        }

    private fun edit(x: JSONObject) =
        s.startActivity(Intent(s, SignatureEditor::class.java).putExtra("firma", x.optString("id")))

    private fun add(template: Boolean) =
        save(
            JSONObject()
                .put("name", if (template) s.tr("Nuovo modello") else s.tr("Nuova firma"))
                .put("html", "<div><br></div>")
                .put("accountId", JSONObject.NULL)
                .put("template", template)
                .put("design", JSONObject.NULL)
        ) { x ->
            // The first one is meant to be used.
            if (!template && Signatures.chosen(all, Signatures.using(), "", false) == null)
                change("", "fresh", x.optString("id")) { edit(x) }
            else edit(x)
        }

    private fun set(u: JSONObject, then: () -> Unit = {}) =
        Preferences.change(s, "signatureUse", u) {
            redraw()
            then()
        }

    /** `id` null: as elsewhere. */
    private fun change(where: String, kind: String, id: String?, then: () -> Unit = {}) {
        val u = Signatures.using()
        val boxes = u.optJSONObject("boxes") ?: JSONObject().also { u.put("boxes", it) }
        val b =
            boxes.optJSONObject(where)
                ?: JSONObject().put("fresh", JSONObject.NULL).put("reply", JSONObject.NULL).also {
                    boxes.put(where, it)
                }
        b.put(kind, id ?: JSONObject.NULL)
        set(u, then)
    }

    private fun whereUsed(heading: View): View {
        val u = Signatures.using()
        val c = v.tab(heading)
        val boxes = u.optJSONObject("boxes")
        fun choice(label: String, now: String, l: List<Screen.Entry>) {
            c.addView(v.labelOf(label))
            c.addView(v.dropdown(now, label) { s.choose(label, l) }, spot(below = v.dp(12)))
        }
        fun named(id: String) =
            if (id.isEmpty()) s.tr("Tutte le caselle")
            else
                name(id) +
                    if (boxes?.optJSONObject(id)?.let { !it.isNull("fresh") || !it.isNull("reply") } == true)
                        " " + s.tr("(diversa)")
                    else ""
        if (Mail.mailboxes.size > 1)
            choice(
                s.tr("Casella"),
                named(mailbox),
                (listOf("") + Mail.mailboxes.map { it.id }).map { id ->
                    Screen.Entry(named(id), chosen = id == mailbox) {
                        mailbox = id
                        redraw()
                    }
                },
            )
        val mine = Signatures.usable(all, mailbox)
        for ((kind, label) in listOf("fresh" to s.tr("Messaggi nuovi"), "reply" to s.tr("Risposte e inoltri"))) {
            val same =
                if (mailbox.isNotEmpty()) s.tr("Come per tutte le caselle")
                else if (kind == "reply") s.tr("Come nei messaggi nuovi") else null
            val l =
                listOfNotNull(same?.let { null to it }, "" to s.tr("Nessuna firma")) +
                    mine.map { it.optString("id") to it.optString("name") }
            val saved = boxes?.optJSONObject(mailbox)?.str(kind)
            val now = l.find { it.first == saved } ?: l[0]
            choice(
                label,
                now.second,
                l.map { x -> Screen.Entry(x.second, chosen = x == now) { change(mailbox, kind, x.first) } },
            )
        }
        c.addView(
            v.explain(
                s.tr(
                    "Mentre scrivi puoi sempre sceglierne un’altra, con il pulsante della firma nella barra sopra il testo."
                )
            )
        )
        c.addView(
            v.chosen(s.tr("Riga “--” sopra la firma"), u.optBoolean("line", true)) { yes ->
                set(Signatures.using().put("line", yes))
            },
            spot(above = v.dp(8), below = v.dp(8)),
        )
        val photo = u.optInt("photo", 800)
        fun describe(n: Int) = if (n == 0) s.tr("Come sono") else s.tr("Larghe al massimo {0} pixel", n)
        choice(
            s.tr("Foto nelle firme"),
            describe(photo),
            (listOf(400, 800, 1600, 0) + photo).distinct().map { n ->
                Screen.Entry(describe(n), chosen = n == photo) { set(Signatures.using().put("photo", n)) }
            },
        )
        c.addView(
            v.explain(
                s.tr(
                    "Una firma parte con ogni messaggio: foto più piccole, messaggi più leggeri. Vale per quelle che aggiungi da ora."
                )
            )
        )
        return c
    }
}
