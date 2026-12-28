package it.posta.app

/** The filters typed in the search ("da:anna@example.com oggetto:ciao"), in the three languages together: as web/src/filters.ts. The server reads them; here they only become buttons. */
internal enum class Filtro(chiavi: String, valori: String?, private val scritti: List<String>) {
    CASELLA("casella|account|mailbox|postfach|konto", null, listOf("casella:", "mailbox:", "postfach:")),
    DA("da|from|von|mittente|sender|absender", null, listOf("da:", "from:", "von:")),
    A("a|to|an|destinatario|recipient|empfänger", null, listOf("a:", "to:", "an:")),
    OGGETTO("oggetto|subject|betreff", null, listOf("oggetto:", "subject:", "betreff:")),
    ALLEGATI("ha|con|has|with|hat|mit", "allegat[oi]|attachments?|anhang|anhänge", listOf("ha:allegato", "has:attachment", "hat:anhang")),
    NON_LETTI("è|e|is|ist", "non-?lett[oaie]|da-?leggere|unread|ungelesen", listOf("è:nonletto", "is:unread", "ist:ungelesen")),
    STELLA("è|e|is|ist", "contrassegnat[oaie]|stella|importante|starred|flagged|important|markiert|wichtig", listOf("è:contrassegnata", "is:starred", "ist:markiert")),
    DOPO("dopo|after|since|nach|seit", null, listOf("dopo:", "after:", "nach:")),
    PRIMA("prima|before|vor", null, listOf("prima:", "before:", "vor:"));

    private val cerca = Regex("(^|\\s)(?:$chiavi)\\s*:\\s*" + if (valori != null) "($valori)(?=\\s|$)" else "(\"[^\"]*\"?|[^\\s\"]+)", RegexOption.IGNORE_CASE)
    fun scritto(lingua: String) = scritti[when (lingua) { "en" -> 1; "de" -> 2; else -> 0 }]
    /** What it's set to, or null. */
    fun valore(q: String) = cerca.find(q)?.groupValues?.get(2)?.replace("\"", "")?.trim()?.ifEmpty { null }
    fun senza(q: String) = cerca.replaceFirst(q, "$1").replace(Regex("\\s+"), " ").trim()
    /** With an empty value it's left to be completed. */
    fun con(q: String, lingua: String, valore: String = "") = (/* One left halfway would swallow the new one: "da: oggetto:". */ senza(q.replace(A_META, "$1")) + " " + scritto(lingua) + if (' ' in valore) "\"$valore\"" else valore).trim()

    companion object {
        private val A_META = Regex("(^|\\s)(?:casella|account|mailbox|postfach|konto|da|from|von|mittente|sender|absender|a|to|an|destinatario|recipient|empfänger|oggetto|subject|betreff|dopo|after|since|nach|seit|prima|before|vor)\\s*:\\s*$", RegexOption.IGNORE_CASE)
        private val SCEGLIE = Regex("(^|\\s)(casella|account|mailbox|postfach|konto)(\\s*:\\s*)\"?([^\\s\":]*)$", RegexOption.IGNORE_CASE)
        /** What is written after "casella:" while choosing one, or null. */
        fun scegliendo(q: String): String? = SCEGLIE.find(q)?.groupValues?.get(4)
        /** The mailbox was chosen. The space after it ends the choice: one goes on with the rest of the search. */
        fun conCasella(q: String, indirizzo: String) = SCEGLIE.find(q)?.let { q.substring(0, it.range.first) + it.groupValues[1] + it.groupValues[2] + ":" + indirizzo + " " } ?: q
        /** Whether one of these (address, name) contains it. */
        fun contiene(testo: String, vararg dove: String) = dove.any { piana(testo) in piana(it) }
        private val PERSONA = Regex("(^|\\s)(da|from|von|mittente|sender|absender|a|to|an|destinatario|recipient|empfänger|cc)(\\s*:\\s*)\"?([^\\s\":]*)$", RegexOption.IGNORE_CASE)
        /** What is being typed, for the suggestions, and whether it's the person after "da:". */
        fun scrivendo(q: String): Pair<String, Boolean> = PERSONA.find(q)?.let { it.groupValues[4] to true } ?: (q.trim() to false)
        /** A contact was chosen: it completes the filter being typed, or becomes the search. */
        fun conPersona(q: String, indirizzo: String) = PERSONA.find(q)?.let { q.substring(0, it.range.first) + it.groupValues[1] + it.groupValues[2] + ":" + indirizzo } ?: indirizzo
        private fun piana(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
        /** Latest searches matching what is typed, those that start like it first; all of them when nothing is. */
        fun recenti(l: List<String>, q: String, quante: Int): List<String> {
            val t = piana(q.trim()); if (t.isEmpty()) return l
            return l.filter { piana(it).let { x -> t in x && x != t } }.sortedBy { !piana(it).startsWith(t) }.take(quante)
        }
        /** Searched again it goes back to the top. */
        fun aggiungi(l: List<String>, q: String) = (listOf(q) + l.filter { !it.equals(q, true) }).take(50)
    }
}
