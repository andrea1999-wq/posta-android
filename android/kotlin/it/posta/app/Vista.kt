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

/** I colori della schermata, gli stessi di web/src/styles.css: chiaro o scuro, con la tinta scelta in Posta. */
internal class Colori(c: Context) {
    private val tema = Dati.di(c).getString("tema", null)
    private val suo = Temi.TUTTI[tema]?.colori ?: emptyMap()
    val scuro = Temi.notte(tema) ?: (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
    private fun due(nome: String, chiaro: Long, buio: Long) = (suo[nome] ?: if (scuro) buio else chiaro).toInt()
    val fondo = due("fondo", 0xFFF2F3F7, 0xFF000000)
    val superficie = due("superficie", 0xFFFFFFFF, 0xFF1A1B1F)
    val superficie2 = due("superficie2", 0xFFF4F5F9, 0xFF26272C)
    /** Lo sfondo di un foglio con dentro dei riquadri, e quello di un foglio semplice. */
    val foglioGrigio = due("foglioGrigio", 0xFFF2F3F7, 0xFF0C0C0E)
    val foglio = due("foglio", 0xFFFFFFFF, 0xFF222328)
    /** La barra sospesa: piena, perché dietro non si può sfocare. */
    val vetro = due("vetro", 0xFFFFFFFF, 0xFF26282E)
    val bordoVetro = due("bordoVetro", 0xE6FFFFFF, 0x1AFFFFFF)
    val testo = due("testo", 0xFF10131A, 0xFFF3F4F8)
    val testo2 = due("testo2", 0xFF454B59, 0xFFBCBFCA)
    val tenue = due("tenue", 0xFF686D7C, 0xFF9195A2)
    val bordo = due("bordo", 0xFFE7E8EE, 0xFF2B2C32)
    val bordoForte = due("bordoForte", 0xFFCFD2DC, 0xFF40424B)
    /** Fondo di campi e pulsanti secondari. */
    val velo = due("velo", 0x21747888, 0x388C91A5)
    val leva = due("leva", 0xFFC9CCD6, 0xFF474A54)
    val pericolo = due("pericolo", 0xFFD0232E, 0xFFFF7B7B)
    val successo = due("successo", 0xFF15803D, 0xFF4ADE80)
    val stella = due("stella", 0xFFE09600, 0xFFFFC83D)
    val notifica = due("notifica", 0xFFC2570C, 0xFFFF9F5F)
    val giornale = due("giornale", 0xFF7C4BD0, 0xFFC0A2FA)
    val persona = due("persona", 0xFF0A64F0, 0xFF6AA8FF)
    /** Dove il riquadro ha lo stesso colore del fondo lo si vede dal bordo. */
    val contorno = if (superficie == fondo) bordo else 0
    /** Il blu è il colore di partenza: i temi con un colore loro lo cambiano, una tinta scelta vale invece ovunque. */
    private val scelta = Dati.di(c).getString("accento", null).let { it != null && it != "blue" && it in TINTE }
    private val tinta = TINTE[Dati.di(c).getString("accento", null)] ?: TINTE.getValue("blue")
    /** Per testo e icone. */
    val accento = (suo["accento"].takeIf { !scelta } ?: if (scuro) tinta.second else tinta.first).toInt()
    /** Fondo dei pulsanti principali, sempre con testo bianco. */
    val pieno = (suo["pieno"].takeIf { !scelta } ?: tinta.first).toInt()
    /** La voce scelta: tinta leggera. */
    val attivo = velata(accento, if (scuro) .18f else .11f)
    /** Opaque: `quanto` of the first colour over the second. */
    fun mista(colore: Int, sotto: Int, quanto: Float): Int {
        fun m(parte: (Int) -> Int) = (parte(colore) * quanto + parte(sotto) * (1 - quanto)).roundToInt()
        return Color.rgb(m(Color::red), m(Color::green), m(Color::blue))
    }
    /** The menu is a shade away from the list behind it. */
    val menu get() = mista(testo, superficie, if (scuro) .03f else .06f)
    /** The boxes in the menu. On dark a veil of colour only looks dirty: a clean grey, and the mailbox's colour on the edge and the logo. */
    val riquadro get() = if (scuro) mista(testo, superficie, .09f) else superficie
    fun riquadro(casella: Int) = if (scuro) riquadro else mista(casella, superficie, .10f)
    fun orlo(casella: Int) = if (scuro) mista(casella, riquadro, .55f) else 0
    fun logo(casella: Int) = if (scuro) mista(casella, Color.WHITE, .65f) else testo2
    fun velata(colore: Int, quanto: Float) = Color.argb((quanto * 255).roundToInt(), Color.red(colore), Color.green(colore), Color.blue(colore))

    companion object {
        val TINTE = linkedMapOf("blue" to (0xFF0A64F0 to 0xFF6AA8FF), "teal" to (0xFF0F7480 to 0xFF5CC8D6), "green" to (0xFF157A3C to 0xFF5FD38A), "orange" to (0xFFBD4D08 to 0xFFFFA05C),
            "red" to (0xFFD0232E to 0xFFFF8585), "pink" to (0xFFC4257E to 0xFFFF8CC6), "purple" to (0xFF7442D0 to 0xFFBB9DFB), "graphite" to (0xFF525866 to 0xFFB4BAC8))
        const val ROSSO = 0xFFE0323C.toInt()
    }
}

/** Piccoli aiuti per costruire le schermate senza librerie. */
internal class Vista(val c: Context) {
    val col = Colori(c)
    fun dp(n: Number) = (n.toFloat() * c.resources.displayMetrics.density).roundToInt()
    fun tondo(colore: Int, raggio: Number, bordo: Int = 0) = GradientDrawable().apply { setColor(colore); cornerRadius = dp(raggio).toFloat(); if (bordo != 0) setStroke(dp(1), bordo) }
    /** Uno sfondo che risponde al tocco. */
    fun tocco(sotto: Drawable?, raggio: Number = 0) = RippleDrawable(ColorStateList.valueOf(col.velo), sotto, sotto ?: tondo(Color.WHITE, raggio))

