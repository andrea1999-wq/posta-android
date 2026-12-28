package it.posta.app

import android.annotation.SuppressLint
import android.graphics.*
import android.view.*
import android.widget.*
import java.time.*
import org.json.*

/** Un calendario collegato. */
internal class Agenda(val dati: JSONObject) { val id: String = dati.getString("id"); val nome: String = dati.optString("name"); val colore = try { Color.parseColor(dati.optString("color")) } catch (e: IllegalArgumentException) { Vista.BLU }; val siVede = dati.optBoolean("visible"); val scrive = dati.optBoolean("writable") }

/** La pagina del calendario: mese, settimana o elenco, con sotto gli eventi del giorno e i calendari. */
internal class Calendario(private val s: MainActivity) {
    private val v = s.v; private val col = v.col
    private var oggi = LocalDate.now(); private var giorno = oggi
    private var vista1 = Dati.di(s).getInt("vistaCalendario", 0)
    private var fonti: List<JSONObject>? = null; private var eventi: List<Evento> = emptyList(); private var errori: List<String> = emptyList(); private var letto = ""; private var sto = 0
    private val agende get() = fonti.orEmpty().flatMap { it.optJSONArray("calendars").oggetti().map(::Agenda) }

    private val titolo = v.testo("", 22, true, righe = 1).apply { layoutParams = posto(0, v.dp(34), 1f); gravity = android.view.Gravity.CENTER_VERTICAL; setAutoSizeTextTypeUniformWithConfiguration(13, 22, 1, android.util.TypedValue.COMPLEX_UNIT_SP) }
    private val giro = v.aspetta().apply { layoutParams = posto(v.dp(20), v.dp(20), lato = v.dp(8)); visibility = View.INVISIBLE }
    private val capo = v.colonna(0)
    private val dentro = v.colonna(0)
    private val scorre = ScrollView(s).apply { isVerticalScrollBarEnabled = false; clipToPadding = false; isFillViewport = true; addView(dentro) }
    /** Searching among the events: the field takes the place of the views. */
    private var cercando = false; private var trovati: List<Evento>? = null; private var guasti: List<String> = emptyList(); private var giroCerca = 0
    private val campo = v.cerca(s.tr("Cerca fra gli appuntamenti"), col.superficie).apply { visibility = View.GONE; layoutParams = posto(0, peso = 1f); filters = arrayOf(android.text.InputFilter.LengthFilter(200)) }
    private val chiedi = Runnable { trova() }
    private val lente = v.icona(R.drawable.i_cerca, s.tr("Cerca"), dentro = 19) { cerca(!cercando) }.apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(4) }
    private val viste = v.segmenti(listOf(s.tr("Mese"), s.tr("Settimana"), s.tr("Elenco")), vista1) { vista1 = it; Dati.di(s).edit().putInt("vistaCalendario", it).apply(); disegna(true); leggiEventi() }.apply { layoutParams = posto(0, peso = 1f) }
    val vista = v.colonna(0, v.fila(v.icona(R.drawable.i_menu, s.tr("Cartelle"), v.col.testo) { s.apriMenu() }, titolo, giro, v.bottone(s.tr("Oggi"), false, alto = 42) { if (cercando) cerca(false); vai(LocalDate.now()) }.apply { layoutParams = posto(GIUSTO) }, v.icona(R.drawable.i_sinistra, s.tr("Indietro")) { sposta(-1) }, v.icona(R.drawable.i_destra, s.tr("Avanti")) { sposta(1) }).apply { setPadding(v.dp(8), v.dp(8), v.dp(12), v.dp(10)) },
        v.fila(viste, campo, lente).apply { layoutParams = posto(lato = v.dp(12), sotto = v.dp(12)) }, capo, scorre.apply { layoutParams = posto(PIENO, 0, 1f) })
    init {
        campo.setOnEditorActionListener { _, _, _ -> s.nascondiTastiera(); true }
        campo.quandoCambia { if (cercando) { Schermata.FILO.removeCallbacks(chiedi); Schermata.FILO.postDelayed(chiedi, 300) } }
        disegna(true)
    }
    /** Where a notice wants to go. */
    fun mostra(g: LocalDate) { if (cercando) cerca(false); vai(g) }
    /** True if there was a search to close. */
    fun indietro(): Boolean { if (!cercando) return false; cerca(false); return true }
    private fun cerca(si: Boolean) {
        cercando = si; giroCerca++; trovati = null; guasti = emptyList(); viste.visibility = if (si) View.GONE else View.VISIBLE; campo.visibility = if (si) View.VISIBLE else View.GONE
        lente.setImageResource(if (si) R.drawable.i_chiudi else R.drawable.i_cerca); s.tr(if (si) "Chiudi la ricerca" else "Cerca").let { lente.contentDescription = it; lente.tooltipText = it }
        campo.setText(""); if (si) { campo.requestFocus(); s.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(campo, 0) } else { s.nascondiTastiera(); campo.clearFocus() }
        disegna(false)
    }
    private fun trova() {
        val q = campo.text.toString().trim(); val n = ++giroCerca; if (!cercando) return
        if (q.length < 2) { trovati = null; guasti = emptyList(); disegna(false); return }
        giro.visibility = View.VISIBLE; sto++
        fun fine() { if (--sto == 0) giro.visibility = View.INVISIBLE }
        s.fai({ Api.ogg(s, "GET", "/api/events/search?q=${Api.q(q)}&tz=${Api.q(ZoneId.systemDefault().id)}", tempo = 75_000) }, { e -> fine(); if (n == giroCerca) { trovati = emptyList(); guasti = listOf(Api.spiega(s, e)); disegna(false) } }) { j ->
            fine(); if (n == giroCerca) { trovati = j.optJSONArray("events").oggetti().map(::Evento); guasti = j.optJSONArray("errors").oggetti().map { it.optString("name") + ": " + it.optString("error") }; disegna(false) }
        }
    }
    /** What was found, from last year to next: first what is still to come. */
    private fun mostraTrovati() {
        for (e in guasti) dentro.addView(v.nota(R.drawable.i_attento, e, colore = col.pericolo, fondo = col.velata(col.pericolo, .1f)), posto(lato = v.dp(12), sotto = v.dp(10)))
        val l = trovati; val adesso = Instant.now()
        val (dopo, prima) = l.orEmpty().partition { if (it.intero) it.giorni.second >= oggi else it.a.toInstant() >= adesso }
        for ((nome, voci) in listOf(s.tr("In arrivo") to dopo, s.tr("Passati") to prima.reversed())) if (voci.isNotEmpty()) dentro.addView(v.scheda(v.testo(nome, 16, true).apply { layoutParams = posto(sotto = v.dp(9)) }).apply { voci.forEach { addView(voce(it, true)) } }, posto(lato = v.dp(12), sotto = v.dp(12)))
        if (l.isNullOrEmpty() && guasti.isEmpty()) dentro.addView(v.scheda(v.testo(if (l == null) s.tr("Scrivi un titolo, un luogo o una persona.") else s.tr("Nessun appuntamento con queste parole, da un anno fa a fra un anno."), 15, colore = col.tenue)), posto(lato = v.dp(12), sotto = v.dp(12)))
    }
    fun piede(n: Int) = scorre.setPadding(0, 0, 0, n)

    private fun giorni() = when (vista1) { 0 -> Giorni.mese(giorno); 1 -> Giorni.fila(Giorni.lunedi(giorno), 7); else -> Giorni.fila(giorno, 42) }
    private fun sposta(n: Long) = vai(when (vista1) { 0 -> giorno.plusMonths(n); 1 -> giorno.plusWeeks(n); else -> giorno.plusDays(42 * n) })
    private fun vai(g: LocalDate) { giorno = g; disegna(false); leggiEventi() }

    fun leggi() {
        if (oggi != LocalDate.now()) { if (giorno == oggi) giorno = LocalDate.now(); oggi = LocalDate.now() }
        letto = ""
        s.fai({ Scorta.lista(s, "/api/calendars") }, { e -> if (fonti == null) { errori = listOf(Api.spiega(s, e)); disegna(false) } else s.sbaglio(e) }) { fonti = it; disegna(false); leggiEventi() }
    }
    private fun leggiEventi() {
        if (agende.isEmpty()) { eventi = emptyList(); return }
        val g = giorni(); val z = ZoneId.systemDefault(); val da = g.first().atStartOfDay(z).toInstant(); val a = g.last().plusDays(1).atStartOfDay(z).toInstant(); val quale = "$da/$a"
        if (quale == letto) return
        letto = quale; sto++; giro.visibility = View.VISIBLE
        fun fine() { if (--sto == 0) giro.visibility = View.INVISIBLE }
        s.fai({ Scorta.ogg(s, "/api/events?from=${Api.q(da)}&to=${Api.q(a)}&tz=${Api.q(z.id)}", tempo = 60_000) }, { e -> fine(); if (letto == quale) { letto = ""; errori = listOf(Api.spiega(s, e)); disegna(false) } }) { j ->
            fine()
            if (letto == quale) { eventi = j.optJSONArray("events").oggetti().map(::Evento); errori = j.optJSONArray("errors").oggetti().map { it.optString("name") + ": " + it.optString("error") }; disegna(false) }
        }
    }
    private fun rileggi() { letto = ""; leggiEventi() }

    // ---- disegno --------------------------------------------------------------------------------------

    private fun grande(t: String) = t.replaceFirstChar { it.uppercase() }
    private fun nome(g: LocalDate, forma: String = "EEEEdMMMM") = Quando.forma(s, forma, g)
    private fun colore(e: Evento) = agende.find { it.id == e.calendario }?.colore ?: col.tenue
    private fun senza(t: String) = t.ifBlank { s.tr("(senza titolo)") }
    private fun quando(e: Evento): String {
        val (p, u) = e.giorni; fun h(t: ZonedDateTime) = Quando.ora(s, t.toInstant().toEpochMilli())
        return if (e.intero) (if (p == u) s.tr("Tutto il giorno") else nome(p, "dMMM") + " – " + nome(u, "dMMM")) else if (p == u) h(e.da) + " – " + h(e.a) else nome(p, "dMMM") + " " + h(e.da) + " – " + nome(u, "dMMM") + " " + h(e.a)
    }
    private fun voce(e: Evento, /** Says the day too: outside a day's list. */ conGiorno: Boolean = false) = v.fila(View(s).apply { background = v.tondo(colore(e), 2); layoutParams = posto(v.dp(4), PIENO) }, v.colonna(0, v.testo((if (conGiorno) nome(e.giorni.first, "EEEdMMMMyyyy") + " · " else "") + quando(e), 12.5, colore = col.testo2), v.fila(v.testo(senza(e.titolo), 15.5, true).apply { layoutParams = posto(GIUSTO, peso = 0f) }).apply {
        if (e.siRipete) addView(v.figura(R.drawable.i_ripeti, col.tenue, 13).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }); if (!e.cambia) addView(v.figura(R.drawable.i_lucchetto, col.tenue, 13).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) })
    }).apply { if (e.luogo.isNotBlank() && e.luogo != e.riunione) addView(v.testo(v.conIcona(e.luogo, R.drawable.i_luogo, col.testo2, 12), 12.5, colore = col.testo2, righe = 2)); setPadding(v.dp(12), v.dp(9), v.dp(12), v.dp(9)); layoutParams = posto(0, peso = 1f) }).apply {
        background = v.tocco(v.tondo(col.velata(colore(e), if (col.scuro) .18f else .10f), 14)); clipToOutline = true; alpha = if (e.forse) .75f else 1f; layoutParams = posto(sotto = v.dp(6)); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { apri(e) }
        e.riunione?.let { u -> addView(v.icona(R.drawable.i_video, s.tr("Partecipa"), col.accento, dentro = 19) { s.apriNelBrowser(u) }) }
    }

    private fun disegna(daCapo: Boolean) {
        val g = giorni()
        titolo.text = grande(when (vista1) { 0 -> nome(giorno, "MMMMyyyy"); 1 -> nome(g[0], "dMMM") + " – " + nome(g[6], "dMMM"); else -> nome(g.first(), "dMMM") + " – " + nome(g.last(), "dMMM") })
        capo.removeAllViews(); dentro.removeAllViews()
        if (!cercando) for (e in errori) dentro.addView(v.nota(R.drawable.i_attento, e, colore = col.pericolo, fondo = col.velata(col.pericolo, .1f)), posto(lato = v.dp(12), sotto = v.dp(10)))
        if (fonti == null) { if (errori.isEmpty()) dentro.addView(v.gira()); return }
        if (agende.isEmpty()) { dentro.gravity = Gravity.CENTER; dentro.addView(v.vuota(R.drawable.i_calendario_piu, s.tr("Ancora nessun calendario."), v.bottone(s.tr("Collega un calendario")) { gestisci() }.apply { layoutParams = posto(GIUSTO) })); return }
        dentro.gravity = Gravity.TOP
        if (cercando) { mostraTrovati(); return }
        when (vista1) { 0 -> dentro.addView(mese(g), posto(lato = v.dp(12), sotto = v.dp(12))); 1 -> settimana(g, daCapo); else -> elenco(g) }
        if (vista1 != 2) {
            val l = Giorni.eventi(eventi, giorno)
            dentro.addView(v.scheda(v.testo(if (giorno == oggi) s.tr("Oggi, {0}", nome(giorno)) else grande(nome(giorno)), 17, true).apply { layoutParams = posto(sotto = v.dp(10)) }).apply { l.forEach { addView(voce(it)) }; if (l.isEmpty()) addView(v.testo(s.tr("Niente in programma."), 15, colore = col.tenue)) }, posto(lato = v.dp(12), sotto = v.dp(12)))
        }
        dentro.addView(v.scheda(v.fila(v.testo(s.tr("Calendari"), 17, true).apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_impostazioni, s.tr("Gestisci i calendari"), misura = 38, dentro = 18) { gestisci() })).apply {
            for (a in agende) addView(v.fila(casella(a.siVede, a.colore), v.testo(a.nome, 16, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } }).apply {
                if (!a.scrive) addView(v.figura(R.drawable.i_lucchetto, col.tenue, 14)); minimumHeight = v.dp(44); background = v.tocco(null, 12); contentDescription = s.tr("Mostra {0}", a.nome); isSelected = a.siVede
                setOnClickListener { salva(a, JSONObject(a.dati.toString()).put("visible", !a.siVede)) }
            })
        }, posto(lato = v.dp(12), sotto = v.dp(12)))
    }
    private fun casella(si: Boolean, tinta: Int) = FrameLayout(s).apply { background = if (si) v.tondo(tinta, 7) else android.graphics.drawable.GradientDrawable().apply { cornerRadius = v.dp(7).toFloat(); setStroke(v.dp(2), tinta) }; layoutParams = posto(v.dp(22), v.dp(22)); if (si) addView(v.figura(R.drawable.i_fatto, Color.WHITE, 15), FrameLayout.LayoutParams(v.dp(15), v.dp(15), Gravity.CENTER)) }

    private fun mese(g: List<LocalDate>) = v.colonna(8).apply {
        background = v.tondo(col.superficie, 24)
        addView(v.fila().apply { g.take(7).forEach { d -> addView(v.testo(nome(d, "EEE"), 12, true, col.tenue, 1).apply { gravity = Gravity.CENTER }, posto(0, peso = 1f)) }; setPadding(0, v.dp(6), 0, v.dp(6)) })
        g.chunked(7).forEach { sett -> addView(v.fila().apply { sett.forEach { d ->
            val l = Giorni.eventi(eventi, d); val scelto = d == giorno
            addView(v.colonna(0, v.testo(d.dayOfMonth.toString(), 15.5, d == oggi || scelto, if (d == oggi) Color.WHITE else if (d.month == giorno.month) col.testo else col.velata(col.tenue, .65f)).apply { gravity = Gravity.CENTER; if (d == oggi) background = v.tondo(col.pieno, 99); layoutParams = posto(v.dp(32), v.dp(32)).apply { gravity = Gravity.CENTER_HORIZONTAL } },
                v.fila().apply { gravity = Gravity.CENTER; l.take(4).forEach { e -> addView(View(s).apply { background = v.tondo(colore(e), 3) }, posto(v.dp(6), v.dp(6), lato = v.dp(1))) }; layoutParams = posto(PIENO, v.dp(6), sopra = v.dp(4)) }).apply {
                gravity = Gravity.CENTER; background = v.tocco(if (scelto) v.tondo(col.attivo, 14) else null, 14); contentDescription = nome(d) + ", " + if (l.size == 1) s.tr("1 evento") else s.tr("{0} eventi", l.size); isSelected = scelto
                setOnClickListener { if (d.month != giorno.month) vai(d) else { giorno = d; disegna(false) } }; setOnLongClickListener { nuovo(d); true }
            }, posto(0, v.dp(54), 1f)) } }) }
    }
    private fun elenco(g: List<LocalDate>) {
        for (d in g) { val l = Giorni.eventi(eventi, d); if (l.isNotEmpty()) dentro.addView(v.scheda(v.testo(if (d == oggi) s.tr("Oggi, {0}", nome(d)) else grande(nome(d)), 16, true, if (d == oggi) col.accento else col.testo).apply { layoutParams = posto(sotto = v.dp(9)) }).apply { l.forEach { addView(voce(it)) } }, posto(lato = v.dp(12), sotto = v.dp(12))) }
        if (eventi.isEmpty() && sto == 0) dentro.addView(v.scheda(v.testo(s.tr("Niente in programma nelle prossime sei settimane."), 15, colore = col.tenue)), posto(lato = v.dp(12), sotto = v.dp(12)))
    }
    private fun settimana(g: List<LocalDate>, daCapo: Boolean) {
        capo.addView(v.fila().apply { setPadding(v.dp(12 + ORE), 0, v.dp(12), v.dp(8)); gravity = Gravity.TOP; g.forEach { d ->
            addView(v.colonna(0, v.testo(nome(d, "EEE"), 11.5, colore = if (d == oggi) col.accento else col.tenue, righe = 1).apply { gravity = Gravity.CENTER }, v.testo(d.dayOfMonth.toString(), 16, true, if (d == oggi) col.accento else col.testo).apply { gravity = Gravity.CENTER }).apply {
                background = v.tocco(if (d == giorno) v.tondo(col.attivo, 12) else null, 12); setPadding(0, v.dp(5), 0, v.dp(5)); contentDescription = nome(d); setOnClickListener { giorno = d; disegna(false) }
                Giorni.eventi(eventi, d).filter { it.intero }.take(3).forEach { e -> addView(v.testo(senza(e.titolo), 10, true, righe = 1).apply { background = v.tondo(col.velata(colore(e), .3f), 5); setPadding(v.dp(3), v.dp(1), v.dp(2), v.dp(1)); setOnClickListener { apri(e) } }, posto(sopra = v.dp(2), lato = v.dp(1))) }
            }, posto(0, peso = 1f)) } })
        dentro.addView(Ore(g), posto(PIENO, v.dp(24 * ORA), lato = v.dp(12), sotto = v.dp(12)))
        if (daCapo) scorre.post { scorre.scrollTo(0, v.dp(7 * ORA)) }
    }
    /** La griglia delle ore, con i blocchi degli eventi. Si apre sulle ore di lavoro, non a mezzanotte. */
    @SuppressLint("ViewConstructor")
    private inner class Ore(private val g: List<LocalDate>) : ViewGroup(s) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val dove = HashMap<View, Pair<Int, Giorni.Posto>>(); private var y = 0f
        init {
            setWillNotDraw(false); background = v.tondo(col.superficie, 24); clipToOutline = true
            g.forEachIndexed { i, d -> for (q in Giorni.posti(eventi, d)) { val e = q.evento; val t = colore(e)
                val b = v.testo(senza(e.titolo), 10.5, true).apply { background = v.tocco(android.graphics.drawable.LayerDrawable(arrayOf(v.tondo(col.superficie, 7), v.tondo(col.velata(t, .26f), 7, t)))); setPadding(v.dp(3), v.dp(2), v.dp(2), 0); alpha = if (e.forse) .75f else 1f; contentDescription = quando(e) + " " + senza(e.titolo); setOnClickListener { apri(e) } }
                if (e.cambia) afferrabile(b, i, q)
                dove[b] = i to q; addView(b) } }
            setOnTouchListener { _, m -> y = m.y; x0 = m.x; false }
            setOnLongClickListener { val i = ((x0 - v.dp(ORE)) / ((width - v.dp(ORE)) / 7f)).toInt(); if (x0 > v.dp(ORE) && i in 0..6) nuovo(g[i], (y / v.dp(ORA)).toInt().coerceIn(0, 23)); true }
        }
        private var x0 = 0f; private var allungata: Pair<View, Int>? = null
        /** Held down, the event comes along with the finger; held by its lower edge, it gets longer. In steps of a quarter of an hour. */
        @SuppressLint("ClickableViewAccessibility")
        private fun afferrabile(b: TextView, i: Int, q: Giorni.Posto) {
            val e = q.evento; val scritta = b.text; var preso = false; var sotto = false; var da = 0f; var ultimaX = 0f; var ultimaY = 0f; var nuovo: Pair<String, String>? = null
            fun inOre(rawY: Float): Float { val o = IntArray(2); getLocationOnScreen(o); return rawY - o[1] }
            fun muovi() {
                val o = IntArray(2); getLocationOnScreen(o); val largo = (width - v.dp(ORE)) / 7f
                val minuti = Math.round((inOre(ultimaY) - da) / v.dp(ORA) * 60 / 15) * 15; val colonna = ((ultimaX - o[0] - v.dp(ORE)) / largo).toInt().coerceIn(0, 6)
                val t = if (sotto) Giorni.allungato(e, minuti) else Giorni.spostato(e, colonna - i, minuti); if (t == nuovo) return
                nuovo = t; b.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                if (sotto) { allungata = b to maxOf(v.dp(ORA) / 4, (q.a - q.da + minuti) * v.dp(ORA) / 60) - v.dp(2); requestLayout() } else { b.translationX = (colonna - i) * largo; b.translationY = minuti * v.dp(ORA) / 60f }
                fun h(x: String) = Quando.ora(s, Instant.parse(x).toEpochMilli())
                b.text = h(t.first) + " – " + h(t.second)
            }
            // Near the edges the hours scroll by themselves.
            val scorri = object : Runnable { override fun run() {
                if (!preso) return
                val o = IntArray(2); scorre.getLocationOnScreen(o); val passo = if (ultimaY > o[1] + scorre.height - scorre.paddingBottom - v.dp(30)) v.dp(6) else if (ultimaY < o[1] + v.dp(40)) -v.dp(6) else 0
                if (passo != 0) { val prima = scorre.scrollY; scorre.scrollBy(0, passo); if (scorre.scrollY != prima) muovi() }
                b.postOnAnimation(this)
            } }
            b.setOnLongClickListener { if (sto > 0) return@setOnLongClickListener true; preso = true; b.isPressed = false; b.elevation = v.dp(8).toFloat(); b.bringToFront(); b.alpha = .92f; b.parent.requestDisallowInterceptTouchEvent(true); b.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); b.postOnAnimation(scorri); true }
            b.setOnTouchListener { _, m ->
                ultimaX = m.rawX; ultimaY = m.rawY
                when (m.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { preso = false; nuovo = null; da = inOre(m.rawY); sotto = m.y > b.height - minOf(v.dp(14), b.height / 3) && e.giorni.second == g[i] }
                    MotionEvent.ACTION_MOVE -> if (preso) muovi()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (preso) { preso = false; val t = nuovo; b.text = scritta; if (m.actionMasked == MotionEvent.ACTION_UP && t != null && t != Giorni.spostato(e, 0)) salvaMosso(e, t) else disegna(false); return@setOnTouchListener true }
                }
                preso
            }
        }
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), v.dp(24 * ORA))
        override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = (width - v.dp(ORE)) / 7f
            for ((x, d) in dove) { val (i, q) = d; val largo = (w - v.dp(2)) / q.colonne; val sx = (v.dp(ORE) + w * i + largo * q.colonna).toInt(); val su = q.da * v.dp(ORA) / 60; val alto = allungata?.takeIf { it.first === x }?.second ?: ((q.a - q.da) * v.dp(ORA) / 60 - v.dp(2))
                x.measure(MeasureSpec.makeMeasureSpec(largo.toInt() - 1, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(alto, MeasureSpec.EXACTLY)); x.layout(sx, su, sx + largo.toInt() - 1, su + alto) }
        }
        override fun onDraw(k: Canvas) {
            val w = (width - v.dp(ORE)) / 7f; p.textSize = v.dp(10.5).toFloat(); p.textAlign = Paint.Align.RIGHT
            for (h in 1..23) { val yy = v.dp(h * ORA).toFloat(); p.color = col.bordo; k.drawRect(v.dp(ORE).toFloat(), yy, width.toFloat(), yy + 1, p); p.color = col.tenue; k.drawText("$h:00", v.dp(ORE - 5).toFloat(), yy + v.dp(4), p) }
            p.color = col.bordo; for (i in 0..6) k.drawRect(v.dp(ORE) + w * i, 0f, v.dp(ORE) + w * i + 1, height.toFloat(), p)
            val i = g.indexOf(oggi); if (i >= 0) { val n = LocalTime.now(); val yy = (n.hour * 60 + n.minute) * v.dp(ORA) / 60f; p.color = Colori.ROSSO; k.drawRect(v.dp(ORE) + w * i, yy - v.dp(1), v.dp(ORE) + w * (i + 1), yy + v.dp(1), p) }
        }
    }

    // ---- calendari e eventi -----------------------------------------------------------------------------

    private fun salva(a: Agenda, j: JSONObject) = s.fai({ JSONArray(Api.testo(s, "PUT", "/api/calendars/" + Api.q(a.id), JSONObject().put("name", j.getString("name")).put("color", j.getString("color")).put("visible", j.getBoolean("visible")))).oggetti() }) { fonti = it; disegna(false); rileggi() }
    private fun gestisci() { Calendari(s, fonti.orEmpty()) { fonti = it; disegna(false); rileggi() } }
    private fun salvaMosso(e: Evento, t: Pair<String, String>) {
        fun via() { sto++; giro.visibility = View.VISIBLE; fun fine() { if (--sto == 0) giro.visibility = View.INVISIBLE }
            s.fai({ Api.testo(s, "PUT", "/api/events", JSONObject().put("target", e.bersaglio()).put("event", Giorni.daSpostare(e, t)), 60_000) }, { x -> fine(); s.sbaglio(x); disegna(false); rileggi() }) { fine()
                s.avviso(s.tr("Spostato: {0}", quando(Evento(JSONObject().put("calendarId", e.calendario).put("start", t.first).put("end", t.second).put("allDay", e.intero))))); rileggi() } }
        val spiega = listOfNotNull(if (e.siRipete && e.volta == null) s.tr("Fa parte di una serie: si spostano tutte le volte.") else null, if (e.invitati.isNotEmpty()) s.tr("Gli invitati ricevono un avviso.") else null).joinToString(" ")
        if (spiega.isEmpty()) via() else { disegna(false); s.chiedi(s.tr("Spostare “{0}”?", senza(e.titolo)), spiega, s.tr("Sposta"), fai = ::via) }
    }
    fun nuovo(g: LocalDate = giorno, alle: Int? = null) {
        val tutte = agende; val l = tutte.filter { it.scrive }
        if (l.isEmpty()) { if (tutte.isEmpty()) gestisci() else s.avviso(s.tr("I calendari collegati si possono solo leggere.")); return }
        EventForm(s, fonti.orEmpty(), ::fatto).nuovo(Modulo.nuovo(EventForm.solito(s, l).id, g, LocalDateTime.now(), alle).copy(promemoria = EventForm.promemoria(s)), l)
    }
    private fun fatto(t: String, g: LocalDate?) { if (g != null) giorno = g; s.avviso(t); disegna(false); rileggi(); if (cercando) trova() }
    private fun apri(e: Evento) = EventForm(s, fonti.orEmpty(), ::fatto).apri(e)
    private companion object { const val ORA = 46; const val ORE = 38 }
}
