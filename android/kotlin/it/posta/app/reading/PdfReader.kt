package it.posta.app

import android.content.*
import android.graphics.*
import android.graphics.pdf.*
import android.net.Uri
import android.os.*
import android.text.InputType
import android.view.*
import android.widget.*
import java.io.*
import java.util.concurrent.Executors

/** An open PDF. To be used from one thread only. */
internal interface PdfSource {
    val pages: Int

    /** Larghezza e altezza, in punti. */
    fun measure(i: Int): Pair<Int, Int>

    /** `place`: the part of the bitmap to fill. `how`: from the page's points to the bitmap. */
    fun draw(i: Int, onto: Bitmap, place: Rect, how: Matrix)

    fun links(i: Int): List<Pair<RectF, Uri>> = emptyList()

    fun close()
}

/** The phone's PDF engine: it runs in the system and doesn't execute what a PDF may contain. */
private class PhonePdf(f: File, key: String?) : PdfSource {
    private val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    private val r =
        try {
            if (Build.VERSION.SDK_INT >= 35 && key != null)
                PdfRenderer(fd, LoadParams.Builder().setPassword(key).build())
            else PdfRenderer(fd)
        } catch (e: Throwable) {
            try {
                fd.close()
            } catch (_: IOException) {}
            throw e
        }
    override val pages
        get() = r.pageCount

    override fun measure(i: Int) = r.openPage(i).use { it.width to it.height }

    override fun draw(i: Int, onto: Bitmap, place: Rect, how: Matrix) =
        r.openPage(i).use { it.render(onto, place, how, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }

    override fun links(i: Int) =
        if (Build.VERSION.SDK_INT < 35) emptyList()
        else r.openPage(i).use { p -> p.linkContents.flatMap { l -> l.bounds.map { it to l.uri } } }

    override fun close() = r.close()
}

/** An attached PDF, read inside Posta, like web/src/reading/components/PdfReader.tsx. */
class PdfReader : Screen() {
    private var file: File? = null
    private var source: PdfSource? = null
    private lateinit var label: String
    private lateinit var middle: FrameLayout
    private lateinit var down: ImageButton
    /** The engine can't stand two jobs at once. */
    private val pdfThread = Executors.newSingleThreadExecutor()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        label = Downloads.fileName(intent.getStringExtra("nome") ?: "")
        middle = FrameLayout(this)
        down =
            v.glyph(R.drawable.i_download, tr("Scarica {0}", label), v.col.caption, v.col.surface) { save() }
                .apply { visibility = View.INVISIBLE }
        reveal(v.stack(0, bar(label, down)).apply { addView(middle, spot(FULL, 0, 1f)) })
        fetch()
    }

    private fun put(x: View) {
        middle.removeAllViews()
        middle.addView(x, FrameLayout.LayoutParams(FULL, CORRECT, Gravity.CENTER))
    }

    private fun fetch() {
        val place = intent.getStringExtra("dove") ?: return finish()
        put(v.spin())
        val c = applicationContext
        perform(
            {
                val d = File(c.cacheDir, "lettore").apply { mkdirs() }
                // What was left if the app was closed abruptly.
                d.listFiles()?.forEach { it.delete() }
                val f = File.createTempFile("pdf", null, d)
                try {
                    Kept.attachment(c, place).use { i -> f.outputStream().use { i.copyTo(it) } }
                } catch (e: Exception) {
                    f.delete()
                    throw e
                }
                f
            },
            { e ->
                put(v.emptyOne(R.drawable.i_warning, Api.explain(this, e), v.button(tr("Riprova"), false) { fetch() }))
            },
        ) { f ->
            file = f
            down.visibility = View.VISIBLE
            readFrom(f, null)
        }
    }

