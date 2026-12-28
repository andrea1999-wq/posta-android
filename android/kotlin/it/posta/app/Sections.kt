package it.posta.app

/** The sections of the settings: the same names, order and colours as the web page (`SEZIONI` in SettingsDialog.tsx) and the PC app. */
internal data class Sezione(val id: String, val nome: String, val che: String, val tinta: Int, val icona: Int)
internal object Sezioni {
    val TUTTE = listOf(
        Sezione("aspetto", "Aspetto", "Tema, colore, dimensioni e lingua", 0xFF8B5CF6.toInt(), R.drawable.i_tavolozza),
        Sezione("elenco", "Elenco", "Come si vedono i messaggi e il menu", 0xFF2563EB.toInt(), R.drawable.i_elenco),
        Sezione("lettura", "Lettura", "Immagini, pixel, allegati e copia della posta", 0xFF0E7F9C.toInt(), R.drawable.i_letto),
        Sezione("scrittura", "Scrittura", "Firma, invio e file grandi", 0xFFC2570C.toInt(), R.drawable.i_penna),
        Sezione("filtri", "Filtri", "Gruppi, categorie, contrassegni e spam", 0xFF15803D.toInt(), R.drawable.i_filtro),
        Sezione("notifiche", "Notifiche", "Quando avvisarti e che cosa mostrare", 0xFFDC2626.toInt(), R.drawable.i_campana),
        Sezione("sicurezza", "Sicurezza", "Password, blocco dell'app e server", 0xFF4F46E5.toInt(), R.drawable.i_scudo),
        Sezione("assistenti", "Assistenti", "Chi può usare la tua posta al posto tuo", 0xFFBE185D.toInt(), R.drawable.i_assistente),
        Sezione("utenti", "Utenti", "Chi usa questo server, chi lo gestisce e quanto può usare", 0xFFA21CAF.toInt(), R.drawable.i_persone),
        Sezione("accessi", "Accessi", "Entrare dal sito di Google e Microsoft", 0xFFA16207.toInt(), R.drawable.i_chiave))
    fun dove(id: String?) = maxOf(0, TUTTE.indexOfFirst { it.id == id })
    /** Which way the page moves: 1 comes in from the right, -1 from the left. */
    fun verso(da: Int, a: Int) = if (a > da) 1 else -1
    /** `quanto` of the first colour in the second one, without transparency. */
    fun misto(a: Int, b: Int, quanto: Float): Int {
        fun c(s: Int) = Math.round((a shr s and 255) * quanto + (b shr s and 255) * (1 - quanto))
        return (255 shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }
}
/** How things move, the same everywhere: they start softly and slow down at the end. */
internal object Moto { val CURVA by lazy { android.view.animation.PathInterpolator(.3f, 0f, .15f, 1f) } }
