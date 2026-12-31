package it.posta.app

/** A ready-made reply without a look of its own, as text to be written here, and back. */
internal object PlainText {
    private val MARKS =
        listOf("&nbsp;" to " ", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&amp;" to "&")

    /** Null: it has a look, which would be lost. */
    fun of(html: String): String? {
        val o = StringBuilder()
        var at = 0
        var empty = false
        while (true) {
            val n = html.indexOf('<', at)
            if (n < 0) break
            val end = html.indexOf('>', n)
            if (end < 0) return null
            o.append(html, at, n)
            val bare = empty && n == at
            empty = false
            when (html.substring(n + 1, end).trimEnd('/').trim()) {
                "div",
                "p" -> empty = true
                // The one that holds an empty line open says nothing more.
                "br" -> if (!bare) o.append('\n')
                "/div",
                "/p" -> o.append('\n')
                else -> return null
            }
            at = end + 1
        }
        o.append(html, at, html.length)
        return MARKS.fold(o.toString()) { t, (k, x) -> t.replace(k, x) }.trimEnd()
    }

    fun html(t: String) =
        t.trimEnd().lines().joinToString("") { l ->
            if (l.isBlank()) "<div><br></div>"
            else "<div>" + l.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</div>"
        }
}
