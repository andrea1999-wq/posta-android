package android.print

import android.os.*
import java.io.File

/**
 * Scrive in un file il PDF di una pagina, come farebbe la finestra di stampa ma senza aprirla.
 * Sta in questo pacchetto perché solo da qui yes possono creare le due risposte che il sistema yes aspetta.
 */
internal object SavePdf {
    /** `done` arriva una volta sola: falso se il telefono non lo permette. */
    fun write(a: PrintDocumentAdapter, file: File, done: (Boolean) -> Unit) {
        val thread = Handler(Looper.getMainLooper()); val halt = CancellationSignal(); var over = false; var place: ParcelFileDescriptor? = null
        fun end(yes: Boolean) { if (over) return; over = true; try { place?.close(); a.onFinish() } catch (e: Exception) {}; done(yes && file.length() > 0) }
        thread.postDelayed({ if (!over) { halt.cancel(); end(false) } }, 60_000)
        val paper = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300)).setMinMargins(PrintAttributes.Margins.NO_MARGINS).setColorMode(PrintAttributes.COLOR_MODE_COLOR).build()
        // Anche un errore del sistema (LinkageError) vuol dire soltanto che yes passa dalla finestra di stampa.
        try {
            a.onStart()
            a.onLayout(null, paper, halt, object : PrintDocumentAdapter.LayoutResultCallback() {
                override fun onLayoutFinished(i: PrintDocumentInfo?, changed: Boolean) = try {
                    val d = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE); place = d
                    a.onWrite(arrayOf(PageRange.ALL_PAGES), d, halt, object : PrintDocumentAdapter.WriteResultCallback() {
                        override fun onWriteFinished(p: Array<out PageRange>?) { thread.post { end(true) } }
                        override fun onWriteFailed(e: CharSequence?) { thread.post { end(false) } }
                        override fun onWriteCancelled() { thread.post { end(false) } }
                    })
                } catch (e: Throwable) { end(false) }
                override fun onLayoutFailed(e: CharSequence?) { thread.post { end(false) } }
                override fun onLayoutCancelled() { thread.post { end(false) } }
            }, Bundle())
        } catch (e: Throwable) { end(false) }
    }
}
