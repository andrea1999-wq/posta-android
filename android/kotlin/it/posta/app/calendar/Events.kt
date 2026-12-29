package it.posta.app

import java.time.*
import java.time.temporal.ChronoUnit
import org.json.*

internal class Guest(val label: String, val address: String, /** accepted, declined, tentative or waiting. */ val state: String)
/** Una voce del calendario, come la dà il server; quelle che si ripetono arrivano già una per volta. */
internal class Event(j: JSONObject) {
    val calendar: String = j.getString("calendarId"); val href: String = j.optString("href"); val etag = j.str("etag"); val startOf: String = j.getString("start"); val ending: String = j.getString("end")
    val heading: String = j.optString("title"); val whole = j.optBoolean("allDay"); val locationOf: String = j.optString("location"); val noteList: String = j.optString("description")
    val change = j.optBoolean("editable"); val maybe = j.optBoolean("tentative"); val itRepeats = j.optBoolean("recurring"); val repeatOf = j.str("repeat"); val untilTo = j.str("repeatUntil"); val time = j.str("recurrenceId")
    val organize = j.str("organizer"); val guests = j.optJSONArray("attendees").strings()
    /** Who is invited and what they answered: older servers only give the addresses. */
    val answers = j.optJSONArray("guests").subjects().map { Guest(it.optString("name"), it.optString("address"), it.optString("state")) }
    val reminders = j.optJSONArray("reminders").numbers(); /** The online meeting. */ val join = j.str("join")
    val from: ZonedDateTime get() = Instant.parse(startOf).atZone(ZoneId.systemDefault())
    val a: ZonedDateTime get() = Instant.parse(ending).atZone(ZoneId.systemDefault())
    /** Primo e ultimo giorno occupati. */
    val days: Pair<LocalDate, LocalDate> by lazy {
        if (whole) { val p = LocalDate.parse(startOf.take(10)); val u = LocalDate.parse(ending.take(10)).minusDays(1); p to maxOf(p, u) }
        // Chi finisce a mezzanotte non occupa il giorno dopo.
        else from.toLocalDate() to maxOf(from, a.minusNanos(1_000_000)).toLocalDate()
    }
    /** The same event some days and minutes later, by the clock on the wall; one of a whole day only moves by days. */
    fun moved(d: Long, minutes: Long): EventForm {
        val m = EventForm.of(this); val at = m.fromThe.atTime(m.atFrom).plusDays(d).plusMinutes(if (whole) 0 else minutes)
        return m.withStart(at.toLocalDate(), at.toLocalTime())
    }
    fun targetSpot(): JSONObject = JSONObject().put("calendarId", calendar).put("href", href).put("etag", etag ?: JSONObject.NULL).put("recurrenceId", time ?: JSONObject.NULL).put("occurrence", startOf)
}

/** Conti del calendario, gli stessi di web/src/calendar/calendar.ts. */
internal object Days {
    /** La settimana comincia di lunedì. */
    fun monday(g: LocalDate): LocalDate = g.minusDays(g.dayOfWeek.value - 1L)
    fun row(from: LocalDate, n: Int) = (0 until n).map { from.plusDays(it.toLong()) }
    /** Le settimane intere che coprono il mese. */
    fun monthOf(g: LocalDate): List<LocalDate> { val from = monday(g.withDayOfMonth(1)); val ending = g.withDayOfMonth(g.lengthOfMonth()); val n = ChronoUnit.DAYS.between(from, ending).toInt() + 1; return row(from, (n + 6) / 7 * 7) }
    /** Gli eventi di un giorno: prima quelli di tutto il giorno, poi per ora. */
    fun events(l: List<Event>, g: LocalDate) = l.filter { g in it.days.first..it.days.second }.sortedWith(compareBy({ !it.whole }, { it.startOf }, { it.heading }))

    /** Where a dragged event lands: every quarter of an hour, within the day. */
    fun quarter(minutes: Int) = (Math.round(minutes / 15f) * 15).coerceIn(0, 1425)
    class Spot(val event: Event, /** Minuti dall'inizio del giorno. */ val from: Int, val a: Int) { var stack = 0; var columns = 1 }
    /** Eventi a ore di un giorno, affiancati quando si accavallano. */
    fun spots(l: List<Event>, g: LocalDate): List<Spot> {
        fun minutes(t: ZonedDateTime) = t.toLocalDate().let { if (it == g) t.hour * 60 + t.minute else if (it < g) 0 else 1440 }
        val everyone = events(l, g).filter { !it.whole }.map { val from = minutes(it.from); Spot(it, from, minOf(1440, maxOf(minutes(it.a), from + 20))) }.sortedWith(compareBy({ it.from }, { -it.a }))
        var cluster = ArrayList<Spot>(); var ending = 0
        fun shut() { val n = cluster.maxOfOrNull { it.stack + 1 } ?: 0; cluster.forEach { it.columns = n }; cluster = ArrayList() }
        for (p in everyone) {
            if (p.from >= ending) shut()
            val takenOnes = cluster.filter { it.a > p.from }.mapTo(HashSet()) { it.stack }
            while (p.stack in takenOnes) p.stack++
            ending = if (cluster.isEmpty()) p.a else maxOf(ending, p.a)
            cluster += p
        }
        shut(); return everyone
    }
}

