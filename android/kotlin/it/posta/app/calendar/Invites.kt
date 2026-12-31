package it.posta.app

import android.widget.LinearLayout
import java.time.ZoneId
import org.json.*

/**
 * The appointments attached to a message, as web/src/calendar/invites.ts: when they are, answering whoever invites, and
 * which calendar to keep them in.
 */
internal class Invites(
    private val s: Screen,
    private val q: MailRef,
    attachments: List<JSONObject>,
    private val download: (JSONObject) -> Unit,
) {
    private val v = s.v
    private val col = v.col
    private val words = EventWords(s)
    private val files =
        if (Reminders.alerts == null) emptyList()
        else attachments.filter { isIcs(it.optString("filename"), it.optString("mimeType")) }.take(MOST_FILES)
    private val cards = ArrayList<Card>()
    private var agendas = emptyList<Agenda>()
    val view = v.stack(0)

    /**
     * One file: `store` as the server read it. `said`: what came out of the last thing done, and whether it went wrong.
     */
    private class Card(val file: JSONObject, var store: JSONObject, val place: LinearLayout) {
        var checked = false
        var busy = false
        var said: Pair<String, Boolean>? = null
        val events
            get() = store.optJSONArray("events").subjects()
    }

    /**
     * First what the files say, then whether a calendar already has them. One that can't be read is only an attachment.
     */
    fun look() {
        for (x in files) s.perform({ asked(x, false) }, {}) { j ->
            // The same appointment attached twice shows once.
            fun which(j: JSONObject) =
                j.optJSONArray("events").subjects().map { it.optString("uid") + it.optString("start") }
            if (which(j).isEmpty() || cards.any { which(it.store) == which(j) }) return@perform
            val c = Card(x, j, v.stack(0))
            cards += c
            view.addView(c.place)
            draw(c)
            check(c)
        }
    }

    private fun asked(x: JSONObject, saved: Boolean) =
        Api.obj(
            s,
            "GET",
            "/api/invite?" +
                q.asked +
                "&" +
                (x.str("part")?.let { "part=" + Api.escape(it) } ?: "index=${x.optInt("index")}") +
                "&tz=" +
                Api.escape(ZoneId.systemDefault().id) +
                if (saved) "&saved=1" else "",
            timeout = 60_000,
        )

    private fun check(c: Card) =
        s.perform(
            { EventSheet.calendarsIn(Api.listing(s, "/api/calendars")) to asked(c.file, true) },
            {
                c.checked = true
                draw(c)
            },
        ) { (l, j) ->
            agendas = l.filter { it.writable }
            c.store = j
            c.checked = true
            draw(c)
        }

    // ---- how it looks ------------------------------------------------------------------------------------

    private fun moment(j: JSONObject) =
        try {
            words.whenIs(Event(JSONObject(j.toString()).put("calendarId", "")))
        } catch (e: java.time.DateTimeException) {
            ""
        } catch (e: JSONException) {
            ""
        }

    private fun replied(g: JSONObject): String {
        val who = g.optString("name").ifBlank { g.optString("address") }
        return when (g.optString("state")) {
            "accepted" -> s.tr("{0} ci sarà", who)
            "declined" -> s.tr("{0} non ci sarà", who)
            else -> s.tr("{0} forse ci sarà", who)
        }
    }

    private fun eventView(e: JSONObject): LinearLayout {
        val b = v.stack(0, v.caption(words.title(e.optString("title")), 15.5, true))
        val saved = e.optJSONObject("saved")
        val reply = e.optJSONObject("reply")
        val off = e.optBoolean("cancelled")
        fun line(t: String) = b.addView(v.caption(t, 14, hue = col.text2))
        line(moment(e) + if (e.optBoolean("recurring")) " · " + s.tr("si ripete") else "")
        val location = e.optString("location")
        if (location.isNotBlank() && location != e.str("join")) line(location)
        if (reply != null) line(replied(reply))
        if (off) line(s.tr("Annullato da chi l'ha mandato."))
        else if (saved != null && !saved.optBoolean("same") && reply == null)
            line(s.tr("In {0} è segnato così: {1}", saved.optString("calendar"), moment(saved)))
        val links =
            if (off || reply != null) emptyList()
            else
                listOfNotNull(
                    e.str("join")?.let { u ->
                        v.button(s.tr("Partecipa"), false, R.drawable.i_video, tall = 38) { s.openInTheBrowser(u) }
                    },
                    Places.map(location)?.let { u ->
                        v.button(s.tr("Apri in Google Maps"), false, R.drawable.i_place, tall = 38) {
                            s.openInTheBrowser(u)
                        }
                    },
                )
        if (links.isNotEmpty()) b.addView(SideBySide(v, links).apply { layoutParams = spot(above = v.dp(7)) })
        return b.apply { layoutParams = spot(below = v.dp(6)) }
    }

    private fun draw(c: Card) {
        val l = c.events
        val left = left(l)
        val asks = l.find { it.optBoolean("asks") }
        val off = l.all { it.optBoolean("cancelled") }
        val inner = v.stack(0).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(11) } }
        l.take(SHOWN).forEach { inner.addView(eventView(it)) }
        if (l.size > SHOWN) inner.addView(v.explain(s.tr("e altri {0}", l.size - SHOWN)))
        val names =
            l.filter { !it.optBoolean("cancelled") }
                .mapNotNull { it.optJSONObject("saved")?.optString("calendar") }
                .distinct()
        val said =
            c.said
                ?: if (left == null && names.isNotEmpty()) s.tr("È già in {0}", names.joinToString(", ")) to false
                else null
        if (said != null) inner.addView(v.caption(said.first, 14, true, if (said.second) col.danger else col.success))
        val push = ArrayList<android.view.View>()
        var alone: android.view.View? = null
        if (c.busy) inner.addView(v.explain(s.tr("Un momento…")))
        else {
            if (asks != null)
                for ((k, n) in
                    listOf("accepted" to s.tr("Sì"), "tentative" to s.tr("Forse"), "declined" to s.tr("No"))) push +=
                    v.button(n, asks.optString("answer") == k, tall = 40) { answer(c, asks, k) }
            val add =
                when (left) {
                    "add" -> if (asks != null) s.tr("Aggiungi senza rispondere") else s.tr("Aggiungi al calendario")
                    "reply" -> s.tr("Segna nel calendario")
                    "update" -> s.tr("Aggiorna nel calendario")
                    "remove" -> s.tr("Togli dal calendario")
                    else -> null
                }
            if (add != null && (c.checked || left == "add")) alone = v.button(add, false, tall = 40) { put(c, left!!) }
        }
        // Next to the three answers it would squeeze them.
        for (row in listOf(push, listOfNotNull(alone))) if (row.isNotEmpty())
            inner.addView(SideBySide(v, row).apply { layoutParams = spot(above = v.dp(8)) })
        c.place.removeAllViews()
        c.place.addView(
            v.row(v.figure(R.drawable.i_calendar, if (off) col.danger else col.accent, 20), inner).apply {
                gravity = android.view.Gravity.TOP
                background = v.rounded(col.active, 18)
                setPadding(v.dp(14), v.dp(13), v.dp(14), v.dp(13))
                layoutParams = spot(below = v.dp(12))
                accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        )
    }

    // ---- what it does ------------------------------------------------------------------------------------

    /** Where the settings say to put them; null: to be asked, also when the calendar chosen is no longer there. */
    private fun target() = Mail.prefs.optString("inviteTarget").takeIf { t -> t == APP || agendas.any { it.id == t } }

    private fun choose(none: String, done: (String?) -> Unit) =
        s.choose(
            s.tr("Dove lo metto?"),
            agendas.map { a -> Screen.Entry(a.label, R.drawable.i_calendar, shade = a.hue) { done(a.id) } } +
                Screen.Entry(none) { done(null) },
        )

    private fun put(c: Card, left: String) {
        // Those already in a calendar stay there: nothing to choose.
        if (left != "add") return keep(c, "")
        val usual = target() ?: if (agendas.isEmpty() && c.checked) APP else null
        if (usual != null) keep(c, usual) else choose(s.tr("Un'altra app")) { keep(c, it ?: APP) }
    }

    /** Yes and maybe go in the calendar too: where it already is, the usual one, the only one, or ask. */
    private fun answer(c: Card, e: JSONObject, how: String) {
        val there =
            e.optJSONObject("saved")?.str("calendarId") ?: target()?.takeIf { it != APP } ?: agendas.singleOrNull()?.id
        if (how == "declined" || agendas.isEmpty()) reply(c, how, null)
        else if (there != null) reply(c, how, there)
        else choose(s.tr("In nessuno, rispondi soltanto")) { reply(c, how, it) }
    }

    private fun message(c: Card) =
        q.json().put("tz", ZoneId.systemDefault().id).apply {
            c.file.str("part")?.let { put("part", it) } ?: put("index", c.file.optInt("index"))
        }

    private fun keep(c: Card, calendar: String) {
        if (calendar == APP) {
            download(c.file)
            c.said = s.tr("Scaricato: aprilo per aggiungerlo all'altra app.") to false
            draw(c)
            return
        }
        send(c, "/api/invite", JSONObject().put("calendarId", calendar)) { j ->
            s.tr(
                if (j.optInt("added") > 0) "Aggiunto al calendario"
                else if (j.optInt("updated") > 0) "Aggiornato nel calendario"
                else if (j.optInt("removed") > 0) "Tolto dal calendario" else "Nel calendario non c'era: niente da fare"
            )
        }
    }

    private fun reply(c: Card, how: String, calendar: String?) =
        send(c, "/api/invite/answer", JSONObject().put("answer", how).put("calendarId", calendar ?: JSONObject.NULL)) {
            s.tr("Risposta inviata")
        }

    private fun send(c: Card, route: String, body: JSONObject, said: (JSONObject) -> String) {
        c.busy = true
        c.said = null
        draw(c)
        s.perform(
            {
                Api.text(s, "POST", route, body.put("message", message(c)), 60_000).let {
                    if (it.isBlank()) JSONObject() else JSONObject(it)
                }
            },
            {
                c.busy = false
                c.said = Api.explain(s, it) to true
                draw(c)
            },
        ) {
            c.busy = false
            c.said = said(it) to false
            draw(c)
            check(c)
        }
    }

    companion object {
        private const val APP = "app"
        /** Of a message: beyond this many files they are only downloaded. */
        private const val MOST_FILES = 5
        /** Appointments of the same file shown one by one. */
        private const val SHOWN = 3

        /** As on the server (format/received.rs). */
        fun isIcs(label: String, kind: String) =
            kind == "text/calendar" || kind == "application/ics" || label.endsWith(".ics", true)

        /** What is left to do with the appointments of a file: add, update, remove, reply or nothing. */
        fun left(l: List<JSONObject>): String? {
            fun JSONObject.off() = optBoolean("cancelled")
            fun JSONObject.saved() = optJSONObject("saved")
            fun JSONObject.changed() = saved()?.optBoolean("same") == false
            fun JSONObject.reply() = optJSONObject("reply")
            return when {
                // Someone's answer: it's written next to their name, if it's one of our events.
                l.any { it.reply() != null } -> if (l.any { it.reply() != null && it.changed() }) "reply" else null
                l.any { !it.off() && it.saved() == null } -> "add"
                l.any { !it.off() && it.changed() } -> "update"
                l.any { it.off() && it.saved() != null } -> "remove"
                else -> null
            }
        }

        /** An event out of what a message says: day, time and place, to look at before saving. */
        fun eventFrom(s: Screen, q: MailRef) {
            s.notice(s.tr("Cerco giorno e ora nel messaggio…"))
            s.perform({
                Api.listing(s, "/api/calendars") to
                    Api.obj(
                        s,
                        "GET",
                        "/api/message/event?" + q.asked + "&tz=" + Api.escape(ZoneId.systemDefault().id),
                        timeout = 60_000,
                    )
            }) { (l, j) ->
                val made =
                    EventSheet(s, l) { t, _ -> s.notice(t) }
                        .newEvent { EventForm.proposed(j, it, java.time.LocalDateTime.now()) }
                if (!made) s.notice(s.tr("Per creare un evento collega prima un calendario, dal menu Calendario."))
            }
        }
    }
}
