package it.posta.app

import android.graphics.Color
import android.view.*
import android.widget.*

/** Un foglio che sale dal basso sopra la schermata, con la maniglia, il titolo e la X. Si chiude anche trascinandolo giù. `titolo` null: un menu. `intero`: arriva quasi in cima. */
internal class Sheet(val s: Screen, heading: String?, private val whole: Boolean = false, grigio: Boolean = whole) {
    private val v = s.v
    val bodyOf = v.stack(0).apply { setPadding(v.dp(if (heading == null) 10 else 20), 0, v.dp(if (heading == null) 10 else 20), v.dp(12)) }
    private val scrolls = ScrollView(s).apply { sideBar(s.v); isFillViewport = true; addView(bodyOf) }
    private val footer = v.row().apply { visibility = View.GONE; setPadding(v.dp(20), v.dp(8), v.dp(20), v.dp(8)) }
    /** Fra il titolo e ciò che scorre. */
    val head = v.stack(0).apply { setPadding(v.dp(20), 0, v.dp(20), 0) }
    private val label = v.caption(heading ?: "", 21, true, rows = 1)
    /** Pulled down it follows the finger; the content first scrolls back to its top. */
    private val panel = PullBox(s, { e -> isOpen && !PullBox.busy(scrolls, e.rawX, e.rawY) }, { panelTall() }, { y -> pull(y) }) { down -> if (down) back(); if (isOpen) comeBack() }
    private fun panelTall(): Int = panel.height
    private fun pull(y: Float) { panel.animate().cancel(); panel.translationY = y; viewOf.background.alpha = (107 * (1 - y / maxOf(1, panel.height)).coerceIn(0f, 1f)).toInt() }
    /** Let go too early, or it asked something first: back up. */
    private fun comeBack() { val a = viewOf.background.alpha; panel.animate().translationY(0f).setDuration(220).setInterpolator(Motion.CURVE).withLayer().setUpdateListener { viewOf.background.alpha = (a + it.animatedFraction * (107 - a)).toInt() } }
    /** While it goes down it no longer takes touches. */
    val viewOf: FrameLayout = object : FrameLayout(s) { override fun dispatchTouchEvent(e: MotionEvent) = isOpen && super.dispatchTouchEvent(e) }
    /** Se risponde vero, il foglio resta aperto (per esempio per chiedere se buttare le modifiche). */
    var beforeClosing: () -> Boolean = { false }
    var closed: () -> Unit = {}
    var isOpen = false; private set

    init {
        val r = v.dp(30).toFloat()
        panel.background = android.graphics.drawable.GradientDrawable().apply { setColor(if (grigio) v.col.greySheet else v.col.sheet); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
        panel.isClickable = true; panel.clipToOutline = true
        panel.addView(View(s).apply { background = v.rounded(v.col.borderStrong, 3) }, spot(v.dp(36), v.dp(5), above = v.dp(9), below = v.dp(8)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        if (heading != null) panel.addView(v.row(label.apply { layoutParams = spot(0, bulk = 1f) }, v.glyph(R.drawable.i_close, s.tr("Chiudi"), bottomOf = v.col.veil) { back() }).apply { setPadding(v.dp(20), v.dp(2), v.dp(16), v.dp(12)) })
        panel.addView(head); panel.addView(scrolls, if (whole) spot(FULL, 0, 1f) else spot(FULL, CORRECT, 1f)); panel.addView(footer)
        viewOf.setBackgroundColor(0x6B0A0C14); viewOf.isClickable = true
        viewOf.contentDescription = null; viewOf.setOnClickListener { back() }
        viewOf.addView(panel, FrameLayout.LayoutParams(FULL, if (whole) FULL else CORRECT, Gravity.BOTTOM))
    }
    fun heading(t: String) { label.text = t }
    fun edges(b: IntArray) {
        // On a tablet it stays in the middle, no wider than what reads well.
        panel.layoutParams = (panel.layoutParams as FrameLayout.LayoutParams).apply { width = if (s.resources.displayMetrics.widthPixels > v.dp(680)) v.dp(600) else FULL; gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        viewOf.setPadding(b[0], b[1] + v.dp(if (whole) 14 else 40), b[2], 0); panel.setPadding(0, 0, 0, b[3] + v.dp(8))
    }
    fun push(vararg p: View) { footer.removeAllViews(); p.forEach { footer.addView(it, spot(0, bulk = 1f).apply { if (footer.childCount > 0) marginStart = v.dp(10) }) }; footer.visibility = if (p.isEmpty()) View.GONE else View.VISIBLE }
    fun inTop() = scrolls.scrollTo(0, 0)
    fun openUp(): Sheet {
        isOpen = true; s.putIn(this)
        viewOf.background.alpha = 0; panel.translationY = v.dp(500).toFloat()
        panel.animate().translationY(0f).setDuration(300).setInterpolator(Motion.CURVE).withLayer().setUpdateListener { viewOf.background.alpha = (it.animatedFraction * 107).toInt() }
        return this
    }
    /** Goes back down where it came from, then `fine`. */
    fun goDown(ending: () -> Unit) {
        if (panel.height == 0 || !viewOf.isAttachedToWindow) return ending()
        val a = viewOf.background.alpha
        panel.animate().cancel()
        panel.animate().translationY(panel.height.toFloat()).setDuration(230).setInterpolator(Motion.CURVE).withLayer().setUpdateListener { viewOf.background.alpha = ((1 - it.animatedFraction) * a).toInt() }.withEndAction(ending)
    }
    fun back() { if (!beforeClosing()) shut() }
    fun shut() {
        if (!isOpen) return
        isOpen = false; s.takeAway(this); closed()
    }
    /** Mostra un errore in fondo al foglio, dove si guarda. */
    fun mistake(t: String) = s.notice(t)
    fun emptyOut() { bodyOf.removeAllViews(); footer.visibility = View.GONE }
}
