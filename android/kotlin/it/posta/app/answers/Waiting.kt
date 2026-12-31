package it.posta.app

import android.net.Uri
import java.time.Instant
import org.json.*

/**
 * The messages sent that nobody has answered yet: their page, reached from the menu, and after how many days to be
 * told. As AwaitedDialog.tsx on the site.
 */
internal class Waiting(private val s: MainActivity) {
    private val v = s.v
    private val f = Sheet(s, s.tr("Aspetto risposta"), whole = true)

    init {
        redraw()
        f.openUp()
        s.perform({ ask(s) }, ::fail) { renew(it) }
    }

    private fun fail(e: Exception) {
        if (f.isOpen) f.mistake(Api.explain(s, e))
    }

    private fun renew(l: List<JSONObject>) {
        Mail.awaited = l
        s.drawFolders()
        if (f.isOpen) redraw()
    }

    private fun redraw() {
        f.emptyOut()
        f.body.addView(
            v.explain(
                    s.tr(
                        "I messaggi spediti con la clessidra. Quando qualcuno risponde escono da soli da questo elenco; le risposte automatiche non contano."
                    )
                )
                .apply { layoutParams = spot(side = v.dp(8), below = v.dp(12)) }
        )
        if (Mail.awaited.isEmpty())
            f.body.addView(
                v.emptyOne(
                    R.drawable.i_hourglass,
                    s.tr("Non aspetti nessuna risposta. Per farlo tocca la clessidra mentre scrivi un messaggio."),
                )
            )
        for (x in Mail.awaited.take(MOST)) f.body.addView(item(x))
    }

    private fun item(x: JSONObject): android.view.View {
        val late = x.optBoolean("late")
        val until = When.returning(s, instant(x.str("until")))
        val path = "/api/awaited/" + Api.escape(x.getString("id"))
        val under =
            listOfNotNull(
                    s.tr("A {0}", x.people("to").joinToString(", ") { it.view }),
                    When.list(s, instant(x.str("sentAt"))),
                    Mail.mailboxes.takeIf { it.size > 1 }?.find { it.id == x.optString("accountId") }?.label,
                )
                .filter { it.isNotEmpty() }
        val c =
            v.tab(
                v.caption(x.optString("subject").ifBlank { s.tr("(senza oggetto)") }, 17, true, rows = 2),
                v.caption(under.joinToString(" · "), 14, hue = v.col.muted).apply {
                    layoutParams = spot(above = v.dp(3))
                },
                v.caption(
                        if (late) s.tr("Nessuno ha risposto entro {0}", until) else s.tr("Ti avviso {0}", until),
                        14,
                        true,
                        if (late) v.col.danger else v.col.text2,
                    )
                    .apply { layoutParams = spot(above = v.dp(8)) },
                SideBySide(
                        v,
                        listOf(
                            v.button(s.tr("Aspetta ancora"), false, tall = 42) { later(path) },
                            v.button(s.tr("Non aspettare più"), false, tall = 42) { change("DELETE", path) },
                        ),
                    )
                    .apply { layoutParams = spot(above = v.dp(10)) },
            )
        c.background = v.tap(c.background, 24)
        c.accessibilityDelegate = Ui.PUSH
        c.setOnClickListener {
            s.perform({ Net.route(Api.obj(s, "GET", "$path/open").optString("url"))!! }) {
                f.shut()
                s.go(Uri.parse("https://x$it"))
            }
        }
        return c
    }

    private fun later(path: String) =
        s.choose(
            s.tr("Quanto aspettare ancora?"),
            DAYS.map { n ->
                Screen.Entry(daysName(n, s::tr), R.drawable.i_clock) {
                    change("PUT", path, JSONObject().put("until", answerBy(System.currentTimeMillis(), n)))
                }
            },
        )

    /** The server answers with those still waiting. */
    private fun change(how: String, path: String, body: JSONObject? = null) =
        s.perform({ Api.obj(s, how, path, body).optJSONArray("messages").subjects() }) { renew(it) }

    internal companion object {
        private const val MOST = 300
        private const val DAY = 86_400_000L
        val DAYS = listOf(1, 2, 3, 7, 14)
        /**
         * An older server has none of this: ready-made replies, answers awaited, the automatic one, summaries, the
         * settings in a file.
         */
        val known
            get() = Mail.knows("1.30", "99")

        fun ask(s: Screen) = Api.obj(s, "GET", "/api/awaited").optJSONArray("messages").subjects()

        fun daysName(n: Int, words: (String, Array<out Any?>) -> String): String {
            fun tr(k: String, vararg x: Any?) = words(k, x)
            return when (n) {
                1 -> tr("Un giorno")
                7 -> tr("Una settimana")
                14 -> tr("Due settimane")
                else -> tr("{0} giorni", n)
            }
        }

        /** So many days after it leaves. */
        fun answerBy(leaves: Long, days: Int): String? =
            if (days > 0) Instant.ofEpochMilli(leaves + days * DAY).toString() else null
    }
}

/** For the menu: what is awaited, and whether the automatic answer is on today. */
internal fun MainActivity.askAnswers() {
    if (!Waiting.known) return
    perform(
        { Waiting.ask(this) to Api.obj(this, "GET", "/api/away").optJSONArray("active").subjects().isNotEmpty() },
        {},
    ) { (l, away) ->
        val newer = l.toString() != Mail.awaited.toString() || away != Mail.away
        Mail.awaited = l
        Mail.away = away
        if (newer) drawFolders()
    }
}
