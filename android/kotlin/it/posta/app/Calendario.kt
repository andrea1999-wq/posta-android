package it.posta.app

import android.annotation.SuppressLint
import android.graphics.*
import android.text.InputType
import android.view.*
import android.widget.*
import java.time.*
import java.time.temporal.ChronoUnit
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
    val vista = v.colonna(0, v.fila(v.icona(R.drawable.i_menu, s.tr("Cartelle"), v.col.testo) { s.apriMenu() }, titolo, giro, v.bottone(s.tr("Oggi"), false, alto = 42) { vai(LocalDate.now()) }.apply { layoutParams = posto(GIUSTO) }, v.icona(R.drawable.i_sinistra, s.tr("Indietro")) { sposta(-1) }, v.icona(R.drawable.i_destra, s.tr("Avanti")) { sposta(1) }).apply { setPadding(v.dp(8), v.dp(8), v.dp(12), v.dp(10)) },
        v.segmenti(listOf(s.tr("Mese"), s.tr("Settimana"), s.tr("Elenco")), vista1) { vista1 = it; Dati.di(s).edit().putInt("vistaCalendario", it).apply(); disegna(true); leggiEventi() }.apply { layoutParams = posto(lato = v.dp(12), sotto = v.dp(12)) }, capo, scorre.apply { layoutParams = posto(PIENO, 0, 1f) })
    init { disegna(true) }
    fun piede(n: Int) = scorre.setPadding(0, 0, 0, n)

    private fun giorni() = when (vista1) { 0 -> Giorni.mese(giorno); 1 -> Giorni.fila(Giorni.lunedi(giorno), 7); else -> Giorni.fila(giorno, 42) }
    private fun sposta(n: Long) = vai(when (vista1) { 0 -> giorno.plusMonths(n); 1 -> giorno.plusWeeks(n); else -> giorno.plusDays(42 * n) })
    private fun vai(g: LocalDate) { giorno = g; disegna(false); leggiEventi() }

    fun leggi() {
        if (oggi != LocalDate.now()) { if (giorno == oggi) giorno = LocalDate.now(); oggi = LocalDate.now() }
        letto = ""
        s.fai({ Api.lista(s, "/api/calendars") }, { e -> if (fonti == null) { errori = listOf(Api.spiega(s, e)); disegna(false) } else s.sbaglio(e) }) { fonti = it; disegna(false); leggiEventi() }
    }
    /** `presto`: first what the server has ready, then the current ones. Older servers send the current ones right away. */
    private fun leggiEventi(presto: Boolean = true) {
        if (agende.isEmpty()) { eventi = emptyList(); return }
        val g = giorni(); val z = ZoneId.systemDefault(); val da = g.first().atStartOfDay(z).toInstant(); val a = g.last().plusDays(1).atStartOfDay(z).toInstant(); val quale = "$da/$a"
        if (quale == letto) return
        letto = quale; sto++; giro.visibility = View.VISIBLE
        fun fine() { if (--sto == 0) giro.visibility = View.INVISIBLE }
        s.fai({ Api.ogg(s, "GET", "/api/events?from=${Api.q(da)}&to=${Api.q(a)}&tz=${Api.q(z.id)}" + (if (presto) "&fast=1" else ""), tempo = 60_000) }, { e -> fine(); if (letto == quale) { letto = ""; errori = listOf(Api.spiega(s, e)); disegna(false) } }) { j ->
            fine()
            if (letto == quale) { eventi = j.optJSONArray("events").oggetti().map(::Evento); errori = j.optJSONArray("errors").oggetti().map { it.optString("name") + ": " + it.optString("error") }; disegna(false); if (presto && j.optBoolean("stale")) rileggi() }
        }
    }
    private fun rileggi() { letto = ""; leggiEventi(false) }

    // ---- disegno --------------------------------------------------------------------------------------

    private fun grande(t: String) = t.replaceFirstChar { it.uppercase() }
    private fun nome(g: LocalDate, forma: String = "EEEEdMMMM") = Quando.forma(s, forma, g)
    private fun colore(e: Evento) = agende.find { it.id == e.calendario }?.colore ?: col.tenue
    private fun senza(t: String) = t.ifBlank { s.tr("(senza titolo)") }
    private fun quando(e: Evento): String {
        val (p, u) = e.giorni; fun h(t: ZonedDateTime) = Quando.ora(s, t.toInstant().toEpochMilli())
        return if (e.intero) (if (p == u) s.tr("Tutto il giorno") else nome(p, "dMMM") + " – " + nome(u, "dMMM")) else if (p == u) h(e.da) + " – " + h(e.a) else nome(p, "dMMM") + " " + h(e.da) + " – " + nome(u, "dMMM") + " " + h(e.a)
    }
    private fun voce(e: Evento) = v.fila(View(s).apply { background = v.tondo(colore(e), 2); layoutParams = posto(v.dp(4), PIENO) }, v.colonna(0, v.testo(quando(e), 12.5, colore = col.testo2), v.fila(v.testo(senza(e.titolo), 15.5, true).apply { layoutParams = posto(GIUSTO, peso = 0f) }).apply {
        if (e.siRipete) addView(v.figura(R.drawable.i_ripeti, col.tenue, 13).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }); if (!e.cambia) addView(v.figura(R.drawable.i_lucchetto, col.tenue, 13).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) })
    }).apply { if (e.luogo.isNotBlank()) addView(v.testo(v.conIcona(e.luogo, R.drawable.i_luogo, col.testo2, 12), 12.5, colore = col.testo2, righe = 2)); setPadding(v.dp(12), v.dp(9), v.dp(12), v.dp(9)); layoutParams = posto(0, peso = 1f) }).apply {
        background = v.tocco(v.tondo(col.velata(colore(e), if (col.scuro) .18f else .10f), 14)); clipToOutline = true; alpha = if (e.forse) .75f else 1f; layoutParams = posto(sotto = v.dp(6)); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { apri(e) }
    }

    private fun disegna(daCapo: Boolean) {
        val g = giorni()
        titolo.text = grande(when (vista1) { 0 -> nome(giorno, "MMMMyyyy"); 1 -> nome(g[0], "dMMM") + " – " + nome(g[6], "dMMM"); else -> nome(g.first(), "dMMM") + " – " + nome(g.last(), "dMMM") })
        capo.removeAllViews(); dentro.removeAllViews()
        for (e in errori) dentro.addView(v.nota(R.drawable.i_attento, e, colore = col.pericolo, fondo = col.velata(col.pericolo, .1f)), posto(lato = v.dp(12), sotto = v.dp(10)))
        if (fonti == null) { if (errori.isEmpty()) dentro.addView(v.gira()); return }
        if (agende.isEmpty()) { dentro.gravity = Gravity.CENTER; dentro.addView(v.vuota(R.drawable.i_calendario_piu, s.tr("Ancora nessun calendario."), v.bottone(s.tr("Collega un calendario")) { gestisci() }.apply { layoutParams = posto(GIUSTO) })); return }
        dentro.gravity = Gravity.TOP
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
                dove[b] = i to q; addView(b) } }
            setOnTouchListener { _, m -> y = m.y; x0 = m.x; false }
            setOnLongClickListener { val i = ((x0 - v.dp(ORE)) / ((width - v.dp(ORE)) / 7f)).toInt(); if (x0 > v.dp(ORE) && i in 0..6) nuovo(g[i], (y / v.dp(ORA)).toInt().coerceIn(0, 23)); true }
        }
        private var x0 = 0f
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), v.dp(24 * ORA))
        override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = (width - v.dp(ORE)) / 7f
            for ((x, d) in dove) { val (i, q) = d; val largo = (w - v.dp(2)) / q.colonne; val sx = (v.dp(ORE) + w * i + largo * q.colonna).toInt(); val su = q.da * v.dp(ORA) / 60; val alto = (q.a - q.da) * v.dp(ORA) / 60 - v.dp(2)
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
    fun nuovo(g: LocalDate = giorno, alle: Int? = null) {
        val tutte = agende; val l = tutte.filter { it.scrive }
        if (l.isEmpty()) { if (tutte.isEmpty()) gestisci() else s.avviso(s.tr("I calendari collegati si possono solo leggere.")); return }
        val ultimo = Dati.di(s).getString("ultimoCalendario", null)
        modulo(null, Modulo.nuovo((l.find { it.id == ultimo } ?: l.find { it.siVede } ?: l[0]).id, g, LocalDateTime.now(), alle), l)
    }
    private fun apri(e: Evento) { val suo = agende.filter { it.id == e.calendario }; if (e.cambia) modulo(e, Modulo.di(e), suo) else leggere(e, suo.firstOrNull()) }
    private fun Foglio.pezzo(nome: String, x: View) { if (nome.isNotEmpty()) corpo.addView(v.etichetta(nome).apply { layoutParams = posto(sopra = v.dp(14), sotto = v.dp(7)) }); corpo.addView(x) }
    private fun Foglio.invitati(e: Evento) { if (e.invitati.isNotEmpty()) { pezzo(s.tr("Invitati"), v.testo(e.invitati.joinToString(", "), 15)); e.organizza?.let { corpo.addView(v.spiega(s.tr("Organizza {0}", it))) } } }
    private fun leggere(e: Evento, a: Agenda?) = Foglio(s, senza(e.titolo)).run {
        corpo.addView(v.testo(grande(nome(e.giorni.first, "EEEEdMMMMyyyy")) + "\n" + quando(e), 16))
        if (e.luogo.isNotBlank()) pezzo(s.tr("Luogo"), v.testo(e.luogo, 15.5).apply { setTextIsSelectable(true) })
        if (e.note.isNotBlank()) pezzo(s.tr("Note"), v.testo(e.note, 15.5).apply { setTextIsSelectable(true) })
        invitati(e); corpo.addView(v.spiega(s.tr("{0}: questo calendario si può solo leggere.", a?.nome ?: "")).apply { layoutParams = posto(sopra = v.dp(14)) }); apri()
    }
    private fun modulo(e: Evento?, iniziale: Modulo, l: List<Agenda>) {
        val f = Foglio(s, if (e == null) s.tr("Nuovo evento") else s.tr("Modifica evento"), intero = true, grigio = false)
        var m = iniziale; val serie = e != null && e.siRipete && e.volta == null
        fun nota(t: String) = f.corpo.addView(v.nota(R.drawable.i_info, t, fondo = col.attivo))
        if (serie) nota(s.tr("Fa parte di una serie: le modifiche valgono per tutte le volte."))
        if (e?.volta != null) nota(s.tr("È una volta cambiata a mano: le modifiche valgono solo per questa."))
        if (e != null && e.invitati.isNotEmpty()) nota(s.tr("Ci sono invitati: Posta non li avvisa dei cambiamenti. Il servizio del calendario potrebbe farlo da solo."))
        val frasi = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val nome = v.campo(s.tr("Titolo"), frasi).apply { textSize = 18f; setText(m.titolo); isSingleLine = true }
        f.corpo.addView(nome)
        lateinit var rifai: () -> Unit
        f.corpo.addView(v.scelta(s.tr("Tutto il giorno"), m.intero) { m = m.copy(intero = it); rifai() }.apply { layoutParams = posto(sopra = v.dp(12)) })
        val date = v.colonna(0); f.corpo.addView(date)
        val luogo = v.campo(s.tr("Luogo"), frasi).apply { setText(m.luogo); isSingleLine = true }; val note = v.campo(s.tr("Note"), frasi or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply { setText(m.note); minLines = 3; gravity = Gravity.TOP }
        fun tasto(t: String, n: String, fai: () -> Unit) = v.testo(t, 15.5, righe = 1).apply { background = v.tocco(v.tondo(col.velo, 14)); gravity = Gravity.CENTER; minHeight = v.dp(46); contentDescription = "$n: $t"; accessibilityDelegate = Vista.PULSANTE; setOnClickListener { s.nascondiTastiera(); fai() } }
        fun oraDi(h: LocalTime) = Quando.ora(s, LocalDate.now().atTime(h).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val ripetizioni = listOfNotNull("" to s.tr("Mai"), if (iniziale.ripeti == "custom") "custom" to s.tr("Come ora (regola particolare)") else null, "daily" to s.tr("Ogni giorno"), "weekly" to s.tr("Ogni settimana"), "monthly" to s.tr("Ogni mese"), "yearly" to s.tr("Ogni anno"))
        rifai = {
            date.removeAllViews()
            fun riga(n: String, g: LocalDate, h: LocalTime, conGiorno: (LocalDate) -> Unit, conOra: (LocalTime) -> Unit) {
                date.addView(v.etichetta(n).apply { layoutParams = posto(sopra = v.dp(12), sotto = v.dp(7)) })
                date.addView(v.fila(tasto(nome(g, "EEEdMMMyyyy"), n) { s.scegliGiorno(g) { conGiorno(it); rifai() } }.apply { layoutParams = posto(0, peso = 1.8f) }).apply { if (!m.intero) addView(tasto(oraDi(h), n) { s.scegliOra(h) { conOra(it); rifai() } }, posto(0, peso = 1f).apply { marginStart = v.dp(8) }) })
            }
            riga(s.tr("Inizio"), m.dal, m.alleDa, { m = m.conInizio(it, m.alleDa) }, { m = m.conInizio(m.dal, it) })
            riga(s.tr("Fine"), m.al, m.alleA, { m = m.copy(al = it) }, { m = m.copy(alleA = it) })
            if (e?.volta == null) {
                date.addView(v.etichetta(s.tr("Si ripete")).apply { layoutParams = posto(sopra = v.dp(14), sotto = v.dp(7)) })
                date.addView(v.tendina(ripetizioni.first { it.first == m.ripeti }.second, s.tr("Si ripete")) { s.scegli(s.tr("Si ripete"), ripetizioni.map { (k, n) -> Schermata.Voce(n, scelta = k == m.ripeti) { m = m.copy(ripeti = k, finoAl = if (k.isEmpty()) null else m.finoAl); rifai() } }) })
                if (m.ripeti.isNotEmpty() && m.ripeti != "custom") {
                    date.addView(v.etichetta(s.tr("Fino al (facoltativo)")).apply { layoutParams = posto(sopra = v.dp(14), sotto = v.dp(7)) })
                    date.addView(v.fila(tasto(m.finoAl?.let { nome(it, "dMMMyyyy") } ?: s.tr("Per sempre"), s.tr("Fino al")) { s.scegliGiorno(m.finoAl ?: m.dal.plusMonths(1)) { m = m.copy(finoAl = it); rifai() } }.apply { layoutParams = posto(0, peso = 1f) }).apply { if (m.finoAl != null) addView(v.icona(R.drawable.i_chiudi, s.tr("Togli")) { m = m.copy(finoAl = null); rifai() }) })
                }
                if (serie && m.ripeti.isEmpty()) date.addView(v.testo(s.tr("Resta solo questo appuntamento: le altre volte, anche quelle passate, spariscono."), 13.5, colore = col.pericolo).apply { layoutParams = posto(sopra = v.dp(8)) })
            }
        }
        rifai()
        if (e == null && l.size > 1) f.pezzo(s.tr("Calendario"), v.tendina(l.first { it.id == m.calendario }.nome, s.tr("Calendario")) { t -> s.scegli(s.tr("Calendario"), l.map { a -> Schermata.Voce(a.nome, R.drawable.i_calendario, a.id == m.calendario, tinta = a.colore) { m = m.copy(calendario = a.id); t.text = a.nome } }) })
        else f.pezzo(s.tr("Calendario"), v.testo(l.firstOrNull()?.nome ?: "", 16))
        f.pezzo(s.tr("Luogo"), luogo); f.pezzo(s.tr("Note"), note); if (e != null) f.invitati(e)
        fun adesso() = m.copy(titolo = nome.text.toString(), luogo = luogo.text.toString(), note = note.text.toString())
        fun finito(t: String, g: LocalDate? = null) { f.chiudi(); if (g != null) giorno = g; s.avviso(t); disegna(false); rileggi() }
        lateinit var ok: TextView
        ok = v.bottone(s.tr("Salva")) {
            val x = adesso(); val no = x.errore(if (e == null) null else iniziale)
            if (no != null) s.avviso(s.tr(no)) else {
                ok.isEnabled = false; ok.alpha = .5f; s.nascondiTastiera(); val j = x.json(if (e == null) null else iniziale)
                s.fai({ if (e == null) Api.testo(s, "POST", "/api/events", JSONObject().put("calendarId", x.calendario).put("event", j), 60_000) else Api.testo(s, "PUT", "/api/events", JSONObject().put("target", e.bersaglio()).put("event", j), 60_000) }, { ok.isEnabled = true; ok.alpha = 1f; s.sbaglio(it) }) {
                    if (e == null) Dati.di(s).edit().putString("ultimoCalendario", x.calendario).apply(); finito(if (e == null) s.tr("Evento creato") else s.tr("Evento aggiornato"), x.dal)
                }
            }
        }
        fun via(una: Boolean) = s.fai({ Api.testo(s, "POST", "/api/events/delete", JSONObject().put("target", e!!.bersaglio()).put("single", una).put("tz", ZoneId.systemDefault().id), 60_000) }) { finito(s.tr("Evento eliminato")) }
        if (e == null) f.pulsanti(ok) else f.pulsanti(v.bottone(s.tr("Elimina"), false, rosso = true) {
            if (e.siRipete) s.scegli(s.tr("Eliminare…"), listOf(Schermata.Voce(s.tr("Solo questa volta"), R.drawable.i_elimina, rosso = true) { via(true) }, Schermata.Voce(s.tr("Tutta la serie"), R.drawable.i_ripeti, rosso = true) { via(false) }))
            else s.chiedi(s.tr("Eliminare questo evento?"), senza(e.titolo), s.tr("Elimina"), true) { via(false) }
        }, ok)
        f.primaDiChiudere = { if (adesso() == iniziale) false else { s.chiedi(s.tr("Buttare le modifiche?"), s.tr("Quello che hai cambiato non è salvato."), s.tr("Butta"), true) { f.chiudi() }; true } }
        f.apri()
        if (e == null) nome.requestFocus()
    }
    private companion object { const val ORA = 46; const val ORE = 38 }
}
