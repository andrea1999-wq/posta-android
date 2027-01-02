package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.view.*
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

/** A piece of the list and its place in the group: no line below the last row, one above the first. */
internal class Piece(val content: Any, val top: Boolean, val bottom: Boolean)

/** The start of a smart mail tab. */
internal class Head(val which: String, val label: String, val rows: List<Row>)

/** At the bottom of a closed tab. */
internal class Rest(val which: String, val howMany: Int)

/** A piece of the list, from edge to edge. */
@SuppressLint("ViewConstructor")
internal open class Card(s: Screen) : FrameLayout(s) {
    protected val v = s.v
    protected val col = v.col
    val card = FrameLayout(s)

    init {
        card.setBackgroundColor(col.surface)
        super.addView(card, -1, LayoutParams(FULL, CORRECT))
    }
}

/** A row of the list: the message in front, the gesture's colour behind. */
@SuppressLint("ViewConstructor")
internal class RowView(s: Screen, keep: (RowView) -> Unit) : Card(s) {
    val behind = v.figure(R.drawable.i_archive, Color.WHITE, 24)
    val circle = Avatar(v)
    private val who = v.caption("", 16.5, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }
    private val howMany =
        v.caption("", 12, true, col.muted).apply {
            background = v.rounded(col.veil, 99)
            setPadding(v.dp(7), v.dp(1), v.dp(7), v.dp(1))
            layoutParams = spot(CORRECT).apply { marginStart = v.dp(6) }
        }
    private val data = v.caption("", 13.5, hue = col.muted, rows = 1).apply { setPadding(v.dp(7), 0, 0, 0) }
    private val spam =
        v.caption(s.tr("Sembra spam"), 12, true, col.danger, rows = 1).apply {
            background = v.rounded(col.veiled(col.danger, .12f), 99)
            setPadding(v.dp(8), v.dp(1), v.dp(8), v.dp(2))
            layoutParams = spot(CORRECT).apply { marginEnd = v.dp(6) }
        }
    private val subjectLine = v.caption("", 15, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }
    /** All mailboxes together: whose service it is, in the colour of the mailbox. */
    private val mailbox =
        v.figure(R.drawable.i_unread, col.muted, 15).apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(8)
        }
    private val rows = Store.rows(s)
    private val preview =
        v.caption("", 14.5, hue = col.muted, rows = maxOf(1, rows)).apply { setLineSpacing(0f, 1.06f) }

    private fun tick(which: Int, shade: Int = col.muted) =
        v.figure(which, shade, 15).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }

    private val eye = tick(R.drawable.i_eye)
    private val answer = tick(R.drawable.i_reply)
    private val clip = tick(R.drawable.i_attachment)
    private val star = tick(R.drawable.i_star_full, col.star)
    private val point = View(s).apply { background = v.rounded(col.accent, 5) }
    private val line = View(s).apply { setBackgroundColor(col.border) }
    val front =
        FrameLayout(s).apply {
            background = v.tap(android.graphics.drawable.ColorDrawable(col.surface))
            addView(
                v.row(
                        circle,
                        v.stack(
                                0,
                                v.row(who, howMany, eye, answer, clip, star, data),
                                v.row(spam, subjectLine, mailbox).apply { layoutParams = spot(above = v.dp(1)) },
                                preview.apply { layoutParams = spot(above = v.dp(1)) },
                            )
                            .apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(14) } },
                    )
                    .apply {
                        gravity = Gravity.TOP
                        setPadding(v.dp(18), v.dp(11), v.dp(17), v.dp(12))
                    }
            )
            addView(
                point,
                LayoutParams(v.dp(8), v.dp(8)).apply {
                    leftMargin = v.dp(6)
                    topMargin = v.dp(29)
                },
            )
            addView(
                line,
                LayoutParams(FULL, 1, Gravity.BOTTOM).apply {
                    leftMargin = v.dp(76)
                    rightMargin = v.dp(17)
                },
            )
        }

    init {
        card.addView(
            behind,
            LayoutParams(v.dp(24), v.dp(24), Gravity.CENTER_VERTICAL).apply { setMargins(v.dp(24), 0, v.dp(24), 0) },
        )
        card.addView(front, LayoutParams(FULL, CORRECT))
        behind.visibility = INVISIBLE
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        circle.setOnClickListener { keep(this) }
    }

    fun fill(
        s: Screen,
        p: Piece,
        sent: Boolean,
        chosen: Boolean,
        together: Boolean,
        /** Open next to the list. */
        opened: Boolean = false,
    ) {
        val r = p.content as Row
        line.visibility = if (p.bottom) GONE else VISIBLE
        front.translationX = 0f
        behind.visibility = INVISIBLE
        card.setBackgroundColor(col.surface)
        front.background =
            v.tap(
                android.graphics.drawable.LayerDrawable(
                    arrayOf(
                        android.graphics.drawable.ColorDrawable(col.surface),
                        android.graphics.drawable.ColorDrawable(
                            if (chosen || opened) col.active else Color.TRANSPARENT
                        ),
                    )
                )
            )
        val m = r.head
        val strong = if (r.isRead) Typeface.DEFAULT else Typeface.DEFAULT_BOLD
        val label =
            if (sent) s.tr("A: {0}", m.a.joinToString(", ") { it.view }.ifEmpty { s.tr("(nessun destinatario)") })
            else Conversations.participants(r.thread, Mail::own, s.tr("io")).ifEmpty { s.tr("(mittente sconosciuto)") }
        val person =
            (if (sent) m.a else r.thread.map { it.from }.lastOrNull { d -> d.any { !Mail.own(it.address) } } ?: m.from)
                .firstOrNull()
        circle.putIn(person)
        circle.chosen = chosen
        who.text = label
        who.typeface = strong
        subjectLine.typeface = strong
        subjectLine.text = m.subjectLine.ifBlank { s.tr("(senza oggetto)") }
        subjectLine.setTextColor(if (r.isRead) col.text2 else col.caption)
        preview.text = m.preview
        preview.visibility = if (rows == 0 || m.preview.isBlank()) GONE else VISIBLE
        howMany.text = r.thread.size.toString()
        fun View.showIf(yes: Boolean) {
            visibility = if (yes) VISIBLE else GONE
        }
        howMany.showIf(r.thread.size > 1)
        point.showIf(!r.isRead)
        clip.showIf(r.attachments)
        star.showIf(r.star)
        answer.showIf(m.answered)
        eye.showIf(m.openings != null)
        spam.showIf(m.seemsSpam)
        m.openings?.let {
            val yes = it.optInt("opens") > 0
            eye.setImageResource(if (yes) R.drawable.i_eye else R.drawable.i_eye_off)
            eye.imageTintList = ColorStateList.valueOf(if (yes) col.accent else col.muted)
        }
        data.text =
            if (m.returnsAt > 0) v.withIcon(When.returning(s, m.returnsAt), R.drawable.i_alarm, col.notification, 13)
            else When.list(s, m.data)
        data.setTextColor(if (m.returnsAt > 0) col.notification else col.muted)
        val c = if (together) Mail.mailboxes.find { it.id == m.mailRef.mailbox } else null
        mailbox.showIf(c != null)
        if (c != null) {
            mailbox.setImageResource(Logos.mono(c))
            mailbox.imageTintList = ColorStateList.valueOf(c.hue)
        }
        contentDescription =
            listOfNotNull(
                    if (r.isRead) null else s.tr("Non letto"),
                    if (m.seemsSpam) s.tr("Sembra spam") else null,
                    label,
                    subjectLine.text,
                    data.text.trim(),
                    m.preview,
                    c?.label,
                )
                .joinToString(". ")
    }
}

