package it.posta.app

import android.content.Context
import android.graphics.Rect
import android.view.*
import android.widget.FrameLayout
import kotlin.math.abs

/** Lets the finger pull the menu in from the left edge, and push it back. The panel follows the finger; lifting it decides. */
internal class Cassetto(c: Context, private val menu: View, private val pannello: View, /** About to appear: fill it. */ private val prepara: () -> Unit, private val posa: (aperto: Boolean) -> Unit) : FrameLayout(c) {
    private val dp = resources.displayMetrics.density
    private val soglia = ViewConfiguration.get(c).scaledTouchSlop
    private var x0 = 0f; private var y0 = 0f; private var base = 0f
    private var puo = false; private var preso = false
    private var passo: VelocityTracker? = null

    init {
        // On the very edge Android goes back: it leaves apps at most 200 dp of it, so they go where the thumb rests.
        addOnLayoutChangeListener { _, _, t, _, b, _, _, _, _ -> val h = b - t; val alto = minOf(h, (200 * dp).toInt()); val da = ((h - alto) * .55f).toInt()
            systemGestureExclusionRects = listOf(Rect(0, da, (BORDO * dp).toInt(), da + alto)) }
    }
    override fun onInterceptTouchEvent(e: MotionEvent) = guarda(e)
    override fun onTouchEvent(e: MotionEvent): Boolean { guarda(e); return puo || preso }

    private fun guarda(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; preso = false; puo = menu.visibility == View.VISIBLE || e.x <= BORDO * dp; passo?.recycle(); passo = if (puo) VelocityTracker.obtain() else null }
            MotionEvent.ACTION_POINTER_DOWN -> if (!preso) puo = false
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - x0; val dy = e.y - y0
                if (puo && !preso) when (verso(dx, dy, soglia, menu.visibility == View.VISIBLE)) {
                    true -> { preso = true; pannello.animate().cancel(); if (menu.visibility != View.VISIBLE) prepara(); base = pannello.translationX - dx; parent?.requestDisallowInterceptTouchEvent(true) }
                    false -> puo = false
                    null -> {}
                }
                if (preso) sposta((base + dx).coerceIn(-largo(), 0f))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (preso) {
                passo?.addMovement(e); passo?.computeCurrentVelocity(1000)
                preso = false; puo = false; posa(resta(1 + pannello.translationX / largo(), (passo?.xVelocity ?: 0f) / dp))
                return true
            }
        }
        passo?.addMovement(e)
        return preso
    }
    /** Before the first layout the panel has no width yet: the one asked for counts. */
    fun largo() = (if (pannello.width > 0) pannello.width else pannello.layoutParams.width).toFloat()
    fun sposta(x: Float) { pannello.translationX = x; menu.background.alpha = ((1 + x / largo()) * VELO).toInt() }

    internal companion object {
        /** From the edge, in dp: narrow enough to leave the rows their own swipe. */
        const val BORDO = 40
        const val VELO = 107
        /** True: the finger is moving the menu; false: it's doing something else; null: too early to tell. */
        fun verso(dx: Float, dy: Float, soglia: Int, aperto: Boolean): Boolean? = when {
            abs(dy) > soglia && abs(dy) >= abs(dx) -> false
            abs(dx) <= soglia || abs(dx) < abs(dy) * 1.2f -> null
            else -> if (aperto) dx < 0 else dx > 0
        }
        /** Whether it stays open: a quick flick (dp per second) decides, otherwise how far it got (0 closed, 1 open). */
        fun resta(quanto: Float, velocita: Float) = if (abs(velocita) > 400) velocita > 0 else quanto > .5f
    }
}
