package it.posta.app

import android.annotation.SuppressLint
import android.graphics.*
import android.graphics.drawable.*
import android.text.*
import android.view.*
import android.widget.*

/** The round switch: text on the left, lever on the right. */
@SuppressLint("ViewConstructor")
internal class Remover(private val v: Ui) : CompoundButton(v.c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var place = 0f
    private var animator: android.animation.ValueAnimator? = null

    init {
        background = null
        textSize = 16f
        isAllCaps = false
        typeface = Typeface.DEFAULT
        stateListAnimator = null
        setTextColor(v.col.caption)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        minHeight = v.dp(44)
        minimumHeight = v.dp(44)
        setPadding(0, 0, v.dp(64), 0)
        isClickable = true
        isFocusable = true
    }

    override fun getAccessibilityClassName(): CharSequence = Switch::class.java.name

    override fun setChecked(yes: Boolean) {
        val before = isChecked
        super.setChecked(yes)
        val a = if (yes) 1f else 0f
        animator?.cancel()
        if (before != yes && isLaidOut)
            animator =
                android.animation.ValueAnimator.ofFloat(place, a).apply {
                    duration = Motion.ms(160)
                    addUpdateListener {
                        place = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
        else {
            place = a
            invalidate()
        }
    }

    override fun onDraw(k: Canvas) {
        super.onDraw(k)
        val w = v.dp(50).toFloat()
        val h = v.dp(30).toFloat()
        val x = width - w
        val y = (height - h) / 2
        fun blend(from: Int, a: Int) = android.animation.ArgbEvaluator().evaluate(place, from, a) as Int
        p.alpha = 255
        p.color = blend(v.col.takeOff, v.col.full)
        if (!isEnabled) p.alpha = 120
        k.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, p)
        p.color = Color.WHITE
        val r = v.dp(13).toFloat()
        k.drawCircle(x + v.dp(15) + (w - v.dp(30)) * place, y + h / 2, r, p)
    }
}

/**
 * Buttons next to each other, however big the interface is: short of room the words go on two lines, and only if a word
 * doesn't fit one goes below the other.
 */
@SuppressLint("ViewConstructor")
internal class SideBySide(private val v: Ui, private val buttons: List<View>) : ViewGroup(v.c) {
    private val gap = v.dp(6)

    init {
        buttons.forEach { addView(it, LayoutParams(CORRECT, CORRECT)) }
    }

    /** Room for the longest word. */
    private fun minimum(x: View) =
        (x as? TextView)?.let { t ->
            t.text.split(' ').maxOf { Math.ceil(t.paint.measureText(it).toDouble()).toInt() } +
                t.paddingLeft +
                t.paddingRight +
                2
        } ?: x.measuredWidth

    private fun free(n: Int) = MeasureSpec.makeMeasureSpec(n, MeasureSpec.UNSPECIFIED)

    private fun exact(n: Int) = MeasureSpec.makeMeasureSpec(n, MeasureSpec.EXACTLY)

    private var inRow = true

    override fun onMeasure(w: Int, h: Int) {
        val wide = if (MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE / 2 else MeasureSpec.getSize(w)
        buttons.forEach { it.measure(free(0), free(0)) }
        if (buttons.sumOf { it.measuredWidth } + gap * (buttons.size - 1) > wide)
            buttons.forEach { t ->
                t.setPadding(v.dp(10), t.paddingTop, v.dp(10), t.paddingBottom)
                (t as? TextView)?.textSize = 13.5f
                t.measure(free(0), free(0))
            }
        val measures = widths(buttons.map { it.measuredWidth }, buttons.map(::minimum), wide - gap * (buttons.size - 1))
        inRow = measures != null
        if (measures != null) {
            buttons.forEachIndexed { i, t -> t.measure(exact(measures[i]), free(0)) }
            val tall = buttons.maxOfOrNull { it.measuredHeight } ?: 0
            buttons.forEachIndexed { i, t -> t.measure(exact(measures[i]), exact(tall)) }
            setMeasuredDimension(resolveSize(measures.sum() + gap * (buttons.size - 1), w), tall)
        } else {
            buttons.forEach { it.measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.AT_MOST), free(0)) }
            setMeasuredDimension(
                resolveSize(buttons.maxOf { it.measuredWidth }, w),
                buttons.sumOf { it.measuredHeight } + gap * (buttons.size - 1),
            )
        }
    }

    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var x = 0
        var y = 0
        for (k in buttons) {
            k.layout(x, y, x + k.measuredWidth, y + k.measuredHeight)
            if (inRow) x += k.measuredWidth + gap else y += k.measuredHeight + gap
        }
    }

    companion object {
        /**
         * How wide each one is: as it likes if there's room, otherwise its longest word and a share of the rest; null
         * if not even that fits.
         */
        fun widths(wanted: List<Int>, least: List<Int>, wide: Int): List<Int>? {
            if (wanted.sum() <= wide) return wanted
            val base = least.zip(wanted) { m, q -> minOf(m, q) }
            val remainder = wide - base.sum()
            if (remainder < 0) return null
            val askedAll = wanted.zip(base) { q, m -> q - m }
            val total = askedAll.sum().coerceAtLeast(1)
            return base.zip(askedAll) { m, q -> m + (q.toLong() * remainder / total).toInt() }
        }
    }
}
