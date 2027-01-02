package it.posta.app

import android.content.Intent
import android.webkit.WebView
import android.widget.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.*
import org.robolectric.annotation.*

/** The text of a message, its bar, and who one has unsubscribed from. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
internal class WritingTest : OnScreen() {
    private fun compose(): Compose {
        enter()
        list()
        val s =
            Robolectric.buildActivity(
                    Compose::class.java,
                    Intent().putExtra("mailto", "mailto:luca@example.com?subject=Prova&body=Ciao"),
                )
                .setup()
                .get()
        waitFor("pronto") { lookFor(s, "Invia").first().isEnabled }
        // The signatures are read again right after: only then the page is asked nothing more by itself.
        waitFor("firme lette") { "setSignature" in asked(textOf(s)) }
        return s
    }

    private fun textOf(s: Compose) = views(s.window.decorView).first { it is EditorView } as EditorView

    /** The page isn't run here: what it would say is said for it. What it does is tried in a browser, by page.mjs. */
    private fun asked(e: EditorView) =
        Shadows.shadowOf(views(e).first { it is WebView } as WebView).lastEvaluatedJavascript.orEmpty()

    private fun look(font: String = "", size: Int = 16, more: JSONObject.() -> Unit = {}) =
        JSONObject()
            .put("font", font)
            .put("size", size)
            .put("align", "left")
            .put("block", "text")
            .put("image", JSONObject.NULL)
            .apply(more)

    @Test
    fun a_the_text() {
        val s = compose()
        val e = textOf(s)
        assertTrue(e.html, "<p>Ciao</p>" in e.html)
        e.onMessage("pronto", "<p>Ciao</p><br>")
        assertTrue(e.ready)
        assertEquals("<p>Ciao</p><br>", e.html)
        // Nobody has touched it: leaving asks nothing.
        @Suppress("DEPRECATION") s.onBackPressed()
        thread.idleFor(java.time.Duration.ofSeconds(4))
        assertTrue(s.isFinishing)
        val y = compose()
        textOf(y).onMessage("html", "<p>Ciao <b>Luca</b></p>")
        @Suppress("DEPRECATION") y.onBackPressed()
        thread.idle()
        assertTrue(c(y, "Salvare la bozza?"))
    }

    @Test
    fun f_bar() {
        val s = compose()
        val e = textOf(s)
        capture(s, "70-barra")
        touch(s, "Carattere")
        capture(s, "71-carattere")
        written(s, "Georgia")
        assertTrue(asked(e), "\"font\",[\"Georgia\"]" in asked(e))
        e.onMessage("aspetto", look("Georgia", 37))
        assertTrue(c(s, "Georgia") && c(s, "37"))
        touch(s, "Grandezza del testo")
        val n = fields(s).last()
        assertEquals("37", n.text.toString())
        n.setText("500")
        capture(s, "72-grandezza")
        written(s, "Fatto")
        assertTrue(asked(e), "\"size\",[120]" in asked(e))
        touch(s, "Grandezza del testo")
        written(s, "Normale")
        assertTrue(asked(e), "\"size\",[null]" in asked(e))
        touch(s, "Colore del testo")
        capture(s, "73-colori")
        touch(s, "#1c7ed6")
        assertTrue(asked(e), "\"color\",[\"#1c7ed6\"]" in asked(e))
        touch(s, "Evidenziatore")
        touch(s, "#fff176")
        assertTrue("\"marker\",[\"#fff176\"]" in asked(e))
        touch(s, "Allineamento")
        capture(s, "74-allineamento")
        written(s, "Centra")
        assertTrue("\"align\",[\"center\"]" in asked(e))
        touch(s, "Titolo")
        written(s, "Titolo grande")
        assertTrue("\"block\",[\"h1\"]" in asked(e))
        touch(s, "Tabella")
        capture(s, "75-tabella")
        written(s, "Inserisci")
        assertTrue(asked(e), "\"table\",[3,2]" in asked(e))
        e.onMessage("aspetto", look { put("table", true) })
        touch(s, "Tabella")
        written(s, "Aggiungi riga")
        assertTrue("\"row+\"" in asked(e))
        touch(s, "Link")
        fields(s).last().setText("boh")
        written(s, "Aggiungi")
        assertTrue(c(s, "I link devono iniziare"))
        fields(s).last().setText("https://example.com")
        written(s, "Aggiungi")
        assertTrue("\"link\",\"https:" in asked(e))
        // The tools of a picture are there only when one is chosen.
        assertFalse(c(s, "Al centro"))
        e.onMessage("aspetto", look { put("image", 240).put("place", "wrapLeft").put("alt", "") })
        assertTrue(c(s, "240 px") && lookFor(s, "A sinistra, con il testo intorno").first().isSelected)
        capture(s, "76-foto")
        touch(s, "A destra, con il testo intorno")
        assertTrue("posta.placePicture(\"wrapRight\")" in asked(e))
        touch(s, "Descrizione")
        fields(s).last().setText("Il lago")
        written(s, "Salva")
        assertTrue("Il lago" in asked(e))
        touch(s, "Immagine nel testo")
        assertEquals("image/*", Shadows.shadowOf(s).nextStartedActivityForResult.intent.type)
    }

    @Test
    fun g_pictures_of_the_phone() {
        val png =
            java.io
                .ByteArrayOutputStream()
                .also {
                    android.graphics.Bitmap.createBitmap(4, 2, android.graphics.Bitmap.Config.ARGB_8888)
                        .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                .toByteArray()
        assertTrue(Photo.address(png)!!.startsWith("data:image/png;base64,"))
        assertNull(Photo.address(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun h_who_was_asked_to_stop() {
        fun x(last: String, asked: String?) =
            JSONObject().put("last", last).put("unsubscribedAt", asked ?: JSONObject.NULL)
        assertTrue(Subscriptions.stays(x("2026-12-10T10:00:00Z", null)))
        assertFalse(Subscriptions.stays(x("2026-12-10T10:00:00Z", "2026-12-11T10:00:00Z")))
        assertFalse(
            "qualche giorno per smettere",
            Subscriptions.stays(x("2026-12-13T10:00:00Z", "2026-12-11T10:00:00Z")),
        )
        assertTrue("scrive ancora", Subscriptions.stays(x("2026-12-20T10:00:00Z", "2026-12-11T10:00:00Z")))
        enter()
        val y = openUp(list().get(), "Offerte")
        waitFor("avviso") { c(y, "Disiscriviti") }
        capture(y, "77-newsletter")
        for (d in Mail.fetched.values) if (d.optJSONObject("unsubscribe") != null)
            d.put("unsubscribedAt", "2026-12-28T10:00:00Z")
        val z = openUp(list().get(), "Offerte")
        waitFor("già fatto") { c(z, "ti sei già disiscritto") }
        assertFalse(c(z, "Disiscriviti"))
        assertFalse(c(z, "Non è una newsletter"))
        capture(z, "78-disiscritto")
        for (d in Mail.fetched.values) if (d.remove("unsubscribe") != null) {
            d.remove("unsubscribedAt")
            d.put("category", "newsletter")
        }
        val w = openUp(list().get(), "Offerte")
        waitFor("senza modo di disiscriversi lo dice lo stesso") { c(w, "Non è una newsletter") }
        assertFalse(c(w, "Disiscriviti"))
    }
}
