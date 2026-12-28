package it.posta.app

import android.graphics.*
import android.text.*
import android.text.style.*

/** How a piece of text can look besides bold and the like. The names and colours are those of the site: `formatting.ts`. */
internal object Looks {
    enum class Kind { FONT, SIZE, TINT, MARKER }
    enum class Side { LEFT, CENTER, RIGHT, JUSTIFY }

    val FONTS = linkedMapOf("Arial" to "Arial, Helvetica, sans-serif", "Verdana" to "Verdana, Geneva, sans-serif", "Tahoma" to "Tahoma, Geneva, sans-serif", "Trebuchet MS" to "\"Trebuchet MS\", Helvetica, sans-serif",
        "Georgia" to "Georgia, serif", "Times New Roman" to "\"Times New Roman\", Times, serif", "Courier New" to "\"Courier New\", Courier, monospace")
    val SIZES = listOf(10, 12, 13, 15, 18, 24, 32, 48)
    const val SMALLEST = 6
    const val LARGEST = 120
    /** The size of the text nobody has touched. */
    const val PLAIN = 16
    val TINTS = listOf("#d32f2f", "#e8590c", "#b7791f", "#2f9e44", "#0c8599", "#1c7ed6", "#7048e8", "#d6336c", "#868e96", "#000000")
    val MARKERS = listOf("#fff176", "#ffcc80", "#b2f2bb", "#a5d8ff", "#fcc2d7", "#d0bfff", "#dee2e6")
    val WIDTHS = listOf(200, 400, 600)
    /** Under a marker the text is dark in every theme, or white letters would vanish on yellow. */
    const val INK = 0xFF202124.toInt()

    fun color(t: String): Int? {
        val s = t.trim().lowercase()
        Regex("rgba?\\(\\s*(\\d+)[\\s,]+(\\d+)[\\s,]+(\\d+).*").matchEntire(s)?.let { m -> val (r, g, b) = m.destructured; return Color.rgb(r.toInt().coerceAtMost(255), g.toInt().coerceAtMost(255), b.toInt().coerceAtMost(255)) }
        Regex("#([0-9a-f])([0-9a-f])([0-9a-f])").matchEntire(s)?.let { m -> val (r, g, b) = m.destructured; return Color.parseColor("#$r$r$g$g$b$b") }
        return try { Color.parseColor(s) or 0xFF000000.toInt() } catch (e: IllegalArgumentException) { null }
    }
    fun hex(c: Int) = "#%06x".format(c and 0xFFFFFF)
    fun font(family: String): String? { val first = family.substringBefore(',').trim().trim('"', '\'').lowercase(); return FONTS.keys.find { it.lowercase() == first } }
    /** A number typed by hand, kept between two limits; null if it isn't one. */
    fun number(t: String, from: Int, to: Int): Int? = t.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }?.let { Math.round(it).coerceIn(from.toLong(), to.toLong()).toInt() }

    /** The span that shows it, or null for the plain look. */
    fun span(k: Kind, x: Any?): CharacterStyle? = when (k) { Kind.FONT -> (x as String?)?.let(::Font); Kind.SIZE -> (x as Int?)?.let(::Size); Kind.TINT -> (x as Int?)?.let(::Tint); Kind.MARKER -> (x as Int?)?.let(::Marker) }
    fun value(x: Any): Pair<Kind, Any>? = when (x) { is Font -> Kind.FONT to x.name; is Size -> Kind.SIZE to x.px; is Tint -> Kind.TINT to x.foregroundColor; is Marker -> Kind.MARKER to x.color; is ForegroundColorSpan -> Kind.TINT to x.foregroundColor; is BackgroundColorSpan -> Kind.MARKER to x.backgroundColor; is AbsoluteSizeSpan -> if (x.dip) Kind.SIZE to x.size else null; else -> null }

    /** A phone doesn't have these fonts: it shows the closest of its own, and the message carries the right name. */
    class Font(val name: String) : TypefaceSpan(when (name) { "Georgia", "Times New Roman" -> "serif"; "Courier New" -> "monospace"; else -> "sans-serif" })
    class Size(val px: Int) : AbsoluteSizeSpan(px, true)
    class Tint(c: Int) : ForegroundColorSpan(c)
    class Marker(val color: Int) : CharacterStyle(), UpdateAppearance {
        override fun updateDrawState(p: TextPaint) { p.bgColor = color; p.color = INK }
    }
    /** How a whole line stands. One for each line, never changed: a new one takes its place. */
    class Shape(private val v: Ui, val side: Side, val indent: Int, /** 0 none, 1 large, 2 medium. */ val title: Int) : MetricAffectingSpan(), LeadingMarginSpan, AlignmentSpan {
        override fun getAlignment() = when (side) { Side.CENTER -> Layout.Alignment.ALIGN_CENTER; Side.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_NORMAL }
        override fun getLeadingMargin(first: Boolean) = v.dp(28) * indent
        override fun drawLeadingMargin(c: Canvas, p: Paint, x: Int, dir: Int, up: Int, base: Int, down: Int, t: CharSequence?, a: Int, b: Int, first: Boolean, l: Layout?) {}
        override fun updateMeasureState(p: TextPaint) { if (title > 0) { p.textSize *= if (title == 1) 1.7f else 1.35f; p.typeface = Typeface.create(p.typeface, Typeface.BOLD) } }
        override fun updateDrawState(p: TextPaint) = updateMeasureState(p)
        fun with(side: Side = this.side, indent: Int = this.indent, title: Int = this.title) = Shape(v, side, indent.coerceIn(0, 9), title)
        fun same(o: Shape) = side == o.side && indent == o.indent && title == o.title
        val plain get() = side == Side.LEFT && indent == 0 && title == 0
    }
}
