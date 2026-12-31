package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.view.*
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.hypot

/** When a drag takes a sheet, and when it closes it. As in web/src/appearance/sheets.ts. */
internal object Pulling {
    /** Null: not known yet. Only a movement downwards, more than sideways, takes the sheet. */
    fun down(dx: Float, dy: Float, threshold: Float): Boolean? =
        if (hypot(dx, dy) < threshold) null else dy > abs(dx) * 1.3f

    /** Lifting the finger closes it: far enough, or quick enough. In dp and dp per millisecond. */
    fun closes(dy: Float, tall: Float, speed: Float) =
        dy > 8 && speed > -.2f && (dy > minOf(tall * .3f, 260f) || (speed > .6f && dy > 24))
}

/**
 * A column that can be pulled down with a finger. `can`: whether a touch that starts at this point may take it. It only
 * measures: `onMove` gets how far down (pixels), `letGo` whether to close, once the finger is up.
 */
@SuppressLint("ViewConstructor")
internal class PullBox(
    c: Context,
    private val can: (MotionEvent) -> Boolean,
    private val tall: () -> Int,
    private val onMove: (Float) -> Unit,
    private val letGo: (Boolean) -> Unit,
) : LinearLayout(c) {
    private val threshold = ViewConfiguration.get(c).scaledTouchSlop.toFloat()
    private val dp = resources.displayMetrics.density
    // Raw: the view itself moves under the finger.
    private var x0 = 0f
    private var y0 = 0f
    private var y = 0f
    private var moment = 0L
    private var speed = 0f
    private var free = false
    private var taken = false

    init {
        orientation = VERTICAL
    }

    private fun watch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                free = can(e)
                taken = false
                x0 = e.rawX
                y0 = e.rawY
                y = y0
                moment = e.eventTime
                speed = 0f
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (!taken) free = false
            MotionEvent.ACTION_MOVE -> {
                if (free && !taken)
                    when (Pulling.down(e.rawX - x0, e.rawY - y0, threshold)) {
                        true -> {
                            taken = true
                            y0 = e.rawY
                            parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        false -> free = false
                        null -> {}
                    }
                if (taken) {
                    val t = e.eventTime - moment
                    if (t > 0) {
                        speed = speed * .4f + (e.rawY - y) / dp / t * .6f
                        y = e.rawY
                        moment = e.eventTime
                    }
                    onMove(maxOf(0f, e.rawY - y0))
                }
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL ->
                if (taken) {
                    taken = false
                    free = false
                    // Held still before lifting: it isn't a flick.
                    letGo(
                        e.actionMasked == MotionEvent.ACTION_UP &&
                            Pulling.closes(
                                (e.rawY - y0) / dp,
                                tall() / dp,
                                if (e.eventTime - moment > 80) 0f else speed,
                            )
                    )
                    return true
                }
        }
        return taken
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = watch(e)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN) watch(e)
        return true
    }

    companion object {
        /** Something under this point can still scroll up, or is moved with the finger: the drag is its own. */
        fun busy(x: View, rawX: Float, rawY: Float): Boolean {
            if (x.visibility != View.VISIBLE) return false
            val q = IntArray(2)
            x.getLocationOnScreen(q)
            if (rawX < q[0] || rawY < q[1] || rawX > q[0] + x.width || rawY > q[1] + x.height) return false
            if (x.canScrollVertically(-1) || x is android.widget.SeekBar) return true
            return x is ViewGroup && (0 until x.childCount).any { busy(x.getChildAt(it), rawX, rawY) }
        }
    }
}
