package it.posta.app

import android.content.Context
import android.print.PrintManager
import android.widget.Toast
import org.json.JSONObject

/** Printing a message, or making a PDF of it: Android's own print window does both. As web/src/print.ts. */
internal object Stampa {
    fun avvia(s: Schermata, d: JSONObject, html: String?, allegati: List<JSONObject>, pdf: Boolean = false) {
        val nome = nome(d.optString("subject"))
        val p = try { Pagina(s) {} } catch (e: RuntimeException) { s.avviso(s.tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio.")); return }
        p.settings.textZoom = 100
        p.pronta = {
            p.pronta = null
            // The print job keeps the page alive until it's done.
            try { (s.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(nome, p.createPrintDocumentAdapter(nome), null); if (pdf) Toast.makeText(s, s.tr("Come stampante scegli “Salva come PDF”."), Toast.LENGTH_LONG).show() }
            catch (e: RuntimeException) { s.avviso(s.tr("Su questo telefono non si può stampare.")) }
        }
        val testa = testa(d.str("subject") ?: s.tr("(senza oggetto)"), righe(s, d, allegati))
        p.mostra(testa + (html ?: ("<div style=\"white-space:pre-wrap\">" + pulito(d.str("text") ?: "") + "</div>")), if (html == null) "" else d.optString("css"), true, s.v.col, chiara = true)
    }
    /** Who, to whom, when and with what: only what is there. */
    fun righe(s: Schermata, d: JSONObject, allegati: List<JSONObject>): List<Pair<String, String>> {
        fun chi(k: String) = d.persone(k).joinToString(", ") { if (it.nome.isNullOrEmpty()) it.indirizzo else "${it.nome} <${it.indirizzo}>" }
        return listOf(s.tr("Da:") to chi("from"), s.tr("A:") to chi("to"), s.tr("Cc:") to chi("cc"), s.tr("Data:") to (d.str("date")?.let { Quando.intera(s, istante(it)) } ?: ""),
            s.tr("Allegati:") to allegati.joinToString(", ") { it.optString("filename") }).filter { it.second.isNotEmpty() }
    }
    /** `all:initial`: the message's own styles must not reach our heading. */
    fun testa(oggetto: String, righe: List<Pair<String, String>>) = "<div style=\"all:initial;display:block;font:13px/1.5 sans-serif;color:#1d1f23;padding-bottom:12px;margin-bottom:16px;border-bottom:1px solid #c9cdd4;overflow-wrap:anywhere\"><div style=\"font-size:20px;font-weight:700;margin-bottom:8px\">" +
        pulito(oggetto) + "</div>" + righe.joinToString("") { (n, t) -> "<div style=\"margin:2px 0\"><b>" + pulito(n) + "</b> " + pulito(t) + "</div>" } + "</div>"
    /** The name proposed for the PDF. */
    fun nome(oggetto: String) = oggetto.replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|]+"), " ").replace(Regex("\\s+"), " ").trim().take(100).ifEmpty { "Posta" }
    private fun pulito(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