/** Il modulo di un evento, come lo si scrive: qui l'ultimo giorno è compreso. `ripeti`: "", daily, weekly, monthly, yearly o custom. */
internal data class EventForm(
    val calendar: String, val heading: String = "", val whole: Boolean = false, val fromThe: LocalDate, val atFrom: LocalTime, val toward: LocalDate, val atA: LocalTime,
    val locationOf: String = "", val noteList: String = "", val repeatOf: String = "", val untilTo: LocalDate? = null,
    /** Minutes before the start. */ val reminders: List<Int> = emptyList(), /** As written in a message, between commas. */ val guests: String = "", /** The mailbox the invitations leave from; empty: the first. */ val sender: String = "",
) {
    /** Spostando l'inizio si sposta anche la fine, così la durata resta. */
    fun withStart(d: LocalDate, h: LocalTime): EventForm {
        if (whole) return copy(fromThe = d, atFrom = h, toward = toward.plusDays(ChronoUnit.DAYS.between(fromThe, d)))
        val lasting = maxOf(Duration.ZERO, Duration.between(fromThe.atTime(atFrom), toward.atTime(atA))); val f = d.atTime(h).plus(lasting)
        return copy(fromThe = d, atFrom = h, toward = f.toLocalDate(), atA = f.toLocalTime())
    }
    /** Che cosa non va, o null. `prima`: com'era, se l'evento c'è già. */
    fun mistake(before: EventForm?): String? = when {
        heading.isBlank() -> "Dai un titolo all’evento."
        if (whole) toward < fromThe else toward.atTime(atA) < fromThe.atTime(atFrom) -> "La fine viene prima dell’inizio."
        before?.repeatOf.isNullOrEmpty() && repeatOf.isNotEmpty() && untilTo != null && untilTo < fromThe -> "La ripetizione finisce prima di cominciare."
        else -> null
    }
    fun json(before: EventForm?, z: ZoneId = ZoneId.systemDefault()): JSONObject {
        fun ist(d: LocalDate, h: LocalTime) = d.atTime(h).atZone(z).toInstant().toString()
        val ruleOf = repeatOf.takeIf { it.isNotEmpty() && it != "custom" }
        val changed = before != null && repeatOf != "custom" && (repeatOf != before.repeatOf || repeatOf.isNotEmpty() && untilTo != before.untilTo)
        return JSONObject().put("title", heading.trim()).put("start", if (whole) fromThe.toString() else ist(fromThe, atFrom)).put("end", if (whole) toward.plusDays(1).toString() else ist(toward, atA)).put("allDay", whole).put("tz", z.id)
            .put("location", locationOf.trim()).put("description", noteList.trim()).put("repeat", ruleOf ?: JSONObject.NULL).put("repeatUntil", if (ruleOf != null && untilTo != null) untilTo.toString() else JSONObject.NULL).apply {
                if (changed) put("changeRepeat", true)
                // What wasn't touched isn't sent: the notices and the guests of other programs stay as they are.
                if (reminders != before?.reminders.orEmpty()) put("reminders", JSONArray(reminders))
                if (guests != before?.guests.orEmpty()) put("guests", if (guests.isBlank()) JSONArray() else JSONArray().put(guests)).put("from", sender)
            }
    }
    companion object {
        /** Oggi si propone la prossima ora intera; gli altri giorni, le nove. */
        fun newer(calendar: String, g: LocalDate, atPresent: LocalDateTime, at: Int? = null): EventForm { val h = at ?: if (g == atPresent.toLocalDate()) minOf(23, atPresent.hour + 1) else 9; val f = g.atTime(h, 0).plusHours(1); return EventForm(calendar, fromThe = g, atFrom = LocalTime.of(h, 0), toward = f.toLocalDate(), atA = f.toLocalTime()) }
        fun of(e: Event): EventForm {
            val (p, u) = e.days; val upTo = e.untilTo?.let { try { LocalDate.parse(it.take(10)) } catch (x: DateTimeException) { null } }
            return if (e.whole) EventForm(e.calendar, e.heading, true, p, LocalTime.of(9, 0), u, LocalTime.of(10, 0), e.locationOf, e.noteList, e.repeatOf ?: "", upTo, e.reminders, written(e))
            else EventForm(e.calendar, e.heading, false, e.from.toLocalDate(), e.from.toLocalTime().withSecond(0).withNano(0), e.a.toLocalDate(), e.a.toLocalTime().withSecond(0).withNano(0), e.locationOf, e.noteList, e.repeatOf ?: "", upTo, e.reminders, written(e))
        }
        private fun written(e: Event) = e.answers.joinToString(", ") { Person(it.label, it.address).whole }
        /** With what a message says; without a day, today and the next hour. */
        fun proposed(j: JSONObject, calendar: String, now: LocalDateTime): EventForm {
            val base = newer(calendar, now.toLocalDate(), now).copy(heading = j.optString("title"), locationOf = j.optString("location"), noteList = j.optString("description"))
            val e = try { of(Event(JSONObject(j.toString()).put("calendarId", calendar)).also { it.days }) } catch (x: DateTimeException) { return base } catch (x: JSONException) { return base }
            return base.copy(whole = e.whole, fromThe = e.fromThe, atFrom = e.atFrom, toward = e.toward, atA = e.atA)
        }
    }
}
