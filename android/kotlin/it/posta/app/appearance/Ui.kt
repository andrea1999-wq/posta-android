package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.*
import android.os.Build
import android.text.*
import android.text.style.ImageSpan
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

/** I colori della schermata, gli stessi di web/src/styles/themes.css: chiaro o scuro, con la tinta scelta in Posta. */
internal class Colors(c: Context, /** For a message seen on dark while the app is light. */ alwaysDark: Boolean = false) {
    private val themeOf = if (alwaysDark) "dark" else Store.of(c).getString("tema", null)
    private val his = Themes.ALL[themeOf]?.palette ?: emptyMap()
    val dark = Themes.night(themeOf) ?: (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
    private fun two(label: String, lightMode: Long, darkness: Long) = (his[label] ?: if (dark) darkness else lightMode).toInt()
    val bottomOf = two("fondo", 0xFFF2F3F7, 0xFF000000)
    val surface = two("superficie", 0xFFFFFFFF, 0xFF1A1B1F)
    val surface2 = two("superficie2", 0xFFF4F5F9, 0xFF26272C)
    /** Lo sfondo di un foglio con dentro dei riquadri, e quello di un foglio semplice. */
    val greySheet = two("foglioGrigio", 0xFFF2F3F7, 0xFF0C0C0E)
    val sheet = two("foglio", 0xFFFFFFFF, 0xFF222328)
    /** La barra sospesa: piena, perché dietro non si può sfocare. */
    val glass = two("vetro", 0xFFFFFFFF, 0xFF26282E)
    val borderGlass = two("bordoVetro", 0xE6FFFFFF, 0x1AFFFFFF)
    val caption = two("testo", 0xFF10131A, 0xFFF3F4F8)
    val text2 = two("testo2", 0xFF454B59, 0xFFBCBFCA)
    val muted = two("tenue", 0xFF686D7C, 0xFF9195A2)
    val border = two("bordo", 0xFFE7E8EE, 0xFF2B2C32)
    val borderStrong = two("bordoForte", 0xFFCFD2DC, 0xFF40424B)
    /** Fondo di campi e pulsanti secondari. */
    val veil = two("velo", 0x21747888, 0x388C91A5)
    val takeOff = two("leva", 0xFFC9CCD6, 0xFF474A54)
    val danger = two("pericolo", 0xFFD0232E, 0xFFFF7B7B)
    val success = two("successo", 0xFF15803D, 0xFF4ADE80)
    val star = two("stella", 0xFFE09600, 0xFFFFC83D)
    val notificationOf = two("notifica", 0xFFC2570C, 0xFFFF9F5F)
    val newsletter = two("giornale", 0xFF7C4BD0, 0xFFC0A2FA)
    val person = two("persona", 0xFF0A64F0, 0xFF6AA8FF)
    /** Dove il riquadro ha lo stesso colore del fondo lo si vede dal bordo. */
    val edging = if (surface == bottomOf) border else 0
    /** Il blu è il colore di partenza: i temi con un colore loro lo cambiano, una tinta scelta vale invece ovunque. */
    private val chosen = Store.of(c).getString("accento", null).let { it != null && it != "blue" && it in TINTS }
    private val shade = TINTS[Store.of(c).getString("accento", null)] ?: TINTS.getValue("blue")
    /** Per testo e icone. */
    val accent = (his["accento"].takeIf { !chosen } ?: if (dark) shade.second else shade.first).toInt()
    /** Fondo dei pulsanti principali, sempre con testo bianco. */
    val full = (his["pieno"].takeIf { !chosen } ?: shade.first).toInt()
    /** La voce scelta: tinta leggera. */
    val active = veiled(accent, if (dark) .18f else .11f)
    /** Opaque: `quanto` of the first colour over the second. */
    fun mixed(hue: Int, below: Int, howMuch: Float): Int {
        fun m(part: (Int) -> Int) = (part(hue) * howMuch + part(below) * (1 - howMuch)).roundToInt()
        return Color.rgb(m(Color::red), m(Color::green), m(Color::blue))
    }
    /** The menu is a shade away from the list behind it. */
    val menu get() = mixed(caption, surface, if (dark) .03f else .06f)
    /** The boxes in the menu. On dark a veil of colour only looks dirty: a clean grey, and the mailbox's colour on the edge and the logo. */
    val boxOf get() = if (dark) mixed(caption, surface, .09f) else surface
    fun boxOf(mailbox: Int) = if (dark) boxOf else mixed(mailbox, surface, .10f)
    fun edge(mailbox: Int) = if (dark) mixed(mailbox, boxOf, .55f) else 0
    fun logo(mailbox: Int) = if (dark) mixed(mailbox, Color.WHITE, .65f) else text2
    fun veiled(hue: Int, howMuch: Float) = Color.argb((howMuch * 255).roundToInt(), Color.red(hue), Color.green(hue), Color.blue(hue))

    companion object {
        val TINTS = linkedMapOf("blue" to (0xFF0A64F0 to 0xFF6AA8FF), "teal" to (0xFF0F7480 to 0xFF5CC8D6), "green" to (0xFF157A3C to 0xFF5FD38A), "orange" to (0xFFBD4D08 to 0xFFFFA05C),
            "red" to (0xFFD0232E to 0xFFFF8585), "pink" to (0xFFC4257E to 0xFFFF8CC6), "purple" to (0xFF7442D0 to 0xFFBB9DFB), "graphite" to (0xFF525866 to 0xFFB4BAC8))
        const val RED = 0xFFE0323C.toInt()
    }
}

/** Piccoli aiuti per costruire le schermate senza librerie. */
internal data class SectionTab(val label: String, val glyph: Int, val hue: Int, val lacks: Boolean)
internal class Ui(val c: Context) {
    val col = Colors(c)
    fun dp(n: Number) = (n.toFloat() * c.resources.displayMetrics.density).roundToInt()
    fun rounded(hue: Int, corner: Number, border: Int = 0) = GradientDrawable().apply { setColor(hue); cornerRadius = dp(corner).toFloat(); if (border != 0) setStroke(dp(1), border) }
    /** Uno sfondo che risponde al tocco. */
    fun tap(below: Drawable?, corner: Number = 0) = RippleDrawable(ColorStateList.valueOf(col.veil), below, below ?: rounded(Color.WHITE, corner))

