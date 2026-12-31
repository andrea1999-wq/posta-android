package it.posta.app

/** How much attachments can weigh, as web/src/writing/attachmentLimit.ts. */
internal object Weight {
    /**
     * Which of the chosen files fit, in order, with `used` bytes already taken. Unknown sizes (-1) pass: the server has
     * the last word.
     */
    fun comeIn(sizes: List<Long>, used: Long, limit: Long): List<Boolean> {
        var n = used
        return sizes.map { p -> (limit < 0 || p < 0 || n + p <= limit).also { if (it && p > 0) n += p } }
    }

    /** Says that the message leaves with its files; nothing to say if there are none. */
    fun withAttachments(howMany: Int, bulk: Long, tr: (String, Array<Any>) -> String) =
        if (howMany == 0) ""
        else if (howMany == 1) tr("con 1 allegato ({0})", arrayOf(mega(bulk)))
        else tr("con {0} allegati ({1})", arrayOf(howMany, mega(bulk)))

    fun joinUp(a: String, b: String) = if (b.isEmpty()) a else "$a · $b"

    fun mega(n: Long) = String.format(java.util.Locale.getDefault(), "%.1f MB", n / 1048576.0)
}
