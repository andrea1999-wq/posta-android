package it.posta.app

import android.app.Activity
import android.content.Intent
import android.view.MotionEvent
import android.widget.CompoundButton
import android.widget.EditText
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.*
import org.robolectric.annotation.*

/** Coming in with an invitation, the menu opened with a finger, and the app updating by itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
internal class InviteTest : OnScreen() {
    private fun pause(ms: Long) = thread.idleFor(java.time.Duration.ofMillis(ms))

    @Test
    fun a_invited() {
        enter()
        val url = Api.obj(c, "POST", "/api/users/invites", JSONObject().put("note", "Bea")).getString("url")
        val anna = Store.signIn(c)
        Store.signIn(c, null)
        Mail.forgetIt(c)
        val m = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        waitFor("modi") { c(m, "Ho un invito") }
        touch(m, "Ho un invito")
        capture(m, "100-incolla")
        val tail = url.substring(url.indexOf('#'))
        fields(m).single().setText("ciao")
        touch(m, "Continua")
        assertTrue(c(m, "Questo non è un invito di Posta."))
        fields(m).single().setText("https://altro.example.com/$tail")
        touch(m, "Continua")
        assertTrue(c(m, "Questo invito è per un altro server"))
        fields(m).single().setText(tail)
        touch(m, "Continua")
        waitFor("invitata") { c(m, "Sei stato invitato: scegli come entrare.") }
        capture(m, "100b-invitata")
        fields(m).let {
            it[0].setText("bea")
            it[1].setText("una frase molto lunga")
            it[2].setText("un'altra")
        }
        touch(m, "Crea utente")
        assertTrue(c(m, "Le due password non coincidono"))
        fields(m)[2].setText("una frase molto lunga")
        touch(m, "Crea utente")
        waitFor("dentro") { Store.signIn(c) != null }
        assertEquals("bea", Api.obj(c, "GET", "/api/me").getString("name"))
        Store.signIn(c, anna)
        Mail.forgetIt(c)
    }

    @Test
    fun b_menu_with_a_finger() {
        enter()
        val x = list().get()
        val wide = x.window.decorView.width
        fun drag(to: Float, last: Int = MotionEvent.ACTION_UP) {
            val d = x.window.decorView
            val t = android.os.SystemClock.uptimeMillis()
            val y = d.height * .5f
            var p = 300f
            fun e(a: Int) =
                MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), a, p, y, 0).let {
                    d.dispatchTouchEvent(it)
                    it.recycle()
                }
            e(MotionEvent.ACTION_DOWN)
            while (p < to) {
                p += 40f
                e(MotionEvent.ACTION_MOVE)
            }
            e(last)
            pause(1000)
        }
        fun open(a: Activity) = c(a, "Iscrizioni")
        drag(wide * .7f, MotionEvent.ACTION_CANCEL)
        assertFalse("di serie solo dal bordo", open(x))
        Store.of(c).edit().putBoolean("menuGesto", true).commit()
        drag(wide * .7f)
        assertTrue(open(x))
        capture(x, "61-menu-col-dito")
        Store.of(c).edit().remove("menuGesto").commit()
    }

    @Test
    fun c_updates_alone() {
        enter()
        list()
        val i =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.SIGN_INS))
                .setup()
                .get()
        waitFor("aggiornamenti") { c(i, "Aggiorna da sola") }
        val lever = lookFor(i, "Aggiorna da sola").first { it is CompoundButton } as CompoundButton
        assertTrue(Store.updatesAlone(c) && lever.isChecked)
        lever.isChecked = false
        assertFalse(Store.updatesAlone(c))
        assertFalse("trova e non installa", Update.installsFound(c))
        lever.isChecked = true
        assertTrue(Store.updatesAlone(c) && Update.installsFound(c))
        assertFalse(c(i, "Scarica e installa"))
    }

    /** An open message pushed to the right goes away; too little, the other way or switched off, it stays. */
    @Test
    fun d_leaving_with_a_finger() {
        enter()
        list()
        val i =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", Sections.at("lettura")))
                .setup()
                .get()
        waitFor("lettura") { c(i, "Esci dalla mail scorrendo verso destra") }
        capture(i, "110-esci-scorrendo")
        val r =
            MailRef(
                Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Viaggi")
                    .getJSONArray("messages")
                    .getJSONObject(0)
            )
        val y =
            Robolectric.buildActivity(Reading::class.java, Intent().putExtra("rif", r.json().toString())).setup().get()
        waitFor("letto") { c(y, "La tua prenotazione") && still(y) }
        val d = y.window.decorView
        fun drag(from: Float, to: Float, still: () -> Unit = {}) {
            val t = android.os.SystemClock.uptimeMillis()
            fun e(a: Int, x: Float) =
                MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), a, x, d.height * .5f, 0).let {
                    d.dispatchTouchEvent(it)
                    it.recycle()
                }
            e(MotionEvent.ACTION_DOWN, from)
            for (n in 1..10) {
                pause(20)
                e(MotionEvent.ACTION_MOVE, from + (to - from) * n / 10)
            }
            // Still before lifting: the distance decides, not a flick.
            for (n in 1..10) {
                pause(20)
                e(MotionEvent.ACTION_MOVE, to)
            }
            still()
            e(MotionEvent.ACTION_UP, to)
            pause(1000)
        }
        val wide = d.width.toFloat()
        Store.swipeBack(c, false)
        drag(wide * .1f, wide * .9f)
        assertFalse("spento", y.isFinishing)
        Store.swipeBack(c, true)
        drag(wide * .9f, wide * .1f)
        assertFalse("verso sinistra", y.isFinishing)
        drag(wide * .1f, wide * .3f)
        assertFalse("troppo poco", y.isFinishing)
        assertEquals("tornata al suo posto", 0f, y.inner.translationX)
        drag(wide * .1f, wide * .9f) {
            assertTrue("si sposta tutta la schermata", y.inner.translationX > wide * .6f)
            val veil = (y.inner.parent as android.view.View).background as android.graphics.drawable.ColorDrawable
            assertTrue("sotto si vede l'elenco", veil.alpha < 60)
        }
        assertTrue("uscito", y.isFinishing)
        Store.of(c).edit().remove("esciScorrendo").commit()
    }

    /** An opened message comes in from the right and goes away the same way; switched off, it's there and then it isn't. */
    @Test
    fun e_coming_in() {
        enter()
        list()
        val r =
            MailRef(
                Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Viaggi")
                    .getJSONArray("messages")
                    .getJSONObject(0)
            )
        val i = Intent().putExtra("rif", r.json().toString())
        val x = Robolectric.buildActivity(Reading::class.java, i).create()
        val y = x.get()
        assertEquals("parte da destra", y.resources.displayMetrics.widthPixels.toFloat(), y.inner.translationX)
        x.start().resume().visible()
        pause(1000)
        assertEquals("arrivata", 0f, y.inner.translationX)
        @Suppress("DEPRECATION") y.onBackPressed()
        assertFalse("sta uscendo", y.isFinishing)
        pause(1000)
        assertTrue("uscita", y.isFinishing)
        val s =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", Sections.at("aspetto")))
                .setup()
                .get()
        waitFor("aspetto") { c(s, "Animazioni") }
        (lookFor(s, "Animazioni").first { it is CompoundButton } as CompoundButton).isChecked = false
        assertFalse(Store.motion(c) || Motion.isOn)
        capture(s, "111-animazioni")
        val z = Robolectric.buildActivity(Reading::class.java, i).create().get()
        assertEquals("già al suo posto", 0f, z.inner.translationX)
        @Suppress("DEPRECATION") z.onBackPressed()
        assertTrue("via subito", z.isFinishing)
        Store.motion(c, true)
    }

    /** The proxy's fields: hidden for who goes straight, checked before they are kept, and off again with one touch. */
    @Test
    fun f_way_to_the_server() {
        enter()
        list()
        val i =
            Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", Sections.at("sicurezza")))
                .setup()
                .get()
        waitFor("sicurezza") { c(i, "Non vuoi esporre il server su internet?") }
        capture(i, "112-domanda")
        touch(i, "Impostazioni proxy / VPN")
        fun field(label: String) =
            views(i.window.decorView).first { it is EditText && it.contentDescription == label } as EditText
        assertFalse(field("Indirizzo del proxy").isShown)
        touch(i, "SOCKS5")
        assertTrue(field("Indirizzo del proxy").isShown)
        touch(i, "Salva")
        assertTrue(c(i, "una porta da 1 a 65535") && !Store.way(c).isOn)
        field("Indirizzo del proxy").setText("127.0.0.1")
        field("Porta").setText("1")
        capture(i, "113-proxy")
        touch(i, "Prova")
        waitFor("prova") { c(i, "Il proxy non risponde") }
        assertFalse("provare non salva", Store.way(c).isOn)
        touch(i, "Salva")
        assertEquals(Way(Way.Kind.SOCKS, "127.0.0.1", 1), Store.way(c))
        pause(1000)
        try {
            Api.obj(c, "GET", "/api/me")
            fail("ci è arrivata senza proxy")
        } catch (e: java.io.IOException) {
            assertTrue("il proxy" in Api.explain(c, e))
        }
        assertTrue(c(i, "In uso: SOCKS5 · 127.0.0.1:1"))
        touch(i, "Impostazioni proxy / VPN")
        // The private networks: each asks for its own things, and nothing is kept until it can work.
        touch(i, "WireGuard")
        assertTrue(c(i, "Scegli il file .conf") && !c(i, "Indirizzo del proxy"))
        capture(i, "114-wireguard")
        touch(i, "Salva")
        assertTrue(c(i, "Scegli il file .conf di WireGuard.") && !Store.way(c).isPrivate)
        touch(i, "OpenVPN")
        assertTrue(field("Password di OpenVPN").isShown)
        capture(i, "115-openvpn")
        touch(i, "ZeroTier")
        field("Codice della rete ZeroTier").setText("8056")
        touch(i, "Salva")
        assertTrue(c(i, "ha 16 caratteri") && !Store.way(c).isPrivate)
        field("Codice della rete ZeroTier").setText("8056C2E21C000001")
        touch(i, "Ogni tanto")
        field("Ogni quanti minuti").setText("30")
        capture(i, "116-zerotier")
        touch(i, "Salva")
        assertEquals("8056c2e21c000001", Store.way(c).file)
        assertEquals(30, Store.noticesEvery(c))
        assertTrue(c(i, "In uso: ZeroTier · 8056c2e21c000001"))
        touch(i, "Impostazioni proxy / VPN")
        touch(i, "Diretto")
        touch(i, "Salva")
        assertFalse(Store.way(c).isOn)
        Api.obj(c, "GET", "/api/me")
    }
}