    fun stack(space: Number = 0, vararg children: View) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; dp(space).let { setPadding(it, it, it, it) }; children.forEach { addView(it) } }
    fun row(vararg children: View) = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; children.forEach { addView(it) } }
    fun caption(s: CharSequence, sp: Number = 15, strong: Boolean = false, hue: Int = col.caption, rows: Int = 0) = TextView(c).apply {
        text = s; textSize = sp.toFloat(); setTextColor(hue)
        if (strong) { typeface = Typeface.DEFAULT_BOLD; if (sp.toFloat() >= 20) letterSpacing = -.02f }
        if (rows > 0) { maxLines = rows; ellipsize = TextUtils.TruncateAt.END }
    }
    /** Un pulsante a capsula: pieno, grigio (`principale` falso) o senza fondo (`nudo`). */
    fun button(s: String, primary: Boolean = true, glyph: Int = 0, bare: Boolean = false, redOne: Boolean = false, tall: Number = 46, perform: () -> Unit) = TextView(c).apply {
        val shade = if (redOne && !primary) col.danger else if (bare) col.accent else if (primary) Color.WHITE else col.caption
        textSize = 15.5f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; setTextColor(shade)
        text = withIcon(s, glyph, shade); if (glyph != 0) contentDescription = s
        background = tap(if (bare) null else rounded(if (primary) (if (redOne) Colors.RED else col.full) else col.veil, 99), 99)
        setPadding(dp(18), dp(8), dp(18), dp(8)); minHeight = dp(tall)
        isFocusable = true; accessibilityDelegate = PUSH
        setOnClickListener { perform() }
    }
    fun withIcon(s: String, glyph: Int, shade: Int, measured: Number = 18): CharSequence {
        if (glyph == 0) return s
        val d = c.getDrawable(glyph)!!.mutate().apply { setTint(shade); setBounds(0, 0, dp(measured), dp(measured)) }
        return SpannableString("  $s").apply { setSpan(ImageSpan(d, ImageSpan.ALIGN_CENTER), 0, 1, 0) }
    }
    /** Come conIcona, ma il logo tiene i suoi colori. */
    private fun withLogo(s: String, logo: Int): CharSequence {
        if (logo == 0) return s
        val d = c.getDrawable(logo)!!.apply { setBounds(0, 0, dp(22), dp(22)) }
        return SpannableString("   $s").apply { setSpan(ImageSpan(d, ImageSpan.ALIGN_CENTER), 0, 1, 0) }
    }
    fun glyph(which: Int, label: String, hue: Int = col.text2, bottomOf: Int = 0, measured: Number = 42, inner: Number = 20, perform: () -> Unit) = ImageButton(c).apply {
        setImageResource(which); imageTintList = ColorStateList.valueOf(hue); contentDescription = label; tooltipText = label
        background = tap(if (bottomOf == 0) null else rounded(bottomOf, 99), 99)
        scaleType = ImageView.ScaleType.FIT_CENTER; ((dp(measured) - dp(inner)) / 2).let { setPadding(it, it, it, it) }
        layoutParams = LinearLayout.LayoutParams(dp(measured), dp(measured))
        setOnClickListener { perform() }
    }
    /** Più icone dentro la stessa capsula. */
    fun cluster(vararg icons: View, bottomOf: Int = col.surface) = row(*icons).apply { background = rounded(bottomOf, 99, if (bottomOf == col.surface) col.edging else 0); setPadding(dp(2), 0, dp(2), 0) }
    fun figure(which: Int, hue: Int, measured: Number = 20) = ImageView(c).apply { setImageResource(which); imageTintList = ColorStateList.valueOf(hue); layoutParams = LinearLayout.LayoutParams(dp(measured), dp(measured)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun inputField(help: String, kind: Int, fill: String? = null) = EditText(c).apply {
        hint = help; inputType = kind; typeface = Typeface.DEFAULT; textSize = 16f; setTextColor(col.caption); setHintTextColor(col.muted)
        background = rounded(col.veil, 16); setPadding(dp(15), dp(11), dp(15), dp(11)); minHeight = dp(48)
        if (fill != null) setAutofillHints(fill) else importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    /** La ricerca: capsula con la lente. */
    fun search(help: String, bottomOf: Int) = inputField(help, InputType.TYPE_CLASS_TEXT).apply {
        background = rounded(bottomOf, 99); isSingleLine = true; imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        setCompoundDrawablesRelative(c.getDrawable(R.drawable.i_search)!!.mutate().apply { setTint(col.muted); setBounds(0, 0, dp(18), dp(18)) }, null, null, null); compoundDrawablePadding = dp(11)
    }
    fun chosen(s: String, lit: Boolean, change: (Boolean) -> Unit) = Remover(this).apply { text = s; isChecked = lit; setOnCheckedChangeListener { _, yes -> change(yes) } }
    fun waitFor() = ProgressBar(c).apply { indeterminateTintList = ColorStateList.valueOf(col.accent) }
    fun spin() = waitFor().apply { layoutParams = spot(dp(30), dp(30), above = dp(24), below = dp(24)).apply { gravity = Gravity.CENTER_HORIZONTAL } }
    fun line(from: Number = 0) = View(c).apply { setBackgroundColor(col.border); layoutParams = spot(FULL, 1).apply { marginStart = dp(from) } }

    /** Un riquadro bianco dagli angoli tondi: uno per argomento. */
    fun tab(vararg children: View) = stack(17, *children).apply { background = rounded(col.surface, 24, col.edging); layoutParams = spot(below = dp(12)) }
    /** The colour of the labels, when the page has its own. */
    var labels: Int? = null
    fun labelOf(s: String) = caption(s, 13.5, true, labels ?: col.text2).apply { layoutParams = spot(below = dp(8)) }
    fun explain(s: CharSequence) = caption(s, 13.5, hue = col.muted).apply { setLineSpacing(0f, 1.12f); layoutParams = spot(above = dp(6)) }

    /** Fra due o tre cose, una: capsula grigia con il cursore bianco. */
    fun segmenti(choices: List<String>, rightNow: Int, choose: (Int) -> Unit): LinearLayout {
        val f = row().apply { background = rounded(col.veil, 99); dp(3).let { setPadding(it, it, it, it) } }
        fun mark(n: Int) { for (i in 0 until f.childCount) (f.getChildAt(i) as TextView).run { val yes = i == n; isSelected = yes; background = if (yes) rounded(if (col.dark) 0xFF5A5D68.toInt() else Color.WHITE, 99) else tap(null, 99); elevation = if (yes && !col.dark) dp(1).toFloat() else 0f; setTextColor(if (yes) col.caption else col.text2); typeface = if (yes) Typeface.DEFAULT_BOLD else Typeface.DEFAULT } }
        choices.forEachIndexed { i, s -> f.addView(caption(s, 14, rows = 1).apply { gravity = Gravity.CENTER; minHeight = dp(36); accessibilityDelegate = PUSH; setOnClickListener { if (!isSelected) { mark(i); choose(i) } } }, spot(0, bulk = 1f)) }
        mark(rightNow); return f
    }
    /** Two or more versions of the same thing on one row, each with its icon; the current one stands out. */
    fun versions(choices: List<Triple<String, String, Int>>, rightNow: Int, choose: (Int) -> Unit) = row().apply {
        layoutParams = spot(above = dp(6), side = dp(12), below = dp(14))
        choices.forEachIndexed { i, (label, whole, glyph) ->
            val yes = i == rightNow; val shade = if (yes) Color.WHITE else col.text2
            addView(row(figure(glyph, shade, 21), caption(label, 16, true, shade, 1).apply { layoutParams = spot(CORRECT).apply { marginStart = dp(8) } }).apply {
                gravity = Gravity.CENTER; minimumHeight = dp(58); isSelected = yes; contentDescription = whole; accessibilityDelegate = PUSH
                background = tap(rounded(if (yes) col.full else col.veil, 18), 18); setOnClickListener { choose(i) }
            }, spot(0, bulk = 1f).apply { if (i > 0) marginStart = dp(12) })
        }
    }
    /** Le linguette in alto, che scorrono di lato. */
    fun tabs(choices: List<String>, rightNow: Int, bottomOf: Int = col.surface, icons: List<Int> = emptyList(), choose: (Int) -> Unit): HorizontalScrollView {
        val f = row(); val h = HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; addView(f) }
        fun mark(n: Int) { for (i in 0 until f.childCount) (f.getChildAt(i) as TextView).run { val yes = i == n; isSelected = yes; background = tap(rounded(if (yes) col.full else bottomOf, 99, if (yes) 0 else col.edging)); (if (yes) Color.WHITE else col.text2).let { t -> setTextColor(t); icons.getOrNull(i)?.let { text = withIcon(choices[i], it, t, 17) } }; if (yes) h.post { h.smoothScrollTo(maxOf(0, left - dp(60)), 0) } } }
        choices.forEachIndexed { i, s -> f.addView(caption(s, 14.5, true, rows = 1).apply { gravity = Gravity.CENTER; minHeight = dp(38); setPadding(dp(15), 0, dp(15), 0); accessibilityDelegate = PUSH; setOnClickListener { mark(i); choose(i) } }, spot(CORRECT).apply { marginEnd = dp(7) }) }
        mark(rightNow); return h
    }
    /** The sections of the settings, in a strip that scrolls: each with its own colour, the chosen one in sight. */
    fun sectionStrip(choices: List<SectionTab>, rightNow: Int, toDo: String, /** Where the strip was before. */ from: Int, choose: (Int) -> Unit) = HorizontalScrollView(c).apply {
        isHorizontalScrollBarEnabled = false; clipToPadding = false; setPadding(dp(14), 0, dp(14), dp(12)); val line = row(); addView(line)
        choices.forEachIndexed { i, (label, glyph, hue, lacks) -> val yes = i == rightNow
            line.addView(row(sectionIcon(glyph, hue, 30), caption(label, 14.5, true, if (yes) col.caption else col.text2, 1).apply { layoutParams = spot(CORRECT).apply { marginStart = dp(9) } }).apply {
                if (lacks) addView(View(c).apply { background = rounded(col.notificationOf, 99) }, spot(dp(8), dp(8)).apply { marginStart = dp(7) })
                background = tap(rounded(if (yes) Sections.mix(hue, col.surface, if (col.dark) .34f else .2f) else col.surface, 16, if (yes) hue else col.edging), 16); isSelected = yes
                contentDescription = if (lacks) "$label. $toDo" else label; accessibilityDelegate = PUSH; minimumHeight = dp(44); setPadding(dp(7), 0, dp(14), 0); setOnClickListener { choose(i) }
            }, spot(CORRECT, dp(44)).apply { if (i > 0) marginStart = dp(7) })
        }
        val h = this
        h.addOnLayoutChangeListener(object : View.OnLayoutChangeListener { override fun onLayoutChange(x: View, a: Int, b: Int, r: Int, d: Int, e: Int, f: Int, g: Int, i: Int) {
            if (r <= a) return
            h.removeOnLayoutChangeListener(this); h.scrollTo(from, 0); line.getChildAt(rightNow)?.let { y -> h.post { h.smoothScrollTo(maxOf(0, y.left - (h.width - y.width) / 2), 0) } }
        } })
    }
    fun sectionIcon(glyph: Int, hue: Int, big: Int) = FrameLayout(c).apply { background = rounded(hue, big / 3); addView(figure(glyph, Color.WHITE), FrameLayout.LayoutParams(dp(big * .57f), dp(big * .57f), Gravity.CENTER)); layoutParams = spot(dp(big), dp(big)) }
    /** Which section one is in, and what is there. */
    fun sectionHead(label: String, about: String, glyph: Int, hue: Int) = row(sectionIcon(glyph, hue, 42), stack(0, caption(label, 18, true), caption(about, 13.5, hue = col.text2)).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = dp(13) } }).apply {
        background = rounded(Sections.mix(hue, col.surface, if (col.dark) .3f else .15f), 24); setPadding(dp(16), dp(13), dp(16), dp(13)); layoutParams = spot(below = dp(12))
    }
    /** Un campo che apre un elenco di scelte. */
    fun dropdown(rightNow: String, label: String, openUp: (TextView) -> Unit) = caption(rightNow, 16, rows = 1).apply {
        background = tap(rounded(col.veil, 14)); gravity = Gravity.CENTER_VERTICAL; minHeight = dp(46); setPadding(dp(15), 0, dp(13), 0)
        setCompoundDrawablesRelative(null, null, c.getDrawable(R.drawable.i_down)!!.mutate().apply { setTint(col.text2); setBounds(0, 0, dp(18), dp(18)) }, null)
        accessibilityDelegate = PUSH; tooltipText = label; setOnClickListener { openUp(this) }
    }
    /** Un avviso dentro una pagina, con eventuali pulsanti sotto. */
    fun note(glyph: Int, s: CharSequence, vararg push: View, hue: Int = col.text2, bottomOf: Int = col.surface2) = stack(0, row(figure(glyph, hue, 17), caption(s, 14, hue = if (hue == col.text2) col.text2 else col.caption).apply { setLineSpacing(0f, 1.08f); layoutParams = spot(0, bulk = 1f).apply { marginStart = dp(10) } })).apply {
        if (push.isNotEmpty()) addView(SideBySide(this@Ui, push.toList()), spot(above = dp(10)))
        background = rounded(bottomOf, 18); setPadding(dp(14), dp(11), dp(14), dp(11)); layoutParams = spot(below = dp(12))
    }
    /** Righe una sotto l'altra dentro lo stesso fondo grigio. */
    fun listing(rows: List<View>) = stack(0).apply { background = rounded(col.surface2, 18); layoutParams = spot(below = dp(10)); rows.forEachIndexed { i, x -> if (i > 0) addView(line()); x.setPadding(dp(14), dp(9), dp(10), dp(9)); x.minimumHeight = dp(54); addView(x, spot()) } }
    /** I servizi fra cui scegliere, due per riga. */
    fun grid(choices: List<Pair<String, () -> Unit>>, /** Accanto ai primi nomi; 0 se manca. */ logos: List<Int> = emptyList()) = stack(0).apply { choices.chunked(2).forEachIndexed { which, r -> addView(row().apply { layoutParams = spot(below = dp(8))
        r.forEachIndexed { i, (n, f) -> addView(caption(withLogo(n, logos.getOrElse(which * 2 + i) { 0 }), 15, true, rows = 2).apply { gravity = Gravity.CENTER; minHeight = dp(54); setPadding(dp(8), dp(4), dp(8), dp(4)); contentDescription = n; background = tap(rounded(col.surface, 18, col.edging)); accessibilityDelegate = PUSH; setOnClickListener { f() } }, spot(0, bulk = 1f).apply { marginStart = if (i > 0) dp(8) else 0 }) }
        if (r.size == 1) addView(View(c), spot(0, 1, 1f).apply { marginStart = dp(8) }) }) } }
    /** I temi, due per riga, ognuno con un assaggio dei suoi colori. */
    fun themes(choices: List<Triple<String, String, Theme?>>, rightNow: String, choose: (String) -> Unit): LinearLayout {
        val c1 = stack(0); val everyone = ArrayList<Pair<String, View>>()
        fun mark(k: String) { for ((n, x) in everyone) { x.isSelected = n == k; x.background = tap(rounded(if (n == k) col.active else col.veil, 16, if (n == k) col.accent else 0)) } }
        choices.chunked(2).forEach { r -> c1.addView(row().apply { layoutParams = spot(below = dp(8))
            r.forEachIndexed { i, (k, label, t) ->
                val night = t?.night ?: col.dark
                fun shade(q: String, lightMode: Long, darkness: Long) = (t?.palette?.get(q) ?: if (night) darkness else lightMode).toInt()
                val sampling = row(View(c).apply { background = rounded(shade("accento", 0xFF0A64F0, 0xFF6AA8FF), 99); layoutParams = spot(dp(10), dp(10)) }).apply { gravity = Gravity.CENTER; background = rounded(shade("superficie", 0xFFFFFFFF, 0xFF1A1B1F), 99, shade("bordoForte", 0xFFCFD2DC, 0xFF40424B)); layoutParams = spot(dp(26), dp(26)) }
                addView(row(sampling, caption(label, 14.5, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = dp(10) } }).apply { minimumHeight = dp(48); setPadding(dp(12), 0, dp(8), 0); contentDescription = label; accessibilityDelegate = PUSH; everyone += k to this; setOnClickListener { mark(k); choose(k) } }, spot(0, bulk = 1f).apply { marginStart = if (i > 0) dp(8) else 0 })
            }
            if (r.size == 1) addView(View(c), spot(0, 1, 1f).apply { marginStart = dp(8) })
        }) }
        mark(rightNow); return c1
    }
    /** Una fila di pallini di colore, che va a capo. */
    fun dots(tints: List<Pair<String, Int>>, rightNow: String?, choose: (String) -> Unit): LinearLayout {
        val c1 = stack(0); val everyone = ArrayList<Pair<String, View>>()
        fun mark(k: String?) { for ((n, x) in everyone) { x.isSelected = n == k; (x as FrameLayout).getChildAt(0).visibility = if (n == k) View.VISIBLE else View.INVISIBLE } }
        tints.chunked(8).forEach { r -> c1.addView(row().apply { for ((n, t) in r) addView(FrameLayout(c).apply {
            addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), t) } }, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER)); addView(View(c).apply { background = rounded(t, 99) }, FrameLayout.LayoutParams(dp(27), dp(27), Gravity.CENTER))
            contentDescription = n; accessibilityDelegate = PUSH; everyone += n to this; setOnClickListener { mark(n); choose(n) } }, spot(0, dp(42), 1f)) }) }
        mark(rightNow); return c1
    }
    /** The colour of a mailbox or a calendar: 24 shades and a free one. `usati`: who already has which; taken ones have a dot, but stay available. As web/src/mailboxes/components/AccountColor.tsx. */
    fun palette(s: Screen, rightNow: String, used: List<Pair<String, String>>, choose: (String) -> Unit): LinearLayout {
        val c1 = stack(0); var chosenOne = rightNow.lowercase()
        fun who(t: String) = used.filter { Tints.isValid(it.first) && Tints.isValid(t) && Tints.distance(it.first, t) < Tints.SIMILAR }.joinToString(", ") { it.second }
        fun redraw() {
            c1.removeAllViews()
            val free = chosenOne !in COLORS && Tints.isValid(chosenOne)
            val choices: List<String?> = COLORS + null
            choices.chunked(7).forEach { r -> c1.addView(row().apply {
                for (t in r) {
                    val of = if (t == null) "" else who(t); val his = if (t == null) free else t == chosenOne
                    addView(FrameLayout(c).apply {
                        if (his) addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), Color.parseColor(chosenOne)) } }, FrameLayout.LayoutParams(dp(37), dp(37), Gravity.CENTER))
                        if (t == null && !free) addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), col.muted, dp(4).toFloat(), dp(3).toFloat()) } }, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
                        else addView(View(c).apply { background = rounded(Color.parseColor(t ?: chosenOne), 99) }, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
                        if (t == null) addView(figure(R.drawable.i_plus, if (free) Color.WHITE else col.muted, 15), FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER))
                        if (of.isNotEmpty() && !his) addView(View(c).apply { background = rounded(Color.WHITE, 99, 0x40000000) }, FrameLayout.LayoutParams(dp(9), dp(9), Gravity.CENTER))
                        contentDescription = if (t == null) s.tr("Un altro colore") else if (of.isNotEmpty()) t + ". " + s.tr("Già di {0}", of) else t
                        isSelected = his; accessibilityDelegate = PUSH
                        setOnClickListener { if (t != null) { chosenOne = t; choose(t); redraw() } else moreOf(s, chosenOne) { chosenOne = it; choose(it); redraw() } }
                    }, spot(0, dp(42), 1f))
                }
                repeat(7 - r.size) { addView(View(c), spot(0, 1, 1f)) }
            }) }
            val similar = who(chosenOne)
            if (similar.isNotEmpty()) c1.addView(explain(s.tr("Somiglia al colore di {0}. Puoi tenerlo lo stesso.", similar)))
            else if (used.isNotEmpty()) c1.addView(explain(s.tr("I colori col puntino sono già di un’altra casella.")))
        }
        redraw(); return c1
    }
    /** A free colour: hue, saturation and brightness. */
    private fun moreOf(s: Screen, rightNow: String, done: (String) -> Unit) {
        val f = Sheet(s, s.tr("Un altro colore")); val hsv = FloatArray(3); Color.colorToHSV(if (Tints.isValid(rightNow)) Color.parseColor(rightNow) else BLU, hsv)
        val tryOut = View(c).apply { layoutParams = spot(FULL, dp(56), below = dp(14)) }
        fun reveal() { tryOut.background = rounded(Color.HSVToColor(hsv), 18) }
        f.bodyOf.addView(tryOut); reveal()
        for ((i, n, ending) in listOf(Triple(0, s.tr("Tonalità"), 360), Triple(1, s.tr("Intensità"), 100), Triple(2, s.tr("Luminosità"), 100))) {
            f.bodyOf.addView(labelOf(n))
            f.bodyOf.addView(SeekBar(c).apply { max = ending; progress = (hsv[i] * if (i == 0) 1 else 100).roundToInt(); contentDescription = n; progressTintList = ColorStateList.valueOf(col.accent); thumbTintList = ColorStateList.valueOf(col.accent)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(x: SeekBar?, p: Int, from: Boolean) { hsv[i] = if (i == 0) p.toFloat() else p / 100f; reveal() }; override fun onStartTrackingTouch(x: SeekBar?) {}; override fun onStopTrackingTouch(x: SeekBar?) {} }) }, spot(FULL, dp(44), below = dp(6)))
        }
        f.push(button(s.tr("Annulla"), false) { f.shut() }, button(s.tr("Scegli")) { f.shut(); done("#%06x".format(Color.HSVToColor(hsv) and 0xFFFFFF)) }); f.openUp()
    }
    /** Pagina vuota: una figura, una riga e, se serve, cosa fare. */
    fun emptyOne(glyph: Int, s: String, vararg below: View) = stack(28, figure(glyph, col.veiled(col.muted, .55f), 40), caption(s, 15, hue = col.muted).apply { gravity = Gravity.CENTER; layoutParams = spot(above = dp(14), below = dp(16)) }, *below).apply { gravity = Gravity.CENTER; layoutParams = spot() }

    companion object {
        const val BLU = 0xFF0A64F0.toInt()
        /** I colori proposti per caselle e calendari. */
        val COLORS get() = Tints.COLORS
        val PUSH = object : View.AccessibilityDelegate() { override fun onInitializeAccessibilityNodeInfo(v: View, i: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, i); i.className = Button::class.java.name } }
    }
}

