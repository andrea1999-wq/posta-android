package it.posta.app

import java.io.*
import java.net.*
import java.security.*
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.*
import javax.net.ssl.*

/**
 * Collegamento al server di Posta. Un certificato fatto in casa si accetta solo dopo che l'utente ne ha visto
 * l'impronta, e da allora valgono quella chiave o un certificato normale. Niente di Android qui dentro: si prova anche sul PC.
 */
internal object Rete {
    /** "posta.example.com:8443/x" -> https://posta.example.com:8443 ; null se non va bene. Mai senza cifratura. */
    fun indirizzo(testo: String): String? {
        val s = testo.trim()
        return try {
            val u = URI(if ("://" in s) s else "https://$s")
            val h = u.host
            if (!"https".equals(u.scheme, true) || h.isNullOrEmpty() || u.rawUserInfo != null || u.port > 65535) null
            else "https://" + h.lowercase(Locale.ROOT) + if (u.port > 0 && u.port != 443) ":${u.port}" else ""
        } catch (e: URISyntaxException) { null }
    }
    /** Vero se l'indirizzo è del nostro server: confronto esatto di protocollo, nome e porta. */
    fun nostro(url: String?, base: String?) = base != null && url != null && "://" in url && base == indirizzo(url)
    /** Percorso interno sicuro, oppure null: "//altro.it" sarebbe un altro sito. */
    fun percorso(p: String?) = p?.takeIf { it.length < 20000 && it.startsWith("/") && !it.startsWith("//") && !it.startsWith("/\\") }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)
    fun chiaveDi(c: X509Certificate): String = Base64.getEncoder().encodeToString(sha256(c.publicKey.encoded))
    fun improntaDi(c: X509Certificate) = sha256(c.encoded).joinToString(":") { "%02X".format(it) }

    /** Accetta la chiave confermata; per tutto il resto valgono le autorità del sistema. */
    class Controllo(val chiave: String?) : X509TrustManager {
        @Volatile var visto: X509Certificate? = null
        private val normale = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).run { init(null as KeyStore?); trustManagers.filterIsInstance<X509TrustManager>().last() }
        /** Sempre la stessa: così i collegamenti già aperti si riusano. */
        val presa: SSLSocketFactory = SSLContext.getInstance("TLS").run { init(null, arrayOf<TrustManager>(this@Controllo), null); socketFactory }
        // Il nome conta per i certificati normali; per quello confermato conta la chiave.
        val nome = HostnameVerifier { n, s ->
            try { (chiave != null && chiave == chiaveDi(s.peerCertificates[0] as X509Certificate)) || HttpsURLConnection.getDefaultHostnameVerifier().verify(n, s) } catch (e: SSLPeerUnverifiedException) { false }
        }
        override fun checkServerTrusted(c: Array<X509Certificate>?, tipo: String?) {
            if (c.isNullOrEmpty()) throw CertificateException("nessun certificato")
            visto = c[0]
            if (chiave == null || chiave != chiaveDi(c[0])) normale.checkServerTrusted(c, tipo)
        }
        override fun checkClientTrusted(c: Array<X509Certificate>?, tipo: String?): Unit = throw CertificateException("non previsto")
        override fun getAcceptedIssuers(): Array<X509Certificate> = normale.acceptedIssuers
    }
    fun apri(url: String, k: Controllo): HttpsURLConnection = (URL(url).openConnection() as HttpsURLConnection).apply {
        sslSocketFactory = k.presa
        hostnameVerifier = k.nome
        instanceFollowRedirects = false
        useCaches = false
        connectTimeout = 15_000
        readTimeout = 20_000
    }

    /** `errore` è in italiano: lo traduce chi lo mostra. */
    class Esito(val ok: Boolean = false, val errore: String? = null, val impronta: String? = null, val chiave: String? = null)
    /** Prova il server senza mandare nulla di segreto: va bene, oppure c'è un certificato da confermare, oppure un errore. */
    fun prova(base: String, chiave: String?): Esito {
        var k: Controllo? = null
        try {
            k = Controllo(chiave)
            val c = apri("$base/auth/methods", k)
            try {
                val t = if (c.responseCode == 200) leggi(c.inputStream, 65536) else ""
                return if ("\"password\":" in t && "\"registration\":" in t) Esito(ok = true) else Esito(errore = "A questo indirizzo risponde qualcosa che non è Posta.")
            } finally { c.disconnect() }
        } catch (x: SSLException) {
            val visto = k?.visto ?: return Esito(errore = "Il server non accetta il collegamento cifrato.")
            if (chiave != null) return Esito(errore = "Il certificato è cambiato rispetto a quello che hai confermato. Riprova da capo e confronta l'impronta.")
            return try { Esito(impronta = improntaDi(visto), chiave = chiaveDi(visto)) } catch (y: CertificateException) { Esito(errore = "Il certificato del server non è leggibile.") }
        } catch (x: IOException) { } catch (x: GeneralSecurityException) { }
        return Esito(errore = "Il server non risponde. Controlla l'indirizzo e, se serve, che la VPN sia accesa.")
    }
    fun leggi(i: InputStream, max: Int): String {
        val o = ByteArrayOutputStream(); val b = ByteArray(8192)
        while (o.size() < max) { val n = i.read(b); if (n <= 0) break; o.write(b, 0, n) }
        return o.toString("UTF-8")
    }

    interface Ascolto { fun evento(nome: String, dati: String); fun vivo() }
    /** Legge "text/event-stream" finché il collegamento resta aperto. */
    fun eventi(i: InputStream, a: Ascolto) {
        var nome = ""; val dati = StringBuilder()
        i.bufferedReader().forEachLine { l ->
            a.vivo()
            when {
                l.isEmpty() -> { if (nome.isNotEmpty()) a.evento(nome, dati.toString()); nome = ""; dati.setLength(0) }
                l.startsWith("event:") -> nome = l.substring(6).trim()
                l.startsWith("data:") && dati.length < 262144 -> dati.append(l.substring(5).removePrefix(" "))
            }
        }
    }
}