    fun colonna(spazio: Number = 0, vararg figli: View) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; dp(spazio).let { setPadding(it, it, it, it) }; figli.forEach { addView(it) } }
    fun fila(vararg figli: View) = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; figli.forEach { addView(it) } }
    fun testo(s: CharSequence, sp: Number = 15, forte: Boolean = false, colore: Int = col.testo, righe: Int = 0) = TextView(c).apply {
        text = s; textSize = sp.toFloat(); setTextColor(colore)
        if (forte) { typeface = Typeface.DEFAULT_BOLD; if (sp.toFloat() >= 20) letterSpacing = -.02f }
        if (righe > 0) { maxLines = righe; ellipsize = TextUtils.TruncateAt.END }
    }
    /** Un pulsante a capsula: pieno, grigio (`principale` falso) o senza fondo (`nudo`). */
    fun bottone(s: String, principale: Boolean = true, icona: Int = 0, nudo: Boolean = false, rosso: Boolean = false, alto: Number = 46, fai: () -> Unit) = TextView(c).apply {
        val tinta = if (rosso && !principale) col.pericolo else if (nudo) col.accento else if (principale) Color.WHITE else col.testo
        textSize = 15.5f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; setTextColor(tinta)
        text = conIcona(s, icona, tinta); if (icona != 0) contentDescription = s
        background = tocco(if (nudo) null else tondo(if (principale) (if (rosso) Colori.ROSSO else col.pieno) else col.velo, 99), 99)
        setPadding(dp(18), dp(8), dp(18), dp(8)); minHeight = dp(alto)
        isFocusable = true; accessibilityDelegate = PULSANTE
        setOnClickListener { fai() }
    }
    fun conIcona(s: String, icona: Int, tinta: Int, misura: Number = 18): CharSequence {
        if (icona == 0) return s
        val d = c.getDrawable(icona)!!.mutate().apply { setTint(tinta); setBounds(0, 0, dp(misura), dp(misura)) }
        return SpannableString("  $s").apply { setSpan(ImageSpan(d, ImageSpan.ALIGN_CENTER), 0, 1, 0) }
    }
    /** Come conIcona, ma il logo tiene i suoi colori. */
    private fun conLogo(s: String, logo: Int): CharSequence {
        if (logo == 0) return s
        val d = c.getDrawable(logo)!!.apply { setBounds(0, 0, dp(22), dp(22)) }
        return SpannableString("   $s").apply { setSpan(ImageSpan(d, ImageSpan.ALIGN_CENTER), 0, 1, 0) }
    }
    fun icona(quale: Int, nome: String, colore: Int = col.testo2, fondo: Int = 0, misura: Number = 42, dentro: Number = 20, fai: () -> Unit) = ImageButton(c).apply {
        setImageResource(quale); imageTintList = ColorStateList.valueOf(colore); contentDescription = nome; tooltipText = nome
        background = tocco(if (fondo == 0) null else tondo(fondo, 99), 99)
        scaleType = ImageView.ScaleType.FIT_CENTER; ((dp(misura) - dp(dentro)) / 2).let { setPadding(it, it, it, it) }
        layoutParams = LinearLayout.LayoutParams(dp(misura), dp(misura))
        setOnClickListener { fai() }
    }
    /** Più icone dentro la stessa capsula. */
    fun gruppo(vararg icone: View, fondo: Int = col.superficie) = fila(*icone).apply { background = tondo(fondo, 99, if (fondo == col.superficie) col.contorno else 0); setPadding(dp(2), 0, dp(2), 0) }
    fun figura(quale: Int, colore: Int, misura: Number = 20) = ImageView(c).apply { setImageResource(quale); imageTintList = ColorStateList.valueOf(colore); layoutParams = LinearLayout.LayoutParams(dp(misura), dp(misura)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun campo(aiuto: String, tipo: Int, riempi: String? = null) = EditText(c).apply {
        hint = aiuto; inputType = tipo; typeface = Typeface.DEFAULT; textSize = 16f; setTextColor(col.testo); setHintTextColor(col.tenue)
        background = tondo(col.velo, 16); setPadding(dp(15), dp(11), dp(15), dp(11)); minHeight = dp(48)
        if (riempi != null) setAutofillHints(riempi) else importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    /** La ricerca: capsula con la lente. */
    fun cerca(aiuto: String, fondo: Int) = campo(aiuto, InputType.TYPE_CLASS_TEXT).apply {
        background = tondo(fondo, 99); isSingleLine = true; imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        setCompoundDrawablesRelative(c.getDrawable(R.drawable.i_cerca)!!.mutate().apply { setTint(col.tenue); setBounds(0, 0, dp(18), dp(18)) }, null, null, null); compoundDrawablePadding = dp(11)
    }
    fun scelta(s: String, acceso: Boolean, cambia: (Boolean) -> Unit) = Leva(this).apply { text = s; isChecked = acceso; setOnCheckedChangeListener { _, si -> cambia(si) } }
    fun aspetta() = ProgressBar(c).apply { indeterminateTintList = ColorStateList.valueOf(col.accento) }
    fun gira() = aspetta().apply { layoutParams = posto(dp(30), dp(30), sopra = dp(24), sotto = dp(24)).apply { gravity = Gravity.CENTER_HORIZONTAL } }
    fun linea(da: Number = 0) = View(c).apply { setBackgroundColor(col.bordo); layoutParams = posto(PIENO, 1).apply { marginStart = dp(da) } }

    /** Un riquadro bianco dagli angoli tondi: uno per argomento. */
    fun scheda(vararg figli: View) = colonna(17, *figli).apply { background = tondo(col.superficie, 24, col.contorno); layoutParams = posto(sotto = dp(12)) }
    fun etichetta(s: String) = testo(s, 13.5, true, col.testo2).apply { layoutParams = posto(sotto = dp(8)) }
    fun spiega(s: CharSequence) = testo(s, 13.5, colore = col.tenue).apply { setLineSpacing(0f, 1.12f); layoutParams = posto(sopra = dp(6)) }

    /** Fra due o tre cose, una: capsula grigia con il cursore bianco. */
    fun segmenti(voci: List<String>, ora: Int, scegli: (Int) -> Unit): LinearLayout {
        val f = fila().apply { background = tondo(col.velo, 99); dp(3).let { setPadding(it, it, it, it) } }
        fun segna(n: Int) { for (i in 0 until f.childCount) (f.getChildAt(i) as TextView).run { val si = i == n; isSelected = si; background = if (si) tondo(if (col.scuro) 0xFF5A5D68.toInt() else Color.WHITE, 99) else tocco(null, 99); elevation = if (si && !col.scuro) dp(1).toFloat() else 0f; setTextColor(if (si) col.testo else col.testo2); typeface = if (si) Typeface.DEFAULT_BOLD else Typeface.DEFAULT } }
        voci.forEachIndexed { i, s -> f.addView(testo(s, 14, righe = 1).apply { gravity = Gravity.CENTER; minHeight = dp(36); accessibilityDelegate = PULSANTE; setOnClickListener { if (!isSelected) { segna(i); scegli(i) } } }, posto(0, peso = 1f)) }
        segna(ora); return f
    }
    /** Two or more versions of the same thing on one row, each with its icon; the current one stands out. */
    fun versioni(voci: List<Triple<String, String, Int>>, ora: Int, scegli: (Int) -> Unit) = fila().apply {
        layoutParams = posto(sopra = dp(6), lato = dp(12), sotto = dp(14))
        voci.forEachIndexed { i, (nome, intero, icona) ->
            val si = i == ora; val tinta = if (si) Color.WHITE else col.testo2
            addView(fila(figura(icona, tinta, 21), testo(nome, 16, true, tinta, 1).apply { layoutParams = posto(GIUSTO).apply { marginStart = dp(8) } }).apply {
                gravity = Gravity.CENTER; minimumHeight = dp(58); isSelected = si; contentDescription = intero; accessibilityDelegate = PULSANTE
                background = tocco(tondo(if (si) col.pieno else col.velo, 18), 18); setOnClickListener { scegli(i) }
            }, posto(0, peso = 1f).apply { if (i > 0) marginStart = dp(12) })
        }
    }
    /** Le linguette in alto, che scorrono di lato. */
    fun linguette(voci: List<String>, ora: Int, fondo: Int = col.superficie, icone: List<Int> = emptyList(), scegli: (Int) -> Unit): HorizontalScrollView {
        val f = fila(); val h = HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; addView(f) }
        fun segna(n: Int) { for (i in 0 until f.childCount) (f.getChildAt(i) as TextView).run { val si = i == n; isSelected = si; background = tocco(tondo(if (si) col.pieno else fondo, 99, if (si) 0 else col.contorno)); (if (si) Color.WHITE else col.testo2).let { t -> setTextColor(t); icone.getOrNull(i)?.let { text = conIcona(voci[i], it, t, 17) } }; if (si) h.post { h.smoothScrollTo(maxOf(0, left - dp(60)), 0) } } }
        voci.forEachIndexed { i, s -> f.addView(testo(s, 14.5, true, righe = 1).apply { gravity = Gravity.CENTER; minHeight = dp(38); setPadding(dp(15), 0, dp(15), 0); accessibilityDelegate = PULSANTE; setOnClickListener { segna(i); scegli(i) } }, posto(GIUSTO).apply { marginEnd = dp(7) }) }
        segna(ora); return h
    }
    /** The settings' tabs: icon above, name below, all in sight. `da fare`: a dot on what is still to set up. */
    fun schede(voci: List<Triple<String, Int, Boolean>>, ora: Int, daFare: String, scegli: (Int) -> Unit) = fila().apply {
        setPadding(dp(12), 0, dp(12), dp(12))
        voci.forEachIndexed { i, (nome, icona, manca) -> val si = i == ora; val tinta = if (si) Color.WHITE else col.testo2
            addView(FrameLayout(c).apply {
                addView(colonna(0, figura(icona, tinta, 18), testo(nome, 11, true, tinta, 1).apply { gravity = Gravity.CENTER; layoutParams = posto(sopra = dp(3)); if (Build.VERSION.SDK_INT >= 26) setAutoSizeTextTypeUniformWithConfiguration(8, maxOf(9, (11 * c.resources.configuration.fontScale).roundToInt()), 1, android.util.TypedValue.COMPLEX_UNIT_DIP) }).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(PIENO, PIENO))
                if (manca) addView(View(c).apply { background = tondo(col.notifica, 99) }, FrameLayout.LayoutParams(dp(8), dp(8), Gravity.TOP or Gravity.END).apply { topMargin = dp(5); rightMargin = dp(7) })
                background = tocco(if (si) tondo(col.pieno, 18) else null, 18); isSelected = si; contentDescription = if (manca) "$nome. $daFare" else nome; accessibilityDelegate = PULSANTE; setPadding(dp(2), 0, dp(2), 0); setOnClickListener { scegli(i) }
            }, posto(0, dp(56), 1f).apply { if (i > 0) marginStart = dp(4) })
        }
    }
    /** Un campo che apre un elenco di scelte. */
    fun tendina(ora: String, nome: String, apri: (TextView) -> Unit) = testo(ora, 16, righe = 1).apply {
        background = tocco(tondo(col.velo, 14)); gravity = Gravity.CENTER_VERTICAL; minHeight = dp(46); setPadding(dp(15), 0, dp(13), 0)
        setCompoundDrawablesRelative(null, null, c.getDrawable(R.drawable.i_giu)!!.mutate().apply { setTint(col.testo2); setBounds(0, 0, dp(18), dp(18)) }, null)
        accessibilityDelegate = PULSANTE; tooltipText = nome; setOnClickListener { apri(this) }
    }
    /** Un avviso dentro una pagina, con eventuali pulsanti sotto. */
    fun nota(icona: Int, s: CharSequence, vararg pulsanti: View, colore: Int = col.testo2, fondo: Int = col.superficie2) = colonna(0, fila(figura(icona, colore, 17), testo(s, 14, colore = if (colore == col.testo2) col.testo2 else col.testo).apply { setLineSpacing(0f, 1.08f); layoutParams = posto(0, peso = 1f).apply { marginStart = dp(10) } })).apply {
        if (pulsanti.isNotEmpty()) addView(Affiancati(this@Vista, pulsanti.toList()), posto(sopra = dp(10)))
        background = tondo(fondo, 18); setPadding(dp(14), dp(11), dp(14), dp(11)); layoutParams = posto(sotto = dp(12))
    }
    /** Righe una sotto l'altra dentro lo stesso fondo grigio. */
    fun lista(righe: List<View>) = colonna(0).apply { background = tondo(col.superficie2, 18); layoutParams = posto(sotto = dp(10)); righe.forEachIndexed { i, x -> if (i > 0) addView(linea()); x.setPadding(dp(14), dp(9), dp(10), dp(9)); x.minimumHeight = dp(54); addView(x, posto()) } }
    /** I servizi fra cui scegliere, due per riga. */
    fun griglia(voci: List<Pair<String, () -> Unit>>, /** Accanto ai primi nomi; 0 se manca. */ loghi: List<Int> = emptyList()) = colonna(0).apply { voci.chunked(2).forEachIndexed { quale, r -> addView(fila().apply { layoutParams = posto(sotto = dp(8))
        r.forEachIndexed { i, (n, f) -> addView(testo(conLogo(n, loghi.getOrElse(quale * 2 + i) { 0 }), 15, true, righe = 2).apply { gravity = Gravity.CENTER; minHeight = dp(54); setPadding(dp(8), dp(4), dp(8), dp(4)); contentDescription = n; background = tocco(tondo(col.superficie, 18, col.contorno)); accessibilityDelegate = PULSANTE; setOnClickListener { f() } }, posto(0, peso = 1f).apply { marginStart = if (i > 0) dp(8) else 0 }) }
        if (r.size == 1) addView(View(c), posto(0, 1, 1f).apply { marginStart = dp(8) }) }) } }
    /** I temi, due per riga, ognuno con un assaggio dei suoi colori. */
    fun temi(voci: List<Triple<String, String, Tema?>>, ora: String, scegli: (String) -> Unit): LinearLayout {
        val c1 = colonna(0); val tutti = ArrayList<Pair<String, View>>()
        fun segna(k: String) { for ((n, x) in tutti) { x.isSelected = n == k; x.background = tocco(tondo(if (n == k) col.attivo else col.velo, 16, if (n == k) col.accento else 0)) } }
        voci.chunked(2).forEach { r -> c1.addView(fila().apply { layoutParams = posto(sotto = dp(8))
            r.forEachIndexed { i, (k, nome, t) ->
                val notte = t?.notte ?: col.scuro
                fun tinta(q: String, chiaro: Long, buio: Long) = (t?.colori?.get(q) ?: if (notte) buio else chiaro).toInt()
                val assaggio = fila(View(c).apply { background = tondo(tinta("accento", 0xFF0A64F0, 0xFF6AA8FF), 99); layoutParams = posto(dp(10), dp(10)) }).apply { gravity = Gravity.CENTER; background = tondo(tinta("superficie", 0xFFFFFFFF, 0xFF1A1B1F), 99, tinta("bordoForte", 0xFFCFD2DC, 0xFF40424B)); layoutParams = posto(dp(26), dp(26)) }
                addView(fila(assaggio, testo(nome, 14.5, true, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = dp(10) } }).apply { minimumHeight = dp(48); setPadding(dp(12), 0, dp(8), 0); contentDescription = nome; accessibilityDelegate = PULSANTE; tutti += k to this; setOnClickListener { segna(k); scegli(k) } }, posto(0, peso = 1f).apply { marginStart = if (i > 0) dp(8) else 0 })
            }
            if (r.size == 1) addView(View(c), posto(0, 1, 1f).apply { marginStart = dp(8) })
        }) }
        segna(ora); return c1
    }
    /** Una fila di pallini di colore, che va a capo. */
    fun pallini(tinte: List<Pair<String, Int>>, ora: String?, scegli: (String) -> Unit): LinearLayout {
        val c1 = colonna(0); val tutti = ArrayList<Pair<String, View>>()
        fun segna(k: String?) { for ((n, x) in tutti) { x.isSelected = n == k; (x as FrameLayout).getChildAt(0).visibility = if (n == k) View.VISIBLE else View.INVISIBLE } }
        tinte.chunked(8).forEach { r -> c1.addView(fila().apply { for ((n, t) in r) addView(FrameLayout(c).apply {
            addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), t) } }, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER)); addView(View(c).apply { background = tondo(t, 99) }, FrameLayout.LayoutParams(dp(27), dp(27), Gravity.CENTER))
            contentDescription = n; accessibilityDelegate = PULSANTE; tutti += n to this; setOnClickListener { segna(n); scegli(n) } }, posto(0, dp(42), 1f)) }) }
        segna(ora); return c1
    }
    /** The colour of a mailbox or a calendar: 24 shades and a free one. `usati`: who already has which; taken ones have a dot, but stay available. As web/src/components/AccountColor.tsx. */
    fun colori(s: Schermata, ora: String, usati: List<Pair<String, String>>, scegli: (String) -> Unit): LinearLayout {
        val c1 = colonna(0); var scelto = ora.lowercase()
        fun chi(t: String) = usati.filter { Tinte.valido(it.first) && Tinte.valido(t) && Tinte.distanza(it.first, t) < Tinte.SIMILI }.joinToString(", ") { it.second }
        fun disegna() {
            c1.removeAllViews()
            val libero = scelto !in COLORI && Tinte.valido(scelto)
            val voci: List<String?> = COLORI + null
            voci.chunked(7).forEach { r -> c1.addView(fila().apply {
                for (t in r) {
                    val di = if (t == null) "" else chi(t); val suo = if (t == null) libero else t == scelto
                    addView(FrameLayout(c).apply {
                        if (suo) addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), Color.parseColor(scelto)) } }, FrameLayout.LayoutParams(dp(37), dp(37), Gravity.CENTER))
                        if (t == null && !libero) addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), col.tenue, dp(4).toFloat(), dp(3).toFloat()) } }, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
                        else addView(View(c).apply { background = tondo(Color.parseColor(t ?: scelto), 99) }, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
                        if (t == null) addView(figura(R.drawable.i_piu, if (libero) Color.WHITE else col.tenue, 15), FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER))
                        if (di.isNotEmpty() && !suo) addView(View(c).apply { background = tondo(Color.WHITE, 99, 0x40000000) }, FrameLayout.LayoutParams(dp(9), dp(9), Gravity.CENTER))
                        contentDescription = if (t == null) s.tr("Un altro colore") else if (di.isNotEmpty()) t + ". " + s.tr("Già di {0}", di) else t
                        isSelected = suo; accessibilityDelegate = PULSANTE
                        setOnClickListener { if (t != null) { scelto = t; scegli(t); disegna() } else altro(s, scelto) { scelto = it; scegli(it); disegna() } }
                    }, posto(0, dp(42), 1f))
                }
                repeat(7 - r.size) { addView(View(c), posto(0, 1, 1f)) }
            }) }
            val simili = chi(scelto)
            if (simili.isNotEmpty()) c1.addView(spiega(s.tr("Somiglia al colore di {0}. Puoi tenerlo lo stesso.", simili)))
            else if (usati.isNotEmpty()) c1.addView(spiega(s.tr("I colori col puntino sono già di un’altra casella.")))
        }
        disegna(); return c1
    }
    /** A free colour: hue, saturation and brightness. */
    private fun altro(s: Schermata, ora: String, fatto: (String) -> Unit) {
        val f = Foglio(s, s.tr("Un altro colore")); val hsv = FloatArray(3); Color.colorToHSV(if (Tinte.valido(ora)) Color.parseColor(ora) else BLU, hsv)
        val prova = View(c).apply { layoutParams = posto(PIENO, dp(56), sotto = dp(14)) }
        fun mostra() { prova.background = tondo(Color.HSVToColor(hsv), 18) }
        f.corpo.addView(prova); mostra()
        for ((i, n, fine) in listOf(Triple(0, s.tr("Tonalità"), 360), Triple(1, s.tr("Intensità"), 100), Triple(2, s.tr("Luminosità"), 100))) {
            f.corpo.addView(etichetta(n))
            f.corpo.addView(SeekBar(c).apply { max = fine; progress = (hsv[i] * if (i == 0) 1 else 100).roundToInt(); contentDescription = n; progressTintList = ColorStateList.valueOf(col.accento); thumbTintList = ColorStateList.valueOf(col.accento)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(x: SeekBar?, p: Int, da: Boolean) { hsv[i] = if (i == 0) p.toFloat() else p / 100f; mostra() }; override fun onStartTrackingTouch(x: SeekBar?) {}; override fun onStopTrackingTouch(x: SeekBar?) {} }) }, posto(PIENO, dp(44), sotto = dp(6)))
        }
        f.pulsanti(bottone(s.tr("Annulla"), false) { f.chiudi() }, bottone(s.tr("Scegli")) { f.chiudi(); fatto("#%06x".format(Color.HSVToColor(hsv) and 0xFFFFFF)) }); f.apri()
    }
    /** Pagina vuota: una figura, una riga e, se serve, cosa fare. */
    fun vuota(icona: Int, s: String, vararg sotto: View) = colonna(28, figura(icona, col.velata(col.tenue, .55f), 40), testo(s, 15, colore = col.tenue).apply { gravity = Gravity.CENTER; layoutParams = posto(sopra = dp(14), sotto = dp(16)) }, *sotto).apply { gravity = Gravity.CENTER; layoutParams = posto() }

    companion object {
        const val BLU = 0xFF0A64F0.toInt()
        /** I colori proposti per caselle e calendari. */
        val COLORI get() = Tinte.COLORI
        val PULSANTE = object : View.AccessibilityDelegate() { override fun onInitializeAccessibilityNodeInfo(v: View, i: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, i); i.className = Button::class.java.name } }
    }
}

