package it.posta.app

import android.animation.*
import android.graphics.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.*

/** A thin bar that fills up to `part`; `moves`: from empty, the first time it's seen. */
internal class Gauge(private val v: Ui, private val hue: Int, private val part: Float, moves: Boolean) : View(v.c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val now = Filling(this, part, moves)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        now.start()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        now.stop()
    }

    override fun onDraw(k: Canvas) {
        val r = height / 2f
        p.color = v.col.veil
        k.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
        if (part > 0) {
            p.color = hue
            k.drawRoundRect(0f, 0f, maxOf(height.toFloat(), width * now.at), height.toFloat(), r, r, p)
        }
    }
}

/** The time an invitation still has, as a circle that empties. */
internal class Ring(private val v: Ui, private val hue: Int, part: Float, moves: Boolean) : View(v.c) {
    private val p =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = v.dp(3).toFloat()
            strokeCap = Paint.Cap.ROUND
        }
    private val now = Filling(this, part, moves)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        now.start()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        now.stop()
    }

    override fun onDraw(k: Canvas) {
        val m = p.strokeWidth / 2 + 1
        p.color = v.col.veil
        k.drawArc(m, m, width - m, height - m, 0f, 360f, false, p)
        p.color = hue
        k.drawArc(m, m, width - m, height - m, -90f, 360 * now.at, false, p)
    }
}

internal class Filling(private val x: View, private val to: Float, private val moves: Boolean) {
    var at = if (moves) 0f else to
        private set

    private var a: ValueAnimator? = null

    fun start() {
        if (at != to && a == null)
            a =
                ValueAnimator.ofFloat(0f, to).apply {
                    duration = Motion.ms(700)
                    startDelay = 150
                    interpolator = Motion.CURVE
                    addUpdateListener {
                        at = it.animatedValue as Float
                        x.invalidate()
                    }
                    start()
                }
    }

    fun stop() {
        a?.cancel()
        a = null
        at = to
    }
}