/** L'interruttore tondo: testo a sinistra, leva a destra. */
@SuppressLint("ViewConstructor")
internal class Remover(private val v: Ui) : CompoundButton(v.c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var place = 0f; private var animateIt: android.animation.ValueAnimator? = null
    init { background = null; textSize = 16f; isAllCaps = false; typeface = Typeface.DEFAULT; stateListAnimator = null; setTextColor(v.col.caption); gravity = Gravity.START or Gravity.CENTER_VERTICAL; minHeight = v.dp(44); minimumHeight = v.dp(44); setPadding(0, 0, v.dp(64), 0); isClickable = true; isFocusable = true }
    override fun getAccessibilityClassName(): CharSequence = Switch::class.java.name
    override fun setChecked(yes: Boolean) {
        val before = isChecked; super.setChecked(yes); val a = if (yes) 1f else 0f
        animateIt?.cancel()
        if (before != yes && isLaidOut) animateIt = android.animation.ValueAnimator.ofFloat(place, a).apply { duration = 160; addUpdateListener { place = it.animatedValue as Float; invalidate() }; start() } else { place = a; invalidate() }
    }
    override fun onDraw(k: Canvas) {
        super.onDraw(k)
        val w = v.dp(50).toFloat(); val h = v.dp(30).toFloat(); val x = width - w; val y = (height - h) / 2
        fun blend(from: Int, a: Int) = android.animation.ArgbEvaluator().evaluate(place, from, a) as Int
        p.alpha = 255; p.color = blend(v.col.takeOff, v.col.full); if (!isEnabled) p.alpha = 120
        k.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, p)
        p.color = Color.WHITE; val r = v.dp(13).toFloat()
        k.drawCircle(x + v.dp(15) + (w - v.dp(30)) * place, y + h / 2, r, p)
    }
}

