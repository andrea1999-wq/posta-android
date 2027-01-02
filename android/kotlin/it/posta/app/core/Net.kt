package it.posta.app

import java.io.*
import java.net.*
import java.security.*
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.*
import javax.net.ssl.*

/**
 * Connection to the Posta server. A home-made certificate is accepted only after the user has seen its fingerprint, and
 * from then on either that key or a normal certificate is valid. Nothing from Android in here: it is tested on the PC
 * too.
 */
internal object Net {
    /** "posta.example.com:8443/x" -> https://posta.example.com:8443 ; null if it won't do. Never without encryption. */
    fun address(caption: String): String? {
        val s = caption.trim()
        return try {
            val u = URI(if ("://" in s) s else "https://$s")
            val h = u.host
            if (!"https".equals(u.scheme, true) || h.isNullOrEmpty() || u.rawUserInfo != null || u.port > 65535) null
            else "https://" + h.lowercase(Locale.ROOT) + if (u.port > 0 && u.port != 443) ":${u.port}" else ""
        } catch (e: URISyntaxException) {
            null
        }
    }

    /** True if the address belongs to our server: exact comparison of protocol, name and port. */
    fun ours(url: String?, base: String?) = base != null && url != null && "://" in url && base == address(url)

    /** A safe internal path, or null: "//other.example" would be another site. */
    fun route(p: String?) = p?.takeIf {
        it.length < 20000 && it.startsWith("/") && !it.startsWith("//") && !it.startsWith("/\\")
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)

    fun keyOf(c: X509Certificate): String = Base64.getEncoder().encodeToString(sha256(c.publicKey.encoded))

    fun fingerprintOf(c: X509Certificate) = sha256(c.encoded).joinToString(":") { "%02X".format(it) }

    /** Accepts the confirmed key; for everything else the system's authorities apply. */
    class Checker(val keyName: String?) : X509TrustManager {
        @Volatile var seen: X509Certificate? = null
        private val normal =
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).run {
                init(null as KeyStore?)
                trustManagers.filterIsInstance<X509TrustManager>().last()
            }
        /** Always the same one: this way open connections are reused. */
        val taken: SSLSocketFactory =
            SSLContext.getInstance("TLS").run {
                init(null, arrayOf<TrustManager>(this@Checker), null)
                socketFactory
            }
        // The name counts for normal certificates; for the confirmed one the key counts.
        val label = HostnameVerifier { n, s ->
            try {
                (keyName != null && keyName == keyOf(s.peerCertificates[0] as X509Certificate)) ||
                    HttpsURLConnection.getDefaultHostnameVerifier().verify(n, s)
            } catch (e: SSLPeerUnverifiedException) {
                false
            }
        }

        override fun checkServerTrusted(c: Array<X509Certificate>?, kind: String?) {
            if (c.isNullOrEmpty()) throw CertificateException("nessun certificato")
            seen = c[0]
            if (keyName == null || keyName != keyOf(c[0])) normal.checkServerTrusted(c, kind)
        }

        override fun checkClientTrusted(c: Array<X509Certificate>?, kind: String?): Unit =
            throw CertificateException("non previsto")

        override fun getAcceptedIssuers(): Array<X509Certificate> = normal.acceptedIssuers
    }

    fun openUp(url: String, k: Checker, way: Way = Way()): HttpsURLConnection {
        val p = way.through(url)
        return ((if (p == null) URL(url).openConnection() else URL(url).openConnection(p)) as HttpsURLConnection).apply {
            sslSocketFactory = k.taken
            hostnameVerifier = k.label
            instanceFollowRedirects = false
            useCaches = false
            // At the door of a private network one also waits for the network itself.
            connectTimeout = if (way.isPrivate) 45_000 else 15_000
            readTimeout = 20_000
        }
    }

    /** `mistake` is in Italian: whoever shows it translates it. */
    class Outcome(
        val ok: Boolean = false,
        val mistake: String? = null,
        val fingerprint: String? = null,
        val keyName: String? = null,
    )

    /**
     * Tries the server without sending anything secret: it's fine, or there is a certificate to confirm, or an error.
     */
    fun tryOut(base: String, keyName: String?, way: Way = Way()): Outcome {
        var k: Checker? = null
        try {
            if (!way.orStraight) way.mistake(base)?.let { return Outcome(mistake = it) }
            k = Checker(keyName)
            val c = openUp("$base/auth/methods", k, way)
            try {
                val t = if (c.responseCode == 200) readFrom(c.inputStream, 65536) else ""
                return if ("\"password\":" in t && "\"registration\":" in t) Outcome(ok = true)
                else Outcome(mistake = "A questo indirizzo risponde qualcosa che non è Posta.")
            } finally {
                c.disconnect()
            }
        } catch (x: SSLException) {
            val seen = k?.seen ?: return Outcome(mistake = "Il server non accetta il collegamento cifrato.")
            if (keyName != null)
                return Outcome(
                    mistake =
                        "Il certificato è cambiato rispetto a quello che hai confermato. Riprova da capo e confronta l'impronta."
                )
            return try {
                Outcome(fingerprint = fingerprintOf(seen), keyName = keyOf(seen))
            } catch (y: CertificateException) {
                Outcome(mistake = "Il certificato del server non è leggibile.")
            }
        } catch (x: IOException) {} catch (x: GeneralSecurityException) {}
        return Outcome(mistake = "Il server non risponde. Controlla l'indirizzo e, se serve, che la VPN sia accesa.")
    }

    fun readFrom(i: InputStream, max: Int): String {
        val o = ByteArrayOutputStream()
        val b = ByteArray(8192)
        while (o.size() < max) {
            val n = i.read(b)
            if (n <= 0) break
            o.write(b, 0, n)
        }
        return o.toString("UTF-8")
    }

    interface Listening {
        fun event(label: String, store: String)

        fun alive()
    }

    /** Reads "text/event-stream" while the connection stays open. */
    fun events(i: InputStream, a: Listening) {
        var label = ""
        val store = StringBuilder()
        i.bufferedReader().forEachLine { l ->
            a.alive()
            when {
                l.isEmpty() -> {
                    if (label.isNotEmpty()) a.event(label, store.toString())
                    label = ""
                    store.setLength(0)
                }
                l.startsWith("event:") -> label = l.substring(6).trim()
                l.startsWith("data:") && store.length < 262144 -> store.append(l.substring(5).removePrefix(" "))
            }
        }
    }
}
