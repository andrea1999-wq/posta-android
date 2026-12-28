package it.posta.app

import android.content.res.ColorStateList
import android.text.*
import android.view.*
import android.widget.*
import it.posta.app.Looks.Kind
import it.posta.app.Looks.Side

/** The bar above the text: on a phone it scrolls sideways. What it does to the text is in `Editore`. */
internal class Bar(private val s: Screen, private val e: Editore, private val pickPhoto: () -> Unit) {
    private val v = s.v; private val marks = ArrayList<Pair<ImageButton, () -> Boolean>>()
    private val inner = v.row().apply { setPadding(0, v.dp(4), 0, v.dp(4)) }
    val view: View = HorizontalScrollView(s).apply { isHorizontalScrollBarEnabled = false; isFillViewport = true; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(v.dp(28)); addView(inner) }
    private val font = pick(s.tr("Carattere")) { chooseFont() }
    private val size = pick(s.tr("Grandezza del testo")) { chooseSize() }

    init {
        button(R.drawable.i_heading, s.tr("Titolo"), { e.shape().title > 0 }) { chooseTitle() }; edge()
        for ((i, n, k) in listOf(Triple(R.drawable.i_bold, s.tr("Grassetto"), Editore.Tick.BOLDFACE), Triple(R.drawable.i_italic, s.tr("Corsivo"), Editore.Tick.ITALICS), Triple(R.drawable.i_underline, s.tr("Sottolineato"), Editore.Tick.UNDERLINED), Triple(R.drawable.i_strike, s.tr("Barrato"), Editore.Tick.STRUCK))) button(i, n, { e.lit(k) }) { e.requestFocus(); e.change(k) }
        button(R.drawable.i_text_color, s.tr("Colore del testo"), { e.look(Kind.TINT) != null }) { chooseColor(s.tr("Colore del testo"), s.tr("Automatico"), Kind.TINT, Looks.TINTS) }
        button(R.drawable.i_marker, s.tr("Evidenziatore"), { e.look(Kind.MARKER) != null }) { chooseColor(s.tr("Evidenziatore"), s.tr("Nessuno"), Kind.MARKER, Looks.MARKERS) }; edge()
        button(R.drawable.i_align_left, s.tr("Allineamento"), { e.shape().side != Side.LEFT }) { chooseSide() }
        button(R.drawable.i_outdent, s.tr("Riduci il rientro"), null) { e.requestFocus(); e.reshape { it.with(indent = it.indent - 1) } }
        button(R.drawable.i_indent, s.tr("Aumenta il rientro"), null) { e.requestFocus(); e.reshape { it.with(indent = it.indent + 1) } }; edge()
        for ((i, n, k) in listOf(Triple(R.drawable.i_dots, s.tr("Elenco puntato"), Editore.Row.POINTS), Triple(R.drawable.i_numbers, s.tr("Elenco numerato"), Editore.Row.NUMBERS), Triple(R.drawable.i_quote, s.tr("Citazione"), Editore.Row.QUOTATION))) button(i, n, { e.mailRow() == k }) { e.requestFocus(); e.change(k) }
        button(R.drawable.i_link, s.tr("Link"), null) { link() }
        button(R.drawable.i_image, s.tr("Immagine nel testo"), null, pickPhoto)
        button(R.drawable.i_table, s.tr("Tabella"), null) { val put = back(); TableSheet(s, null) { rows -> put { e.insert(e.table(rows!!)) } } }
        button(R.drawable.i_line, s.tr("Linea"), null) { e.requestFocus(); e.line() }; edge()
        button(R.drawable.i_clean, s.tr("Togli formattazione"), null) { e.cleanUp() }
        e.moved = ::redraw; e.tapped = ::tapped; redraw()
    }
    private fun button(i: Int, n: String, lit: (() -> Boolean)?, perform: () -> Unit) { val b = v.glyph(i, n, inner = 18, perform = perform).apply { layoutParams = LinearLayout.LayoutParams(v.dp(40), v.dp(40)); scaleType = ImageView.ScaleType.CENTER_INSIDE; isFocusable = false }; inner.addView(b); if (lit != null) marks += b to lit }
    private fun edge() = inner.addView(View(s).apply { setBackgroundColor(v.col.border) }, spot(v.dp(1), v.dp(22), side = v.dp(4)))
    /** Says what is chosen now, and opens the others. */
    private fun pick(n: String, perform: () -> Unit) = v.caption("", 14, true, v.col.text2, rows = 1).apply {
        gravity = Gravity.CENTER; minWidth = v.dp(44); setPadding(v.dp(12), 0, v.dp(12), 0); background = v.tap(v.rounded(v.col.veil, 12), 12); contentDescription = n; accessibilityDelegate = Ui.PUSH; setOnClickListener { perform() }
        inner.addView(this, spot(CORRECT, v.dp(36)).apply { marginEnd = v.dp(6) })
    }
    private fun redraw() {
        for ((b, lit) in marks) { val yes = lit(); if (yes != b.isSelected) { b.isSelected = yes; b.imageTintList = ColorStateList.valueOf(if (yes) v.col.accent else v.col.text2); b.background = v.tap(if (yes) v.rounded(v.col.active, 12) else null, 12) } }
        val f = e.look(Kind.FONT) as String? ?: s.tr("Carattere"); if (font.text.toString() != f) font.text = f
        val n = (e.look(Kind.SIZE) as Int? ?: Looks.PLAIN).toString(); if (size.text.toString() != n) size.text = n
    }
    /** The place in the text as it is now: a sheet takes the keyboard away from it, and this gives it back before going on. */
    private fun back(): (() -> Unit) -> Unit {
        val i = e.selectionStart; val j = e.selectionEnd
        return { then -> e.requestFocus(); if (i >= 0 && j <= e.length()) e.setSelection(i, j); then() }
    }

