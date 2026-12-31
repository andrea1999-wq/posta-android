package it.posta.app

import android.text.InputFilter
import android.text.InputType
import android.view.*
import android.widget.LinearLayout
import java.time.LocalDate
import org.json.*

/**
 * The automatic answer while away, in the section "Risposte" of the settings: the server sends it, with Posta closed
 * too. As AwayForm.tsx on the site.
 */
internal class Away(private val s: SettingsScreen, place: LinearLayout) {
    private val v = s.v
    private val view = v.stack(0).also(place::addView)
    private var all = JSONObject()
    private var on = false
    private var from: LocalDate? = null
    private var until: LocalDate? = null
    /** Empty: every mailbox. */
    private var accounts = emptyList<String>()
    /** What is being typed stays, while the rest is drawn again. */
    private val subject =
        v.inputField(
                s.tr("Vuoto: “Risposta automatica” e l’oggetto del messaggio"),
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            )
            .apply {
                isSingleLine = true
                contentDescription = s.tr("Oggetto")
                filters = arrayOf(InputFilter.LengthFilter(200))
            }
    private val text =
        v.inputField(
                s.tr("Grazie del messaggio. Sono via fino al 7 gennaio; per le urgenze scrivi a…"),
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            )
            .apply {
                minLines = 4
                gravity = Gravity.TOP
                contentDescription = s.tr("Testo")
                filters = arrayOf(InputFilter.LengthFilter(5000))
            }

    init {
        s.perform({ Api.obj(s, "GET", "/api/away") }) { take(it) }
    }

    private fun take(d: JSONObject) {
        all = d
        val own = d.optJSONObject("own") ?: JSONObject()
        on = own.optBoolean("on")
        from = day(own.str("from"))
        until = day(own.str("until"))
        accounts = own.optJSONArray("accounts").strings()
        subject.setText(own.optString("subject"))
        text.setText(own.optString("text"))
        redraw()
    }

    private fun name(id: String) = Mail.mailboxes.find { it.id == id }?.let { it.label.ifBlank { it.email } }.orEmpty()

    private fun gap(x: View) = x.apply { layoutParams = spot(above = v.dp(10)) }

    private fun redraw() {
        for (x in listOf(subject, text)) (x.parent as? ViewGroup)?.removeView(x)
        view.removeAllViews()
        val c = v.tab(v.caption(s.tr("Quando sei via"), 17, true).apply { layoutParams = spot(below = v.dp(10)) })
        val active = all.optJSONArray("active").subjects()
        val who = active.map { name(it.optString("accountId")) }.filter { it.isNotEmpty() }
        if (who.isNotEmpty())
            c.addView(
                v.note(
                    R.drawable.i_palm,
                    s.tr("Oggi rispondono da sole: {0}", who.joinToString(", ")),
                    hue = v.col.accent,
                )
            )
        for (x in all.optJSONArray("office").subjects()) if (
            active.any { it.optBoolean("office") && it.optString("accountId") == x.optString("accountId") }
        )
            c.addView(
                v.explain(
                        s.tr(
                            "Per {0} l’ha accesa chi gestisce il server ({1}). Se accendi la tua, vale la tua.",
                            name(x.optString("accountId")),
                            x.optJSONObject("away").let { a ->
                                period(a?.str("from")?.let(::dayText), a?.str("until")?.let(::dayText), s::tr)
                            },
                        )
                    )
                    .apply { layoutParams = spot(below = v.dp(10)) }
            )
        c.addView(v.chosen(s.tr("Rispondi in automatico"), on) { on = it })
        c.addView(
            gap(
                v.row(
                    dayField(s.tr("Primo giorno"), from) { from = it }
                        .apply { layoutParams = spot(0, bulk = 1f).apply { marginEnd = v.dp(10) } },
                    dayField(s.tr("Ultimo giorno"), until) { until = it }.apply { layoutParams = spot(0, bulk = 1f) },
                )
            )
        )
        c.addView(v.labelOf(s.tr("Oggetto")).apply { layoutParams = spot(above = v.dp(14), below = v.dp(8)) })
        c.addView(subject)
        c.addView(v.labelOf(s.tr("Testo")).apply { layoutParams = spot(above = v.dp(14), below = v.dp(8)) })
        c.addView(text)
        if (Mail.mailboxes.size > 1) {
            c.addView(
                gap(
                    v.chosen(s.tr("Tutte le caselle"), accounts.isEmpty()) { yes ->
                        accounts = if (yes) emptyList() else Mail.mailboxes.map { it.id }
                        redraw()
                    }
                )
            )
            if (accounts.isNotEmpty())
                for (m in Mail.mailboxes) c.addView(
                    v.chosen(name(m.id), m.id in accounts) { yes ->
                        accounts = if (yes) accounts + m.id else accounts - m.id
                        if (accounts.isEmpty()) redraw()
                    }
                )
        }
        c.addView(gap(v.button(s.tr("Salva")) { save() }))
        c.addView(
            v.explain(
                s.tr(
                    "Risponde una volta sola a ogni persona, anche con Posta chiusa. Mai a newsletter, liste, programmi e a chi ti scrive in copia nascosta."
                )
            )
        )
        view.addView(c)
    }

    /** One day, or none: no limit on that side. */
    private fun dayField(label: String, now: LocalDate?, change: (LocalDate?) -> Unit) =
        v.stack(
            0,
            v.labelOf(label),
            v.dropdown(now?.let { When.formatted(s, "dMMMyyyy", it) } ?: s.tr("Senza limite"), label) {
                val pick = {
                    s.chooseDay(now ?: from ?: LocalDate.now()) {
                        change(it)
                        redraw()
                    }
                }
                if (now == null) pick()
                else
                    s.choose(
                        label,
                        listOf(
                            Screen.Entry(s.tr("Scegli il giorno"), R.drawable.i_calendar) { pick() },
                            Screen.Entry(s.tr("Senza limite"), R.drawable.i_close) {
                                change(null)
                                redraw()
                            },
                        ),
                    )
            },
        )

    private fun dayText(d: String) = day(d)?.let { When.formatted(s, "dMMMyyyy", it) }

    private fun save() {
        s.hideKeyboard()
        val body =
            JSONObject()
                .put("on", on)
                .put("from", from?.toString() ?: JSONObject.NULL)
                .put("until", until?.toString() ?: JSONObject.NULL)
                .put("subject", subject.text.toString().trim())
                .put("text", text.text.toString())
                .put("accounts", JSONArray(accounts))
        s.perform({ Api.obj(s, "PUT", "/api/away", body) }) {
            take(it)
            s.notice(s.tr("Salvata§risposta"))
        }
    }

    internal companion object {
        fun day(t: String?): LocalDate? =
            try {
                t?.let(LocalDate::parse)
            } catch (e: java.time.DateTimeException) {
                null
            }

        /** When it holds, in a few words. */
        fun period(from: String?, until: String?, words: (String, Array<out Any?>) -> String): String {
            fun tr(k: String, vararg x: Any?) = words(k, x)
            return when {
                from == null && until == null -> tr("finché non la spegni")
                from == null -> tr("fino al {0}", until)
                until == null -> tr("dal {0}", from)
                else -> tr("dal {0} al {1}", from, until)
            }
        }
    }
}
