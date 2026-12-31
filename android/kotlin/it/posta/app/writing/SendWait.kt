package it.posta.app

/** The wait between "Send" and the message leaving, as on the site. */
internal object SendWait {
    fun departure(ms: Long, tr: (String, Any) -> String): String {
        val s = (ms + 999) / 1000
        return if (s <= 1L) tr("Parte fra 1 secondo", "")
        else if (s <= 60) tr("Parte fra {0} secondi", s)
        else tr("Parte fra {0} minuti", "${s / 60}:${(s % 60).toString().padStart(2, '0')}")
    }
}
