package it.posta.app

import android.app.Activity
import android.content.Intent
import android.view.View
import android.widget.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.*

/**
 * The real screens, second part: what is done with the mail, the sign-ins and the people. It runs after ScreensTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
internal class MailScreensTest : OnScreen() {
    @Test
    fun w_invoice_and_all_the_attachments() {
        enter()
        val y = openUp(list().get(), "Documenti: 12/2026")
        assertTrue(c(y, "Scarica tutti (2)"))
        capture(y, "53-allegati")
        touch(y, "IT01234567890_00001.xml")
        waitFor("fattura") { c(y, "Chi vende") && still(y) }
        assertTrue(c(y, "Totali"))
        capture(y, "54-fattura")
        touch(y, "Chiudi")
        thread.idle()
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        waitFor("preferenze") { c(i, "Tema") }
        section(i, "Lettura")
        waitFor("scelte") { c(i, "Salva gli allegati in") }
        fun lit(t: String) = (lookFor(i, t).first { it is CompoundButton } as CompoundButton).isChecked
        assertTrue(lit("PDF"))
        for (t in listOf("Word, Excel", "Programmi e app", "Archivi (")) assertFalse(t, lit(t))
        capture(i, "55-scaricati")
        touch(i, "Download")
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, Shadows.shadowOf(i).nextStartedActivity.action)
    }

    @Test
    fun w_pixel_in_the_app() {
        enter()
        list()
        fun openHotel(): Reading {
            Mail.fetched.clear()
            val r =
                MailRef(
                    Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Viaggi")
                        .getJSONArray("messages")
                        .getJSONObject(0)
                )
            return Robolectric.buildActivity(Reading::class.java, Intent().putExtra("rif", r.json().toString()))
                .setup()
                .get()
                .also { y -> waitFor("letto") { c(y, "La tua prenotazione") && still(y) } }
        }
        preference("alwaysShowImages", false)
        fun info(y: Reading) {
            touch(y, "Pixel di tracciamento")
            thread.idle()
        }
        val z = openHotel()
        info(z)
        assertTrue(c(z, "Pixel di tracciamento bloccato"))
        touch(z, "Sempre a hotel@example.com")
        waitFor("permesso") {
            still(z) &&
                Mail.fetched.values.any { it.optJSONObject("trackers")?.str("allowedBy") == "hotel@example.com" }
        }
        info(z)
        touch(z, "Blocca di nuovo hotel@example.com")
        waitFor("di nuovo fermo") {
            still(z) && Mail.fetched.values.any { it.optJSONObject("trackers")?.optBoolean("blocked") == true }
        }
        // What isn't recognised beforehand is found out after downloading it: and it is said.
        preference("alwaysShowImages", true)
        val y = openHotel()
        info(y)
        assertTrue(c(y, "Un pixel di tracciamento è passato"))
        assertTrue(c(y, "Pixel di tracciamento bloccato"))
        capture(y, "70-pixel")
        preference("alwaysShowImages", false)
    }

    @Test
    fun x_sign_in_from_the_browser() {
        enter()
        val own = Store.signIn(c)
        val m = Robolectric.buildActivity(MainActivity::class.java).create().get()
        FromTheBrowser.go(m)
        fun codeOf(): String {
            val u =
                generateSequence { Shadows.shadowOf(m).nextStartedActivity }
                    .first { "?app=" in it.dataString.orEmpty() }
                    .dataString!!
            Store.signIn(c, own)
            return Api.obj(c, "POST", "/auth/app/code", JSONObject().put("challenge", u.substringAfter("?app=")))
                .getString("code")
        }
        fun comeBack(k: String) =
            Robolectric.buildActivity(
                    MainActivity::class.java,
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("it.posta.app:/accesso?code=$k")),
                )
                .setup()
                .get()
        val k = codeOf()
        Store.signIn(c, "")
        val x = comeBack(k)
        waitFor("entrata") { c(x, "Fattura di dicembre") }
        assertNotEquals(own, Store.signIn(c))
        // A code that arrives without having been asked for from here does nothing.
        val moreOf = JSONObject().put("challenge", FromTheBrowser.fingerprint("altro"))
        val z = Api.obj(c, "POST", "/auth/app/code", moreOf).getString("code")
        Store.signIn(c, "")
        Mail.forgetIt(c)
        val q = comeBack(z)
        thread.idle()
        Thread.sleep(500)
        thread.idle()
        assertNull(Store.signIn(c))
        assertTrue(c(q, "Entra"))
    }

    /**
     * Signing in with Google: in a tab that forgets the account where a browser has one, otherwise as usual and saying
     * so.
     */
    @Test
    fun xa_private_window() {
        enter()
        val x = list().get()
        val started = Shadows.shadowOf(x)
        while (started.nextStartedActivity != null) {}
        PrivateWindow.open(x, "https://example.com/a")
        thread.idle()
        assertFalse(started.nextStartedActivity.hasExtra(PrivateWindow.FORGETS))
        assertTrue(c(x, "Qui non si può aprire una finestra privata"))
        val pm = Shadows.shadowOf(c.packageManager)
        val n = android.content.ComponentName("org.example.browser", "org.example.browser.Tabs")
        pm.addServiceIfNotPresent(n)
        pm.addIntentFilterForService(
            n,
            android.content.IntentFilter("android.support.customtabs.action.CustomTabsService").apply {
                addCategory("androidx.browser.customtabs.category.EphemeralBrowsing")
            },
        )
        PrivateWindow.open(x, "https://example.com/b")
        val i = started.nextStartedActivity
        assertEquals("org.example.browser", i.`package`)
        assertEquals("https://example.com/b", i.dataString)
        assertTrue(i.getBooleanExtra(PrivateWindow.FORGETS, false) && i.hasExtra(PrivateWindow.SESSION))
    }

    @Test
    fun v_mailboxes() {
        enter()
        val x = list().get()
        touch(x, "Cartelle")
        Mailboxes(x) {}
        thread.idle()
        waitFor("caselle") { c(x, "Casa") }
        capture(x, "60-caselle")
        touch(x, "Aggiungi casella")
        thread.idle()
        capture(x, "61-nuova")
        assertTrue(c(x, "Outlook e Hotmail"))
        whole(x, "Gmail")
    }

    @Test
    fun y_spam() {
        enter()
        val x = list().get()
        fun which() = Mail.messages.first { it.subjectLine == "Messaggio vecchio 6" }
        assertTrue(which().seemsSpam)
        assertEquals(1, Mail.messages.count { it.seemsSpam })
        val l = views(x.window.decorView).first { it is ListView } as ListView
        l.setSelection(mailRow(x, "Messaggio vecchio 6"))
        capture(x, "80-elenco-spam")
        assertTrue(c(x, "Sembra spam"))
        val y = openUp(x, "Messaggio vecchio 6")
        waitFor("avviso", 5) { c(y, "Sembra spam.") }
        assertTrue(c(y, "È spam"))
        capture(y, "81-sembra-spam")
        // Without the folder list the button is there all the same.
        val notes = Mail.mailboxes[0].folders
        Mail.mailboxes[0].folders = null
        assertTrue(c(openUp(x, "Messaggio vecchio 6"), "È spam"))
        Mail.mailboxes[0].folders = notes
        touch(y, "Non è spam")
        waitFor("tolto") { still(y) && !c(y, "Sembra spam.") && c(y, "Testo di prova") }
        val i =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.FILTERS))
                .setup()
                .get()
        waitFor("impostazioni") { c(i, "Messaggi imparati: 0 di spam") }
        capture(i, "82-impostazioni-spam")
        touch(i, "Impara dalla posta che ho già")
        waitFor("imparato", 40) { c(i, "Messaggi imparati: 1 di spam") }
    }

    /** Starred: the mark, the number in sight, the unified list, a rule and its removal. */
    @Test
    fun za_starred() {
        enter()
        val x = list().get()
        fun that() = Mail.messages.first { it.subjectLine == "Fattura di dicembre" }
        val r = Row(that(), listOf(that()), listOf(that()))
        if (!r.star) Actions.star(x, r, true)
        waitFor("contrassegnata") { Actions.inRunning == 0 && that().star }
        touch(x, "Cartelle")
        written(x, "Contrassegnate")
        waitFor("contrassegnate") {
            Mail.place.folder == Where.STARS &&
                Mail.messages.any { it.subjectLine == "Fattura di dicembre" } &&
                still(x)
        }
        assertTrue(Mail.messages.all { it.star })
        capture(x, "95-contrassegnate")
        touch(x, "Contrassegna da sola le mail con certe parole")
        val i =
            Robolectric.buildActivity(SettingsScreen::class.java, Shadows.shadowOf(x).nextStartedActivity).setup().get()
        waitFor("regole") { c(i, "Salva la regola") }
        fields(i).first { it.hint?.toString() == "Parola o frase" }.setText("preventivo")
        touch(i, "Salva la regola")
        waitFor("regola") { Api.listing(c, "/api/star-rules").size == 1 && c(i, "Togli questa regola") }
        capture(i, "96-regole")
        touch(i, "Togli questa regola")
        thread.idle()
        waitFor("tolta") { Api.listing(c, "/api/star-rules").isEmpty() }
        Actions.star(x, Row(r.head.copy(star = true), r.thread, r.members), false)
        waitFor("tolto") { Actions.inRunning == 0 }
    }

    /** Reading everything asks twice, and only the second yes does it. */
    @Test
    fun zb_everything_read() {
        enter()
        val before = list().get()
        // The button is there only with something to read, and the tests before this one may have read everything.
        Mail.messages.first().let { m -> Actions.read(before, Row(m, listOf(m), listOf(m)), false) }
        waitFor("da leggere") { Actions.inRunning == 0 && Mail.messages.any { !it.read } }
        val x = list().get()
        waitFor("tasto") { c(x, "Segna tutto come letto") }
        touch(x, "Segna tutto come letto")
        assertTrue(c(x, "Segnare tutto come letto?"))
        written(x, "Segna letti")
        waitFor("seconda domanda") { c(x, "Confermi di nuovo?") }
        capture(x, "97-conferma")
        written(x, "Annulla")
        thread.idle()
        assertFalse(c(x, "Confermi di nuovo?"))
        assertTrue(Mail.messages.any { !it.read })
        // The title opens the ways of seeing the list.
        touch(x, "Posta in arrivo")
        waitFor("viste") { c(x, "Elenco semplice") && c(x, "Da leggere") }
        assertTrue(c(x, "Posta smart"))
        capture(x, "98-viste")
    }

    /** Results are never split into groups: Smart mail isn't offered there. */
    @Test
    fun zh_no_smart_mail_while_searching() {
        enter()
        val x = list().get()
        x.passes(Where(search = "prova"))
        x.views()
        waitFor("viste") { c(x, "Elenco semplice") && c(x, "Da leggere") }
        assertFalse(c(x, "Posta smart"))
        capture(x, "98-viste-ricerca")
    }

    /** Days the wrong way round: the list says so, and the button puts them right. */
    @Test
    fun zh_reversed_dates() {
        enter()
        val x = list().get()
        x.passes(Where(search = "dopo:2027-01-02 prima:2027-01-01"))
        waitFor("date invertite") { c(x, "Scambia le date") }
        assertFalse(c(x, "Nessun messaggio trovato."))
        capture(x, "102-date-invertite")
        touch(x, "Scambia le date")
        waitFor("date scambiate") { Mail.place.search == "dopo:2027-01-01 prima:2027-01-02" }
        thread.idle()
        assertFalse(c(x, "Scambia le date"))
    }

    /** The shared entries go below the mailboxes when chosen in the settings. */
    @Test
    fun zf_shared_entries_place() {
        enter()
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        waitFor("preferenze") { c(i, "Tema") }
        section(i, "Elenco")
        waitFor("menu") { c(i, "Sotto le caselle") }
        touch(i, "Sotto le caselle")
        capture(i, "101-menu")
        assertTrue(Store.menuBelow(c))
        val x = list().get()
        touch(x, "Cartelle")
        thread.idle()
        val t =
            views(x.window.decorView)
                .filter { it is TextView && it.isSeen() }
                .map { (it as TextView).text.toString() }
                .toList()
        capture(x, "102-menu-sotto")
        Store.of(c).edit().remove("menuSotto").commit()
        assertTrue(t.lastIndexOf("Contrassegnate") > t.lastIndexOf("Spam"))
    }

    @Test
    fun zc_pixel_sent() {
        enter()
        val x = list().get()
        touch(x, "Cartelle")
        written(x, "Pixel di lettura")
        waitFor("pixel") { c(x, "Le mail che hai inviato chiedendo di sapere") && still(x) }
        capture(x, "99-pixel")
    }

    /** The very message opens, from the address the server gives; what the server doesn't find is searched for. */
    @Test
    fun zd_pixel_opens_the_message() {
        enter()
        val x = list().get()
        val m = Mail.messages.first()
        val sent =
            JSONObject()
                .put("accountId", m.mailRef.mailbox)
                .put("messageId", "<nessuna@example.com>")
                .put("subject", "Mai seguita")
        x.showSent(sent)
        waitFor("ricerca") { Mail.place.search == "Mai seguita" }
        val gone = Shadows.shadowOf(x)
        while (gone.nextStartedActivity != null) Unit
        x.go(
            android.net.Uri.parse("https://x/mail/${m.mailRef.mailbox}/Posta%2FInviata?open=${m.mailRef.mailbox}.12.7")
        )
        val r = JSONObject(gone.nextStartedActivity.getStringExtra("rif")!!)
        assertEquals("Posta/Inviata", r.getString("folder"))
        assertEquals(7L, r.getLong("uid"))
    }

    @Test
    fun zg_search_in_one_mailbox() {
        enter()
        val x = list().get()
        val own = Mail.mailboxes
        fun field() = fields(x).first()
        fun rest() = thread.idleFor(java.time.Duration.ofMillis(400))
        try {
            // With only one there is nothing to choose.
            touch(x, "Cerca")
            rest()
            assertFalse(c(x, "Casella"))
            Mail.mailboxes =
                own +
                    Mailbox(
                        JSONObject(own[0].store.toString())
                            .put("id", "altra")
                            .put("name", "Lavoro")
                            .put("email", "lavoro@example.com")
                            .put("color", "#e11d48")
                    )
            field().setText("cena")
            rest()
            touch(x, "Casella")
            rest()
            assertEquals("cena casella:", field().text.toString())
            assertTrue(c(x, "Lavoro") && c(x, own[0].email))
            capture(x, "95-cerca-casella")
            field().setText("cena casella:lav")
            rest()
            assertFalse(c(x, own[0].email))
            field().setText("cena casella:")
            rest()
            touch(x, own[0].email)
            rest()
            assertEquals("cena casella:${own[0].email} ", field().text.toString())
            assertTrue(c(x, "Casella: ${own[0].label}"))
            capture(x, "96-casella-scelta")
            field().onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)
            rest()
            waitFor("trovati") {
                Mail.place.search == "cena casella:${own[0].email}" &&
                    Mail.messages.isNotEmpty() &&
                    Mail.messages.all { "cena" in it.subjectLine.lowercase() }
            }
        } finally {
            Mail.mailboxes = own
        }
    }

    /** Text size and theme changed in the settings reach a screen that was already open. */
    @Test
    fun zd_look_resumed() {
        enter()
        val e = list()
        val before = e.get().resources.configuration.fontScale
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        waitFor("aspetto") { c(i, "Dimensione del testo") }
        written(i, "Massimo")
        assertEquals(1.3f, Store.textScale(c))
        val y = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals(before * 1.3f, y.resources.configuration.fontScale, .01f)
        e.pause().resume()
        thread.idle()
        assertTrue(
            "l'elenco già aperto si rifà",
            e.get().isChangingConfigurations || e.get().resources.configuration.fontScale > before,
        )
        Store.of(c).edit().remove("dimensione").commit()
    }

    /** The server's manager turns on Google and Microsoft from here. */
    @Test
    fun zc_two_fingers() {
        val c = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        var stopped = false
        val inner =
            object : android.widget.FrameLayout(c) {
                override fun requestDisallowInterceptTouchEvent(yes: Boolean) {
                    stopped = yes
                }
            }
        val p = Page(c) {}
        inner.addView(p)
        fun tap(fingers: Int) =
            android.view.MotionEvent.obtain(
                0,
                0,
                android.view.MotionEvent.ACTION_MOVE,
                fingers,
                Array(fingers) { i -> android.view.MotionEvent.PointerProperties().apply { id = i } },
                Array(fingers) { i ->
                    android.view.MotionEvent.PointerCoords().apply {
                        x = 10f * i
                        y = 10f
                    }
                },
                0,
                0,
                1f,
                1f,
                0,
                0,
                0,
                0,
            )
        p.onTouchEvent(tap(1))
        if (stopped) throw AssertionError("un dito scorre la pagina")
        p.onTouchEvent(tap(2))
        if (!stopped) throw AssertionError("due dita ingrandiscono la mail")
    }

    @Test
    fun zd_stash() {
        fun inspect(b: Boolean, s: String) {
            if (!b) throw AssertionError(s)
        }
        fun j(s: String) = org.json.JSONObject(s)
        inspect(
            Stash.keepable(j("{\"html\":\"x\"}")) &&
                Stash.keepable(j("{\"remoteContentBlocked\":2,\"remoteContentLoaded\":true}")),
            "scorta: si tiene",
        )
        for (s in
            listOf(
                "{\"reads\":{}}",
                "{\"snoozedUntil\":\"2026-01-01T00:00:00Z\"}",
                "{\"draft\":true}",
                "{\"spam\":[\"x\"]}",
                "{\"remoteContentBlocked\":1}",
            )) inspect(!Stash.keepable(j(s)), "scorta: non si tiene $s")
        inspect(
            Stash.isWhole(j("{\"errors\":[],\"pending\":[]}")) &&
                !Stash.isWhole(j("{\"stale\":true}")) &&
                !Stash.isWhole(j("{\"pending\":[\"a\"]}")) &&
                !Stash.isWhole(j("{\"errors\":[{}]}")),
            "scorta: elenchi interi",
        )
    }

    @Test
    fun ze_sign_ins() {
        enter()
        val i =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.SIGN_INS))
                .setup()
                .get()
        waitFor("accessi") { c(i, "Google (Gmail e calendari)") && c(i, "Da configurare") }
        touch(i, "Configura")
        waitFor("passi") { c(i, "Carica il file JSON") }
        capture(i, "100-accessi")
    }

    /**
     * A finger turns the sections, and stops at the ends; whoever doesn't run the server finds only the updates in the
     * last one.
     */
    @Test
    fun zg_turning_sections() {
        enter()
        list()
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        waitFor("aspetto") { c(i, "Dimensione del testo") }
        assertFalse(c(i, "Cerca aggiornamenti"))
        val p = views(i.window.decorView).first { it is SidePages } as SidePages
        val wide = p.width.toFloat()
        assertTrue(wide > 0)
        fun open(t: String) =
            views(i.window.decorView).any { x ->
                x.isSelected && x.contentDescription.let { it == t || it?.startsWith("$t. ") == true }
            }
        var clock = android.os.SystemClock.uptimeMillis()
        /** From x to x, on the head of the page, where nothing else is moved sideways. */
        fun drag(from: Float, to: Float, down: Float = 0f, lift: Boolean = true) {
            val start = clock
            fun touchIt(what: Int, x: Float, y: Float) {
                val e = android.view.MotionEvent.obtain(start, clock, what, x, y, 0)
                p.dispatchTouchEvent(e)
                e.recycle()
                clock += 40
            }
            touchIt(android.view.MotionEvent.ACTION_DOWN, from, 30f)
            for (n in 1..10) touchIt(
                android.view.MotionEvent.ACTION_MOVE,
                from + (to - from) * n / 10,
                30f + down * n / 10,
            )
            if (lift) {
                clock += 400
                touchIt(android.view.MotionEvent.ACTION_MOVE, to, 30f + down)
                touchIt(android.view.MotionEvent.ACTION_UP, to, 30f + down)
                thread.idleFor(java.time.Duration.ofMillis(600))
            }
        }
        drag(wide * .2f, wide * .9f)
        assertTrue("prima di Aspetto non c'è niente", open("Aspetto"))
        drag(wide * .9f, wide * .85f)
        assertTrue("una spinta piccola torna indietro", open("Aspetto"))
        drag(wide * .5f, wide * .3f, 200f)
        assertTrue("in giù non cambia sezione", open("Aspetto"))
        drag(wide * .9f, wide * .4f, lift = false)
        capture(i, "104-scorri")
        assertTrue("si vede dove porta", views(p).any { it is TextView && it.text.toString() == "Elenco" })
        val e = android.view.MotionEvent.obtain(clock, clock, android.view.MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        p.dispatchTouchEvent(e)
        e.recycle()
        thread.idleFor(java.time.Duration.ofMillis(600))
        assertTrue("annullato", open("Aspetto"))
        drag(wide * .9f, wide * .1f)
        assertTrue("avanti", open("Elenco") && c(i, "Foto dei mittenti"))
        drag(wide * .1f, wide * .9f)
        assertTrue("indietro", open("Aspetto"))
        section(i, "Accessi e aggiornamenti")
        assertTrue(c(i, "Cerca aggiornamenti"))
        waitFor("accessi") { c(i, "Google (Gmail e calendari)") }
        capture(i, "105-aggiornamenti")
        drag(wide * .9f, wide * .1f)
        assertTrue("dopo l'ultima non c'è niente", open("Accessi e aggiornamenti"))
        Mail.me!!.put("manager", false)
        val y =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.SIGN_INS))
                .setup()
                .get()
        thread.idle()
        assertTrue(c(y, "Cerca aggiornamenti") && c(y, "La versione che hai e come aggiornarla"))
        assertFalse(c(y, "Google (Gmail e calendari)") || c(y, "Utenti"))
        capture(y, "106-solo-aggiornamenti")
        Mail.forgetIt(c)
    }

    /** The people on the server: who is there, an invitation, the limits. */
    @Test
    fun zf_users() {
        enter()
        val i =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.USERS))
                .setup()
                .get()
        waitFor("utenti") { c(i, "Invita qualcuno") && c(i, "Proprietario") && c(i, "1 persona") }
        thread.idleFor(java.time.Duration.ofSeconds(2))
        capture(i, "101-utenti")
        touch(i, "Invita qualcuno")
        fields(i).first { it.contentDescription == "Per chi è (solo per ricordartelo)" }.setText("Marco")
        touch(i, "Crea l'invito")
        waitFor("invito") { c(i, "Manda questo collegamento a chi vuoi invitare") }
        capture(i, "102-invito")
        touch(i, "Fatto")
        thread.idleFor(java.time.Duration.ofSeconds(1))
        waitFor("in attesa") { c(i, "Marco") }
        touch(i, "Cambia")
        fields(i).first { it.contentDescription == "Messaggi al giorno" }.setText("150")
        capture(i, "103-limiti")
        touch(i, "Salva i limiti")
        // On the screen too: until the answer is there, the next touch does nothing on purpose.
        waitFor("limiti") {
            Api.obj(c, "GET", "/api/users").getJSONObject("limits").getInt("sends") == 150 &&
                !c(i, "Salva i limiti") &&
                views(i.window.decorView).any {
                    it is TextView && it !is EditText && it.isSeen() && it.text.toString() == "150"
                }
        }
        assertEquals(5, Api.obj(c, "GET", "/api/users").getJSONObject("limits").getInt("accounts"))
        touch(i, "Togli l'invito, Marco")
        waitFor("tolto") { !c(i, "Togli l'invito, Marco") }
        // Somebody comes in with an invitation (the session becomes theirs, so one signs in again), and is managed.
        val link = Api.obj(c, "POST", "/api/users/invites", JSONObject().put("note", "")).getString("url")
        Api.text(
            c,
            "POST",
            "/auth/invite/accept",
            JSONObject()
                .put("code", link.substringAfter("#invito="))
                .put("username", "bruno")
                .put("password", "un-altra-password-lunga"),
        )
        enter()
        Mail.forgetIt(c)
        val x =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.USERS))
                .setup()
                .get()
        waitFor("bruno") { c(x, "bruno") && c(x, "2 persone") }
        thread.idleFor(java.time.Duration.ofSeconds(2))
        touch(x, "bruno")
        capture(x, "104-azioni")
        touch(x, "Nomina gestore")
        fields(x).first { it.contentDescription == "La tua password di Posta" }.setText("una-password-lunga")
        capture(x, "105-gestore")
        written(x, "Nomina gestore")
        waitFor("gestore") { c(x, "Gestore") }
        thread.idleFor(java.time.Duration.ofSeconds(1))
        capture(x, "106-due-utenti")
        touch(x, "bruno")
        touch(x, "Elimina utente")
        fields(x).first { it.contentDescription == "La tua password di Posta" }.setText("una-password-lunga")
        written(x, "Elimina utente")
        waitFor("eliminato") {
            thread.idleFor(java.time.Duration.ofMillis(400))
            c(x, "1 persona")
        }
    }

    /** With two mailboxes: menu, everyone's sent mail, themes. Last, because the second mailbox stays. */
    @Test
    fun zz_two_mailboxes() {
        enter()
        val option = Api.listing(c, "/api/accounts")[0]
        val bring = option.getJSONObject("imap").getInt("port")
        fun s(p: Int) =
            JSONObject()
                .put("host", "127.0.0.1")
                .put("port", p)
                .put("tls", "none")
                .put("user", "anna@libero.it")
                .put("password", "x")
        Api.text(
            c,
            "POST",
            "/api/accounts",
            JSONObject()
                .put("name", "Libero")
                .put("displayName", "Anna")
                .put("email", "anna@libero.it")
                .put("color", "#10b981")
                .put("imap", s(bring))
                .put("smtp", s(bring - 1))
                .put("appendSent", true),
            60_000,
        )
        for (theme in listOf("light", "amoled", "darcula", "sepia")) {
            preference("theme", theme)
            Mail.forgetIt(c)
            Store.of(c).edit().putString("tema", theme).commit()
            val x = list().get()
            waitFor("cartelle") { Mail.mailboxes.size == 2 && Mail.mailboxes.all { it.folders != null } }
            capture(x, "90-elenco-$theme")
            touch(x, "Cartelle")
            thread.idleFor(java.time.Duration.ofSeconds(1))
            capture(x, "91-menu-$theme")
            // The arrow is small, what answers to the finger is not: its far edge opens the folders, not the mailbox.
            if (theme == "light") {
                val before = Mail.place
                fun arrows(t: String) =
                    views(x.window.decorView).filter { it.isSeen() && it.contentDescription?.toString() == t }.toList()
                fun onTheEdge(t: String) {
                    thread.idle()
                    val b = arrows(t).first()
                    val k = x.resources.displayMetrics.density
                    assertTrue(
                        "stretta: ${b.width / k} x ${b.height / k}",
                        b.width >= 104 * k - 1 && b.height >= 56 * k - 1,
                    )
                    val r = b.parent as View
                    val at = android.os.SystemClock.uptimeMillis()
                    for (what in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
                        val e = android.view.MotionEvent.obtain(at, at + 50, what, b.left + 4 * k, b.top + 6 * k, 0)
                        r.dispatchTouchEvent(e)
                        e.recycle()
                    }
                    thread.idleFor(java.time.Duration.ofSeconds(1))
                }
                val closed = arrows("Mostra le cartelle").size
                onTheEdge("Mostra le cartelle")
                assertEquals(closed - 1, arrows("Mostra le cartelle").size)
                assertEquals(before, Mail.place)
                capture(x, "91-menu-aperta")
                onTheEdge("Nascondi le cartelle")
                assertEquals(closed, arrows("Mostra le cartelle").size)
                // The menu drawn again just before the click arrives: the folders open all the same.
                val old = arrows("Mostra le cartelle").first()
                x.drawFolders()
                assertFalse(old.isAttachedToWindow)
                old.performClick()
                thread.idle()
                assertEquals(closed - 1, arrows("Mostra le cartelle").size)
                onTheEdge("Nascondi le cartelle")
                assertEquals(closed, arrows("Mostra le cartelle").size)
            }
            if (theme == "light") {
                touch(x, "Tutti gli inviati")
                waitFor("inviati") {
                    Mail.place.folder == Where.SENT &&
                        Mail.place.singleFolder &&
                        Mail.messages.any { it.mailRef.folder == "Sent" } &&
                        still(x)
                }
                assertTrue(Mail.messages.all { it.mailRef.folder == "Sent" })
                capture(x, "92-inviati")
            }
            val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
            waitFor("temi") { c(i, "AMOLED") }
            capture(i, "93-aspetto-$theme")
            whole(i, "AMOLED")
        }
        // The open message says which mailbox it is in, and its details give the whole date too.
        val y = openUp(list().get(), "Cena di sabato")
        fun seen(t: String) = views(y.window.decorView).any { it is TextView && it.isSeen() && t in it.text }
        assertTrue("casella", seen("●  "))
        assertFalse(seen("Casella\t"))
        capture(y, "94-casella")
        written(y, "a io")
        assertTrue("dettagli", seen("Casella\t") && seen("Data\t"))
        assertFalse("una volta sola", seen("●  "))
        capture(y, "95-dettagli")
        preference("theme", "system")
    }
}
