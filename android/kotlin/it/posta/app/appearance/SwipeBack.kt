package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.view.*
import android.widget.FrameLayout

/**
 * A page one leaves by pushing it to the right with a finger: it follows the finger, and lifting it decides. `isOn` is
 * the choice in the settings.
 */
@SuppressLint("ViewConstructor")
internal class SwipeBack(
    c: Context,
    private val page: View,
    private val isOn: () -> Boolean,
    private val leave: () -> Unit,
) : FrameLayout(c) {
    private val threshold = ViewConfiguration.get(c).scaledTouchSlop.toFloat()
    private val dp = resources.displayMetrics.density
    private var x0 = 0f
    private var y0 = 0f
    private var free = false
    private var taken = false
    private var leaving = false
    private var pace: VelocityTracker? = null

    init {
        addView(page, LayoutParams(FULL, FULL))
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = watch(e)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN) watch(e)
        return free || taken
    }

    private fun watch(e: MotionEvent): Boolean {
        if (leaving) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0 = e.x
                y0 = e.y
                taken = false
                free = isOn() && !scrolled(page, e.rawX, e.rawY)
                pace?.recycle()
                pace = if (free) VelocityTracker.obtain() else null
            }
            // Two fingers enlarge the message.
            MotionEvent.ACTION_POINTER_DOWN -> if (!taken) free = false
            MotionEvent.ACTION_MOVE -> {
                if (free && !taken) {
                    val held = e.eventTime - e.downTime >= ViewConfiguration.getLongPressTimeout()
                    when (starts(e.x - x0, e.y - y0, threshold, held)) {
                        true -> {
                            taken = true
                            x0 = e.x
                            page.animate().cancel()
                            parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        false -> free = false
                        null -> {}
                    }
                }
                if (taken) page.translationX = maxOf(0f, e.x - x0)
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL ->
                if (taken) {
                    pace?.addMovement(e)
                    pace?.computeCurrentVelocity(1000)
                    taken = false
                    free = false
                    val part = page.translationX / maxOf(1, width)
                    if (e.actionMasked == MotionEvent.ACTION_UP && leaves(part, (pace?.xVelocity ?: 0f) / dp)) {
                        leaving = true
                        page
                            .animate()
                            .translationX(width.toFloat())
                            .setDuration(Motion.lasting(1 - part, false))
                            .setInterpolator(Motion.CURVE)
                            .withEndAction(leave)
                    } else page.animate().translationX(0f).setDuration(220).setInterpolator(Motion.CURVE)
                    return true
                }
        }
        pace?.addMovement(e)
        return taken
    }

    /** Under the finger something was moved sideways, as a wide or enlarged message: first it goes back to its start. */
    private fun scrolled(x: View, rawX: Float, rawY: Float): Boolean {
        if (x.visibility != View.VISIBLE) return false
        val q = IntArray(2)
        x.getLocationOnScreen(q)
        if (rawX < q[0] || rawY < q[1] || rawX > q[0] + x.width || rawY > q[1] + x.height) return false
        return x.canScrollHorizontally(-1) ||
            x is ViewGroup && (0 until x.childCount).any { scrolled(x.getChildAt(it), rawX, rawY) }
    }

    internal companion object {
        /**
         * True: the finger is leaving; false: it's doing something else; null: too early to tell. After a long press one
         * is selecting text.
         */
        fun starts(dx: Float, dy: Float, threshold: Float, held: Boolean): Boolean? =
            if (held) false
            else Turning.sideways(dx, dy, threshold)?.let { it && dx > 0 }

        /** Once the finger is up: a flick (dp per second) decides by itself, otherwise how much of the page was pushed. */
        fun leaves(part: Float, speed: Float) = Turning.done(part, speed) < 0
    }
}