/** L'interruttore tondo: testo a sinistra, leva a destra. */
@SuppressLint("ViewConstructor")
internal class Leva(private val v: Vista) : CompoundButton(v.c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var dove = 0f; private var anima: android.animation.ValueAnimator? = null
    init { background = null; textSize = 16f; isAllCaps = false; typeface = Typeface.DEFAULT; stateListAnimator = null; setTextColor(v.col.testo); gravity = Gravity.START or Gravity.CENTER_VERTICAL; minHeight = v.dp(44); minimumHeight = v.dp(44); setPadding(0, 0, v.dp(64), 0); isClickable = true; isFocusable = true }
    override fun getAccessibilityClassName(): CharSequence = Switch::class.java.name
    override fun setChecked(si: Boolean) {
        val prima = isChecked; super.setChecked(si); val a = if (si) 1f else 0f
        anima?.cancel()
        if (prima != si && isLaidOut) anima = android.animation.ValueAnimator.ofFloat(dove, a).apply { duration = 160; addUpdateListener { dove = it.animatedValue as Float; invalidate() }; start() } else { dove = a; invalidate() }
    }
    override fun onDraw(k: Canvas) {
        super.onDraw(k)
        val w = v.dp(50).toFloat(); val h = v.dp(30).toFloat(); val x = width - w; val y = (height - h) / 2
        fun mescola(da: Int, a: Int) = android.animation.ArgbEvaluator().evaluate(dove, da, a) as Int
        p.alpha = 255; p.color = mescola(v.col.leva, v.col.pieno); if (!isEnabled) p.alpha = 120
        k.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, p)
        p.color = Color.WHITE; val r = v.dp(13).toFloat()
        k.drawCircle(x + v.dp(15) + (w - v.dp(30)) * dove, y + h / 2, r, p)
    }
}

