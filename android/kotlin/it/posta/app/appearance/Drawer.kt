package it.posta.app

import android.content.Context
import android.graphics.Rect
import android.view.*
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Lets the finger pull the menu in from the left edge, and push it back. The panel follows the finger; lifting it
 * decides.
 */
internal class Drawer(
    c: Context,
    private val menu: View,
    private val panel: View,
    /** About to appear: fill it. */
    private val prepare: () -> Unit,
    private val settle: (isOpen: Boolean) -> Unit,
    /** Chosen in the settings: not only from the edge. */
    private val fromAnywhere: () -> Boolean = { false },
) : FrameLayout(c) {
    private val dp = resources.displayMetrics.density
    private val threshold = ViewConfiguration.get(c).scaledTouchSlop
    private var x0 = 0f
    private var y0 = 0f
    private var base = 0f
    private var can = false
    private var taken = false
    private var pace: VelocityTracker? = null
    /** The menu is always in sight: nothing to pull. */
    var still = false

    init {
        // On the very edge Android goes back: it leaves apps at most 200 dp of it, so they go where the thumb rests.
        addOnLayoutChangeListener { _, _, t, _, b, _, _, _, _ ->
            if (still) return@addOnLayoutChangeListener
            val h = b - t
            val tall = minOf(h, (200 * dp).toInt())
            val from = ((h - tall) * .55f).toInt()
            systemGestureExclusionRects = listOf(Rect(0, from, (BORDER * dp).toInt(), from + tall))
        }
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = watch(e)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        watch(e)
        return can || taken
    }

    private fun watch(e: MotionEvent): Boolean {
        if (still) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0 = e.x
                y0 = e.y
                taken = false
                can = menu.visibility == View.VISIBLE || e.x <= BORDER * dp || fromAnywhere() && !scrolls(this, e)
                pace?.recycle()
                pace = if (can) VelocityTracker.obtain() else null
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (!taken) can = false
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - x0
                val dy = e.y - y0
                if (can && !taken)
                    when (headingTo(dx, dy, threshold, menu.visibility == View.VISIBLE)) {
                        true -> {
                            taken = true
                            panel.animate().cancel()
                            if (menu.visibility != View.VISIBLE) prepare()
                            base = panel.translationX - dx
                            parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        false -> can = false
                        null -> {}
                    }
                if (taken) moveTo((base + dx).coerceIn(-wide(), 0f))
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL ->
                if (taken) {
                    pace?.addMovement(e)
                    pace?.computeCurrentVelocity(1000)
                    taken = false
                    can = false
                    settle(stays(1 + panel.translationX / wide(), (pace?.xVelocity ?: 0f) / dp))
                    return true
                }
        }
        pace?.addMovement(e)
        return taken
    }

    /** What scrolls sideways down there keeps the gesture, unless it is at its start. */
    private fun scrolls(x: View, e: MotionEvent): Boolean {
        val r = Rect()
        if (x.visibility != View.VISIBLE || !x.getGlobalVisibleRect(r) || !r.contains(e.rawX.toInt(), e.rawY.toInt()))
            return false
        return x is android.widget.HorizontalScrollView && x.canScrollHorizontally(-1) ||
            x is ViewGroup && (0 until x.childCount).any { scrolls(x.getChildAt(it), e) }
    }

    /** Before the first layout the panel has no width yet: the one asked for counts. */
    fun wide() = (if (panel.width > 0) panel.width else panel.layoutParams.width).toFloat()

    fun moveTo(x: Float) {
        panel.translationX = x
        menu.background.alpha = ((1 + x / wide()) * VEIL).toInt()
    }

    internal companion object {
        /** From the edge, in dp: narrow enough to leave the rows their own swipe. */
        const val BORDER = 40
        const val VEIL = 107

        /** True: the finger is moving the menu; false: it's doing something else; null: too early to tell. */
        fun headingTo(dx: Float, dy: Float, threshold: Int, isOpen: Boolean): Boolean? =
            when {
                abs(dy) > threshold && abs(dy) >= abs(dx) -> false
                abs(dx) <= threshold || abs(dx) < abs(dy) * 1.2f -> null
                else -> if (isOpen) dx < 0 else dx > 0
            }

        /**
         * Whether it stays open: a quick flick (dp per second) decides, otherwise how far it got (0 closed, 1 open).
         */
        fun stays(howMuch: Float, speed: Float) = if (abs(speed) > 400) speed > 0 else howMuch > .5f
    }
}