/** Dates and times as the web page writes them (web/src/core/util.ts and snooze.ts), in Posta's language. */
internal object When {
    fun locale(c: Context): Locale = Locale.forLanguageTag(Texts.language(c))

    /**
     * Finding the pattern of a language takes long, and the list asks for it at every row. One set for each thread:
     * they can't be shared.
     */
    private val formats = ThreadLocal.withInitial { HashMap<String, SimpleDateFormat>() }

    private fun format(language: Locale, skeleton: String): SimpleDateFormat {
        val format =
            formats.get()!!.getOrPut("${language.toLanguageTag()} $skeleton") {
                SimpleDateFormat(
                    android.text.format.DateFormat.getBestDateTimePattern(language, skeleton).replace('c', 'E'),
                    language,
                )
            }
        // The phone may have changed place since.
        format.timeZone = TimeZone.getDefault()
        return format
    }

    fun formatted(c: Context, which: String, t: Long): String = format(locale(c), which).format(Date(t))

    fun formatted(c: Context, which: String, g: java.time.LocalDate) =
        formatted(c, which, g.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())

    private fun timeFormat(c: Context) = if (android.text.format.DateFormat.is24HourFormat(c)) "HHmm" else "hma"

    fun timeOf(c: Context, t: Long) = formatted(c, timeFormat(c), t)

