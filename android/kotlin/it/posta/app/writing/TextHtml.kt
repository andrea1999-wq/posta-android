package it.posta.app

import android.graphics.Typeface
import android.text.*
import android.text.style.*
import it.posta.app.Looks.Kind
import it.posta.app.Looks.Side

/** A tag of a page the server has already cleaned. Read by hand: a picture inside an attribute can be millions of letters. */
internal class Tag(val name: String, val closes: Boolean, private val inner: String, val from: Int, val to: Int) {
    val given: Map<String, String> by lazy {
        val m = HashMap<String, String>(); var i = 0
        while (i < inner.length) {
            while (i < inner.length && (inner[i].isWhitespace() || inner[i] == '/')) i++
            val a = i; while (i < inner.length && inner[i] != '=' && !inner[i].isWhitespace()) i++
            val k = inner.substring(a, i).lowercase(); if (k.isEmpty()) { i++; continue }
            if (i >= inner.length || inner[i] != '=') { m[k] = ""; continue }
            i++; val q = inner.getOrNull(i)
            if (q == '"' || q == '\'') { val f = inner.indexOf(q, i + 1).let { if (it < 0) inner.length else it }; m[k] = plain(inner.substring(i + 1, f)); i = f + 1 }
            else { val b = i; while (i < inner.length && !inner[i].isWhitespace()) i++; m[k] = plain(inner.substring(b, i)) }
        }
        m
    }
    val style: Map<String, String> by lazy { (given["style"] ?: "").split(';').filter { ':' in it }.associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() } }
    companion object {
        /** `&amp;` back to `&`. */
        fun plain(t: String) = if ('&' in t) Html.fromHtml("<b></b>" + t.replace("<", "&lt;").replace(" ", "\u00A0"), 0).toString().replace('\u00A0', ' ') else t
        fun all(h: String) = sequence {
            var i = 0
            while (true) {
                val a = h.indexOf('<', i); if (a < 0) return@sequence
                if (h.startsWith("<!--", a)) { i = h.indexOf("-->", a).let { if (it < 0) h.length else it + 3 }; continue }
                val closes = h.getOrNull(a + 1) == '/'; val n = a + if (closes) 2 else 1; var j = n
                while (j < h.length && h[j].isLetterOrDigit()) j++
                if (j == n) { i = a + 1; continue }
                val name = h.substring(n, j).lowercase(); val inner = j; var q = ' '
                while (j < h.length && (q != ' ' || h[j] != '>')) { val c = h[j]; if (q == ' ') { if (c == '"' || c == '\'') q = c } else if (c == q) q = ' '; j++ }
                val to = (j + 1).coerceAtMost(h.length); yield(Tag(name, closes, h.substring(inner, j.coerceAtMost(h.length)), a, to)); i = to
            }
        }
    }
}

/** From the HTML of a draft to the text of the field, and back. */
internal class TextHtml(private val v: Ui, private val room: () -> Int, private val mark: (Editore.Row) -> Any) {
    private data class Ink(val bold: Boolean = false, val italic: Boolean = false, val under: Boolean = false, val struck: Boolean = false, val link: String? = null, val looks: Map<Kind, Any> = emptyMap())
    private data class Block(val row: Editore.Row? = null, val side: Side = Side.LEFT, val indent: Int = 0, val title: Int = 0)
    private class Open(val name: String, val ink: Ink, val block: Block)

