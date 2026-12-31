package it.posta.app

import java.time.*
import java.time.temporal.ChronoUnit
import org.json.*

internal class Guest(
    val label: String,
    val address: String,
    /** accepted, declined, tentative or waiting. */
    val state: String,
)

/** A calendar entry, as the server gives it; repeating ones already arrive one at a time. */
internal class Event(j: JSONObject) {
    val calendar: String = j.getString("calendarId")
    val href: String = j.optString("href")
    val etag = j.str("etag")
    val startsAt: String = j.getString("start")
    val ending: String = j.getString("end")
    val heading: String = j.optString("title")
    val whole = j.optBoolean("allDay")
    val location: String = j.optString("location")
    val notes: String = j.optString("description")
    val change = j.optBoolean("editable")
    val maybe = j.optBoolean("tentative")
    val itRepeats = j.optBoolean("recurring")
    val recurrence = j.str("repeat")
    val repeatUntil = j.str("repeatUntil")
    val time = j.str("recurrenceId")
    val organize = j.str("organizer")
    val guests = j.optJSONArray("attendees").strings()
    /** Who is invited and what they answered: older servers only give the addresses. */
    val answers =
        j.optJSONArray("guests").subjects().map {
            Guest(it.optString("name"), it.optString("address"), it.optString("state"))
        }
    val reminders = j.optJSONArray("reminders").numbers()
    /** The online meeting. */
    val join = j.str("join")
    val from: ZonedDateTime
        get() = Instant.parse(startsAt).atZone(ZoneId.systemDefault())

    val a: ZonedDateTime
        get() = Instant.parse(ending).atZone(ZoneId.systemDefault())

    /** First and last day taken up. */
    val days: Pair<LocalDate, LocalDate> by lazy {
        if (whole) {
            val p = LocalDate.parse(startsAt.take(10))
            val u = LocalDate.parse(ending.take(10)).minusDays(1)
            p to maxOf(p, u)
        }
        // What ends at midnight doesn't take up the next day.
        else from.toLocalDate() to maxOf(from, a.minusNanos(1_000_000)).toLocalDate()
    }

    /** The same event some days and minutes later, by the clock on the wall; one of a whole day only moves by days. */
    fun moved(d: Long, minutes: Long): EventForm {
        val m = EventForm.of(this)
        val at = m.fromDay.atTime(m.fromTime).plusDays(d).plusMinutes(if (whole) 0 else minutes)
        return m.withStart(at.toLocalDate(), at.toLocalTime())
    }

    fun targetSpot(): JSONObject =
        JSONObject()
            .put("calendarId", calendar)
            .put("href", href)
            .put("etag", etag ?: JSONObject.NULL)
            .put("recurrenceId", time ?: JSONObject.NULL)
            .put("occurrence", startsAt)
}

/** Calendar arithmetic, the same as web/src/calendar/calendar.ts. */
internal object Days {
    /** The week starts on Monday. */
    fun monday(g: LocalDate): LocalDate = g.minusDays(g.dayOfWeek.value - 1L)

    fun row(from: LocalDate, n: Int) = (0 until n).map { from.plusDays(it.toLong()) }

    /** The whole weeks that cover the month. */
    fun monthOf(g: LocalDate): List<LocalDate> {
        val from = monday(g.withDayOfMonth(1))
        val ending = g.withDayOfMonth(g.lengthOfMonth())
        val n = ChronoUnit.DAYS.between(from, ending).toInt() + 1
        return row(from, (n + 6) / 7 * 7)
    }

    /** A day's events: first the all-day ones, then by time. */
    fun events(l: List<Event>, g: LocalDate) =
        l.filter { g in it.days.first..it.days.second }
            .sortedWith(compareBy({ !it.whole }, { it.startsAt }, { it.heading }))

    /** Where a dragged event lands: every quarter of an hour, within the day. */
    fun quarter(minutes: Int) = (Math.round(minutes / 15f) * 15).coerceIn(0, 1425)

    class Spot(
        val event: Event,
        /** Minutes since the start of the day. */
        val from: Int,
        val a: Int,
    ) {
        var stack = 0
        var columns = 1
    }

    /** A day's timed events, side by side when they overlap. */
    fun spots(l: List<Event>, g: LocalDate): List<Spot> {
        fun minutes(t: ZonedDateTime) =
            t.toLocalDate().let { if (it == g) t.hour * 60 + t.minute else if (it < g) 0 else 1440 }
        val spans =
            events(l, g)
                .filter { !it.whole }
                .map {
                    val from = minutes(it.from)
                    Spot(it, from, minOf(1440, maxOf(minutes(it.a), from + 20)))
                }
                .sortedWith(compareBy({ it.from }, { -it.a }))
        var cluster = ArrayList<Spot>()
        var ending = 0
        fun shut() {
            val n = cluster.maxOfOrNull { it.stack + 1 } ?: 0
            cluster.forEach { it.columns = n }
            cluster = ArrayList()
        }
        for (p in spans) {
            if (p.from >= ending) shut()
            val taken = cluster.filter { it.a > p.from }.mapTo(HashSet()) { it.stack }
            while (p.stack in taken) p.stack++
            ending = if (cluster.isEmpty()) p.a else maxOf(ending, p.a)
            cluster += p
        }
        shut()
        return spans
    }
}

/**
 * The form of an event, as it is written: here the last day is included. `recurrence`: "", daily, weekly, monthly,
 * yearly or custom.
 */
