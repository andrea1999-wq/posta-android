package it.posta.app

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.TextUtils
import android.text.format.Formatter
import org.json.JSONObject

/** Un messaggio su carta o in PDF, come web/src/print.ts. Il PDF lo scrive la finestra di stampa di Android. */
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
    fun apri(s: Schermata, d: JSONObject, html: String?, busta: String? = null) {
        val nome = titolo(s, d)
        val p = try { Pagina(s) {} } catch (e: RuntimeException) { s.avviso(s.tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio.")); return }
        pagina = p
        p.stampa(html ?: "<div>${Pagina.daTesto(d.str("text") ?: "")}</div>", if (html == null) "" else d.optString("css"), nome, testata(s, d, busta), s.v.col) {
            if (!s.isFinishing) (s.getSystemService(Context.PRINT_SERVICE) as? PrintManager)?.print(nome, p.createPrintDocumentAdapter(nome), PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()) ?: s.avviso(s.tr("Questo telefono non può stampare."))
        }
    }
    /** La prima volta si spiega dove sta il PDF. */
    fun pdf(s: Schermata, stampa: () -> Unit) {
        val m = s.getSharedPreferences("stampa", Context.MODE_PRIVATE)
        if (m.getBoolean("spiegato", false)) { stampa(); return }
        s.chiedi(s.tr("Esporta in PDF"), s.tr("Si apre la finestra di stampa: come stampante scegli “Salva come PDF”. Te lo dico solo questa volta."), s.tr("Continua")) { m.edit().putBoolean("spiegato", true).apply(); stampa() }
    }
}
