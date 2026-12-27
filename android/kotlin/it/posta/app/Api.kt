package it.posta.app

import android.content.Context
import java.io.IOException
import java.io.OutputStream
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import org.json.*

/** Le chiamate al proprio server. Sempre fuori dal filo dell'interfaccia. */
internal object Api {
    open class Errore(m: String, val stato: Int, val scaduto: Boolean = false, val codice: Boolean = false) : IOException(m)
    /** L'accesso non vale più. */
    class Uscito : Errore("accesso scaduto", 401)

    private var controllo: Rete.Controllo? = null
    @Synchronized private fun controllo(c: Context): Rete.Controllo { val k = Dati.chiave(c); return controllo?.takeIf { it.chiave == k } ?: Rete.Controllo(k).also { controllo = it } }
    fun agente(c: Context) = "Android PostaApp/" + Dati.versione(c)
    fun q(s: Any?): String = URLEncoder.encode(s.toString(), "UTF-8")

    /** Apre la richiesta e controlla la risposta; chi la usa legge `inputStream`. */
    fun apri(c: Context, metodo: String, percorso: String, tipo: String? = null, tempo: Int = 30_000, scrivi: ((OutputStream) -> Unit)? = null): HttpsURLConnection {
        val base = Dati.base(c) ?: throw Uscito()
        val gettone = Dati.accesso(c)
        val h = Rete.apri(base + percorso, controllo(c))
        h.requestMethod = metodo
        h.readTimeout = tempo
        h.setRequestProperty("X-Posta", "1")
        h.setRequestProperty("X-Lingua", Testi.lingua(c))
        h.setRequestProperty("User-Agent", agente(c))
        if (gettone != null) h.setRequestProperty("Cookie", gettone)
        if (scrivi != null) {
            h.doOutput = true
            h.setRequestProperty("Content-Type", tipo)
            if (tipo != JSON) h.setChunkedStreamingMode(65536)
            h.outputStream.use(scrivi)
        }
        val s = h.responseCode
        // Solo dal nostro server: i rinvii non si seguono.
        Dati.biscotto(h.headerFields["Set-Cookie"] ?: h.headerFields["set-cookie"])?.let { if (it != gettone) Dati.accesso(c, it) }
        if (s in 200..299) return h
        val j = try { JSONObject(h.errorStream?.use { Rete.leggi(it, 65536) } ?: "") } catch (e: JSONException) { JSONObject() }
        if (s == 401 && percorso.startsWith("/api/")) {
            // Un altro filo potrebbe essere appena rientrato: si toglie solo il gettone rifiutato.
            if (Dati.accesso(c) == gettone) Dati.accesso(c, null)
            throw Uscito()
        }
        throw Errore(j.optString("error").ifEmpty { "HTTP $s" }, s, j.optBoolean("stale"), j.optBoolean("totpRequired"))
    }
    const val JSON = "application/json"
    fun testo(c: Context, metodo: String, percorso: String, corpo: JSONObject? = null, tempo: Int = 30_000): String =
        apri(c, metodo, percorso, JSON, tempo, corpo?.let { j -> { o -> o.write(j.toString().toByteArray()) } }).inputStream.use { Rete.leggi(it, 64 shl 20) }
    fun ogg(c: Context, metodo: String, percorso: String, corpo: JSONObject? = null, tempo: Int = 30_000) = JSONObject(testo(c, metodo, percorso, corpo, tempo))
    fun lista(c: Context, percorso: String) = JSONArray(testo(c, "GET", percorso)).oggetti()

    /** Nobody answers, or only the proxy in front of the server does (it is restarting): not an error the server itself explains. */
    fun irraggiungibile(e: Exception) = if (e is Errore) e.stato in 502..504 && e.message == "HTTP ${e.stato}" else e is IOException && e !is javax.net.ssl.SSLException
    fun spiega(c: Context, e: Exception): String = when {
        e is Errore && irraggiungibile(e) -> Testi.di(c, "Il server non risponde. Riprova fra poco.")
        e is Errore -> e.message!!
        e is javax.net.ssl.SSLException -> Testi.di(c, "Il certificato del server non è quello confermato: collegamento bloccato")
        e is java.net.SocketTimeoutException -> Testi.di(c, "Il server ci sta mettendo troppo. Riprova.")
        e is IOException -> Testi.di(c, "Il server non risponde") + ". " + Testi.di(c, "Controlla la rete e, se serve, che la VPN sia accesa.")
        else -> { android.util.Log.w("Posta", e); Testi.di(c, "Qualcosa non ha funzionato. Riprova.") }
    }
}

internal fun JSONArray?.oggetti(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
internal fun JSONArray?.stringhe(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
/** Come optString, ma `null` nel JSON resta null. */
internal fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k)
