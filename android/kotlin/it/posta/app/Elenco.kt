package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.view.*
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

/** Un pezzo dell'elenco e il suo posto nella scheda: la prima riga ha gli angoli tondi in alto, l'ultima in basso. */
internal class Pezzo(val cosa: Any, val cima: Boolean, val fondo: Boolean)
/** L'inizio di una scheda della posta smart. */
internal class Testa(val quale: String, val nome: String, val righe: List<Riga>)
/** In fondo a una scheda chiusa. */
internal class Altri(val quale: String, val quanti: Int)

/** Il ritaglio di un pezzo di scheda; fuori restano i margini della pagina. */
@SuppressLint("ViewConstructor")
internal open class Carta(s: Schermata) : FrameLayout(s) {
    protected val v = s.v; protected val col = v.col
    val carta = FrameLayout(s)
    private var cima = false; private var fondo = false
    init {
        carta.setBackgroundColor(col.superficie); carta.clipToOutline = true
        carta.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(x: View, o: android.graphics.Outline) { val r = v.dp(24); o.setRoundRect(0, if (cima) 0 else -r, x.width, x.height + if (fondo) 0 else r, r.toFloat()) } }
        super.addView(carta, -1, LayoutParams(PIENO, GIUSTO).apply { leftMargin = v.dp(12); rightMargin = v.dp(12) })
    }
    fun angoli(p: Pezzo) { cima = p.cima; fondo = p.fondo; carta.invalidateOutline(); (carta.layoutParams as LayoutParams).bottomMargin = if (fondo) v.dp(12) else 0 }
}

