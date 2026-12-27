package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.view.*
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.hypot

/** When a drag takes a sheet, and when it closes it. As in web/src/sheets.ts. */
internal object Tiro {
    /** Null: not known yet. Only a movement downwards, more than sideways, takes the sheet. */
    fun giu(dx: Float, dy: Float, soglia: Float): Boolean? = if (hypot(dx, dy) < soglia) null else dy > abs(dx) * 1.3f
    /** Lifting the finger closes it: far enough, or quick enough. In dp and dp per millisecond. */
    fun chiude(dy: Float, alto: Float, velocita: Float) = dy > 8 && velocita > -.2f && (dy > minOf(alto * .3f, 260f) || (velocita > .6f && dy > 24))
}

/**
 * A column that can be pulled down with a finger. `puo`: whether a touch that starts at this point may take it. It only
 * measures: `muovi` gets how far down (pixels), `lascia` whether to close, once the finger is up.
 */
@SuppressLint("ViewConstructor")
internal class Tirabile(c: Context, private val puo: (MotionEvent) -> Boolean, private val alto: () -> Int, private val muovi: (Float) -> Unit, private val lascia: (Boolean) -> Unit) : LinearLayout(c) {
    private val soglia = ViewConfiguration.get(c).scaledTouchSlop.toFloat(); private val dp = resources.displayMetrics.density
    // Raw: the view itself moves under the finger.
    private var x0 = 0f; private var y0 = 0f; private var y = 0f; private var quando = 0L; private var velocita = 0f
    private var libero = false; private var preso = false
    init { orientation = VERTICAL }
    private fun guarda(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { libero = puo(e); preso = false; x0 = e.rawX; y0 = e.rawY; y = y0; quando = e.eventTime; velocita = 0f }
            MotionEvent.ACTION_POINTER_DOWN -> if (!preso) libero = false
            MotionEvent.ACTION_MOVE -> {
                if (libero && !preso) when (Tiro.giu(e.rawX - x0, e.rawY - y0, soglia)) { true -> { preso = true; y0 = e.rawY; parent?.requestDisallowInterceptTouchEvent(true) }; false -> libero = false; null -> {} }
                if (preso) {
                    val t = e.eventTime - quando
                    if (t > 0) { velocita = velocita * .4f + (e.rawY - y) / dp / t * .6f; y = e.rawY; quando = e.eventTime }
                    muovi(maxOf(0f, e.rawY - y0))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (preso) {
                preso = false; libero = false
                // Held still before lifting: it isn't a flick.
                lascia(e.actionMasked == MotionEvent.ACTION_UP && Tiro.chiude((e.rawY - y0) / dp, alto() / dp, if (e.eventTime - quando > 80) 0f else velocita))
                return true
            }
        }
        return preso
    }
    override fun onInterceptTouchEvent(e: MotionEvent) = guarda(e)
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked != MotionEvent.ACTION_DOWN) guarda(e); return true }

    companion object {
        /** Something under this point can still scroll up, or is moved with the finger: the drag is its own. */
        fun occupato(x: View, rawX: Float, rawY: Float): Boolean {
            if (x.visibility != View.VISIBLE) return false
            val q = IntArray(2); x.getLocationOnScreen(q)
            if (rawX < q[0] || rawY < q[1] || rawX > q[0] + x.width || rawY > q[1] + x.height) return false
            if (x.canScrollVertically(-1) || x is android.widget.SeekBar) return true
            return x is ViewGroup && (0 until x.childCount).any { occupato(x.getChildAt(it), rawX, rawY) }
        }
    }
}
