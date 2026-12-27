package it.mail.app

import android.annotation.SuppressLint
import android.graphics.*
import android.text.InputType
import android.view.*
import android.widget.*
import java.time.*
import java.time.temporal.ChronoUnit
import org.json.*

/** Un calendario collegato. */
internal class Agenda(val store: JSONObject) { val id: String = store.getString("id"); val label: String = store.optString("name"); val hue = try { Color.parseColor(store.optString("color")) } catch (e: IllegalArgumentException) { Ui.BLU }; val isSeen = store.optBoolean("visible"); val writes = store.optBoolean("writable") }

/** La pagina del calendario: mese, settimana o elenco, con sotto gli eventi del giorno e i calendari. */
internal class Calendar(private val s: MainActivity) {
    private val v = s.v; private val col = v.col
    private var today = LocalDate.now(); private var day = today
    private var view1 = Store.belongsTo(s).getInt("vistaCalendario", 0)
    private var sources: List<JSONObject>? = null; private var events: List<Event> = emptyList(); private var errors: List<String> = emptyList(); private var read = ""; private var am = 0
    private val agendas get() = sources.orEmpty().flatMap { it.optJSONArray("calendars").subjects().map(::Agenda) }

    private val heading = v.caption("", 22, true, rows = 1).apply { layoutParams = spot(0, v.dp(34), 1f); gravity = android.view.Gravity.CENTER_VERTICAL; setAutoSizeTextTypeUniformWithConfiguration(13, 22, 1, android.util.TypedValue.COMPLEX_UNIT_SP) }
    private val turn = v.waitFor().apply { layoutParams = spot(v.dp(20), v.dp(20), side = v.dp(8)); visibility = View.INVISIBLE }
    private val headOf = v.stack(0)
    private val dentro = v.stack(0)
    private val scrolls = ScrollView(s).apply { sideBar(s.v); clipToPadding = false; isFillViewport = true; addView(dentro) }
    val viewOf = v.stack(0, v.row(v.glyph(R.drawable.i_menu, s.tr("Cartelle"), v.col.caption) { s.openMenu() }, heading, turn, v.button(s.tr("Oggi"), false, tall = 42) { go(LocalDate.now()) }.apply { layoutParams = spot(CORRECT) }, v.glyph(R.drawable.i_left, s.tr("Indietro")) { moveTo(-1) }, v.glyph(R.drawable.i_right, s.tr("Avanti")) { moveTo(1) }).apply { setPadding(v.dp(8), v.dp(8), v.dp(12), v.dp(10)) },
        v.segmenti(listOf(s.tr("Mese"), s.tr("Settimana"), s.tr("Elenco")), view1) { view1 = it; Store.belongsTo(s).edit().putInt("vistaCalendario", it).apply(); redraw(true); readEvents() }.apply { layoutParams = spot(side = v.dp(12), below = v.dp(12)) }, headOf, scrolls.apply { layoutParams = spot(FULL, 0, 1f) })
    init { redraw(true) }
    fun footer(n: Int) = scrolls.setPadding(0, 0, 0, n)

    private fun days() = when (view1) { 0 -> Days.monthOf(day); 1 -> Days.row(Days.monday(day), 7); else -> Days.row(day, 42) }
    private fun moveTo(n: Long) = go(when (view1) { 0 -> day.plusMonths(n); 1 -> day.plusWeeks(n); else -> day.plusDays(42 * n) })
    private fun go(g: LocalDate) { day = g; redraw(false); readEvents() }

