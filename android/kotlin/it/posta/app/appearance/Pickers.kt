package it.posta.app

import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.text.*
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

// Choosing the look: the themes, the tints and the palette. Part of Ui.

/** The themes, two per row, each with a taste of its colours. */
internal fun Ui.themes(
    choices: List<Triple<String, String, Theme?>>,
    selected: String,
    choose: (String) -> Unit,
): LinearLayout {
    val c1 = stack(0)
    val swatches = ArrayList<Pair<String, View>>()
    fun mark(k: String) {
        for ((n, x) in swatches) {
            x.isSelected = n == k
            x.background = tap(rounded(if (n == k) col.active else col.veil, 16, if (n == k) col.accent else 0))
        }
    }
    choices.chunked(2).forEach { r ->
        c1.addView(
            row().apply {
                layoutParams = spot(below = dp(8))
                r.forEachIndexed { i, (k, label, t) ->
                    val night = t?.night ?: col.dark
                    fun shade(q: String, lightMode: Long, darkness: Long) =
                        (t?.palette?.get(q) ?: if (night) darkness else lightMode).toInt()
                    val sampling =
                        row(
                                View(c).apply {
                                    background = rounded(shade("accento", 0xFF0A64F0, 0xFF6AA8FF), 99)
                                    layoutParams = spot(dp(10), dp(10))
                                }
                            )
                            .apply {
                                gravity = Gravity.CENTER
                                background =
                                    rounded(
                                        shade("superficie", 0xFFFFFFFF, 0xFF1A1B1F),
                                        99,
                                        shade("bordoForte", 0xFFCFD2DC, 0xFF40424B),
                                    )
                                layoutParams = spot(dp(26), dp(26))
                            }
                    addView(
                        row(
                                sampling,
                                caption(label, 14.5, true, rows = 1).apply {
                                    layoutParams = spot(0, bulk = 1f).apply { marginStart = dp(10) }
                                },
                            )
                            .apply {
                                minimumHeight = dp(48)
                                setPadding(dp(12), 0, dp(8), 0)
                                contentDescription = label
                                accessibilityDelegate = Ui.PUSH
                                swatches += k to this
                                setOnClickListener {
                                    mark(k)
                                    choose(k)
                                }
                            },
                        spot(0, bulk = 1f).apply { marginStart = if (i > 0) dp(8) else 0 },
                    )
                }
                if (r.size == 1) addView(View(c), spot(0, 1, 1f).apply { marginStart = dp(8) })
            }
        )
    }
    mark(selected)
    return c1
}

/** A row of colour dots that wraps. */
internal fun Ui.dots(tints: List<Pair<String, Int>>, selected: String?, choose: (String) -> Unit): LinearLayout {
    val c1 = stack(0)
    val swatches = ArrayList<Pair<String, View>>()
    fun mark(k: String?) {
        for ((n, x) in swatches) {
            x.isSelected = n == k
            (x as FrameLayout).getChildAt(0).visibility = if (n == k) View.VISIBLE else View.INVISIBLE
        }
    }
    tints.chunked(8).forEach { r ->
        c1.addView(
            row().apply {
                for ((n, t) in r) addView(
                    FrameLayout(c).apply {
                        addView(
                            View(c).apply {
                                background =
                                    GradientDrawable().apply {
                                        shape = GradientDrawable.OVAL
                                        setStroke(dp(2), t)
                                    }
                            },
                            FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER),
                        )
                        addView(
                            View(c).apply { background = rounded(t, 99) },
                            FrameLayout.LayoutParams(dp(27), dp(27), Gravity.CENTER),
                        )
                        contentDescription = n
                        accessibilityDelegate = Ui.PUSH
                        swatches += n to this
                        setOnClickListener {
                            mark(n)
                            choose(n)
                        }
                    },
                    spot(0, dp(42), 1f),
                )
            }
        )
    }
    mark(selected)
    return c1
}

/**
 * The colour of a mailbox or a calendar: 24 shades and a free one. `used`: who already has which; taken ones have a
 * dot, but stay available. As web/src/mailboxes/components/AccountColor.tsx.
 */
