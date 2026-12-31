package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.*
import android.text.style.*
import android.view.MotionEvent
import android.widget.MultiAutoCompleteTextView

/** Addresses in a recipients field, as web/src/writing/recipients.ts. */
internal object Addresses {
    /**
     * Where each finished piece starts and ends, separator included: commas inside "quotes" or <angle brackets> don't
     * count.
     */
    fun finishedAll(s: CharSequence): List<IntRange> {
        val l = ArrayList<IntRange>()
        var from = 0
        var quote = false
        var corner = false
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                quote && c == '\\' -> i++
                c == '"' && !corner -> quote = !quote
                quote -> {}
                c == '<' -> corner = true
                c == '>' -> corner = false
                !corner && (c == ',' || c == ';' || c == '\n') -> {
                    l += from..i
                    from = i + 1
                }
            }
            i++
        }
        return l
    }

    /**
     * The finished pieces not in a box yet, without the space before: that one belongs to the box of the previous
     * address.
     */
    fun toClose(s: CharSequence, already: List<IntRange>): List<IntRange> =
        finishedAll(s)
            .map { p ->
                var a = p.first
                while (a < p.last && s[a] == ' ') a++
                a..p.last
            }
            .filter { p -> already.none { it.first <= p.last && p.first <= it.last } }

    fun readFrom(s: String): Person {
        val m =
            Regex("\\s*(.*?)\\s*<([^<>]*)>\\s*", RegexOption.DOT_MATCHES_ALL).matchEntire(s)
                ?: return Person("", s.trim())
        val n = m.groupValues[1]
        return Person(
            if (n.length > 1 && n.startsWith('"') && n.endsWith('"'))
                n.substring(1, n.length - 1).replace(Regex("\\\\(.)"), "$1")
            else n,
            m.groupValues[2].trim(),
        )
    }

    /** The box shows only the name: touched, it shows the address, and back. */
    fun hides(p: Person) = p.view != p.address

    fun shown(p: Person, address: Boolean) = if (address) p.address else p.view

    fun isValid(s: String) = Regex("[^\\s@<>,;\"]+@[^\\s@<>,;\"]+").matches(s)

    private fun pieces(s: String): List<String> {
        val ends = finishedAll(s)
        return (ends.map { s.substring(it.first, it.last) } + s.substring(ends.lastOrNull()?.let { it.last + 1 } ?: 0))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun clean(s: String) = pieces(s).joinToString(", ")

    /** The first piece that can't be an address. */
    fun wrong(s: String) = pieces(s).find { !isValid(readFrom(it).address) }

    /** A space after a whole address closes it, as a comma does; inside a name it stays a space. */
    fun closedBySpace(s: String) = s.isNotEmpty() && s.last().isWhitespace() && isValid(readFrom(s).address)

    /** From, To, Cc and Bcc: only those with someone, and To always. */
    fun rows(
        from: List<Person>,
        a: List<Person>,
        cc: List<Person>,
        ccn: List<Person>,
        tr: (String) -> String,
    ): List<Pair<String, List<String>>> {
        fun l(p: List<Person>) = p.map { if (it.label.isBlank()) it.address else "${it.label} <${it.address}>" }
        return listOf(
                tr("Da") to l(from),
                tr("A") to l(a).ifEmpty { listOf(tr("(nascosti)")) },
                "Cc" to l(cc),
                tr("Ccn") to l(ccn),
            )
            .filter { it.second.isNotEmpty() }
    }

    /** One address per line, with the name of the row on the left. */
    fun drawn(v: Ui, rows: List<Pair<String, List<String>>>, side: Int = 42): CharSequence =
        SpannableStringBuilder().apply {
            val wide = v.dp(side)
            for ((label, l) in rows) l.forEachIndexed { i, x ->
                if (isNotEmpty()) append("\n")
                val from = length
                if (i == 0) {
                    append(label)
                    setSpan(StyleSpan(Typeface.BOLD), from, length, 0)
                    setSpan(ForegroundColorSpan(v.col.text2), from, length, 0)
                }
                append("\t").append(x)
                setSpan(TabStopSpan.Standard(wide), from, length, 0)
                setSpan(LeadingMarginSpan.Standard(0, wide), from, length, 0)
            }
        }
}

/**
 * A field for addresses: each finished one is drawn as a box with its own ×. The text underneath stays the plain "Anna
 * <anna@example.com>, " the server reads, so nothing else needs to know.
 */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