    fun readFrom() {
        if (today != LocalDate.now()) { if (day == today) day = LocalDate.now(); today = LocalDate.now() }
        read = ""
        s.perform({ Api.listing(s, "/api/calendars") }, { e -> if (sources == null) { errors = listOf(Api.explain(s, e)); redraw(false) } else s.slip(e) }) { sources = it; redraw(false); readEvents() }
    }
    /** `presto`: first what the server has ready, then the current ones. Older servers send the current ones right away. */
    private fun readEvents(soon: Boolean = true) {
        if (agendas.isEmpty()) { events = emptyList(); return }
        val g = days(); val z = ZoneId.systemDefault(); val from = g.first().atStartOfDay(z).toInstant(); val a = g.last().plusDays(1).atStartOfDay(z).toInstant(); val which = "$from/$a"
        if (which == read) return
        read = which; am++; turn.visibility = View.VISIBLE
        fun ending() { if (--am == 0) turn.visibility = View.INVISIBLE }
        s.perform({ Api.ogg(s, "GET", "/api/events?from=${Api.q(from)}&to=${Api.q(a)}&tz=${Api.q(z.id)}" + (if (soon) "&fast=1" else ""), timeSpan = 60_000) }, { e -> ending(); if (read == which) { read = ""; errors = listOf(Api.explain(s, e)); redraw(false) } }) { j ->
            ending()
            if (read == which) { events = j.optJSONArray("events").subjects().map(::Event); errors = j.optJSONArray("errors").subjects().map { it.optString("name") + ": " + it.optString("error") }; redraw(false); if (soon && j.optBoolean("stale")) readAgain() }
        }
    }
    private fun readAgain() { read = ""; readEvents(false) }

    // ---- disegno --------------------------------------------------------------------------------------

