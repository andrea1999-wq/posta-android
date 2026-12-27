package it.posta.app

import android.graphics.Color
import android.view.*
import android.widget.*

/** Un foglio che sale dal basso sopra la schermata, con la maniglia, il titolo e la X. Si chiude anche trascinandolo giù. `titolo` null: un menu. `intero`: arriva quasi in cima. */
internal class Foglio(val s: Schermata, titolo: String?, private val intero: Boolean = false, grigio: Boolean = intero) {
    private val v = s.v
    val corpo = v.colonna(0).apply { setPadding(v.dp(if (titolo == null) 10 else 20), 0, v.dp(if (titolo == null) 10 else 20), v.dp(12)) }
    private val scorre = ScrollView(s).apply { barraLaterale(s.v); isFillViewport = true; addView(corpo) }
    private val piede = v.fila().apply { visibility = View.GONE; setPadding(v.dp(20), v.dp(8), v.dp(20), v.dp(8)) }
    /** Fra il titolo e ciò che scorre. */
    val testa = v.colonna(0).apply { setPadding(v.dp(20), 0, v.dp(20), 0) }
    private val nome = v.testo(titolo ?: "", 21, true, righe = 1)
    /** Pulled down it follows the finger; the content first scrolls back to its top. */
    private val pannello = Tirabile(s, { e -> aperto && !Tirabile.occupato(scorre, e.rawX, e.rawY) }, { pannelloAlto() }, { y -> tira(y) }) { giu -> if (giu) indietro(); if (aperto) torna() }
    private fun pannelloAlto(): Int = pannello.height
    private fun tira(y: Float) { pannello.animate().cancel(); pannello.translationY = y; vista.background.alpha = (107 * (1 - y / maxOf(1, pannello.height)).coerceIn(0f, 1f)).toInt() }
    /** Let go too early, or it asked something first: back up. */
    private fun torna() { val a = vista.background.alpha; pannello.animate().translationY(0f).setDuration(220).setInterpolator(Moto.CURVA).withLayer().setUpdateListener { vista.background.alpha = (a + it.animatedFraction * (107 - a)).toInt() } }
    /** While it goes down it no longer takes touches. */
    val vista: FrameLayout = object : FrameLayout(s) { override fun dispatchTouchEvent(e: MotionEvent) = aperto && super.dispatchTouchEvent(e) }
    /** Se risponde vero, il foglio resta aperto (per esempio per chiedere se buttare le modifiche). */
    var primaDiChiudere: () -> Boolean = { false }
    var chiuso: () -> Unit = {}
    var aperto = false; private set

    init {
        val r = v.dp(30).toFloat()
        pannello.background = android.graphics.drawable.GradientDrawable().apply { setColor(if (grigio) v.col.foglioGrigio else v.col.foglio); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
        pannello.isClickable = true; pannello.clipToOutline = true
        pannello.addView(View(s).apply { background = v.tondo(v.col.bordoForte, 3) }, posto(v.dp(36), v.dp(5), sopra = v.dp(9), sotto = v.dp(8)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        if (titolo != null) pannello.addView(v.fila(nome.apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_chiudi, s.tr("Chiudi"), fondo = v.col.velo) { indietro() }).apply { setPadding(v.dp(20), v.dp(2), v.dp(16), v.dp(12)) })
        pannello.addView(testa); pannello.addView(scorre, if (intero) posto(PIENO, 0, 1f) else posto(PIENO, GIUSTO, 1f)); pannello.addView(piede)
        vista.setBackgroundColor(0x6B0A0C14); vista.isClickable = true
        vista.contentDescription = null; vista.setOnClickListener { indietro() }
        vista.addView(pannello, FrameLayout.LayoutParams(PIENO, if (intero) PIENO else GIUSTO, Gravity.BOTTOM))
    }
    fun titolo(t: String) { nome.text = t }
    fun margini(b: IntArray) { vista.setPadding(b[0], b[1] + v.dp(if (intero) 14 else 40), b[2], 0); pannello.setPadding(0, 0, 0, b[3] + v.dp(8)) }
    fun pulsanti(vararg p: View) { piede.removeAllViews(); p.forEach { piede.addView(it, posto(0, peso = 1f).apply { if (piede.childCount > 0) marginStart = v.dp(10) }) }; piede.visibility = if (p.isEmpty()) View.GONE else View.VISIBLE }
    fun inCima() = scorre.scrollTo(0, 0)
    fun apri(): Foglio {
        aperto = true; s.metti(this)
        vista.background.alpha = 0; pannello.translationY = v.dp(500).toFloat()
        pannello.animate().translationY(0f).setDuration(300).setInterpolator(Moto.CURVA).withLayer().setUpdateListener { vista.background.alpha = (it.animatedFraction * 107).toInt() }
        return this
    }
    /** Goes back down where it came from, then `fine`. */
    fun scendi(fine: () -> Unit) {
        if (pannello.height == 0 || !vista.isAttachedToWindow) return fine()
        val a = vista.background.alpha
        pannello.animate().cancel()
        pannello.animate().translationY(pannello.height.toFloat()).setDuration(230).setInterpolator(Moto.CURVA).withLayer().setUpdateListener { vista.background.alpha = ((1 - it.animatedFraction) * a).toInt() }.withEndAction(fine)
    }
    fun indietro() { if (!primaDiChiudere()) chiudi() }
    fun chiudi() {
        if (!aperto) return
        aperto = false; s.togli(this); chiuso()
    }
    /** Mostra un errore in fondo al foglio, dove si guarda. */
    fun errore(t: String) = s.avviso(t)
    fun svuota() { corpo.removeAllViews(); piede.visibility = View.GONE }
}