internal fun Ui.palette(
    s: Screen,
    selected: String,
    used: List<Pair<String, String>>,
    choose: (String) -> Unit,
): LinearLayout {
    val c1 = stack(0)
    var chosen = selected.lowercase()
    fun who(t: String) =
        used
            .filter { Tints.isValid(it.first) && Tints.isValid(t) && Tints.distance(it.first, t) < Tints.SIMILAR }
            .joinToString(", ") { it.second }
    fun redraw() {
        c1.removeAllViews()
        val free = chosen !in Ui.COLORS && Tints.isValid(chosen)
        val choices: List<String?> = Ui.COLORS + null
        choices.chunked(7).forEach { r ->
            c1.addView(
                row().apply {
                    for (t in r) {
                        val of = if (t == null) "" else who(t)
                        val isChosen = if (t == null) free else t == chosen
                        addView(
                            FrameLayout(c).apply {
                                if (isChosen)
                                    addView(
                                        View(c).apply {
                                            background =
                                                GradientDrawable().apply {
                                                    shape = GradientDrawable.OVAL
                                                    setStroke(dp(2), Color.parseColor(chosen))
                                                }
                                        },
                                        FrameLayout.LayoutParams(dp(37), dp(37), Gravity.CENTER),
                                    )
                                if (t == null && !free)
                                    addView(
                                        View(c).apply {
                                            background =
                                                GradientDrawable().apply {
                                                    shape = GradientDrawable.OVAL
                                                    setStroke(dp(2), col.muted, dp(4).toFloat(), dp(3).toFloat())
                                                }
                                        },
                                        FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER),
                                    )
                                else
                                    addView(
                                        View(c).apply {
                                            background = rounded(Color.parseColor(t ?: chosen), 99)
                                        },
                                        FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER),
                                    )
                                if (t == null)
                                    addView(
                                        figure(R.drawable.i_plus, if (free) Color.WHITE else col.muted, 15),
                                        FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER),
                                    )
                                if (of.isNotEmpty() && !isChosen)
                                    addView(
                                        View(c).apply { background = rounded(Color.WHITE, 99, 0x40000000) },
                                        FrameLayout.LayoutParams(dp(9), dp(9), Gravity.CENTER),
                                    )
                                contentDescription =
                                    if (t == null) s.tr("Un altro colore")
                                    else if (of.isNotEmpty()) t + ". " + s.tr("Già di {0}", of) else t
                                isSelected = isChosen
                                accessibilityDelegate = Ui.PUSH
                                setOnClickListener {
                                    if (t != null) {
                                        chosen = t
                                        choose(t)
                                        redraw()
                                    } else
                                        moreColors(s, chosen) {
                                            chosen = it
                                            choose(it)
                                            redraw()
                                        }
                                }
                            },
                            spot(0, dp(42), 1f),
                        )
                    }
                    repeat(7 - r.size) { addView(View(c), spot(0, 1, 1f)) }
                }
            )
        }
        val similar = who(chosen)
        if (similar.isNotEmpty())
            c1.addView(explain(s.tr("Somiglia al colore di {0}. Puoi tenerlo lo stesso.", similar)))
        else if (used.isNotEmpty()) c1.addView(explain(s.tr("I colori col puntino sono già di un’altra casella.")))
    }
    redraw()
    return c1
}

/** A free colour: hue, saturation and brightness. */
internal fun Ui.moreColors(s: Screen, selected: String, done: (String) -> Unit) {
    val f = Sheet(s, s.tr("Un altro colore"))
    val hsv = FloatArray(3)
    Color.colorToHSV(if (Tints.isValid(selected)) Color.parseColor(selected) else Ui.BLUE, hsv)
    val tryOut = View(c).apply { layoutParams = spot(FULL, dp(56), below = dp(14)) }
    fun reveal() {
        tryOut.background = rounded(Color.HSVToColor(hsv), 18)
    }
    f.body.addView(tryOut)
    reveal()
    for ((i, n, ending) in
        listOf(
            Triple(0, s.tr("Tonalità"), 360),
            Triple(1, s.tr("Intensità"), 100),
            Triple(2, s.tr("Luminosità"), 100),
        )) {
        f.body.addView(labelOf(n))
        f.body.addView(
            SeekBar(c).apply {
                max = ending
                progress = (hsv[i] * if (i == 0) 1 else 100).roundToInt()
                contentDescription = n
                progressTintList = ColorStateList.valueOf(col.accent)
                thumbTintList = ColorStateList.valueOf(col.accent)
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(x: SeekBar?, p: Int, from: Boolean) {
                            hsv[i] = if (i == 0) p.toFloat() else p / 100f
                            reveal()
                        }

                        override fun onStartTrackingTouch(x: SeekBar?) {}

                        override fun onStopTrackingTouch(x: SeekBar?) {}
                    }
                )
            },
            spot(FULL, dp(44), below = dp(6)),
        )
    }
    f.push(
        button(s.tr("Annulla"), false) { f.shut() },
        button(s.tr("Scegli")) {
            f.shut()
            done("#%06x".format(Color.HSVToColor(hsv) and 0xFFFFFF))
        },
    )
    f.openUp()
}