    private fun chooseFont() {
        val put = back(); val now = e.look(Kind.FONT)
        s.choose(s.tr("Carattere"), (listOf<String?>(null) + Looks.FONTS.keys).map { n -> Screen.Entry(n ?: s.tr("Carattere normale"), chosen = n == now) { put { e.change(Kind.FONT, n) } } })
    }
    private fun chooseTitle() {
        val put = back(); val now = e.shape().title
        s.choose(s.tr("Titolo"), listOf(s.tr("Testo normale"), s.tr("Titolo grande"), s.tr("Titolo medio")).mapIndexed { n, t -> Screen.Entry(t, chosen = n == now) { put { e.reshape { it.with(title = n) } } } })
    }
    private fun chooseSide() {
        val put = back(); val now = e.shape().side
        s.choose(s.tr("Allineamento"), listOf(Triple(Side.LEFT, R.drawable.i_align_left, s.tr("Allinea a sinistra")), Triple(Side.CENTER, R.drawable.i_align_center, s.tr("Centra")), Triple(Side.RIGHT, R.drawable.i_align_right, s.tr("Allinea a destra")), Triple(Side.JUSTIFY, R.drawable.i_align_justify, s.tr("Giustifica")))
            .map { (k, i, n) -> Screen.Entry(n, i, chosen = k == now, note = if (k == Side.JUSTIFY) s.tr("Si vede così solo in chi la riceve") else null) { put { e.reshape { it.with(side = k) } } } })
    }
    /** The usual numbers, and one to type. */
    private fun number(heading: String, now: Int, usual: List<Int>, from: Int, to: Int, plain: String, done: (Int?) -> Unit) {
        val f = Sheet(s, heading); val c = v.inputField(heading, InputType.TYPE_CLASS_NUMBER).apply { setText(now.toString()); isSingleLine = true; contentDescription = heading; setSelectAllOnFocus(true) }
        fun ok(n: Int?) { f.shut(); done(n) }
        f.bodyOf.addView(c)
        f.bodyOf.addView(HorizontalScrollView(s).apply { isHorizontalScrollBarEnabled = false; addView(v.row().apply { for (n in usual) addView(v.button(n.toString(), n == now, tall = 40) { ok(n) }, spot(CORRECT).apply { marginEnd = v.dp(6) }) }) }, spot(above = v.dp(12)))
        f.push(v.button(plain, false) { ok(null) }, v.button(s.tr("Fatto")) { Looks.number(c.text.toString(), from, to)?.let(::ok) ?: f.shut() }); f.openUp()
    }
    private fun chooseSize() { val put = back(); number(s.tr("Grandezza del testo"), e.look(Kind.SIZE) as Int? ?: Looks.PLAIN, Looks.SIZES, Looks.SMALLEST, Looks.LARGEST, s.tr("Normale")) { n -> put { e.change(Kind.SIZE, n) } } }
    private fun chooseColor(heading: String, none: String, k: Kind, l: List<String>) {
        val put = back(); val f = Sheet(s, heading); val now = e.look(k) as Int?
        fun ok(c: Int?) { f.shut(); put { e.change(k, c) } }
        for (some in l.chunked(5)) f.bodyOf.addView(v.row().apply { for (h in some) { val c = Looks.color(h)!!; addView(View(s).apply { background = v.tap(v.rounded(c, 99, if (c == now) v.col.accent else v.col.borderStrong), 99); contentDescription = h; isSelected = c == now; accessibilityDelegate = Ui.PUSH; setOnClickListener { ok(c) } }, spot(v.dp(44), v.dp(44)).apply { marginEnd = v.dp(12) }) } }, spot(below = v.dp(12)))
        val other = v.inputField("#1c7ed6", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { now?.let { setText(Looks.hex(it)) }; isSingleLine = true; contentDescription = s.tr("Un altro colore") }
        f.bodyOf.addView(v.caption(s.tr("Un altro colore"), 13.5, hue = v.col.muted), spot(below = v.dp(4))); f.bodyOf.addView(other)
        f.push(v.button(none, false) { ok(null) }, v.button(s.tr("Fatto")) { val t = other.text.toString().trim(); if (t.isEmpty()) f.shut() else Looks.color(if (t.matches(Regex("[0-9a-fA-F]{6}"))) "#$t" else t)?.let(::ok) ?: s.notice(s.tr("Scrivi un colore come #1c7ed6")) }); f.openUp()
    }
    private fun link() {
        val put = back(); val f = Sheet(s, s.tr("Link")); val c = v.inputField("https://…", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { isSingleLine = true; contentDescription = s.tr("Indirizzo del link (https://…)") }
        f.bodyOf.addView(c)
        f.push(v.button(s.tr("Aggiungi")) {
            val u = c.text.toString().trim()
            if (!Regex("(https?://|mailto:).+", RegexOption.IGNORE_CASE).matches(u)) s.notice(s.tr("I link devono iniziare con https://, http:// o mailto:"))
            else { f.shut(); put { e.linkUp(u) } }
        }); f.openUp()
    }
    private fun tapped(x: Thing) {
        s.hideKeyboard()
        when (x) {
            is Photo -> number(s.tr("Larghezza dell’immagine"), x.wideNow, Looks.WIDTHS, 10, 2000, s.tr("Originale")) { n -> e.replace(x, Photo(v, x.src, n, x.alt, e.room)) }
            is Grid -> TableSheet(s, x.rows) { rows -> e.replace(x, rows?.let(x::changed)) }
            else -> {}
        }
    }
}
