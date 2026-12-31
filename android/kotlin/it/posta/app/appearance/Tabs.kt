package it.posta.app

import android.graphics.*
import android.graphics.drawable.*
import android.text.*
import android.view.*
import android.widget.*

// The tabs, and the strip and the heads of the sections. Part of Ui.

/** Small helpers to build the screens without libraries. */
internal data class SectionTab(val label: String, val glyph: Int, val hue: Int, val incomplete: Boolean)

/** The tabs at the top, which scroll sideways. */
internal fun Ui.tabs(
    choices: List<String>,
    selected: Int,
    bottom: Int = col.surface,
    icons: List<Int> = emptyList(),
    choose: (Int) -> Unit,
): HorizontalScrollView {
    val f = row()
    val h =
        HorizontalScrollView(c).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(f)
        }
    fun mark(n: Int) {
        for (i in 0 until f.childCount) (f.getChildAt(i) as TextView).run {
            val yes = i == n
            isSelected = yes
            background = tap(rounded(if (yes) col.full else bottom, 99, if (yes) 0 else col.edging))
            (if (yes) Color.WHITE else col.text2).let { t ->
                setTextColor(t)
                icons.getOrNull(i)?.let { text = withIcon(choices[i], it, t, 17) }
            }
            if (yes) h.post { h.smoothScrollTo(maxOf(0, left - dp(60)), 0) }
        }
    }
    choices.forEachIndexed { i, s ->
        f.addView(
            caption(s, 14.5, true, rows = 1).apply {
                gravity = Gravity.CENTER
                minHeight = dp(38)
                setPadding(dp(15), 0, dp(15), 0)
                accessibilityDelegate = Ui.PUSH
                setOnClickListener {
                    mark(i)
                    choose(i)
                }
            },
            spot(CORRECT).apply { marginEnd = dp(7) },
        )
    }
    mark(selected)
    return h
}

/** The sections of the settings, in a strip that scrolls: each with its own colour, the chosen one in sight. */
internal fun Ui.sectionStrip(
    choices: List<SectionTab>,
    selected: Int,
    toDo: String,
    /** Where the strip was before. */
    from: Int,
    choose: (Int) -> Unit,
) =
    HorizontalScrollView(c).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        setPadding(dp(14), 0, dp(14), dp(12))
        val line = row()
        addView(line)
        choices.forEachIndexed { i, (label, glyph, hue, incomplete) ->
            val yes = i == selected
            line.addView(
                row(
                        sectionIcon(glyph, hue, 30),
                        caption(label, 14.5, true, if (yes) col.caption else col.text2, 1).apply {
                            layoutParams = spot(CORRECT).apply { marginStart = dp(9) }
                        },
                    )
                    .apply {
                        if (incomplete)
                            addView(
                                View(c).apply { background = rounded(col.notification, 99) },
                                spot(dp(8), dp(8)).apply { marginStart = dp(7) },
                            )
                        background =
                            tap(
                                rounded(
                                    if (yes) Sections.mix(hue, col.surface, if (col.dark) .34f else .2f)
                                    else col.surface,
                                    16,
                                    if (yes) hue else col.edging,
                                ),
                                16,
                            )
                        isSelected = yes
                        contentDescription = if (incomplete) "$label. $toDo" else label
                        accessibilityDelegate = Ui.PUSH
                        minimumHeight = dp(44)
                        setPadding(dp(7), 0, dp(14), 0)
                        setOnClickListener { choose(i) }
                    },
                spot(CORRECT, dp(44)).apply { if (i > 0) marginStart = dp(7) },
            )
        }
        val h = this
        h.addOnLayoutChangeListener(
            object : View.OnLayoutChangeListener {
                override fun onLayoutChange(
                    x: View,
                    a: Int,
                    b: Int,
                    r: Int,
                    d: Int,
                    e: Int,
                    f: Int,
                    g: Int,
                    i: Int,
                ) {
                    if (r <= a) return
                    h.removeOnLayoutChangeListener(this)
                    h.scrollTo(from, 0)
                    line.getChildAt(selected)?.let { y ->
                        h.post { h.smoothScrollTo(maxOf(0, y.left - (h.width - y.width) / 2), 0) }
                    }
                }
            }
        )
    }

internal fun Ui.sectionIcon(glyph: Int, hue: Int, big: Int) =
    FrameLayout(c).apply {
        background = rounded(hue, big / 3)
        addView(
            figure(glyph, Color.WHITE),
            FrameLayout.LayoutParams(dp(big * .57f), dp(big * .57f), Gravity.CENTER),
        )
        layoutParams = spot(dp(big), dp(big))
    }

/** Which section one is in, and what is there. */
internal fun Ui.sectionHead(label: String, about: String, glyph: Int, hue: Int) =
    row(
            sectionIcon(glyph, hue, 42),
            stack(0, caption(label, 18, true), caption(about, 13.5, hue = col.text2)).apply {
                layoutParams = spot(0, bulk = 1f).apply { marginStart = dp(13) }
            },
        )
        .apply {
            background = rounded(Sections.mix(hue, col.surface, if (col.dark) .3f else .15f), 24)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            layoutParams = spot(below = dp(12))
        }