    fun read(html: String): SpannableStringBuilder {
        val o = SpannableStringBuilder(); val open = ArrayList<Open>(); var ink = Ink(); var block = Block()
        // Put at the end: one that grows with the text would take in what is read after it.
        val later = ArrayList<() -> Unit>(); fun on(x: Any, a: Int, b: Int, how: Int) { later += { o.setSpan(x, a, b, how) } }
        var start = 0; var here = Block()
        fun ending() {
            here.row?.let { on(mark(it), start, o.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
            Looks.Shape(v, here.side, here.indent, here.title).let { if (!it.plain) on(it, start, o.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
        }
        fun newLine() { if (o.length == start) here = block; ending(); o.append('\n'); start = o.length; here = block }
        fun edge() { if (o.length > start) newLine() }
        fun put(t: CharSequence) { if (o.length == start) here = block; val a = o.length; o.append(t); dress(ink) { x, how -> on(x, a, a + t.length, how) } }
        fun thing(x: Thing) { val a = o.length; o.append(Thing.PLACE); o.setSpan(x, a, a + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        fun words(t: String) {
            if (t.isEmpty()) return
            var s = t.replace(Regex("[ \\t\\r\\n\\u000C]+"), " "); if (o.length == start || o.last() == ' ') s = s.trimStart(' ')
            if (s.isNotEmpty()) put(Tag.plain(s))
        }
        var last = 0; var table = -1; var deep = 0; var silent = false
        for (t in Tag.all(html)) {
            if (t.name in UNSEEN) { if (!t.closes && deep == 0) words(html.substring(last, t.from)); silent = !t.closes; if (deep == 0) last = t.to; continue }
            if (silent) continue
            if (t.name == "table") {
                if (!t.closes) { if (deep++ == 0) { words(html.substring(last, t.from)); table = t.from } }
                else if (deep > 0 && --deep == 0) { edge(); Grid.of(v, html.substring(table, t.to), room)?.let { here = block; thing(it); newLine() }; last = t.to }
                continue
            }
            if (deep > 0) continue
            words(html.substring(last, t.from)); last = t.to
            val big = t.name in BLOCKS
            if (t.closes) {
                val n = open.indexOfLast { it.name == t.name }; if (big) edge()
                if (n >= 0) { ink = open[n].ink; block = open[n].block; while (open.size > n) open.removeAt(open.size - 1) }
                continue
            }
            when (t.name) {
                "br" -> { newLine(); continue }
                "hr" -> { edge(); here = block; thing(RuleLine(v, room)); newLine(); continue }
                "img" -> { val src = t.given["src"] ?: ""; if (src.startsWith("data:image/")) { if (o.length == start) here = block; thing(Photo(v, src, (t.style["width"]?.removeSuffix("px") ?: t.given["width"])?.toFloatOrNull()?.toInt()?.takeIf { it > 0 }, t.given["alt"] ?: "", room)) }; continue }
            }
            if (big) edge()
            open += Open(t.name, ink, block); ink = inked(ink, t); if (big) block = placed(block, t)
        }
        if (deep == 0 && !silent) words(html.substring(last))
        if (o.length > start) ending()
        later.forEach { it() }
        var end = o.length; while (end > 0 && o[end - 1].isWhitespace()) end--
        // Below a table there is always a line to write in.
        if (end in 1 until o.length && o.getSpans(end - 1, end, Thing::class.java).any { it !is Photo }) end++
        o.delete(end, o.length); return o
    }
    private fun inked(i: Ink, t: Tag): Ink {
        var x = when (t.name) { "b", "strong" -> i.copy(bold = true); "i", "em" -> i.copy(italic = true); "u" -> i.copy(under = true); "s", "strike", "del" -> i.copy(struck = true); "a" -> i.copy(link = t.given["href"]?.takeIf { it.isNotBlank() } ?: i.link); else -> i }
        val l = HashMap(x.looks); val s = t.style
        s["font-weight"]?.let { x = x.copy(bold = it == "bold" || it == "bolder" || (it.toIntOrNull() ?: 0) >= 600) }; s["font-style"]?.let { x = x.copy(italic = it == "italic") }
        (s["text-decoration"] ?: s["text-decoration-line"])?.let { x = x.copy(under = x.under || "underline" in it, struck = x.struck || "line-through" in it) }
        (s["font-family"] ?: t.given["face"])?.let(Looks::font)?.let { l[Kind.FONT] = it }
        val size = s["font-size"]?.let { z -> z.takeWhile { it.isDigit() || it == '.' }.toFloatOrNull()?.let { n -> if (z.endsWith("px")) n else if (z.endsWith("pt")) n * 4 / 3 else null } } ?: t.given["size"]?.toIntOrNull()?.let { HTML_SIZES.getOrNull(it - 1)?.toFloat() }
        size?.let { l[Kind.SIZE] = Math.round(it).coerceIn(Looks.SMALLEST, Looks.LARGEST) }
        (s["background-color"] ?: s["background"])?.let(Looks::color)?.let { l[Kind.MARKER] = it }
        (s["color"] ?: t.given["color"])?.let(Looks::color)?.let { if (it != Looks.INK) l[Kind.TINT] = it }
        return x.copy(looks = l)
    }
    private fun placed(b: Block, t: Tag): Block {
        val left = Regex("(\\d+)px\\s*$").find(t.style["margin-left"] ?: t.style["margin"]?.takeIf { it.trim().split(Regex("\\s+")).size == 4 } ?: "")?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val steps = if (left < 20) 0 else ((left + 20) / 40).coerceIn(1, 9)
        val side = when ((t.style["text-align"] ?: t.given["align"] ?: if (t.name == "center") "center" else "").lowercase()) { "center" -> Side.CENTER; "right", "end" -> Side.RIGHT; "justify" -> Side.JUSTIFY; "left", "start" -> Side.LEFT; else -> b.side }
        val row = when (t.name) { "ul" -> Editore.Row.POINTS; "ol" -> Editore.Row.NUMBERS; "blockquote" -> if (steps > 0) b.row else Editore.Row.QUOTATION; else -> b.row }
        val title = when (t.name) { "h1" -> 1; "h2", "h3", "h4" -> 2; else -> b.title }
        return Block(row, side, (b.indent + steps).coerceAtMost(9), title)
    }
    private fun dress(i: Ink, put: (Any, Int) -> Unit) {
        fun on(x: Any) = put(x, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        if (i.bold) on(StyleSpan(Typeface.BOLD)); if (i.italic) on(StyleSpan(Typeface.ITALIC)); if (i.under) on(UnderlineSpan()); if (i.struck) on(StrikethroughSpan())
        for (k in Kind.entries.sortedByDescending { it == Kind.MARKER }) Looks.span(k, i.looks[k])?.let(::on)
        i.link?.let { put(URLSpan(it), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }

    /** `rows`: the lines of the text, each with its mark. */
    fun write(t: Spanned, rows: List<Pair<IntRange, Editore.Row?>>): String {
        val o = StringBuilder(); var isOpen: Editore.Row? = null
        fun shut() { when (isOpen) { Editore.Row.POINTS -> o.append("</ul>"); Editore.Row.NUMBERS -> o.append("</ol>"); Editore.Row.QUOTATION -> o.append("</blockquote>"); null -> {} }; isOpen = null }
        for ((r, k) in rows) {
            if (k != isOpen) { shut(); isOpen = k; when (k) { Editore.Row.POINTS -> o.append("<ul>"); Editore.Row.NUMBERS -> o.append("<ol>"); Editore.Row.QUOTATION -> o.append("<blockquote>"); null -> {} } }
            val s = shapeOf(t, r); val list = k == Editore.Row.POINTS || k == Editore.Row.NUMBERS
            val tag = if (list) "li" else when (s?.title) { 1 -> "h1"; 2 -> "h2"; else -> "div" }
            val style = listOfNotNull(when (s?.side) { Side.CENTER -> "text-align: center"; Side.RIGHT -> "text-align: right"; Side.JUSTIFY -> "text-align: justify"; else -> null }, s?.indent?.takeIf { it > 0 }?.let { "margin-left: ${it * 40}px" })
            val head = if (style.isEmpty()) "<$tag>" else "<$tag style=\"${style.joinToString("; ")}\">"
            // A line and a table can't stand inside a paragraph: it's closed before them.
            var i = r.first; val large = t.getSpans(r.first, r.last, Thing::class.java).filter { it !is Photo }.sortedBy(t::getSpanStart)
            for (x in large) { val a = t.getSpanStart(x); if (a > i) { o.append(head); letters(t, i, a, o); o.append("</$tag>") }; o.append(x.html()); i = a + 1 }
            if (large.isEmpty() || i < r.last) { o.append(head); if (i >= r.last) o.append("<br>") else letters(t, i, r.last, o); o.append("</$tag>") }
        }
        shut(); return o.toString()
    }
    private fun letters(t: Spanned, a: Int, b: Int, o: StringBuilder) {
        var i = a
        while (i < b) {
            val f = t.nextSpanTransition(i, b, CharacterStyle::class.java); val openUp = StringBuilder(); var shut = ""
            fun tag(n: String, of: String = "") { openUp.append("<$n$of>"); shut = "</$n>$shut" }
            val looks = HashMap<Kind, Any>(); var thing: Photo? = null
            for (x in t.getSpans(i, f, CharacterStyle::class.java)) {
                // Ciò che la tastiera sottolinea mentre si scrive non è formattazione.
                if (t.getSpanFlags(x) and Spanned.SPAN_COMPOSING != 0 || t.getSpanStart(x) >= f || t.getSpanEnd(x) <= i) continue
                when (x) {
                    is StyleSpan -> { if (x.style and Typeface.BOLD != 0) tag("b"); if (x.style and Typeface.ITALIC != 0) tag("i") }
                    is UnderlineSpan -> tag("u"); is StrikethroughSpan -> tag("s"); is URLSpan -> tag("a", " href=\"" + TextUtils.htmlEncode(x.url) + "\"")
                    is Photo -> thing = x
                    else -> Looks.value(x)?.let { looks[it.first] = it.second }
                }
            }
            val style = listOfNotNull((looks[Kind.FONT] as String?)?.let { "font-family: " + Looks.FONTS[it] }, (looks[Kind.SIZE] as Int?)?.let { "font-size: ${it}px" },
                (looks[Kind.TINT] as Int? ?: Looks.INK.takeIf { Kind.MARKER in looks })?.let { "color: " + Looks.hex(it) }, (looks[Kind.MARKER] as Int?)?.let { "background-color: " + Looks.hex(it) })
            if (style.isNotEmpty() && thing == null) tag("span", " style=\"" + TextUtils.htmlEncode(style.joinToString("; ")) + "\"")
            val said = thing?.html() ?: TextUtils.htmlEncode(t.substring(i, f).replace(Thing.PLACE.toString(), "")).replace("  ", " &nbsp;").replace("\t", "&nbsp;&nbsp; ")
            if (said.isNotEmpty()) o.append(openUp).append(said).append(shut)
            i = f
        }
    }
    companion object {
        private val UNSEEN = setOf("style", "script", "title")
        private val BLOCKS = setOf("p", "div", "li", "ul", "ol", "blockquote", "h1", "h2", "h3", "h4", "center", "pre")
        private val HTML_SIZES = listOf(10, 13, 16, 18, 24, 32, 48)
        /** How this line stands, if not in the usual way. */
        fun shapeOf(t: Spanned, r: IntRange): Looks.Shape? = t.getSpans(r.first, r.last, Looks.Shape::class.java).firstOrNull { t.getSpanStart(it) <= r.first && (t.getSpanEnd(it) > r.first || t.getSpanStart(it) == r.first && t.getSpanEnd(it) == r.first) }
    }
}
