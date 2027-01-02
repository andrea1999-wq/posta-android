package it.posta.app

/**
 * The sections of the settings: the same names, order and colours as the web page (`SECTIONS` in sections.tsx) and the
 * PC app.
 */
internal data class Section(val id: String, val label: String, val about: String, val hue: Int)

internal object Sections {
    val ALL =
        listOf(
            Section("aspetto", "Aspetto", "Tema, colore, dimensioni e lingua", 0xFF8B5CF6.toInt()),
            Section("elenco", "Elenco", "Come si vedono i messaggi e il menu", 0xFF2563EB.toInt()),
            Section("lettura", "Lettura", "Immagini, pixel e allegati di ciò che ricevi", 0xFF0E7F9C.toInt()),
            Section("scrittura", "Scrittura", "Invio, pixel di lettura e file grandi", 0xFFC2570C.toInt()),
            Section("firme", "Firme", "Con foto, colori e icone, per tutte le caselle o per una", 0xFF7E22CE.toInt()),
            Section(
                "risposte",
                "Risposte§pronte",
                "Testi pronti, e la risposta automatica quando sei via",
                0xFF4D7C0F.toInt(),
            ),
            Section(
                "maschere",
                "Indirizzi maschera",
                "Indirizzi da dare in giro al posto del tuo, con DuckDuckGo e Firefox Relay",
                0xFF92400E.toInt(),
            ),
            Section("filtri", "Filtri", "Gruppi, categorie, contrassegni e spam", 0xFF15803D.toInt()),
            Section("notifiche", "Notifiche", "Quando avvisarti della posta e che cosa mostrare", 0xFFDC2626.toInt()),
            Section(
                "calendario",
                "Calendario",
                "Notifiche degli appuntamenti, promemoria e inviti",
                0xFF0F766E.toInt(),
            ),
            Section("sicurezza", "Sicurezza", "Password, blocco dell'app e server", 0xFF4F46E5.toInt()),
            Section(
                "trasferimenti",
                "Esporta e importa",
                "La posta di una casella e le impostazioni in un file, e viceversa",
                0xFF0369A1.toInt(),
            ),
            Section("assistenti", "Assistenti", "Chi può usare la tua posta al posto tuo", 0xFFBE185D.toInt()),
            Section(
                "utenti",
                "Utenti",
                "Chi usa questo server, chi lo gestisce e quanto può usare",
                0xFFA21CAF.toInt(),
            ),
            Section("accessi", "Accessi e aggiornamenti", "Versione dell'app, Google e Microsoft", 0xFFA16207.toInt()),
        )

    fun at(id: String) = ALL.indexOfFirst { it.id == id }

    /** Which way the page moves: 1 comes in from the right, -1 from the left. */
    fun way(from: Int, to: Int) = if (to > from) 1 else -1

    /** `how` of the first colour in the second one, without transparency. */
    fun mix(a: Int, b: Int, how: Float): Int {
        fun c(s: Int) = Math.round((a shr s and 255) * how + (b shr s and 255) * (1 - how))
        return (255 shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }
}