/** Buttons next to each other, however big the interface is: short of room the words go on two lines, and only if a word doesn't fit one goes below the other. */
@SuppressLint("ViewConstructor")
internal class SideBySide(private val v: Ui, private val buttons: List<View>) : ViewGroup(v.c) {
    private val amid = v.dp(6)
    init { buttons.forEach { addView(it, LayoutParams(CORRECT, CORRECT)) } }
    /** Room for the longest word. */
    private fun minimum(x: View) = (x as? TextView)?.let { t -> t.text.split(' ').maxOf { Math.ceil(t.paint.measureText(it).toDouble()).toInt() } + t.paddingLeft + t.paddingRight + 2 } ?: x.measuredWidth
    private fun free(n: Int) = MeasureSpec.makeMeasureSpec(n, MeasureSpec.UNSPECIFIED); private fun exact(n: Int) = MeasureSpec.makeMeasureSpec(n, MeasureSpec.EXACTLY)
    private var inRow = true
    override fun onMeasure(w: Int, h: Int) {
        val wide = if (MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE / 2 else MeasureSpec.getSize(w)
        buttons.forEach { it.measure(free(0), free(0)) }
        if (buttons.sumOf { it.measuredWidth } + amid * (buttons.size - 1) > wide) buttons.forEach { t -> t.setPadding(v.dp(10), t.paddingTop, v.dp(10), t.paddingBottom); (t as? TextView)?.textSize = 13.5f; t.measure(free(0), free(0)) }
        val measures = widths(buttons.map { it.measuredWidth }, buttons.map(::minimum), wide - amid * (buttons.size - 1))
        inRow = measures != null
        if (measures != null) {
            buttons.forEachIndexed { i, t -> t.measure(exact(measures[i]), free(0)) }
            val tall = buttons.maxOfOrNull { it.measuredHeight } ?: 0
            buttons.forEachIndexed { i, t -> t.measure(exact(measures[i]), exact(tall)) }
            setMeasuredDimension(resolveSize(measures.sum() + amid * (buttons.size - 1), w), tall)
        } else {
            buttons.forEach { it.measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.AT_MOST), free(0)) }
            setMeasuredDimension(resolveSize(buttons.maxOf { it.measuredWidth }, w), buttons.sumOf { it.measuredHeight } + amid * (buttons.size - 1))
        }
    }
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var x = 0; var y = 0
        for (k in buttons) { k.layout(x, y, x + k.measuredWidth, y + k.measuredHeight); if (inRow) x += k.measuredWidth + amid else y += k.measuredHeight + amid }
    }
    companion object {
        /** How wide each one is: as it likes if there's room, otherwise its longest word and a share of the rest; null if not even that fits. */
        fun widths(wanted: List<Int>, leastOnes: List<Int>, wide: Int): List<Int>? {
            if (wanted.sum() <= wide) return wanted
            val base = leastOnes.zip(wanted) { m, q -> minOf(m, q) }; val remainder = wide - base.sum()
            if (remainder < 0) return null
            val askedAll = wanted.zip(base) { q, m -> q - m }; val everyone = askedAll.sum().coerceAtLeast(1)
            return base.zip(askedAll) { m, q -> m + (q.toLong() * remainder / everyone).toInt() }
        }
    }
}

