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
internal object Net {
    /** "posta.example.com:8443/x" -> https://posta.example.com:8443 ; null se non va bene. Mai senza cifratura. */
    fun address(caption: String): String? {
        val s = caption.trim()
        return try {
            val u = URI(if ("://" in s) s else "https://$s")
            val h = u.host
            if (!"https".equals(u.scheme, true) || h.isNullOrEmpty() || u.rawUserInfo != null || u.port > 65535) null
            else "https://" + h.lowercase(Locale.ROOT) + if (u.port > 0 && u.port != 443) ":${u.port}" else ""
        } catch (e: URISyntaxException) { null }
    }
    /** Vero se l'indirizzo è del nostro server: confronto esatto di protocollo, nome e porta. */
    fun ours(url: String?, base: String?) = base != null && url != null && "://" in url && base == address(url)
    /** Percorso interno sicuro, oppure null: "//altro.it" sarebbe un altro sito. */
    fun route(p: String?) = p?.takeIf { it.length < 20000 && it.startsWith("/") && !it.startsWith("//") && !it.startsWith("/\\") }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)
    fun keyOf(c: X509Certificate): String = Base64.getEncoder().encodeToString(sha256(c.publicKey.encoded))
    fun fingerprintOf(c: X509Certificate) = sha256(c.encoded).joinToString(":") { "%02X".format(it) }

    /** Accetta la chiave confermata; per tutto il resto valgono le autorità del sistema. */
    class Checker(val keyName: String?) : X509TrustManager {
        @Volatile var seen: X509Certificate? = null
        private val normal = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).run { init(null as KeyStore?); trustManagers.filterIsInstance<X509TrustManager>().last() }
        /** Sempre la stessa: così i collegamenti già aperti si riusano. */
        val takenOne: SSLSocketFactory = SSLContext.getInstance("TLS").run { init(null, arrayOf<TrustManager>(this@Checker), null); socketFactory }
        // Il nome conta per i certificati normali; per quello confermato conta la chiave.
        val label = HostnameVerifier { n, s ->
            try { (keyName != null && keyName == keyOf(s.peerCertificates[0] as X509Certificate)) || HttpsURLConnection.getDefaultHostnameVerifier().verify(n, s) } catch (e: SSLPeerUnverifiedException) { false }
        }
        override fun checkServerTrusted(c: Array<X509Certificate>?, kind: String?) {
            if (c.isNullOrEmpty()) throw CertificateException("nessun certificato")
            seen = c[0]
            if (keyName == null || keyName != keyOf(c[0])) normal.checkServerTrusted(c, kind)
        }
        override fun checkClientTrusted(c: Array<X509Certificate>?, kind: String?): Unit = throw CertificateException("non previsto")
        override fun getAcceptedIssuers(): Array<X509Certificate> = normal.acceptedIssuers
    }
    fun openUp(url: String, k: Checker): HttpsURLConnection = (URL(url).openConnection() as HttpsURLConnection).apply {
        sslSocketFactory = k.takenOne
        hostnameVerifier = k.label
        instanceFollowRedirects = false
        useCaches = false
        connectTimeout = 15_000
        readTimeout = 20_000
    }

    /** `errore` è in italiano: lo traduce chi lo mostra. */
    class Outcome(val ok: Boolean = false, val mistake: String? = null, val fingerprint: String? = null, val keyName: String? = null)
    /** Prova il server senza mandare nulla di segreto: va bene, oppure c'è un certificato da confermare, oppure un errore. */
    fun tryOut(base: String, keyName: String?): Outcome {
        var k: Checker? = null
        try {
            k = Checker(keyName)
            val c = openUp("$base/auth/methods", k)
            try {
                val t = if (c.responseCode == 200) readFrom(c.inputStream, 65536) else ""
                return if ("\"password\":" in t && "\"registration\":" in t) Outcome(ok = true) else Outcome(mistake = "A questo indirizzo risponde qualcosa che non è Posta.")
            } finally { c.disconnect() }
        } catch (x: SSLException) {
            val seen = k?.seen ?: return Outcome(mistake = "Il server non accetta il collegamento cifrato.")
            if (keyName != null) return Outcome(mistake = "Il certificato è cambiato rispetto a quello che hai confermato. Riprova da capo e confronta l'impronta.")
            return try { Outcome(fingerprint = fingerprintOf(seen), keyName = keyOf(seen)) } catch (y: CertificateException) { Outcome(mistake = "Il certificato del server non è leggibile.") }
        } catch (x: IOException) { } catch (x: GeneralSecurityException) { }
        return Outcome(mistake = "Il server non risponde. Controlla l'indirizzo e, se serve, che la VPN sia accesa.")
    }
    fun readFrom(i: InputStream, max: Int): String {
        val o = ByteArrayOutputStream(); val b = ByteArray(8192)
        while (o.size() < max) { val n = i.read(b); if (n <= 0) break; o.write(b, 0, n) }
        return o.toString("UTF-8")
    }

    interface Listening { fun event(label: String, store: String); fun alive() }
    /** Legge "text/event-stream" finché il collegamento resta aperto. */
    fun events(i: InputStream, a: Listening) {
        var label = ""; val store = StringBuilder()
        i.bufferedReader().forEachLine { l ->
            a.alive()
            when {
                l.isEmpty() -> { if (label.isNotEmpty()) a.event(label, store.toString()); label = ""; store.setLength(0) }
                l.startsWith("event:") -> label = l.substring(6).trim()
                l.startsWith("data:") && store.length < 262144 -> store.append(l.substring(5).removePrefix(" "))
            }
        }
    }
}
