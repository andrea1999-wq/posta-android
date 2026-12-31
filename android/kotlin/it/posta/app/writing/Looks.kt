package it.posta.app

import android.graphics.Color

/**
 * What the bar offers. The names and the numbers are those of `assets/writing/formatting.js`: a test keeps them
 * together.
 */
internal object Looks {
    val FONTS = listOf("Arial", "Verdana", "Tahoma", "Trebuchet MS", "Georgia", "Times New Roman", "Courier New")
    val SIZES = listOf(10, 12, 13, 15, 18, 24, 32, 48)
    const val SMALLEST = 6
    const val LARGEST = 120
    /** The size of the text nobody has touched. */
    const val PLAIN = 16
    val TINTS =
        listOf(
            "#d32f2f",
            "#e8590c",
            "#b7791f",
            "#2f9e44",
            "#0c8599",
            "#1c7ed6",
            "#7048e8",
            "#d6336c",
            "#868e96",
            "#000000",
        )
    val MARKERS = listOf("#fff176", "#ffcc80", "#b2f2bb", "#a5d8ff", "#fcc2d7", "#d0bfff", "#dee2e6")
    val WIDTHS = listOf(200, 400, 600)

    /** `#1c7ed6`, also without the `#`; null if it isn't a colour. */
    fun color(t: String): String? =
        t.trim().lowercase().removePrefix("#").takeIf { it.matches(Regex("[0-9a-f]{6}")) }?.let { "#$it" }

    fun shade(c: String) = Color.parseColor(c)

    /** A number typed by hand, kept between two limits; null if it isn't one. */
    fun number(t: String, from: Int, to: Int): Int? =
        t.trim()
            .replace(',', '.')
            .toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?.let { Math.round(it).coerceIn(from.toLong(), to.toLong()).toInt() }
}
