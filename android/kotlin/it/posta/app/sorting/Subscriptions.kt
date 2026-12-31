package it.posta.app

import android.content.Intent
import android.text.format.DateUtils
import android.view.*
import android.widget.*
import org.json.*

/** All the senders of newsletters and lists: from here one unsubscribes and throws away what they sent. */
internal class Subscriptions(private val s: Screen, private val see: (mailbox: String, who: String) -> Unit) {
    private val v = s.v
    private val f = Sheet(s, s.tr("Iscrizioni"), whole = true)
    private var store: JSONObject? = null
    private var mistake: String? = null
    private var recents = false
    private var busy: String? = null
    private var filterBy = ""
    private val change = Runnable { redraw() }

    init {
        f.head.addView(
            v.search(s.tr("Cerca un mittente"), v.col.surface).apply {
                whenChanged {
                    filterBy = it.trim().lowercase()
                    removeCallbacks(change)
                    postDelayed(change, 150)
                }
            },
            spot(below = v.dp(9)),
        )
        f.head.addView(
            v.tabs(listOf(s.tr("Scrivono di più"), s.tr("Più recenti")), 0) {
                recents = it == 1
                f.inTop()
                redraw()
            },
            spot(below = v.dp(12)),
        )
        redraw()
        f.openUp()
        readFrom()
    }

    private fun readFrom(): Unit =
        s.perform(
            { Api.obj(s, "GET", "/api/subscriptions", timeout = 60_000) },
            {
                mistake = Api.explain(s, it)
                redraw()
            },
        ) { j ->
            store = j
            mistake = null
            if (f.isOpen) redraw()
            if (j.optJSONArray("mailboxes").subjects().any { it.optBoolean("scanning") })
                Screen.THREAD.postDelayed({ if (f.isOpen && !s.isDestroyed) readFrom() }, 1000)
        }

    private fun label(mailbox: String) = Mail.mailboxes.find { it.id == mailbox }?.label ?: s.tr("Casella")

    private fun num(n: Int) = java.text.NumberFormat.getIntegerInstance(When.locale(s)).format(n)

    private fun redraw() {
        f.emptyOut()
        val c = f.body
        val mailboxes = store?.optJSONArray("mailboxes").subjects()
        c.addView(
            v.explain(
                    s.tr(
                        "Newsletter e liste nella posta in arrivo di chi ti ha scritto negli ultimi 3 mesi. Il cestino prende solo quelle: ordini, ricevute e altre mail dello stesso mittente restano, se non sono state mandate come lista."
                    )
                )
                .apply { layoutParams = spot(side = v.dp(8), below = v.dp(12)) }
        )
        val pagesRead = mailboxes.filter { it.optBoolean("scanning") && !it.optBoolean("complete") }
        val grandTotal = pagesRead.sumOf { it.optInt("total") }
        val reading = pagesRead.isNotEmpty() || store == null && mistake == null
        if (reading)
            c.addView(
                v.row(
                        v.spinner().apply { layoutParams = spot(v.dp(20), v.dp(20)) },
                        v.caption(
                                if (grandTotal > 0)
                                    s.tr(
                                        "Leggo la posta in arrivo: {0} di {1}…",
                                        num(pagesRead.sumOf { it.optInt("scanned") }),
                                        num(grandTotal),
                                    )
                                else s.tr("Leggo la posta in arrivo…"),
                                14,
                                hue = v.col.text2,
                            )
                            .apply { setPadding(v.dp(11), 0, 0, 0) },
                    )
                    .apply { layoutParams = spot(side = v.dp(8), below = v.dp(12)) }
            )
        fun mailRow(t: String, red: Boolean) =
            c.addView(
                v.caption(t, 14, hue = if (red) v.col.danger else v.col.muted).apply {
                    layoutParams = spot(side = v.dp(8), below = v.dp(10))
                }
            )
        mistake?.let { mailRow(it, true) }
        for (m in mailboxes) {
            val e = m.str("error")
            if (e != null) mailRow(label(m.optString("accountId")) + ": " + e, true)
            else if (m.optBoolean("limited"))
                mailRow(
                    s.tr(
                        "{0}: guardati solo i {1} messaggi più recenti.",
                        label(m.optString("accountId")),
                        num(m.optInt("total")),
                    ),
                    false,
                )
        }
        var l =
            store?.optJSONArray("senders").subjects().filter(::stays).filter {
                filterBy.isEmpty() ||
                    it.optString("address").contains(filterBy) ||
                    it.optString("name").lowercase().contains(filterBy)
            }
        if (recents) l = l.sortedByDescending { instant(it.str("last")) }
        if (l.isEmpty() && !reading && mistake == null)
            c.addView(
                v.emptyOne(
                    R.drawable.i_subscriptions,
                    if (filterBy.isNotEmpty()) s.tr("Nessun mittente con questo nome.")
                    else s.tr("Nessuna newsletter in arrivo."),
                )
            )
        for (x in l.take(MAXIMUM)) c.addView(
            senderRow(
                x,
                mailboxes.find { it.optString("accountId") == x.optString("accountId") }?.optBoolean("complete") ==
                    true,
            )
        )
    }

