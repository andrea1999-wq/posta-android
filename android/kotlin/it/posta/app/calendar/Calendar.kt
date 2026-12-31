package it.posta.app

import android.graphics.*
import android.view.*
import android.widget.*
import java.time.*
import org.json.*

/** A connected calendar. */
internal class Agenda(val store: JSONObject) {
    val id: String = store.getString("id")
    val label: String = store.optString("name")
    val hue =
        try {
            Color.parseColor(store.optString("color"))
        } catch (e: IllegalArgumentException) {
            Ui.BLUE
        }
    val isSeen = store.optBoolean("visible")
    val writable = store.optBoolean("writable")
}

/** The calendar page: month, week or list, with the day's events and the calendars below. */
internal class Calendar(private val s: MainActivity) {
    private val v = s.v
    private val col = v.col
    private var today = LocalDate.now()
    private var day = today
    private var view1 = Store.of(s).getInt("vistaCalendario", 0)
    private var sources: List<JSONObject>? = null
    private var events: List<Event> = emptyList()
    private var errors: List<String> = emptyList()
    private var read = ""
    private var am = 0
    // Before the first drawing, which already writes dates.
    private val words = EventWords(s)
    private val agendas
        get() = EventSheet.calendarsIn(sources.orEmpty())

    private val heading =
        v.caption("", 22, true, rows = 1).apply {
            layoutParams = spot(0, v.dp(34), 1f)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setAutoSizeTextTypeUniformWithConfiguration(13, 22, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
    private val spinner =
        v.spinner().apply {
            layoutParams = spot(v.dp(20), v.dp(20), side = v.dp(8))
            visibility = View.INVISIBLE
        }
    private val searchButton =
        v.glyph(R.drawable.i_search, s.tr("Cerca negli eventi")) { lookFor() }.apply { visibility = View.GONE }
    private val head = v.stack(0)
    private val inner = v.stack(0)
    private val scrolls =
        ScrollView(s).apply {
            sideBar(s.v)
            clipToPadding = false
            isFillViewport = true
            addView(inner)
        }
    val view =
        v.stack(
            0,
            v.row(
                    v.glyph(R.drawable.i_menu, s.tr("Cartelle"), v.col.caption) { s.openMenu() },
                    heading,
                    spinner,
                    searchButton,
                    v.button(s.tr("Oggi"), false, tall = 42) { go(LocalDate.now()) }
                        .apply { layoutParams = spot(CORRECT) },
                    v.glyph(R.drawable.i_left, s.tr("Indietro")) { moveTo(-1) },
                    v.glyph(R.drawable.i_right, s.tr("Avanti")) { moveTo(1) },
                )
                .apply { setPadding(v.dp(8), v.dp(8), v.dp(12), v.dp(10)) },
            v.segments(listOf(s.tr("Mese"), s.tr("Settimana"), s.tr("Elenco")), view1) {
                    view1 = it
                    Store.of(s).edit().putInt("vistaCalendario", it).apply()
                    redraw(true)
                    readEvents()
                }
                .apply { layoutParams = spot(side = v.dp(12), below = v.dp(12)) },
            head,
            scrolls.apply { layoutParams = spot(FULL, 0, 1f) },
        )

    init {
        redraw(true)
    }

    fun footer(n: Int) = scrolls.setPadding(0, 0, 0, n)

    private fun days() =
        when (view1) {
            0 -> Days.monthOf(day)
            1 -> Days.row(Days.monday(day), 7)
            else -> Days.row(day, 42)
        }

    private fun moveTo(n: Long) =
        go(
            when (view1) {
                0 -> day.plusMonths(n)
                1 -> day.plusWeeks(n)
                else -> day.plusDays(42 * n)
            }
        )

    private fun go(g: LocalDate) {
        day = g
        redraw(false)
        readEvents()
    }

    fun readFrom() {
        if (today != LocalDate.now()) {
            if (day == today) day = LocalDate.now()
            today = LocalDate.now()
        }
        read = ""
        s.perform(
            { Api.listing(s, "/api/calendars") },
            { e ->
                if (sources == null) {
                    errors = listOf(Api.explain(s, e))
                    redraw(false)
                } else s.showError(e)
            },
        ) {
            sources = it
            redraw(false)
            readEvents()
        }
    }

    /**
     * `presto`: first what the server has ready, then the current ones. Older servers send the current ones right away.
     */
    private fun readEvents(soon: Boolean = true) {
        if (agendas.isEmpty()) {
            events = emptyList()
            return
        }
        val g = days()
        val z = ZoneId.systemDefault()
        val from = g.first().atStartOfDay(z).toInstant()
        val a = g.last().plusDays(1).atStartOfDay(z).toInstant()
        val which = "$from/$a"
        if (which == read) return
        read = which
        am++
        spinner.visibility = View.VISIBLE
        fun ending() {
            if (--am == 0) spinner.visibility = View.INVISIBLE
        }
        s.perform(
            {
                Api.obj(
                    s,
                    "GET",
                    "/api/events?from=${Api.escape(from)}&to=${Api.escape(a)}&tz=${Api.escape(z.id)}" +
                        (if (soon) "&fast=1" else ""),
                    timeout = 60_000,
                )
            },
            { e ->
                ending()
                if (read == which) {
                    read = ""
                    errors = listOf(Api.explain(s, e))
                    redraw(false)
                }
            },
        ) { j ->
            ending()
            if (read == which) {
                events = j.optJSONArray("events").subjects().map(::Event)
                errors = j.optJSONArray("errors").subjects().map { it.optString("name") + ": " + it.optString("error") }
                redraw(false)
                if (soon && j.optBoolean("stale")) reload()
            }
        }
    }

    private fun reload() {
        read = ""
        readEvents(false)
    }

    // ---- drawing --------------------------------------------------------------------------------------

    private fun capitalized(t: String) = words.capitalized(t)

    private fun label(g: LocalDate, skeleton: String = "EEEEdMMMM") = words.label(g, skeleton)

    private fun titleOf(t: String) = words.title(t)

    private fun moment(e: Event) = words.moment(e)

    private fun hue(e: Event) = agendas.find { it.id == e.calendar }?.hue ?: col.muted

    private fun entry(e: Event) =
        v.row(
                View(s).apply {
                    background = v.rounded(hue(e), 2)
                    layoutParams = spot(v.dp(4), FULL)
                },
                v.stack(
                        0,
                        v.caption(moment(e), 12.5, hue = col.text2),
                        v.row(
                                v.caption(titleOf(e.heading), 15.5, true).apply {
                                    layoutParams = spot(CORRECT, bulk = 0f)
                                }
                            )
                            .apply {
                                if (e.itRepeats)
                                    addView(
                                        v.figure(R.drawable.i_repeat, col.muted, 13).apply {
                                            (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6)
                                        }
                                    )
                                if (!e.change)
                                    addView(
                                        v.figure(R.drawable.i_padlock, col.muted, 13).apply {
                                            (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6)
                                        }
                                    )
                            },
                    )
                    .apply {
                        if (e.location.isNotBlank())
                            addView(
                                v.caption(
                                    v.withIcon(e.location, R.drawable.i_place, col.text2, 12),
                                    12.5,
                                    hue = col.text2,
                                    rows = 2,
                                )
                            )
                        setPadding(v.dp(12), v.dp(9), v.dp(12), v.dp(9))
                        layoutParams = spot(0, bulk = 1f)
                    },
            )
            .apply {
                background = v.tap(v.rounded(col.veiled(hue(e), if (col.dark) .18f else .10f), 14))
                clipToOutline = true
                alpha = if (e.maybe) .75f else 1f
                layoutParams = spot(below = v.dp(6))
                accessibilityDelegate = Ui.PUSH
                setOnClickListener { openUp(e) }
            }

    private fun redraw(fromScratch: Boolean) {
        val g = days()
        heading.text =
            capitalized(
                when (view1) {
                    0 -> label(day, "MMMMyyyy")
                    1 -> label(g[0], "dMMM") + " – " + label(g[6], "dMMM")
                    else -> label(g.first(), "dMMM") + " – " + label(g.last(), "dMMM")
                }
            )
        head.removeAllViews()
        inner.removeAllViews()
        searchButton.visibility = if (agendas.isEmpty() || Reminders.alerts == null) View.GONE else View.VISIBLE
        for (e in errors) inner.addView(
            v.note(R.drawable.i_warning, e, hue = col.danger, bottom = col.veiled(col.danger, .1f)),
            spot(side = v.dp(12), below = v.dp(10)),
        )
        if (sources == null) {
            if (errors.isEmpty()) inner.addView(v.spin())
            return
        }
        if (agendas.isEmpty()) {
            inner.gravity = Gravity.CENTER
            inner.addView(
                v.emptyOne(
                    R.drawable.i_calendar_add,
                    s.tr("Ancora nessun calendario."),
                    v.button(s.tr("Collega un calendario")) { handle() }.apply { layoutParams = spot(CORRECT) },
                )
            )
            return
        }
        inner.gravity = Gravity.TOP
        when (view1) {
            0 -> inner.addView(monthOf(g), spot(side = v.dp(12), below = v.dp(12)))
            1 -> week(g, fromScratch)
            else -> list(g)
        }
        if (view1 != 2) {
            val l = Days.events(events, day)
            inner.addView(
                v.tab(
                        v.caption(
                                if (day == today) s.tr("Oggi, {0}", label(day)) else capitalized(label(day)),
                                17,
                                true,
                            )
                            .apply { layoutParams = spot(below = v.dp(10)) }
                    )
                    .apply {
                        l.forEach { addView(entry(it)) }
                        if (l.isEmpty()) addView(v.caption(s.tr("Niente in programma."), 15, hue = col.muted))
                    },
                spot(side = v.dp(12), below = v.dp(12)),
            )
        }
        inner.addView(
            v.tab(
                    v.row(
                        v.caption(s.tr("Calendari"), 17, true).apply { layoutParams = spot(0, bulk = 1f) },
                        v.glyph(R.drawable.i_settings, s.tr("Gestisci i calendari"), measured = 38, inner = 18) {
                            handle()
                        },
                    )
                )
                .apply {
                    for (a in agendas) addView(
                        v.row(
                                mailbox(a.isSeen, a.hue),
                                v.caption(a.label, 16, rows = 1).apply {
                                    layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) }
                                },
                            )
                            .apply {
                                if (!a.writable) addView(v.figure(R.drawable.i_padlock, col.muted, 14))
                                minimumHeight = v.dp(44)
                                background = v.tap(null, 12)
                                contentDescription = s.tr("Mostra {0}", a.label)
                                isSelected = a.isSeen
                                setOnClickListener { save(a, JSONObject(a.store.toString()).put("visible", !a.isSeen)) }
                            }
                    )
                },
            spot(side = v.dp(12), below = v.dp(12)),
        )
    }

