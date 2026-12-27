package it.posta.app

import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import kotlin.math.abs

/** How things move, the same everywhere: they start softly and slow down at the end. */
internal object Moto {
    val CURVA by lazy { PathInterpolator(.3f, 0f, .15f, 1f) }
    const val TENDINA = 220L
    /** The part of the way left decides the time: a menu almost closed by the finger doesn't take as long as a whole one. */
    fun durata(strada: Float, apre: Boolean) = ((if (apre) 320 else 280) * abs(strada).coerceIn(0f, 1f)).toLong().coerceAtLeast(140)
    /** Where the refresh wheel is while the finger pulls: from hidden above the list down to its place. */
    fun rotella(tirata: Float, alto: Int) = -alto * (1 - tirata.coerceIn(0f, 1f))
    /** The rows that have just arrived: above one that was already there. As in web/src/arrivals.ts: many at once are another list. */
    fun <T> arrivate(prima: List<T>, dopo: List<T>): Set<T> {
        val note = prima.toHashSet(); val ultima = dopo.indexOfLast { it in note }
        return dopo.take(maxOf(0, ultima)).filter { it !in note }.takeIf { it.size <= 12 }.orEmpty().toSet()
    }
    /** The rows that have just gone, deleted or moved elsewhere. */
    fun <T> sparite(prima: List<T>, dopo: List<T>): Set<T> { val ci = dopo.toHashSet(); return prima.filter { it !in ci }.takeIf { it.size <= 12 }.orEmpty().toSet() }
    /** Opens or closes what is inside `x`, pushing what comes below. Closed, it is emptied. */
    fun tendina(x: ViewGroup, apre: Boolean) {
        (x.tag as? ValueAnimator)?.cancel()
        x.measure(View.MeasureSpec.makeMeasureSpec((x.parent as View).width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val da = if (apre && x.height == 0) 0 else x.height
        fun alto(n: Int) { x.layoutParams.height = n; x.requestLayout() }
        alto(da)
        x.tag = ValueAnimator.ofInt(da, if (apre) x.measuredHeight else 0).apply {
            duration = TENDINA; interpolator = CURVA
            var ferma = false
            addUpdateListener { alto(it.animatedValue as Int) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(a: android.animation.Animator) { ferma = true }
                override fun onAnimationEnd(a: android.animation.Animator) { if (ferma) return; if (!apre) x.removeAllViews(); alto(ViewGroup.LayoutParams.WRAP_CONTENT) }
            })
            start()
        }
    }
}
