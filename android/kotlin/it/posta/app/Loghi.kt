package it.posta.app

/** I marchi dei servizi di posta: quelli a un colore per il menu (m_, presi da web/src/loghiMono.ts) e quelli a colori per scegliere (s_, da web/src/loghi). */
internal object Loghi {
    /** Servizi che usano il logo di un altro, come in Logo.tsx. */
    private val COME = mapOf("m365" to "microsoft", "alice" to "tim", "ionosde" to "ionos", "zohocom" to "zoho")
    private val MONO = mapOf("aol" to R.drawable.m_aol, "aruba" to R.drawable.m_aruba, "arubapec" to R.drawable.m_arubapec, "fastmail" to R.drawable.m_fastmail, "freenet" to R.drawable.m_freenet, "gmail" to R.drawable.m_gmail, "gmx" to R.drawable.m_gmx, "icloud" to R.drawable.m_icloud, "infomaniak" to R.drawable.m_infomaniak, "ionos" to R.drawable.m_ionos, "libero" to R.drawable.m_libero, "mailbox" to R.drawable.m_mailbox, "microsoft" to R.drawable.m_microsoft, "outlook" to R.drawable.m_outlook, "ovh" to R.drawable.m_ovh, "posteo" to R.drawable.m_posteo, "proton" to R.drawable.m_proton, "strato" to R.drawable.m_strato, "tim" to R.drawable.m_tim, "tiscali" to R.drawable.m_tiscali, "tonline" to R.drawable.m_tonline, "virgilio" to R.drawable.m_virgilio, "webde" to R.drawable.m_webde, "yahoo" to R.drawable.m_yahoo, "zoho" to R.drawable.m_zoho)
    private val PIENI = mapOf("aol" to R.drawable.s_aol, "aruba" to R.drawable.s_aruba, "arubapec" to R.drawable.s_arubapec, "fastmail" to R.drawable.s_fastmail, "freenet" to R.drawable.s_freenet, "gmail" to R.drawable.s_gmail, "gmx" to R.drawable.s_gmx, "google" to R.drawable.s_google, "icloud" to R.drawable.s_icloud, "infomaniak" to R.drawable.s_infomaniak, "ionos" to R.drawable.s_ionos, "libero" to R.drawable.s_libero, "mailbox" to R.drawable.s_mailbox, "microsoft" to R.drawable.s_microsoft, "nextcloud" to R.drawable.s_nextcloud, "outlook" to R.drawable.s_outlook, "ovh" to R.drawable.s_ovh, "posteo" to R.drawable.s_posteo, "proton" to R.drawable.s_proton, "strato" to R.drawable.s_strato, "tim" to R.drawable.s_tim, "tiscali" to R.drawable.s_tiscali, "tonline" to R.drawable.s_tonline, "virgilio" to R.drawable.s_virgilio, "webde" to R.drawable.s_webde, "yahoo" to R.drawable.s_yahoo, "zoho" to R.drawable.s_zoho)
    private val TUTTI by lazy { Fornitori.tutti { it } }
    /** Per una casella: una busta se il servizio non è fra quelli conosciuti. */
    fun mono(c: Casella): Int = (Fornitori.di(TUTTI, c.email) ?: Fornitori.delServer(TUTTI, c.dati.optJSONObject("imap")?.optString("host") ?: ""))?.let { MONO[COME[it.id] ?: it.id] } ?: R.drawable.i_non_letto
    /** 0 se non c'è. */
    fun pieno(id: String): Int = PIENI[COME[id] ?: id] ?: 0
}