    private fun readFrom(f: File, key: String?) {
        put(v.spin())
        pdfThread.execute {
            val r =
                try {
                    val x = open(f, key)
                    try {
                        Result.success(x to List(x.pages) { x.measure(it) })
                    } catch (e: Exception) {
                        x.close()
                        throw e
                    }
                } catch (e: Exception) {
                    Result.failure(e)
                }
            THREAD.post {
                val x = r.getOrNull()?.first
                if (isDestroyed) {
                    if (x != null) Thread { x.close() }.start()
                } else if (x != null && x.pages > 0) {
                    source = x
                    look(x, r.getOrThrow().second)
                } else if (r.exceptionOrNull() is SecurityException) locked(f, key != null)
                else {
                    x?.close()
                    put(
                        v.emptyOne(
                            R.drawable.i_warning,
                            tr(
                                "Questo PDF non si può mostrare: il file è rovinato o non è un PDF. Puoi comunque scaricarlo."
                            ),
                            v.button(tr("Scarica"), false, R.drawable.i_download) { save() },
                        )
                    )
                }
            }
        }
    }

    private fun locked(f: File, wrong: Boolean) {
        if (Build.VERSION.SDK_INT < 35)
            return put(
                v.emptyOne(
                    R.drawable.i_padlock,
                    tr(
                        "Questo PDF è protetto da password e questo telefono non può aprirlo qui. Scaricalo e aprilo con un'altra app."
                    ),
                    v.button(tr("Scarica"), false, R.drawable.i_download) { save() },
                )
            )
        val field =
            v.inputField(tr("Password"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD).apply {
                layoutParams = spot(below = v.dp(12))
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            }
        fun tryOut() {
            if (field.text.isNotEmpty()) {
                hideKeyboard()
                readFrom(f, field.text.toString())
            }
        }
        field.setOnEditorActionListener { _, _, _ ->
            tryOut()
            true
        }
        put(
            v.emptyOne(
                R.drawable.i_padlock,
                if (wrong) tr("Password sbagliata. Riprova.") else tr("Questo PDF è protetto da password."),
                field,
                v.button(tr("Apri")) { tryOut() },
            )
        )
        field.requestFocus()
    }

    private fun look(x: PdfSource, measures: List<Pair<Int, Int>>) {
        val place =
            v.caption("", 13.5, true, Color.WHITE).apply {
                background = v.rounded(0xCC22252D.toInt(), 99)
                setPadding(v.dp(13), v.dp(6), v.dp(13), v.dp(6))
            }
        middle.removeAllViews()
        middle.addView(
            PdfSheets(this, x, measures, pdfThread) { n ->
                place.text = "${n + 1} / ${measures.size}"
                place.contentDescription = tr("Pagina {0} di {1}", n + 1, measures.size)
            },
            FrameLayout.LayoutParams(FULL, FULL),
        )
        middle.addView(
            place,
            FrameLayout.LayoutParams(CORRECT, CORRECT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = v.dp(14)
            },
        )
    }

    internal fun link(u: Uri) {
        if (u.scheme?.lowercase() !in setOf("http", "https", "mailto", "tel")) return
        val f = Sheet(this, u.host ?: tr("Apri"))
        f.body.addView(v.caption(u.toString().take(600), 14.5, hue = v.col.text2).apply { setTextIsSelectable(true) })
        f.push(
            v.button(tr("Copia"), false) {
                f.shut()
                copyOut(u.toString())
            },
            v.button(tr("Apri")) {
                f.shut()
                openInTheBrowser(u.toString())
            },
        )
        f.openUp()
    }

    private fun save() {
        val f = file ?: return
        val batch = Downloads.Batch(applicationContext)
        val label = label
        perform(
            { batch.write(label, "application/pdf") { f.inputStream() } },
            { e -> notice(tr("{0} non scaricato: {1}", label, Api.explain(this, e))) },
        ) { u ->
            notice(
                if (batch.fellBack) tr("La cartella scelta non c’è più: {0} è in Download", label)
                else tr("{0} è in {1}", label, batch.where),
                tr("Apri"),
            ) { s ->
                Downloads.show(s, u, "application/pdf")
            }
        }
    }

    override fun onDestroy() {
        // After the last drawing in progress, not during it.
        val x = source
        val f = file
        pdfThread.execute {
            try {
                x?.close()
            } catch (_: Exception) {}
            f?.delete()
        }
        pdfThread.shutdown()
        super.onDestroy()
    }

    internal companion object {
        fun isPdf(x: org.json.JSONObject) =
            x.optString("mimeType") == "application/pdf" || x.optString("filename").endsWith(".pdf", true)

        /** The tests put a fake one here. */
        var open: (File, String?) -> PdfSource = { f, k -> PhonePdf(f, k) }
    }
}
