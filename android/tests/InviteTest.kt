package it.posta.app

import android.app.Activity
import android.content.Intent
import android.view.MotionEvent
import android.widget.CompoundButton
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
}