    private fun big(t: String) = t.replaceFirstChar { it.uppercase() }
    private fun label(g: LocalDate, outlineOf: String = "EEEEdMMMM") = When.outlineOf(s, outlineOf, g)
    private fun hue(e: Event) = agendas.find { it.id == e.calendar }?.hue ?: col.muted
    private fun without(t: String) = t.ifBlank { s.tr("(senza titolo)") }
    private fun moment(e: Event): String {
        val (p, u) = e.days; fun h(t: ZonedDateTime) = When.rightNow(s, t.toInstant().toEpochMilli())
        return if (e.whole) (if (p == u) s.tr("Tutto il giorno") else label(p, "dMMM") + " – " + label(u, "dMMM")) else if (p == u) h(e.from) + " – " + h(e.a) else label(p, "dMMM") + " " + h(e.from) + " – " + label(u, "dMMM") + " " + h(e.a)
    }
    private fun entry(e: Event) = v.row(View(s).apply { background = v.rounded(hue(e), 2); layoutParams = spot(v.dp(4), FULL) }, v.stack(0, v.caption(moment(e), 12.5, hue = col.text2), v.row(v.caption(without(e.heading), 15.5, true).apply { layoutParams = spot(CORRECT, bulk = 0f) }).apply {
        if (e.itRepeats) addView(v.figure(R.drawable.i_repeat, col.muted, 13).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }); if (!e.change) addView(v.figure(R.drawable.i_padlock, col.muted, 13).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) })
    }).apply { if (e.locationOf.isNotBlank()) addView(v.caption(v.withIcon(e.locationOf, R.drawable.i_place, col.text2, 12), 12.5, hue = col.text2, rows = 2)); setPadding(v.dp(12), v.dp(9), v.dp(12), v.dp(9)); layoutParams = spot(0, bulk = 1f) }).apply {
        background = v.tap(v.rounded(col.veiled(hue(e), if (col.dark) .18f else .10f), 14)); clipToOutline = true; alpha = if (e.maybe) .75f else 1f; layoutParams = spot(below = v.dp(6)); accessibilityDelegate = Ui.PUSH; setOnClickListener { openUp(e) }
    }

    private fun redraw(fromScratch: Boolean) {
        val g = days()
        heading.text = big(when (view1) { 0 -> label(day, "MMMMyyyy"); 1 -> label(g[0], "dMMM") + " – " + label(g[6], "dMMM"); else -> label(g.first(), "dMMM") + " – " + label(g.last(), "dMMM") })
        headOf.removeAllViews(); dentro.removeAllViews()
        for (e in errors) dentro.addView(v.note(R.drawable.i_warning, e, hue = col.danger, bottomOf = col.veiled(col.danger, .1f)), spot(side = v.dp(12), below = v.dp(10)))
        if (sources == null) { if (errors.isEmpty()) dentro.addView(v.spin()); return }
        if (agendas.isEmpty()) { dentro.gravity = Gravity.CENTER; dentro.addView(v.emptyOne(R.drawable.i_calendar_add, s.tr("Ancora nessun calendario."), v.button(s.tr("Collega un calendario")) { handle() }.apply { layoutParams = spot(CORRECT) })); return }
        dentro.gravity = Gravity.TOP
        when (view1) { 0 -> dentro.addView(monthOf(g), spot(side = v.dp(12), below = v.dp(12))); 1 -> week(g, fromScratch); else -> list(g) }
        if (view1 != 2) {
            val l = Days.events(events, day)
            dentro.addView(v.tab(v.caption(if (day == today) s.tr("Oggi, {0}", label(day)) else big(label(day)), 17, true).apply { layoutParams = spot(below = v.dp(10)) }).apply { l.forEach { addView(entry(it)) }; if (l.isEmpty()) addView(v.caption(s.tr("Niente in programma."), 15, hue = col.muted)) }, spot(side = v.dp(12), below = v.dp(12)))
        }
        dentro.addView(v.tab(v.row(v.caption(s.tr("Calendari"), 17, true).apply { layoutParams = spot(0, bulk = 1f) }, v.glyph(R.drawable.i_settings, s.tr("Gestisci i calendari"), measured = 38, dentro = 18) { handle() })).apply {
            for (a in agendas) addView(v.row(mailbox(a.isSeen, a.hue), v.caption(a.label, 16, rows = 1).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) } }).apply {
                if (!a.writes) addView(v.figure(R.drawable.i_padlock, col.muted, 14)); minimumHeight = v.dp(44); background = v.tap(null, 12); contentDescription = s.tr("Mostra {0}", a.label); isSelected = a.isSeen
                setOnClickListener { save(a, JSONObject(a.store.toString()).put("visible", !a.isSeen)) }
            })
        }, spot(side = v.dp(12), below = v.dp(12)))
    }
    private fun mailbox(yes: Boolean, shade: Int) = FrameLayout(s).apply { background = if (yes) v.rounded(shade, 7) else android.graphics.drawable.GradientDrawable().apply { cornerRadius = v.dp(7).toFloat(); setStroke(v.dp(2), shade) }; layoutParams = spot(v.dp(22), v.dp(22)); if (yes) addView(v.figure(R.drawable.i_done, Color.WHITE, 15), FrameLayout.LayoutParams(v.dp(15), v.dp(15), Gravity.CENTER)) }

    private fun monthOf(g: List<LocalDate>) = v.stack(8).apply {
        background = v.rounded(col.surface, 24)
        addView(v.row().apply { g.take(7).forEach { d -> addView(v.caption(label(d, "EEE"), 12, true, col.muted, 1).apply { gravity = Gravity.CENTER }, spot(0, bulk = 1f)) }; setPadding(0, v.dp(6), 0, v.dp(6)) })
        g.chunked(7).forEach { sett -> addView(v.row().apply { sett.forEach { d ->
            val l = Days.events(events, d); val chosenOne = d == day
            addView(v.stack(0, v.caption(d.dayOfMonth.toString(), 15.5, d == today || chosenOne, if (d == today) Color.WHITE else if (d.month == day.month) col.caption else col.veiled(col.muted, .65f)).apply { gravity = Gravity.CENTER; if (d == today) background = v.rounded(col.full, 99); layoutParams = spot(v.dp(32), v.dp(32)).apply { gravity = Gravity.CENTER_HORIZONTAL } },
                v.row().apply { gravity = Gravity.CENTER; l.take(4).forEach { e -> addView(View(s).apply { background = v.rounded(hue(e), 3) }, spot(v.dp(6), v.dp(6), side = v.dp(1))) }; layoutParams = spot(FULL, v.dp(6), above = v.dp(4)) }).apply {
                gravity = Gravity.CENTER; background = v.tap(if (chosenOne) v.rounded(col.active, 14) else null, 14); contentDescription = label(d) + ", " + if (l.size == 1) s.tr("1 evento") else s.tr("{0} eventi", l.size); isSelected = chosenOne
                setOnClickListener { if (d.month != day.month) go(d) else { day = d; redraw(false) } }; setOnLongClickListener { newer(d); true }
            }, spot(0, v.dp(54), 1f)) } }) }
    }
    private fun list(g: List<LocalDate>) {
        for (d in g) { val l = Days.events(events, d); if (l.isNotEmpty()) dentro.addView(v.tab(v.caption(if (d == today) s.tr("Oggi, {0}", label(d)) else big(label(d)), 16, true, if (d == today) col.accent else col.caption).apply { layoutParams = spot(below = v.dp(9)) }).apply { l.forEach { addView(entry(it)) } }, spot(side = v.dp(12), below = v.dp(12))) }
        if (events.isEmpty() && am == 0) dentro.addView(v.tab(v.caption(s.tr("Niente in programma nelle prossime sei settimane."), 15, hue = col.muted)), spot(side = v.dp(12), below = v.dp(12)))
    }
    private fun week(g: List<LocalDate>, fromScratch: Boolean) {
        headOf.addView(v.row().apply { setPadding(v.dp(12 + HOURS), 0, v.dp(12), v.dp(8)); gravity = Gravity.TOP; g.forEach { d ->
            addView(v.stack(0, v.caption(label(d, "EEE"), 11.5, hue = if (d == today) col.accent else col.muted, rows = 1).apply { gravity = Gravity.CENTER }, v.caption(d.dayOfMonth.toString(), 16, true, if (d == today) col.accent else col.caption).apply { gravity = Gravity.CENTER }).apply {
                background = v.tap(if (d == day) v.rounded(col.active, 12) else null, 12); setPadding(0, v.dp(5), 0, v.dp(5)); contentDescription = label(d); setOnClickListener { day = d; redraw(false) }
                Days.events(events, d).filter { it.whole }.take(3).forEach { e -> addView(v.caption(without(e.heading), 10, true, rows = 1).apply { background = v.rounded(col.veiled(hue(e), .3f), 5); setPadding(v.dp(3), v.dp(1), v.dp(2), v.dp(1)); setOnClickListener { openUp(e) } }, spot(above = v.dp(2), side = v.dp(1))) }
            }, spot(0, bulk = 1f)) } })
        dentro.addView(Hours(g), spot(FULL, v.dp(24 * NOW), side = v.dp(12), below = v.dp(12)))
        if (fromScratch) scrolls.post { scrolls.scrollTo(0, v.dp(7 * NOW)) }
    }
    /** La griglia delle ore, con i blocchi degli eventi. Si apre sulle ore di lavoro, non a mezzanotte. */
    @SuppressLint("ViewConstructor")
    private inner class Hours(private val g: List<LocalDate>) : ViewGroup(s) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val place = HashMap<View, Pair<Int, Days.Spot>>(); private var y = 0f
        init {
            setWillNotDraw(false); background = v.rounded(col.surface, 24); clipToOutline = true
            g.forEachIndexed { i, d -> for (q in Days.spots(events, d)) { val e = q.event; val t = hue(e)
                val b = v.caption(without(e.heading), 10.5, true).apply { background = v.tap(android.graphics.drawable.LayerDrawable(arrayOf(v.rounded(col.surface, 7), v.rounded(col.veiled(t, .26f), 7, t)))); setPadding(v.dp(3), v.dp(2), v.dp(2), 0); alpha = if (e.maybe) .75f else 1f; contentDescription = moment(e) + " " + without(e.heading); setOnClickListener { openUp(e) } }
                place[b] = i to q; addView(b) } }
            setOnTouchListener { _, m -> y = m.y; x0 = m.x; false }
            setOnLongClickListener { val i = ((x0 - v.dp(HOURS)) / ((width - v.dp(HOURS)) / 7f)).toInt(); if (x0 > v.dp(HOURS) && i in 0..6) newer(g[i], (y / v.dp(NOW)).toInt().coerceIn(0, 23)); true }
        }
        private var x0 = 0f
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), v.dp(24 * NOW))
        override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = (width - v.dp(HOURS)) / 7f
            for ((x, d) in place) { val (i, q) = d; val wide = (w - v.dp(2)) / q.columns; val sx = (v.dp(HOURS) + w * i + wide * q.stack).toInt(); val up = q.from * v.dp(NOW) / 60; val tall = (q.a - q.from) * v.dp(NOW) / 60 - v.dp(2)
                x.measure(MeasureSpec.makeMeasureSpec(wide.toInt() - 1, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY)); x.layout(sx, up, sx + wide.toInt() - 1, up + tall) }
        }
        override fun onDraw(k: Canvas) {
            val w = (width - v.dp(HOURS)) / 7f; p.textSize = v.dp(10.5).toFloat(); p.textAlign = Paint.Align.RIGHT
            for (h in 1..23) { val yy = v.dp(h * NOW).toFloat(); p.color = col.border; k.drawRect(v.dp(HOURS).toFloat(), yy, width.toFloat(), yy + 1, p); p.color = col.muted; k.drawText("$h:00", v.dp(HOURS - 5).toFloat(), yy + v.dp(4), p) }
            p.color = col.border; for (i in 0..6) k.drawRect(v.dp(HOURS) + w * i, 0f, v.dp(HOURS) + w * i + 1, height.toFloat(), p)
            val i = g.indexOf(today); if (i >= 0) { val n = LocalTime.now(); val yy = (n.hour * 60 + n.minute) * v.dp(NOW) / 60f; p.color = Colors.RED; k.drawRect(v.dp(HOURS) + w * i, yy - v.dp(1), v.dp(HOURS) + w * (i + 1), yy + v.dp(1), p) }
        }
    }

    // ---- calendari e eventi -----------------------------------------------------------------------------

    private fun save(a: Agenda, j: JSONObject) = s.perform({ JSONArray(Api.caption(s, "PUT", "/api/calendars/" + Api.q(a.id), JSONObject().put("name", j.getString("name")).put("color", j.getString("color")).put("visible", j.getBoolean("visible")))).subjects() }) { sources = it; redraw(false); readAgain() }
    private fun handle() { Calendars(s, sources.orEmpty()) { sources = it; redraw(false); readAgain() } }
    fun newer(g: LocalDate = day, at: Int? = null) {
        val all = agendas; val l = all.filter { it.writes }
        if (l.isEmpty()) { if (all.isEmpty()) handle() else s.notice(s.tr("I calendari collegati si possono solo leggere.")); return }
        val latest = Store.belongsTo(s).getString("ultimoCalendario", null)
        form(null, EventForm.newer((l.find { it.id == latest } ?: l.find { it.isSeen } ?: l[0]).id, g, LocalDateTime.now(), at), l)
    }
    private fun openUp(e: Event) { val his = agendas.filter { it.id == e.calendar }; if (e.change) form(e, EventForm.belongsTo(e), his) else toRead(e, his.firstOrNull()) }
    private fun Sheet.piece(label: String, x: View) { if (label.isNotEmpty()) bodyOf.addView(v.labelOf(label).apply { layoutParams = spot(above = v.dp(14), below = v.dp(7)) }); bodyOf.addView(x) }
    private fun Sheet.guests(e: Event) { if (e.guests.isNotEmpty()) { piece(s.tr("Invitati"), v.caption(e.guests.joinToString(", "), 15)); e.organize?.let { bodyOf.addView(v.explain(s.tr("Organizza {0}", it))) } } }
    private fun toRead(e: Event, a: Agenda?) = Sheet(s, without(e.heading)).run {
        bodyOf.addView(v.caption(big(label(e.days.first, "EEEEdMMMMyyyy")) + "\n" + moment(e), 16))
        if (e.locationOf.isNotBlank()) piece(s.tr("Luogo"), v.caption(e.locationOf, 15.5).apply { setTextIsSelectable(true) })
        if (e.noteList.isNotBlank()) piece(s.tr("Note"), v.caption(e.noteList, 15.5).apply { setTextIsSelectable(true) })
        guests(e); bodyOf.addView(v.explain(s.tr("{0}: questo calendario si può solo leggere.", a?.label ?: "")).apply { layoutParams = spot(above = v.dp(14)) }); openUp()
    }
    private fun form(e: Event?, initial: EventForm, l: List<Agenda>) {
        val f = Sheet(s, if (e == null) s.tr("Nuovo evento") else s.tr("Modifica evento"), whole = true, grigio = false)
        var m = initial; val serie = e != null && e.itRepeats && e.time == null
        fun note(t: String) = f.bodyOf.addView(v.note(R.drawable.i_info, t, bottomOf = col.active))
        if (serie) note(s.tr("Fa parte di una serie: le modifiche valgono per tutte le volte."))
        if (e?.time != null) note(s.tr("È una volta cambiata a mano: le modifiche valgono solo per questa."))
        if (e != null && e.guests.isNotEmpty()) note(s.tr("Ci sono invitati: Posta non li avvisa dei cambiamenti. Il servizio del calendario potrebbe farlo da solo."))
        val sentences = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val label = v.inputField(s.tr("Titolo"), sentences).apply { textSize = 18f; setText(m.heading); isSingleLine = true }
        f.bodyOf.addView(label)
        lateinit var redo: () -> Unit
        f.bodyOf.addView(v.chosen(s.tr("Tutto il giorno"), m.whole) { m = m.copy(whole = it); redo() }.apply { layoutParams = spot(above = v.dp(12)) })
        val date = v.stack(0); f.bodyOf.addView(date)
        val locationOf = v.inputField(s.tr("Luogo"), sentences).apply { setText(m.locationOf); isSingleLine = true }; val noteList = v.inputField(s.tr("Note"), sentences or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply { setText(m.noteList); minLines = 3; gravity = Gravity.TOP }
        fun iconButton(t: String, n: String, perform: () -> Unit) = v.caption(t, 15.5, rows = 1).apply { background = v.tap(v.rounded(col.veil, 14)); gravity = Gravity.CENTER; minHeight = v.dp(46); contentDescription = "$n: $t"; accessibilityDelegate = Ui.PUSH; setOnClickListener { s.hideKeyboard(); perform() } }
        fun timeOf(h: LocalTime) = When.rightNow(s, LocalDate.now().atTime(h).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val repetitions = listOfNotNull("" to s.tr("Mai"), if (initial.repeatOf == "custom") "custom" to s.tr("Come ora (regola particolare)") else null, "daily" to s.tr("Ogni giorno"), "weekly" to s.tr("Ogni settimana"), "monthly" to s.tr("Ogni mese"), "yearly" to s.tr("Ogni anno"))
        redo = {
            date.removeAllViews()
            fun mailRow(n: String, g: LocalDate, h: LocalTime, withDay: (LocalDate) -> Unit, withNow: (LocalTime) -> Unit) {
                date.addView(v.labelOf(n).apply { layoutParams = spot(above = v.dp(12), below = v.dp(7)) })
                date.addView(v.row(iconButton(label(g, "EEEdMMMyyyy"), n) { s.chooseDay(g) { withDay(it); redo() } }.apply { layoutParams = spot(0, bulk = 1.8f) }).apply { if (!m.whole) addView(iconButton(timeOf(h), n) { s.chooseNow(h) { withNow(it); redo() } }, spot(0, bulk = 1f).apply { marginStart = v.dp(8) }) })
            }
            mailRow(s.tr("Inizio"), m.fromThe, m.atFrom, { m = m.withStart(it, m.atFrom) }, { m = m.withStart(m.fromThe, it) })
            mailRow(s.tr("Fine"), m.toward, m.atA, { m = m.copy(toward = it) }, { m = m.copy(atA = it) })
            if (e?.time == null) {
                date.addView(v.labelOf(s.tr("Si ripete")).apply { layoutParams = spot(above = v.dp(14), below = v.dp(7)) })
                date.addView(v.dropdown(repetitions.first { it.first == m.repeatOf }.second, s.tr("Si ripete")) { s.choose(s.tr("Si ripete"), repetitions.map { (k, n) -> Screen.Entry(n, chosen = k == m.repeatOf) { m = m.copy(repeatOf = k, untilTo = if (k.isEmpty()) null else m.untilTo); redo() } }) })
                if (m.repeatOf.isNotEmpty() && m.repeatOf != "custom") {
                    date.addView(v.labelOf(s.tr("Fino al (facoltativo)")).apply { layoutParams = spot(above = v.dp(14), below = v.dp(7)) })
                    date.addView(v.row(iconButton(m.untilTo?.let { label(it, "dMMMyyyy") } ?: s.tr("Per sempre"), s.tr("Fino al")) { s.chooseDay(m.untilTo ?: m.fromThe.plusMonths(1)) { m = m.copy(untilTo = it); redo() } }.apply { layoutParams = spot(0, bulk = 1f) }).apply { if (m.untilTo != null) addView(v.glyph(R.drawable.i_close, s.tr("Togli")) { m = m.copy(untilTo = null); redo() }) })
                }
                if (serie && m.repeatOf.isEmpty()) date.addView(v.caption(s.tr("Resta solo questo appuntamento: le altre volte, anche quelle passate, spariscono."), 13.5, hue = col.danger).apply { layoutParams = spot(above = v.dp(8)) })
            }
        }
        redo()
        if (e == null && l.size > 1) f.piece(s.tr("Calendario"), v.dropdown(l.first { it.id == m.calendar }.label, s.tr("Calendario")) { t -> s.choose(s.tr("Calendario"), l.map { a -> Screen.Entry(a.label, R.drawable.i_calendar, a.id == m.calendar, shade = a.hue) { m = m.copy(calendar = a.id); t.text = a.label } }) })
        else f.piece(s.tr("Calendario"), v.caption(l.firstOrNull()?.label ?: "", 16))
        f.piece(s.tr("Luogo"), locationOf); f.piece(s.tr("Note"), noteList); if (e != null) f.guests(e)
        fun atPresent() = m.copy(heading = label.text.toString(), locationOf = locationOf.text.toString(), noteList = noteList.text.toString())
        fun finished(t: String, g: LocalDate? = null) { f.shut(); if (g != null) day = g; s.notice(t); redraw(false); readAgain() }
        lateinit var ok: TextView
        ok = v.button(s.tr("Salva")) {
            val x = atPresent(); val no = x.mistake(if (e == null) null else initial)
            if (no != null) s.notice(s.tr(no)) else {
                ok.isEnabled = false; ok.alpha = .5f; s.hideKeyboard(); val j = x.json(if (e == null) null else initial)
                s.perform({ if (e == null) Api.caption(s, "POST", "/api/events", JSONObject().put("calendarId", x.calendar).put("event", j), 60_000) else Api.caption(s, "PUT", "/api/events", JSONObject().put("target", e.targetSpot()).put("event", j), 60_000) }, { ok.isEnabled = true; ok.alpha = 1f; s.slip(it) }) {
                    if (e == null) Store.belongsTo(s).edit().putString("ultimoCalendario", x.calendar).apply(); finished(if (e == null) s.tr("Evento creato") else s.tr("Evento aggiornato"), x.fromThe)
                }
            }
        }
        fun via(una: Boolean) = s.perform({ Api.caption(s, "POST", "/api/events/delete", JSONObject().put("target", e!!.targetSpot()).put("single", una).put("tz", ZoneId.systemDefault().id), 60_000) }) { finished(s.tr("Evento eliminato")) }
        if (e == null) f.push(ok) else f.push(v.button(s.tr("Elimina"), false, redOne = true) {
            if (e.itRepeats) s.choose(s.tr("Eliminare…"), listOf(Screen.Entry(s.tr("Solo questa volta"), R.drawable.i_delete, redOne = true) { via(true) }, Screen.Entry(s.tr("Tutta la serie"), R.drawable.i_repeat, redOne = true) { via(false) }))
            else s.ask(s.tr("Eliminare questo evento?"), without(e.heading), s.tr("Elimina"), true) { via(false) }
        }, ok)
        f.beforeClosing = { if (atPresent() == initial) false else { s.ask(s.tr("Buttare le modifiche?"), s.tr("Quello che hai cambiato non è salvato."), s.tr("Butta"), true) { f.shut() }; true } }
        f.openUp()
        if (e == null) label.requestFocus()
    }
    private companion object { const val NOW = 46; const val HOURS = 38 }
}
