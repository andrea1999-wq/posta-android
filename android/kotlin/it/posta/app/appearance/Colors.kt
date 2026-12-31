package it.posta.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.*
import android.text.*
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

/** The screen's colours, the same as web/src/styles/themes.css: light or dark, with the tint chosen in Posta. */
internal class Colors(
    c: Context,
    /** For a message seen on dark while the app is light. */
    alwaysDark: Boolean = false,
) {
    private val theme = if (alwaysDark) "dark" else Store.of(c).getString("tema", null)
    private val overrides = Themes.ALL[theme]?.palette ?: emptyMap()
    val dark =
        Themes.night(theme)
            ?: (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES)

    private fun dayAndNight(label: String, lightMode: Long, darkness: Long) =
        (overrides[label] ?: if (dark) darkness else lightMode).toInt()

    val bottom = dayAndNight("fondo", 0xFFF2F3F7, 0xFF000000)
    val surface = dayAndNight("superficie", 0xFFFFFFFF, 0xFF1A1B1F)
    val surface2 = dayAndNight("superficie2", 0xFFF4F5F9, 0xFF26272C)
    /** The background of a sheet with boxes inside, and that of a plain sheet. */
    val greySheet = dayAndNight("foglioGrigio", 0xFFF2F3F7, 0xFF0C0C0E)
    val sheet = dayAndNight("foglio", 0xFFFFFFFF, 0xFF222328)
    /** The floating bar: opaque, because what is behind can't be blurred. */
    val glass = dayAndNight("vetro", 0xFFFFFFFF, 0xFF26282E)
    val borderGlass = dayAndNight("bordoVetro", 0xE6FFFFFF, 0x1AFFFFFF)
    val caption = dayAndNight("testo", 0xFF10131A, 0xFFF3F4F8)
    val text2 = dayAndNight("testo2", 0xFF454B59, 0xFFBCBFCA)
    val muted = dayAndNight("tenue", 0xFF686D7C, 0xFF9195A2)
    val border = dayAndNight("bordo", 0xFFE7E8EE, 0xFF2B2C32)
    val borderStrong = dayAndNight("bordoForte", 0xFFCFD2DC, 0xFF40424B)
    /** Background of fields and secondary buttons. */
    val veil = dayAndNight("velo", 0x21747888, 0x388C91A5)
    val takeOff = dayAndNight("leva", 0xFFC9CCD6, 0xFF474A54)
    val danger = dayAndNight("pericolo", 0xFFD0232E, 0xFFFF7B7B)
    val success = dayAndNight("successo", 0xFF15803D, 0xFF4ADE80)
    val star = dayAndNight("stella", 0xFFE09600, 0xFFFFC83D)
    val notification = dayAndNight("notifica", 0xFFC2570C, 0xFFFF9F5F)
    val newsletter = dayAndNight("giornale", 0xFF7C4BD0, 0xFFC0A2FA)
    val person = dayAndNight("persona", 0xFF0A64F0, 0xFF6AA8FF)
    /** Where the box has the same colour as the background, the border shows it. */
    val edging = if (surface == bottom) border else 0
    /**
     * Blue is the starting colour: themes with a colour of their own change it, while a chosen tint applies everywhere.
     */
    private val chosen = Store.of(c).getString("accento", null).let { it != null && it != "blue" && it in TINTS }
    private val shade = TINTS[Store.of(c).getString("accento", null)] ?: TINTS.getValue("blue")
    /** For text and icons. */
    val accent = (overrides["accento"].takeIf { !chosen } ?: if (dark) shade.second else shade.first).toInt()
    /** Background of the main buttons, always with white text. */
    val full = (overrides["pieno"].takeIf { !chosen } ?: shade.first).toInt()
    /** The chosen entry: light tint. */
    val active = veiled(accent, if (dark) .18f else .11f)

    /** Opaque: `howMuch` of the first colour over the second. */
    fun mixed(hue: Int, below: Int, howMuch: Float): Int {
        fun m(part: (Int) -> Int) = (part(hue) * howMuch + part(below) * (1 - howMuch)).roundToInt()
        return Color.rgb(m(Color::red), m(Color::green), m(Color::blue))
    }

    /** The menu is a shade away from the list behind it. */
    val menu
        get() = mixed(caption, surface, if (dark) .03f else .06f)

    /**
     * The boxes in the menu. On dark a veil of colour only looks dirty: a clean grey, and the mailbox's colour on the
     * edge and the logo.
     */
    val box
        get() = if (dark) mixed(caption, surface, .09f) else surface

    fun boxOf(mailbox: Int) = if (dark) box else mixed(mailbox, surface, .10f)

    fun edge(mailbox: Int) = if (dark) mixed(mailbox, box, .55f) else 0

    fun logo(mailbox: Int) = if (dark) mixed(mailbox, Color.WHITE, .65f) else text2

    fun veiled(hue: Int, howMuch: Float) =
        Color.argb((howMuch * 255).roundToInt(), Color.red(hue), Color.green(hue), Color.blue(hue))

    companion object {
        val TINTS =
            linkedMapOf(
                "blue" to (0xFF0A64F0 to 0xFF6AA8FF),
                "teal" to (0xFF0F7480 to 0xFF5CC8D6),
                "green" to (0xFF157A3C to 0xFF5FD38A),
                "orange" to (0xFFBD4D08 to 0xFFFFA05C),
                "red" to (0xFFD0232E to 0xFFFF8585),
                "pink" to (0xFFC4257E to 0xFFFF8CC6),
                "purple" to (0xFF7442D0 to 0xFFBB9DFB),
                "graphite" to (0xFF525866 to 0xFFB4BAC8),
            )
        const val RED = 0xFFE0323C.toInt()
    }
}
