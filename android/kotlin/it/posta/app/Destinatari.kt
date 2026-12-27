package it.posta.app

/** Più destinatari in un campo: dopo un indirizzo intero anche uno spazio, un a capo o un punto e virgola separano. Come web/src/recipients.ts. */
internal object Destinatari {
    private val INTERO = Regex("[^\\s@<>()\",;:]+@[^\\s@<>()\",;:]+\\.[^\\s@<>()\",;:]+"); private val CON_NOME = Regex("<[^<>]+>$")
    fun dividi(s: String): String {
        val out = StringBuilder(); var pezzo = StringBuilder(); var virgolette = false; var angolo = false; var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '"') virgolette = !virgolette else if (c == '<' && !virgolette) angolo = true else if (c == '>' && !virgolette) angolo = false
            if (!virgolette && !angolo) {
                if (c == ',' || c == ';') { out.append(','); pezzo = StringBuilder(); i++; continue }
                if (c.isWhitespace()) {
                    val p = pezzo.trim()
                    if (INTERO.matches(p) || CON_NOME.containsMatchIn(p)) {
                        var j = i; while (j < s.length && s[j].isWhitespace()) j++
                        // Un indirizzo può essere anche il nome: "a@example.com <a@example.com>".
                        if (j == s.length || s[j] !in "<,;") { out.append(", "); pezzo = StringBuilder(); i = j; continue }
                    }
                }
            }
            out.append(c); pezzo.append(c); i++
        }
        return out.toString()
    }
}