/** Il cerchio di chi scrive: iniziali su un colore suo, o la foto se le foto sono accese. */
@SuppressLint("ViewConstructor")
internal class Avatar(private val v: Ui, private val measured: Number = 44) : View(v.c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER; textSize = v.dp(measured.toFloat() * .36f).toFloat() }
    private var letters = "?"; private var hue = 0; private var foto: Bitmap? = null; private var of = ""
    var chosenOne = false; set(x) { field = x; invalidate() }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; layoutParams = LinearLayout.LayoutParams(v.dp(measured), v.dp(measured)) }
    override fun onMeasure(w: Int, h: Int) = v.dp(measured).let { setMeasuredDimension(it, it) }
    fun putIn(x: Person?) {
        of = x?.address?.trim()?.lowercase() ?: ""; letters = initials(x); hue = hue(of); foto = null
        if (of.isNotEmpty() && Mail.prefs.optBoolean("contactPhotos")) { val forWhom = of; Foto.ask(v.c, forWhom, x?.foto) { if (of == forWhom) { foto = it; invalidate() } } }
        invalidate()
    }
    /** A user of the server: only a name, no address to look a picture up for. */
    fun called(name: String) { of = ""; letters = initials(Person(name, name)); hue = hue(name); foto = null; invalidate() }
    override fun onDraw(k: Canvas) {
        val r = width / 2f; val b = foto
        p.shader = null
        if (chosenOne) { p.color = v.col.full; k.drawCircle(r, r, r, p); val d = v.c.getDrawable(R.drawable.i_done)!!.mutate(); d.setTint(Color.WHITE); val m = (width * .28f).toInt(); d.setBounds(m, m, width - m, width - m); d.draw(k); return }
        // White behind: a transparent logo would vanish on a dark sheet.
        if (b != null) { p.color = Color.WHITE; k.drawCircle(r, r, r, p); p.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { val z = width.toFloat() / minOf(b.width, b.height); setScale(z, z); postTranslate((width - b.width * z) / 2, (width - b.height * z) / 2) }) }; k.drawCircle(r, r, r, p); return }
        p.color = hue; k.drawCircle(r, r, r, p)
        p.color = Color.WHITE; p.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0x47FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP); k.drawCircle(r, r, r, p)
        k.drawText(letters, r, r - (t.ascent() + t.descent()) / 2, t)
    }
    companion object {
        /** Come avatarColor e initials in web/src/core/util.ts: la stessa persona ha lo stesso cerchio ovunque. */
        fun hue(seed: String): Int { var h = 0; for (x in seed) h = (h * 31 + x.code) % 360; return Color.HSVToColor(floatArrayOf(h.toFloat(), .7097f, .744f)) }
        fun initials(x: Person?): String { val l = (x?.viewOf ?: "?").replace(Regex("[\"']"), "").trim().split(Regex("[\\s.@_-]+")).filter { it.isNotEmpty() }; return ((l.getOrNull(0)?.take(1) ?: "?") + (l.getOrNull(1)?.take(1) ?: "")).uppercase() }
    }
}
/** Senders' pictures: one's own server gives them. They stay in memory and, for a month, in the app's own folder, under names that don't tell whose they are. */
internal object Foto {
    private const val MONTH = 30 * 86_400_000L; private const val FILE = 2000
    private val lots = object : LinkedHashMap<String, Bitmap?>(32, .75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap?>) = size > 120 }
    private val waits = HashMap<String, ArrayList<(Bitmap?) -> Unit>>()
    /** What the lists say of each one's picture, for the places where it isn't written. */
    private val versions = HashMap<String, String>()
    fun label(of: String, version: String) = java.security.MessageDigest.getInstance("SHA-256").digest("$of $version".toByteArray()).take(16).joinToString("") { "%02x".format(it) }
    private fun folder(c: Context) = java.io.File(c.cacheDir, "foto")
    /** How long a saved picture is good. Without a version we wouldn't notice that it changed: a day. */
    fun holds(version: String?) = if (version == null) MONTH / 30 else MONTH
    /** `versione`: from the server; empty if there is no picture, null if it doesn't say (never looked up, or an older server). */
    fun ask(c: Context, of: String, version: String?, done: (Bitmap?) -> Unit) {
        if (version != null) versions[of] = version
        val which = version ?: versions[of]
        if (which == "") { done(null); return }
        val k = "$of ${which.orEmpty()}"
        if (k in lots) { done(lots[k]); return }
        if (!Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+").matches(of)) return
        waits[k]?.let { it += done; return }
        waits[k] = arrayListOf(done); val app = c.applicationContext
        Screen.THREADS.execute {
            var wrong = false; val f = java.io.File(folder(app), label(of, which ?: "?"))
            val b = try {
                val readyOne = f.takeIf { System.currentTimeMillis() - it.lastModified() < holds(which) }?.let { BitmapFactory.decodeFile(it.path) }
                readyOne ?: Api.openUp(app, "GET", "/api/avatar?email=" + Api.q(of) + if (which != null) "&v=" + Api.q(which) else "").inputStream.use { it.readBytes() }.let { d -> BitmapFactory.decodeByteArray(d, 0, d.size)?.also { save(f, d) } }
            } catch (e: Api.Failure) { null } catch (e: Exception) { wrong = true; null }
            Screen.THREAD.post { if (!wrong) lots[k] = b; waits.remove(k)?.forEach { it(b) } }
        }
    }
    /** Written aside and then renamed, so a half picture is never read. */
    private fun save(f: java.io.File, d: ByteArray) {
        try {
            val place = f.parentFile!!; place.mkdirs(); val t = java.io.File.createTempFile("nuova", null, place); t.writeBytes(d); t.renameTo(f)
            place.listFiles()?.takeIf { it.size > FILE }?.sortedBy { it.lastModified() }?.take(FILE / 8)?.forEach { it.delete() }
        } catch (e: java.io.IOException) { }
    }
    /** The pictures only: who has none is remembered, so nobody is asked twice. */
    fun lighter() { lots.values.removeAll { it != null } }
    fun forgetIt(c: Context) { lots.clear(); versions.clear(); Screen.THREADS.execute { folder(c).deleteRecursively() } }
}

internal const val FULL = ViewGroup.LayoutParams.MATCH_PARENT
internal const val CORRECT = ViewGroup.LayoutParams.WRAP_CONTENT
/** Posizione dentro una colonna o una fila; i margini sono già in pixel. */
internal fun spot(w: Int = FULL, h: Int = CORRECT, bulk: Float = 0f, above: Int = 0, side: Int = 0, below: Int = 0) = LinearLayout.LayoutParams(w, h, bulk).apply { setMargins(side, above, side, below) }
/** The thin bar on the right: it shows while scrolling and fades when it stops. In the theme's colour, since Android's own is lost on dark sheets. */
internal fun View.sideBar(v: Ui) {
    isVerticalScrollBarEnabled = true; isScrollbarFadingEnabled = true; scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY; scrollBarSize = v.dp(7)
    verticalScrollbarThumbDrawable = android.graphics.drawable.InsetDrawable(v.rounded(v.col.muted, 99), 0, 0, v.dp(3), 0)
}
