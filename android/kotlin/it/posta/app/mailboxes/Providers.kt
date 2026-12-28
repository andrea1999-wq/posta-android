package it.posta.app

import org.json.JSONObject

internal class Server(val host: String, val bring: Int, val tls: String)
/** Un servizio di posta con i server già pronti. */
internal class Provider(
    val id: String, val label: String, val domains: List<String>, val imap: Server?, val smtp: Server?, /** Salvare una copia in Inviati: no se lo fa già il servizio. */ val copyOut: Boolean = false, /** Fra i pulsanti; gli altri stanno nell'elenco. */ val firstOne: Boolean = false,
    /** Il nome utente è solo la parte prima della @. */ val withoutDomain: Boolean = false, /** Serve una password creata apposta. */ val forApp: Boolean = false, /** Si entra dal sito di Google o Microsoft. */ val site: String? = null,
    val note: String? = null, val link: String? = null, /** Con i programmi di posta non può funzionare: il motivo. */ val closed: String? = null,
)

/** Gli stessi di FORNITORI in web/src/mailboxes/accountForm.ts: Prove.kt controlla che restino uguali. */
internal object Providers {
    /** Yahoo's addresses in every country where it still gives them. */
    val YAHOO = listOf("yahoo.com", "yahoo.it", "yahoo.de", "yahoo.fr", "yahoo.es", "yahoo.co.uk", "ymail.com", "rocketmail.com", "myyahoo.com") +
        listOf("at", "be", "ca", "cz", "dk", "fi", "gr", "hu", "ie", "in", "nl", "no", "pl", "pt", "ro", "se").map { "yahoo.$it" } + listOf("id", "in", "nz", "th", "za").map { "yahoo.co.$it" } +
        listOf("ar", "au", "br", "hk", "mx", "ph", "sg", "tr", "tw", "vn").map { "yahoo.com.$it" }
    fun everyone(s: (String) -> String) = listOf(
        Provider("gmail", "Gmail", listOf("gmail.com", "googlemail.com"), Server("imap.gmail.com", 993, "tls"), Server("smtp.gmail.com", 465, "tls"), firstOne = true, forApp = true, site = "google", note = s("Serve una “password per le app”, con la verifica in due passaggi di Google attiva. Quella normale non funziona."), link = "https://myaccount.google.com/apppasswords"),
        Provider("outlook", s("Outlook e Hotmail"), listOf("outlook.com", "outlook.it", "outlook.de", "outlook.fr", "outlook.es", "hotmail.com", "hotmail.it", "hotmail.de", "hotmail.fr", "hotmail.es", "hotmail.co.uk", "live.com", "live.it", "live.de", "live.fr", "msn.com"), null, null, firstOne = true, site = "microsoft"),
        Provider("m365", "Microsoft 365", emptyList(), null, null, firstOne = true, site = "microsoft"),
        Provider("icloud", "iCloud", listOf("icloud.com", "me.com", "mac.com"), Server("imap.mail.me.com", 993, "tls"), Server("smtp.mail.me.com", 587, "starttls"), copyOut = true, firstOne = true, forApp = true, note = s("Serve una password specifica per le app."), link = "https://account.apple.com"),
        Provider("yahoo", "Yahoo", YAHOO, Server("imap.mail.yahoo.com", 993, "tls"), Server("smtp.mail.yahoo.com", 465, "tls"), copyOut = true, firstOne = true, forApp = true, note = s("Serve una password per le app."), link = "https://login.yahoo.com/account/security"),
        Provider("libero", "Libero", listOf("libero.it", "iol.it", "inwind.it", "blu.it"), Server("imapmail.libero.it", 993, "tls"), Server("smtp.libero.it", 465, "tls"), copyOut = true, firstOne = true, note = s("Con la verifica in due passaggi attiva serve una password specifica per le app.")),
        Provider("aruba", "Aruba", emptyList(), Server("imaps.aruba.it", 993, "tls"), Server("smtps.aruba.it", 465, "tls"), copyOut = true, firstOne = true, note = s("Per le caselle dei domini Aruba. La PEC ha un altro server: è nell’elenco.")),
        Provider("infomaniak", "Infomaniak", listOf("ik.me", "ikmail.com", "etik.com"), Server("mail.infomaniak.com", 993, "tls"), Server("mail.infomaniak.com", 465, "tls"), copyOut = true, firstOne = true),
        Provider("gmx", "GMX", listOf("gmx.de", "gmx.net", "gmx.at", "gmx.ch", "gmx.eu", "gmx.org", "gmx.info"), Server("imap.gmx.net", 993, "tls"), Server("mail.gmx.net", 465, "tls"), copyOut = true, firstOne = true, note = s("Prima va acceso l’accesso IMAP nelle impostazioni della casella, sul sito.")),
        Provider("webde", "WEB.DE", listOf("web.de"), Server("imap.web.de", 993, "tls"), Server("smtp.web.de", 465, "tls"), copyOut = true, firstOne = true, withoutDomain = true, note = s("Prima va acceso l’accesso IMAP nelle impostazioni della casella, sul sito.")),
        Provider("ovh", "OVH", emptyList(), Server("ssl0.ovh.net", 993, "tls"), Server("ssl0.ovh.net", 465, "tls"), copyOut = true, firstOne = true, note = s("Per le caselle dei domini OVH (MX Plan). Email Pro ed Exchange hanno un altro server: scrivilo a mano.")),
        Provider("alice", "Alice", listOf("alice.it"), Server("in.alice.it", 143, "starttls"), Server("out.alice.it", 587, "starttls"), copyOut = true),
        Provider("aol", "AOL", listOf("aol.com", "aol.de", "aol.it"), Server("imap.aol.com", 993, "tls"), Server("smtp.aol.com", 465, "tls"), copyOut = true, forApp = true, note = s("Serve una password per le app, dalla pagina di sicurezza di AOL.")),
        Provider("arubapec", "Aruba PEC", listOf("pec.it", "arubapec.it"), Server("imaps.pec.aruba.it", 993, "tls"), Server("smtps.pec.aruba.it", 465, "tls"), copyOut = true),
        Provider("fastmail", "Fastmail", listOf("fastmail.com", "fastmail.fm"), Server("imap.fastmail.com", 993, "tls"), Server("smtp.fastmail.com", 465, "tls"), copyOut = true, forApp = true, note = s("Serve una password per le app, da “Privacy & Security”.")),
        Provider("freenet", "Freenet", listOf("freenet.de"), Server("mx.freenet.de", 993, "tls"), Server("mx.freenet.de", 465, "tls"), copyOut = true),
        Provider("ionos", s("IONOS (Italia)"), emptyList(), Server("imap.ionos.it", 993, "tls"), Server("smtp.ionos.it", 465, "tls"), copyOut = true),
        Provider("ionosde", s("IONOS (Germania)"), emptyList(), Server("imap.ionos.de", 993, "tls"), Server("smtp.ionos.de", 465, "tls"), copyOut = true),
        Provider("mailbox", "mailbox.org", listOf("mailbox.org"), Server("imap.mailbox.org", 993, "tls"), Server("smtp.mailbox.org", 465, "tls"), copyOut = true),
        Provider("posteo", "Posteo", listOf("posteo.de", "posteo.net", "posteo.eu"), Server("posteo.de", 993, "tls"), Server("posteo.de", 465, "tls"), copyOut = true),
        Provider("proton", "Proton Mail", listOf("proton.me", "protonmail.com", "pm.me"), null, null, closed = s("Proton non lascia entrare i programmi di posta: serve il suo Bridge, che gira solo sul computer. Da un server come Posta non si può collegare.")),
        Provider("strato", "Strato", emptyList(), Server("imap.strato.de", 993, "tls"), Server("smtp.strato.de", 465, "tls"), copyOut = true),
        Provider("tonline", "T-Online", listOf("t-online.de", "magenta.de"), Server("secureimap.t-online.de", 993, "tls"), Server("securesmtp.t-online.de", 465, "tls"), copyOut = true, note = s("Serve la “Passwort für E-Mail-Programme”, diversa da quella del sito.")),
        Provider("tim", "TIM", listOf("tim.it"), Server("imap.tim.it", 143, "starttls"), Server("smtp.tim.it", 587, "starttls"), copyOut = true),
        Provider("tiscali", "Tiscali", listOf("tiscali.it"), Server("imap.tiscali.it", 993, "tls"), Server("smtp.tiscali.it", 465, "tls"), copyOut = true),
        Provider("virgilio", "Virgilio", listOf("virgilio.it"), Server("in.virgilio.it", 993, "tls"), Server("out.virgilio.it", 465, "tls"), copyOut = true),
        Provider("zoho", s("Zoho (Europa)"), listOf("zohomail.eu"), Server("imap.zoho.eu", 993, "tls"), Server("smtp.zoho.eu", 465, "tls"), note = s("Prima va acceso l’accesso IMAP nelle impostazioni della casella, sul sito.")),
        Provider("zohocom", s("Zoho (Stati Uniti)"), listOf("zohomail.com", "zoho.com"), Server("imap.zoho.com", 993, "tls"), Server("smtp.zoho.com", 465, "tls"), note = s("Prima va acceso l’accesso IMAP nelle impostazioni della casella, sul sito.")),
    )
    /** Come si possono usare qui: senza l'accesso dal sito resta la password, se c'è. */
    fun here(s: Screen): List<Provider> = everyone { s.tr(it) }.map { f -> if (f.site == null || f.site in Mail.signIns) f else Provider(f.id, f.label, f.domains, f.imap, f.smtp, f.copyOut, f.firstOne, f.withoutDomain, f.forApp, null, f.note, f.link,
        if (f.imap != null) f.closed else s.tr("{0} fa entrare solo dal sito di {1}, e su questo server non è ancora possibile.", f.label, FromTheSite.NAMES.getValue(f.site))) }
    fun of(l: List<Provider>, email: String) = email.substringAfter('@', "").trim().lowercase().let { d -> l.find { d in it.domains } }
    /** Il servizio che usa questo server: lo si riconosce anche dietro un dominio proprio. */
    fun fromServer(l: List<Provider>, host: String): Provider? { val h = host.lowercase(); return if (Regex("(^|\\.)(outlook|office365|office|hotmail|live)\\.com$").containsMatchIn(h)) l.find { it.id == "m365" } else l.find { it.imap?.host == h } }
    val ADDRESS = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@.]{2,}")
    fun bring(kind: String, tls: String) = if (kind == "imap") (if (tls == "tls") 993 else 143) else when (tls) { "tls" -> 465; "starttls" -> 587; else -> 25 }

    /** Mette i server nel modulo, tenendo quello che è già scritto. */
    fun withServer(v: JSONObject, imap: JSONObject, smtp: JSONObject, copyOut: Boolean) {
        // Una password scritta per un altro servizio non deve finire a questo.
        val before = v.getJSONObject("imap").optString("host"); val via = before.isNotEmpty() && before != imap.getString("host")
        for ((k, x) in listOf("imap" to imap, "smtp" to smtp)) v.getJSONObject(k).run { for (c in listOf("host", "port", "tls")) put(c, x.get(c)); put("user", x.str("user") ?: v.optString("email")); if (via) put("password", "") }
        v.put("appendSent", copyOut)
    }
    fun withProvider(v: JSONObject, f: Provider) { if (f.imap == null || f.smtp == null) return
        val u = v.optString("email").let { if (f.withoutDomain) it.substringBefore('@') else it }
        fun j(x: Server) = JSONObject().put("host", x.host).put("port", x.bring).put("tls", x.tls).put("user", u)
        withServer(v, j(f.imap), j(f.smtp), f.copyOut)
    }
}
