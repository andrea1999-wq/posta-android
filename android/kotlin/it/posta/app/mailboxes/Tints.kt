package it.posta.app

import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/** The colours of mailboxes and calendars, the same as in web/src/core/util.ts. */
internal object Tints {
    val COLORS =
        listOf(
            "#3b82f6",
            "#10b981",
            "#f59e0b",
            "#ef4444",
            "#8b5cf6",
            "#ec4899",
            "#14b8a6",
            "#f97316",
            "#1d4ed8",
            "#0ea5e9",
            "#06b6d4",
            "#15803d",
            "#84cc16",
            "#eab308",
            "#a16207",
            "#b91c1c",
            "#fb7185",
            "#be185d",
            "#d946ef",
            "#6d28d9",
            "#a78bfa",
            "#64748b",
            "#78716c",
            "#92400e",
        )
    /** Below this two mailboxes are hard to tell apart in the list. */
    const val SIMILAR = .07
    private val IS_VALID = Regex("#[0-9a-fA-F]{6}")

    fun isValid(c: String) = IS_VALID.matches(c)

    /** Oklab: there, distances are close to what the eye sees. */
    private fun oklab(c: String): DoubleArray {
        val (r, g, b) =
            listOf(1, 3, 5).map {
                val x = c.substring(it, it + 2).toInt(16) / 255.0
                if (x <= .04045) x / 12.92 else ((x + .055) / 1.055).pow(2.4)
            }
        val l = cbrt(.4122214708 * r + .5363325363 * g + .0514459929 * b)
        val m = cbrt(.2119034982 * r + .6806995451 * g + .1073969566 * b)
        val s = cbrt(.0883024619 * r + .2817188376 * g + .6299787005 * b)
        return doubleArrayOf(
            .2104542553 * l + .793617785 * m - .0040720468 * s,
            1.9779984951 * l - 2.428592205 * m + .4505937099 * s,
            .0259040371 * l + .7827717662 * m - .808675766 * s,
        )
    }

    fun distance(a: String, b: String): Double {
        val x = oklab(a)
        val y = oklab(b)
        return sqrt((0..2).sumOf { (x[it] - y[it]).pow(2) })
    }

    /**
     * The colour that stands out most from those already taken. Only a suggestion: any can be chosen, even the same
     * one.
     */
    fun suggest(used: List<String>): String {
        val l = used.filter(::isValid)
        return if (l.isEmpty()) COLORS[0] else COLORS.maxBy { c -> l.minOf { distance(c, it) } }
    }
}
