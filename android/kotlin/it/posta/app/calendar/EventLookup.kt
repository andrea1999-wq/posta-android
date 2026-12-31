package it.posta.app

import java.time.ZoneId
import org.json.JSONObject

/** The search among the events, from a year ago to a year from now. */
internal class EventLookup(s: Screen, sources: List<JSONObject>, openUp: (Event) -> Unit) {
    init {
        val v = s.v
        val f = Sheet(s, s.tr("Cerca negli eventi"), whole = true, grey = false)
        val found = v.stack(0)
        val words = EventWords(s)
        val agendas = EventSheet.calendarsIn(sources)
        var turn = 0
        val field = v.search(s.tr("Scrivi un titolo, un luogo o una persona."), v.col.veil)
        fun say(t: String) {
            found.removeAllViews()
            found.addView(v.explain(t))
        }
        fun look() {
            val q = field.text.toString().trim()
            if (q.isEmpty()) return
            val n = ++turn
            s.hideKeyboard()
            found.removeAllViews()
            found.addView(v.spin())
            s.perform(
                {
                    Api.obj(
                        s,
                        "GET",
                        "/api/events/search?q=${Api.escape(q)}&tz=${Api.escape(ZoneId.systemDefault().id)}",
                        timeout = 60_000,
                    )
                },
                { if (n == turn) say(Api.explain(s, it)) },
            ) { j ->
                if (n != turn || !f.isOpen) return@perform
                val l = j.optJSONArray("events").subjects().map(::Event)
                if (l.isEmpty()) return@perform say(s.tr("Nessun evento con queste parole."))
                found.removeAllViews()
                for (e in l) found.addView(
                    v.row(
                            android.view.View(s).apply {
                                background = v.rounded(agendas.find { it.id == e.calendar }?.hue ?: v.col.muted, 2)
                                layoutParams = spot(v.dp(4), v.dp(38))
                            },
                            v.stack(
                                    0,
                                    v.caption(words.title(e.heading), 15.5, true, rows = 1),
                                    v.caption(
                                        words.whenIs(e) + if (e.location.isBlank()) "" else " · " + e.location,
                                        13,
                                        hue = v.col.text2,
                                        rows = 2,
                                    ),
                                )
                                .apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) } },
                        )
                        .apply {
                            background = v.tap(null, 14)
                            setPadding(0, v.dp(8), 0, v.dp(8))
                            accessibilityDelegate = Ui.PUSH
                            setOnClickListener { openUp(e) }
                        }
                )
            }
        }
        field.setOnEditorActionListener { _, _, _ ->
            look()
            true
        }
        f.head.addView(field, spot(below = v.dp(12)))
        f.body.addView(found)
        f.push(v.button(s.tr("Cerca"), perform = ::look))
        f.openUp()
        field.requestFocus()
    }
}
