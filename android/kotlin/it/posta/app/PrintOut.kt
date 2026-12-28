package it.posta.app

import android.content.Context
import android.print.PrintManager
import android.widget.Toast
import org.json.JSONObject

/** Printing a message, or making a PDF of it: Android's own print window does both. As web/src/reading/print.ts. */
internal object PrintOut {
    fun launch(s: Screen, d: JSONObject, html: String?, attachments: List<JSONObject>, pdf: Boolean = false) {
        val label = label(d.optString("subject"))
        val p = try { Page(s) {} } catch (e: RuntimeException) { s.notice(s.tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio.")); return }
        p.settings.textZoom = 100
        p.readyOne = {
            p.readyOne = null
            // The print job keeps the page alive until it's done.
            try { (s.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(label, p.createPrintDocumentAdapter(label), null); if (pdf) Toast.makeText(s, s.tr("Come stampante scegli “Salva come PDF”."), Toast.LENGTH_LONG).show() }
            catch (e: RuntimeException) { s.notice(s.tr("Su questo telefono non si può stampare.")) }
        }
        val head = head(d.str("subject") ?: s.tr("(senza oggetto)"), rows(s, d, attachments))
        p.reveal(head + (html ?: ("<div style=\"white-space:pre-wrap\">" + clean(d.str("text") ?: "") + "</div>")), if (html == null) "" else d.optString("css"), true, s.v.col, light = true)
    }
    /** Who, to whom, when and with what: only what is there. */
    fun rows(s: Screen, d: JSONObject, attachments: List<JSONObject>): List<Pair<String, String>> {
        fun who(k: String) = d.people(k).joinToString(", ") { if (it.label.isNullOrEmpty()) it.address else "${it.label} <${it.address}>" }
        return listOf(s.tr("Da:") to who("from"), s.tr("A:") to who("to"), s.tr("Cc:") to who("cc"), s.tr("Data:") to (d.str("date")?.let { When.wholeOne(s, instant(it)) } ?: ""),
            s.tr("Allegati:") to attachments.joinToString(", ") { it.optString("filename") }).filter { it.second.isNotEmpty() }
    }
    /** `all:initial`: the message's own styles must not reach our heading. */
    fun head(subjectLine: String, rows: List<Pair<String, String>>) = "<div style=\"all:initial;display:block;font:13px/1.5 sans-serif;color:#1d1f23;padding-bottom:12px;margin-bottom:16px;border-bottom:1px solid #c9cdd4;overflow-wrap:anywhere\"><div style=\"font-size:20px;font-weight:700;margin-bottom:8px\">" +
        clean(subjectLine) + "</div>" + rows.joinToString("") { (n, t) -> "<div style=\"margin:2px 0\"><b>" + clean(n) + "</b> " + clean(t) + "</div>" } + "</div>"
    /** The name proposed for the PDF. */
    fun label(subjectLine: String) = subjectLine.replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|]+"), " ").replace(Regex("\\s+"), " ").trim().take(100).ifEmpty { "Posta" }
    private fun clean(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
