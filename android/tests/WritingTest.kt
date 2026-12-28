package it.posta.app

import android.content.Intent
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
    private fun field(): Editore { enter(); return Editore(list().get().v) }
    private fun compose(): Compose { enter(); val s = Robolectric.buildActivity(Compose::class.java, Intent().putExtra("mailto", "mailto:luca@example.com?subject=Prova&body=Ciao")).setup().get(); waitFor("pronto") { lookFor(s, "Invia").first().isEnabled }; return s }
    private fun textOf(s: Compose) = views(s.window.decorView).first { it is Editore } as Editore
    private fun has(e: Editore, vararg pieces: String) { val h = e.html(); for (p in pieces) assertTrue("manca $p in $h", p in h) }
    /** What a picture of 4 by 2 looks like as an address. */
    private fun picture() = "data:image/png;base64," + java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(4, 2, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }

    @Test fun a_formatting() {
        val e = field()
        for (h in listOf("<p>Ciao <b>Luca</b> e <i>Anna</i></p>", "<ul><li>uno</li><li>due</li></ul>", "<ol><li>uno</li><li>due</li></ol>", "<p>vedi <a href=\"https://example.com/x?a=1&amp;b=2\">qui</a></p>")) { e.openUp(h); val one = e.html(); for (t in Regex("<(b|i|ul|ol|li|a)[ >]").findAll(h)) assertTrue("$h -> $one", t.value.dropLast(1) in one); e.openUp(one); assertEquals(one, e.html()) }
        has(e, "https://example.com/x?a=1&amp;b=2"); assertEquals("vedi qui", e.text.toString())
        e.setText("a <script> & b"); assertTrue(e.html(), "&lt;script&gt; &amp; b" in e.html())
        e.setText("prova"); e.setSelection(0, 5); e.change(Editore.Tick.BOLDFACE); assertTrue(e.html(), "<b>prova</b>" in e.html()); e.change(Editore.Tick.BOLDFACE); assertFalse("<b>" in e.html())
    }
    @Test fun b_what_the_site_writes_comes_back_the_same() {
        val e = field(); val cell = Grid.CELL; val img = picture()
        for ((h, pieces) in listOf(
            "<div><span style=\"font-family: Georgia, serif; font-size: 23px\">Ciao</span></div>" to listOf("font-family: Georgia, serif", "font-size: 23px"),
            "<div><font face=\"Verdana\" color=\"#d32f2f\">Ciao</font></div>" to listOf("Verdana, Geneva", "color: #d32f2f"),
            "<div><span style=\"background-color: rgb(255, 241, 118); color: rgb(32, 33, 36);\">Ciao</span></div>" to listOf("background-color: #fff176", "color: #202124"),
            "<div style=\"text-align: center;\">uno</div><div style=\"text-align: right\">due</div><div style=\"text-align: justify\">tre</div>" to listOf("text-align: center\">uno", "text-align: right\">due", "text-align: justify\">tre"),
            "<blockquote style=\"margin: 0 0 0 40px; border: none; padding: 0px;\">dentro</blockquote>" to listOf("margin-left: 40px\">dentro"),
            "<h1>Grande</h1><h2>Medio</h2><div>testo</div>" to listOf("<h1>Grande</h1>", "<h2>Medio</h2>", "<div>testo</div>"),
            "<div>sopra</div><hr><div>sotto</div>" to listOf("<div>sopra</div><hr><div>sotto</div>"),
            "<div>ecco <img src=\"$img\" alt=\"\" width=\"200\" style=\"width: 200px;\"> qui</div>" to listOf(img, "width=\"200\""),
            "<table style=\"border-collapse:collapse;width:100%\"><tbody><tr>$cell<b>a</b></td>${cell}b</td></tr></tbody></table><div>dopo</div>" to listOf("<b>a</b>", "</tr></tbody></table><div>dopo</div>"),
            "<div>uno</div><div><br></div><div>due</div>" to listOf("<div>uno</div><div><br></div><div>due</div>"))) {
            e.openUp(h); has(e, *pieces.toTypedArray()); val one = e.html(); e.openUp(one); assertEquals(one, e.html())
        }
        e.openUp("<style>p{color:red}</style><p>&nbsp;a &lt;b&gt;</p>"); assertFalse(e.html(), "red" in e.html()); has(e, "a &lt;b&gt;")
    }
    @Test fun c_looks() {
        val e = field(); e.setText("ciao mondo"); e.setSelection(0, 10); e.change(Looks.Kind.SIZE, 23); e.setSelection(0, 4); e.change(Looks.Kind.FONT, "Georgia"); e.change(Looks.Kind.TINT, Looks.color("#1c7ed6"))
        assertEquals(23, e.look(Looks.Kind.SIZE)); assertEquals("Georgia", e.look(Looks.Kind.FONT)); has(e, "Georgia, serif; font-size: 23px; color: #1c7ed6", "font-size: 23px\"> mondo")
        e.change(Looks.Kind.SIZE, null); assertNull(e.look(Looks.Kind.SIZE)); e.setSelection(5, 10); assertEquals("solo dove si era scelto", 23, e.look(Looks.Kind.SIZE))
        // With nothing selected it holds for what one types next.
        e.setText(""); e.change(Looks.Kind.MARKER, Looks.color("#fff176")); e.text.append("x"); has(e, "background-color: #fff176"); e.text.append("y"); has(e, ">xy</span>")
        e.setSelection(0, 2); e.cleanUp(); assertEquals("<div>xy</div>", e.html())
        assertEquals(120, Looks.number("500", Looks.SMALLEST, Looks.LARGEST)); assertEquals(6, Looks.number("1", Looks.SMALLEST, Looks.LARGEST)); assertNull(Looks.number("", 6, 120)); assertNull(Looks.color("boh"))
    }
    @Test fun d_lines() {
        val e = field(); e.setText("titolo"); e.setSelection(6); e.reshape { it.with(title = 1) }; has(e, "<h1>titolo</h1>")
        e.text.append("\n"); e.text.append("testo"); assertEquals("<h1>titolo</h1><div>testo</div>", e.html())
        e.setText("a"); e.setSelection(1); e.reshape { it.with(side = Looks.Side.CENTER) }; e.text.append("\n"); e.text.append("b"); assertEquals("chi va a capo resta al centro", 2, Regex("text-align: center").findAll(e.html()).count())
        e.setSelection(3); e.reshape { it.with(indent = it.indent + 1) }; e.reshape { it.with(indent = it.indent + 1) }; has(e, "text-align: center; margin-left: 80px\">b"); repeat(3) { e.reshape { it.with(indent = it.indent - 1) } }; assertFalse("margin" in e.html())
        e.setText("uno"); e.setSelection(3); e.change(Editore.Row.POINTS); e.text.append("\n"); e.text.append("due"); assertEquals("<ul><li>uno</li><li>due</li></ul>", e.html())
        e.text.append("\n"); e.text.append("\n"); e.text.append("fine"); has(e, "</ul><div>fine</div>")
    }
    @Test fun e_things_in_the_text() {
        val e = field(); e.setText("sopra"); e.setSelection(5); e.line(); e.text.insert(e.selectionStart, "sotto"); assertEquals("<div>sopra</div><hr><div>sotto</div>", e.html())
        e.setText(""); val t = e.table(List(2) { List(3) { Grid.empty() } }); e.insert(t); assertEquals(6, Regex("<td").findAll(e.html()).count()); has(e, "</table><div><br></div>")
        val two = t.changed(t.rows.dropLast(1)); e.replace(t, two); assertEquals(3, Regex("<td").findAll(e.html()).count()); e.replace(two, null); assertFalse("<table" in e.html())
        e.setText("foto "); e.setSelection(5); val p = e.photo(picture()); assertTrue(p.good); assertEquals(4, p.wideNow); e.insert(p); has(e, "foto <img src=\"data:image/png"); e.replace(p, Photo(Ui(e.context), p.src, 250, "", e.room)); has(e, "width=\"250\"")
        assertFalse(e.photo("data:image/png;base64,AAAA").good)
    }
    private fun EditorUi(e.context) = Ui(context)
    @Test fun f_bar() {
        val s = compose(); val e = textOf(s); e.requestFocus(); e.setSelection(0, 4); foto(s, "70-barra")
        touch(s, "Carattere"); foto(s, "71-carattere"); written(s, "Georgia"); thread.idle(); has(e, "Georgia, serif"); assertTrue(c(s, "Georgia"))
        touch(s, "Grandezza del testo"); val n = fields(s).last(); assertEquals("16", n.text.toString()); n.setText("37"); foto(s, "72-grandezza"); written(s, "Fatto"); has(e, "font-size: 37px")
        touch(s, "Colore del testo"); foto(s, "73-colori"); touch(s, "#1c7ed6"); has(e, "color: #1c7ed6"); touch(s, "Evidenziatore"); touch(s, "#fff176"); has(e, "background-color: #fff176")
        touch(s, "Allineamento"); foto(s, "74-allineamento"); written(s, "Centra"); has(e, "text-align: center"); touch(s, "Titolo"); written(s, "Titolo grande"); has(e, "<h1")
        e.setSelection(e.length()); touch(s, "Tabella"); val cells = fields(s).filter { it.contentDescription?.startsWith("Riga") == true }; assertEquals(6, cells.size); cells[0].setText("Pane & latte"); cells[1].setText("3"); foto(s, "75-tabella")
        touch(s, "Aggiungi riga"); assertEquals(8, fields(s).count { it.contentDescription?.startsWith("Riga") == true }); written(s, "Fatto"); has(e, "Pane &amp; latte"); assertEquals(8, Regex("<td").findAll(e.html()).count())
        // A tap on it opens it again, with what was in there.
        val t = e.text.getSpans(0, e.length(), Grid::class.java).single(); e.tapped(t); thread.idle(); assertEquals("Pane & latte", fields(s).first { it.contentDescription == "Riga 1, colonna 1" }.text.toString()); written(s, "Fatto")
        touch(s, "Linea"); has(e, "<hr>"); e.insert(e.photo(picture(), 200)); val p = e.text.getSpans(0, e.length(), Photo::class.java).single(); e.tapped(p); thread.idle(); written(s, "Originale"); assertFalse("width=" in e.html().substringAfter("<img"))
        foto(s, "76-tutto"); touch(s, "Immagine nel testo"); assertEquals("image/*", org.robolectric.Shadows.shadowOf(s).nextStartedActivityForResult.intent.type)
    }
    @Test fun g_who_was_asked_to_stop() {
        fun x(last: String, asked: String?) = JSONObject().put("last", last).put("unsubscribedAt", asked ?: JSONObject.NULL)
        assertTrue(Subscriptions.stays(x("2026-12-10T10:00:00Z", null))); assertFalse(Subscriptions.stays(x("2026-12-10T10:00:00Z", "2026-12-11T10:00:00Z"))); assertFalse("qualche giorno per smettere", Subscriptions.stays(x("2026-12-13T10:00:00Z", "2026-12-11T10:00:00Z"))); assertTrue("scrive ancora", Subscriptions.stays(x("2026-12-20T10:00:00Z", "2026-12-11T10:00:00Z")))
        enter(); val y = openUp(list().get(), "Offerte"); waitFor("avviso") { c(y, "Disiscriviti") }; foto(y, "77-newsletter")
        for (d in Mail.readOnes.values) if (d.optJSONObject("unsubscribe") != null) d.put("unsubscribedAt", "2026-12-28T10:00:00Z")
        val z = openUp(list().get(), "Offerte"); waitFor("già fatto") { c(z, "ti sei già disiscritto") }; assertFalse(c(z, "Disiscriviti")); assertFalse(c(z, "Non è una newsletter")); foto(z, "78-disiscritto")
    }
}