/** Una riga dell'elenco: davanti il messaggio, dietro il colore del gesto. */
@SuppressLint("ViewConstructor")
internal class VistaRiga(s: Schermata, tieni: (VistaRiga) -> Unit) : Carta(s) {
    val dietro = v.figura(R.drawable.i_archivia, Color.WHITE, 24)
    val cerchio = Avatar(v)
    private val chi = v.testo("", 16.5, righe = 1).apply { layoutParams = posto(0, peso = 1f) }
    private val quanti = v.testo("", 12, true, col.tenue).apply { background = v.tondo(col.velo, 99); setPadding(v.dp(7), v.dp(1), v.dp(7), v.dp(1)); layoutParams = posto(GIUSTO).apply { marginStart = v.dp(6) } }
    private val data = v.testo("", 13.5, colore = col.tenue, righe = 1).apply { setPadding(v.dp(7), 0, 0, 0) }
    private val spam = v.testo(s.tr("Sembra spam"), 12, true, col.pericolo, righe = 1).apply { background = v.tondo(col.velata(col.pericolo, .12f), 99); setPadding(v.dp(8), v.dp(1), v.dp(8), v.dp(2)); layoutParams = posto(GIUSTO).apply { marginEnd = v.dp(6) } }
    private val oggetto = v.testo("", 15, righe = 1).apply { layoutParams = posto(0, peso = 1f) }
    private val casella = View(s).apply { layoutParams = posto(v.dp(8), v.dp(8)).apply { marginStart = v.dp(6) } }
    private val anteprima = v.testo("", 14.5, colore = col.tenue, righe = 2).apply { setLineSpacing(0f, 1.06f) }
    private fun segno(quale: Int, tinta: Int = col.tenue) = v.figura(quale, tinta, 15).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }
    private val occhio = segno(R.drawable.i_occhio); private val risposta = segno(R.drawable.i_rispondi); private val clip = segno(R.drawable.i_allegato); private val stella = segno(R.drawable.i_stella_piena, col.stella)
    private val punto = View(s).apply { background = v.tondo(col.accento, 5) }
    private val linea = View(s).apply { setBackgroundColor(col.bordo) }
    val davanti = FrameLayout(s).apply {
        background = v.tocco(android.graphics.drawable.ColorDrawable(col.superficie))
        addView(v.fila(cerchio, v.colonna(0, v.fila(chi, quanti, occhio, risposta, clip, stella, data), v.fila(spam, oggetto, casella).apply { layoutParams = posto(sopra = v.dp(1)) }, anteprima.apply { layoutParams = posto(sopra = v.dp(1)) }).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(14) } }).apply { gravity = Gravity.TOP; setPadding(v.dp(18), v.dp(11), v.dp(17), v.dp(12)) })
        addView(punto, LayoutParams(v.dp(8), v.dp(8)).apply { leftMargin = v.dp(6); topMargin = v.dp(29) })
        addView(linea, LayoutParams(PIENO, 1, Gravity.BOTTOM).apply { leftMargin = v.dp(76); rightMargin = v.dp(17) })
    }
    init {
        carta.addView(dietro, LayoutParams(v.dp(24), v.dp(24), Gravity.CENTER_VERTICAL).apply { setMargins(v.dp(24), 0, v.dp(24), 0) })
        carta.addView(davanti, LayoutParams(PIENO, GIUSTO))
        dietro.visibility = INVISIBLE
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        cerchio.setOnClickListener { tieni(this) }
    }
    fun riempi(s: Schermata, p: Pezzo, inviati: Boolean, scelta: Boolean, unite: Boolean) {
        val r = p.cosa as Riga
        angoli(p); linea.visibility = if (p.fondo) GONE else VISIBLE
        davanti.translationX = 0f; dietro.visibility = INVISIBLE; carta.setBackgroundColor(col.superficie)
        davanti.background = v.tocco(android.graphics.drawable.LayerDrawable(arrayOf(android.graphics.drawable.ColorDrawable(col.superficie), android.graphics.drawable.ColorDrawable(if (scelta) col.attivo else Color.TRANSPARENT))))
        val m = r.testa; val forte = if (r.letta) Typeface.DEFAULT else Typeface.DEFAULT_BOLD
        val nome = if (inviati) s.tr("A: {0}", m.a.joinToString(", ") { it.vista }.ifEmpty { s.tr("(nessun destinatario)") }) else Conversazioni.chi(r.filo, Posta::mio, s.tr("io")).ifEmpty { s.tr("(mittente sconosciuto)") }
        val altro = (if (inviati) m.a else r.filo.map { it.da }.lastOrNull { d -> d.any { !Posta.mio(it.indirizzo) } } ?: m.da).firstOrNull()
        cerchio.metti(altro); cerchio.scelto = scelta
        chi.text = nome; chi.typeface = forte; oggetto.typeface = forte
        oggetto.text = m.oggetto.ifBlank { s.tr("(senza oggetto)") }
        oggetto.setTextColor(if (r.letta) col.testo2 else col.testo)
        anteprima.text = m.anteprima; anteprima.visibility = if (m.anteprima.isBlank()) GONE else VISIBLE
        quanti.text = r.filo.size.toString()
        fun View.se(si: Boolean) { visibility = if (si) VISIBLE else GONE }
        quanti.se(r.filo.size > 1); punto.se(!r.letta); clip.se(r.allegati); stella.se(r.stella); risposta.se(m.risposto); occhio.se(m.aperture != null); spam.se(m.sembraSpam)
        m.aperture?.let { val si = it.optInt("opens") > 0; occhio.setImageResource(if (si) R.drawable.i_occhio else R.drawable.i_occhio_no); occhio.imageTintList = ColorStateList.valueOf(if (si) col.accento else col.tenue) }
        data.text = if (m.torna > 0) v.conIcona(Quando.torna(s, m.torna), R.drawable.i_sveglia, col.notifica, 13) else Quando.elenco(s, m.data)
        data.setTextColor(if (m.torna > 0) col.notifica else col.tenue)
        val c = if (unite) Posta.caselle.find { it.id == m.rif.casella } else null
        casella.se(c != null); if (c != null) casella.background = v.tondo(c.colore, 4)
        contentDescription = listOfNotNull(if (r.letta) null else s.tr("Non letto"), if (m.sembraSpam) s.tr("Sembra spam") else null, nome, oggetto.text, data.text.trim(), m.anteprima, c?.nome).joinToString(". ")
    }
}

