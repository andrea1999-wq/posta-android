package it.posta.app

import android.content.*
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.IOException
import java.io.OutputStream

/** Dove finiscono i file: la cartella scelta nelle impostazioni o, se non c'è, Download. */
internal object Scaricati {
    private val RISERVATI = Regex("(con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³])(\\..*)?", RegexOption.IGNORE_CASE)
    /** Un nome che ogni sistema accetta, vuoto se non ne resta nulla. Come nomeSicuro in web/src/zip.ts. */
    fun sicuro(x: String, massimo: Int = 120): String {
        val pulito = java.text.Normalizer.normalize(x, java.text.Normalizer.Form.NFC).replace(Regex("[\\p{Cc}\\s]+"), " ").replace(Regex("[\\p{Cf}\\p{Co}]"), "").replace(Regex(" *: +"), " - ").replace(Regex("[/\\\\|:]"), "-").replace(Regex("[<>\"?*]"), "").replace(Regex(" {2,}"), " ")
        val corto = corto(pulito.trimStart(' ', '.'), massimo).trimEnd(' ', '.')
        return if (RISERVATI.matches(corto)) "_$corto" else corto
    }
    /** In byte, perché così conta il telefono: mai un carattere a metà. */
    private fun corto(x: String, massimo: Int): String {
        var n = 0; var i = 0
        while (i < x.length) { val c = x.codePointAt(i); n += if (c < 0x80) 1 else if (c < 0x800) 2 else if (c < 0x10000) 3 else 4; if (n > massimo) break; i += Character.charCount(c) }
        return x.substring(0, i)
    }
    /** L'estensione resta: dice chi apre il file. */
    fun nome(x: String): String {
        val n = sicuro(x, 4000); val est = Regex("\\.[^. ]{1,10}$").find(n)?.value ?: ""
        return (if (est.isEmpty() || est == n) sicuro(n, 150) else sicuro(n.dropLast(est.length), 135) + est).ifBlank { "allegato" }
    }

    /** `genitore`: nella cartella scelta; se no `relativo`, dentro Download. `nome` è quello da dire. */
    class Dove(val genitore: Uri?, val relativo: String, val nome: String)
    class Salvato(val uri: Uri, val dove: String)
    fun scelta(c: Context): Uri? = Dati.di(c).getString("cartella", null)?.let(Uri::parse)
    fun scegli(c: Context, u: Uri?) {
        val tutto = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION; val prima = scelta(c)
        if (u != null) c.contentResolver.takePersistableUriPermission(u, tutto)
        Dati.di(c).edit().apply { if (u == null) remove("cartella") else putString("cartella", u.toString()) }.commit()
        if (prima != null && prima != u) try { c.contentResolver.releasePersistableUriPermission(prima, tutto) } catch (_: SecurityException) {}
    }
    /** "primary:Documenti/Posta" si dice "Documenti/Posta". */
    fun percorso(u: Uri) = DocumentsContract.getTreeDocumentId(u).let { id -> id.substringAfter(':').ifEmpty { id.substringBefore(':') } }
    /** Con `cartella`, una nuova con quel nome. Se quella scelta non c'è più (una scheda tolta) si torna a Download. */
    fun dove(c: Context, cartella: String? = null): Dove {
        val u = scelta(c)
        if (u != null) try {
            val radice = DocumentsContract.buildDocumentUriUsingTree(u, DocumentsContract.getTreeDocumentId(u))
            c.contentResolver.query(radice, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { if (it.moveToFirst()) {
                if (cartella == null) return Dove(radice, "", percorso(u).substringAfterLast('/'))
                DocumentsContract.createDocument(c.contentResolver, radice, DocumentsContract.Document.MIME_TYPE_DIR, cartella)?.let { d -> return Dove(d, "", cartella) }
            } }
        } catch (_: Exception) {}
        return Dove(null, "Download" + (cartella?.let { "/$it" } ?: ""), cartella ?: "Download")
    }
    /** Il file si vede solo quando è intero; nella cartella scelta, se non arriva in fondo sparisce. */
    fun metti(c: Context, nome: String, tipo: String, dove: Dove = dove(c), scrivi: (OutputStream) -> Unit): Salvato {
        val r = c.contentResolver
        if (dove.genitore != null) {
            val u = DocumentsContract.createDocument(r, dove.genitore, tipo, nome) ?: throw IOException(dove.nome)
            try { r.openOutputStream(u)!!.use(scrivi) } catch (e: Exception) { butta(c, u); throw e }
            return Salvato(u, dove.nome)
        }
        val pende = MediaStore.Downloads.IS_PENDING
        val u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, nome); put(MediaStore.Downloads.MIME_TYPE, tipo); put(MediaStore.Downloads.RELATIVE_PATH, dove.relativo); put(pende, 1) }) ?: throw IOException("Download")
        try { r.openOutputStream(u)!!.use(scrivi) } catch (e: Exception) { butta(c, u); throw e }
        r.update(u, ContentValues().apply { put(pende, 0) }, null, null)
        return Salvato(u, dove.nome)
    }
    fun butta(c: Context, u: Uri) { try { if (u.authority == MediaStore.AUTHORITY) c.contentResolver.delete(u, null, null) else DocumentsContract.deleteDocument(c.contentResolver, u) } catch (_: Exception) {} }
    /** `zitto`: nessuno l'ha chiesto, quindi se non c'è un'app adatta non si dice niente. */
    fun vedi(s: Schermata, u: Uri, tipo: String, zitto: Boolean = false) { try { s.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (e: ActivityNotFoundException) { if (!zitto) s.avviso(s.tr("Nessuna app per aprire questo file")) } }
    /** Dice dov'è finito. Un PDF si apre subito, con l'app del telefono: ma non addosso a chi intanto è passato ad altro. */
    fun detto(s: Schermata, nome: String, x: Salvato, tipo: String) {
        s.avviso(s.tr("{0} è in {1}", nome, x.dove), s.tr("Apri")) { vedi(it, x.uri, tipo) }
        if (tipo == "application/pdf" && Schermata.davanti) vedi(s, x.uri, tipo, true)
    }
}
