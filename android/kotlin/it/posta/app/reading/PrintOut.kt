package it.posta.app

import android.content.Context
import android.print.PrintManager
import android.print.SavePdf
import java.io.File
import org.json.JSONObject

/** Printing a message, or making a PDF of it, which goes straight where downloads go. As web/src/reading/print.ts. */
internal object PrintOut {
    fun launch(s: Screen, d: JSONObject, html: String?, attachments: List<JSONObject>, pdf: Boolean = false) {
        val label = label(d.optString("subject"))
        val p =
            try {
                Page(s) {}
            } catch (e: RuntimeException) {
                s.notice(s.tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio."))
                return
            }
        p.settings.textZoom = 100
        p.onReady = {
            p.onReady = null
            // The print job keeps the page alive until it's done.
            if (!s.isFinishing) if (pdf) save(s, p, label) else window(s, p, label)
        }
        if (pdf) s.notice(s.tr("Creo il PDF…"))
        val head = head(d.str("subject") ?: s.tr("(senza oggetto)"), rows(s, d, attachments))
        p.reveal(
            head + (html ?: ("<div style=\"white-space:pre-wrap\">" + clean(d.str("text") ?: "") + "</div>")),
            if (html == null) "" else d.optString("css"),
            true,
            s.v.col,
            light = true,
        )
    }

    private fun window(s: Screen, p: Page, label: String) =
        try {
            (s.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(
                label,
                p.createPrintDocumentAdapter(label),
                null,
            )
            Unit
        } catch (e: RuntimeException) {
            s.notice(s.tr("Su questo telefono non si può stampare."))
        }

    /** Where the phone doesn't allow it, the print window is left. */
    private fun save(s: Screen, p: Page, label: String) {
        val f = File.createTempFile("messaggio", ".pdf", s.cacheDir)
        val name = "$label.pdf"
        val batch = Downloads.Batch(s.applicationContext)
        SavePdf.write(p.createPrintDocumentAdapter(label), f) { yes ->
            if (!yes) {
                f.delete()
                if (!s.isFinishing)
                    s.ask(
                        s.tr("Esporta in PDF"),
                        s.tr(
                            "Questo telefono non mi lascia creare il PDF da solo. Si apre la finestra di stampa: come stampante scegli “Salva come PDF”."
                        ),
                        s.tr("Continua"),
                    ) {
                        window(s, p, label)
                    }
                return@write
            }
            s.perform(
                {
                    try {
                        batch.write(name, "application/pdf") { f.inputStream() }
                    } finally {
                        f.delete()
                    }
                },
                { e -> s.notice(s.tr("{0} non scaricato: {1}", name, Api.explain(s, e))) },
            ) { u ->
                s.notice(
                    if (batch.fellBack) s.tr("La cartella scelta non c’è più: {0} è in Download", name)
                    else s.tr("{0} è in {1}", name, batch.where),
                    s.tr("Apri"),
                ) { x ->
                    Downloads.show(x, u, "application/pdf")
                }
            }
        }
    }

    /** Who, to whom, when and with what: only what is there. */
    fun rows(s: Screen, d: JSONObject, attachments: List<JSONObject>): List<Pair<String, String>> {
        fun who(k: String) =
            d.people(k).joinToString(", ") {
                if (it.label.isNullOrEmpty()) it.address else "${it.label} <${it.address}>"
            }
        return listOf(
                s.tr("Da:") to who("from"),
                s.tr("A:") to who("to"),
                s.tr("Cc:") to who("cc"),
                s.tr("Data:") to (d.str("date")?.let { When.full(s, instant(it)) } ?: ""),
                s.tr("Allegati:") to attachments.joinToString(", ") { it.optString("filename") },
            )
            .filter { it.second.isNotEmpty() }
    }

    /** `all:initial`: the message's own styles must not reach our heading. */
    fun head(subjectLine: String, rows: List<Pair<String, String>>) =
        "<div style=\"all:initial;display:block;font:13px/1.5 sans-serif;color:#1d1f23;padding-bottom:12px;margin-bottom:16px;border-bottom:1px solid #c9cdd4;overflow-wrap:anywhere\"><div style=\"font-size:20px;font-weight:700;margin-bottom:8px\">" +
            clean(subjectLine) +
            "</div>" +
            rows.joinToString("") { (n, t) ->
                "<div style=\"margin:2px 0\"><b>" + clean(n) + "</b> " + clean(t) + "</div>"
            } +
            "</div>"

    /** The name proposed for the PDF. */
    fun label(subjectLine: String) =
        subjectLine
            .replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(100)
            .ifEmpty { "Posta" }

    private fun clean(t: String) =
        t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
