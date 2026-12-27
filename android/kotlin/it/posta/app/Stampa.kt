package it.posta.app

import android.content.*
import android.print.*
import android.provider.MediaStore
import android.text.TextUtils
import android.text.format.Formatter
import java.io.File
import java.io.IOException
import org.json.JSONObject

/** Un messaggio su carta o in PDF, come web/src/print.ts. Il PDF lo scrive il motore delle pagine del telefono. */
internal object Stampa {
    /** La pagina deve restare viva finché la finestra di stampa la legge. */
    private var pagina: Pagina? = null

    /** Il nome del PDF: data e oggetto, senza ciò che un nome di file non può avere. */
    fun titolo(s: Schermata, d: JSONObject): String {
        val o = d.optString("subject").ifBlank { s.tr("(senza oggetto)") }.replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|]+"), " ").replace(Regex("\\s+"), " ").trim().take(120)
        return listOfNotNull(d.str("date")?.take(10), o).joinToString(" ")
    }
    fun testata(s: Schermata, d: JSONObject, busta: String? = null): String {
        fun e(t: String) = TextUtils.htmlEncode(t)
        fun chi(k: String) = d.persone(k).joinToString(", ") { if (it.nome.isBlank()) it.indirizzo else "${it.nome} <${it.indirizzo}>" }
        // Lo stile del messaggio viene dopo il nostro: "all:initial" lo tiene fuori.
        fun pezzo(stile: String, dentro: String) = "<div style=\"all:initial;display:block;$stile\">$dentro</div>"
        fun riga(nome: String, valore: String) = if (valore.isEmpty()) "" else pezzo("font:13px/1.5 sans-serif;color:#1d1f23;overflow-wrap:anywhere", "<b>${e(nome)}:</b> ${e(valore)}")
        return pezzo("border-bottom:1px solid #c9ccd2;padding-bottom:12px;margin-bottom:16px", pezzo("font:700 20px/1.3 sans-serif;color:#1d1f23;margin-bottom:8px;overflow-wrap:anywhere", e(d.optString("subject").ifBlank { s.tr("(senza oggetto)") })) +
            riga(s.tr("Da"), chi("from")) + riga(s.tr("A"), chi("to")) + riga("Cc", chi("cc")) + riga(s.tr("Data"), d.str("date")?.let { Quando.intera(s, istante(it)) } ?: "") + riga(s.tr("Busta PEC"), busta ?: "") +
            riga(s.tr("Allegati"), d.optJSONArray("attachments").oggetti().filter { !it.optBoolean("inline") }.joinToString(", ") { "${it.optString("filename")} (${Formatter.formatShortFileSize(s, it.optLong("size"))})" }))
    }
    /** Chi scrive il PDF della pagina: il motore del telefono; le prove ne mettono uno finto. */
    internal var adattatore: (Pagina, String) -> PrintDocumentAdapter? = { p, nome -> p.createPrintDocumentAdapter(nome) }

    /** `pdf`: il file finisce subito in Download, senza finestra di stampa. */
    fun apri(s: Schermata, d: JSONObject, html: String?, busta: String? = null, pdf: Boolean = false) {
        val nome = titolo(s, d)
        val p = try { Pagina(s) {} } catch (e: RuntimeException) { s.avviso(s.tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio.")); return }
        pagina = p
        if (pdf) s.avviso(s.tr("Creo il PDF…"))
        p.stampa(html ?: "<div>${Pagina.daTesto(d.str("text") ?: "")}</div>", if (html == null) "" else d.optString("css"), nome, testata(s, d, busta), s.v.col) {
            if (!s.isFinishing) if (pdf) salva(s, p, nome) else finestra(s, p, nome)
        }
    }
    private fun finestra(s: Schermata, p: Pagina, nome: String) {
        (s.getSystemService(Context.PRINT_SERVICE) as? PrintManager)?.print(nome, p.createPrintDocumentAdapter(nome), PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()) ?: s.avviso(s.tr("Questo telefono non può stampare."))
    }
    private fun salva(s: Schermata, p: Pagina, nome: String) {
        // Se il telefono non lo permette resta la finestra di stampa.
        fun ripiego() { if (!s.isFinishing) s.chiedi(s.tr("Esporta in PDF"), s.tr("Questo telefono non mi lascia creare il PDF da solo. Si apre la finestra di stampa: come stampante scegli “Salva come PDF”."), s.tr("Continua")) { finestra(s, p, nome) } }
        val a = adattatore(p, nome) ?: return ripiego()
        val file = File.createTempFile("messaggio", ".pdf", s.cacheDir); val r = s.applicationContext.contentResolver; val scritto = "$nome.pdf"
        SalvaPdf.scrivi(a, file) { si ->
            if (!si) { file.delete(); ripiego(); return@scrivi }
            s.fai({
                try {
                    val u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, scritto); put(MediaStore.Downloads.MIME_TYPE, "application/pdf"); put(MediaStore.Downloads.IS_PENDING, 1) }) ?: throw IOException("Download")
                    try { r.openOutputStream(u)!!.use { o -> file.inputStream().use { it.copyTo(o) } } } catch (e: Exception) { r.delete(u, null, null); throw e }
                    r.update(u, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null); u
                } finally { file.delete() }
            }, { e -> s.avviso(s.tr("{0} non scaricato: {1}", scritto, Api.spiega(s, e))) }) { u ->
                s.avviso(s.tr("{0} è in Download", scritto), s.tr("Apri")) { x -> try { x.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (e: ActivityNotFoundException) { x.avviso(x.tr("Nessuna app per aprire questo file")) } }
            }
        }
    }
}
