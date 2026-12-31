package it.posta.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.widget.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.*
import org.robolectric.annotation.*

/**
 * Ready-made replies, answers awaited, the automatic one, summaries, the settings in a file, and replying without the
 * server.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
internal class AnswersTest : OnScreen() {
    private fun settings(t: String): SettingsScreen {
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        waitFor("impostazioni") { c(i, "Tema") }
        section(i, t)
        return i
    }

    private fun compose(i: Intent): Compose {
        val s = Robolectric.buildActivity(Compose::class.java, i).setup().get()
        waitFor("pronto") { lookFor(s, "Invia").first().isEnabled }
        return s
    }

    private fun textOf(s: Activity) = views(s.window.decorView).first { it is EditorView } as EditorView

    /** The page isn't run here: what it was asked last. */
    private fun asked(e: EditorView) =
        Shadows.shadowOf(views(e).first { it is WebView } as WebView).lastEvaluatedJavascript.orEmpty()

    private fun awaited() = Api.obj(c, "GET", "/api/awaited").getJSONArray("messages").subjects()

    private fun one(a: Activity, label: String) = lookFor(a, label).first { it is CompoundButton } as CompoundButton

    private fun write(a: Activity, label: String, t: String) =
        fields(a).last { it.contentDescription == label || it.hint?.toString() == label }.setText(t)

    @Test
    fun a_ready_made() {
        enter()
        list()
        for (x in Api.obj(c, "GET", "/api/replies").getJSONArray("own").subjects()) Api.text(
            c,
            "DELETE",
            "/api/replies/" + x.getString("id"),
        )
        val i = settings("Risposte")
        waitFor("risposte") { still(i) && c(i, "Quando sei via") }
        capture(i, "100-risposte")
        touch(i, "Nuova risposta pronta")
        write(i, "Nome, per esempio “Invio del preventivo”", "Conferma")
        write(i, "Testo della risposta", "Ciao {{destinatario}},\n\nconfermo.")
        capture(i, "101-nuova")
        written(i, "Salva")
        waitFor("salvata") { c(i, "Conferma") && !c(i, "Si compilano da soli") }
        capture(i, "102-elenco")
        val made = Api.obj(c, "GET", "/api/replies").getJSONArray("own").getJSONObject(0)
        assertEquals("Ciao {{destinatario}},\n\nconfermo.", PlainText.of(made.getString("html")))
        val s = compose(Intent().putExtra("mailto", "mailto:luca@example.com?subject=Prova&body=Ciao"))
        capture(s, "103-scrivere")
        touch(s, "Risposte pronte")
        waitFor("quali") { c(s, "Quale risposta?") }
        written(s, "Conferma")
        waitFor("nel testo") { "posta.insertReply(" in asked(textOf(s)) }
        asked(textOf(s)).let { assertTrue(it, "confermo" in it && "{{" !in it) }
    }

    @Test
    fun b_awaited() {
        enter()
        for (x in awaited()) Api.text(c, "DELETE", "/api/awaited/" + x.getString("id"))
        preference("undoSendSeconds", 0)
        preference("askTracking", false)
        val m = list()
        val x = m.get()
        val s = compose(Intent().putExtra("mailto", "mailto:luca@example.com?subject=Preventivo&body=Ciao"))
        touch(s, "Aspetto risposta")
        capture(s, "104-clessidra")
        written(s, "3 giorni")
        assertTrue(lookFor(s, "Aspetto risposta").first().isSelected)
        touch(s, "Invia")
        waitFor("spedito") { s.isFinishing }
        waitFor("in attesa") { awaited().size == 1 }
        x.folders()
        waitFor("contata") { Mail.awaited.size == 1 }
        touch(x, "Cartelle")
        waitFor("voce del menu") { c(x, "Aspetto risposta") }
        capture(x, "105-menu")
        touch(x, "Aspetto risposta")
        waitFor("elenco") { c(x, "Preventivo") && c(x, "Ti avviso") }
        capture(x, "106-attesa")
        written(x, "Aspetta ancora")
        written(x, "Due settimane")
        waitFor("più tardi") {
            instant(awaited()[0].getString("until")) > System.currentTimeMillis() + 13 * 86_400_000L
        }
        written(x, "Non aspettare più")
        waitFor("più nessuna") { c(x, "Non aspetti nessuna risposta") && awaited().isEmpty() }
        val y =
            Robolectric.buildActivity(MainActivity::class.java, Intent().putExtra("apri", "/?awaited=1")).setup().get()
        waitFor("da un avviso") { c(y, "I messaggi spediti con la clessidra") }
    }

    @Test
    fun c_away() {
        enter()
        val m = list()
        val i = settings("Risposte")
        waitFor("risposta automatica") { still(i) && c(i, "Rispondi in automatico") }
        one(i, "Rispondi in automatico").isChecked = true
        write(i, "Testo", "Torno il 7.")
        written(i, "Salva")
        waitFor("accesa") { c(i, "Oggi rispondono da sole") }
        capture(i, "107-via")
        Api.obj(c, "GET", "/api/away").getJSONObject("own").let {
            assertTrue(it.getBoolean("on"))
            assertEquals("Torno il 7.", it.getString("text"))
        }
        val x = m.get()
        x.folders()
        waitFor("si sa") { Mail.away }
        touch(x, "Cartelle")
        waitFor("nel menu") { c(x, "Risposta automatica") }
        one(i, "Rispondi in automatico").isChecked = false
        written(i, "Salva")
        waitFor("spenta") { !c(i, "Oggi rispondono da sole") }
    }

    /** Offered to everybody, but someone's assistant must be connected: without one the server says so. */
    @Test
    fun d_summary() {
        enter()
        Api.text(
            c,
            "POST",
            "/api/assistants",
            JSONObject()
                .put("name", "Prova")
                .put("scopes", org.json.JSONArray(listOf("mail:read", "mail:draft")))
                .put("password", "una-password-lunga"),
        )
        val x = list().get()
        val y = openUp(x, "Re: Cena")
        waitFor("lunga") { c(y, "Riassumi la conversazione") }
        capture(y, "108-lunga")
        touch(y, "Riassumi la conversazione")
        waitFor("richiesta") { c(y, "Apri Claude") }
        capture(y, "109-riassunto")
        assertEquals(Intent.ACTION_VIEW, Shadows.shadowOf(y).nextStartedActivity.action)
        val z = openUp(x, "Fattura di dicembre")
        assertFalse("corta", c(z, "Riassumi la conversazione"))
    }

    @Test
    fun e_settings_in_a_file() {
        enter()
        list()
        val i = settings("Esporta e importa")
        waitFor("impostazioni") { c(i, "Scarica le impostazioni") }
        val u = Uri.parse("content://prova/impostazioni")
        val files = Shadows.shadowOf(c.contentResolver)
        val o = java.io.ByteArrayOutputStream()
        files.registerOutputStream(u, o)
        fun chosen() {
            val r = Shadows.shadowOf(i).nextStartedActivityForResult
            Shadows.shadowOf(i).receiveResult(r.intent, Activity.RESULT_OK, Intent().setData(u))
        }
        touch(i, "Scarica le impostazioni")
        chosen()
        waitFor("scaricate") { o.size() > 0 && c(i, "Salvato") }
        assertTrue(JSONObject(o.toString("UTF-8")).length() > 1)
        files.registerInputStream(u, o.toByteArray().inputStream())
        touch(i, "Riprendi da un file")
        chosen()
        waitFor("domanda") { c(i, "Riprendere le impostazioni da questo file?") }
        capture(i, "110-riprendi")
        written(i, "Riprendi")
        waitFor("riprese") { c(i, "Riprese: preferenze") }
        capture(i, "111-riprese")
        files.registerInputStream(u, "ciao".byteInputStream())
        touch(i, "Riprendi da un file")
        chosen()
        waitFor("non va") { c(i, "Questo file non contiene le impostazioni di Posta") }
    }

    /** What is already open is quoted as it is: with the server gone, the answer is ready all the same. */
    @Test
    fun f_reply_without_asking() {
        enter()
        val y = openUp(list().get(), "Fattura")
        val address = Store.base(c)
        for (way in listOf("Rispondi", "Altro")) {
            touch(y, way)
            if (way == "Altro") written(y, "Inoltra")
            val i = Shadows.shadowOf(y).nextStartedActivity
            Store.of(c).edit().putString("indirizzo", "https://127.0.0.1:1").commit()
            try {
                val s = compose(i)
                assertTrue(way, views(s.window.decorView).any { it is Page && it.parent !is EditorView })
            } finally {
                Store.of(c).edit().putString("indirizzo", address).commit()
            }
        }
    }
}
