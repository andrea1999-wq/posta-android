package it.posta.app

import android.content.Context
import java.io.IOException
import java.io.OutputStream
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import org.json.*

/** The calls to one's own server. Always off the interface thread. */
internal object Api {
    open class Failure(m: String, val status: Int, val expired: Boolean = false, val needsCode: Boolean = false) :
        IOException(m)

    /** The sign-in is no longer valid. */
    class GoneOut : Failure("accesso scaduto", 401)

    private var checker: Net.Checker? = null

    @Synchronized
    private fun checker(c: Context): Net.Checker {
        val k = Store.keyName(c)
        return checker?.takeIf { it.keyName == k } ?: Net.Checker(k).also { checker = it }
    }

    fun agent(c: Context) = "Android PostaApp/" + Store.version(c)

    fun escape(s: Any?): String = URLEncoder.encode(s.toString(), "UTF-8")

    /** Opens the request and checks the answer; whoever uses it reads `inputStream`. */
    fun openUp(
        c: Context,
        method: String,
        route: String,
        kind: String? = null,
        timeout: Int = 30_000,
        writeOut: ((OutputStream) -> Unit)? = null,
    ): HttpsURLConnection {
        val base = Store.base(c) ?: throw GoneOut()
        val ticket = Store.signIn(c)
        val h = Net.openUp(base + route, checker(c), Store.way(c))
        h.requestMethod = method
        h.readTimeout = timeout
        h.setRequestProperty("X-Posta", "1")
        h.setRequestProperty("X-Lingua", Texts.language(c))
        h.setRequestProperty("User-Agent", agent(c))
        if (ticket != null) h.setRequestProperty("Cookie", ticket)
        if (writeOut != null) {
            h.doOutput = true
            h.setRequestProperty("Content-Type", kind)
            if (kind != JSON) h.setChunkedStreamingMode(65536)
            h.outputStream.use(writeOut)
        }
        val s = h.responseCode
        // Only from our server: redirects are not followed.
        Store.cookie(h.headerFields["Set-Cookie"] ?: h.headerFields["set-cookie"])?.let {
            if (it != ticket) Store.signIn(c, it)
        }
        if (s in 200..299) return h
        val j =
            try {
                JSONObject(h.errorStream?.use { Net.readFrom(it, 65536) } ?: "")
            } catch (e: JSONException) {
                JSONObject()
            }
        if (s == 401 && route.startsWith("/api/")) {
            // Another thread may have just signed in again: only the refused token is removed.
            if (Store.signIn(c) == ticket) Store.signIn(c, null)
            throw GoneOut()
        }
        throw Failure(
            j.optString("error").ifEmpty { "HTTP $s" },
            s,
            j.optBoolean("stale"),
            j.optBoolean("totpRequired"),
        )
    }

    const val JSON = "application/json"

    fun text(c: Context, method: String, route: String, body: JSONObject? = null, timeout: Int = 30_000): String =
        openUp(c, method, route, JSON, timeout, body?.let { j -> { o -> o.write(j.toString().toByteArray()) } })
            .inputStream
            .use { Net.readFrom(it, 64 shl 20) }

    fun obj(c: Context, method: String, route: String, body: JSONObject? = null, timeout: Int = 30_000) =
        JSONObject(text(c, method, route, body, timeout))

    fun listing(c: Context, route: String) = JSONArray(text(c, "GET", route)).subjects()

    /**
     * Nobody answers, or only the proxy in front of the server does (it is restarting): not an error the server itself
     * explains.
     */
    fun unreachable(e: Exception) =
        if (e is Failure) e.status in 502..504 && e.message == "HTTP ${e.status}"
        else e is IOException && e !is javax.net.ssl.SSLException

    fun explain(c: Context, e: Exception): String =
        when {
            e is Failure && unreachable(e) -> Texts.of(c, "Il server non risponde. Riprova fra poco.")
            e is Failure -> e.message!!
            e is javax.net.ssl.SSLException ->
                Texts.of(c, "Il certificato del server non è quello confermato: collegamento bloccato")
            e is java.net.SocketTimeoutException -> Texts.of(c, "Il server ci sta mettendo troppo. Riprova.")
            e is IOException ->
                Texts.of(c, "Il server non risponde") +
                    ". " +
                    Texts.of(
                        c,
                        Store.way(c).let {
                            if (it.isPrivate) Tunnel.trouble(it)
                            else if (it.isOn) "Controlla la rete e il proxy, nelle impostazioni di Posta."
                            else "Controlla la rete e, se serve, che la VPN sia accesa."
                        },
                        Tunnel.node,
                    )
            else -> {
                android.util.Log.w("Posta", e)
                Texts.of(c, "Qualcosa non ha funzionato. Riprova.")
            }
        }
}

internal fun JSONArray?.subjects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

internal fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { getString(it) }

/** Like optString, but a JSON `null` stays null. */
internal fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k)
