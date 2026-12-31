package it.posta.app

import android.text.InputType
import android.view.*
import android.widget.*
import java.time.*
import org.json.*

/** How an event is said in words. */
internal class EventWords(private val s: Screen) {
    fun capitalized(t: String) = t.replaceFirstChar { it.uppercase() }

    fun label(g: LocalDate, outlineOf: String = "EEEEdMMMM") = When.formatted(s, outlineOf, g)

    fun title(t: String) = t.ifBlank { s.tr("(senza titolo)") }

    fun moment(e: Event): String {
        val (p, u) = e.days
        fun h(t: ZonedDateTime) = When.timeOf(s, t.toInstant().toEpochMilli())
        return if (e.whole) (if (p == u) s.tr("Tutto il giorno") else label(p, "dMMM") + " – " + label(u, "dMMM"))
        else if (p == u) h(e.from) + " – " + h(e.a)
        else label(p, "dMMM") + " " + h(e.from) + " – " + label(u, "dMMM") + " " + h(e.a)
    }

    /** Day and time in one line. */
    fun whenIs(e: Event) =
        if (e.days.first == e.days.second) capitalized(label(e.days.first, "EEEEdMMMMyyyy")) + " · " + moment(e)
        else moment(e)
}

/** One event on a sheet: to read, to write, to delete. `finished`: what to say, and the day to look at. */
internal class EventSheet(
    private val s: Screen,
    private val sources: List<JSONObject>,
    private val finished: (String, LocalDate?) -> Unit,
) {
    private val v = s.v
    private val col = v.col
    private val words = EventWords(s)
    private val calendars = calendarsIn(sources)
    private val zone
        get() = ZoneId.systemDefault()

    /** A new one: where it goes is the calendar used last, or the first that is seen. False: none can be written. */
    fun newEvent(initial: (String) -> EventForm): Boolean {
        val l = calendars.filter { it.writable }
        val latest = Store.of(s).getString("ultimoCalendario", null)
        val a = l.find { it.id == latest } ?: l.find { it.isSeen } ?: l.firstOrNull() ?: return false
        val m = initial(a.id)
        form(null, m.copy(reminders = Reminders.usual(m.whole)), l)
        return true
    }

    fun openUp(e: Event) {
        val ownCalendar = calendars.filter { it.id == e.calendar }
        if (e.change) form(e, EventForm.of(e), ownCalendar) else toRead(e, ownCalendar.firstOrNull())
    }

    private fun Sheet.piece(label: String, x: View) {
        if (label.isNotEmpty())
            body.addView(v.labelOf(label).apply { layoutParams = spot(above = v.dp(14), below = v.dp(7)) })
        body.addView(x)
    }

    /** Into the online meeting, or to the place on the map. */
    private fun Sheet.links(e: Event, withPlace: Boolean) {
        val l =
            listOfNotNull(
                e.join?.let { u ->
                    v.button(s.tr("Partecipa"), glyph = R.drawable.i_video, tall = 42) { s.openInTheBrowser(u) }
                },
                Places.map(e.location)
                    ?.takeIf { withPlace }
                    ?.let { u ->
                        v.button(s.tr("Apri in Google Maps"), false, R.drawable.i_place, tall = 42) {
                            s.openInTheBrowser(u)
                        }
                    },
            )
        if (l.isNotEmpty())
            body.addView(SideBySide(v, l).apply { layoutParams = spot(above = v.dp(10), below = v.dp(6)) })
    }

    private fun Sheet.guests(e: Event, ours: Boolean) {
        if (e.answers.isNotEmpty())
            piece(
                s.tr("Risposte"),
                v.listing(
                    e.answers.map { g ->
                        val (glyph, said) =
                            when (g.state) {
                                "accepted" -> R.drawable.i_done to s.tr("Ci sarà")
                                "declined" -> R.drawable.i_close to s.tr("Non ci sarà")
                                "tentative" -> R.drawable.i_help to s.tr("Forse")
                                else -> R.drawable.i_clock to s.tr("Non ha ancora risposto")
                            }
                        v.row(
                            v.figure(glyph, if (g.state == "accepted") col.success else col.text2, 17),
                            v.stack(
                                    0,
                                    v.caption(g.label.ifBlank { g.address }, 15.5, rows = 1),
                                    v.caption(said, 13, hue = col.muted),
                                )
                                .apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(11) } },
                        )
                    }
                ),
            )
        else if (e.guests.isNotEmpty()) piece(s.tr("Invitati"), v.caption(e.guests.joinToString(", "), 15))
        if (!ours && (e.answers.isNotEmpty() || e.guests.isNotEmpty()))
            e.organize?.let { body.addView(v.explain(s.tr("Organizza {0}", it))) }
    }

    private fun toRead(e: Event, a: Agenda?) =
        Sheet(s, words.title(e.heading)).run {
            body.addView(
                v.caption(words.capitalized(words.label(e.days.first, "EEEEdMMMMyyyy")) + "\n" + words.moment(e), 16)
            )
            links(e, true)
            if (e.location.isNotBlank())
                piece(s.tr("Luogo"), v.caption(e.location, 15.5).apply { setTextIsSelectable(true) })
            if (e.notes.isNotBlank()) piece(s.tr("Note"), v.caption(e.notes, 15.5).apply { setTextIsSelectable(true) })
            guests(e, false)
            body.addView(
                v.explain(s.tr("{0}: questo calendario si può solo leggere.", a?.label ?: "")).apply {
                    layoutParams = spot(above = v.dp(14))
                }
            )
            openUp()
        }

    /** What can't be done to an event, or what happens doing it. */
    private fun Sheet.warnings(e: Event, series: Boolean, ours: Boolean) {
        fun note(t: String) = body.addView(v.note(R.drawable.i_info, t, bottom = col.active))
        if (series) note(s.tr("Fa parte di una serie: le modifiche valgono per tutte le volte."))
        if (e.time != null) note(s.tr("È una volta cambiata a mano: le modifiche valgono solo per questa."))
        if (e.guests.isEmpty() && e.answers.isEmpty()) return
        if (Reminders.alerts == null)
            note(
                s.tr(
                    "Ci sono invitati: Posta non li avvisa dei cambiamenti. Il servizio del calendario potrebbe farlo da solo."
                )
            )
        else if (ours) note(s.tr("Se cambi giorno, ora o luogo, gli invitati ricevono un avviso."))
    }

    private fun form(e: Event?, initial: EventForm, l: List<Agenda>) {
        val f = Sheet(s, if (e == null) s.tr("Nuovo evento") else s.tr("Modifica evento"), whole = true, grey = false)
        var m = initial
        val series = e != null && e.itRepeats && e.time == null
        val google =
            sources
                .find { x ->
                    x.optString("kind") == "google" &&
                        x.optJSONArray("calendars").subjects().any { it.optString("id") == m.calendar }
                }
                ?.optString("user")
        val ours = e?.organize.let { it == null || Mail.own(it) || it.equals(google, true) }
        if (e != null) {
            f.warnings(e, series, ours)
            f.links(e, false)
        }
        val sentences = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val label =
            v.inputField(s.tr("Titolo"), sentences).apply {
                textSize = 18f
                setText(m.heading)
                isSingleLine = true
            }
        f.body.addView(label)
        val moment = v.stack(0)
        lateinit var redo: () -> Unit
        f.body.addView(
            v.chosen(s.tr("Tutto il giorno"), m.whole) {
                    m =
                        m.copy(
                            whole = it,
                            reminders = if (Reminders.alerts == null) m.reminders else Reminders.usual(it),
                        )
                    redo()
                }
                .apply { layoutParams = spot(above = v.dp(12)) }
        )
        f.body.addView(moment)
        redo = {
            moment.removeAllViews()
            dates(moment, m, initial, e, series) {
                m = it
                redo()
            }
            if (Reminders.alerts != null) {
                moment.addView(
                    v.labelOf(s.tr("Promemoria")).apply { layoutParams = spot(above = v.dp(14), below = v.dp(7)) }
                )
                moment.addView(Reminders.field(s, m.whole, m.reminders) { m = m.copy(reminders = it) })
            }
        }
        redo()
        if (e == null && l.size > 1)
            f.piece(
                s.tr("Calendario"),
                v.dropdown(l.first { it.id == m.calendar }.label, s.tr("Calendario")) { t ->
                    s.choose(
                        s.tr("Calendario"),
                        l.map { a ->
                            Screen.Entry(a.label, R.drawable.i_calendar, a.id == m.calendar, shade = a.hue) {
                                m = m.copy(calendar = a.id)
                                t.text = a.label
                            }
                        },
                    )
                },
            )
        else f.piece(s.tr("Calendario"), v.caption(l.firstOrNull()?.label ?: "", 16))
        val location =
            v.inputField(s.tr("Luogo"), sentences).apply {
                setText(m.location)
                isSingleLine = true
            }
        val notes =
            v.inputField(s.tr("Note"), sentences or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply {
                setText(m.notes)
                minLines = 3
                gravity = Gravity.TOP
            }
        f.piece(s.tr("Luogo"), location)
        f.body.addView(Places.placeSearch(s, location))
        val invited =
            if (Reminders.alerts != null && ours && e?.time == null && (google != null || Mail.mailboxes.isNotEmpty()))
                f.invite(m, google != null, e) { m = m.copy(sender = it) }
            else null
        f.piece(s.tr("Note"), notes)
        if (e != null) f.guests(e, ours)
        fun atPresent() =
            m.copy(
                heading = label.text.toString(),
                location = location.text.toString(),
                notes = notes.text.toString(),
                guests = invited?.let { Addresses.clean(it.text.toString()) } ?: m.guests,
            )
        lateinit var ok: TextView
        ok =
            v.button(s.tr("Salva")) {
                val x = atPresent()
                val no = x.mistake(if (e == null) null else initial)
                val bad = Addresses.wrong(x.guests)
                if (no != null) s.notice(s.tr(no))
                else if (bad != null) s.notice(s.tr("“{0}” non è un indirizzo.", bad))
                else {
                    ok.isEnabled = false
                    ok.alpha = .5f
                    s.hideKeyboard()
                    s.perform(
                        { send(e, x, if (e == null) null else initial) },
                        {
                            ok.isEnabled = true
                            ok.alpha = 1f
                            s.showError(it)
                        },
                    ) {
                        if (e == null) Store.of(s).edit().putString("ultimoCalendario", x.calendar).apply()
                        f.shut()
                        finished(if (e == null) s.tr("Evento creato") else s.tr("Evento aggiornato"), x.fromDay)
                    }
                }
            }
        if (e == null) f.push(ok)
        else
            f.push(
                v.button(s.tr("Elimina"), false, red = true) {
                    delete(e) {
                        f.shut()
                        finished(s.tr("Evento eliminato"), null)
                    }
                },
                ok,
            )
        val before = atPresent()
        f.beforeClosing = {
            if (atPresent() == before) false
            else {
                s.ask(
                    s.tr("Buttare le modifiche?"),
                    s.tr("Quello che hai cambiato non è salvato."),
                    s.tr("Butta"),
                    true,
                ) {
                    f.shut()
                }
                true
            }
        }
        f.openUp()
        if (e == null && m.heading.isEmpty()) label.requestFocus()
    }

    /** Who else comes, and which mailbox the invitations leave from. */
    private fun Sheet.invite(m: EventForm, google: Boolean, e: Event?, from: (String) -> Unit): EditText {
        val x =
            v.inputField(
                    "ada@example.com, ida@example.org",
                    InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                )
                .apply {
                    setText(m.guests)
                    contentDescription = s.tr("Invita")
                }
        piece(s.tr("Invita"), x)
        if (google) body.addView(v.explain(s.tr("Gli inviti li manda Google, dal tuo indirizzo.")))
        // Once they left, they keep leaving from the same one.
        else if (Mail.mailboxes.size > 1 && e?.answers.isNullOrEmpty()) {
            var now = Mail.mailboxes[0]
            piece(
                s.tr("Gli inviti partono da"),
                v.dropdown(now.email, s.tr("Gli inviti partono da")) { t ->
                    s.choose(
                        s.tr("Gli inviti partono da"),
                        Mail.mailboxes.map { c ->
                            Screen.Entry(c.email, chosen = c === now) {
                                now = c
                                t.text = c.email
                                from(c.id)
                            }
                        },
                    )
                },
            )
        }
        return x
    }

    /** Start, end and repetition. */
    private fun dates(
        place: LinearLayout,
        m: EventForm,
        initial: EventForm,
        e: Event?,
        series: Boolean,
        change: (EventForm) -> Unit,
    ) {
        fun iconButton(t: String, n: String, perform: () -> Unit) =
            v.caption(t, 15.5, rows = 1).apply {
                background = v.tap(v.rounded(col.veil, 14))
                gravity = Gravity.CENTER
                minHeight = v.dp(46)
                contentDescription = "$n: $t"
                accessibilityDelegate = Ui.PUSH
                setOnClickListener {
                    s.hideKeyboard()
                    perform()
                }
            }
        fun timeOf(h: LocalTime) = When.timeOf(s, LocalDate.now().atTime(h).atZone(zone).toInstant().toEpochMilli())
        fun line(n: String, g: LocalDate, h: LocalTime, onDay: (LocalDate) -> Unit, onTime: (LocalTime) -> Unit) {
            place.addView(v.labelOf(n).apply { layoutParams = spot(above = v.dp(12), below = v.dp(7)) })
            place.addView(
                v.row(
                        iconButton(words.label(g, "EEEdMMMyyyy"), n) { s.chooseDay(g, onDay) }
                            .apply { layoutParams = spot(0, bulk = 1.8f) }
                    )
                    .apply {
                        if (!m.whole)
                            addView(
                                iconButton(timeOf(h), n) { s.chooseTime(h, onTime) },
                                spot(0, bulk = 1f).apply { marginStart = v.dp(8) },
                            )
                    }
            )
        }
        line(
            s.tr("Inizio"),
            m.fromDay,
            m.fromTime,
            { change(m.withStart(it, m.fromTime)) },
            { change(m.withStart(m.fromDay, it)) },
        )
        line(s.tr("Fine"), m.toDay, m.toTime, { change(m.copy(toDay = it)) }, { change(m.copy(toTime = it)) })
        if (e?.time != null) return
        val repetitions =
            listOfNotNull(
                "" to s.tr("Mai"),
                if (initial.recurrence == "custom") "custom" to s.tr("Come ora (regola particolare)") else null,
                "daily" to s.tr("Ogni giorno"),
                "weekly" to s.tr("Ogni settimana"),
                "monthly" to s.tr("Ogni mese"),
                "yearly" to s.tr("Ogni anno"),
            )
        place.addView(v.labelOf(s.tr("Si ripete")).apply { layoutParams = spot(above = v.dp(14), below = v.dp(7)) })
        place.addView(
            v.dropdown(repetitions.first { it.first == m.recurrence }.second, s.tr("Si ripete")) {
                s.choose(
                    s.tr("Si ripete"),
                    repetitions.map { (k, n) ->
                        Screen.Entry(n, chosen = k == m.recurrence) {
                            change(m.copy(recurrence = k, repeatUntil = if (k.isEmpty()) null else m.repeatUntil))
                        }
                    },
                )
            }
        )
        if (m.recurrence.isNotEmpty() && m.recurrence != "custom") {
            place.addView(
                v.labelOf(s.tr("Fino al (facoltativo)")).apply {
                    layoutParams = spot(above = v.dp(14), below = v.dp(7))
                }
            )
            place.addView(
                v.row(
                        iconButton(
                                m.repeatUntil?.let { words.label(it, "dMMMyyyy") } ?: s.tr("Per sempre"),
                                s.tr("Fino al"),
                            ) {
                                s.chooseDay(m.repeatUntil ?: m.fromDay.plusMonths(1)) {
                                    change(m.copy(repeatUntil = it))
                                }
                            }
                            .apply { layoutParams = spot(0, bulk = 1f) }
                    )
                    .apply {
                        if (m.repeatUntil != null)
                            addView(v.glyph(R.drawable.i_close, s.tr("Togli")) { change(m.copy(repeatUntil = null)) })
                    }
            )
        }
        if (series && m.recurrence.isEmpty())
            place.addView(
                v.caption(
                        s.tr("Resta solo questo appuntamento: le altre volte, anche quelle passate, spariscono."),
                        13.5,
                        hue = col.danger,
                    )
                    .apply { layoutParams = spot(above = v.dp(8)) }
            )
    }

    // ---- what is sent ------------------------------------------------------------------------------------

    private fun send(e: Event?, x: EventForm, before: EventForm?): String {
        val j = x.json(before)
        return if (e == null)
            Api.text(s, "POST", "/api/events", JSONObject().put("calendarId", x.calendar).put("event", j), 60_000)
        else Api.text(s, "PUT", "/api/events", JSONObject().put("target", e.targetSpot()).put("event", j), 60_000)
    }

    private fun delete(e: Event, done: () -> Unit) {
        fun erase(one: Boolean) =
            s.perform({
                Api.text(
                    s,
                    "POST",
                    "/api/events/delete",
                    JSONObject().put("target", e.targetSpot()).put("single", one).put("tz", zone.id),
                    60_000,
                )
            }) {
                done()
            }
        if (e.itRepeats)
            s.choose(
                s.tr("Eliminare…"),
                listOf(
                    Screen.Entry(s.tr("Solo questa volta"), R.drawable.i_delete, red = true) { erase(true) },
                    Screen.Entry(s.tr("Tutta la serie"), R.drawable.i_repeat, red = true) { erase(false) },
                ),
            )
        else s.ask(s.tr("Eliminare questo evento?"), words.title(e.heading), s.tr("Elimina"), true) { erase(false) }
    }

    /** Dragged elsewhere. A series, or one with guests, asks first. */
    fun move(e: Event, days: Long, minutes: Long) {
        if (!e.change || days == 0L && (minutes == 0L || e.whole)) return
        val x = e.moved(days, minutes)
        val why =
            listOfNotNull(
                if (e.itRepeats && e.time == null) s.tr("Fa parte di una serie: si spostano tutte le volte.") else null,
                if (e.answers.isNotEmpty()) s.tr("Gli invitati ricevono un avviso.") else null,
            )
        val go = {
            s.notice(s.tr("Un momento…"))
            s.perform({ send(e, x, x) }) { finished(s.tr("Evento aggiornato"), x.fromDay) }
        }
        if (why.isEmpty()) go()
        else s.ask(s.tr("Spostare “{0}”?", words.title(e.heading)), why.joinToString(" "), s.tr("Sposta"), perform = go)
    }

    companion object {
        fun calendarsIn(sources: List<JSONObject>) = sources.flatMap {
            it.optJSONArray("calendars").subjects().map(::Agenda)
        }
    }
}
