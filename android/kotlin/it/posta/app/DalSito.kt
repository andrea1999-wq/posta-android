package it.posta.app

import android.view.View
import org.json.JSONObject

/** "Continua con Google" o "Continua con Microsoft": si entra dal loro sito, nel browser vero, e intanto si aspetta qui. */
internal class DalSito(private val f: Foglio, private val chi: String, private val dati: () -> JSONObject, private val ricollega: Boolean = false, private val breve: Boolean = false, private val calendari: Boolean = false, /** The permission to upload files to Drive or OneDrive. */ private val file: Boolean = false, private val fatto: (String?) -> Unit) {
    private val s = f.s; private val v = s.v; private val nome = NOMI.getValue(chi)
    val vista = v.colonna(0)
    private var attesa: String? = null
    init { pulsante(null) }
    private fun pulsante(errore: String?) {
        attesa = null; vista.removeAllViews()
        vista.addView(v.bottone(if (ricollega) s.tr("Ricollega con {0}", nome) else s.tr("Continua con {0}", nome), breve.not(), if (chi == "google") R.drawable.i_google else R.drawable.i_microsoft, fai = ::parti))
        if (errore != null) vista.addView(v.testo(errore, 14, colore = v.col.pericolo).apply { layoutParams = posto(sopra = v.dp(8)) })
        if (!breve) vista.addView(v.spiega(if (file) s.tr("Si apre il sito di {0} e ti chiede il permesso per i file, separato da quello per la posta.", nome) else if (calendari) s.tr("Si apre il sito di Google e ti chiede il permesso per i calendari, separato da quello per la posta.")
            else if (chi == "google") s.tr("Si apre il sito di Google: Posta non vede la tua password.")
            else s.tr("Si apre il sito di Microsoft: Posta non vede la tua password. Con una casella di lavoro può servire il via libera di chi gestisce l’azienda.")))
        if (!breve && chi == "google") vista.addView(Accessi.avvisoGoogle(s))
    }
    private fun parti() = s.fai({ Api.ogg(s, "POST", "/api/oauth/$chi/start", dati().apply { if (calendari) put("calendar", true); if (file) put("files", true) }) }, { pulsante(Api.spiega(s, it)) }) { r ->
        attesa = r.getString("id"); vista.removeAllViews()
        vista.addView(v.nota(R.drawable.i_orologio, s.tr("Ti aspetto: finisci l'accesso nella pagina di {0}.", nome), v.bottone(s.tr("Ricomincia"), false, alto = 40) { pulsante(null) }))
        if (chi == "google") vista.addView(Accessi.avvisoGoogle(s))
        s.apriNelBrowser(r.getString("url")); guarda(attesa!!)
    }
    private fun guarda(id: String) { Schermata.FILO.postDelayed({
        if (attesa != id || !f.aperto || s.isDestroyed) return@postDelayed
        s.fai({ Api.ogg(s, "GET", "/api/oauth/$chi/start/" + Api.q(id)) }, { guarda(id) }) { r ->
            if (attesa == id) when (r.optString("state")) { "done" -> { attesa = null; fatto(r.str("warning")) }; "error" -> pulsante(r.str("error") ?: s.tr("Accesso non riuscito.")); else -> guarda(id) }
        }
    }, 2000) }
    companion object { val NOMI = mapOf("google" to "Google", "microsoft" to "Microsoft") }
}
