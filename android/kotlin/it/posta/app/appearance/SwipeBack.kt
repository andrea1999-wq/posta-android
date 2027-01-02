package it.posta.app

import android.animation.*
import android.annotation.SuppressLint
import android.content.Context
import android.view.*
import android.widget.FrameLayout

/**
 * A page one leaves by pushing it to the right with a finger: it follows the finger, and lifting it decides. `isOn` is
 * the choice in the settings, `begin` is called when the finger takes it, and `move` puts the screen that many pixels
 * aside. That screen carries this view along, so the finger is always measured on the glass.
 */
@SuppressLint("ViewConstructor")
internal class SwipeBack(
    c: Context,
    private val page: View,
    private val isOn: () -> Boolean,
    private val begin: () -> Unit,
    private val move: (Float) -> Unit,
    private val leave: () -> Unit,
) : FrameLayout(c) {
    private val threshold = ViewConfiguration.get(c).scaledTouchSlop.toFloat()
    private val dp = resources.displayMetrics.density
    private var x0 = 0f
    private var aside = 0f
    private var base = 0f
    private var sliding: Animator? = null
    private var y0 = 0f
    private val whole
        get() = resources.displayMetrics.widthPixels.toFloat()
    private var free = false
    private var taken = false
    private var leaving = false
    private var begun = false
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
                x0 = e.rawX
                y0 = e.rawY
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
                    when (starts(e.rawX - x0, e.rawY - y0, threshold, held)) {
                        true -> {
                            taken = true
                            x0 = e.rawX
                            sliding?.cancel()
                            base = aside
                            starts()
                            parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        false -> free = false
                        null -> {}
                    }
                }
                if (taken) put(maxOf(0f, base + e.rawX - x0))
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL ->
                if (taken) {
                    follow(e)
                    pace?.computeCurrentVelocity(1000)
                    taken = false
                    free = false
                    val part = aside / whole
                    if (e.actionMasked == MotionEvent.ACTION_UP && leaves(part, (pace?.xVelocity ?: 0f) / dp)) {
                        goAway()
                    } else slide(0f, Motion.ms(220)) { begun = false }
                    return true
                }
        }
        follow(e)
        return taken
    }

    /** The page comes in from the right, over what one came from. */
    fun comeIn() {
        if (!Motion.moves()) return
        put(whole)
        // Once it has been laid out: the first frames would be lost in the work.
        post { if (!leaving && !taken) slide(0f, Motion.lasting(1f, true)) {} }
    }

    /** And goes away where it came from, from wherever it is now. */
    fun goAway() {
        if (leaving) return
        leaving = true
        starts()
        if (Motion.moves()) slide(whole, Motion.lasting(1 - aside / whole, false), leave) else leave()
    }

    private fun starts() {
        if (!begun) begin()
        begun = true
    }

    private fun put(x: Float) {
        aside = x
        move(x)
    }

    private fun slide(to: Float, ms: Long, end: () -> Unit) {
        sliding =
            ValueAnimator.ofFloat(aside, to).apply {
                duration = ms
                interpolator = Motion.CURVE
                addUpdateListener { put(it.animatedValue as Float) }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(a: Animator) = end()
                    }
                )
                start()
            }
    }

    /** The speed is that of the finger on the glass: on the page, which goes along with it, it would be nothing. */
    private fun follow(e: MotionEvent) {
        val p = pace ?: return
        val q = MotionEvent.obtain(e)
        q.setLocation(e.rawX, e.rawY)
        p.addMovement(q)
        q.recycle()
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