/** Date e ore come le scrive la pagina web (web/src/util.ts e snooze.ts), nella lingua di Posta. */
internal object Quando {
    fun lingua(c: Context): Locale = Locale.forLanguageTag(Testi.lingua(c))
    fun forma(c: Context, quale: String, t: Long): String { val l = lingua(c); return SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(l, quale).replace('c', 'E'), l).format(Date(t)) }
    fun forma(c: Context, quale: String, g: java.time.LocalDate) = forma(c, quale, g.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
    private fun oraria(c: Context) = if (android.text.format.DateFormat.is24HourFormat(c)) "HHmm" else "hma"
    fun ora(c: Context, t: Long) = forma(c, oraria(c), t)
    private fun giorno(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    fun elenco(c: Context, t: Long): String {
        if (t == 0L) return ""
        val g = giorno(t); val oggi = java.time.LocalDate.now(); val fa = java.time.temporal.ChronoUnit.DAYS.between(g, oggi)
        return when { fa == 0L -> ora(c, t); fa == 1L -> Testi.di(c, "Ieri"); fa in 2..5 -> forma(c, "EEE", t); g.year == oggi.year -> forma(c, "dMMM", t); else -> forma(c, "dMMMyyyy", t) }
    }
    /** Quando torna o parte qualcosa: "oggi 18:00", "domani 08:00", "sab 08:00". */
    fun torna(c: Context, t: Long): String {
        val g = giorno(t); val oggi = java.time.LocalDate.now(); val fra = java.time.temporal.ChronoUnit.DAYS.between(oggi, g); val h = ora(c, t)
        return when { fra == 0L -> Testi.di(c, "oggi {0}", h); fra == 1L -> Testi.di(c, "domani {0}", h); fra in 2..5 -> forma(c, "EEE", t) + " " + h; else -> forma(c, if (g.year == oggi.year) "dMMM" else "dMMMyyyy", t) + ", " + h }
    }
    fun corta(c: Context, t: Long) = forma(c, "dMMM", t) + ", " + ora(c, t)
    fun intera(c: Context, t: Long) = if (t == 0L) "" else forma(c, "EEEdMMMyyyy", t) + ", " + ora(c, t)
}

/** L'elenco con i due gesti: di lato si agisce su una riga, in giù dalla cima si aggiorna. */
@SuppressLint("ViewConstructor")
internal class Scorrevole(s: Schermata) : ListView(s) {
    private val s0 = s.v.col.superficie
    /** Colore e icona del gesto verso destra (vero) o sinistra; null se non c'è. */
    var gesto: (destra: Boolean, riga: Int) -> Pair<Int, Int>? = { _, _ -> null }
    /** Vero se la riga se ne va, falso se torna al suo posto. */
    var fatto: (destra: Boolean, riga: Int) -> Boolean = { _, _ -> false }
    var tirato: () -> Unit = {}
    var tira: (Float) -> Unit = {}
    private val soglia = ViewConfiguration.get(s).scaledTouchSlop; private val strappo = s.v.dp(84)
    private var x0 = 0f; private var y0 = 0f; private var quale: VistaRiga? = null; private var riga = -1; private var preso = false; private var daCima = false

    private fun inCima() = firstVisiblePosition == 0 && (childCount == 0 || getChildAt(0).top >= paddingTop)
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; preso = false; daCima = inCima(); riga = pointToPosition(e.x.toInt(), e.y.toInt()); quale = (if (riga >= 0) getChildAt(riga - firstVisiblePosition) else null) as? VistaRiga }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - x0; val dy = e.y - y0; val q = quale
                if (!preso && q != null && abs(dx) > soglia * 1.5f && abs(dx) > abs(dy) * 2 && gesto(dx > 0, riga) != null) {
                    preso = true; parent.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.obtain(e).run { action = MotionEvent.ACTION_CANCEL; super@Scorrevole.onTouchEvent(this); recycle() }
                }
                if (preso && q != null) {
                    val g = gesto(dx > 0, riga)
                    q.davanti.translationX = if (g == null) 0f else dx
                    if (g != null) { q.carta.setBackgroundColor(g.first); q.dietro.setImageResource(g.second); q.dietro.visibility = VISIBLE; (q.dietro.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER_VERTICAL or if (dx > 0) Gravity.LEFT else Gravity.RIGHT; q.dietro.requestLayout() }
                    return true
                }
                if (daCima && dy > 0 && abs(dy) > abs(dx)) tira(minOf(1f, dy / 2 / strappo))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val q = quale; val su = e.actionMasked == MotionEvent.ACTION_UP
                if (preso && q != null) {
                    preso = false
                    val dx = q.davanti.translationX; val destra = dx > 0; val n = riga
                    if (su && abs(dx) > width * .3f && gesto(destra, n) != null) q.davanti.animate().translationX(if (destra) width.toFloat() else -width.toFloat()).setDuration(140).withEndAction { if (!fatto(destra, n)) q.davanti.animate().translationX(0f).duration = 160 }
                    else q.davanti.animate().translationX(0f).setDuration(160).withEndAction { q.dietro.visibility = INVISIBLE; q.carta.setBackgroundColor(s0) }
                    return true
                }
                if (su && daCima && inCima() && (e.y - y0) / 2 > strappo) tirato() else tira(0f)
            }
        }
        return super.onTouchEvent(e)
    }
}
