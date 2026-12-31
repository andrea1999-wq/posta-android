package it.posta.app

import android.content.*
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.IOException
import java.io.InputStream

/** Where attachments go on this phone, and which ones open by themselves once they're there. */
internal object Downloads {
    /**
     * The kinds one can choose in the settings, with the name they are kept under. Only PDFs open unless told
     * otherwise.
     */
    enum class Kind(val keyName: String, val byDefault: Boolean) {
        PDF("apriPdf", true),
        OFFICE("apriDocumenti", false),
        PROGRAMS("apriProgrammi", false),
        ARCHIVES("apriArchivi", false),
    }

    private val OFFICE =
        "doc docx docm dot dotx dotm rtf odt ott xls xlsx xlsm xlsb xlt xltx xltm ods ots csv ppt pptx pptm pps ppsx ppsm pot potx potm odp otp vsd vsdx vsdm vss vssx vst vstx odg mpp pub pages numbers key"
            .split(" ")
            .toSet()
    private val PROGRAMS =
        "apk apks apkm xapk aab exe msi msix appx com bat cmd scr pif ps1 vbs vbe js jse jar wsf hta lnk reg cpl dll sh run bin deb rpm appimage dmg pkg app iso img html htm svg"
            .split(" ")
            .toSet()
    private val ARCHIVES = "zip zipx rar 7z tar gz tgz bz2 tbz xz txz zst cab arj lzh z ace".split(" ").toSet()

    private fun ending(label: String) = label.trimEnd('.', ' ').substringAfterLast('.', "").lowercase()

    /**
     * By its name, which is what the phone goes by; the kind the sender declares only counts when it makes the file
     * more dangerous, or there's no name to go by.
     */
    fun kindOf(label: String, declared: String): Kind? {
        val e = ending(label)
        val d = declared.lowercase().substringBefore(';').trim()
        return when {
            e in PROGRAMS ||
                d == "application/vnd.android.package-archive" ||
                d == "text/html" ||
                d.startsWith("application/x-ms") && ("download" in d || "installer" in d) ||
                d == "application/x-sh" -> Kind.PROGRAMS
            e == "pdf" || e.isEmpty() && d == "application/pdf" -> Kind.PDF
            e in OFFICE -> Kind.OFFICE
            e in ARCHIVES -> Kind.ARCHIVES
            else -> null
        }
    }

    /** What to tell the app that opens it: many senders declare PDFs as generic files. */
    fun mimeType(label: String, declared: String) =
        if (kindOf(label, declared) == Kind.PDF) "application/pdf" else declared.ifEmpty { "application/octet-stream" }

    fun canOpen(c: Context, k: Kind) = Store.of(c).getBoolean(k.keyName, k.byDefault)

    fun canOpen(c: Context, k: Kind, yes: Boolean) = Store.of(c).edit().putBoolean(k.keyName, yes).apply()

    private val FORBIDDEN = Regex("[\\p{Cntrl}\\p{Cf}/\\\\:*?\"<>|]")

    /** The end stays: it says what kind of file it is. */
    fun fileName(s: String): String {
        val clean = s.replace(FORBIDDEN, "_").trim().trimStart('.').ifBlank { "allegato" }
        if (clean.length <= 114) return clean
        val end = clean.substringAfterLast('.', "").takeIf { it.length in 1..12 }?.let { ".$it" } ?: ""
        return cut(clean, 114 - end.length) + end
    }

    /** A folder named after a subject: it must be good for every file system, SD cards included. */
    fun folderName(subject: String?): String =
        cut(subject.orEmpty().replace(FORBIDDEN, " ").replace(Regex("\\s+"), " ").trim(' ', '.'), 60)
            .trim(' ', '.')
            .ifEmpty { "Allegati" }

    /** Never half of an emoji. */
    private fun cut(s: String, n: Int) =
        if (s.length <= n) s else s.take(if (Character.isHighSurrogate(s[n - 1])) n - 1 else n)

    /** In the app the phone has for it. */
    fun show(s: Screen, u: Uri, kind: String) =
        try {
            s.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(u, kind).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (e: ActivityNotFoundException) {
            s.notice(s.tr("Nessuna app per aprire questo file"))
        }

    // ---- where ------------------------------------------------------------------------------------------

    /** The folder chosen in the settings; null: Download. */
    fun place(c: Context): Uri? = Store.of(c).getString("cartella", null)?.let(Uri::parse)

    /** The phone lets us in there also after a restart, until we give the permission back. */
    fun place(c: Context, u: Uri?) {
        val before = place(c)
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if (u != null) c.contentResolver.takePersistableUriPermission(u, flags)
        if (before != null && before != u)
            try {
                c.contentResolver.releasePersistableUriPermission(before, flags)
            } catch (e: SecurityException) {}
        Store.of(c).edit().putString("cartella", u?.toString()).apply()
    }

    /** "primary:Documenti/Posta" → "Documenti/Posta". */
    fun written(id: String) = id.substringAfter(':').ifEmpty { id.substringBefore(':') }

    fun placeName(c: Context): String =
        place(c)?.let {
            try {
                written(DocumentsContract.getTreeDocumentId(it))
            } catch (e: IllegalArgumentException) {
                null
            }
        } ?: "Download"

    /** One round of downloads: one folder for all its files. */
    class Batch(private val c: Context, private val folder: String? = null) {
        private val r: ContentResolver = c.contentResolver
        private var tree: Uri? = place(c)
        private var directory: Uri? = null
        /** The folder chosen is gone (card taken out, folder deleted): it went to Download. */
        var fellBack = false
            private set

        val where
            get() = listOfNotNull(if (tree == null) "Download" else placeName(c), folder).joinToString("/")

        private fun directory(t: Uri): Uri =
            directory
                ?: run {
                    val root = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
                    (if (folder == null) root
                        else
                            DocumentsContract.createDocument(r, root, DocumentsContract.Document.MIME_TYPE_DIR, folder)
                                ?: throw IOException("cartella"))
                        .also { directory = it }
                }

        private fun inTheTree(t: Uri, label: String, kind: String): Uri? =
            try {
                DocumentsContract.createDocument(r, directory(t), kind, label)
            } catch (e: Exception) {
                null
            }

        fun write(label: String, kind: String, open: () -> InputStream): Uri {
            tree?.let { t ->
                val u = inTheTree(t, label, kind)
                if (u != null) {
                    try {
                        open().use { i -> r.openOutputStream(u)!!.use { i.copyTo(it) } }
                    } catch (e: Exception) {
                        try {
                            DocumentsContract.deleteDocument(r, u)
                        } catch (x: Exception) {}
                        throw e
                    }
                    return u
                }
                tree = null
                fellBack = true
            }
            val k =
                ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, label)
                    put(MediaStore.Downloads.MIME_TYPE, kind)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                    if (folder != null) put(MediaStore.Downloads.RELATIVE_PATH, "Download/$folder")
                }
            val u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, k) ?: throw IOException("Download")
            try {
                open().use { i -> r.openOutputStream(u)!!.use { i.copyTo(it) } }
            } catch (e: Exception) {
                r.delete(u, null, null)
                throw e
            }
            k.clear()
            k.put(MediaStore.Downloads.IS_PENDING, 0)
            r.update(u, k, null, null)
            return u
        }
    }
}
