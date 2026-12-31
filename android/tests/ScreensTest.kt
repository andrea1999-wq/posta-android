package it.posta.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.*

/** The real screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
internal class ScreensTest : OnScreen() {
    @Test
    fun a_link_up_and_enter() {
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        (views(i.window.decorView).first { it is EditText && it.isSeen() } as EditText).setText(base)
        touch(i, "Collega")
        waitFor("impronta") { c(i, "Riconosci questo server?") }
        capture(i, "1-certificato")
        touch(i, "È il mio server, collega")
        waitFor("collegato") { i.isFinishing }
        assertEquals(base, Store.base(c))
        assertNotNull(Store.keyName(c))
        Store.of(c).edit().putBoolean("avvisi", false).commit()
        val m =
            Robolectric.buildActivity(MainActivity::class.java, Shadows.shadowOf(i).nextStartedActivity).setup().get()
        // When the ways of signing in arrive the card is redrawn: the fields must be taken afterwards.
        waitFor("modi") { c(m, "Crea un utente") }
        val (label, word) =
            views(m.window.decorView).filter { it is EditText && it.isSeen() }.map { it as EditText }.toList()
        capture(m, "2-accesso")
        label.setText("anna")
        word.setText("sbagliata")
        touch(m, "Entra")
        waitFor("errore") { lookFor(m, "Entra").first().isEnabled }
        assertNull(Store.signIn(c))
        word.setText("una-password-lunga")
        touch(m, "Entra")
        waitFor("elenco") { c(m, "Fattura di dicembre") }
        assertTrue(Store.signIn(c)!!.startsWith("__Host-posta="))
    }

    @Test
    fun b_list() {
        enter()
        val x = list().get()
        waitFor("fermo") { views(x.window.decorView).none { it is ProgressBar && it.isSeen() } }
        capture(x, "3-elenco")
        val l = views(x.window.decorView).first { it is ListView } as ListView
        fun r() = l.getItemAtPosition(mailRow(x, "Cena di sabato")) as Row
        // The replies in Sent may arrive a moment later.
        waitFor("conversazione") { r().thread.size == 3 }
        val r = r()
        assertEquals(3, r.thread.size)
        assertEquals(2, r.members.size)
        // The later pages arrive while scrolling.
        waitFor("tutte le pagine") {
            l.setSelection(l.adapter.count - 1)
            capture(x, "3b-fondo")
            Mail.cursor == null
        }
        assertEquals(78, Mail.messages.size)
        touch(x, "Cartelle")
        thread.idleFor(java.time.Duration.ofSeconds(1))
        capture(x, "4-cartelle")
        assertTrue(c(x, "Viaggi"))
        assertTrue(c(x, "Spam"))
        touch(x, "Bozze")
        waitFor("bozze") { c(x, "Idee per il regalo") }
    }

    @Test
    fun c_reading() {
        enter()
        val x = list().get()
        val y = openUp(x, "Cena di sabato")
        capture(y, "5-lettura")
        // On a light theme too the message can be seen on dark, and back.
        fun data() =
            Shadows.shadowOf(views(y.window.decorView).last { it is WebView } as WebView).lastLoadDataWithBaseURL.data
        assertFalse("color-scheme:dark" in data() || "#1a1b1f" in data())
        touch(y, "Messaggio su sfondo scuro")
        assertTrue(c(y, "Messaggio su sfondo bianco"))
        assertTrue("scuro", "background:#1a1b1f" in data())
        touch(y, "Messaggio su sfondo bianco")
        assertFalse("chiaro", "background:#1a1b1f" in data())
        assertTrue("colonne strette", "th,td{overflow-wrap:break-word}" in data())
        // Names open the addresses, sender's and recipients', and close them again.
        fun whole() =
            views(y.window.decorView).any {
                it is TextView && it.isSeen() && Regex("<[^<> ]+@[^<> ]+>").containsMatchIn(it.text)
            }
        for (label in
            listOf(
                "a io",
                lookFor(y, "a io").last().let { ((it.parent as ViewGroup).getChildAt(0) as TextView).text.toString() },
            )) {
            fun press() {
                written(y, label)
            }
            assertFalse(whole())
            press()
            assertTrue("indirizzi da $label", whole())
            capture(y, "5b-indirizzi")
            press()
            assertFalse(whole())
        }
        val w = views(y.window.decorView).first { it is WebView } as WebView
        assertFalse(w.settings.javaScriptEnabled)
        assertTrue(w.settings.blockNetworkLoads)
        assertFalse(w.settings.allowFileAccess)
        assertTrue("alle 20" in Shadows.shadowOf(w).lastLoadDataWithBaseURL.data)
        assertTrue(Mail.messages.filter { "Cena" in it.subjectLine }.all { it.read })
        assertTrue(c(openUp(x, "Fattura"), "Fattura 2026-12.pdf"))
    }

    @Test
    fun d_pictures() {
        enter()
        preference("alwaysShowImages", false)
        val x = list().get()
        val y = openUp(x, "Offerte")
        capture(y, "6-immagini")
        fun html() =
            Shadows.shadowOf(views(y.window.decorView).first { it is WebView } as WebView).lastLoadDataWithBaseURL.data
        assertTrue(c(y, "Contenuti esterni bloccati (1)"))
        touch(y, "Pixel di tracciamento")
        thread.idleFor(java.time.Duration.ofSeconds(1))
        capture(y, "6c-pixel")
        assertTrue(c(y, "Pixel di tracciamento bloccato (Amazon)"))
        assertTrue(c(y, "Sempre a news@negozio.example.com"))
        @Suppress("DEPRECATION") y.onBackPressed()
        thread.idle()
        assertFalse("data:image/png" in html())
        touch(y, "Sempre, da tutti")
        waitFor("immagini") { !c(y, "Contenuti esterni") && views(y.window.decorView).any { it is WebView } }
        assertTrue(Mail.fetched.values.any { it.optBoolean("remoteContentLoaded") })
        assertFalse("awstrack" in html())
        capture(y, "6b-sempre")
        assertTrue(Api.obj(c, "GET", "/api/me").getJSONObject("preferences").getBoolean("alwaysShowImages"))
        // In spam they stay blocked even so.
        val s =
            Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Spam")
                .getJSONArray("messages")
                .getJSONObject(0)
        val z =
            Robolectric.buildActivity(Reading::class.java, Intent().putExtra("rif", MailRef(s).json().toString()))
                .setup()
                .get()
        waitFor("spam") { c(z, "Contenuti esterni bloccati (1)") }
        assertFalse(c(z, "Sempre, da tutti"))
    }

    @Test
    fun e_actions() {
        enter()
        val ctrl = list()
        val x = ctrl.get()
        val r =
            (views(x.window.decorView).first { it is ListView } as ListView).getItemAtPosition(
                mailRow(x, "Messaggio vecchio 3")
            ) as Row
        Actions.archive(x, r)
        x.repaint()
        assertTrue(Mail.messages.none { it.mailRef == r.head.mailRef })
        waitFor("archiviato") { Actions.inRunning == 0 && c(x, "Archiviato") }
        capture(x, "7-annulla")
        touch(x, "Annulla")
        waitFor("tornato") { Mail.messages.any { it.subjectLine == r.head.subjectLine } }
        // If the server refuses, the message goes back to its place.
        val pretend =
            Row(
                r.head.copy(mailRef = r.head.mailRef.copy(validity = "1")),
                r.thread,
                listOf(r.head.copy(mailRef = r.head.mailRef.copy(validity = "1"))),
            )
        Mail.messages = Mail.messages + pretend.head
        Actions.discard(x, pretend)
        assertTrue(Mail.messages.none { it.mailRef.validity == "1" })
        waitFor("rifiutato") { Actions.inRunning == 0 }
    }

    @Test
    fun f_writing() {
        enter()
        preference("undoSendSeconds", 0)
        preference("askTracking", true)
        val x = list().get()
        val own = signature("Anna")
        val y = openUp(x, "Fattura")
        touch(y, "Rispondi")
        val s = Robolectric.buildActivity(Compose::class.java, Shadows.shadowOf(y).nextStartedActivity).setup().get()
        waitFor("pronto") { lookFor(s, "Invia").first().isEnabled }
        val fields = fields(s)
        val e = views(s.window.decorView).first { it is EditorView } as EditorView
        assertTrue("studio@example.com" in fields[0].text)
        assertEquals("Re: Fattura di dicembre", fields[1].text.toString())
        assertTrue(e.html, e.html.endsWith("<div class=\"posta-firma\"><div>-- </div><div>Anna</div></div>"))
        e.onMessage("html", "<p>Grazie &lt;mille&gt; &amp; a presto</p>" + e.html)
        capture(s, "8-risposta")
        touch(s, "Invia")
        thread.idleFor(java.time.Duration.ofSeconds(1))
        capture(s, "8c-tracciamento")
        assertTrue(c(s, "Vuoi sapere se viene aperto?"))
        assertFalse(s.isFinishing)
        touch(s, "Sì, con un avviso")
        waitFor("spedito") { s.isFinishing }
        waitFor("in Inviati") {
            Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Sent&fresh=1")
                .getJSONArray("messages")
                .getJSONObject(0)
                .getString("subject") == "Re: Fattura di dicembre"
        }
        val m =
            MailRef(
                Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Sent")
                    .getJSONArray("messages")
                    .getJSONObject(0)
            )
        val d = Api.obj(c, "GET", "/api/message?" + m.asked)
        assertTrue(
            d.getString("html"),
            "Grazie &lt;mille&gt; &amp; a presto" in d.getString("html") &&
                "in allegato la fattura" in d.getString("html") &&
                "posta-avviso" in d.getString("html") &&
                "Anna" in d.getString("html"),
        )
        assertTrue(d.has("reads"))
        Api.text(c, "DELETE", "/api/signatures/$own")
        Signatures.put(own, null)
        preference("askTracking", false)
    }

    @Test
    fun g_draft_and_saving() {
        enter()
        val b = list().get()
        val id = Mail.mailboxes[0].id
        val j = Api.obj(c, "GET", "/api/messages?accountId=$id&folder=Drafts").getJSONArray("messages").getJSONObject(0)
        val k =
            Robolectric.buildActivity(Compose::class.java, Intent().putExtra("bozza", MailRef(j).json().toString()))
                .setup()
        val s = k.get()
        waitFor("bozza") { lookFor(s, "Invia").first().isEnabled }
        val t = views(s.window.decorView).first { it is EditorView } as EditorView
        assertTrue(t.html, "<b>pensavo</b> a un libro." in t.html)
        t.onMessage("html", t.html + "<p>Che dici?</p>")
        k.pause().stop()
        waitFor("salvato da solo") { Api.listing(c, "/api/autosaves").isNotEmpty() }
        val a = Api.obj(c, "GET", "/api/autosaves/" + Api.listing(c, "/api/autosaves")[0].getString("id"))
        assertTrue(a.getString("html"), "<b>pensavo</b>" in a.getString("html") && "Che dici?" in a.getString("html"))
        k.restart().start().resume()
        @Suppress("DEPRECATION") s.onBackPressed()
        thread.idle()
        capture(s, "8b-chiudi")
        assertTrue(c(s, "Salvare la bozza?"))
        written(s, "Salva bozza")
        waitFor("bozza salvata") { s.isFinishing }
        waitFor("salvataggio tolto") { Api.listing(c, "/api/autosaves").isEmpty() }
        assertNotNull(b)
    }

    @Test
    fun h_settings_and_dark_theme() {
        enter()
        list()
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        waitFor("preferenze") { c(i, "Tema") }
        capture(i, "9-impostazioni")
        section(i, "Lettura")
        waitFor("lettura") { c(i, "Mostra sempre le immagini") }
        val s = lookFor(i, "Mostra sempre le immagini").first { it is CompoundButton } as CompoundButton
        val before = s.isChecked
        s.isChecked = !before
        waitFor("cambiata") {
            Api.obj(c, "GET", "/api/me").getJSONObject("preferences").getBoolean("alwaysShowImages") == !before
        }
        preference("theme", "dark")
        Mail.forgetIt(c)
        Store.of(c).edit().putString("tema", "dark").commit()
        val x = list().get()
        assertTrue(x.v.col.dark)
        capture(x, "10-scuro")
        capture(openUp(x, "Offerte"), "11-lettura-scura")
        preference("theme", "system")
    }

    /** An action still under way must not make a list just opened look empty. */
    @Test
    fun k_action_in_travel() {
        enter()
        inRunning(1)
        val x = list().get()
        assertFalse(c(x, "Qui non c’è niente"))
        inRunning(0)
    }

    @Test
    fun i_sign_in_expired() {
        enter()
        val x = list().get()
        Store.signIn(c, "__Host-posta=finto")
        Screen.news()
        waitFor("fuori") { Store.signIn(c) == null && Mail.messages.isEmpty() }
    }

    @Implements(android.hardware.biometrics.BiometricPrompt::class)
    class Fake {
        companion object {
            var who: android.hardware.biometrics.BiometricPrompt.AuthenticationCallback? = null
            var repeats = 0
        }

        @Implementation
        fun authenticate(
            s: android.os.CancellationSignal,
            e: java.util.concurrent.Executor,
            x: android.hardware.biometrics.BiometricPrompt.AuthenticationCallback,
        ) {
            who = x
            repeats++
        }
    }

    private fun passes(s: Long) = ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(s))

    private fun yes() {
        Fake.who!!.onAuthenticationSucceeded(null)
        thread.idle()
    }

    private fun no() {
        Fake.who!!.onAuthenticationError(10, "no")
        thread.idle()
    }

    private fun covered(a: Activity, inner: String): Boolean {
        val up = c(a, "Posta è bloccata")
        assertEquals("contenuto visibile solo se scoperto", !up, c(a, inner))
        return up
    }

    private fun withLock(lit: Boolean = true) {
        for ((k, v) in
            listOf(
                "isOpen" to false,
                "outbox" to 0L,
                "refusal" to -60_000L,
                "inRunning" to null,
                "askedFor" to 0L,
            )) Lock::class.java.getDeclaredField(k).run {
            isAccessible = true
            set(null, v)
        }
        Fake.repeats = 0
        Fake.who = null
        Shadows.shadowOf(c.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        Store.of(c)
            .edit()
            .putString("indirizzo", "https://posta.example.com")
            .putString("accesso", "")
            .putBoolean("avvisi", false)
            .putBoolean("blocco", lit)
            .commit()
        passes(120)
    }

    @Test
    @Config(shadows = [Fake::class], sdk = [29, 30, 33, 35])
    fun l_lock() {
        withLock()
        val k = Robolectric.buildActivity(MainActivity::class.java).setup()
        val x = k.get()
        assertTrue(covered(x, "Entra"))
        assertEquals(1, Fake.repeats)
        // A system screen in between doesn't repeat the request.
        k.pause().resume()
        assertEquals(1, Fake.repeats)
        yes()
        assertFalse(covered(x, "Entra"))
        k.pause().stop()
        passes(30)
        k.restart().start().resume()
        assertFalse(covered(x, "Entra"))
        assertEquals(1, Fake.repeats)
        k.pause().stop()
        passes(61)
        k.restart().start().resume()
        assertTrue(covered(x, "Entra"))
        assertEquals(2, Fake.repeats)
        // A refusal neither opens nor insists; a replaced request is no longer valid.
        no()
        assertTrue(covered(x, "Entra"))
        k.pause().stop()
        k.restart().start().resume()
        assertEquals(2, Fake.repeats)
        touch(x, "Sblocca")
        assertEquals(3, Fake.repeats)
        val old = Fake.who!!
        touch(x, "Sblocca")
        old.onAuthenticationSucceeded(null)
        assertTrue(covered(x, "Entra"))
        yes()
        assertFalse(covered(x, "Entra"))
    }

    /** "Back" floats: the subject starts below it and scrolls away with the mail, the button stays. */
    @Test
    fun d_back_floats() {
        enter()
        val y = openUp(list().get(), "Fattura di dicembre")
        val all = views(y.window.decorView).toList()
        fun top(x: View) = IntArray(2).also { x.getLocationInWindow(it) }[1]
        val button = all.first { it.contentDescription == "Indietro" && it.isSeen() }
        val title = all.first { it is TextView && it.text.contains("Fattura di dicembre") && it.isSeen() }
        val scroll = generateSequence(title.parent) { it.parent }.first { it is android.widget.ScrollView } as View
        assertTrue(top(title) + title.paddingTop >= top(button) + button.height)
        assertFalse(generateSequence(button.parent) { it.parent }.any { it === scroll })
        val before = top(button)
        val was = top(title)
        scroll.scrollY = 40
        assertEquals(before, top(button))
        if (scroll.scrollY > 0) assertTrue(top(title) < was)
        capture(y, "4-indietro")
    }

    @Test
    @Config(shadows = [Fake::class])
    fun m_notice_is_covered() {
        withLock()
        Store.signIn(c, "__Host-posta=finto")
        val k = Robolectric.buildActivity(MainActivity::class.java).setup()
        val x = k.get()
        k.pause()
        k.newIntent(Intent(c, MainActivity::class.java).putExtra("apri", "/?open=a.1.2"))
        k.resume()
        assertTrue(c(x, "Posta è bloccata"))
        assertFalse(c(x, "Posta in arrivo"))
        val y = Robolectric.buildActivity(Reading::class.java, Shadows.shadowOf(x).nextStartedActivity).setup().get()
        assertTrue(covered(y, "Archivia"))
    }

    @Test
    @Config(shadows = [Fake::class])
    fun n_without_lock_display() {
        withLock(false)
        assertFalse(covered(Robolectric.buildActivity(MainActivity::class.java).setup().get(), "Entra"))
        Store.of(c).edit().putBoolean("blocco", true).commit()
        Shadows.shadowOf(c.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(false)
        assertFalse(covered(Robolectric.buildActivity(MainActivity::class.java).setup().get(), "Entra"))
        assertEquals(0, Fake.repeats)
    }

    @Test
    @Config(shadows = [Fake::class], sdk = [29, 35])
    fun o_settings_protected() {
        val label = "Chiedi impronta o volto per aprire Posta"
        withLock()
        Store.signIn(c, "__Host-posta=finto")
        Mail.me = JSONObject().put("hasPassword", true).put("preferences", JSONObject())
        val x =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.SECURITY))
                .setup()
                .get()
        assertTrue(covered(x, label))
        no()
        assertTrue(covered(x, label))
        touch(x, "Sblocca")
        yes()
        assertFalse(covered(x, label))
        // The switch changes only after the check, in both directions.
        fun takeOff() = lookFor(x, label).first { it is CompoundButton } as CompoundButton
        takeOff().performClick()
        assertTrue(Store.lock(c))
        no()
        assertTrue(Store.lock(c))
        assertTrue(takeOff().isChecked)
        takeOff().performClick()
        yes()
        assertFalse(Store.lock(c))
        assertFalse(takeOff().isChecked)
        takeOff().performClick()
        no()
        assertFalse(Store.lock(c))
        takeOff().performClick()
        yes()
        assertTrue(Store.lock(c))
        if (android.os.Build.VERSION.SDK_INT < 33)
            assertTrue(x.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0)
    }

    @Test
    fun q_tab_settings() {
        enter()
        list()
        preference("alwaysShowImages", false)
        Mail.forgetIt(c)
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        waitFor("aspetto") { c(i, "Dimensione del testo") }
        section(i, "Elenco")
        assertTrue(c(i, "Foto dei mittenti") && c(i, "Scorri a destra") && !c(i, "AMOLED"))
        capture(i, "20-elenco")
        section(i, "Scrittura")
        assertTrue(c(i, "Dopo “Invia” aspetta"))
        capture(i, "20-scrittura")
        section(i, "Filtri")
        assertTrue(c(i, "Posta smart"))
        capture(i, "20-filtri")
        section(i, "Lettura")
        waitFor("domini") { c(i, "Nessuno: le immagini restano bloccate") }
        capture(i, "20-lettura")
        val d = views(i.window.decorView).first { it.contentDescription == "Dominio da ammettere" } as EditText
        d.setText("Negozio.example.com")
        written(i, "Aggiungi")
        waitFor("aggiunto") { c(i, "Togli negozio.example.com") }
        assertEquals("negozio.example.com", Api.listing(c, "/api/image-domains")[0].getString("domain"))
        touch(i, "Togli negozio.example.com")
        waitFor("tolto") { c(i, "Nessuno: le immagini") }
        section(i, "Notifiche")
        capture(i, "21-notifiche")
        section(i, "Sicurezza")
        waitFor("sicurezza") { still(i) && c(i, "questo") && c(i, "Attività recente") }
        assertTrue(c(i, "Non attiva: chi scopre"))
        capture(i, "22-sicurezza")
        touch(i, "Attiva")
        thread.idle()
        fields(i).first { it.contentDescription == "La tua password" }.setText("una-password-lunga")
        touch(i, "Continua")
        waitFor("qr") { c(i, "Oppure copia lì questo codice:") }
        capture(i, "23-due-passaggi")
        touch(i, "Annulla")
        section(i, "Assistenti")
        waitFor("assistenti") { c(i, "Collega un assistente") }
        touch(i, "Collega un assistente")
        capture(i, "24-assistente")
        fields(i).first { it.contentDescription == "La tua password di Posta" }.setText("una-password-lunga")
        touch(i, "Crea la chiave")
        waitFor("chiave") { c(i, "Fatto. Copia la chiave adesso") }
        capture(i, "25-chiave")
        touch(i, "L'ho copiata")
        waitFor("in elenco") { c(i, "Claude") && c(i, "Preparare bozze") }
    }

    @Test
    fun r_calendar() {
        enter()
        val x = list().get()
        touch(x, "Cartelle")
        touch(x, "Calendario")
        waitFor("eventi") { c(x, "Ferie di Natale") }
        capture(x, "30-calendario")
        val monthOf =
            views(x.window.decorView).filterIsInstance<TextView>().first { Regex("\\p{L}+ 20\\d\\d").matches(it.text) }
        assertEquals("mese tagliato", 0, monthOf.layout.getEllipsisCount(0))
        touch(x, "Nuovo evento")
        thread.idle()
        capture(x, "31-evento")
        touch(x, "Salva")
        assertTrue(Shadows.shadowOf(x).let { c(x, "Dai un titolo") })
        fields(x)[0].setText("Dentista")
        touch(x, "Salva")
        waitFor("creato") { fields(x).isEmpty() && c(x, "Dentista") }
        touch(x, "Settimana")
        waitFor("settimana") { still(x) }
        capture(x, "32-settimana")
        touch(x, "Elenco")
        waitFor("elenco") { c(x, "Dentista") }
        capture(x, "33-elenco")
        touch(x, "Dentista")
        thread.idle()
        capture(x, "34-dettaglio")
        touch(x, "Elimina")
        thread.idle()
        written(x, "Elimina")
        waitFor("tolto") { !c(x, "Dentista") }
        touch(x, "Mese")
        touch(x, "Gestisci i calendari")
        waitFor("fonti") { c(x, "Feste") && c(x, "Ufficio") }
        capture(x, "35-calendari")
    }

    @Test
    fun s_outbox() {
        enter()
        list()
        preference("signature", "")
        val w =
            Robolectric.buildActivity(
                    Compose::class.java,
                    Intent().putExtra("mailto", "mailto:luca@example.com?subject=Per%20domani&body=Ciao"),
                )
                .setup()
                .get()
        waitFor("pronto") { lookFor(w, "Invia").first().isEnabled }
        touch(w, "Programma l'invio")
        capture(w, "43-programma")
        touch(w, "Domani mattina")
        thread.idle()
        waitFor("programmato") { w.isFinishing }
        assertEquals("Per domani", Api.listing(c, "/api/outbox").single().getString("subject"))
        Mail.forgetIt(c)
        val x = list().get()
        waitFor("in uscita") { Mail.outbox.isNotEmpty() }
        touch(x, "Cartelle")
        capture(x, "40-cartelle")
        touch(x, "Posta in uscita")
        waitFor("foglio") { c(x, "Per domani") }
        capture(x, "41-uscita")
        touch(x, "Ferma e modifica")
        // Asking for the permission to notify is an activity too, and may come first.
        var i: Intent? = null
        waitFor("scrittura") {
            i = Shadows.shadowOf(x).nextStartedActivity ?: i
            i?.component?.className == Compose::class.java.name
        }
        val s = Robolectric.buildActivity(Compose::class.java, i).setup().get()
        waitFor("bozza") { lookFor(s, "Invia").first().isEnabled }
        assertTrue(
            "${s.intent.extras} ${fields(s).map { it.text }}",
            fields(s).any { it.text.toString() == "Per domani" },
        )
        assertTrue(Api.listing(c, "/api/outbox").isEmpty())
        capture(s, "42-scrivi")
    }

    @Test
    fun t_subscriptions_and_virus() {
        enter()
        val x = list().get()
        touch(x, "Cartelle")
        touch(x, "Iscrizioni")
        waitFor("newsletter") { c(x, "Negozio") && c(x, "Disiscriviti") && still(x) }
        capture(x, "50-iscrizioni")
        val y = openUp(list().get(), "Offerte")
        val titles = listOf("Non ho trovato niente di sospetto", "Fai attenzione", "Questo messaggio è pericoloso")
        // The check starts by itself and colours the shield; orange or red also open the outcome, which a tap opens and
        // closes.
        fun shield() =
            views(y.window.decorView).firstOrNull { it is ImageButton && it.contentDescription?.toString() in titles }
        waitFor("controllo da solo", 100) { shield() != null }
        capture(y, "51-virus")
        val heading = shield()!!.contentDescription.toString()
        fun isOpen() = views(y.window.decorView).any { it is TextView && it.isSeen() && it.text.toString() == heading }
        assertEquals("aperto da solo se arancione o rosso", heading != titles[0], isOpen())
        val before = isOpen()
        shield()!!.performClick()
        thread.idle()
        assertEquals(!before, isOpen())
        capture(y, "52-esito")
        assertFalse(c(y, "Controllo non riuscito"))
    }

    /** A link that shows one site and leads to another: a warning. The user says it's wrong, then takes it back. */
    @Test
    fun u_wrong_warning() {
        enter()
        val y = openUp(list().get(), "Messaggio vecchio 7")
        fun shield(title: String) =
            views(y.window.decorView).any { it is ImageButton && it.contentDescription?.toString() == title }
        waitFor("avviso", 100) { shield("Fai attenzione") && c(y, "Avviso sbagliato") }
        capture(y, "56-avviso")
        written(y, "Avviso sbagliato")
        waitFor("segnalato") { shield("Non ho trovato niente di sospetto") && c(y, "Ritira la segnalazione") }
        capture(y, "57-segnalato")
        written(y, "Ritira la segnalazione")
        waitFor("ritirato") { shield("Fai attenzione") && c(y, "Avviso sbagliato") }
    }

    @Test
    fun p_first_startup() {
        Store.of(c).edit().clear().commit()
        val x = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertTrue(x.isFinishing)
        assertEquals(SettingsScreen::class.java.name, Shadows.shadowOf(x).nextStartedActivity.component!!.className)
    }
}
