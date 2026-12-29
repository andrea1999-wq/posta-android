package it.posta.app

import kotlin.math.*

/**
 * Adatta al tema scuro un messaggio impaginato, con le stesse regole di shared/darkMode.ts: i fondi chiari diventano scuri, le scritte
 * scure diventano chiare, pulsanti e marchi tengono la loro tinta. Vale su ogni versione di Android, senza contare sul sistema.
 * Riceve l'HTML già ripulito dal server e scrive solo colori.
 */
internal class Darken(bottomOf: Int, caption: Int) {
    private enum class Use { BACK, TEXT, EDGE }
    private val f = toLab(fromInt(bottomOf)); private val t = toLab(fromInt(caption))

    fun colour(s: String, forText: Boolean) = darken(s, if (forText) Use.TEXT else Use.BACK)
    private fun darken(s: String, use: Use): String {
        val c = read(s) ?: return s
        if (c[3] == 0.0) return s
        val (l, a, b) = toLab(c)
        fun between(da: Double, fino: Double, x: Double, y: Double) = x + (l - da) / (fino - da) * (y - x)
        if (use == Use.TEXT) {
            if (l >= .75) return s
            // Il nero e i grigi prendono la tinta del tema; i colori restano sé stessi, solo più chiari.
            val grey = hypot(a, b) < .03
            return fromLab(between(0.0, .75, t[0], .75), if (grey) t[1] else a * .8, if (grey) t[2] else b * .8, c[3])
        }
        val grey = hypot(a, b) < .02
        if (use == Use.EDGE) return if (l <= .5 && !grey) s else fromLab(if (l <= .5) .5 else between(.5, 1.0, .5, f[0] + .12), if (grey) f[1] else a * .6, if (grey) f[2] else b * .6, c[3])
        if (l <= .55) return s
        val howMuch = if (l > .9) .5 else .8
        return fromLab(between(.55, 1.0, .5, f[0]), if (grey) f[1] else a * howMuch, if (grey) f[2] else b * howMuch, c[3])
    }

    /** Dichiarazioni CSS: un attributo style o un foglio intero. */
    fun css(css: String): String {
        // Gli url(…) si mettono da parte: dentro un'immagine non ci sono colori, e può pesare molti MB.
        val via = ArrayList<String>(); val s = StringBuilder(); val c = css.replace("\u0000", ""); var da = 0; var cerco = 0
        while (true) {
            val m = c.indexOf("url(", cerco, true); if (m < 0) break
            var i = m + 4; while (i < c.length && c[i].isWhitespace()) i++
            if (i < c.length && (c[i] == '"' || c[i] == '\'')) { i = c.indexOf(c[i], i + 1); if (i < 0) break }
            val fine = c.indexOf(')', i); if (fine < 0) break
            s.append(c, da, m).append('\u0000').append(via.size).append('\u0000'); via += c.substring(m, fine + 1); da = fine + 1; cerco = da
        }
        s.append(c, da, c.length)
        val o = PROPERTIES.replace(s) { m ->
            val (prima, nome, punti, valore) = m.destructured; val p = nome.lowercase()
            val use = if (p.startsWith("background")) Use.BACK else if (p.startsWith("border") || p.startsWith("outline")) Use.EDGE else Use.TEXT
            // Un'immagine di sfondo si scurisce con il bottomOf che ha sotto, o le scritte schiarite sparirebbero.
            prima + nome + punti + PIECES.replace(valore) { darken(it.value, use) } + if (use == Use.BACK && '\u0000' in valore) ";background-blend-mode:multiply" else ""
        }
        return if (via.isEmpty()) o else SPOTS.replace(o) { via[it.groupValues[1].toInt()] }
    }

    /** Colori scritti negli elementi: style, bgcolor e il color di font. Si scorre a mano e solo in avanti: il messaggio può essere enorme. */
    fun html(h: String): String {
        val o = StringBuilder(h.length + 1024); var da = 0; var i = 0
        while (true) {
            i = h.indexOf('<', i); if (i < 0 || i + 1 >= h.length) break
            if (h[i + 1].lowercaseChar() !in 'a'..'z') { i++; continue }
            i += 2
            // Dentro l'elemento: nome="valore", fino al ">". Il server scrive sempre le virgolette doppie.
            var nome = -1
            while (i < h.length && h[i] != '>') {
                val x = h[i]
                if (x.isWhitespace()) nome = i + 1
                else if (x == '"') {
                    val fine = h.indexOf('"', i + 1); if (fine < 0) return o.append(h, da, h.length).toString()
                    if (nome in 0 until i && h[i - 1] == '=') {
                        val n = h.substring(nome, min(i - 1, nome + 12)).lowercase()
                        if (n == "style" || n == "bgcolor" || n == "color") {
                            val v = h.substring(i + 1, fine)
                            // Nell'HTML vecchio il cancelletto spesso manca.
                            val c = v.trim().let { if (it.length == 6 && SIX.matches(it)) "#$it" else v }
                            o.append(h, da, i + 1).append(if (n == "style") css(v) else colour(c, n == "color")); da = fine
                        }
                    }
                    i = fine; nome = -1
                }
                i++
            }
        }
        return o.append(h, da, h.length).toString()
    }

