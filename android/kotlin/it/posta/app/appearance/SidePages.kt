package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.view.*
import android.widget.*
import kotlin.math.abs

/** Turning from a section of the settings to the next one with a finger: 1 the one after, -1 the one before, 0 stay. */
internal object Turning {
    /** The page goes with the finger, so pushing it to the left brings in the one after. */
    fun way(dx: Float) = if (dx < 0) 1 else if (dx > 0) -1 else 0

    /** True: the finger is turning the page; false: it's doing something else; null: too early to tell. */
    fun sideways(dx: Float, dy: Float, threshold: Float): Boolean? =
        when {
            abs(dy) > threshold && abs(dy) >= abs(dx) -> false
            abs(dx) <= threshold || abs(dx) < abs(dy) * 1.5f -> null
            else -> true
        }

    /**
     * Once the finger is up: a flick (dp per second) decides by itself, otherwise how much of the page (0 to 1) was
     * pushed away.
     */
    fun done(part: Float, speed: Float) =
        if (abs(speed) > 400) (if (way(speed) == way(part)) way(part) else 0) else if (abs(part) > .3f) way(part) else 0
}

/**
 * The page of a section, which can be pushed sideways to reach the ones beside it. `hint` draws what is on that side
 * (nothing: there is no other, and the page resists); `turn` gets the way and how far the page already is.
 */
@SuppressLint("ViewConstructor")
internal class SidePages(
    c: Context,
    private val page: View,
    private val hint: (Int) -> View?,
    private val turn: (Int, Float) -> Unit,
) : FrameLayout(c) {
    private val threshold = ViewConfiguration.get(c).scaledTouchSlop.toFloat()
    private val dp = resources.displayMetrics.density
    private var x0 = 0f
    private var y0 = 0f
    private var free = false
    private var taken = false
    private var pace: VelocityTracker? = null
    private var side = 0
    private var beside: View? = null

    init {
        addView(page, LayoutParams(FULL, FULL))
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = watch(e)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN) watch(e)
        return true
    }

    private fun watch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0 = e.x
                y0 = e.y
                taken = false
                free = !busy(page, e.rawX, e.rawY)
                pace?.recycle()
                pace = if (free) VelocityTracker.obtain() else null
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (!taken) free = false
            MotionEvent.ACTION_MOVE -> {
                if (free && !taken)
                    when (Turning.sideways(e.x - x0, e.y - y0, threshold)) {
                        true -> {
                            taken = true
                            x0 = e.x
                            stopSliding()
                            parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        false -> free = false
                        null -> {}
                    }
                if (taken) push(e.x - x0)
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL ->
                if (taken) {
                    pace?.addMovement(e)
                    pace?.computeCurrentVelocity(1000)
                    taken = false
                    free = false
                    val way =
                        if (e.actionMasked == MotionEvent.ACTION_UP && beside != null)
                            Turning.done((e.x - x0) / maxOf(1, width), (pace?.xVelocity ?: 0f) / dp)
                        else 0
                    val far = page.translationX
                    dropHint()
                    if (way != 0) turn(way, far)
                    else page.animate().translationX(0f).setDuration(Motion.ms(220)).setInterpolator(Motion.CURVE)
                    return true
                }
        }
        pace?.addMovement(e)
        return taken
    }

    /** A page still sliding in is put in its place: the finger starts from there. */
    private fun stopSliding() {
        page.animate().cancel()
        page.translationX = 0f
        for (i in childCount - 1 downTo 0) if (getChildAt(i) !== page) removeViewAt(i)
        side = 0
        beside = null
    }

    private fun dropHint() {
        beside?.let(::removeView)
        beside = null
        side = 0
    }

    private fun push(dx: Float) {
        val way = Turning.way(dx)
        if (way != side) {
            dropHint()
            side = way
            beside =
                (if (way == 0) null else hint(way))?.also {
                    it.measure(0, 0)
                    it.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    addView(it, 0, LayoutParams(it.measuredWidth, CORRECT, Gravity.START or Gravity.CENTER_VERTICAL))
                }
        }
        val b = beside
        if (b == null) {
            page.translationX = dx * .18f
            return
        }
        page.translationX = dx
        // In the middle of the room the page leaves; until there is enough of it, right beside the page.
        val wide = b.measuredWidth
        val apart = maxOf(0f, (abs(dx) - wide) / 2)
        b.translationX = if (way > 0) width + dx + apart else dx - wide - apart
        b.alpha = minOf(1f, abs(dx) / (wide * .8f))
    }

    /** Under this point something is moved sideways with the finger, or it's text one may be selecting. */
    private fun busy(x: View, rawX: Float, rawY: Float): Boolean {
        if (x.visibility != View.VISIBLE) return false
        val q = IntArray(2)
        x.getLocationOnScreen(q)
        if (rawX < q[0] || rawY < q[1] || rawX > q[0] + x.width || rawY > q[1] + x.height) return false
        if (x is SeekBar || x is EditText && x.isFocused || x.canScrollHorizontally(1) || x.canScrollHorizontally(-1))
            return true
        return x is ViewGroup && (0 until x.childCount).any { busy(x.getChildAt(it), rawX, rawY) }
    }
}
