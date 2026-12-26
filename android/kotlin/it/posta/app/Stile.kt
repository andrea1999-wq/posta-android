package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.text.*
import android.text.style.*
import android.widget.EditText

/** Il campo in cui si scrive un messaggio: grassetto, elenchi, citazioni e collegamenti, senza una pagina web. */
@SuppressLint("ViewConstructor")
internal class Editore(private val v: Vista) : EditText(v.c) {
    enum class Segno { GRASSETTO, CORSIVO, SOTTOLINEATO, BARRATO }
    enum class Riga { PUNTI, NUMERI, CITAZIONE }
    /** Il cursore si è mosso o il testo è cambiato: i pulsanti si aggiornano. */
    var mosso: () -> Unit = {}
    /** Da usare per la prossima lettera, scelti senza niente di selezionato. */
    private val prossimi = HashMap<Segno, Boolean>()
    private var mio = false; private var da = 0; private var fino = 0; private var pronto = false

    init {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        pronto = true
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { da = a; fino = a + c }
            override fun afterTextChanged(e: Editable) {
                if (mio) return
                mio = true
                try {
                    if (fino > da) { for ((k, si) in prossimi) if (si) metti(e, k, da, fino) else togli(e, k, da, fino) }
                    if (fino - da == 1 && e[da] == '\n') capo(e)
                    ordina(e)
                } finally { mio = false; prossimi.clear(); mosso() }
            }
        })
    }
    override fun onSelectionChanged(a: Int, b: Int) { super.onSelectionChanged(a, b); if (pronto && !mio) { prossimi.clear(); mosso() } }

    // ---- lettere --------------------------------------------------------------------------------------

    private fun e(k: Segno, x: Any) = when (k) { Segno.GRASSETTO -> x is StyleSpan && x.style and Typeface.BOLD != 0; Segno.CORSIVO -> x is StyleSpan && x.style and Typeface.ITALIC != 0; Segno.SOTTOLINEATO -> x is UnderlineSpan; Segno.BARRATO -> x is StrikethroughSpan }
    private fun nuovo(k: Segno): Any = when (k) { Segno.GRASSETTO -> StyleSpan(Typeface.BOLD); Segno.CORSIVO -> StyleSpan(Typeface.ITALIC); Segno.SOTTOLINEATO -> UnderlineSpan(); Segno.BARRATO -> StrikethroughSpan() }
    private fun quali(t: Spanned, k: Segno, a: Int, b: Int) = t.getSpans(a, b, CharacterStyle::class.java).filter { e(k, it) && t.getSpanFlags(it) and Spanned.SPAN_COMPOSING == 0 }
    private fun metti(t: Spannable, k: Segno, a: Int, b: Int) { if (b > a) { togli(t, k, a, b); t.setSpan(nuovo(k), a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE) } }
    private fun togli(t: Spannable, k: Segno, a: Int, b: Int) {
        for (x in quali(t, k, a, b)) {
            val i = t.getSpanStart(x); val f = t.getSpanEnd(x); t.removeSpan(x)
            // Grassetto e corsivo insieme possono stare in un segno solo: l'altro resta.
            if (x is StyleSpan && x.style == Typeface.BOLD_ITALIC) t.setSpan(nuovo(if (k == Segno.GRASSETTO) Segno.CORSIVO else Segno.GRASSETTO), i, f, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            if (i < a) t.setSpan(nuovo(k), i, a, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (f > b) t.setSpan(nuovo(k), b, f, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
    }
    fun acceso(k: Segno): Boolean {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return false
        if (a != b) { var i = a; while (i < b) { if (quali(text, k, i, i + 1).none { text.getSpanStart(it) <= i && text.getSpanEnd(it) > i }) return false; i++ }; return true }
        return prossimi[k] ?: (a > 0 && quali(text, k, a - 1, a).any { text.getSpanEnd(it) >= a && text.getSpanStart(it) < a && (text.getSpanEnd(it) > a || text.getSpanFlags(it) and Spanned.SPAN_INCLUSIVE_INCLUSIVE == Spanned.SPAN_EXCLUSIVE_INCLUSIVE || text.getSpanFlags(it) == Spanned.SPAN_EXCLUSIVE_INCLUSIVE) })
    }
    fun cambia(k: Segno) {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return
        val si = !acceso(k)
        if (a == b) prossimi[k] = si else if (si) metti(text, k, a, b) else togli(text, k, a, b)
        mosso()
    }

    // ---- righe ----------------------------------------------------------------------------------------

    private class Punto(v: Vista) : BulletSpan(v.dp(10), v.col.testo2, v.dp(2.5f))
    private class Barra(private val v: Vista) : LeadingMarginSpan {
        override fun getLeadingMargin(prima: Boolean) = v.dp(15)
        override fun drawLeadingMargin(k: Canvas, p: Paint, x: Int, dir: Int, su: Int, base: Int, giu: Int, t: CharSequence?, a: Int, b: Int, prima: Boolean, l: Layout?) { val c = p.color; p.color = v.col.bordoForte; k.drawRect(x.toFloat(), su.toFloat(), (x + dir * v.dp(3)).toFloat(), giu.toFloat(), p); p.color = c }
    }
    private class Numero(private val v: Vista) : LeadingMarginSpan {
        var n = 1
        override fun getLeadingMargin(prima: Boolean) = v.dp(26)
        override fun drawLeadingMargin(k: Canvas, p: Paint, x: Int, dir: Int, su: Int, base: Int, giu: Int, t: CharSequence?, a: Int, b: Int, prima: Boolean, l: Layout?) { if (prima && (t as? Spanned)?.getSpanStart(this) == a) k.drawText("$n.", x.toFloat(), base.toFloat(), p) }
    }
    private fun fai(r: Riga): Any = when (r) { Riga.PUNTI -> Punto(v); Riga.NUMERI -> Numero(v); Riga.CITAZIONE -> Barra(v) }
    private fun righe(t: CharSequence, a: Int, b: Int): List<IntRange> {
        val l = ArrayList<IntRange>(); var i = if (a == 0) 0 else TextUtils.lastIndexOf(t, '\n', a - 1) + 1
        while (true) { val f = TextUtils.indexOf(t, '\n', i).let { if (it < 0) t.length else it }; l += i..f; if (f >= b || f >= t.length) return l; i = f + 1 }
    }
    private fun di(t: Spanned, r: IntRange) = t.getSpans(r.first, r.last, LeadingMarginSpan::class.java).filter { t.getSpanStart(it) <= r.last && t.getSpanEnd(it) >= r.first && (t.getSpanStart(it) in r || t.getSpanEnd(it) > r.first) }
    private fun che(x: Any): Riga? = when (x) { is Numero -> Riga.NUMERI; is Barra -> Riga.CITAZIONE; is BulletSpan -> Riga.PUNTI; is QuoteSpan -> Riga.CITAZIONE; else -> null }
    fun riga(): Riga? { val a = selectionStart; if (a < 0) return null; return di(text, righe(text, a, a)[0]).firstNotNullOfOrNull(::che) }
    fun cambia(r: Riga) {
        val a = selectionStart; val b = selectionEnd; if (a < 0) return
        val l = righe(text, a, b); val togli = l.all { x -> di(text, x).any { che(it) == r } }
        mio = true
        for (x in l) { di(text, x).forEach(text::removeSpan); if (!togli) text.setSpan(fai(r), x.first, x.last, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
        ordina(text); mio = false; rifai(); mosso()
    }
    /** A capo in una voce vuota: l'elenco finisce. */
    private fun capo(t: Editable) {
        val prima = if (da == 0) 0 else TextUtils.lastIndexOf(t, '\n', da - 1) + 1
        if (prima != da) return
        val s = t.getSpans(da, da + 1, LeadingMarginSpan::class.java).filter { t.getSpanStart(it) == da }
        if (s.isEmpty()) return
        s.forEach(t::removeSpan); t.delete(da, da + 1)
    }
    /** Ogni riga ha il suo segno, uno solo, e i numeri vanno in fila. */
    private fun ordina(t: Spannable) {
        val tutti = t.getSpans(0, t.length, LeadingMarginSpan::class.java); if (tutti.isEmpty()) return
        val per = tutti.map { Triple(it, t.getSpanStart(it), t.getSpanEnd(it)) }.sortedBy { it.second }
        var n = 0
        for (r in righe(t, 0, t.length)) {
            val qui = per.filter { (_, a, b) -> a <= r.last && b >= r.first && (a >= r.first || b > r.first || a == b) }
            val k = qui.firstNotNullOfOrNull { che(it.first) }
            if (k == null) { n = 0; continue }
            val gia = qui.firstOrNull { (x, a, b) -> a == r.first && b == r.last && (x is Punto || x is Numero || x is Barra) }?.first
            val x = gia ?: fai(k).also { t.setSpan(it, r.first, r.last, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
            buoni += x
            if (x is Numero) { n++; x.n = n } else n = 0
        }
        tutti.filter { it !in buoni }.forEach(t::removeSpan); buoni.clear()
    }
    private val buoni = HashSet<Any>()
    private fun rifai() { requestLayout(); invalidate() }

    fun collega(u: String) {
        var a = selectionStart.coerceAtLeast(0); var b = selectionEnd.coerceAtLeast(a)
        if (a == b) { text.insert(a, u); b = a + u.length }
        text.getSpans(a, b, URLSpan::class.java).forEach(text::removeSpan)
        text.setSpan(URLSpan(u), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); setSelection(b)
    }
    fun pulisci() {
        var a = selectionStart.coerceAtLeast(0); var b = selectionEnd.coerceAtLeast(a)
        if (a == b) { val r = righe(text, a, a)[0]; a = r.first; b = r.last }
        for (k in Segno.entries) togli(text, k, a, b)
        for (x in text.getSpans(a, b, CharacterStyle::class.java)) if (x is URLSpan || x is ForegroundColorSpan || x is BackgroundColorSpan || x is RelativeSizeSpan || x is AbsoluteSizeSpan || x is TypefaceSpan) text.removeSpan(x)
        for (r in righe(text, a, b)) di(text, r).forEach(text::removeSpan)
        rifai(); mosso()
    }

    // ---- da e verso HTML ------------------------------------------------------------------------------

    /** Il testo di una bozza, che il server ha già ripulito. */
    fun apri(html: String) {
        class Inizio
        val t = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT, null) { apre, tag, o, _ ->
            if (tag.equals("ol", true)) { if (apre) { if (o.isNotEmpty() && o.last() != '\n') o.append('\n'); o.setSpan(Inizio(), o.length, o.length, Spanned.SPAN_MARK_MARK) }
                else o.getSpans(0, o.length, Inizio::class.java).lastOrNull()?.let { m -> val a = o.getSpanStart(m); o.removeSpan(m); for (x in o.getSpans(a, o.length, BulletSpan::class.java)) { val i = o.getSpanStart(x); val f = o.getSpanEnd(x); o.removeSpan(x); if (f > i) o.setSpan(Numero(v), i, f, Spanned.SPAN_INCLUSIVE_INCLUSIVE) } } }
        }.trimEnd()
        val s = SpannableStringBuilder(t)
        // I segni letti dall'HTML finiscono sull'a capo: lì prenderebbero anche la riga dopo.
        for (x in s.getSpans(0, s.length, LeadingMarginSpan::class.java)) { val a = s.getSpanStart(x); var b = s.getSpanEnd(x); while (b > a && s[b - 1] == '\n') b--; s.removeSpan(x); che(x)?.let { k -> s.setSpan(fai(k), a, b, Spanned.SPAN_INCLUSIVE_INCLUSIVE) } }
        ordina(s); mio = true; setText(s); mio = false
    }
    fun html(): String {
        val t: Spanned = text; val o = StringBuilder(); var aperto: Riga? = null
        fun chiudi() { when (aperto) { Riga.PUNTI -> o.append("</ul>"); Riga.NUMERI -> o.append("</ol>"); Riga.CITAZIONE -> o.append("</blockquote>"); null -> {} }; aperto = null }
        for (r in righe(t, 0, t.length)) {
            val k = di(t, r).firstNotNullOfOrNull(::che)
            if (k != aperto) { chiudi(); aperto = k; when (k) { Riga.PUNTI -> o.append("<ul>"); Riga.NUMERI -> o.append("<ol>"); Riga.CITAZIONE -> o.append("<blockquote>"); null -> {} } }
            val tag = if (k == Riga.PUNTI || k == Riga.NUMERI) "li" else "div"
            o.append("<$tag>"); if (r.first == r.last) o.append("<br>") else lettere(t, r.first, r.last, o); o.append("</$tag>")
        }
        chiudi(); return o.toString()
    }
    private fun lettere(t: Spanned, a: Int, b: Int, o: StringBuilder) {
        var i = a
        while (i < b) {
            val f = t.nextSpanTransition(i, b, CharacterStyle::class.java); val apri = StringBuilder(); var chiudi = ""
            fun tag(n: String, di: String = "") { apri.append("<$n$di>"); chiudi = "</$n>$chiudi" }
            for (x in t.getSpans(i, f, CharacterStyle::class.java)) {
                // Ciò che la tastiera sottolinea mentre si scrive non è formattazione.
                if (t.getSpanFlags(x) and Spanned.SPAN_COMPOSING != 0 || t.getSpanStart(x) >= f || t.getSpanEnd(x) <= i) continue
                when (x) {
                    is StyleSpan -> { if (x.style and Typeface.BOLD != 0) tag("b"); if (x.style and Typeface.ITALIC != 0) tag("i") }
                    is UnderlineSpan -> tag("u"); is StrikethroughSpan -> tag("s"); is URLSpan -> tag("a", " href=\"" + TextUtils.htmlEncode(x.url) + "\"")
                    is ForegroundColorSpan -> tag("span", " style=\"color:#%06x\"".format(x.foregroundColor and 0xFFFFFF))
                }
            }
            o.append(apri).append(TextUtils.htmlEncode(t.substring(i, f)).replace("  ", " &nbsp;").replace("\t", "&nbsp;&nbsp; ")).append(chiudi); i = f
        }
    }
}
