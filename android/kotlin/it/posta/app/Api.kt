package it.posta.app

import android.content.Context
import java.io.IOException
import java.io.OutputStream
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import org.json.*

/** Le chiamate al proprio server. Sempre fuori dal filo dell'interfaccia. */
internal object Api {
    open class Failure(m: String, val status: Int, val expired: Boolean = false, val codeOf: Boolean = false) : IOException(m)
    /** L'accesso non vale più. */
    class GoneOut : Failure("accesso scaduto", 401)

    private var checker: Net.Checker? = null
    @Synchronized private fun checker(c: Context): Net.Checker { val k = Store.keyName(c); return checker?.takeIf { it.keyName == k } ?: Net.Checker(k).also { checker = it } }
    fun agent(c: Context) = "Android PostaApp/" + Store.version(c)
    fun q(s: Any?): String = URLEncoder.encode(s.toString(), "UTF-8")

    /** Apre la richiesta e controlla la risposta; chi la usa legge `inputStream`. */
    fun openUp(c: Context, methodOf: String, route: String, kind: String? = null, timeSpan: Int = 30_000, writeOut: ((OutputStream) -> Unit)? = null): HttpsURLConnection {
        val base = Store.base(c) ?: throw GoneOut()
        val ticket = Store.signIn(c)
        val h = Net.openUp(base + route, checker(c))
        h.requestMethod = methodOf
        h.readTimeout = timeSpan
        h.setRequestProperty("X-Posta", "1")
        h.setRequestProperty("X-Lingua", Texts.languageNow(c))
        h.setRequestProperty("User-Agent", agent(c))
        if (ticket != null) h.setRequestProperty("Cookie", ticket)
        if (writeOut != null) {
            h.doOutput = true
            h.setRequestProperty("Content-Type", kind)
            if (kind != JSON) h.setChunkedStreamingMode(65536)
            h.outputStream.use(writeOut)
        }
        val s = h.responseCode
        // Solo dal nostro server: i rinvii non si seguono.
        Store.cookie(h.headerFields["Set-Cookie"] ?: h.headerFields["set-cookie"])?.let { if (it != ticket) Store.signIn(c, it) }
        if (s in 200..299) return h
        val j = try { JSONObject(h.errorStream?.use { Net.readFrom(it, 65536) } ?: "") } catch (e: JSONException) { JSONObject() }
        if (s == 401 && route.startsWith("/api/")) {
            // Un altro filo potrebbe essere appena rientrato: si toglie solo il gettone rifiutato.
            if (Store.signIn(c) == ticket) Store.signIn(c, null)
            throw GoneOut()
        }
        throw Failure(j.optString("error").ifEmpty { "HTTP $s" }, s, j.optBoolean("stale"), j.optBoolean("totpRequired"))
    }
    const val JSON = "application/json"
    fun caption(c: Context, methodOf: String, route: String, bodyOf: JSONObject? = null, timeSpan: Int = 30_000): String =
        openUp(c, methodOf, route, JSON, timeSpan, bodyOf?.let { j -> { o -> o.write(j.toString().toByteArray()) } }).inputStream.use { Net.readFrom(it, 64 shl 20) }
    fun obj(c: Context, methodOf: String, route: String, bodyOf: JSONObject? = null, timeSpan: Int = 30_000) = JSONObject(caption(c, methodOf, route, bodyOf, timeSpan))
    fun listing(c: Context, route: String) = JSONArray(caption(c, "GET", route)).subjects()

    /** Nobody answers, or only the proxy in front of the server does (it is restarting): not an error the server itself explains. */
    fun unreachable(e: Exception) = if (e is Failure) e.status in 502..504 && e.message == "HTTP ${e.status}" else e is IOException && e !is javax.net.ssl.SSLException
    fun explain(c: Context, e: Exception): String = when {
        e is Failure && unreachable(e) -> Texts.belongsTo(c, "Il server non risponde. Riprova fra poco.")
        e is Failure -> e.message!!
        e is javax.net.ssl.SSLException -> Texts.belongsTo(c, "Il certificato del server non è quello confermato: collegamento bloccato")
        e is java.net.SocketTimeoutException -> Texts.belongsTo(c, "Il server ci sta mettendo troppo. Riprova.")
        e is IOException -> Texts.belongsTo(c, "Il server non risponde") + ". " + Texts.belongsTo(c, "Controlla la rete e, se serve, che la VPN sia accesa.")
        else -> { android.util.Log.w("Posta", e); Texts.belongsTo(c, "Qualcosa non ha funzionato. Riprova.") }
    }
}

internal fun JSONArray?.subjects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
internal fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
/** Come optString, ma `null` nel JSON resta null. */
internal fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k)
