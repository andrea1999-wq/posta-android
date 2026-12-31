package android.print

import android.os.*
import java.io.File

/**
 * Writes a page's PDF to a file, as the print window would but without opening it. It lives in this package because
 * only from here can the two callbacks the system waits for be created.
 */
internal object SavePdf {
    /** `done` arrives only once: false if the phone doesn't allow it. */
    fun write(a: PrintDocumentAdapter, file: File, done: (Boolean) -> Unit) {
        val thread = Handler(Looper.getMainLooper())
        val halt = CancellationSignal()
        var over = false
        var place: ParcelFileDescriptor? = null
        fun end(yes: Boolean) {
            if (over) return
            over = true
            try {
                place?.close()
                a.onFinish()
            } catch (e: Exception) {}
            done(yes && file.length() > 0)
        }
        thread.postDelayed(
            {
                if (!over) {
                    halt.cancel()
                    end(false)
                }
            },
            60_000,
        )
        val paper =
            PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build()
        // A system error (LinkageError) also just means going through the print window.
        try {
            a.onStart()
            a.onLayout(
                null,
                paper,
                halt,
                object : PrintDocumentAdapter.LayoutResultCallback() {
                    override fun onLayoutFinished(i: PrintDocumentInfo?, changed: Boolean) =
                        try {
                            val d =
                                ParcelFileDescriptor.open(
                                    file,
                                    ParcelFileDescriptor.MODE_READ_WRITE or
                                        ParcelFileDescriptor.MODE_CREATE or
                                        ParcelFileDescriptor.MODE_TRUNCATE,
                                )
                            place = d
                            a.onWrite(
                                arrayOf(PageRange.ALL_PAGES),
                                d,
                                halt,
                                object : PrintDocumentAdapter.WriteResultCallback() {
                                    override fun onWriteFinished(p: Array<out PageRange>?) {
                                        thread.post { end(true) }
                                    }

                                    override fun onWriteFailed(e: CharSequence?) {
                                        thread.post { end(false) }
                                    }

                                    override fun onWriteCancelled() {
                                        thread.post { end(false) }
                                    }
                                },
                            )
                        } catch (e: Throwable) {
                            end(false)
                        }

                    override fun onLayoutFailed(e: CharSequence?) {
                        thread.post { end(false) }
                    }

                    override fun onLayoutCancelled() {
                        thread.post { end(false) }
                    }
                },
                Bundle(),
            )
        } catch (e: Throwable) {
            end(false)
        }
    }
}
