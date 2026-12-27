package it.mail.app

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
    private val nextOnes = HashMap<Tick, Boolean>()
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
                    if (upTo > from) { for ((k, yes) in nextOnes) if (yes) putIn(e, k, from, upTo) else takeAway(e, k, from, upTo) }
                    if (upTo - from == 1 && e[from] == '\n') headOf(e)
                    sortOut(e)
                } finally { own = false; nextOnes.clear(); moved() }
            }
        })
    }
    override fun onSelectionChanged(a: Int, b: Int) { super.onSelectionChanged(a, b); if (ready && !own) { nextOnes.clear(); moved() } }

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
    private fun belongsTo(t: Spanned, r: IntRange) = t.getSpans(r.first, r.last, LeadingMarginSpan::class.java).filter { t.getSpanStart(it) <= r.last && t.getSpanEnd(it) >= r.first && (t.getSpanStart(it) in r || t.getSpanEnd(it) > r.first) }
    private fun what(x: Any): Row? = when (x) { is NumberOf -> Row.NUMBERS; is Bar -> Row.QUOTATION; is BulletSpan -> Row.POINTS; is QuoteSpan -> Row.QUOTATION; else -> null }
    fun mailRow(): Row? { val a = selectionStart; if (a < 0) return null; return belongsTo(text, rows(text, a, a)[0]).firstNotNullOfOrNull(::what) }
    fun change(r: Row) {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return
        val l = rows(text, a, b); val takeAway = l.all { x -> belongsTo(text, x).any { what(it) == r } }
        own = true
        for (x in l) { belongsTo(text, x).forEach(text::removeSpan); if (!takeAway) text.setSpan(perform(r), x.first, x.last, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
        sortOut(text); own = false; redo(); moved()
    }
    /** A capo in una voce vuota: l'elenco finisce. */
    private fun headOf(t: Editable) {
        val before = if (from == 0) 0 else TextUtils.lastIndexOf(t, '\n', from - 1) + 1
        if (before != from) return
        val s = t.getSpans(from, from + 1, LeadingMarginSpan::class.java).filter { t.getSpanStart(it) == from }
        if (s.isEmpty()) return
        s.forEach(t::removeSpan); t.delete(from, from + 1)
    }
    /** Ogni riga ha il suo segno, uno solo, e i numeri vanno in fila. */
    private fun sortOut(t: Spannable) {
        val everyone = t.getSpans(0, t.length, LeadingMarginSpan::class.java); if (everyone.isEmpty()) return
        val forWhom = everyone.map { Triples(it, t.getSpanStart(it), t.getSpanEnd(it)) }.sortedBy { it.second }
        var n = 0
        for (r in rows(t, 0, t.length)) {
            val here = forWhom.filter { (_, a, b) -> a <= r.last && b >= r.first && (a >= r.first || b > r.first || a == b) }
            val k = here.firstNotNullOfOrNull { what(it.first) }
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
        for (x in text.getSpans(a, b, CharacterStyle::class.java)) if (x is URLSpan || x is ForegroundColorSpan || x is BackgroundColorSpan || x is RelativeSizeSpan || x is AbsoluteSizeSpan || x is TypefaceSpan) text.removeSpan(x)
        for (r in rows(text, a, b)) belongsTo(text, r).forEach(text::removeSpan)
        redo(); moved()
    }

    // ---- da e verso HTML ------------------------------------------------------------------------------

    /** Il testo di una bozza, che il server ha già ripulito. */
    fun openUp(html: String) {
        class Start
        val t = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT, null) { opens, tag, o, _ ->
            if (tag.equals("ol", true)) { if (opens) { if (o.isNotEmpty() && o.last() != '\n') o.append('\n'); o.setSpan(Start(), o.length, o.length, Spanned.SPAN_MARK_MARK) }
                else o.getSpans(0, o.length, Start::class.java).lastOrNull()?.let { m -> val a = o.getSpanStart(m); o.removeSpan(m); for (x in o.getSpans(a, o.length, BulletSpan::class.java)) { val i = o.getSpanStart(x); val f = o.getSpanEnd(x); o.removeSpan(x); if (f > i) o.setSpan(NumberOf(v), i, f, Spanned.SPAN_INCLUSIVE_INCLUSIVE) } } }
        }.trimEnd()
        val s = SpannableStringBuilder(t)
        // I segni letti dall'HTML finiscono sull'a capo: lì prenderebbero anche la riga dopo.
        for (x in s.getSpans(0, s.length, LeadingMarginSpan::class.java)) { val a = s.getSpanStart(x); var b = s.getSpanEnd(x); while (b > a && s[b - 1] == '\n') b--; s.removeSpan(x); what(x)?.let { k -> s.setSpan(perform(k), a, b, Spanned.SPAN_INCLUSIVE_INCLUSIVE) } }
        sortOut(s); own = true; setText(s); own = false
    }
    fun html(): String {
        val t: Spanned = text; val o = StringBuilder(); var isOpen: Row? = null
        fun shut() { when (isOpen) { Row.POINTS -> o.append("</ul>"); Row.NUMBERS -> o.append("</ol>"); Row.QUOTATION -> o.append("</blockquote>"); null -> {} }; isOpen = null }
        for (r in rows(t, 0, t.length)) {
            val k = belongsTo(t, r).firstNotNullOfOrNull(::what)
            if (k != isOpen) { shut(); isOpen = k; when (k) { Row.POINTS -> o.append("<ul>"); Row.NUMBERS -> o.append("<ol>"); Row.QUOTATION -> o.append("<blockquote>"); null -> {} } }
            val tag = if (k == Row.POINTS || k == Row.NUMBERS) "li" else "div"
            o.append("<$tag>"); if (r.first == r.last) o.append("<br>") else letters(t, r.first, r.last, o); o.append("</$tag>")
        }
        shut(); return o.toString()
    }
    private fun letters(t: Spanned, a: Int, b: Int, o: StringBuilder) {
        var i = a
        while (i < b) {
            val f = t.nextSpanTransition(i, b, CharacterStyle::class.java); val openUp = StringBuilder(); var shut = ""
            fun tag(n: String, belongsTo: String = "") { openUp.append("<$n$belongsTo>"); shut = "</$n>$shut" }
            for (x in t.getSpans(i, f, CharacterStyle::class.java)) {
                // Ciò che la tastiera sottolinea mentre si scrive non è formattazione.
                if (t.getSpanFlags(x) and Spanned.SPAN_COMPOSING != 0 || t.getSpanStart(x) >= f || t.getSpanEnd(x) <= i) continue
                when (x) {
                    is StyleSpan -> { if (x.style and Typeface.BOLD != 0) tag("b"); if (x.style and Typeface.ITALIC != 0) tag("i") }
                    is UnderlineSpan -> tag("u"); is StrikethroughSpan -> tag("s"); is URLSpan -> tag("a", " href=\"" + TextUtils.htmlEncode(x.url) + "\"")
                    is ForegroundColorSpan -> tag("span", " style=\"color:#%06x\"".format(x.foregroundColor and 0xFFFFFF))
                }
            }
            o.append(openUp).append(TextUtils.htmlEncode(t.substring(i, f)).replace("  ", " &nbsp;").replace("\t", "&nbsp;&nbsp; ")).append(shut); i = f
        }
    }
}