    private fun senderRow(x: JSONObject, complete: Boolean): View {
        val mailbox = x.optString("accountId")
        val address = x.optString("address")
        val who = Person(x)
        val k = "$mailbox $address"
        val n = x.optInt("count")
        val u = x.optJSONObject("unsubscribe")
        val askedFor = x.str("unsubscribedAt")
        val again = askedFor != null && writesAgain(x)
        val texts = v.stack(0, v.caption(who.view, 16, true, rows = 1))
        if (who.label.isNotBlank()) texts.addView(v.caption(address, 13, hue = v.col.muted, rows = 1))
        val lastDate = When.list(s, instant(x.str("last")))
        texts.addView(
            v.caption(
                (if (n == 1) s.tr("Una mail · {0}", lastDate) else s.tr("{0} mail · ultima {1}", num(n), lastDate)) +
                    if (Mail.mailboxes.size > 1) " · " + label(mailbox) else "",
                13,
                hue = v.col.muted,
                rows = 1,
            )
        )
        if (again)
            texts.addView(
                v.caption(
                    s.tr("Scrive ancora, dopo la richiesta del {0}", When.list(s, instant(askedFor))),
                    13,
                    hue = v.col.danger,
                )
            )
        val free = busy == null
        val deed: View =
            when {
                u == null -> v.caption(s.tr("Non lo permette"), 14, hue = v.col.muted)
                u.optString("kind") == "pagina" ->
                    v.button(s.tr("Sul sito"), false, tall = 40) { s.openInTheBrowser(u.optString("url")) }
                else ->
                    v.button(s.tr("Disiscriviti"), false, tall = 40) {
                            if (u.optString("kind") == "mail")
                                s.startActivity(
                                    Intent(s, Compose::class.java)
                                        .putExtra("mailto", u.optString("mailto"))
                                        .putExtra("casella", mailbox)
                                )
                            else unsubscribe(x, u, who, k)
                        }
                        .apply { isEnabled = free }
            }
        return v.tab(
            v.row(
                    Avatar(v).apply { putIn(who) },
                    texts.apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) } },
                )
                .apply {
                    accessibilityDelegate = Ui.PUSH
                    setOnClickListener {
                        f.shut()
                        see(mailbox, address)
                    }
                },
            v.row(
                    deed.apply { layoutParams = spot(CORRECT) },
                    View(s).apply { layoutParams = spot(0, 1, 1f) },
                    if (busy == k) v.spinner().apply { layoutParams = spot(v.dp(24), v.dp(24)) }
                    else
                        v.glyph(R.drawable.i_group, s.tr("Non è una newsletter"), inner = 19) { notList(who, k) }
                            .apply {
                                isEnabled = free
                                alpha = if (free) 1f else .4f
                            },
                    v.glyph(R.drawable.i_delete, s.tr("Tutte le sue mail nel cestino"), inner = 19) {
                            emptyInSteps(x, who, k)
                        }
                        .apply {
                            isEnabled = free && complete
                            alpha = if (isEnabled) 1f else .4f
                        },
                )
                .apply {
                    minimumHeight = v.dp(42)
                    layoutParams = spot(above = v.dp(8))
                },
        )
    }

    private fun <T> perform(k: String, job: () -> T, done: (T) -> Unit) {
        busy = k
        redraw()
        s.perform(
            job,
            {
                busy = null
                s.showError(it)
                readFrom()
            },
        ) {
            busy = null
            done(it)
            readFrom()
        }
    }

    private fun notList(who: Person, k: String) =
        s.ask(
            s.tr("Non è una newsletter"),
            who.view + "\n" + s.tr("Vale per tutte le mail di questo mittente"),
            s.tr("Non è una newsletter"),
        ) {
            perform(
                k,
                {
                    Api.text(
                        s,
                        "POST",
                        "/api/categories",
                        JSONObject().put("address", who.address).put("category", "notification"),
                    )
                },
            ) {
                Screen.news()
                s.notice(s.tr("Fatto: vale anche per i prossimi messaggi."))
            }
        }

    private fun unsubscribe(x: JSONObject, u: JSONObject, who: Person, k: String) {
        val m = x.optJSONObject("message") ?: return
        s.ask(
            s.tr("Disiscriviti"),
            s.tr(
                "Chiedere a {0} di non mandarti più i messaggi di {1}? Chi li manda saprà che l’indirizzo è in uso. Se è spam, meglio di no.",
                u.optString("host"),
                who.view,
            ),
            s.tr("Disiscriviti"),
        ) {
            perform(k, { Api.text(s, "POST", "/api/message/unsubscribe", m, 60_000) }) {
                s.notice(s.tr("Richiesta accettata. Può servire qualche giorno perché smettano."))
            }
        }
    }

    private fun emptyInSteps(x: JSONObject, who: Person, k: String) {
        val n = x.optInt("count")
        val question =
            (if (n == 1) s.tr("Spostare nel cestino l’unica mail di {0}?", who.view)
            else s.tr("Spostare nel cestino tutte le {0} mail di {1}?", num(n), who.view)) +
                if (!x.isNull("unsubscribe") && x.isNull("unsubscribedAt"))
                    " " + s.tr("Non ti disiscrive: se vuoi anche quello, fallo prima.")
                else ""
        s.ask(s.tr("Tutte le sue mail nel cestino"), question, s.tr("Sposta nel cestino"), true) {
            perform(
                k,
                {
                    val undo = ArrayList<JSONObject>()
                    var moveSteps = 0
                    while (true) {
                        val r =
                            Api.obj(
                                s,
                                "POST",
                                "/api/subscriptions/trash",
                                JSONObject()
                                    .put("accountId", x.optString("accountId"))
                                    .put("address", x.optString("address")),
                                120_000,
                            )
                        undo += r.optJSONArray("undo").subjects()
                        moveSteps += r.optInt("moved")
                        if (r.optInt("moved") == 0 || r.optInt("remaining") == 0) break
                    }
                    undo to moveSteps
                },
            ) { (undo, moveSteps) ->
                if (moveSteps > 0)
                    Actions.after(
                        s,
                        if (moveSteps == 1) s.tr("Una mail nel cestino")
                        else s.tr("{0} mail nel cestino", num(moveSteps)),
                        undo,
                    )
            }
        }
    }

    internal companion object {
        private const val MAXIMUM = 300

        /** Senders have a few days to stop; if they still write after that, one can ask again. */
        private fun writesAgain(x: JSONObject) =
            instant(x.str("last")) - instant(x.str("unsubscribedAt")) > 3 * DateUtils.DAY_IN_MILLIS

        /** Whoever was asked to stop leaves this page; their mail stays where it is. */
        fun stays(x: JSONObject) = x.str("unsubscribedAt") == null || writesAgain(x)
    }
}