/** Buttons next to each other, however big the interface is: short of room the words go on two lines, and only if a word doesn't fit one goes below the other. */
@SuppressLint("ViewConstructor")
internal class Affiancati(private val v: Vista, private val tasti: List<View>) : ViewGroup(v.c) {
    private val fra = v.dp(6)
    init { tasti.forEach { addView(it, LayoutParams(GIUSTO, GIUSTO)) } }
    /** Room for the longest word. */
    private fun minimo(x: View) = (x as? TextView)?.let { t -> t.text.split(' ').maxOf { Math.ceil(t.paint.measureText(it).toDouble()).toInt() } + t.paddingLeft + t.paddingRight + 2 } ?: x.measuredWidth
    private fun libero(n: Int) = MeasureSpec.makeMeasureSpec(n, MeasureSpec.UNSPECIFIED); private fun esatto(n: Int) = MeasureSpec.makeMeasureSpec(n, MeasureSpec.EXACTLY)
    private var inFila = true
    override fun onMeasure(w: Int, h: Int) {
        val largo = if (MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE / 2 else MeasureSpec.getSize(w)
        tasti.forEach { it.measure(libero(0), libero(0)) }
        if (tasti.sumOf { it.measuredWidth } + fra * (tasti.size - 1) > largo) tasti.forEach { t -> t.setPadding(v.dp(10), t.paddingTop, v.dp(10), t.paddingBottom); (t as? TextView)?.textSize = 13.5f; t.measure(libero(0), libero(0)) }
        val misure = larghezze(tasti.map { it.measuredWidth }, tasti.map(::minimo), largo - fra * (tasti.size - 1))
        inFila = misure != null
        if (misure != null) {
            tasti.forEachIndexed { i, t -> t.measure(esatto(misure[i]), libero(0)) }
            val alto = tasti.maxOfOrNull { it.measuredHeight } ?: 0
            tasti.forEachIndexed { i, t -> t.measure(esatto(misure[i]), esatto(alto)) }
            setMeasuredDimension(resolveSize(misure.sum() + fra * (tasti.size - 1), w), alto)
        } else {
            tasti.forEach { it.measure(MeasureSpec.makeMeasureSpec(largo, MeasureSpec.AT_MOST), libero(0)) }
            setMeasuredDimension(resolveSize(tasti.maxOf { it.measuredWidth }, w), tasti.sumOf { it.measuredHeight } + fra * (tasti.size - 1))
        }
    }
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var x = 0; var y = 0
        for (k in tasti) { k.layout(x, y, x + k.measuredWidth, y + k.measuredHeight); if (inFila) x += k.measuredWidth + fra else y += k.measuredHeight + fra }
    }
    companion object {
        /** How wide each one is: as it likes if there's room, otherwise its longest word and a share of the rest; null if not even that fits. */
        fun larghezze(voluti: List<Int>, minimi: List<Int>, largo: Int): List<Int>? {
            if (voluti.sum() <= largo) return voluti
            val base = minimi.zip(voluti) { m, q -> minOf(m, q) }; val resto = largo - base.sum()
            if (resto < 0) return null
            val chiesti = voluti.zip(base) { q, m -> q - m }; val tutti = chiesti.sum().coerceAtLeast(1)
            return base.zip(chiesti) { m, q -> m + (q.toLong() * resto / tutti).toInt() }
        }
    }
}

