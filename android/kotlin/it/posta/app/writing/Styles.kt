package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.text.*
import android.text.style.*
import android.widget.EditText

/** Il campo in cui si scrive un messaggio: grassetto, elenchi, citazioni e collegamenti, senza una pagina web. */
@SuppressLint("ViewConstructor")
internal class Editore(private val v: Ui) : EditText(v.c) {
    enum class Tick { BOLDFACE, ITALICS, UNDERLINED, STRUCK }
    enum class Row { POINTS, NUMBERS, QUOTATION }
    /** Il cursore si è mosso o il testo è cambiato: i pulsanti si aggiornano. */
    var moved: () -> Unit = {}
    /** Da usare per la prossima lettera, scelti senza niente di selezionato. */
    private val nextOnes = HashMap<Tick, Boolean>(); private val nextLooks = HashMap<Looks.Kind, Any?>()
    /** A picture or a table was pressed. */
    var tapped: (Thing) -> Unit = {}
    /** How wide what stands in the text can be. */
    val room = { (if (width > 0) width else resources.displayMetrics.widthPixels - v.dp(40)) - totalPaddingLeft - totalPaddingRight }
    private val page = TextHtml(v, room, ::perform)
    private var own = false; private var from = 0; private var upTo = 0; private var ready = false

    init {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        ready = true
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { from = a; upTo = a + c }
            override fun afterTextChanged(e: Editable) {
                if (own) return
                own = true
                try {
                    if (upTo > from) { for ((k, yes) in nextOnes) if (yes) putIn(e, k, from, upTo) else takeAway(e, k, from, upTo); for ((k, x) in nextLooks) dress(e, k, x, from, upTo) }
                    val fresh = if (upTo - from == 1 && e[from] == '\n' && !headOf(e)) from + 1 else -1
                    sortOut(e, fresh); sortShapes(e, fresh)
                } finally { own = false; nextOnes.clear(); nextLooks.clear(); moved() }
            }
        })
    }
    override fun onSelectionChanged(a: Int, b: Int) { super.onSelectionChanged(a, b); if (ready && !own) { nextOnes.clear(); nextLooks.clear(); moved() } }

    // ---- lettere --------------------------------------------------------------------------------------

    private fun e(k: Tick, x: Any) = when (k) { Tick.BOLDFACE -> x is StyleSpan && x.style and Typeface.BOLD != 0; Tick.ITALICS -> x is StyleSpan && x.style and Typeface.ITALIC != 0; Tick.UNDERLINED -> x is UnderlineSpan; Tick.STRUCK -> x is StrikethroughSpan }
    private fun newer(k: Tick): Any = when (k) { Tick.BOLDFACE -> StyleSpan(Typeface.BOLD); Tick.ITALICS -> StyleSpan(Typeface.ITALIC); Tick.UNDERLINED -> UnderlineSpan(); Tick.STRUCK -> StrikethroughSpan() }
    private fun whichOnes(t: Spanned, k: Tick, a: Int, b: Int) = t.getSpans(a, b, CharacterStyle::class.java).filter { e(k, it) && t.getSpanFlags(it) and Spanned.SPAN_COMPOSING == 0 }
    private fun putIn(t: Spannable, k: Tick, a: Int, b: Int) { if (b > a) { takeAway(t, k, a, b); t.setSpan(newer(k), a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE) } }
    private fun takeAway(t: Spannable, k: Tick, a: Int, b: Int) {
        for (x in whichOnes(t, k, a, b)) {
            val i = t.getSpanStart(x); val f = t.getSpanEnd(x); t.removeSpan(x)
            // Grassetto e corsivo insieme possono stare in un segno solo: l'altro resta.
            if (x is StyleSpan && x.style == Typeface.BOLD_ITALIC) t.setSpan(newer(if (k == Tick.BOLDFACE) Tick.ITALICS else Tick.BOLDFACE), i, f, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            if (i < a) t.setSpan(newer(k), i, a, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (f > b) t.setSpan(newer(k), b, f, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
    }
    fun lit(k: Tick): Boolean {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return false
        if (a != b) { var i = a; while (i < b) { if (whichOnes(text, k, i, i + 1).none { text.getSpanStart(it) <= i && text.getSpanEnd(it) > i }) return false; i++ }; return true }
        return nextOnes[k] ?: (a > 0 && whichOnes(text, k, a - 1, a).any { text.getSpanEnd(it) >= a && text.getSpanStart(it) < a && (text.getSpanEnd(it) > a || text.getSpanFlags(it) and Spanned.SPAN_INCLUSIVE_INCLUSIVE == Spanned.SPAN_EXCLUSIVE_INCLUSIVE || text.getSpanFlags(it) == Spanned.SPAN_EXCLUSIVE_INCLUSIVE) })
    }
    fun change(k: Tick) {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return
        val yes = !lit(k)
        if (a == b) nextOnes[k] = yes else if (yes) putIn(text, k, a, b) else takeAway(text, k, a, b)
        moved()
    }

    /** Font, size, colour or marker; null: the plain look. */
    private fun dress(t: Spannable, k: Looks.Kind, x: Any?, a: Int, b: Int) {
        if (b <= a) return
        for (s in t.getSpans(a, b, CharacterStyle::class.java)) {
            val old = Looks.value(s)?.takeIf { it.first == k } ?: continue; val i = t.getSpanStart(s); val f = t.getSpanEnd(s); if (i >= b || f <= a) continue
            t.removeSpan(s)
            if (i < a) t.setSpan(Looks.span(k, old.second), i, a, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (f > b) t.setSpan(Looks.span(k, old.second), b, f, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
        Looks.span(k, x)?.let { t.setSpan(it, a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE) }
        // The last one put wins: a colour chosen for the text has to come after the dark of the marker.
        if (k == Looks.Kind.MARKER) for (s in t.getSpans(a, b, ForegroundColorSpan::class.java)) { val i = t.getSpanStart(s); val f = t.getSpanEnd(s); val how = t.getSpanFlags(s); t.removeSpan(s); t.setSpan(s, i, f, how) }
    }
    fun look(k: Looks.Kind): Any? {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return null
        if (a == b && k in nextLooks) return nextLooks[k]
        val i = if (a == b) a - 1 else a; if (i < 0) return null
        return text.getSpans(i, i + 1, CharacterStyle::class.java).lastOrNull { Looks.value(it)?.first == k && text.getSpanStart(it) <= i && text.getSpanEnd(it) > i }?.let { Looks.value(it)!!.second }
    }
    fun change(k: Looks.Kind, x: Any?) {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return
        if (a == b) nextLooks[k] = x else dress(text, k, x, a, b)
        redo(); moved()
    }

    // ---- righe ----------------------------------------------------------------------------------------

    private class Point(v: Ui) : BulletSpan(v.dp(10), v.col.text2, v.dp(2.5f))
    private class Bar(private val v: Ui) : LeadingMarginSpan {
        override fun getLeadingMargin(before: Boolean) = v.dp(15)
        override fun drawLeadingMargin(k: Canvas, p: Paint, x: Int, dir: Int, up: Int, base: Int, down: Int, t: CharSequence?, a: Int, b: Int, before: Boolean, l: Layout?) { val c = p.color; p.color = v.col.borderStrong; k.drawRect(x.toFloat(), up.toFloat(), (x + dir * v.dp(3)).toFloat(), down.toFloat(), p); p.color = c }
    }
    private class NumberOf(private val v: Ui) : LeadingMarginSpan {
        var n = 1
        override fun getLeadingMargin(before: Boolean) = v.dp(26)
        override fun drawLeadingMargin(k: Canvas, p: Paint, x: Int, dir: Int, up: Int, base: Int, down: Int, t: CharSequence?, a: Int, b: Int, before: Boolean, l: Layout?) { if (before && (t as? Spanned)?.getSpanStart(this) == a) k.drawText("$n.", x.toFloat(), base.toFloat(), p) }
    }
    private fun perform(r: Row): Any = when (r) { Row.POINTS -> Point(v); Row.NUMBERS -> NumberOf(v); Row.QUOTATION -> Bar(v) }
    private fun rows(t: CharSequence, a: Int, b: Int): List<IntRange> {
        val l = ArrayList<IntRange>(); var i = if (a == 0) 0 else TextUtils.lastIndexOf(t, '\n', a - 1) + 1
        while (true) { val f = TextUtils.indexOf(t, '\n', i).let { if (it < 0) t.length else it }; l += i..f; if (f >= b || f >= t.length) return l; i = f + 1 }
    }
    private fun of(t: Spanned, r: IntRange) = t.getSpans(r.first, r.last, LeadingMarginSpan::class.java).filter { t.getSpanStart(it) <= r.last && t.getSpanEnd(it) >= r.first && (t.getSpanStart(it) in r || t.getSpanEnd(it) > r.first) && what(it) != null }
    private fun what(x: Any): Row? = when (x) { is NumberOf -> Row.NUMBERS; is Bar -> Row.QUOTATION; is BulletSpan -> Row.POINTS; is QuoteSpan -> Row.QUOTATION; else -> null }
    fun mailRow(): Row? { val a = selectionStart; if (a < 0) return null; return of(text, rows(text, a, a)[0]).firstNotNullOfOrNull(::what) }
    fun change(r: Row) {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return
        val l = rows(text, a, b); val takeAway = l.all { x -> of(text, x).any { what(it) == r } }
        own = true
        for (x in l) { of(text, x).forEach(text::removeSpan); if (!takeAway) text.setSpan(perform(r), x.first, x.last, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
        sortOut(text); own = false; redo(); moved()
    }
    fun shape(): Looks.Shape { val a = selectionStart.coerceAtLeast(0); return TextHtml.shapeOf(text, rows(text, a, a)[0]) ?: Looks.Shape(v, Looks.Side.LEFT, 0, 0) }
    /** Alignment, indent and titles hold for whole lines. */
    fun reshape(how: (Looks.Shape) -> Looks.Shape) {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return
        for (r in rows(text, a, b)) {
            val now = TextHtml.shapeOf(text, r) ?: Looks.Shape(v, Looks.Side.LEFT, 0, 0); text.removeSpan(now); val next = how(now)
            if (!next.plain) text.setSpan(next, r.first, r.last, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        redo(); moved()
    }
    /** Each line has a shape of its own; `fresh` is where a line just begun starts: after a title one goes back to writing text. */
    private fun sortShapes(t: Spannable, fresh: Int) {
        val everyone = t.getSpans(0, t.length, Looks.Shape::class.java); if (everyone.isEmpty()) return
        val good = HashSet<Any>()
        val all = rows(t, 0, t.length); val found = all.map { TextHtml.shapeOf(t, it) }
        for ((n, r) in all.withIndex()) {
            val x = found[n] ?: found.getOrNull(n - 1)?.takeIf { r.first == fresh } ?: continue
            val back = r.first == fresh && r.first == r.last && x.title > 0
            if (!back && x !in good && t.getSpanStart(x) == r.first && t.getSpanEnd(x) == r.last) { good += x; continue }
            val y = x.with(title = if (back) 0 else x.title); if (!y.plain) { t.setSpan(y, r.first, r.last, Spanned.SPAN_INCLUSIVE_INCLUSIVE); good += y }
        }
        everyone.filter { it !in good }.forEach(t::removeSpan)
    }

    // ---- linee, foto e tabelle -------------------------------------------------------------------------

    fun line() = insert(RuleLine(v, room))
    fun photo(src: String, wide: Int? = null): Photo { val x = Photo(v, src, wide, "", room); return if (wide == null && x.wideNow > Looks.WIDTHS.last()) photo(src, Looks.WIDTHS.last()) else x }
    fun table(rows: List<List<Grid.Cell>>) = Grid(v, rows, Grid.HEAD, null, room)
    /** A picture stays in the line; the others have one of their own, with another below to go on writing. */
    fun insert(x: Thing) {
        val t = text; var a = selectionStart.coerceAtLeast(0); val b = selectionEnd.coerceAtLeast(a); own = true
        t.delete(a, b); val alone = x !is Photo
        if (alone && a > 0 && t[a - 1] != '\n') { t.insert(a, "\n"); a++ }
        t.insert(a, Thing.PLACE.toString()); t.setSpan(x, a, a + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); a++
        if (alone) { if (a == t.length || t[a] != '\n') t.insert(a, "\n"); a++ }
        sortOut(t); sortShapes(t, -1); setSelection(a); own = false; redo(); moved()
    }
    /** Another in its place, or nothing. */
    fun replace(old: Thing, x: Thing?) {
        val t = text; val a = t.getSpanStart(old); if (a < 0) return
        own = true; t.removeSpan(old); if (x == null) t.delete(a, a + 1) else t.setSpan(x, a, a + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sortOut(t); own = false; setSelection(minOf(a + 1, t.length)); redo(); moved()
    }
    @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        val r = super.onTouchEvent(e)
        if (e.action == android.view.MotionEvent.ACTION_UP && e.eventTime - e.downTime < 400) thingAt(e.x, e.y)?.let { x -> post { tapped(x) } }
        return r
    }
    private fun thingAt(x: Float, y: Float): Thing? {
        val l = layout ?: return null; val n = l.getLineForVertical((y - totalPaddingTop + scrollY).toInt()); if (y - totalPaddingTop + scrollY > l.getLineBottom(n)) return null
        val at = l.getOffsetForHorizontal(n, x - totalPaddingLeft)
        return text.getSpans((at - 1).coerceAtLeast(l.getLineStart(n)), at + 1, Thing::class.java).firstOrNull { it !is RuleLine && text.getSpanStart(it) in at - 1..at }
    }

    /** A capo in una voce vuota: l'elenco finisce. */
    private fun headOf(t: Editable): Boolean {
        val before = if (from == 0) 0 else TextUtils.lastIndexOf(t, '\n', from - 1) + 1
        if (before != from) return false
        val s = t.getSpans(from, from + 1, LeadingMarginSpan::class.java).filter { t.getSpanStart(it) == from && what(it) != null }
        if (s.isEmpty()) return false
        s.forEach(t::removeSpan); t.delete(from, from + 1); return true
    }
    /** Ogni riga ha il suo segno, uno solo, e i numeri vanno in fila. `fresh`: where a line just begun starts, which goes on with the list of the one above. */
    private fun sortOut(t: Spannable, fresh: Int = -1) {
        val everyone = t.getSpans(0, t.length, LeadingMarginSpan::class.java).filter { what(it) != null }; if (everyone.isEmpty()) return
        val forWhom = everyone.map { Triple(it, t.getSpanStart(it), t.getSpanEnd(it)) }.sortedBy { it.second }
        var n = 0; var above: Row? = null
        for (r in rows(t, 0, t.length)) {
            val here = forWhom.filter { (_, a, b) -> a <= r.last && b >= r.first && (a >= r.first || b > r.first || a == b) }
            val k = here.firstNotNullOfOrNull { what(it.first) } ?: above.takeIf { r.first == fresh }; above = k
            if (k == null) { n = 0; continue }
            val already = here.firstOrNull { (x, a, b) -> a == r.first && b == r.last && (x is Point || x is NumberOf || x is Bar) }?.first
            val x = already ?: perform(k).also { t.setSpan(it, r.first, r.last, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
            goodOnes += x
            if (x is NumberOf) { n++; x.n = n } else n = 0
        }
        everyone.filter { it !in goodOnes }.forEach(t::removeSpan); goodOnes.clear()
    }
    private val goodOnes = HashSet<Any>()
    private fun redo() { requestLayout(); invalidate() }

    fun linkUp(u: String) {
        var a = selectionStart.coerceAtLeast(0); var b = selectionEnd.coerceAtLeast(a)
        if (a == b) { text.insert(a, u); b = a + u.length }
        text.getSpans(a, b, URLSpan::class.java).forEach(text::removeSpan)
        text.setSpan(URLSpan(u), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); setSelection(b)
    }
    fun cleanUp() {
        var a = selectionStart.coerceAtLeast(0); var b = selectionEnd.coerceAtLeast(a)
        if (a == b) { val r = rows(text, a, a)[0]; a = r.first; b = r.last }
        for (k in Tick.entries) takeAway(text, k, a, b)
        for (x in text.getSpans(a, b, CharacterStyle::class.java)) if (x is URLSpan || x is ForegroundColorSpan || x is BackgroundColorSpan || x is RelativeSizeSpan || x is AbsoluteSizeSpan || x is TypefaceSpan || x is Looks.Marker) text.removeSpan(x)
        for (r in rows(text, a, b)) { of(text, r).forEach(text::removeSpan); TextHtml.shapeOf(text, r)?.let(text::removeSpan) }
        redo(); moved()
    }

    // ---- da e verso HTML ------------------------------------------------------------------------------

    /** Il testo di una bozza, che il server ha già ripulito. */
    fun openUp(html: String) { val s = page.read(html); sortOut(s); sortShapes(s, -1); own = true; setText(s); own = false }
    fun html(): String { val t: Spanned = text; return page.write(t, rows(t, 0, t.length).map { it to of(t, it).firstNotNullOfOrNull(::what) }) }
}
