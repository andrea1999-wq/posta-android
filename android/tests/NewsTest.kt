package it.posta.app

import android.widget.*
import java.time.LocalDate
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.*
import org.robolectric.annotation.*

/** Signatures, calendar, certified mail, mail without the server, export and import. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
internal class NewsTest : OnScreen() {
    private fun one(id: String, account: String? = null, template: Boolean = false) =
        JSONObject()
            .put("id", id)
            .put("name", id)
            .put("html", "<div><b>$id</b><br>a &amp; b</div>")
            .put("accountId", account ?: JSONObject.NULL)
            .put("template", template)

    private fun settings(t: String): SettingsScreen {
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        waitFor("impostazioni") { c(i, "Tema") }
        section(i, t)
        return i
    }

    @Test
    fun a_which_signature() {
        val l = listOf(one("a"), one("b", "1"), one("m", template = true))
        fun id(u: String, account: String, reply: Boolean) =
            Signatures.chosen(l, JSONObject("{\"boxes\":$u}"), account, reply)?.optString("id")
        val u = "{\"\":{\"fresh\":\"a\",\"reply\":null},\"1\":{\"fresh\":\"b\",\"reply\":\"\"}}"
        assertEquals(
            listOf("b", null, "a", "a"),
            listOf(id(u, "1", false), id(u, "1", true), id(u, "2", false), id(u, "2", true)),
        )
        for (x in listOf("b", "gone", "m")) assertEquals(
            "di un'altra casella, tolta o modello: $x",
            "a",
            id("{\"\":{\"fresh\":\"a\"},\"2\":{\"fresh\":\"$x\"}}", "2", false),
        )
        assertEquals("a a & b", Signatures.plainText(l[0]))
        assertEquals("<div class=\"posta-firma\"></div>", Signatures.block(null, true))
        assertTrue(Signatures.block(l[0], true).startsWith("<div class=\"posta-firma\"><div>-- </div>"))
        Signatures.copy(l[0], null) { "$it (copia)" }
            .let {
                assertEquals("a (copia)", it.getString("name"))
                assertFalse(it.has("id"))
            }
        assertEquals("1", Signatures.copy(l[0], "1") { "no" }.getString("accountId"))
    }

    @Test
    fun b_signatures() {
        enter()
        list()
        val own = signature("Lavoro")
        val i = settings("Firme")
        waitFor("firme") { c(i, "in uso") }
        capture(i, "80-firme")
        assertTrue(c(i, "Per tutte le caselle") && c(i, "Risposte e inoltri") && c(i, "Come nei messaggi nuovi"))
        touch(i, "Altro per Lavoro")
        capture(i, "81-firma-menu")
        written(i, "Copia")
        written(i, "Tutte le caselle")
        waitFor("copiata") { c(i, "Lavoro (copia)") }
        touch(i, "Altro per Lavoro")
        written(i, "Modifica")
        val s = Robolectric.buildActivity(SignatureEditor::class.java, Shadows.shadowOf(i).nextStartedActivity).setup()
        val y = s.get()
        capture(y, "82-firma")
        assertTrue(c(y, "Modelli") && c(y, "Icone dei social"))
        val e = lookForText(y)
        e.onMessage("pronto", e.html)
        fields(y)[0].setText("Ufficio")
        e.onMessage("html", "<div>Ada</div>")
        thread.idleFor(java.time.Duration.ofSeconds(2))
        waitFor("salvata") {
            Api.listing(c, "/api/signatures").any { it.getString("name") == "Ufficio" && "Ada" in it.getString("html") }
        }
        for (x in Api.listing(c, "/api/signatures")) Api.text(c, "DELETE", "/api/signatures/" + x.getString("id"))
        Signatures.forgetIt()
        assertNotNull(own)
    }

    private fun lookForText(a: android.app.Activity) =
        views(a.window.decorView).first { it is EditorView } as EditorView

    @Test
    fun c_certified_mail() {
        val d =
            JSONObject(
                "{\"text\":\"busta\",\"pec\":{\"kind\":\"message\"},\"attachments\":[{\"filename\":\"postacert.eml\",\"index\":1}]}"
            )
        val a = Pec.original(d)!!
        Pec.put(d, a, JSONObject("{\"text\":\"vero\",\"attachments\":[]}"))
        assertEquals("vero", d.getString("text"))
        assertTrue(d.getBoolean("inside"))
        Pec.swapEnvelope(d)
        assertEquals("busta", d.getString("text"))
        assertFalse(d.getBoolean("inside"))
        assertTrue(
            Pec.trouble(JSONObject("{\"kind\":\"anomaly\"}")) &&
                !Pec.trouble(JSONObject("{\"kind\":\"receipt\",\"receipt\":\"accettazione\"}"))
        )
        enter()
        val y = openUp(list().get(), "POSTA CERTIFICATA")
        waitFor("messaggio vero") { c(y, "Mostra la busta") }
        capture(y, "83-pec")
        touch(y, "Mostra la busta")
        waitFor("busta") { c(y, "Nascondi la busta") }
    }

    @Test
    fun d_an_invitation() {
        enter()
        val y = openUp(list().get(), "Invito: Pranzo")
        waitFor("invito") { c(y, "Pranzo di fine anno") && c(y, "Forse") }
        capture(y, "84-invito")
    }

    /** An .ics handed over by another app: the event shows, and goes in the calendar without any message. */
    @Test
    fun d_event_file() {
        enter()
        val x = list().get()
        val u = android.net.Uri.parse("content://com.example.files/concerto.ics")
        val day = LocalDate.now().toString().replace("-", "")
        val ics =
            "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:x\r\nBEGIN:VEVENT\r\nUID:concerto@example.com\r\n" +
                "DTSTAMP:20260101T000000Z\r\nSUMMARY:Concerto\r\nDTSTART:${day}T190000Z\r\nDTEND:${day}T200000Z\r\n" +
                "END:VEVENT\r\nEND:VCALENDAR\r\n"
        Shadows.shadowOf(x.contentResolver).registerInputStream(u, ics.byteInputStream())
        x.onNewIntent(android.content.Intent(android.content.Intent.ACTION_VIEW, u))
        waitFor("evento del file") { c(x, "Concerto") && c(x, "Aggiungi al calendario") }
        capture(x, "88-file-ics")
        touch(x, "Aggiungi al calendario")
        // With more than one calendar it asks which.
        waitFor("aggiunto") {
            if (c(x, "Dove lo metto?")) touch(x, "Lavoro")
            c(x, "Aggiunto al calendario") || c(x, "È già in")
        }
        assertFalse(EventFile.isOne(android.net.Uri.parse("file:///data/data/it.posta.app/x.ics")))
    }

    @Test
    fun e_calendar() {
        enter()
        val i = settings("Calendario")
        assertTrue(c(i, "Avvisami degli appuntamenti"))
        capture(i, "85-calendario-impostazioni")
        val x = list().get()
        val s = EventSheet(x, Api.listing(c, "/api/calendars")) { _, _ -> }
        s.newEvent { EventForm.newEvent(it, LocalDate.now(), java.time.LocalDateTime.now()) }
        thread.idle()
        capture(x, "86-evento")
        assertTrue(c(x, "Promemoria"))
        fields(x)[0].setText("Riunione")
        written(x, "Salva")
        waitFor("creato") { fields(x).isEmpty() }
        touch(x, "Cartelle")
        touch(x, "Calendario")
        waitFor("eventi") { c(x, "Riunione") }
        touch(x, "Cerca negli eventi")
        thread.idle()
        fields(x).last().setText("riunione")
        val behind = lookFor(x, "Riunione").size
        written(x, "Cerca")
        waitFor("trovato") { lookFor(x, "Riunione").size > behind }
        capture(x, "87-cerca")
    }

    @Test
    fun f_without_the_server() {
        enter()
        val i = settings("Lettura")
        waitFor("copia") { c(i, "Leggi la posta anche senza server") }
        assertEquals(1000, Kept.megabytes(c))
        capture(i, "88-senza-server")
        Store.of(c).edit().putLong("copiaDel", 1).commit()
        val x = list().get()
        val rows = Mail.messages
        Kept.remember(c, Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=INBOX"))
        Kept.save(c)
        val l = Kept.list(c, Where(), null)!!
        assertTrue(l.getJSONArray("messages").length() > 0)
        assertTrue(Kept.list(c, Where(search = "fattura"), null)!!.getJSONArray("messages").length() > 0)
        assertEquals(0, Kept.list(c, Where(search = "zzzz"), null)!!.getJSONArray("messages").length())
        val q = rows[0].mailRef
        Kept.put(c, q, JSONObject().put("text", "tenuto"), rows[0].data)
        // The key store isn't here: what is encrypted is tried by Tests.kt.
        if (Kept.has(c, q)) assertEquals("tenuto", Kept.message(c, q)?.getString("text"))
        Kept.emptyOut(c)
        assertNull(Kept.message(c, q))
        assertNotNull(x)
    }

    @Test
    fun g_export_and_import() {
        enter()
        list()
        val i = settings("Esporta e importa")
        waitFor("trasferimenti") { c(i, "Esporta") && c(i, "Importa") && still(i) }
        capture(i, "89-trasferimenti")
    }
}
