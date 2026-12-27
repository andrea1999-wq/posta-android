package it.posta.app

/** The filters typed in the search ("da:anna@example.com oggetto:ciao"), in the three languages together: as webui/web/src/filters.ts. The server reads them; here they only become buttons. */
internal enum class MailFilter(keyNames: String, valuesOf: String?, private val writtenAll: List<String>) {
    FROM("da|from|von|mittente|sender|absender", null, listOf("da:", "from:", "von:")),
    A("a|to|an|destinatario|recipient|empfänger", null, listOf("a:", "to:", "an:")),
    SUBJECT("oggetto|subject|betreff", null, listOf("oggetto:", "subject:", "betreff:")),
    ATTACHMENTS("ha|con|has|with|hat|mit", "allegat[oi]|attachments?|anhang|anhänge", listOf("ha:allegato", "has:attachment", "hat:anhang")),
    NOT_READ("è|e|is|ist", "non-?lett[oaie]|da-?leggere|unread|ungelesen", listOf("è:nonletto", "is:unread", "ist:ungelesen")),
    STAR("è|e|is|ist", "contrassegnat[oaie]|stella|importante|starred|flagged|important|markiert|wichtig", listOf("è:contrassegnata", "is:starred", "ist:markiert")),
    AFTER("dopo|after|since|nach|seit", null, listOf("dopo:", "after:", "nach:")),
    BEFORE("prima|before|vor", null, listOf("prima:", "before:", "vor:"));

    private val search = Regex("(^|\\s)(?:$keyNames)\\s*:\\s*" + if (valuesOf != null) "($valuesOf)(?=\\s|$)" else "(\"[^\"]*\"?|[^\\s\"]+)", RegexOption.IGNORE_CASE)
    fun typed(languageNow: String) = writtenAll[when (languageNow) { "en" -> 1; "de" -> 2; else -> 0 }]
    /** What it's set to, or null. */
    fun amount(q: String) = search.find(q)?.groupValues?.get(2)?.replace("\"", "")?.trim()?.ifEmpty { null }
    fun without(q: String) = search.replaceFirst(q, "$1").replace(Regex("\\s+"), " ").trim()
    /** With an empty value it's left to be completed. */
    fun having(q: String, languageNow: String, amount: String = "") = (without(q) + " " + typed(languageNow) + if (' ' in amount) "\"$amount\"" else amount).trim()

    companion object {
        private val PERSON = Regex("(^|\\s)(da|from|von|mittente|sender|absender|a|to|an|destinatario|recipient|empfänger|cc)(\\s*:\\s*)\"?([^\\s\":]*)$", RegexOption.IGNORE_CASE)
        /** What is being typed, for the suggestions, and whether it's the person after "da:". */
        fun typing(q: String): Pair<String, Boolean> = PERSON.find(q)?.let { it.groupValues[4] to true } ?: (q.trim() to false)
        /** A contact was chosen: it completes the filter being typed, or becomes the search. */
        fun withPerson(q: String, address: String) = PERSON.find(q)?.let { q.substring(0, it.range.first) + it.groupValues[1] + it.groupValues[2] + ":" + address } ?: address
        private fun flat(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
        /** Latest searches matching what is typed, those that start like it first; all of them when nothing is. */
        fun recents(l: List<String>, q: String, howManyOf: Int): List<String> {
            val t = flat(q.trim()); if (t.isEmpty()) return l
            return l.filter { flat(it).let { x -> t in x && x != t } }.sortedBy { !flat(it).startsWith(t) }.take(howManyOf)
        }
        /** Searched again it goes back to the top. */
        fun addTo(l: List<String>, q: String) = (listOf(q) + l.filter { !it.equals(q, true) }).take(50)
    }
}
