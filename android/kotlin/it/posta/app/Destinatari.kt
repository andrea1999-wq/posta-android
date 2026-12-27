package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.Rect
import android.text.*
import android.text.style.*
import android.view.MotionEvent
import android.widget.MultiAutoCompleteTextView

/** Addresses in a recipients field, as web/src/recipients.ts. */
internal object Indirizzi {
    /** Where each finished piece starts and ends, separator included: commas inside "quotes" or <angle brackets> don't count. */
    fun finiti(s: CharSequence): List<IntRange> {
        val l = ArrayList<IntRange>(); var da = 0; var virgolette = false; var angolo = false; var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                virgolette && c == '\\' -> i++
                c == '"' && !angolo -> virgolette = !virgolette
                virgolette -> {}
                c == '<' -> angolo = true
                c == '>' -> angolo = false
                !angolo && (c == ',' || c == ';' || c == '\n') -> { l += da..i; da = i + 1 }
            }
            i++
        }
        return l
    }
    /** The finished pieces not in a box yet, without the space before: that one belongs to the box of the previous address. */
    fun daChiudere(s: CharSequence, gia: List<IntRange>): List<IntRange> = finiti(s).map { p -> var a = p.first; while (a < p.last && s[a] == ' ') a++; a..p.last }.filter { p -> gia.none { it.first <= p.last && p.first <= it.last } }
    fun leggi(s: String): Persona {
        val m = Regex("\\s*(.*?)\\s*<([^<>]*)>\\s*", RegexOption.DOT_MATCHES_ALL).matchEntire(s) ?: return Persona("", s.trim())
        val n = m.groupValues[1]
        return Persona(if (n.length > 1 && n.startsWith('"') && n.endsWith('"')) n.substring(1, n.length - 1).replace(Regex("\\\\(.)"), "$1") else n, m.groupValues[2].trim())
    }
    /** The box shows only the name: touched, it shows the address, and back. */
    fun nasconde(p: Persona) = p.vista != p.indirizzo
    fun mostrato(p: Persona, indirizzo: Boolean) = if (indirizzo) p.indirizzo else p.vista
    fun valido(s: String) = Regex("[^\\s@<>,;\"]+@[^\\s@<>,;\"]+").matches(s)
    /** A space after a whole address closes it, as a comma does; inside a name it stays a space. */
    fun chiusoDaSpazio(s: String) = s.isNotEmpty() && s.last().isWhitespace() && valido(leggi(s).indirizzo)
    /** From, To, Cc and Bcc: only those with someone, and To always. */
    fun righe(da: List<Persona>, a: List<Persona>, cc: List<Persona>, ccn: List<Persona>, tr: (String) -> String): List<Pair<String, List<String>>> {
        fun l(p: List<Persona>) = p.map { if (it.nome.isBlank()) it.indirizzo else "${it.nome} <${it.indirizzo}>" }
        return listOf(tr("Da") to l(da), tr("A") to l(a).ifEmpty { listOf(tr("(nascosti)")) }, "Cc" to l(cc), tr("Ccn") to l(ccn)).filter { it.second.isNotEmpty() }
    }
    /** One address per line, with the name of the row on the left. */
    fun disegnate(v: Vista, righe: List<Pair<String, List<String>>>): CharSequence = SpannableStringBuilder().apply {
        val largo = v.dp(42)
        for ((nome, l) in righe) l.forEachIndexed { i, x ->
            if (isNotEmpty()) append("\n")
            val da = length
            if (i == 0) { append(nome); setSpan(StyleSpan(Typeface.BOLD), da, length, 0); setSpan(ForegroundColorSpan(v.col.testo2), da, length, 0) }
            append("\t").append(x)
            setSpan(TabStopSpan.Standard(largo), da, length, 0); setSpan(LeadingMarginSpan.Standard(0, largo), da, length, 0)
        }
    }
}

/**
 * A field for addresses: each finished one is drawn as a box with its own ×. The text underneath stays the plain
 * "Anna <anna@example.com>, " the server reads, so nothing else needs to know.
 */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
