package it.posta.app

import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import kotlin.math.abs

/** How things move, the same everywhere: they start softly and slow down at the end. */
internal object Motion {
    val CURVE by lazy { PathInterpolator(.3f, 0f, .15f, 1f) }
    /** The choice in the settings. Off, things are where they go straight away. */
    @Volatile var isOn = true
    val DROPDOWN
        get() = ms(220)

    fun ms(n: Long) = if (isOn) n else 0L

    /** Chosen here, and not turned off in the phone's settings. */
    fun moves() = isOn && ValueAnimator.areAnimatorsEnabled()

    /**
     * The part of the way left decides the time: a menu almost closed by the finger doesn't take as long as a whole
     * one.
     */
    fun lasting(distance: Float, opens: Boolean) =
        ms(((if (opens) 320 else 280) * abs(distance).coerceIn(0f, 1f)).toLong().coerceAtLeast(140))

    /** Where the refresh wheel is while the finger pulls: from hidden above the list down to its place. */
    fun spinner(pulled: Float, tall: Int) = -tall * (1 - pulled.coerceIn(0f, 1f))

    /**
     * The rows that have just arrived: above one that was already there. As in web/src/list/arrivals.ts: many at once
     * are another list.
     */
    fun <T> arrivals(before: List<T>, after: List<T>): Set<T> {
        val notes = before.toHashSet()
        val lastKnown = after.indexOfLast { it in notes }
        return after.take(maxOf(0, lastKnown)).filter { it !in notes }.takeIf { it.size <= 12 }.orEmpty().toSet()
    }

    /** The rows that have just gone, deleted or moved elsewhere. */
    fun <T> vanished(before: List<T>, after: List<T>): Set<T> {
        val there = after.toHashSet()
        return before.filter { it !in there }.takeIf { it.size <= 12 }.orEmpty().toSet()
    }

    /** Opens or closes what is inside `x`, pushing what comes below. Closed, it is emptied. */
    fun dropdown(x: ViewGroup, opens: Boolean) {
        (x.tag as? ValueAnimator)?.cancel()
        x.measure(
            View.MeasureSpec.makeMeasureSpec((x.parent as View).width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED,
        )
        val from = if (opens && x.height == 0) 0 else x.height
        fun tall(n: Int) {
            x.layoutParams.height = n
            x.requestLayout()
        }
        tall(from)
        x.tag =
            ValueAnimator.ofInt(from, if (opens) x.measuredHeight else 0).apply {
                duration = DROPDOWN
                interpolator = CURVE
                var halt = false
                addUpdateListener { tall(it.animatedValue as Int) }
                addListener(
                    object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationCancel(a: android.animation.Animator) {
                            halt = true
                        }

                        override fun onAnimationEnd(a: android.animation.Animator) {
                            if (halt) return
                            if (!opens) x.removeAllViews()
                            tall(ViewGroup.LayoutParams.WRAP_CONTENT)
                        }
                    }
                )
                start()
            }
    }
}