    private fun day(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate()

    fun list(c: Context, t: Long): String {
        if (t == 0L) return ""
        val g = day(t)
        val today = java.time.LocalDate.now()
        val ago = java.time.temporal.ChronoUnit.DAYS.between(g, today)
        return when {
            ago == 0L -> timeOf(c, t)
            ago == 1L -> Texts.of(c, "Ieri")
            ago in 2..5 -> formatted(c, "EEE", t)
            g.year == today.year -> formatted(c, "dMMM", t)
            else -> formatted(c, "dMMMyyyy", t)
        }
    }

    /** When something comes back or leaves: "today 18:00", "tomorrow 08:00", "Sat 08:00". */
    fun returning(c: Context, t: Long): String {
        val g = day(t)
        val today = java.time.LocalDate.now()
        val daysAhead = java.time.temporal.ChronoUnit.DAYS.between(today, g)
        val h = timeOf(c, t)
        return when {
            daysAhead == 0L -> Texts.of(c, "oggi {0}", h)
            daysAhead == 1L -> Texts.of(c, "domani {0}", h)
            daysAhead in 2..5 -> formatted(c, "EEE", t) + " " + h
            else -> formatted(c, if (g.year == today.year) "dMMM" else "dMMMyyyy", t) + ", " + h
        }
    }

    fun short(c: Context, t: Long) = formatted(c, "dMMM", t) + ", " + timeOf(c, t)

    fun full(c: Context, t: Long) = if (t == 0L) "" else formatted(c, "EEEdMMMyyyy", t) + ", " + timeOf(c, t)
}

/** The list with its two gestures: sideways acts on a row, down from the top refreshes. */
@SuppressLint("ViewConstructor")
internal class Scrollable(s: Screen) : ListView(s) {
    private val s0 = s.v.col.surface
    /** Colour and icon of the gesture to the right (true) or left; null if there is none. */
    var gesture: (rightSide: Boolean, mailRow: Int) -> Pair<Int, Int>? = { _, _ -> null }
    /** True if the row goes away, false if it returns to its place. */
    var done: (rightSide: Boolean, mailRow: Int) -> Boolean = { _, _ -> false }
    var pulled: () -> Unit = {}
    var pull: (Float) -> Unit = {}
    private val threshold = ViewConfiguration.get(s).scaledTouchSlop
    private val refreshAt = s.v.dp(84)
    private var x0 = 0f
    private var y0 = 0f
    private var which: RowView? = null
    private var mailRow = -1
    private var taken = false
    private var fromTop = false

    private fun inTop() = firstVisiblePosition == 0 && (childCount == 0 || getChildAt(0).top >= paddingTop)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0 = e.x
                y0 = e.y
                taken = false
                fromTop = inTop()
                mailRow = pointToPosition(e.x.toInt(), e.y.toInt())
                which = (if (mailRow >= 0) getChildAt(mailRow - firstVisiblePosition) else null) as? RowView
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - x0
                val dy = e.y - y0
                val q = which
                if (
                    !taken &&
                        q != null &&
                        abs(dx) > threshold * 1.5f &&
                        abs(dx) > abs(dy) * 2 &&
                        gesture(dx > 0, mailRow) != null
                ) {
                    taken = true
                    parent.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.obtain(e).run {
                        action = MotionEvent.ACTION_CANCEL
                        super@Scrollable.onTouchEvent(this)
                        recycle()
                    }
                }
                if (taken && q != null) {
                    val g = gesture(dx > 0, mailRow)
                    q.front.translationX = if (g == null) 0f else dx
                    if (g != null) {
                        q.card.setBackgroundColor(g.first)
                        q.behind.setImageResource(g.second)
                        q.behind.visibility = VISIBLE
                        (q.behind.layoutParams as FrameLayout.LayoutParams).gravity =
                            Gravity.CENTER_VERTICAL or if (dx > 0) Gravity.LEFT else Gravity.RIGHT
                        q.behind.requestLayout()
                    }
                    return true
                }
                if (fromTop && dy > 0 && abs(dy) > abs(dx)) pull(minOf(1f, dy / 2 / refreshAt))
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                val q = which
                val up = e.actionMasked == MotionEvent.ACTION_UP
                if (taken && q != null) {
                    taken = false
                    val dx = q.front.translationX
                    val rightSide = dx > 0
                    val n = mailRow
                    if (up && abs(dx) > width * .3f && gesture(rightSide, n) != null)
                        q.front
                            .animate()
                            .translationX(if (rightSide) width.toFloat() else -width.toFloat())
                            .setDuration(Motion.ms(140))
                            .withEndAction {
                                if (!done(rightSide, n)) q.front.animate().translationX(0f).duration = Motion.ms(160)
                            }
                    else
                        q.front.animate().translationX(0f).setDuration(Motion.ms(160)).withEndAction {
                            q.behind.visibility = INVISIBLE
                            q.card.setBackgroundColor(s0)
                        }
                    return true
                }
                if (up && fromTop && inTop() && (e.y - y0) / 2 > refreshAt) pulled() else pull(0f)
            }
        }
        return super.onTouchEvent(e)
    }
}
