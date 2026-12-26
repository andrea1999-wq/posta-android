package it.posta.app

import org.json.JSONObject

internal class Server(val host: String, val porta: Int, val tls: String)
/** Un servizio di posta con i server già pronti. */
internal class Fornitore(
    val id: String, val nome: String, val domini: List<String>, val imap: Server?, val smtp: Server?, /** Salvare una copia in Inviati: no se lo fa già il servizio. */ val copia: Boolean = false, /** Fra i pulsanti; gli altri stanno nell'elenco. */ val primo: Boolean = false,
    /** Il nome utente è solo la parte prima della @. */ val senzaDominio: Boolean = false, /** Serve una password creata apposta. */ val perApp: Boolean = false, /** Si entra dal sito di Google o Microsoft. */ val sito: String? = null,
    val nota: String? = null, val link: String? = null, /** Con i programmi di posta non può funzionare: il motivo. */ val chiuso: String? = null,
)

/** Gli stessi di FORNITORI in web/src/accountForm.ts: Prove.kt controlla che restino uguali. */
internal object Fornitori {
    /** Yahoo's addresses in every country where it still gives them. */
    val YAHOO = listOf("yahoo.com", "yahoo.it", "yahoo.de", "yahoo.fr", "yahoo.es", "yahoo.co.uk", "ymail.com", "rocketmail.com", "myyahoo.com") +
        listOf("at", "be", "ca", "cz", "dk", "fi", "gr", "hu", "ie", "in", "nl", "no", "pl", "pt", "ro", "se").map { "yahoo.$it" } + listOf("id", "in", "nz", "th", "za").map { "yahoo.co.$it" } +
        listOf("ar", "au", "br", "hk", "mx", "ph", "sg", "tr", "tw", "vn").map { "yahoo.com.$it" }
    fun tutti(s: (String) -> String) = listOf(
        Fornitore("gmail", "Gmail", listOf("gmail.com", "googlemail.com"), Server("imap.gmail.com", 993, "tls"), Server("smtp.gmail.com", 465, "tls"), primo = true, perApp = true, sito = "google", nota = s("Serve una “password per le app”, con la verifica in due passaggi di Google attiva. Quella normale non funziona."), link = "https://myaccount.google.com/apppasswords"),
        Fornitore("outlook", s("Outlook e Hotmail"), listOf("outlook.com", "outlook.it", "outlook.de", "outlook.fr", "outlook.es", "hotmail.com", "hotmail.it", "hotmail.de", "hotmail.fr", "hotmail.es", "hotmail.co.uk", "live.com", "live.it", "live.de", "live.fr", "msn.com"), null, null, primo = true, sito = "microsoft"),
        Fornitore("m365", "Microsoft 365", emptyList(), null, null, primo = true, sito = "microsoft"),
        Fornitore("icloud", "iCloud", listOf("icloud.com", "me.com", "mac.com"), Server("imap.mail.me.com", 993, "tls"), Server("smtp.mail.me.com", 587, "starttls"), copia = true, primo = true, perApp = true, nota = s("Serve una password specifica per le app."), link = "https://account.apple.com"),
        Fornitore("yahoo", "Yahoo", YAHOO, Server("imap.mail.yahoo.com", 993, "tls"), Server("smtp.mail.yahoo.com", 465, "tls"), copia = true, primo = true, perApp = true, nota = s("Serve una password per le app."), link = "https://login.yahoo.com/account/security"),
        Fornitore("libero", "Libero", listOf("libero.it", "iol.it", "inwind.it", "blu.it"), Server("imapmail.libero.it", 993, "tls"), Server("smtp.libero.it", 465, "tls"), copia = true, primo = true, nota = s("Con la verifica in due passaggi attiva serve una password specifica per le app.")),
        Fornitore("aruba", "Aruba", emptyList(), Server("imaps.aruba.it", 993, "tls"), Server("smtps.aruba.it", 465, "tls"), copia = true, primo = true, nota = s("Per le caselle dei domini Aruba. La PEC ha un altro server: è nell’elenco.")),
        Fornitore("infomaniak", "Infomaniak", listOf("ik.me", "ikmail.com", "etik.com"), Server("mail.infomaniak.com", 993, "tls"), Server("mail.infomaniak.com", 465, "tls"), copia = true, primo = true),
        Fornitore("gmx", "GMX", listOf("gmx.de", "gmx.net", "gmx.at", "gmx.ch", "gmx.eu", "gmx.org", "gmx.info"), Server("imap.gmx.net", 993, "tls"), Server("mail.gmx.net", 465, "tls"), copia = true, primo = true, nota = s("Prima va acceso l’accesso IMAP nelle impostazioni della casella, sul sito.")),
        Fornitore("webde", "WEB.DE", listOf("web.de"), Server("imap.web.de", 993, "tls"), Server("smtp.web.de", 465, "tls"), copia = true, primo = true, senzaDominio = true, nota = s("Prima va acceso l’accesso IMAP nelle impostazioni della casella, sul sito.")),
        Fornitore("ovh", "OVH", emptyList(), Server("ssl0.ovh.net", 993, "tls"), Server("ssl0.ovh.net", 465, "tls"), copia = true, primo = true, nota = s("Per le caselle dei domini OVH (MX Plan). Email Pro ed Exchange hanno un altro server: scrivilo a mano.")),
        Fornitore("alice", "Alice", listOf("alice.it"), Server("in.alice.it", 143, "starttls"), Server("out.alice.it", 587, "starttls"), copia = true),
        Fornitore("aol", "AOL", listOf("aol.com", "aol.de", "aol.it"), Server("imap.aol.com", 993, "tls"), Server("smtp.aol.com", 465, "tls"), copia = true, perApp = true, nota = s("Serve una password per le app, dalla pagina di sicurezza di AOL.")),
        Fornitore("arubapec", "Aruba PEC", listOf("pec.it", "arubapec.it"), Server("imaps.pec.aruba.it", 993, "tls"), Server("smtps.pec.aruba.it", 465, "tls"), copia = true),
        Fornitore("fastmail", "Fastmail", listOf("fastmail.com", "fastmail.fm"), Server("imap.fastmail.com", 993, "tls"), Server("smtp.fastmail.com", 465, "tls"), copia = true, perApp = true, nota = s("Serve una password per le app, da “Privacy & Security”.")),
        Fornitore("freenet", "Freenet", listOf("freenet.de"), Server("mx.freenet.de", 993, "tls"), Server("mx.freenet.de", 465, "tls"), copia = true),
        Fornitore("ionos", s("IONOS (Italia)"), emptyList(), Server("imap.ionos.it", 993, "tls"), Server("smtp.ionos.it", 465, "tls"), copia = true),
        Fornitore("ionosde", s("IONOS (Germania)"), emptyList(), Server("imap.ionos.de", 993, "tls"), Server("smtp.ionos.de", 465, "tls"), copia = true),
        Fornitore("mailbox", "mailbox.org", listOf("mailbox.org"), Server("imap.mailbox.org", 993, "tls"), Server("smtp.mailbox.org", 465, "tls"), copia = true),
        Fornitore("posteo", "Posteo", listOf("posteo.de", "posteo.net", "posteo.eu"), Server("posteo.de", 993, "tls"), Server("posteo.de", 465, "tls"), copia = true),
        Fornitore("proton", "Proton Mail", listOf("proton.me", "protonmail.com", "pm.me"), null, null, chiuso = s("Proton non lascia entrare i programmi di posta: serve il suo Bridge, che gira solo sul computer. Da un server come Posta non si può collegare.")),
        Fornitore("strato", "Strato", emptyList(), Server("imap.strato.de", 993, "tls"), Server("smtp.strato.de", 465, "tls"), copia = true),
        Fornitore("tonline", "T-Online", listOf("t-online.de", "magenta.de"), Server("secureimap.t-online.de", 993, "tls"), Server("securesmtp.t-online.de", 465, "tls"), copia = true, nota = s("Serve la “Passwort für E-Mail-Programme”, diversa da quella del sito.")),
        Fornitore("tim", "TIM", listOf("tim.it"), Server("imap.tim.it", 143, "starttls"), Server("smtp.tim.it", 587, "starttls"), copia = true),
        Fornitore("tiscali", "Tiscali", listOf("tiscali.it"), Server("imap.tiscali.it", 993, "tls"), Server("smtp.tiscali.it", 465, "tls"), copia = true),
        Fornitore("virgilio", "Virgilio", listOf("virgilio.it"), Server("in.virgilio.it", 993, "tls"), Server("out.virgilio.it", 465, "tls"), copia = true),
        Fornitore("zoho", s("Zoho (Europa)"), listOf("zohomail.eu"), Server("imap.zoho.eu", 993, "tls"), Server("smtp.zoho.eu", 465, "tls"), nota = s("Prima va acceso l’accesso IMAP nelle impostazioni della casella, sul sito.")),
        Fornitore("zohocom", s("Zoho (Stati Uniti)"), listOf("zohomail.com", "zoho.com"), Server("imap.zoho.com", 993, "tls"), Server("smtp.zoho.com", 465, "tls"), nota = s("Prima va acceso l’accesso IMAP nelle impostazioni della casella, sul sito.")),
    )
    /** Come si possono usare qui: senza l'accesso dal sito resta la password, se c'è. */
    fun qui(s: Schermata): List<Fornitore> = tutti { s.tr(it) }.map { f -> if (f.sito == null || f.sito in Posta.accessi) f else Fornitore(f.id, f.nome, f.domini, f.imap, f.smtp, f.copia, f.primo, f.senzaDominio, f.perApp, null, f.nota, f.link,
        if (f.imap != null) f.chiuso else s.tr("{0} fa entrare solo dal sito di {1}, e su questo server non è ancora possibile.", f.nome, DalSito.NOMI.getValue(f.sito))) }
    fun di(l: List<Fornitore>, email: String) = email.substringAfter('@', "").trim().lowercase().let { d -> l.find { d in it.domini } }
    /** Il servizio che usa questo server: lo si riconosce anche dietro un dominio proprio. */
    fun delServer(l: List<Fornitore>, host: String): Fornitore? { val h = host.lowercase(); return if (Regex("(^|\\.)(outlook|office365|office|hotmail|live)\\.com$").containsMatchIn(h)) l.find { it.id == "m365" } else l.find { it.imap?.host == h } }
    val INDIRIZZO = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@.]{2,}")
    fun porta(tipo: String, tls: String) = if (tipo == "imap") (if (tls == "tls") 993 else 143) else when (tls) { "tls" -> 465; "starttls" -> 587; else -> 25 }

    /** Mette i server nel modulo, tenendo quello che è già scritto. */
    fun conServer(v: JSONObject, imap: JSONObject, smtp: JSONObject, copia: Boolean) {
        // Una password scritta per un altro servizio non deve finire a questo.
        val prima = v.getJSONObject("imap").optString("host"); val via = prima.isNotEmpty() && prima != imap.getString("host")
        for ((k, x) in listOf("imap" to imap, "smtp" to smtp)) v.getJSONObject(k).run { for (c in listOf("host", "port", "tls")) put(c, x.get(c)); put("user", x.str("user") ?: v.optString("email")); if (via) put("password", "") }
        v.put("appendSent", copia)
    }
    fun conFornitore(v: JSONObject, f: Fornitore) { if (f.imap == null || f.smtp == null) return
        val u = v.optString("email").let { if (f.senzaDominio) it.substringBefore('@') else it }
        fun j(x: Server) = JSONObject().put("host", x.host).put("port", x.porta).put("tls", x.tls).put("user", u)
        conServer(v, j(f.imap), j(f.smtp), f.copia)
    }
}
