package it.posta.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.text.*
import android.text.style.ImageSpan
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

internal class Ui(val c: Context) {
    val col = Colors(c)

    fun dp(n: Number) = (n.toFloat() * c.resources.displayMetrics.density).roundToInt()

    fun rounded(hue: Int, corner: Number, border: Int = 0) =
        GradientDrawable().apply {
            setColor(hue)
            cornerRadius = dp(corner).toFloat()
            if (border != 0) setStroke(dp(1), border)
        }

    /** A background that responds to touch. */
    fun tap(below: Drawable?, corner: Number = 0) =
        RippleDrawable(ColorStateList.valueOf(col.veil), below, below ?: rounded(Color.WHITE, corner))

    fun stack(space: Number = 0, vararg children: View) =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            dp(space).let { setPadding(it, it, it, it) }
            children.forEach { addView(it) }
        }

    fun row(vararg children: View) =
        LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            children.forEach { addView(it) }
        }

    fun caption(s: CharSequence, sp: Number = 15, strong: Boolean = false, hue: Int = col.caption, rows: Int = 0) =
        TextView(c).apply {
            text = s
            textSize = sp.toFloat()
            setTextColor(hue)
            if (strong) {
                typeface = Typeface.DEFAULT_BOLD
                if (sp.toFloat() >= 20) letterSpacing = -.02f
            }
            if (rows > 0) {
                maxLines = rows
                ellipsize = TextUtils.TruncateAt.END
            }
        }

    /** A pill button: filled, grey (`primary` false) or without a background (`bare`). */
    fun button(
        s: String,
        primary: Boolean = true,
        glyph: Int = 0,
        bare: Boolean = false,
        red: Boolean = false,
        tall: Number = 46,
        perform: () -> Unit,
    ) =
        TextView(c).apply {
            val shade =
                if (red && !primary) col.danger else if (bare) col.accent else if (primary) Color.WHITE else col.caption
            textSize = 15.5f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(shade)
            text = withIcon(s, glyph, shade)
            if (glyph != 0) contentDescription = s
            background =
                tap(
                    if (bare) null else rounded(if (primary) (if (red) Colors.RED else col.full) else col.veil, 99),
                    99,
                )
            setPadding(dp(18), dp(8), dp(18), dp(8))
            minHeight = dp(tall)
            isFocusable = true
            accessibilityDelegate = PUSH
            setOnClickListener { perform() }
        }

    fun withIcon(s: String, glyph: Int, shade: Int, measured: Number = 18): CharSequence {
        if (glyph == 0) return s
        val d =
            c.getDrawable(glyph)!!.mutate().apply {
                setTint(shade)
                setBounds(0, 0, dp(measured), dp(measured))
            }
        return SpannableString("  $s").apply { setSpan(ImageSpan(d, ImageSpan.ALIGN_CENTER), 0, 1, 0) }
    }

    /** Like `withIcon`, but the logo keeps its colours. */
    private fun withLogo(s: String, logo: Int): CharSequence {
        if (logo == 0) return s
        val d = c.getDrawable(logo)!!.apply { setBounds(0, 0, dp(22), dp(22)) }
        return SpannableString("   $s").apply { setSpan(ImageSpan(d, ImageSpan.ALIGN_CENTER), 0, 1, 0) }
    }

    fun glyph(
        which: Int,
        label: String,
        hue: Int = col.text2,
        bottom: Int = 0,
        measured: Number = 42,
        inner: Number = 20,
        perform: () -> Unit,
    ) =
        ImageButton(c).apply {
            setImageResource(which)
            imageTintList = ColorStateList.valueOf(hue)
            contentDescription = label
            tooltipText = label
            background = tap(if (bottom == 0) null else rounded(bottom, 99), 99)
            scaleType = ImageView.ScaleType.FIT_CENTER
            ((dp(measured) - dp(inner)) / 2).let { setPadding(it, it, it, it) }
            layoutParams = LinearLayout.LayoutParams(dp(measured), dp(measured))
            setOnClickListener { perform() }
        }

    /** Several icons inside the same pill. */
    fun cluster(vararg icons: View, bottom: Int = col.surface) =
        row(*icons).apply {
            background = rounded(bottom, 99, if (bottom == col.surface) col.edging else 0)
            setPadding(dp(2), 0, dp(2), 0)
        }

    fun figure(which: Int, hue: Int, measured: Number = 20) =
        ImageView(c).apply {
            setImageResource(which)
            imageTintList = ColorStateList.valueOf(hue)
            layoutParams = LinearLayout.LayoutParams(dp(measured), dp(measured))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    fun inputField(help: String, kind: Int, fill: String? = null) =
        EditText(c).apply {
            hint = help
            inputType = kind
            typeface = Typeface.DEFAULT
            textSize = 16f
            setTextColor(col.caption)
            setHintTextColor(col.muted)
            background = rounded(col.veil, 16)
            setPadding(dp(15), dp(11), dp(15), dp(11))
            minHeight = dp(48)
            if (fill != null) setAutofillHints(fill) else importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }

    /** The search: a pill with the magnifying glass. */
    fun search(help: String, bottom: Int) =
        inputField(help, InputType.TYPE_CLASS_TEXT).apply {
            background = rounded(bottom, 99)
            isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setCompoundDrawablesRelative(
                c.getDrawable(R.drawable.i_search)!!.mutate().apply {
                    setTint(col.muted)
                    setBounds(0, 0, dp(18), dp(18))
                },
                null,
                null,
                null,
            )
            compoundDrawablePadding = dp(11)
        }

    fun chosen(s: String, lit: Boolean, change: (Boolean) -> Unit) =
        Remover(this).apply {
            text = s
            isChecked = lit
            setOnCheckedChangeListener { _, yes -> change(yes) }
        }

    fun spinner() = ProgressBar(c).apply { indeterminateTintList = ColorStateList.valueOf(col.accent) }

    fun spin() =
        spinner().apply {
            layoutParams =
                spot(dp(30), dp(30), above = dp(24), below = dp(24)).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }

    fun line(from: Number = 0) =
        View(c).apply {
            setBackgroundColor(col.border)
            layoutParams = spot(FULL, 1).apply { marginStart = dp(from) }
        }

    /** A white box with rounded corners: one per subject. */
    fun tab(vararg children: View) =
        stack(17, *children).apply {
            background = rounded(col.surface, 24, col.edging)
            layoutParams = spot(below = dp(12))
        }

    /** The colour of the labels, when the page has its own. */
    var labels: Int? = null

    fun labelOf(s: String) = caption(s, 13.5, true, labels ?: col.text2).apply { layoutParams = spot(below = dp(8)) }

    fun explain(s: CharSequence) =
        caption(s, 13.5, hue = col.muted).apply {
            setLineSpacing(0f, 1.12f)
            layoutParams = spot(above = dp(6))
        }

    /** One out of two or three things: a grey pill with a white slider. */
    fun segments(choices: List<String>, selected: Int, choose: (Int) -> Unit): LinearLayout {
        val f =
            row().apply {
                background = rounded(col.veil, 99)
                dp(3).let { setPadding(it, it, it, it) }
            }
        fun mark(n: Int) {
            for (i in 0 until f.childCount) (f.getChildAt(i) as TextView).run {
                val yes = i == n
                isSelected = yes
                background = if (yes) rounded(if (col.dark) 0xFF5A5D68.toInt() else Color.WHITE, 99) else tap(null, 99)
                elevation = if (yes && !col.dark) dp(1).toFloat() else 0f
                setTextColor(if (yes) col.caption else col.text2)
                typeface = if (yes) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }
        choices.forEachIndexed { i, s ->
            f.addView(
                caption(s, 14, rows = 1).apply {
                    gravity = Gravity.CENTER
                    minHeight = dp(36)
                    accessibilityDelegate = PUSH
                    setOnClickListener {
                        if (!isSelected) {
                            mark(i)
                            choose(i)
                        }
                    }
                },
                spot(0, bulk = 1f),
            )
        }
        mark(selected)
        return f
    }

    /** Two or more versions of the same thing on one row, each with its icon; the current one stands out. */
    fun versions(choices: List<Triple<String, String, Int>>, selected: Int, choose: (Int) -> Unit) =
        row().apply {
            layoutParams = spot(above = dp(6), side = dp(12), below = dp(14))
            choices.forEachIndexed { i, (label, whole, glyph) ->
                val yes = i == selected
                val shade = if (yes) Color.WHITE else col.text2
                addView(
                    row(
                            figure(glyph, shade, 21),
                            caption(label, 16, true, shade, 1).apply {
                                layoutParams = spot(CORRECT).apply { marginStart = dp(8) }
                            },
                        )
                        .apply {
                            gravity = Gravity.CENTER
                            minimumHeight = dp(58)
                            isSelected = yes
                            contentDescription = whole
                            accessibilityDelegate = PUSH
                            background = tap(rounded(if (yes) col.full else col.veil, 18), 18)
                            setOnClickListener { choose(i) }
                        },
                    spot(0, bulk = 1f).apply { if (i > 0) marginStart = dp(12) },
                )
            }
        }

    /** A field that opens a list of choices. */
    fun dropdown(selected: String, label: String, openUp: (TextView) -> Unit) =
        caption(selected, 16, rows = 1).apply {
            background = tap(rounded(col.veil, 14))
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(46)
            setPadding(dp(15), 0, dp(13), 0)
            setCompoundDrawablesRelative(
                null,
                null,
                c.getDrawable(R.drawable.i_down)!!.mutate().apply {
                    setTint(col.text2)
                    setBounds(0, 0, dp(18), dp(18))
                },
                null,
            )
            accessibilityDelegate = PUSH
            tooltipText = label
            setOnClickListener { openUp(this) }
        }

    /** A notice inside a page, with optional buttons below. */
    fun note(glyph: Int, s: CharSequence, vararg push: View, hue: Int = col.text2, bottom: Int = col.surface2) =
        stack(
                0,
                row(
                    figure(glyph, hue, 17),
                    caption(s, 14, hue = if (hue == col.text2) col.text2 else col.caption).apply {
                        setLineSpacing(0f, 1.08f)
                        layoutParams = spot(0, bulk = 1f).apply { marginStart = dp(10) }
                    },
                ),
            )
            .apply {
                if (push.isNotEmpty()) addView(SideBySide(this@Ui, push.toList()), spot(above = dp(10)))
                background = rounded(bottom, 18)
                setPadding(dp(14), dp(11), dp(14), dp(11))
                layoutParams = spot(below = dp(12))
            }

    /** Rows one below the other inside the same grey background. */
    fun listing(rows: List<View>) =
        stack(0).apply {
            background = rounded(col.surface2, 18)
            layoutParams = spot(below = dp(10))
            rows.forEachIndexed { i, x ->
                if (i > 0) addView(line())
                x.setPadding(dp(14), dp(9), dp(10), dp(9))
                x.minimumHeight = dp(54)
                addView(x, spot())
            }
        }

    /** The services to choose from, two per row. */
    fun grid(
        choices: List<Pair<String, () -> Unit>>,
        /** Next to the first names; 0 if missing. */
        logos: List<Int> = emptyList(),
    ) =
        stack(0).apply {
            choices.chunked(2).forEachIndexed { which, r ->
                addView(
                    row().apply {
                        layoutParams = spot(below = dp(8))
                        r.forEachIndexed { i, (n, f) ->
                            addView(
                                caption(withLogo(n, logos.getOrElse(which * 2 + i) { 0 }), 15, true, rows = 2).apply {
                                    gravity = Gravity.CENTER
                                    minHeight = dp(54)
                                    setPadding(dp(8), dp(4), dp(8), dp(4))
                                    contentDescription = n
                                    background = tap(rounded(col.surface, 18, col.edging))
                                    accessibilityDelegate = PUSH
                                    setOnClickListener { f() }
                                },
                                spot(0, bulk = 1f).apply { marginStart = if (i > 0) dp(8) else 0 },
                            )
                        }
                        if (r.size == 1) addView(View(c), spot(0, 1, 1f).apply { marginStart = dp(8) })
                    }
                )
            }
        }

    /** Empty page: a picture, a line and, if needed, what to do. */
    fun emptyOne(glyph: Int, s: String, vararg below: View) =
        stack(
                28,
                figure(glyph, col.veiled(col.muted, .55f), 40),
                caption(s, 15, hue = col.muted).apply {
                    gravity = Gravity.CENTER
                    layoutParams = spot(above = dp(14), below = dp(16))
                },
                *below,
            )
            .apply {
                gravity = Gravity.CENTER
                layoutParams = spot()
            }

    companion object {
        const val BLUE = 0xFF0A64F0.toInt()
        /** The colours suggested for mailboxes and calendars. */
        val COLORS
            get() = Tints.COLORS

        val PUSH =
            object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(
                    v: View,
                    i: android.view.accessibility.AccessibilityNodeInfo,
                ) {
                    super.onInitializeAccessibilityNodeInfo(v, i)
                    i.className = Button::class.java.name
                }
            }
    }
}

internal const val FULL = ViewGroup.LayoutParams.MATCH_PARENT
internal const val CORRECT = ViewGroup.LayoutParams.WRAP_CONTENT

/** Position inside a column or a row; the margins are already in pixels. */
internal fun spot(w: Int = FULL, h: Int = CORRECT, bulk: Float = 0f, above: Int = 0, side: Int = 0, below: Int = 0) =
    LinearLayout.LayoutParams(w, h, bulk).apply { setMargins(side, above, side, below) }

/**
 * The thin bar on the right: it shows while scrolling and fades when it stops. In the theme's colour, since Android's
 * own is lost on dark sheets.
 */
internal fun View.sideBar(v: Ui) {
    isVerticalScrollBarEnabled = true
    isScrollbarFadingEnabled = true
    scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
    scrollBarSize = v.dp(7)
    verticalScrollbarThumbDrawable =
        android.graphics.drawable.InsetDrawable(v.rounded(v.col.muted, 99), 0, 0, v.dp(3), 0)
}
