package it.posta.app

import android.widget.LinearLayout
import org.json.JSONObject

/**
 * The reminders of an event, as web/src/calendar/reminders.ts: minutes before the start; of a whole day, before its
 * midnight (negative: during the day itself).
 */
internal object Reminders {
    /** As many as the server keeps. */
    const val MOST = 5
    val TIMED = listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10_080)
    /** At nine in the morning. */
    val WHOLE = listOf(-540, 900, 2340, 9540)

    /**
     * What the server knows of these notices; null with an older one, which has no reminders and no invitations either.
     */
    val alerts: JSONObject?
        get() = Mail.prefs.optJSONObject("calendarAlerts")

    /** Those of a new event, chosen in the settings. */
    fun usual(whole: Boolean): List<Int> = alerts?.optJSONArray(if (whole) "allDay" else "timed").numbers()

    fun describe(n: Int, whole: Boolean, tr: (String, Array<out Any?>) -> String): String {
        fun t(k: String, vararg x: Any?) = tr(k, x)
        if (whole) {
            // Which midnight it's counted from, and the time after it.
            val days = -Math.floorDiv(-n, 1440)
            val left = days * 1440 - n
            val at = "%02d:%02d".format(left / 60, left % 60)
            return when {
                days <= 0 -> t("Il giorno stesso alle {0}", at)
                days == 1 -> t("Il giorno prima alle {0}", at)
                else -> t("{0} giorni prima alle {1}", days, at)
            }
        }
        return when {
            n == 0 -> t("All'inizio")
            n < 0 -> t("{0} minuti dopo l'inizio", -n)
            n == 1440 -> t("Un giorno prima")
            n % 1440 == 0 -> t("{0} giorni prima", n / 1440)
            n == 60 -> t("Un'ora prima")
            n % 60 == 0 -> t("{0} ore prima", n / 60)
            n == 1 -> t("Un minuto prima")
            else -> t("{0} minuti prima", n)
        }
    }

    /** The rows with those chosen, to take off, and the menu to add one. */
    fun field(s: Screen, whole: Boolean, now: List<Int>, change: (List<Int>) -> Unit): LinearLayout {
        val v = s.v
        val box = v.stack(0)
        var l = now
        fun name(n: Int) = describe(n, whole) { k, x -> s.tr(k, *x) }
        fun draw() {
            box.removeAllViews()
            fun set(newer: List<Int>) {
                l = newer.sorted()
                change(l)
                draw()
            }
            if (l.isNotEmpty())
                box.addView(
                    v.listing(
                        l.map { n ->
                            v.row(
                                v.figure(R.drawable.i_bell, v.col.text2, 17),
                                v.caption(name(n), 15.5).apply { layoutParams = spot(0, bulk = 1f, side = v.dp(11)) },
                                v.glyph(R.drawable.i_close, s.tr("Togli {0}", name(n)), inner = 17) { set(l - n) },
                            )
                        }
                    )
                )
            if (l.size >= MOST) return
            val add = if (l.isEmpty()) s.tr("Nessuno: aggiungine uno…") else s.tr("Aggiungine un altro…")
            box.addView(
                v.dropdown(add, add) {
                    s.choose(
                        add,
                        ((if (whole) WHOLE else TIMED) - l.toSet()).map { n ->
                            Screen.Entry(name(n), R.drawable.i_bell) { set(l + n) }
                        },
                    )
                }
            )
        }
        draw()
        return box
    }
}

internal fun org.json.JSONArray?.numbers(): List<Int> =
    if (this == null) emptyList() else (0 until length()).map { getInt(it) }