internal class AddressField(private val v: Ui, c: Context) : MultiAutoCompleteTextView(c) {
    private var own = false
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        setTokenizer(CommaTokenizer())
        setLineSpacing(v.dp(9).toFloat(), 1f)
        setPadding(0, v.dp(12), 0, v.dp(8))
        addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}

                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}

                override fun afterTextChanged(s: Editable) {
                    if (!own) {
                        own = true
                        try {
                            tidy(s)
                        } finally {
                            own = false
                        }
                    }
                }
            }
        )
    }

    /** What is still being written becomes a box too. */
    fun shut() {
        val s = text
        val from = Addresses.finishedAll(s).lastOrNull()?.let { it.last + 1 } ?: 0
        if (s.substring(from).isNotBlank()) s.append(", ")
    }

    private fun boxes(s: Editable) = s.getSpans(0, s.length, Box::class.java)

    private fun tidy(s: Editable) {
        // A box with a piece deleted goes away whole.
        for (r in boxes(s)) {
            val a = s.getSpanStart(r)
            val b = s.getSpanEnd(r)
            if (a < 0) continue
            val typedText = s.substring(a, b)
            if (typedText != r.typed) {
                s.removeSpan(r)
                if (r.typed.startsWith(typedText) || r.typed.endsWith(typedText)) s.delete(a, b)
            }
        }
        val remainder = Addresses.finishedAll(s).lastOrNull()?.let { it.last + 1 } ?: 0
        if (Addresses.closedBySpace(s.substring(remainder))) s.replace(s.toString().trimEnd().length, s.length, ",")
        // From the last to the first, so the positions before stay good.
        for (p in Addresses.toClose(s, boxes(s).map { s.getSpanStart(it) until s.getSpanEnd(it) }).asReversed()) {
            var ending = p.last + 1
            while (ending < s.length && s[ending] == ' ') ending++
            val x = s.substring(p.first, p.last).trim()
            val typed = if (x.isEmpty()) "" else "$x, "
            if (s.substring(p.first, ending) != typed) s.replace(p.first, ending, typed)
            if (x.isNotEmpty())
                s.setSpan(
                    Box(typed, Addresses.readFrom(x)),
                    p.first,
                    p.first + typed.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
        }
    }

    override fun onFocusChanged(owns: Boolean, place: Int, before: Rect?) {
        super.onFocusChanged(owns, place, before)
        if (!owns) shut()
    }

    private var tap: Box? = null
    private var heldDown = false

    private fun below(e: MotionEvent) =
        boxes(text).find { it.everything.contains(e.x - totalPaddingLeft + scrollX, e.y - totalPaddingTop + scrollY) }

    /** The box goes back to being text, at the end of the field, with the cursor after it. */
    private fun fix(r: Box) {
        val a = text.getSpanStart(r)
        val b = text.getSpanEnd(r)
        if (a < 0) return
        text.removeSpan(r)
        text.delete(a, b)
        shut()
        text.append(r.typed.trimEnd(' ', ','))
        requestFocus()
        setSelection(text.length)
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(this, 0)
    }

    /** Kept pressed, a box can be corrected, name and address. */
    override fun performLongClick(): Boolean {
        val r = tap ?: return super.performLongClick()
        heldDown = true
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        fix(r)
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            heldDown = false
            tap = below(e)
        }
        // Already corrected: lifting the finger must not move the cursor.
        if (heldDown) {
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                e.action = MotionEvent.ACTION_CANCEL
                super.onTouchEvent(e)
            }
            return true
        }
        val here = if (e.actionMasked == MotionEvent.ACTION_UP && e.eventTime - e.downTime < 400) below(e) else null
        val r = here?.takeIf { it.x.contains(e.x - totalPaddingLeft + scrollX, e.y - totalPaddingTop + scrollY) }
        if (here != null && r == null && Addresses.hides(here.p)) {
            // Put again on the same text, so its width is measured again.
            val a = text.getSpanStart(here)
            val b = text.getSpanEnd(here)
            here.isOpen = !here.isOpen
            text.removeSpan(here)
            text.setSpan(here, a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            announceForAccessibility(Addresses.shown(here.p, here.isOpen))
        }
        if (r != null) {
            e.action = MotionEvent.ACTION_CANCEL
            super.onTouchEvent(e)
            val a = text.getSpanStart(r)
            val b = text.getSpanEnd(r)
            text.removeSpan(r)
            text.delete(a, b)
            return true
        }
        return super.onTouchEvent(e)
    }

    private inner class Box(val typed: String, val p: Person) : ReplacementSpan() {
        /** Shows the address instead of the name. */
        var isOpen = false
        private val label
            get() = Addresses.shown(p, isOpen)

        private val well = Addresses.isValid(p.address)
        /** Where the × was drawn, in the coordinates of the text. */
        val x = RectF()
        /** The whole box. */
        val everything = RectF()
        private val cross = v.dp(28)
        private val border = v.dp(10)
        private val after = v.dp(6)

        private fun seen(q: Paint) =
            TextUtils.ellipsize(
                    label,
                    TextPaint(q),
                    maxOf(1, this@AddressField.width - totalPaddingLeft - totalPaddingRight - cross - border - after)
                        .toFloat(),
                    TextUtils.TruncateAt.END,
                )
                .toString()

        override fun getSize(q: Paint, t: CharSequence?, a: Int, b: Int, m: Paint.FontMetricsInt?): Int {
            if (m != null) q.getFontMetricsInt(m)
            // Before the first layout the width isn't known: the name as it is.
            return (q.measureText(if (this@AddressField.width == 0) label else seen(q)) + border + cross + after)
                .toInt()
        }

        override fun draw(
            c: Canvas,
            t: CharSequence?,
            a: Int,
            b: Int,
            from: Float,
            above: Int,
            y: Int,
            below: Int,
            q: Paint,
        ) {
            val s = if (this@AddressField.width == 0) label else seen(q)
            val f = q.fontMetrics
            val wide = q.measureText(s) + border + cross
            val box = RectF(from, y + f.ascent - v.dp(3), from + wide, y + f.descent + v.dp(3))
            val r = v.dp(10).toFloat()
            pen.style = Paint.Style.FILL
            pen.color = v.col.veil
            c.drawRoundRect(box, r, r, pen)
            if (!well) {
                pen.style = Paint.Style.STROKE
                pen.strokeWidth = v.dp(1.5).toFloat()
                pen.color = v.col.danger
                c.drawRoundRect(box, r, r, pen)
            }
            c.drawText(s, from + border, y.toFloat(), q)
            everything.set(box)
            x.set(box.right - cross, box.top, box.right, box.bottom)
            val k = v.dp(4).toFloat()
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = v.dp(1.6).toFloat()
            pen.color = v.col.text2
            c.drawLine(x.centerX() - k, x.centerY() - k, x.centerX() + k, x.centerY() + k, pen)
            c.drawLine(x.centerX() - k, x.centerY() + k, x.centerX() + k, x.centerY() - k, pen)
        }
    }
}
