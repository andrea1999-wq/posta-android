package it.posta.app

/** How much attachments can weigh, as web/src/attachmentLimit.ts. */
internal object Peso {
    /** Which of the chosen files fit, in order, with `usati` bytes already taken. Unknown sizes (-1) pass: the server has the last word. */
    fun entrano(scelti: List<Long>, usati: Long, limite: Long): List<Boolean> {
        var n = usati
        return scelti.map { p -> (limite < 0 || p < 0 || n + p <= limite).also { if (it && p > 0) n += p } }
    }
    /** Says that the message leaves with its files; nothing to say if there are none. */
    fun conAllegati(quanti: Int, peso: Long, tr: (String, Array<Any>) -> String) = if (quanti == 0) "" else if (quanti == 1) tr("con 1 allegato ({0})", arrayOf(mega(peso))) else tr("con {0} allegati ({1})", arrayOf(quanti, mega(peso)))
    fun unisci(a: String, b: String) = if (b.isEmpty()) a else "$a · $b"
    fun mega(n: Long) = String.format(java.util.Locale.getDefault(), "%.1f MB", n / 1048576.0)
}