    companion object {
        private val PROPERTIES = Regex("(^|[;{\\s])(color|-webkit-text-fill-color|background(?:-color|-image)?|border(?:-(?:top|right|bottom|left))?(?:-color)?|outline(?:-color)?|text-decoration(?:-color)?)(\\s*:)([^;{}]+)", RegexOption.IGNORE_CASE)
        private val PIECES = Regex("#[0-9a-f]{3,8}(?![\\w-])|(?<![\\w-])(?:rgb|hsl)a?\\([^()]*\\)|(?<![\\w#.-])[a-z]+(?![\\w(-])", RegexOption.IGNORE_CASE)
        private val SPOTS = Regex("\u0000(\\d+)\u0000"); private val SIX = Regex("[0-9a-fA-F]{6}"); private val FUNCTION = Regex("(rgb|hsl)a?\\(([^()]*)\\)"); private val SPACES = Regex("[\\s,/]+")
        private val NAMES: Map<String, String> = (
        "aliceblue f0f8ff antiquewhite faebd7 aqua 00ffff aquamarine 7fffd4 azure f0ffff beige f5f5dc bisque ffe4c4 black 000000 blanchedalmond ffebcd blue " +
        "0000ff blueviolet 8a2be2 brown a52a2a burlywood deb887 cadetblue 5f9ea0 chartreuse 7fff00 chocolate d2691e coral ff7f50 cornflowerblue 6495ed cornsilk " +
        "fff8dc crimson dc143c cyan 00ffff darkblue 00008b darkcyan 008b8b darkgoldenrod b8860b darkgray a9a9a9 darkgreen 006400 darkgrey a9a9a9 darkkhaki " +
        "bdb76b darkmagenta 8b008b darkolivegreen 556b2f darkorange ff8c00 darkorchid 9932cc darkred 8b0000 darksalmon e9967a darkseagreen 8fbc8f darkslateblue " +
        "483d8b darkslategray 2f4f4f darkslategrey 2f4f4f darkturquoise 00ced1 darkviolet 9400d3 deeppink ff1493 deepskyblue 00bfff dimgray 696969 dimgrey " +
        "696969 dodgerblue 1e90ff firebrick b22222 floralwhite fffaf0 forestgreen 228b22 fuchsia ff00ff gainsboro dcdcdc ghostwhite f8f8ff gold ffd700 " +
        "goldenrod daa520 gray 808080 green 008000 greenyellow adff2f grey 808080 honeydew f0fff0 hotpink ff69b4 indianred cd5c5c indigo 4b0082 ivory fffff0 " +
        "khaki f0e68c lavender e6e6fa lavenderblush fff0f5 lawngreen 7cfc00 lemonchiffon fffacd lightblue add8e6 lightcoral f08080 lightcyan e0ffff " +
        "lightgoldenrodyellow fafad2 lightgray d3d3d3 lightgreen 90ee90 lightgrey d3d3d3 lightpink ffb6c1 lightsalmon ffa07a lightseagreen 20b2aa lightskyblue " +
        "87cefa lightslategray 778899 lightslategrey 778899 lightsteelblue b0c4de lightyellow ffffe0 lime 00ff00 limegreen 32cd32 linen faf0e6 magenta ff00ff " +
        "maroon 800000 mediumaquamarine 66cdaa mediumblue 0000cd mediumorchid ba55d3 mediumpurple 9370db mediumseagreen 3cb371 mediumslateblue 7b68ee " +
        "mediumspringgreen 00fa9a mediumturquoise 48d1cc mediumvioletred c71585 midnightblue 191970 mintcream f5fffa mistyrose ffe4e1 moccasin ffe4b5 " +
        "navajowhite ffdead navy 000080 oldlace fdf5e6 olive 808000 olivedrab 6b8e23 orange ffa500 orangered ff4500 orchid da70d6 palegoldenrod eee8aa " +
        "palegreen 98fb98 paleturquoise afeeee palevioletred db7093 papayawhip ffefd5 peachpuff ffdab9 peru cd853f pink ffc0cb plum dda0dd powderblue b0e0e6 " +
        "purple 800080 rebeccapurple 663399 red ff0000 rosybrown bc8f8f royalblue 4169e1 saddlebrown 8b4513 salmon fa8072 sandybrown f4a460 seagreen 2e8b57 " +
        "seashell fff5ee sienna a0522d silver c0c0c0 skyblue 87ceeb slateblue 6a5acd slategray 708090 slategrey 708090 snow fffafa springgreen 00ff7f steelblue " +
        "4682b4 tan d2b48c teal 008080 thistle d8bfd8 tomato ff6347 turquoise 40e0d0 violet ee82ee wheat f5deb3 white ffffff whitesmoke f5f5f5 yellow ffff00 " +
        "yellowgreen 9acd32").split(' ').chunked(2).associate { it[0] to it[1] }
        private fun fromInt(n: Int) = doubleArrayOf((n shr 16 and 255) / 255.0, (n shr 8 and 255) / 255.0, (n and 255) / 255.0, 1.0)

        /** Un colour CSS come rosso, verde, blu e opacità fra 0 e 1; null se non lo è o dipende dal contesto. */
        fun read(s: String): DoubleArray? {
            val t = s.trim().lowercase(); val h = if (t.startsWith("#")) t.substring(1) else NAMES[t]
            if (h != null) {
                if (h.length !in listOf(3, 4, 6, 8) || h.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
                val c = (if (h.length < 6) h.map { "$it$it" } else h.chunked(2)).map { it.toInt(16) / 255.0 }
                return doubleArrayOf(c[0], c[1], c[2], c.getOrElse(3) { 1.0 })
            }
            val f = FUNCTION.matchEntire(t) ?: return null
            val v = f.groupValues[2].split(SPACES).filter { it.isNotEmpty() }; if (v.size !in 3..4) return null
            val n = v.map { it.removeSuffix("%").removeSuffix("deg").toDoubleOrNull()?.takeIf { x -> x.isFinite() } ?: return null }
            fun uno(x: Double) = x.coerceIn(0.0, 1.0)
            val a = if (v.size < 4) 1.0 else uno(if (v[3].endsWith("%")) n[3] / 100 else n[3])
            if (f.groupValues[1] == "rgb") { val c = (0..2).map { uno(if (v[it].endsWith("%")) n[it] / 100 else n[it] / 255) }; return doubleArrayOf(c[0], c[1], c[2], a) }
            val sat = uno(n[1] / 100); val l = uno(n[2] / 100)
            fun k(i: Int): Double { val m = ((i + n[0] / 30) % 12 + 12) % 12; return l - sat * min(l, 1 - l) * max(-1.0, min(min(m - 3, 9 - m), 1.0)) }
            return doubleArrayOf(k(0), k(8), k(4), a)
        }
        // OKLab: qui "chiaro" vuol dire chiaro per l'occhio, così il giallo conta come chiaro e il blu come scuro.
        private fun linear(c: Double) = if (c <= .04045) c / 12.92 else ((c + .055) / 1.055).pow(2.4)
        private fun curve(c: Double) = if (c <= .0031308) 12.92 * c else 1.055 * c.pow(1 / 2.4) - .055
        private fun toLab(c: DoubleArray): DoubleArray {
            val r = linear(c[0]); val g = linear(c[1]); val b = linear(c[2])
            val l = Math.cbrt(.4122214708 * r + .5363325363 * g + .0514459929 * b); val m = Math.cbrt(.2119034982 * r + .6806995451 * g + .1073969566 * b); val s = Math.cbrt(.0883024619 * r + .2817188376 * g + .6299787005 * b)
            return doubleArrayOf(.2104542553 * l + .793617785 * m - .0040720468 * s, 1.9779984951 * l - 2.428592205 * m + .4505937099 * s, .0259040371 * l + .7827717662 * m - .808675766 * s)
        }
        private fun fromLab(l0: Double, a: Double, b: Double, opacity: Double): String {
            val l = (l0 + .3963377774 * a + .2158037573 * b).pow(3); val m = (l0 - .1055613458 * a - .0638541728 * b).pow(3); val s = (l0 - .0894841775 * a - 1.291485548 * b).pow(3)
            val c = listOf(4.0767416621 * l - 3.3077115913 * m + .2309699292 * s, -1.2684380046 * l + 2.6097574011 * m - .3413193965 * s, -.0041960863 * l - .7034186147 * m + 1.707614701 * s).map { (curve(max(0.0, it)).coerceIn(0.0, 1.0) * 255).roundToInt() }
            return if (opacity >= 1) "#" + c.joinToString("") { it.toString(16).padStart(2, '0') } else "rgba(${c[0]}, ${c[1]}, ${c[2]}, ${(opacity * 1000).roundToInt() / 1000.0})"
        }
    }
}
