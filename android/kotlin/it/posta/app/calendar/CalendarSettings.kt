package it.posta.app

import android.view.View
import android.widget.LinearLayout
import org.json.*

/**
 * The section "Calendario" of the settings: the notices of the appointments, apart from those of the mail, and where
 * the invitations go.
 */
internal class CalendarSettings(private val s: Screen, private val place: LinearLayout) {
    private val v = s.v
    private var agendas = emptyList<Agenda>()

    init {
        redraw()
        s.perform({ EventSheet.calendarsIn(Api.listing(s, "/api/calendars")) }, {}) {
            agendas = it
            if (place.isAttachedToWindow) redraw()
        }
    }

    private fun change(k: String, x: Any) =
        Preferences.change(s, "calendarAlerts", JSONObject((Reminders.alerts ?: JSONObject()).toString()).put(k, x)) {
            redraw()
        }

    private fun <T> choice(label: String, now: T, l: List<Pair<T, String>>, change: (T) -> Unit): Array<View> =
        arrayOf(
            v.labelOf(label),
            v.dropdown(l.find { it.first == now }?.second ?: l[0].second, label) {
                s.choose(label, l.map { (k, n) -> Screen.Entry(n, chosen = k == now) { change(k) } })
            },
        )

    private fun redraw() {
        val a = Reminders.alerts ?: return
        place.removeAllViews()
        v.labels = null
        fun box(vararg x: View) = place.addView(v.tab(*x))
        box(
            v.labelOf(s.tr("Su questo dispositivo")),
            v.chosen(s.tr("Avvisami degli appuntamenti"), Store.appointments(s)) { yes ->
                Store.of(s).edit().putBoolean("avvisiCalendario", yes).commit()
                Notices.wake(s)
            },
            v.explain(s.tr("Arrivano anche ad app chiusa. Non dipendono dalle notifiche della posta.")),
        )
        val on = a.optBoolean("enabled")
        box(
            v.labelOf(s.tr("Su tutti i dispositivi")),
            v.chosen(s.tr("Avvisi degli appuntamenti"), on) { change("enabled", it) },
            v.explain(s.tr("Spenti qui, non arrivano da nessuna parte.")),
            *if (!on) emptyArray()
            else
                choice(
                    s.tr("Cosa mostrano"),
                    a.optString("content"),
                    listOf(
                        "full" to s.tr("Titolo, ora e luogo"),
                        "minimal" to s.tr("Con privacy: solo “Appuntamento” e fra quanto"),
                    ),
                ) {
                    change("content", it)
                },
        )
        if (on) {
            box(
                v.labelOf(s.tr("Promemoria dei nuovi eventi")),
                Reminders.field(s, false, Reminders.usual(false)) { change("timed", JSONArray(it)) },
                v.labelOf(s.tr("Se durano tutto il giorno")).apply {
                    layoutParams = spot(above = v.dp(14), below = v.dp(7))
                },
                Reminders.field(s, true, Reminders.usual(true)) { change("allDay", JSONArray(it)) },
                v.chosen(s.tr("Usali anche per gli eventi senza promemoria"), a.optBoolean("forAll")) {
                    change("forAll", it)
                },
                v.explain(
                    s.tr(
                        "Per quelli creati altrove, per esempio in Google Calendar o in un calendario che si può solo leggere."
                    )
                ),
            )
            val muted = a.optJSONArray("muted").strings()
            if (agendas.isNotEmpty())
                box(
                    v.labelOf(s.tr("Quali calendari avvisano")),
                    *agendas
                        .map { x ->
                            v.chosen(x.label, x.id !in muted) { yes ->
                                change("muted", JSONArray(if (yes) muted - x.id else muted + x.id))
                            }
                        }
                        .toTypedArray(),
                    v.explain(s.tr("Un calendario nascosto non avvisa comunque.")),
                )
            box(
                *choice(
                    s.tr("Se il server era spento, avvisa in ritardo fino a"),
                    a.optInt("lateMinutes", 15),
                    offered(LATE, a.optInt("lateMinutes", 15)).map {
                        it to if (it == 0) s.tr("Mai in ritardo") else minutes(it)
                    },
                ) {
                    change("lateMinutes", it)
                },
                *choice(
                    s.tr("Rileggi i calendari ogni"),
                    a.optInt("refreshMinutes", 10),
                    offered(REFRESH, a.optInt("refreshMinutes", 10)).map { it to minutes(it) },
                ) {
                    change("refreshMinutes", it)
                },
            )
        }
        val target =
            listOf("" to s.tr("Chiedi ogni volta")) +
                agendas.filter { it.writable }.map { it.id to it.label } +
                ("app" to s.tr("Un'altra app"))
        box(
            *choice(
                s.tr("Gli appuntamenti ricevuti per posta vanno in"),
                Mail.prefs.optString("inviteTarget"),
                target,
            ) {
                Preferences.change(s, "inviteTarget", it) { redraw() }
            }
        )
    }

    private fun minutes(n: Int) =
        when {
            n == 60 -> s.tr("Un'ora")
            n == 1440 -> s.tr("Un giorno")
            n < 60 -> s.tr("{0} minuti", n)
            else -> s.tr("{0} ore", n / 60)
        }

    companion object {
        val LATE = listOf(0, 15, 60, 240, 1440)
        val REFRESH = listOf(5, 10, 15, 30, 60, 120)

        /** Those offered, plus the one in use if it came from elsewhere. */
        fun offered(l: List<Int>, now: Int) = (l + now).distinct().sorted()
    }
}