internal data class EventForm(
    val calendar: String,
    val heading: String = "",
    val whole: Boolean = false,
    val fromDay: LocalDate,
    val fromTime: LocalTime,
    val toDay: LocalDate,
    val toTime: LocalTime,
    val location: String = "",
    val notes: String = "",
    val recurrence: String = "",
    val repeatUntil: LocalDate? = null,
    /** Minutes before the start. */
    val reminders: List<Int> = emptyList(),
    /** As written in a message, between commas. */
    val guests: String = "",
    /** The mailbox the invitations leave from; empty: the first. */
    val sender: String = "",
) {
    /** Moving the start moves the end too, so the duration stays. */
    fun withStart(d: LocalDate, h: LocalTime): EventForm {
        if (whole) return copy(fromDay = d, fromTime = h, toDay = toDay.plusDays(ChronoUnit.DAYS.between(fromDay, d)))
        val lasting = maxOf(Duration.ZERO, Duration.between(fromDay.atTime(fromTime), toDay.atTime(toTime)))
        val f = d.atTime(h).plus(lasting)
        return copy(fromDay = d, fromTime = h, toDay = f.toLocalDate(), toTime = f.toLocalTime())
    }

    /** What is wrong, or null. `before`: how it was, if the event already exists. */
    fun mistake(before: EventForm?): String? =
        when {
            heading.isBlank() -> "Dai un titolo all’evento."
            if (whole) toDay < fromDay else toDay.atTime(toTime) < fromDay.atTime(fromTime) ->
                "La fine viene prima dell’inizio."
            before?.recurrence.isNullOrEmpty() &&
                recurrence.isNotEmpty() &&
                repeatUntil != null &&
                repeatUntil < fromDay -> "La ripetizione finisce prima di cominciare."
            else -> null
        }

    fun json(before: EventForm?, z: ZoneId = ZoneId.systemDefault()): JSONObject {
        fun instantOf(d: LocalDate, h: LocalTime) = d.atTime(h).atZone(z).toInstant().toString()
        val rule = recurrence.takeIf { it.isNotEmpty() && it != "custom" }
        val changed =
            before != null &&
                recurrence != "custom" &&
                (recurrence != before.recurrence || recurrence.isNotEmpty() && repeatUntil != before.repeatUntil)
        return JSONObject()
            .put("title", heading.trim())
            .put("start", if (whole) fromDay.toString() else instantOf(fromDay, fromTime))
            .put("end", if (whole) toDay.plusDays(1).toString() else instantOf(toDay, toTime))
            .put("allDay", whole)
            .put("tz", z.id)
            .put("location", location.trim())
            .put("description", notes.trim())
            .put("repeat", rule ?: JSONObject.NULL)
            .put("repeatUntil", if (rule != null && repeatUntil != null) repeatUntil.toString() else JSONObject.NULL)
            .apply {
                if (changed) put("changeRepeat", true)
                // What wasn't touched isn't sent: the notices and the guests of other programs stay as they are.
                if (reminders != before?.reminders.orEmpty()) put("reminders", JSONArray(reminders))
                if (guests != before?.guests.orEmpty())
                    put("guests", if (guests.isBlank()) JSONArray() else JSONArray().put(guests)).put("from", sender)
            }
    }

    companion object {
        /** Today the next full hour is suggested; on other days, nine o'clock. */
        fun newEvent(calendar: String, g: LocalDate, atPresent: LocalDateTime, at: Int? = null): EventForm {
            val h = at ?: if (g == atPresent.toLocalDate()) minOf(23, atPresent.hour + 1) else 9
            val f = g.atTime(h, 0).plusHours(1)
            return EventForm(
                calendar,
                fromDay = g,
                fromTime = LocalTime.of(h, 0),
                toDay = f.toLocalDate(),
                toTime = f.toLocalTime(),
            )
        }

        fun of(e: Event): EventForm {
            val (p, u) = e.days
            val upTo =
                e.repeatUntil?.let {
                    try {
                        LocalDate.parse(it.take(10))
                    } catch (x: DateTimeException) {
                        null
                    }
                }
            return if (e.whole)
                EventForm(
                    e.calendar,
                    e.heading,
                    true,
                    p,
                    LocalTime.of(9, 0),
                    u,
                    LocalTime.of(10, 0),
                    e.location,
                    e.notes,
                    e.recurrence ?: "",
                    upTo,
                    e.reminders,
                    written(e),
                )
            else
                EventForm(
                    e.calendar,
                    e.heading,
                    false,
                    e.from.toLocalDate(),
                    e.from.toLocalTime().withSecond(0).withNano(0),
                    e.a.toLocalDate(),
                    e.a.toLocalTime().withSecond(0).withNano(0),
                    e.location,
                    e.notes,
                    e.recurrence ?: "",
                    upTo,
                    e.reminders,
                    written(e),
                )
        }

        private fun written(e: Event) = e.answers.joinToString(", ") { Person(it.label, it.address).whole }

        /** With what a message says; without a day, today and the next hour. */
        fun proposed(j: JSONObject, calendar: String, now: LocalDateTime): EventForm {
            val base =
                newEvent(calendar, now.toLocalDate(), now)
                    .copy(
                        heading = j.optString("title"),
                        location = j.optString("location"),
                        notes = j.optString("description"),
                    )
            val e =
                try {
                    of(Event(JSONObject(j.toString()).put("calendarId", calendar)).also { it.days })
                } catch (x: DateTimeException) {
                    return base
                } catch (x: JSONException) {
                    return base
                }
            return base.copy(
                whole = e.whole,
                fromDay = e.fromDay,
                fromTime = e.fromTime,
                toDay = e.toDay,
                toTime = e.toTime,
            )
        }
    }
}
