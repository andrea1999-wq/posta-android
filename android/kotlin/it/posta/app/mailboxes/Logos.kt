package it.posta.app

/**
 * The brands of the mail services: the single-colour ones for the menu (m_, taken from web/src/mailboxes/monoLogos.ts)
 * and the coloured ones for choosing (s_, from web/src/mailboxes/logos).
 */
internal object Logos {
    /** Services that use another one's logo, as in Logo.tsx. */
    private val HOW =
        mapOf(
            "m365" to "microsoft",
            "alice" to "tim",
            "ionosde" to "ionos",
            "postecertifica" to "postecert",
            "zohocom" to "zoho",
        )
    private val MONO =
        mapOf(
            "aol" to R.drawable.m_aol,
            "aruba" to R.drawable.m_aruba,
            "arubapec" to R.drawable.m_arubapec,
            "fastmail" to R.drawable.m_fastmail,
            "freenet" to R.drawable.m_freenet,
            "gmail" to R.drawable.m_gmail,
            "gmx" to R.drawable.m_gmx,
            "icloud" to R.drawable.m_icloud,
            "infomaniak" to R.drawable.m_infomaniak,
            "ionos" to R.drawable.m_ionos,
            "libero" to R.drawable.m_libero,
            "mailbox" to R.drawable.m_mailbox,
            "microsoft" to R.drawable.m_microsoft,
            "outlook" to R.drawable.m_outlook,
            "ovh" to R.drawable.m_ovh,
            "postecert" to R.drawable.m_postecert,
            "posteo" to R.drawable.m_posteo,
            "strato" to R.drawable.m_strato,
            "tim" to R.drawable.m_tim,
            "tiscali" to R.drawable.m_tiscali,
            "tonline" to R.drawable.m_tonline,
            "virgilio" to R.drawable.m_virgilio,
            "webde" to R.drawable.m_webde,
            "yahoo" to R.drawable.m_yahoo,
            "zoho" to R.drawable.m_zoho,
        )
    private val FULL_ALL =
        mapOf(
            "aol" to R.drawable.s_aol,
            "aruba" to R.drawable.s_aruba,
            "arubapec" to R.drawable.s_arubapec,
            "fastmail" to R.drawable.s_fastmail,
            "freenet" to R.drawable.s_freenet,
            "gmail" to R.drawable.s_gmail,
            "gmx" to R.drawable.s_gmx,
            "google" to R.drawable.s_google,
            "icloud" to R.drawable.s_icloud,
            "infomaniak" to R.drawable.s_infomaniak,
            "ionos" to R.drawable.s_ionos,
            "libero" to R.drawable.s_libero,
            "mailbox" to R.drawable.s_mailbox,
            "microsoft" to R.drawable.s_microsoft,
            "nextcloud" to R.drawable.s_nextcloud,
            "outlook" to R.drawable.s_outlook,
            "ovh" to R.drawable.s_ovh,
            "postecert" to R.drawable.s_postecert,
            "posteo" to R.drawable.s_posteo,
            "strato" to R.drawable.s_strato,
            "tim" to R.drawable.s_tim,
            "tiscali" to R.drawable.s_tiscali,
            "tonline" to R.drawable.s_tonline,
            "virgilio" to R.drawable.s_virgilio,
            "webde" to R.drawable.s_webde,
            "yahoo" to R.drawable.s_yahoo,
            "zoho" to R.drawable.s_zoho,
        )
    private val ALL by lazy { Providers.all { it } }

    /** For a mailbox: an envelope if the service is not a known one. */
    fun mono(c: Mailbox): Int =
        (Providers.ofAddress(ALL, c.email)
                ?: Providers.fromServer(ALL, c.store.optJSONObject("imap")?.optString("host") ?: ""))
            ?.let { MONO[HOW[it.id] ?: it.id] } ?: R.drawable.i_unread

    /** 0 if there is none. */
    fun full(id: String): Int = FULL_ALL[HOW[id] ?: id] ?: 0
}