internal class CampoIndirizzi(private val v: Vista, c: Context) : MultiAutoCompleteTextView(c) {
    private var mio = false
    private val penna = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        setTokenizer(CommaTokenizer()); setLineSpacing(v.dp(9).toFloat(), 1f); setPadding(0, v.dp(12), 0, v.dp(8))
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable) { if (!mio) { mio = true; try { sistema(s) } finally { mio = false } } }
        })
    }
    /** What is still being written becomes a box too. */
    fun chiudi() {
        val s = text; val da = Indirizzi.finiti(s).lastOrNull()?.let { it.last + 1 } ?: 0
        if (s.substring(da).isNotBlank()) s.append(", ")
    }
    private fun riquadri(s: Editable) = s.getSpans(0, s.length, Riquadro::class.java)
    private fun sistema(s: Editable) {
        // A box with a piece deleted goes away whole.
        for (r in riquadri(s)) {
            val a = s.getSpanStart(r); val b = s.getSpanEnd(r); if (a < 0) continue
            val ora = s.substring(a, b)
            if (ora != r.scritto) { s.removeSpan(r); if (r.scritto.startsWith(ora) || r.scritto.endsWith(ora)) s.delete(a, b) }
        }
        val resto = Indirizzi.finiti(s).lastOrNull()?.let { it.last + 1 } ?: 0
        if (Indirizzi.chiusoDaSpazio(s.substring(resto))) s.replace(s.toString().trimEnd().length, s.length, ",")
        // From the last to the first, so the positions before stay good.
        for (p in Indirizzi.daChiudere(s, riquadri(s).map { s.getSpanStart(it) until s.getSpanEnd(it) }).asReversed()) {
            var fine = p.last + 1; while (fine < s.length && s[fine] == ' ') fine++
            val x = s.substring(p.first, p.last).trim()
            val scritto = if (x.isEmpty()) "" else "$x, "
            if (s.substring(p.first, fine) != scritto) s.replace(p.first, fine, scritto)
            if (x.isNotEmpty()) s.setSpan(Riquadro(scritto, Indirizzi.leggi(x)), p.first, p.first + scritto.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    override fun onFocusChanged(ha: Boolean, dove: Int, prima: Rect?) { super.onFocusChanged(ha, dove, prima); if (!ha) chiudi() }
    private var tocco: Riquadro? = null; private var tenuto = false
    private fun sotto(e: MotionEvent) = riquadri(text).find { it.tutto.contains(e.x - totalPaddingLeft + scrollX, e.y - totalPaddingTop + scrollY) }
    /** The box goes back to being text, at the end of the field, with the cursor after it. */
    private fun correggi(r: Riquadro) {
        val a = text.getSpanStart(r); val b = text.getSpanEnd(r); if (a < 0) return
        text.removeSpan(r); text.delete(a, b); chiudi()
        text.append(r.scritto.trimEnd(' ', ',')); requestFocus(); setSelection(text.length)
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(this, 0)
    }
    /** Kept pressed, a box can be corrected, name and address. */
    override fun performLongClick(): Boolean {
        val r = tocco ?: return super.performLongClick()
        tenuto = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); correggi(r); return true
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { tenuto = false; tocco = sotto(e) }
        // Already corrected: lifting the finger must not move the cursor.
        if (tenuto) { if (e.actionMasked == MotionEvent.ACTION_UP) { e.action = MotionEvent.ACTION_CANCEL; super.onTouchEvent(e) }; return true }
        val qui = if (e.actionMasked == MotionEvent.ACTION_UP && e.eventTime - e.downTime < 400) sotto(e) else null
        val r = qui?.takeIf { it.x.contains(e.x - totalPaddingLeft + scrollX, e.y - totalPaddingTop + scrollY) }
        if (qui != null && r == null && Indirizzi.nasconde(qui.p)) {
            // Put again on the same text, so its width is measured again.
            val a = text.getSpanStart(qui); val b = text.getSpanEnd(qui); qui.aperto = !qui.aperto; text.removeSpan(qui); text.setSpan(qui, a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            announceForAccessibility(Indirizzi.mostrato(qui.p, qui.aperto))
        }
        if (r != null) { e.action = MotionEvent.ACTION_CANCEL; super.onTouchEvent(e); val a = text.getSpanStart(r); val b = text.getSpanEnd(r); text.removeSpan(r); text.delete(a, b); return true }
        return super.onTouchEvent(e)
    }

    private inner class Riquadro(val scritto: String, val p: Persona) : ReplacementSpan() {
        /** Shows the address instead of the name. */
        var aperto = false
        private val nome get() = Indirizzi.mostrato(p, aperto); private val bene = Indirizzi.valido(p.indirizzo)
        /** Where the × was drawn, in the coordinates of the text. */
        val x = RectF()
        /** The whole box. */
        val tutto = RectF()
        private val croce = v.dp(28); private val bordo = v.dp(10); private val dopo = v.dp(6)
        private fun visto(q: Paint) = TextUtils.ellipsize(nome, TextPaint(q), maxOf(1, this@CampoIndirizzi.width - totalPaddingLeft - totalPaddingRight - croce - bordo - dopo).toFloat(), TextUtils.TruncateAt.END).toString()
        override fun getSize(q: Paint, t: CharSequence?, a: Int, b: Int, m: Paint.FontMetricsInt?): Int {
            if (m != null) q.getFontMetricsInt(m)
            // Before the first layout the width isn't known: the name as it is.
            return (q.measureText(if (this@CampoIndirizzi.width == 0) nome else visto(q)) + bordo + croce + dopo).toInt()
        }
        override fun draw(c: Canvas, t: CharSequence?, a: Int, b: Int, da: Float, sopra: Int, y: Int, sotto: Int, q: Paint) {
            val s = if (this@CampoIndirizzi.width == 0) nome else visto(q); val f = q.fontMetrics; val largo = q.measureText(s) + bordo + croce
            val box = RectF(da, y + f.ascent - v.dp(3), da + largo, y + f.descent + v.dp(3)); val r = v.dp(10).toFloat()
            penna.style = Paint.Style.FILL; penna.color = v.col.velo; c.drawRoundRect(box, r, r, penna)
            if (!bene) { penna.style = Paint.Style.STROKE; penna.strokeWidth = v.dp(1.5).toFloat(); penna.color = v.col.pericolo; c.drawRoundRect(box, r, r, penna) }
            c.drawText(s, da + bordo, y.toFloat(), q)
            tutto.set(box)
            x.set(box.right - croce, box.top, box.right, box.bottom)
            val k = v.dp(4).toFloat(); penna.style = Paint.Style.STROKE; penna.strokeWidth = v.dp(1.6).toFloat(); penna.color = v.col.testo2
            c.drawLine(x.centerX() - k, x.centerY() - k, x.centerX() + k, x.centerY() + k, penna); c.drawLine(x.centerX() - k, x.centerY() + k, x.centerX() + k, x.centerY() - k, penna)
        }
    }
}
