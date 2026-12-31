package it.posta.app

import android.content.res.ColorStateList
import android.text.InputType
import android.view.*
import android.widget.*

/**
 * The bar above the text: on a phone it scrolls sideways. What it does to the text is in the page
 * (`assets/writing/formatting.js`). `sign` null: no button for the signature.
 */
internal class Bar(
    private val s: Screen,
    private val e: EditorView,
    private val pickPhoto: () -> Unit,
    sign: (() -> Unit)? = null,
    assistant: (() -> Unit)? = null,
    answers: (() -> Unit)? = null,
) {
    private val v = s.v
    private val marks = ArrayList<Pair<ImageButton, () -> Boolean>>()
    private val inner = v.row().apply { setPadding(0, v.dp(4), 0, v.dp(4)) }
    private val picture = v.row().apply { setPadding(0, 0, 0, v.dp(4)) }
    private val pictureBar = sideways(picture).apply { visibility = View.GONE }
    val view: View = v.stack(0, sideways(inner), pictureBar)
    private val font = pick(s.tr("Carattere")) { chooseFont() }
    private val size = pick(s.tr("Grandezza del testo")) { chooseSize() }
    private lateinit var wide: TextView
    /** The first ones, there only once it's known that the server can do it. */
    val help = assistant?.let { first(R.drawable.i_assistant, s.tr("Assistente: scrivi o migliora il testo"), it) }
    val ready = answers?.let { first(R.drawable.i_ready, s.tr("Risposte pronte"), it) }

    private fun first(i: Int, n: String, perform: () -> Unit) =
        v.glyph(i, n, v.col.accent, v.col.veil, measured = 40, inner = 18, perform = perform).apply {
            visibility = View.GONE
            inner.addView(this, spot(v.dp(40), v.dp(40)).apply { marginEnd = v.dp(6) })
        }

    private fun its(k: String) = e.look.optString(k)

    private val pictureWide
        get() = if (e.look.isNull("image")) 0 else e.look.optInt("image")

    init {
        button(R.drawable.i_heading, s.tr("Titolo"), { its("block").startsWith("h") }) { chooseTitle() }
        edge()
        for ((i, n, k) in
            listOf(
                Triple(R.drawable.i_bold, s.tr("Grassetto"), "bold"),
                Triple(R.drawable.i_italic, s.tr("Corsivo"), "italic"),
                Triple(R.drawable.i_underline, s.tr("Sottolineato"), "underline"),
                Triple(R.drawable.i_strike, s.tr("Barrato"), "strike"),
            )) button(i, n, { e.look.optBoolean(k) }) { style(if (k == "strike") "strikeThrough" else k) }
        button(R.drawable.i_text_color, s.tr("Colore del testo"), null) {
            chooseColor(s.tr("Colore del testo"), s.tr("Automatico"), "color", Looks.TINTS)
        }
        button(R.drawable.i_marker, s.tr("Evidenziatore"), null) {
            chooseColor(s.tr("Evidenziatore"), s.tr("Nessuno"), "marker", Looks.MARKERS)
        }
        edge()
        button(
            R.drawable.i_align_left,
            s.tr("Allineamento"),
            { its("align").let { it.isNotEmpty() && it != "left" } },
        ) {
            chooseSide()
        }
        button(R.drawable.i_outdent, s.tr("Riduci il rientro"), null) { e.shape("indent", false) }
        button(R.drawable.i_indent, s.tr("Aumenta il rientro"), null) { e.shape("indent", true) }
        edge()
        for ((i, n, k) in
            listOf(
                Triple(R.drawable.i_dots, s.tr("Elenco puntato"), "insertUnorderedList"),
                Triple(R.drawable.i_numbers, s.tr("Elenco numerato"), "insertOrderedList"),
                Triple(R.drawable.i_quote, s.tr("Citazione"), "cita"),
            )) button(i, n, null) { style(k) }
        button(R.drawable.i_link, s.tr("Link"), null) { link() }
        button(R.drawable.i_image, s.tr("Immagine nel testo"), null, perform = pickPhoto)
        button(R.drawable.i_table, s.tr("Tabella"), { e.look.optBoolean("table") }) { table() }
        button(R.drawable.i_line, s.tr("Linea"), null) { e.shape("line") }
        edge()
        sign?.let { button(R.drawable.i_signature, s.tr("Firma"), null, perform = it) }
        button(R.drawable.i_clean, s.tr("Togli formattazione"), null) { style("removeFormat") }
        // What is done to the picture chosen: there only when one is.
        for ((k, i, n) in
            listOf(
                Triple("left", R.drawable.i_align_left, s.tr("A sinistra")),
                Triple("center", R.drawable.i_align_center, s.tr("Al centro")),
                Triple("right", R.drawable.i_align_right, s.tr("A destra")),
                Triple("wrapLeft", R.drawable.i_wrap_left, s.tr("A sinistra, con il testo intorno")),
                Triple("wrapRight", R.drawable.i_wrap_right, s.tr("A destra, con il testo intorno")),
            )) button(i, n, { its("place") == k }, picture) {
            e.inText()
            e.call("placePicture", k)
        }
        edge(picture)
        wide =
            pick(s.tr("Larghezza dell’immagine"), picture) {
                number(s.tr("Larghezza dell’immagine"), pictureWide, Looks.WIDTHS, 10, 2000, s.tr("Originale")) { n ->
                    e.shape("resize", n)
                }
            }
        button(R.drawable.i_text, s.tr("Descrizione"), { its("alt").isNotEmpty() }, picture) { describe() }
        button(R.drawable.i_delete, s.tr("Togli immagine"), null, picture) { e.call("removePicture") }
        e.moved = ::redraw
        redraw()
    }

    private fun sideways(x: View) =
        HorizontalScrollView(s).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(v.dp(28))
            addView(x)
        }

    private fun button(i: Int, n: String, lit: (() -> Boolean)?, where: LinearLayout = inner, perform: () -> Unit) {
        val b =
            v.glyph(i, n, inner = 18, perform = perform).apply {
                layoutParams = LinearLayout.LayoutParams(v.dp(40), v.dp(40))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                isFocusable = false
            }
        where.addView(b)
        if (lit != null) marks += b to lit
    }

    private fun edge(where: LinearLayout = inner) =
        where.addView(View(s).apply { setBackgroundColor(v.col.border) }, spot(v.dp(1), v.dp(22), side = v.dp(4)))

    /** Says what is chosen now, and opens the others. */
    private fun pick(n: String, where: LinearLayout = inner, perform: () -> Unit) =
        v.caption("", 14, true, v.col.text2, rows = 1).apply {
            gravity = Gravity.CENTER
            minWidth = v.dp(44)
            setPadding(v.dp(12), 0, v.dp(12), 0)
            background = v.tap(v.rounded(v.col.veil, 12), 12)
            contentDescription = n
            accessibilityDelegate = Ui.PUSH
            setOnClickListener { perform() }
            where.addView(this, spot(CORRECT, v.dp(36)).apply { marginEnd = v.dp(6) })
        }

    private fun redraw() {
        for ((b, lit) in marks) {
            val yes = lit()
            if (yes != b.isSelected) {
                b.isSelected = yes
                b.imageTintList = ColorStateList.valueOf(if (yes) v.col.accent else v.col.text2)
                b.background = v.tap(if (yes) v.rounded(v.col.active, 12) else null, 12)
            }
        }
        fun says(x: TextView, t: String) {
            if (x.text.toString() != t) x.text = t
        }
        says(font, its("font").ifEmpty { s.tr("Carattere") })
        says(size, sizeNow().toString())
        says(wide, "$pictureWide px")
        pictureBar.visibility = if (pictureWide > 0) View.VISIBLE else View.GONE
    }

    /** The text nobody has touched is as large as this phone wants it: in the message it has no size of its own. */
    private fun sizeNow() =
        e.look.optInt("size", 0).let {
            if (it == 0 || it == Math.round(Looks.PLAIN * Store.textScale(s) * Store.zoom(s))) Looks.PLAIN else it
        }

    private fun style(what: String, x: String? = null) {
        e.inText()
        e.call("style", what, x)
    }

    private fun chooseFont() =
        s.choose(
            s.tr("Carattere"),
            (listOf("") + Looks.FONTS).map { n ->
                Screen.Entry(n.ifEmpty { s.tr("Carattere normale") }, chosen = n == its("font")) { e.shape("font", n) }
            },
        )

    private fun chooseTitle() =
        s.choose(
            s.tr("Titolo"),
            listOf("text" to s.tr("Testo normale"), "h1" to s.tr("Titolo grande"), "h2" to s.tr("Titolo medio")).map {
                (k, t) ->
                Screen.Entry(t, chosen = k == its("block").ifEmpty { "text" }) { e.shape("block", k) }
            },
        )

    private fun chooseSide() =
        s.choose(
            s.tr("Allineamento"),
            listOf(
                    Triple("left", R.drawable.i_align_left, s.tr("Allinea a sinistra")),
                    Triple("center", R.drawable.i_align_center, s.tr("Centra")),
                    Triple("right", R.drawable.i_align_right, s.tr("Allinea a destra")),
                    Triple("justify", R.drawable.i_align_justify, s.tr("Giustifica")),
                )
                .map { (k, i, n) ->
                    Screen.Entry(n, i, chosen = k == its("align").ifEmpty { "left" }) { e.shape("align", k) }
                },
        )

    /** The usual numbers, and one to type. */
    private fun number(
        heading: String,
        now: Int,
        usual: List<Int>,
        from: Int,
        to: Int,
        plain: String,
        done: (Int?) -> Unit,
    ) {
        val f = Sheet(s, heading)
        val c = numberField(heading, now)
        fun ok(n: Int?) {
            f.shut()
            done(n)
        }
        f.body.addView(c)
        f.body.addView(
            HorizontalScrollView(s).apply {
                isHorizontalScrollBarEnabled = false
                addView(
                    v.row().apply {
                        for (n in usual) addView(
                            v.button(n.toString(), n == now, tall = 40) { ok(n) },
                            spot(CORRECT).apply { marginEnd = v.dp(6) },
                        )
                    }
                )
            },
            spot(above = v.dp(12)),
        )
        f.push(
            v.button(plain, false) { ok(null) },
            v.button(s.tr("Fatto")) { Looks.number(c.text.toString(), from, to)?.let(::ok) ?: f.shut() },
        )
        f.openUp()
    }

    private fun numberField(label: String, now: Int) =
        v.inputField(label, InputType.TYPE_CLASS_NUMBER).apply {
            setText(now.toString())
            isSingleLine = true
            contentDescription = label
            setSelectAllOnFocus(true)
        }

    private fun chooseSize() =
        number(s.tr("Grandezza del testo"), sizeNow(), Looks.SIZES, Looks.SMALLEST, Looks.LARGEST, s.tr("Normale")) { n
            ->
            e.shape("size", n)
        }

    private fun chooseColor(heading: String, none: String, k: String, l: List<String>) {
        val f = Sheet(s, heading)
        fun ok(c: String?) {
            f.shut()
            e.shape(k, c)
        }
        for (some in l.chunked(5)) f.body.addView(
            v.row().apply {
                for (h in some) addView(
                    View(s).apply {
                        background = v.tap(v.rounded(Looks.shade(h), 99, v.col.borderStrong), 99)
                        contentDescription = h
                        accessibilityDelegate = Ui.PUSH
                        setOnClickListener { ok(h) }
                    },
                    spot(v.dp(44), v.dp(44)).apply { marginEnd = v.dp(12) },
                )
            },
            spot(below = v.dp(12)),
        )
        val other =
            v.inputField("#1c7ed6", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply {
                isSingleLine = true
                contentDescription = s.tr("Un altro colore")
            }
        f.body.addView(v.caption(s.tr("Un altro colore"), 13.5, hue = v.col.muted), spot(below = v.dp(4)))
        f.body.addView(other)
        f.push(
            v.button(none, false) { ok(null) },
            v.button(s.tr("Fatto")) {
                val t = other.text.toString().trim()
                if (t.isEmpty()) f.shut()
                else Looks.color(t)?.let(::ok) ?: s.notice(s.tr("Scrivi un colore come #1c7ed6"))
            },
        )
        f.openUp()
    }

    /** One line to write in, and what to do with it: null keeps the sheet open. */
    private fun line(heading: String, hint: String, now: String, kind: Int, yes: String, done: (String) -> Boolean) {
        val f = Sheet(s, heading)
        val c =
            v.inputField(hint, InputType.TYPE_CLASS_TEXT or kind).apply {
                setText(now)
                isSingleLine = true
                contentDescription = hint
            }
        f.body.addView(c)
        f.push(v.button(yes) { if (done(c.text.toString().trim())) f.shut() })
        f.openUp()
    }

    private fun link() =
        line(
            s.tr("Link"),
            s.tr("Indirizzo del link (https://…)"),
            "",
            InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            s.tr("Aggiungi"),
        ) { u ->
            val good = Regex("(https?://|mailto:).+", RegexOption.IGNORE_CASE).matches(u)
            if (good) style("link", u) else s.notice(s.tr("I link devono iniziare con https://, http:// o mailto:"))
            good
        }

    private fun describe() =
        line(
            s.tr("Descrizione"),
            s.tr("Descrizione, per chi non vede l’immagine"),
            its("alt"),
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            s.tr("Salva"),
        ) { t ->
            e.call("describePicture", t)
            true
        }

    /** Inside one its rows and columns change; elsewhere a new one is made. */
    private fun table() {
        if (e.look.optBoolean("table"))
            return s.choose(
                s.tr("Tabella"),
                listOf(
                        Triple("row+", R.drawable.i_plus, s.tr("Aggiungi riga")),
                        Triple("column+", R.drawable.i_plus, s.tr("Aggiungi colonna")),
                        Triple("row-", R.drawable.i_close, s.tr("Togli riga")),
                        Triple("column-", R.drawable.i_close, s.tr("Togli colonna")),
                        Triple("table-", R.drawable.i_delete, s.tr("Togli tabella")),
                    )
                    .map { (k, i, n) -> Screen.Entry(n, i, red = k == "table-") { e.shape("changeTable", k) } },
            )
        val f = Sheet(s, s.tr("Tabella"))
        val rows = numberField(s.tr("Righe"), 3)
        val columns = numberField(s.tr("Colonne"), 2)
        f.body.addView(
            v.row(
                v.stack(0, v.labelOf(s.tr("Righe")), rows).apply {
                    layoutParams = spot(0, bulk = 1f).apply { marginEnd = v.dp(10) }
                },
                v.stack(0, v.labelOf(s.tr("Colonne")), columns).apply { layoutParams = spot(0, bulk = 1f) },
            )
        )
        f.push(
            v.button(s.tr("Inserisci")) {
                val r = Looks.number(rows.text.toString(), 1, 50)
                val c = Looks.number(columns.text.toString(), 1, 20)
                f.shut()
                if (r != null && c != null) e.shape("table", r, c)
            }
        )
        f.openUp()
    }
}