    private fun mailbox(yes: Boolean, shade: Int) =
        FrameLayout(s).apply {
            background =
                if (yes) v.rounded(shade, 7)
                else
                    android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = v.dp(7).toFloat()
                        setStroke(v.dp(2), shade)
                    }
            layoutParams = spot(v.dp(22), v.dp(22))
            if (yes)
                addView(
                    v.figure(R.drawable.i_done, Color.WHITE, 15),
                    FrameLayout.LayoutParams(v.dp(15), v.dp(15), Gravity.CENTER),
                )
        }

    private fun monthOf(g: List<LocalDate>) =
        v.stack(8).apply {
            background = v.rounded(col.surface, 24)
            addView(
                v.row().apply {
                    g.take(7).forEach { d ->
                        addView(
                            v.caption(label(d, "EEE"), 12, true, col.muted, 1).apply { gravity = Gravity.CENTER },
                            spot(0, bulk = 1f),
                        )
                    }
                    setPadding(0, v.dp(6), 0, v.dp(6))
                }
            )
            g.chunked(7).forEach { week ->
                addView(
                    v.row().apply {
                        week.forEach { d ->
                            val l = Days.events(events, d)
                            val chosen = d == day
                            addView(
                                v.stack(
                                        0,
                                        v.caption(
                                                d.dayOfMonth.toString(),
                                                15.5,
                                                d == today || chosen,
                                                if (d == today) Color.WHITE
                                                else if (d.month == day.month) col.caption
                                                else col.veiled(col.muted, .65f),
                                            )
                                            .apply {
                                                gravity = Gravity.CENTER
                                                if (d == today) background = v.rounded(col.full, 99)
                                                layoutParams =
                                                    spot(v.dp(32), v.dp(32)).apply {
                                                        gravity = Gravity.CENTER_HORIZONTAL
                                                    }
                                            },
                                        v.row().apply {
                                            gravity = Gravity.CENTER
                                            l.take(4).forEach { e ->
                                                addView(
                                                    View(s).apply { background = v.rounded(hue(e), 3) },
                                                    spot(v.dp(6), v.dp(6), side = v.dp(1)),
                                                )
                                            }
                                            layoutParams = spot(FULL, v.dp(6), above = v.dp(4))
                                        },
                                    )
                                    .apply {
                                        gravity = Gravity.CENTER
                                        background = v.tap(if (chosen) v.rounded(col.active, 14) else null, 14)
                                        contentDescription =
                                            label(d) +
                                                ", " +
                                                if (l.size == 1) s.tr("1 evento") else s.tr("{0} eventi", l.size)
                                        isSelected = chosen
                                        setOnClickListener {
                                            if (d.month != day.month) go(d)
                                            else {
                                                day = d
                                                redraw(false)
                                            }
                                        }
                                        setOnLongClickListener {
                                            newEvent(d)
                                            true
                                        }
                                    },
                                spot(0, v.dp(54), 1f),
                            )
                        }
                    }
                )
            }
        }

    private fun list(g: List<LocalDate>) {
        for (d in g) {
            val l = Days.events(events, d)
            if (l.isNotEmpty())
                inner.addView(
                    v.tab(
                            v.caption(
                                    if (d == today) s.tr("Oggi, {0}", label(d)) else capitalized(label(d)),
                                    16,
                                    true,
                                    if (d == today) col.accent else col.caption,
                                )
                                .apply { layoutParams = spot(below = v.dp(9)) }
                        )
                        .apply { l.forEach { addView(entry(it)) } },
                    spot(side = v.dp(12), below = v.dp(12)),
                )
        }
        if (events.isEmpty() && am == 0)
            inner.addView(
                v.tab(v.caption(s.tr("Niente in programma nelle prossime sei settimane."), 15, hue = col.muted)),
                spot(side = v.dp(12), below = v.dp(12)),
            )
    }

    private fun week(g: List<LocalDate>, fromScratch: Boolean) {
        head.addView(
            v.row().apply {
                setPadding(v.dp(12 + WeekHours.HOURS), 0, v.dp(12), v.dp(8))
                gravity = Gravity.TOP
                g.forEach { d ->
                    addView(
                        v.stack(
                                0,
                                v.caption(
                                        label(d, "EEE"),
                                        11.5,
                                        hue = if (d == today) col.accent else col.muted,
                                        rows = 1,
                                    )
                                    .apply { gravity = Gravity.CENTER },
                                v.caption(
                                        d.dayOfMonth.toString(),
                                        16,
                                        true,
                                        if (d == today) col.accent else col.caption,
                                    )
                                    .apply { gravity = Gravity.CENTER },
                            )
                            .apply {
                                background = v.tap(if (d == day) v.rounded(col.active, 12) else null, 12)
                                setPadding(0, v.dp(5), 0, v.dp(5))
                                contentDescription = label(d)
                                setOnClickListener {
                                    day = d
                                    redraw(false)
                                }
                                Days.events(events, d)
                                    .filter { it.whole }
                                    .take(3)
                                    .forEach { e ->
                                        addView(
                                            v.caption(titleOf(e.heading), 10, true, rows = 1).apply {
                                                background = v.rounded(col.veiled(hue(e), .3f), 5)
                                                setPadding(v.dp(3), v.dp(1), v.dp(2), v.dp(1))
                                                setOnClickListener { openUp(e) }
                                            },
                                            spot(above = v.dp(2), side = v.dp(1)),
                                        )
                                    }
                            },
                        spot(0, bulk = 1f),
                    )
                }
            }
        )
        inner.addView(
            WeekHours(s, g, events, today, scrolls, ::hue, ::openUp, ::newEvent) { e, d, n -> sheet.move(e, d, n) },
            spot(FULL, v.dp(24 * WeekHours.HOUR_HEIGHT), side = v.dp(12), below = v.dp(12)),
        )
        if (fromScratch) scrolls.post { scrolls.scrollTo(0, v.dp(7 * WeekHours.HOUR_HEIGHT)) }
    }

    // ---- calendars and events ---------------------------------------------------------------------------

    private fun save(a: Agenda, j: JSONObject) =
        s.perform({
            JSONArray(
                    Api.text(
                        s,
                        "PUT",
                        "/api/calendars/" + Api.escape(a.id),
                        JSONObject()
                            .put("name", j.getString("name"))
                            .put("color", j.getString("color"))
                            .put("visible", j.getBoolean("visible")),
                    )
                )
                .subjects()
        }) {
            sources = it
            redraw(false)
            reload()
        }

    private fun handle() {
        Calendars(s, sources.orEmpty()) {
            sources = it
            redraw(false)
            reload()
        }
    }

    private val sheet
        get() =
            EventSheet(s, sources.orEmpty()) { t, g ->
                if (g != null) day = g
                s.notice(t)
                redraw(false)
                reload()
            }

    fun newEvent(g: LocalDate = day, at: Int? = null) {
        if (agendas.isEmpty()) handle()
        else if (!sheet.newEvent { EventForm.newEvent(it, g, LocalDateTime.now(), at) })
            s.notice(s.tr("I calendari collegati si possono solo leggere."))
    }

    private fun openUp(e: Event) = sheet.openUp(e)

    private fun lookFor() {
        EventLookup(s, sources.orEmpty(), ::openUp)
    }

    /** The day of a reminder that was touched. */
    fun showDay(g: LocalDate) {
        if (g != day) go(g)
    }
}
