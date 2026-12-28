package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.view.*
import android.widget.*
import kotlin.math.abs

/** Turning from a section of the settings to the next one with a finger: 1 the one after, -1 the one before, 0 stay. */
internal object Giro {
    /** The page goes with the finger, so pushing it to the left brings in the one after. */
    fun verso(dx: Float) = if (dx < 0) 1 else if (dx > 0) -1 else 0
    /** True: the finger is turning the page; false: it's doing something else; null: too early to tell. */
    fun diLato(dx: Float, dy: Float, soglia: Float): Boolean? = when {
        abs(dy) > soglia && abs(dy) >= abs(dx) -> false
        abs(dx) <= soglia || abs(dx) < abs(dy) * 1.5f -> null
        else -> true
    }
    /** Once the finger is up: a flick (dp per second) decides by itself, otherwise how much of the page (0 to 1) was pushed away. */
    fun fatto(parte: Float, velocita: Float) = if (abs(velocita) > 400) (if (verso(velocita) == verso(parte)) verso(parte) else 0) else if (abs(parte) > .3f) verso(parte) else 0
}

/**
 * The page of a section, which can be pushed sideways to reach the ones beside it. `accenno` draws what is on that side (nothing: there
 * is no other, and the page resists); `gira` gets the way and how far the page already is.
 */
@SuppressLint("ViewConstructor")
internal class Pagine(c: Context, private val pagina: View, private val accenno: (Int) -> View?, private val gira: (Int, Float) -> Unit) : FrameLayout(c) {
    private val soglia = ViewConfiguration.get(c).scaledTouchSlop.toFloat(); private val dp = resources.displayMetrics.density
    private var x0 = 0f; private var y0 = 0f; private var libero = false; private var preso = false
    private var ritmo: VelocityTracker? = null; private var lato = 0; private var vicina: View? = null
    init { addView(pagina, LayoutParams(PIENO, PIENO)) }

    override fun onInterceptTouchEvent(e: MotionEvent) = guarda(e)
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked != MotionEvent.ACTION_DOWN) guarda(e); return true }

    private fun guarda(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; preso = false; libero = !occupata(pagina, e.rawX, e.rawY); ritmo?.recycle(); ritmo = if (libero) VelocityTracker.obtain() else null }
            MotionEvent.ACTION_POINTER_DOWN -> if (!preso) libero = false
            MotionEvent.ACTION_MOVE -> {
                if (libero && !preso) when (Giro.diLato(e.x - x0, e.y - y0, soglia)) { true -> { preso = true; x0 = e.x; ferma(); parent?.requestDisallowInterceptTouchEvent(true) }; false -> libero = false; null -> {} }
                if (preso) pulsanti(e.x - x0)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (preso) {
                ritmo?.addMovement(e); ritmo?.computeCurrentVelocity(1000); preso = false; libero = false
                val verso = if (e.actionMasked == MotionEvent.ACTION_UP && vicina != null) Giro.fatto((e.x - x0) / maxOf(1, width), (ritmo?.xVelocity ?: 0f) / dp) else 0
                val lontano = pagina.translationX; viaAccenno()
                if (verso != 0) gira(verso, lontano) else pagina.animate().translationX(0f).setDuration(220).setInterpolator(Moto.CURVA)
                return true
            }
        }
        ritmo?.addMovement(e)
        return preso
    }
    /** A page still sliding in is put in its place: the finger starts from there. */
    private fun ferma() { pagina.animate().cancel(); pagina.translationX = 0f; for (i in childCount - 1 downTo 0) if (getChildAt(i) !== pagina) removeViewAt(i); lato = 0; vicina = null }
    private fun viaAccenno() { vicina?.let(::removeView); vicina = null; lato = 0 }
    private fun pulsanti(dx: Float) {
        val verso = Giro.verso(dx)
        if (verso != lato) {
            viaAccenno(); lato = verso
            vicina = (if (verso == 0) null else accenno(verso))?.also { it.measure(0, 0); it.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS; addView(it, 0, LayoutParams(it.measuredWidth, GIUSTO, Gravity.START or Gravity.CENTER_VERTICAL)) }
        }
        val b = vicina
        if (b == null) { pagina.translationX = dx * .18f; return }
        pagina.translationX = dx
        // In the middle of the room the page leaves; until there is enough of it, right beside the page.
        val largo = b.measuredWidth; val distanza = maxOf(0f, (abs(dx) - largo) / 2)
        b.translationX = if (verso > 0) width + dx + distanza else dx - largo - distanza
        b.alpha = minOf(1f, abs(dx) / (largo * .8f))
    }
    /** Under this point something is moved sideways with the finger, or it's text one may be selecting. */
    private fun occupata(x: View, rawX: Float, rawY: Float): Boolean {
        if (x.visibility != View.VISIBLE) return false
        val q = IntArray(2); x.getLocationOnScreen(q)
        if (rawX < q[0] || rawY < q[1] || rawX > q[0] + x.width || rawY > q[1] + x.height) return false
        if (x is SeekBar || x is EditText && x.isFocused || x.canScrollHorizontally(1) || x.canScrollHorizontally(-1)) return true
        return x is ViewGroup && (0 until x.childCount).any { occupata(x.getChildAt(it), rawX, rawY) }
    }
}
