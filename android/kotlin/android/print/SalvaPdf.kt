package android.print

import android.os.*
import java.io.File

/**
 * Scrive in un file il PDF di una pagina, come farebbe la finestra di stampa ma senza aprirla.
 * Sta in questo pacchetto perché solo da qui si possono creare le due risposte che il sistema si aspetta.
 */
internal object SalvaPdf {
    /** `fatto` arriva una volta sola: falso se il telefono non lo permette. */
    fun scrivi(a: PrintDocumentAdapter, file: File, fatto: (Boolean) -> Unit) {
        val filo = Handler(Looper.getMainLooper()); val ferma = CancellationSignal(); var finito = false; var dove: ParcelFileDescriptor? = null
        fun fine(si: Boolean) { if (finito) return; finito = true; try { dove?.close(); a.onFinish() } catch (e: Exception) {}; fatto(si && file.length() > 0) }
        filo.postDelayed({ if (!finito) { ferma.cancel(); fine(false) } }, 60_000)
        val carta = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300)).setMinMargins(PrintAttributes.Margins.NO_MARGINS).setColorMode(PrintAttributes.COLOR_MODE_COLOR).build()
        // Anche un errore del sistema (LinkageError) vuol dire soltanto che si passa dalla finestra di stampa.
        try {
            a.onStart()
            a.onLayout(null, carta, ferma, object : PrintDocumentAdapter.LayoutResultCallback() {
                override fun onLayoutFinished(i: PrintDocumentInfo?, cambiato: Boolean) = try {
                    val d = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE); dove = d
                    a.onWrite(arrayOf(PageRange.ALL_PAGES), d, ferma, object : PrintDocumentAdapter.WriteResultCallback() {
                        override fun onWriteFinished(p: Array<out PageRange>?) { filo.post { fine(true) } }
                        override fun onWriteFailed(e: CharSequence?) { filo.post { fine(false) } }
                        override fun onWriteCancelled() { filo.post { fine(false) } }
                    })
                } catch (e: Throwable) { fine(false) }
                override fun onLayoutFailed(e: CharSequence?) { filo.post { fine(false) } }
                override fun onLayoutCancelled() { filo.post { fine(false) } }
            }, Bundle())
        } catch (e: Throwable) { fine(false) }
    }
}
