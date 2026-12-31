package it.posta.app

import android.graphics.*
import android.net.Uri
import android.view.MotionEvent
import android.widget.TextView
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.*
import org.robolectric.annotation.*

/** The PDF reader, with a pretend engine: the real one belongs to the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
internal class PdfTest : OnScreen() {
    private val done = java.util.Collections.synchronizedSet(HashSet<Int>())
    @Volatile private var closed = false

    private inner class Pretend : PdfSource {
        override val pages = 30

        override fun measure(i: Int) = if (i == 1) 842 to 595 else 595 to 842

        override fun draw(i: Int, onto: Bitmap, place: Rect, how: Matrix) {
            done += i
            Canvas(onto).run {
                clipRect(place)
                concat(how)
                val p = Paint().apply { textSize = 40f }
                drawText("Pagina ${i + 1}", 50f, 90f, p)
                p.textSize = 12f
                for (r in 1..20) drawText("Riga $r: testo di prova", 50f, 120f + r * 30, p)
            }
        }

        override fun links(i: Int) =
            listOf(
                RectF(50f, 60f, 300f, 100f) to Uri.parse("https://example.com/conto"),
                RectF(50f, 300f, 300f, 400f) to Uri.parse("javascript:alert(1)"),
            )

        override fun close() {
            closed = true
        }
    }

    private fun pause(ms: Long) = thread.idleFor(java.time.Duration.ofMillis(ms))

    @Test
    fun a_reader() {
        val real = PdfReader.open
        try {
            PdfReader.open = { f, k ->
                assertTrue(f.readText().startsWith("%PDF"))
                if (k != "prova") throw SecurityException()
                Pretend()
            }
            enter()
            val m = openUp(list().get(), "Fattura di dicembre")
            waitFor("allegato") { c(m, "Fattura 2026-12.pdf") && still(m) }
            while (Shadows.shadowOf(m).nextStartedActivity != null) Unit
            touch(m, "Fattura 2026-12.pdf")
            val i = Shadows.shadowOf(m).nextStartedActivity
            assertEquals(PdfReader::class.java.name, i.component!!.className)
            val q = Robolectric.buildActivity(PdfReader::class.java, i).setup()
            val y = q.get()
            waitFor("password") { c(y, "Questo PDF è protetto da password.") }
            fields(y)[0].setText("no")
            touch(y, "Apri")
            waitFor("sbagliata") { c(y, "Password sbagliata. Riprova.") }
            capture(y, "66-pdf-password")
            fields(y)[0].setText("prova")
            touch(y, "Apri")
            waitFor("pagine") { lookFor(y, "1 / 30").any { it is TextView && it.width > 0 } }
            val f = views(y.window.decorView).first { it is PdfSheets } as PdfSheets
            fun draw() = f.draw(Canvas(Bitmap.createBitmap(f.width, f.height, Bitmap.Config.ARGB_8888)))
            waitFor("disegnate") {
                draw()
                0 in done && 1 in done
            }
            pause(300)
            capture(y, "67-pdf")
            assertTrue("solo le vicine: $done", done.size <= 5)
            links(y, f)
            f.enlarge(3f, 200f, 300f)
            assertEquals(3f, f.zoom)
            assertEquals(400f, f.x, 1f)
            assertEquals(600f, f.y, 1f)
            pause(300)
            Thread.sleep(400)
            thread.idle()
            capture(y, "68-pdf-zoom")
            f.enlarge(0.2f, 0f, 0f)
            assertEquals(1f, f.zoom)
            assertEquals(0f, f.x)
            f.enlarge(6f, 0f, 1e7f)
            f.enlarge(1f, 0f, f.height.toFloat())
            thread.idle()
            assertTrue(c(y, "30 / 30"))
            assertFalse(f.canScrollVertically(1))
            waitFor("ultima") {
                draw()
                29 in done
            }
            save(y)
            q.pause().stop().destroy()
            waitFor("chiuso") { closed && File(c.cacheDir, "lettore").list()!!.isEmpty() }
            // What isn't a PDF can at least be downloaded.
            PdfReader.open = { _, _ -> throw java.io.IOException() }
            val r = Robolectric.buildActivity(PdfReader::class.java, i).setup().get()
            waitFor("rovinato") { c(r, "Questo PDF non si può mostrare") }
            capture(r, "69-pdf-rovinato")
        } finally {
            PdfReader.open = real
        }
    }

    @Test
    fun b_which_ones() {
        fun pdf(m: String, f: String) = PdfReader.isPdf(org.json.JSONObject().put("mimeType", m).put("filename", f))
        assertTrue(pdf("application/pdf", "x") && pdf("application/octet-stream", "Conto.PDF"))
        assertFalse(pdf("text/plain", "pdf.txt"))
    }

    /** A link asks first; a dangerous one does nothing. */
    private fun links(y: PdfReader, f: PdfSheets) {
        val edge = y.v.dp(10)
        val k = (f.width - 2 * edge) / 595f
        fun finger(a: Int, px: Float, py: Float, t: Long) =
            MotionEvent.obtain(t, t, a, px, py, 0).let {
                f.dispatchTouchEvent(it)
                it.recycle()
            }
        fun tap(px: Float, py: Float) {
            val t = android.os.SystemClock.uptimeMillis()
            finger(MotionEvent.ACTION_DOWN, px, py, t)
            finger(MotionEvent.ACTION_UP, px, py, t)
            pause(500)
        }
        tap(edge + 100 * k, edge + 350 * k)
        Thread.sleep(200)
        thread.idle()
        assertFalse(c(y, "javascript:"))
        tap(edge + 100 * k, edge + 80 * k)
        waitFor("collegamento") { c(y, "https://example.com/conto") }
        written(y, "Copia")
        pause(1000)
    }

    private fun save(y: PdfReader) {
        val said = java.io.ByteArrayOutputStream()
        for (n in 1..20) Shadows.shadowOf(y.contentResolver)
            .registerOutputStream(
                android.content.ContentUris.withAppendedId(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    n.toLong(),
                ),
                said,
            )
        while (Shadows.shadowOf(y).nextStartedActivity != null) Unit
        touch(y, "Scarica Fattura 2026-12.pdf")
        waitFor("scaricato") { c(y, "Fattura 2026-12.pdf è in Download") }
        assertTrue(said.toString().startsWith("%PDF"))
    }
}
