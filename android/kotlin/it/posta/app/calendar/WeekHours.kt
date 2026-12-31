package it.posta.app

import android.annotation.SuppressLint
import android.content.ClipData
import android.graphics.*
import android.view.*
import android.widget.ScrollView
import java.time.*

/**
 * The hours of a week, with the blocks of the events. Keeping one pressed it can be dragged to another time or day; on
 * an empty spot, it makes a new one.
 */
@SuppressLint("ViewConstructor")
internal class WeekHours(
    s: MainActivity,
    private val g: List<LocalDate>,
    events: List<Event>,
    private val today: LocalDate,
    private val scrolls: ScrollView,
    hue: (Event) -> Int,
    openUp: (Event) -> Unit,
    newer: (LocalDate, Int?) -> Unit,
    private val move: (Event, Long, Long) -> Unit,
) : ViewGroup(s) {
    private val v = s.v
    private val col = v.col
    private val words = EventWords(s)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val place = HashMap<View, Pair<Int, Days.Spot>>()
    private var x0 = 0f
    private var y0 = 0f
    /** Where the finger holds the block, below its top; and where it would land: day, minutes. */
    private var held = 0f
    private var landing: Pair<Int, Int>? = null
    private val wide
        get() = (width - v.dp(HOURS)) / 7f

    init {
        setWillNotDraw(false)
        background = v.rounded(col.surface, 24)
        clipToOutline = true
        g.forEachIndexed { i, d ->
            for (q in Days.spots(events, d)) {
                val e = q.event
                val t = hue(e)
                val b =
                    v.caption(words.title(e.heading), 10.5, true).apply {
                        background =
                            v.tap(
                                android.graphics.drawable.LayerDrawable(
                                    arrayOf(v.rounded(col.surface, 7), v.rounded(col.veiled(t, .26f), 7, t))
                                )
                            )
                        setPadding(v.dp(3), v.dp(2), v.dp(2), 0)
                        alpha = if (e.maybe) .75f else 1f
                        contentDescription = words.moment(e) + " " + words.title(e.heading)
                        setOnClickListener { openUp(e) }
                    }
                if (e.change) grabbed(b, e)
                place[b] = i to q
                addView(b)
            }
        }
        setOnTouchListener { _, m ->
            y0 = m.y
            x0 = m.x
            false
        }
        setOnLongClickListener {
            val i = column(x0)
            if (i != null) newer(g[i], (y0 / v.dp(HOUR_HEIGHT)).toInt().coerceIn(0, 23))
            true
        }
        setOnDragListener { _, m -> dragged(m) }
    }

    private fun column(x: Float) = ((x - v.dp(HOURS)) / wide).toInt().takeIf { x > v.dp(HOURS) && it in 0..6 }

    private class Held(val event: Event, val day: Int, val from: Int)

    private fun grabbed(b: View, e: Event) {
        b.setOnTouchListener { _, m ->
            held = m.y
            false
        }
        b.setOnLongClickListener {
            val (i, q) = place.getValue(b)
            b.startDragAndDrop(ClipData.newPlainText("", ""), View.DragShadowBuilder(b), Held(e, i, q.from), 0)
        }
    }

    private fun dragged(m: DragEvent): Boolean {
        val h = m.localState as? Held ?: return false
        when (m.action) {
            DragEvent.ACTION_DRAG_LOCATION,
            DragEvent.ACTION_DROP -> {
                landing = column(m.x)?.let { it to Days.quarter(((m.y - held) * 60 / v.dp(HOUR_HEIGHT)).toInt()) }
                invalidate()
                if (m.action == DragEvent.ACTION_DROP) {
                    landing?.let { (i, n) -> move(h.event, (i - h.day).toLong(), (n - h.from).toLong()) }
                    landing = null
                    return true
                }
                // Close to the edge of what is seen, the hours scroll.
                val seen = m.y + top - scrolls.scrollY
                if (seen < v.dp(48)) scrolls.smoothScrollBy(0, -v.dp(40))
                else if (seen > scrolls.height - scrolls.paddingBottom - v.dp(48)) scrolls.smoothScrollBy(0, v.dp(40))
            }
            DragEvent.ACTION_DRAG_EXITED,
            DragEvent.ACTION_DRAG_ENDED -> {
                landing = null
                invalidate()
            }
        }
        return true
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), v.dp(24 * HOUR_HEIGHT))

    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for ((x, d) in place) {
            val (i, q) = d
            val one = (wide - v.dp(2)) / q.columns
            val sx = (v.dp(HOURS) + wide * i + one * q.stack).toInt()
            val up = q.from * v.dp(HOUR_HEIGHT) / 60
            val tall = (q.a - q.from) * v.dp(HOUR_HEIGHT) / 60 - v.dp(2)
            x.measure(
                MeasureSpec.makeMeasureSpec(one.toInt() - 1, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY),
            )
            x.layout(sx, up, sx + one.toInt() - 1, up + tall)
        }
    }

    override fun onDraw(k: Canvas) {
        val from = v.dp(HOURS).toFloat()
        p.textSize = v.dp(10.5).toFloat()
        p.textAlign = Paint.Align.RIGHT
        landing?.let { (i, n) ->
            p.color = col.active
            k.drawRect(
                from + wide * i,
                n * v.dp(HOUR_HEIGHT) / 60f,
                from + wide * (i + 1),
                (n + 60) * v.dp(HOUR_HEIGHT) / 60f,
                p,
            )
            p.color = col.accent
            k.drawText(
                "%d:%02d".format(n / 60, n % 60),
                v.dp(HOURS - 5).toFloat(),
                n * v.dp(HOUR_HEIGHT) / 60f + v.dp(12),
                p,
            )
        }
        for (h in 1..23) {
            val y = v.dp(h * HOUR_HEIGHT).toFloat()
            p.color = col.border
            k.drawRect(from, y, width.toFloat(), y + 1, p)
            p.color = col.muted
            k.drawText("$h:00", v.dp(HOURS - 5).toFloat(), y + v.dp(4), p)
        }
        p.color = col.border
        for (i in 0..6) k.drawRect(from + wide * i, 0f, from + wide * i + 1, height.toFloat(), p)
        val i = g.indexOf(today)
        if (i >= 0) {
            val n = LocalTime.now()
            val y = (n.hour * 60 + n.minute) * v.dp(HOUR_HEIGHT) / 60f
            p.color = Colors.RED
            k.drawRect(from + wide * i, y - v.dp(1), from + wide * (i + 1), y + v.dp(1), p)
        }
    }

    companion object {
        /** How tall an hour is, and how wide their names. */
        const val HOUR_HEIGHT = 46
        const val HOURS = 38
    }
}