/** Il cerchio di chi scrive: iniziali su un colore suo, o la foto se le foto sono accese. */
@SuppressLint("ViewConstructor")
internal class Avatar(private val v: Vista, private val misura: Number = 44) : View(v.c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER; textSize = v.dp(misura.toFloat() * .36f).toFloat() }
    private var lettere = "?"; private var colore = 0; private var foto: Bitmap? = null; private var di = ""
    var scelto = false; set(x) { field = x; invalidate() }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; layoutParams = LinearLayout.LayoutParams(v.dp(misura), v.dp(misura)) }
    override fun onMeasure(w: Int, h: Int) = v.dp(misura).let { setMeasuredDimension(it, it) }
    fun metti(x: Persona?) {
        di = x?.indirizzo?.trim()?.lowercase() ?: ""; lettere = iniziali(x); colore = colore(di); foto = null
        if (di.isNotEmpty() && Posta.preferenze.optBoolean("contactPhotos")) { val per = di; Foto.chiedi(v.c, per, x?.foto) { if (di == per) { foto = it; invalidate() } } }
        invalidate()
    }
    override fun onDraw(k: Canvas) {
        val r = width / 2f; val b = foto
        p.shader = null
        if (scelto) { p.color = v.col.pieno; k.drawCircle(r, r, r, p); val d = v.c.getDrawable(R.drawable.i_fatto)!!.mutate(); d.setTint(Color.WHITE); val m = (width * .28f).toInt(); d.setBounds(m, m, width - m, width - m); d.draw(k); return }
        if (b != null) { p.color = Color.WHITE; p.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { val z = width.toFloat() / minOf(b.width, b.height); setScale(z, z); postTranslate((width - b.width * z) / 2, (width - b.height * z) / 2) }) }; k.drawCircle(r, r, r, p); return }
        p.color = colore; k.drawCircle(r, r, r, p)
        p.color = Color.WHITE; p.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0x47FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP); k.drawCircle(r, r, r, p)
        k.drawText(lettere, r, r - (t.ascent() + t.descent()) / 2, t)
    }
    companion object {
        /** Come avatarColor e initials in web/src/util.ts: la stessa persona ha lo stesso cerchio ovunque. */
        fun colore(seme: String): Int { var h = 0; for (x in seme) h = (h * 31 + x.code) % 360; return Color.HSVToColor(floatArrayOf(h.toFloat(), .7097f, .744f)) }
        fun iniziali(x: Persona?): String { val l = (x?.vista ?: "?").replace(Regex("[\"']"), "").trim().split(Regex("[\\s.@_-]+")).filter { it.isNotEmpty() }; return ((l.getOrNull(0)?.take(1) ?: "?") + (l.getOrNull(1)?.take(1) ?: "")).uppercase() }
    }
}
/** Senders' pictures: one's own server gives them. They stay in memory and, for a month, in the app's own folder, under names that don't tell whose they are. */
internal object Foto {
    private const val MESE = 30 * 86_400_000L; private const val FILE = 2000
    private val tante = object : LinkedHashMap<String, Bitmap?>(32, .75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap?>) = size > 120 }
    private val attese = HashMap<String, ArrayList<(Bitmap?) -> Unit>>()
    /** What the lists say of each one's picture, for the places where it isn't written. */
    private val versioni = HashMap<String, String>()
    fun nome(di: String, versione: String) = java.security.MessageDigest.getInstance("SHA-256").digest("$di $versione".toByteArray()).take(16).joinToString("") { "%02x".format(it) }
    private fun cartella(c: Context) = java.io.File(c.cacheDir, "foto")
    /** How long a saved picture is good. Without a version we wouldn't notice that it changed: a day. */
    fun vale(versione: String?) = if (versione == null) MESE / 30 else MESE
    /** `versione`: from the server; empty if there is no picture, null if it doesn't say (never looked up, or an older server). */
    fun chiedi(c: Context, di: String, versione: String?, fatto: (Bitmap?) -> Unit) {
        if (versione != null) versioni[di] = versione
        val quale = versione ?: versioni[di]
        if (quale == "") { fatto(null); return }
        val k = "$di ${quale.orEmpty()}"
        if (k in tante) { fatto(tante[k]); return }
        if (!Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+").matches(di)) return
        attese[k]?.let { it += fatto; return }
        attese[k] = arrayListOf(fatto); val app = c.applicationContext
        Schermata.FILI.execute {
            var sbagliata = false; val f = java.io.File(cartella(app), nome(di, quale ?: "?"))
            val b = try {
                val pronta = f.takeIf { System.currentTimeMillis() - it.lastModified() < vale(quale) }?.let { BitmapFactory.decodeFile(it.path) }
                pronta ?: Api.apri(app, "GET", "/api/avatar?email=" + Api.q(di) + if (quale != null) "&v=" + Api.q(quale) else "").inputStream.use { it.readBytes() }.let { d -> BitmapFactory.decodeByteArray(d, 0, d.size)?.also { salva(f, d) } }
            } catch (e: Api.Errore) { null } catch (e: Exception) { sbagliata = true; null }
            Schermata.FILO.post { if (!sbagliata) tante[k] = b; attese.remove(k)?.forEach { it(b) } }
        }
    }
    /** Written aside and then renamed, so a half picture is never read. */
    private fun salva(f: java.io.File, d: ByteArray) {
        try {
            val dove = f.parentFile!!; dove.mkdirs(); val t = java.io.File.createTempFile("nuova", null, dove); t.writeBytes(d); t.renameTo(f)
            dove.listFiles()?.takeIf { it.size > FILE }?.sortedBy { it.lastModified() }?.take(FILE / 8)?.forEach { it.delete() }
        } catch (e: java.io.IOException) { }
    }
    fun dimentica(c: Context) { tante.clear(); versioni.clear(); Schermata.FILI.execute { cartella(c).deleteRecursively() } }
}

internal const val PIENO = ViewGroup.LayoutParams.MATCH_PARENT
internal const val GIUSTO = ViewGroup.LayoutParams.WRAP_CONTENT
/** Posizione dentro una colonna o una fila; i margini sono già in pixel. */
internal fun posto(w: Int = PIENO, h: Int = GIUSTO, peso: Float = 0f, sopra: Int = 0, lato: Int = 0, sotto: Int = 0) = LinearLayout.LayoutParams(w, h, peso).apply { setMargins(lato, sopra, lato, sotto) }
/** The thin bar on the right: it shows while scrolling and fades when it stops. In the theme's colour, since Android's own is lost on dark sheets. */
internal fun View.barraLaterale(v: Vista) {
    isVerticalScrollBarEnabled = true; isScrollbarFadingEnabled = true; scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY; scrollBarSize = v.dp(7)
    verticalScrollbarThumbDrawable = android.graphics.drawable.InsetDrawable(v.tondo(v.col.tenue, 99), 0, 0, v.dp(3), 0)
}
