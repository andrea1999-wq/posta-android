package it.posta.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.*
import java.io.File
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.*

/** Le schermate vere, collegate al server di prova (android/prove/server.mjs). POSTA_FOTO: dove lasciare le immagini. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ScreensTest {
    private val base = System.getenv("POSTA_SERVER")!!
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private val thread get() = Shadows.shadowOf(Looper.getMainLooper())

    private fun waitFor(whatIs: String, s: Int = 20, f: () -> Boolean) {
        val ending = System.currentTimeMillis() + s * 1000
        while (System.currentTimeMillis() < ending) { thread.idle(); if (f()) return; Thread.sleep(30) }
        fail("non succede: $whatIs. A schermo: " + openedOnes.filter { !it.isDestroyed }.joinToString(" / ") { a -> a.javaClass.simpleName + ": " + views(a.window.decorView).filter { it is TextView && it.isSeen() }.joinToString("|") { (it as TextView).text } })
    }
    private fun views(v: View): Sequence<View> = sequenceOf(v) + if (v is ViewGroup) (0 until v.childCount).asSequence().flatMap { views(v.getChildAt(it)) } else emptySequence()
    private fun View.isSeen(): Boolean { var x: View? = this; while (x != null) { if (x.visibility != View.VISIBLE) return false; x = x.parent as? View }; return true }
    private fun lookFor(a: Activity, t: String) = views(a.window.decorView).filter { it.isSeen() && (it is TextView && t in it.text.toString() || it.contentDescription?.toString() == t) }.toList()
    private fun c(a: Activity, t: String) = lookFor(a, t).isNotEmpty()
    private fun touch(a: Activity, t: String) { lookFor(a, t).firstNotNullOf { v -> generateSequence(v) { it.parent as? View }.firstOrNull { it.hasOnClickListeners() } }.performClick(); thread.idle() }
    /** Another section of the settings, once it has finished sliding in. */
    private fun section(a: Activity, t: String) { touch(a, t); thread.idleFor(java.time.Duration.ofMillis(600)); assertTrue("$t non è la sezione aperta", views(a.window.decorView).any { x -> x.isSelected && x.contentDescription.let { it == t || it?.startsWith("$t. ") == true } }) }
    /** Il riquadro non è rifilato da ciò che lo contiene. */
    private fun whole(a: Activity, label: String) { if (System.getenv("POSTA_FOTO") == null) return; val x = views(a.window.decorView).first { it.contentDescription == label }; assertTrue("$label rifilato", x.top >= 0 && x.bottom <= (x.parent as View).height) }
    private fun foto(a: Activity, label: String) {
        val d = System.getenv("POSTA_FOTO") ?: return
        val v = a.window.decorView; val w = a.resources.displayMetrics.widthPixels; val h = a.resources.displayMetrics.heightPixels
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h); thread.idle()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(d, "$label.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    /** Fra più scritte uguali quella del foglio che sta sopra. */
    private fun written(a: Activity, t: String) { views(a.window.decorView).filter { it.isSeen() && it is TextView && it.text.toString() == t }.last().let { v -> generateSequence<View>(v) { it.parent as? View }.first { it.hasOnClickListeners() } }.performClick(); thread.idle() }
    private fun fields(a: Activity) = views(a.window.decorView).filter { it is EditText && it.isSeen() }.map { it as EditText }.toList()
    private fun still(a: Activity) = views(a.window.decorView).none { it is ProgressBar && it.isSeen() }
    private fun inRunning(n: Int) = Actions::class.java.getDeclaredField("inRunning").run { isAccessible = true; set(null, n) }
    private fun linkUp() { val e = Net.tryOut(base, null); Store.of(c).edit().putString("indirizzo", base).putString("chiave", e.keyName).putBoolean("avvisi", false).commit() }
    private fun enter() { linkUp(); Store.signIn(c, ""); Api.text(c, "POST", "/auth/password/login", JSONObject().put("username", "anna").put("password", "una-password-lunga").put("code", "")); assertNotNull(Store.signIn(c)) }
    private fun preference(k: String, v: Any) { val p = Api.obj(c, "GET", "/api/me").getJSONObject("preferences").put(k, v); Api.text(c, "PUT", "/api/preferences", p) }
    private val openedOnes = mutableListOf<Activity>()
    @Before fun before() { RuntimeEnvironment.getApplication().registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(a: Activity, b: android.os.Bundle?) { openedOnes += a }
        override fun onActivityStarted(a: Activity) {}; override fun onActivityResumed(a: Activity) {}; override fun onActivityPaused(a: Activity) {}; override fun onActivityStopped(a: Activity) {}; override fun onActivitySaveInstanceState(a: Activity, b: android.os.Bundle) {}; override fun onActivityDestroyed(a: Activity) {} })
        // What the test before left halfway would otherwise be counted in this one, and take it below zero.
        val limit = System.currentTimeMillis() + 3000; while (Actions.inRunning > 0 && System.currentTimeMillis() < limit) { thread.idle(); Thread.sleep(30) }
        inRunning(0); Mail.forgetIt(c); Screen.toTell = null; Screen.toCompose = false }
    private fun list(): org.robolectric.android.controller.ActivityController<MainActivity> { val x = Robolectric.buildActivity(MainActivity::class.java).setup(); waitFor("elenco") { c(x.get(), "Fattura di dicembre") && Mail.io != null && Mail.mailboxes.isNotEmpty() }; return x }
    private fun mailRow(x: MainActivity, subjectLine: String): Int { val l = views(x.window.decorView).first { it is ListView } as ListView; return (0 until l.adapter.count).first { (l.getItemAtPosition(it) as? Row)?.head?.subjectLine?.contains(subjectLine) == true } }
    private fun openUp(x: MainActivity, subjectLine: String): Reading {
        val l = views(x.window.decorView).first { it is ListView } as ListView; val n = mailRow(x, subjectLine)
        l.performItemClick(null, n, n.toLong()); val i = Shadows.shadowOf(x).nextStartedActivity
        val y = Robolectric.buildActivity(Reading::class.java, i).setup().get()
        waitFor("messaggio") { views(y.window.decorView).none { it is ProgressBar } && Actions.inRunning == 0 }; return y
    }

    @Test fun a_link_up_ed_enter() {
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get()
        (views(i.window.decorView).first { it is EditText && it.isSeen() } as EditText).setText(base)
        touch(i, "Collega"); waitFor("impronta") { c(i, "Riconosci questo server?") }; foto(i, "1-certificato")
        touch(i, "È il mio server, collega"); waitFor("collegato") { i.isFinishing }
        assertEquals(base, Store.base(c)); assertNotNull(Store.keyName(c))
        Store.of(c).edit().putBoolean("avvisi", false).commit()
        val m = Robolectric.buildActivity(MainActivity::class.java, Shadows.shadowOf(i).nextStartedActivity).setup().get()
        // Quando arrivano i modi di entrare la scheda si ridisegna: i campi vanno presi dopo.
        waitFor("modi") { c(m, "Crea un utente") }
        val (label, word) = views(m.window.decorView).filter { it is EditText && it.isSeen() }.map { it as EditText }.toList()
        foto(m, "2-accesso")
        label.setText("anna"); word.setText("sbagliata"); touch(m, "Entra"); waitFor("errore") { lookFor(m, "Entra").first().isEnabled }; assertNull(Store.signIn(c))
        word.setText("una-password-lunga"); touch(m, "Entra"); waitFor("elenco") { c(m, "Fattura di dicembre") }
        assertTrue(Store.signIn(c)!!.startsWith("__Host-posta="))
    }
    @Test fun b_list() {
        enter(); val x = list().get(); waitFor("fermo") { views(x.window.decorView).none { it is ProgressBar && it.isSeen() } }
        foto(x, "3-elenco")
        val l = views(x.window.decorView).first { it is ListView } as ListView
        fun r() = l.getItemAtPosition(mailRow(x, "Cena di sabato")) as Row
        // Le risposte in Inviati possono arrivare un attimo dopo.
        waitFor("conversazione") { r().thread.size == 3 }; val r = r()
        assertEquals(3, r.thread.size); assertEquals(2, r.members.size)
        // Scorrendo arrivano le pagine dopo.
        waitFor("tutte le pagine") { l.setSelection(l.adapter.count - 1); foto(x, "3b-fondo"); Mail.caret == null }
        assertEquals(76, Mail.messages.size)
        touch(x, "Cartelle"); thread.idleFor(java.time.Duration.ofSeconds(1)); foto(x, "4-cartelle"); assertTrue(c(x, "Viaggi")); assertTrue(c(x, "Spam"))
        touch(x, "Bozze"); waitFor("bozze") { c(x, "Idee per il regalo") }
    }
    @Test fun c_reading() {
        enter(); val x = list().get()
        val y = openUp(x, "Cena di sabato"); foto(y, "5-lettura")
        // On a light theme too the message can be seen on dark, and back.
        fun data() = Shadows.shadowOf(views(y.window.decorView).last { it is WebView } as WebView).lastLoadDataWithBaseURL.data
        assertFalse("color-scheme:dark" in data() || "#1a1b1f" in data()); touch(y, "Messaggio su sfondo scuro"); assertTrue(c(y, "Messaggio su sfondo bianco")); assertTrue("scuro", "background:#1a1b1f" in data())
        touch(y, "Messaggio su sfondo bianco"); assertFalse("chiaro", "background:#1a1b1f" in data())
        assertTrue("colonne strette", "th,td{overflow-wrap:break-word}" in data())
        // Names open the addresses, sender's and recipients', and close them again.
        fun whole() = views(y.window.decorView).any { it is TextView && it.isSeen() && Regex("<[^<> ]+@[^<> ]+>").containsMatchIn(it.text) }
        for (label in listOf("a io", lookFor(y, "a io").last().let { ((it.parent as ViewGroup).getChildAt(0) as TextView).text.toString() })) {
            fun press() { written(y, label) }
            assertFalse(whole()); press(); assertTrue("indirizzi da $label", whole()); foto(y, "5b-indirizzi"); press(); assertFalse(whole())
        }
        val w = views(y.window.decorView).first { it is WebView } as WebView
        assertFalse(w.settings.javaScriptEnabled); assertTrue(w.settings.blockNetworkLoads); assertFalse(w.settings.allowFileAccess)
        assertTrue("alle 20" in Shadows.shadowOf(w).lastLoadDataWithBaseURL.data)
        assertTrue(Mail.messages.filter { "Cena" in it.subjectLine }.all { it.read })
        assertTrue(c(openUp(x, "Fattura"), "Fattura 2026-12.pdf"))
    }
    @Test fun d_pictures() {
        enter(); preference("alwaysShowImages", false); val x = list().get()
        val y = openUp(x, "Offerte"); foto(y, "6-immagini")
        fun html() = Shadows.shadowOf(views(y.window.decorView).first { it is WebView } as WebView).lastLoadDataWithBaseURL.data
        assertTrue(c(y, "Contenuti esterni bloccati (1)")); touch(y, "Pixel di tracciamento"); thread.idleFor(java.time.Duration.ofSeconds(1)); foto(y, "6c-pixel"); assertTrue(c(y, "Pixel di tracciamento bloccato (Amazon)")); assertTrue(c(y, "Sempre a news@negozio.example.com")); @Suppress("DEPRECATION") y.onBackPressed(); thread.idle(); assertFalse("data:image/png" in html())
        touch(y, "Sempre, da tutti"); waitFor("immagini") { !c(y, "Contenuti esterni") && views(y.window.decorView).any { it is WebView } }
        assertTrue(Mail.readOnes.values.any { it.optBoolean("remoteContentLoaded") }); assertFalse("awstrack" in html()); foto(y, "6b-sempre")
        assertTrue(Api.obj(c, "GET", "/api/me").getJSONObject("preferences").getBoolean("alwaysShowImages"))
        // Nello spam restano bloccate anche così.
        val s = Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Spam").getJSONArray("messages").getJSONObject(0)
        val z = Robolectric.buildActivity(Reading::class.java, Intent().putExtra("rif", MailRef(s).json().toString())).setup().get(); waitFor("spam") { c(z, "Contenuti esterni bloccati (1)") }
        assertFalse(c(z, "Sempre, da tutti"))
    }
    @Test fun e_actions() {
        enter(); val ctrl = list(); val x = ctrl.get()
        val r = (views(x.window.decorView).first { it is ListView } as ListView).getItemAtPosition(mailRow(x, "Messaggio vecchio 3")) as Row
        Actions.archive(x, r); x.repaint(); assertTrue(Mail.messages.none { it.mailRef == r.head.mailRef })
        waitFor("archiviato") { Actions.inRunning == 0 && c(x, "Archiviato") }; foto(x, "7-annulla")
        touch(x, "Annulla"); waitFor("tornato") { Mail.messages.any { it.subjectLine == r.head.subjectLine } }
        // Se il server rifiuta, il messaggio torna al suo posto.
        val pretend = Row(r.head.copy(mailRef = r.head.mailRef.copy(validity = "1")), r.thread, listOf(r.head.copy(mailRef = r.head.mailRef.copy(validity = "1")))); Mail.messages = Mail.messages + pretend.head
        Actions.discard(x, pretend); assertTrue(Mail.messages.none { it.mailRef.validity == "1" }); waitFor("rifiutato") { Actions.inRunning == 0 }
    }
    @Test fun f_writing() {
        enter(); preference("signature", "Anna"); preference("undoSendSeconds", 0); val x = list().get(); val y = openUp(x, "Fattura")
        touch(y, "Rispondi"); val s = Robolectric.buildActivity(Compose::class.java, Shadows.shadowOf(y).nextStartedActivity).setup().get()
        waitFor("pronto") { lookFor(s, "Invia").first().isEnabled }
        val fields = fields(s)
        assertTrue("studio@example.com" in fields[0].text); assertEquals("Re: Fattura di dicembre", fields[1].text.toString()); assertTrue(fields[2].text.trimEnd().endsWith("Anna"))
        fields[2].text.insert(0, "Grazie <mille> & a presto"); foto(s, "8-risposta")
        touch(s, "Invia"); thread.idleFor(java.time.Duration.ofSeconds(1)); foto(s, "8c-tracciamento"); assertTrue(c(s, "Vuoi sapere se viene aperto?")); assertFalse(s.isFinishing); touch(s, "Sì, con un avviso"); waitFor("spedito") { s.isFinishing }
        waitFor("in Inviati") { Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Sent&fresh=1").getJSONArray("messages").getJSONObject(0).getString("subject") == "Re: Fattura di dicembre" }
        val m = MailRef(Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Sent").getJSONArray("messages").getJSONObject(0)); val d = Api.obj(c, "GET", "/api/message?" + m.asked)
        assertTrue(d.getString("html"), "Grazie &lt;mille&gt; &amp; a presto" in d.getString("html") && "in allegato la fattura" in d.getString("html") && "posta-avviso" in d.getString("html")); assertTrue(d.has("reads"))
    }
    @Test fun g_draft_e_saving() {
        enter(); val b = list().get(); val id = Mail.mailboxes[0].id
        val j = Api.obj(c, "GET", "/api/messages?accountId=$id&folder=Drafts").getJSONArray("messages").getJSONObject(0)
        val k = Robolectric.buildActivity(Compose::class.java, Intent().putExtra("bozza", MailRef(j).json().toString())).setup(); val s = k.get(); waitFor("bozza") { lookFor(s, "Invia").first().isEnabled }
        val t = views(s.window.decorView).filter { it is EditText && it.isSeen() }.last() as EditText; assertEquals("Ciao Luca, pensavo a un libro.", t.text.toString()); t.append(" Che dici?")
        k.pause().stop()
        waitFor("salvato da solo") { Api.listing(c, "/api/autosaves").isNotEmpty() }
        val a = Api.obj(c, "GET", "/api/autosaves/" + Api.listing(c, "/api/autosaves")[0].getString("id")); assertTrue(a.getString("html"), "<b>pensavo</b>" in a.getString("html") && "Che dici?" in a.getString("html"))
        k.restart().start().resume(); @Suppress("DEPRECATION") s.onBackPressed(); thread.idle()
        foto(s, "8b-chiudi"); assertTrue(c(s, "Salvare la bozza?")); written(s, "Salva bozza"); waitFor("bozza salvata") { s.isFinishing }
        waitFor("salvataggio tolto") { Api.listing(c, "/api/autosaves").isEmpty() }
        assertNotNull(b)
    }
    @Test fun h_settings_e_theme_dark() {
        enter(); list()
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get(); waitFor("preferenze") { c(i, "Tema") }; foto(i, "9-impostazioni"); section(i, "Lettura"); waitFor("lettura") { c(i, "Mostra sempre le immagini") }
        val s = lookFor(i, "Mostra sempre le immagini").first { it is CompoundButton } as CompoundButton; val before = s.isChecked; s.isChecked = !before
        waitFor("cambiata") { Api.obj(c, "GET", "/api/me").getJSONObject("preferences").getBoolean("alwaysShowImages") == !before }
        preference("theme", "dark"); Mail.forgetIt(c); Store.of(c).edit().putString("tema", "dark").commit()
        val x = list().get(); assertTrue(x.v.col.dark); foto(x, "10-scuro"); foto(openUp(x, "Offerte"), "11-lettura-scura")
        preference("theme", "system")
    }
    /** Un'azione ancora in viaggio non deve far sembrare vuoto un elenco appena aperto. */
    @Test fun k_action_in_travel() { enter(); inRunning(1); val x = list().get(); assertFalse(c(x, "Qui non c’è niente")); inRunning(0) }
    @Test fun i_sign_in_expired() { enter(); val x = list().get(); Store.signIn(c, "__Host-posta=finto"); Screen.news(); waitFor("fuori") { Store.signIn(c) == null && Mail.messages.isEmpty() } }

    @Implements(android.hardware.biometrics.BiometricPrompt::class) class Fake {
        companion object { var who: android.hardware.biometrics.BiometricPrompt.AuthenticationCallback? = null; var repeats = 0 }
        @Implementation fun authenticate(s: android.os.CancellationSignal, e: java.util.concurrent.Executor, x: android.hardware.biometrics.BiometricPrompt.AuthenticationCallback) { who = x; repeats++ }
    }
    private fun passes(s: Long) = ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(s))
    private fun yes() { Fake.who!!.onAuthenticationSucceeded(null); thread.idle() }
    private fun no() { Fake.who!!.onAuthenticationError(10, "no"); thread.idle() }
    private fun covered(a: Activity, inner: String): Boolean { val up = c(a, "Posta è bloccata"); assertEquals("contenuto visibile solo se scoperto", !up, c(a, inner)); return up }
    private fun withLock(lit: Boolean = true) {
        for ((k, v) in listOf("isOpen" to false, "outbox" to 0L, "refusal" to -60_000L, "inRunning" to null, "askedFor" to 0L)) Lock::class.java.getDeclaredField(k).run { isAccessible = true; set(null, v) }
        Fake.repeats = 0; Fake.who = null
        Shadows.shadowOf(c.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        Store.of(c).edit().putString("indirizzo", "https://posta.example.com").putString("accesso", "").putBoolean("avvisi", false).putBoolean("blocco", lit).commit(); passes(120)
    }
    @Test @Config(shadows = [Fake::class], sdk = [29, 30, 33, 35]) fun l_lock() {
        withLock(); val k = Robolectric.buildActivity(MainActivity::class.java).setup(); val x = k.get()
        assertTrue(covered(x, "Entra")); assertEquals(1, Fake.repeats)
        // Una schermata del sistema in mezzo non fa ripetere la richiesta.
        k.pause().resume(); assertEquals(1, Fake.repeats)
        yes(); assertFalse(covered(x, "Entra"))
        k.pause().stop(); passes(30); k.restart().start().resume(); assertFalse(covered(x, "Entra")); assertEquals(1, Fake.repeats)
        k.pause().stop(); passes(61); k.restart().start().resume(); assertTrue(covered(x, "Entra")); assertEquals(2, Fake.repeats)
        // Un rifiuto non apre e non insiste; una richiesta sostituita non vale più.
        no(); assertTrue(covered(x, "Entra")); k.pause().stop(); k.restart().start().resume(); assertEquals(2, Fake.repeats)
        touch(x, "Sblocca"); assertEquals(3, Fake.repeats); val old = Fake.who!!; touch(x, "Sblocca")
        old.onAuthenticationSucceeded(null); assertTrue(covered(x, "Entra")); yes(); assertFalse(covered(x, "Entra"))
    }
    /** "Back" floats: the subject starts below it and scrolls away with the mail, the button stays. */
    @Test fun d_back_floats() {
        enter(); val y = openUp(list().get(), "Fattura di dicembre"); val all = views(y.window.decorView).toList()
        fun top(x: View) = IntArray(2).also { x.getLocationInWindow(it) }[1]
        val button = all.first { it.contentDescription == "Indietro" && it.isSeen() }; val title = all.first { it is TextView && it.text.contains("Fattura di dicembre") && it.isSeen() }
        val scroll = generateSequence(title.parent) { it.parent }.first { it is android.widget.ScrollView } as View
        assertTrue(top(title) + title.paddingTop >= top(button) + button.height); assertFalse(generateSequence(button.parent) { it.parent }.any { it === scroll })
        val before = top(button); val was = top(title); scroll.scrollY = 40; assertEquals(before, top(button)); if (scroll.scrollY > 0) assertTrue(top(title) < was)
        foto(y, "4-indietro")
    }
    @Test @Config(shadows = [Fake::class]) fun m_notice_is_covered() {
        withLock(); Store.signIn(c, "__Host-posta=finto"); val k = Robolectric.buildActivity(MainActivity::class.java).setup(); val x = k.get()
        k.pause(); k.newIntent(Intent(c, MainActivity::class.java).putExtra("apri", "/?open=a.1.2")); k.resume(); assertTrue(c(x, "Posta è bloccata")); assertFalse(c(x, "Posta in arrivo"))
        val y = Robolectric.buildActivity(Reading::class.java, Shadows.shadowOf(x).nextStartedActivity).setup().get(); assertTrue(covered(y, "Archivia"))
    }
    @Test @Config(shadows = [Fake::class]) fun n_without_lock_display() {
        withLock(false); assertFalse(covered(Robolectric.buildActivity(MainActivity::class.java).setup().get(), "Entra"))
        Store.of(c).edit().putBoolean("blocco", true).commit(); Shadows.shadowOf(c.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(false)
        assertFalse(covered(Robolectric.buildActivity(MainActivity::class.java).setup().get(), "Entra")); assertEquals(0, Fake.repeats)
    }
    @Test @Config(shadows = [Fake::class], sdk = [29, 35]) fun o_settings_protected() {
        val label = "Chiedi impronta o volto per aprire Posta"
        withLock(); Store.signIn(c, "__Host-posta=finto"); Mail.io = JSONObject().put("hasPassword", true).put("preferences", JSONObject())
        val x = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.SECURITY)).setup().get()
        assertTrue(covered(x, label)); no(); assertTrue(covered(x, label)); touch(x, "Sblocca"); yes(); assertFalse(covered(x, label))
        // L'interruttore cambia solo dopo la verifica, in tutti e due i versi.
        fun takeOff() = lookFor(x, label).first { it is CompoundButton } as CompoundButton
        takeOff().performClick(); assertTrue(Store.lock(c)); no(); assertTrue(Store.lock(c)); assertTrue(takeOff().isChecked)
        takeOff().performClick(); yes(); assertFalse(Store.lock(c)); assertFalse(takeOff().isChecked)
        takeOff().performClick(); no(); assertFalse(Store.lock(c)); takeOff().performClick(); yes(); assertTrue(Store.lock(c))
        if (android.os.Build.VERSION.SDK_INT < 33) assertTrue(x.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0)
    }
    @Test fun q_tab_settings() {
        enter(); list(); preference("alwaysShowImages", false); Mail.forgetIt(c)
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get(); waitFor("aspetto") { c(i, "Dimensione del testo") }
        section(i, "Elenco"); assertTrue(c(i, "Foto dei mittenti") && c(i, "Scorri a destra") && !c(i, "AMOLED")); foto(i, "20-elenco"); section(i, "Scrittura"); assertTrue(c(i, "Firma") && c(i, "Dopo “Invia” aspetta")); foto(i, "20-scrittura"); section(i, "Filtri"); assertTrue(c(i, "Posta smart")); foto(i, "20-filtri")
        section(i, "Lettura"); waitFor("domini") { c(i, "Nessuno: le immagini restano bloccate") }; foto(i, "20-lettura")
        val d = views(i.window.decorView).first { it.contentDescription == "Dominio da ammettere" } as EditText; d.setText("Negozio.example.com"); written(i, "Aggiungi"); waitFor("aggiunto") { c(i, "Togli negozio.example.com") }
        assertEquals("negozio.example.com", Api.listing(c, "/api/image-domains")[0].getString("domain")); touch(i, "Togli negozio.example.com"); waitFor("tolto") { c(i, "Nessuno: le immagini") }
        section(i, "Notifiche"); foto(i, "21-notifiche"); section(i, "Sicurezza"); waitFor("sicurezza") { still(i) && c(i, "questo") && c(i, "Attività recente") }; assertTrue(c(i, "Non attiva: chi scopre")); foto(i, "22-sicurezza")
        touch(i, "Attiva"); thread.idle(); fields(i).first { it.contentDescription == "La tua password" }.setText("una-password-lunga"); touch(i, "Continua"); waitFor("qr") { c(i, "Oppure copia lì questo codice:") }; foto(i, "23-due-passaggi"); touch(i, "Annulla")
        section(i, "Assistenti"); waitFor("assistenti") { c(i, "Collega un assistente") }; touch(i, "Collega un assistente"); foto(i, "24-assistente")
        fields(i).first { it.contentDescription == "La tua password di Posta" }.setText("una-password-lunga"); touch(i, "Crea la chiave"); waitFor("chiave") { c(i, "Fatto. Copia la chiave adesso") }; foto(i, "25-chiave"); touch(i, "L'ho copiata"); waitFor("in elenco") { c(i, "Claude") && c(i, "Preparare bozze") }
    }
    @Test fun r_calendar() {
        enter(); val x = list().get(); touch(x, "Cartelle"); touch(x, "Calendario"); waitFor("eventi") { c(x, "Ferie di Natale") }; foto(x, "30-calendario")
        val monthOf = views(x.window.decorView).filterIsInstance<TextView>().first { Regex("\\p{L}+ 20\\d\\d").matches(it.text) }; assertEquals("mese tagliato", 0, monthOf.layout.getEllipsisCount(0))
        touch(x, "Nuovo evento"); thread.idle(); foto(x, "31-evento"); touch(x, "Salva"); assertTrue(Shadows.shadowOf(x).let { c(x, "Dai un titolo") })
        fields(x)[0].setText("Dentista"); touch(x, "Salva"); waitFor("creato") { fields(x).isEmpty() && c(x, "Dentista") }
        touch(x, "Settimana"); waitFor("settimana") { still(x) }; foto(x, "32-settimana"); touch(x, "Elenco"); waitFor("elenco") { c(x, "Dentista") }; foto(x, "33-elenco")
        touch(x, "Dentista"); thread.idle(); foto(x, "34-dettaglio"); touch(x, "Elimina"); thread.idle(); written(x, "Elimina"); waitFor("tolto") { !c(x, "Dentista") }
        touch(x, "Mese"); touch(x, "Gestisci i calendari"); waitFor("fonti") { c(x, "Feste") && c(x, "Ufficio") }; foto(x, "35-calendari")
    }
    @Test fun s_uscita() {
        enter(); list(); preference("signature", "")
        val w = Robolectric.buildActivity(Compose::class.java, Intent().putExtra("mailto", "mailto:luca@example.com?subject=Per%20domani&body=Ciao")).setup().get(); waitFor("pronto") { lookFor(w, "Invia").first().isEnabled }
        touch(w, "Programma l'invio"); foto(w, "43-programma"); touch(w, "Domani mattina"); thread.idle(); touch(w, "No, invia e basta"); waitFor("programmato") { w.isFinishing }
        assertEquals("Per domani", Api.listing(c, "/api/outbox").single().getString("subject"))
        Mail.forgetIt(c); val x = list().get(); waitFor("in uscita") { Mail.outbox.isNotEmpty() }; touch(x, "Cartelle"); foto(x, "40-cartelle"); touch(x, "Posta in uscita"); waitFor("foglio") { c(x, "Per domani") }; foto(x, "41-uscita")
        touch(x, "Ferma e modifica"); waitFor("scrittura") { Shadows.shadowOf(x).peekNextStartedActivity() != null }
        val s = Robolectric.buildActivity(Compose::class.java, Shadows.shadowOf(x).nextStartedActivity).setup().get(); waitFor("bozza") { lookFor(s, "Invia").first().isEnabled }; assertEquals("Per domani", fields(s).first { "domani" in it.text }.text.toString()); assertTrue(Api.listing(c, "/api/outbox").isEmpty()); foto(s, "42-scrivi")
    }
    @Test fun t_subscriptions_e_virus() {
        enter(); val x = list().get(); touch(x, "Cartelle"); touch(x, "Iscrizioni"); waitFor("newsletter") { c(x, "Negozio") && c(x, "Disiscriviti") && still(x) }; foto(x, "50-iscrizioni")
        val y = openUp(list().get(), "Offerte"); val titles = listOf("Non ho trovato niente di sospetto", "Fai attenzione", "Questo messaggio è pericoloso")
        // The check starts by itself and colours the shield; orange or red also open the outcome, which a tap opens and closes.
        fun shield() = views(y.window.decorView).firstOrNull { it is ImageButton && it.contentDescription?.toString() in titles }
        waitFor("controllo da solo", 100) { shield() != null }; foto(y, "51-virus"); val heading = shield()!!.contentDescription.toString(); fun isOpen() = views(y.window.decorView).any { it is TextView && it.isSeen() && it.text.toString() == heading }
        assertEquals("aperto da solo se arancione o rosso", heading != titles[0], isOpen()); val before = isOpen(); shield()!!.performClick(); thread.idle(); assertEquals(!before, isOpen()); foto(y, "52-esito"); assertFalse(c(y, "Controllo non riuscito"))
    }
    @Test fun w_invoice_e_all_the_attachments() {
        enter(); val y = openUp(list().get(), "Documenti: 12/2026"); assertTrue(c(y, "Scarica tutti (2)")); foto(y, "53-allegati")
        touch(y, "IT01234567890_00001.xml"); waitFor("fattura") { c(y, "Chi vende") && still(y) }; assertTrue(c(y, "Totali")); foto(y, "54-fattura"); touch(y, "Chiudi"); thread.idle()
        val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get(); waitFor("preferenze") { c(i, "Tema") }; section(i, "Lettura"); waitFor("scelte") { c(i, "Salva gli allegati in") }
        fun lit(t: String) = (lookFor(i, t).first { it is CompoundButton } as CompoundButton).isChecked
        assertTrue(lit("PDF")); for (t in listOf("Word, Excel", "Programmi e app", "Archivi (")) assertFalse(t, lit(t)); foto(i, "55-scaricati")
        touch(i, "Download"); assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, Shadows.shadowOf(i).nextStartedActivity.action)
    }
    @Test fun w_pixel_in_the_app() {
        enter(); list(); fun openHotel(): Reading { Mail.readOnes.clear(); val r = MailRef(Api.obj(c, "GET", "/api/messages?accountId=${Mail.mailboxes[0].id}&folder=Viaggi").getJSONArray("messages").getJSONObject(0)); return Robolectric.buildActivity(Reading::class.java, Intent().putExtra("rif", r.json().toString())).setup().get().also { y -> waitFor("letto") { c(y, "La tua prenotazione") && still(y) } } }
        preference("alwaysShowImages", false); fun info(y: Reading) { touch(y, "Pixel di tracciamento"); thread.idle() }
        val z = openHotel(); info(z); assertTrue(c(z, "Pixel di tracciamento bloccato")); touch(z, "Sempre a hotel@example.com"); waitFor("permesso") { still(z) && Mail.readOnes.values.any { it.optJSONObject("trackers")?.str("allowedBy") == "hotel@example.com" } }
        info(z); touch(z, "Blocca di nuovo hotel@example.com"); waitFor("di nuovo fermo") { still(z) && Mail.readOnes.values.any { it.optJSONObject("trackers")?.optBoolean("blocked") == true } }
        // Quello che non si riconosce prima si scopre dopo averlo scaricato: lo si dice.
        preference("alwaysShowImages", true); val y = openHotel(); info(y); assertTrue(c(y, "Un pixel di tracciamento è passato")); assertTrue(c(y, "Pixel di tracciamento bloccato")); foto(y, "70-pixel"); preference("alwaysShowImages", false)
    }
    @Test fun x_sign_in_from_the_browser() {
        enter(); val own = Store.signIn(c); val m = Robolectric.buildActivity(MainActivity::class.java).create().get(); FromTheBrowser.go(m)
        fun codeOf(): String { val u = generateSequence { Shadows.shadowOf(m).nextStartedActivity }.first { "?app=" in it.dataString.orEmpty() }.dataString!!; Store.signIn(c, own); return Api.obj(c, "POST", "/auth/app/code", JSONObject().put("challenge", u.substringAfter("?app="))).getString("code") }
        fun comeBack(k: String) = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("it.posta.app:/accesso?code=$k"))).setup().get()
        val k = codeOf(); Store.signIn(c, ""); val x = comeBack(k); waitFor("entrata") { c(x, "Fattura di dicembre") }; assertNotEquals(own, Store.signIn(c))
        // Un codice arrivato senza averlo chiesto da qui non fa niente.
        val moreOf = JSONObject().put("challenge", FromTheBrowser.fingerprint("altro")); val z = Api.obj(c, "POST", "/auth/app/code", moreOf).getString("code"); Store.signIn(c, ""); Mail.forgetIt(c); val q = comeBack(z); thread.idle(); Thread.sleep(500); thread.idle(); assertNull(Store.signIn(c)); assertTrue(c(q, "Entra"))
    }
    @Test fun u_formatting() {
        enter(); val x = list().get(); val e = Editore(x.v)
        for (h in listOf("<p>Ciao <b>Luca</b> e <i>Anna</i></p>", "<ul><li>uno</li><li>due</li></ul>", "<ol><li>uno</li><li>due</li></ol>", "<p>vedi <a href=\"https://example.com/x?a=1&amp;b=2\">qui</a></p>")) { e.openUp(h); val one = e.html(); for (t in Regex("<(b|i|ul|ol|li|a)[ >]").findAll(h)) assertTrue("$h -> $one", t.value.dropLast(1) in one); e.openUp(one); assertEquals(one, e.html()) }
        e.setText("a <script> & b"); assertTrue(e.html(), "&lt;script&gt; &amp; b" in e.html())
        e.setText("prova"); e.setSelection(0, 5); e.change(Editore.Tick.BOLDFACE); assertTrue(e.html(), "<b>prova</b>" in e.html()); e.change(Editore.Tick.BOLDFACE); assertFalse("<b>" in e.html())
    }
    @Test fun v_mailboxes() {
        enter(); val x = list().get(); touch(x, "Cartelle"); Mailboxes(x) {}; thread.idle(); waitFor("caselle") { c(x, "Casa") }; foto(x, "60-caselle")
        touch(x, "Aggiungi casella"); thread.idle(); foto(x, "61-nuova"); assertTrue(c(x, "Outlook e Hotmail")); whole(x, "Gmail")
    }
    @Test fun y_spam() {
        enter(); val x = list().get(); fun which() = Mail.messages.first { it.subjectLine == "Messaggio vecchio 6" }
        assertTrue(which().seemsSpam); assertEquals(1, Mail.messages.count { it.seemsSpam })
        val l = views(x.window.decorView).first { it is ListView } as ListView; l.setSelection(mailRow(x, "Messaggio vecchio 6")); foto(x, "80-elenco-spam"); assertTrue(c(x, "Sembra spam"))
        val y = openUp(x, "Messaggio vecchio 6"); waitFor("avviso", 5) { c(y, "Sembra spam.") }; assertTrue(c(y, "È spam")); foto(y, "81-sembra-spam")
        // Senza l'elenco delle cartelle il pulsante c'è lo stesso.
        val noteList = Mail.mailboxes[0].folders; Mail.mailboxes[0].folders = null; assertTrue(c(openUp(x, "Messaggio vecchio 6"), "È spam")); Mail.mailboxes[0].folders = noteList
        touch(y, "Non è spam"); waitFor("tolto") { still(y) && !c(y, "Sembra spam.") && c(y, "Testo di prova") }
        val i = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.FILTERS)).setup().get()
        waitFor("impostazioni") { c(i, "Messaggi imparati: 0 di spam") }; foto(i, "82-impostazioni-spam")
        touch(i, "Impara dalla posta che ho già"); waitFor("imparato", 40) { c(i, "Messaggi imparati: 1 di spam") }
    }
    /** Starred: the mark, the number in sight, the unified list, a rule and its removal. */
    @Test fun za_starred() {
        enter(); val x = list().get(); fun that() = Mail.messages.first { it.subjectLine == "Fattura di dicembre" }
        val r = Row(that(), listOf(that()), listOf(that())); if (!r.star) Actions.star(x, r, true); waitFor("contrassegnata") { Actions.inRunning == 0 && that().star }
        touch(x, "Cartelle"); written(x, "Contrassegnate"); waitFor("contrassegnate") { Mail.place.folder == Where.STARS && Mail.messages.any { it.subjectLine == "Fattura di dicembre" } && still(x) }; assertTrue(Mail.messages.all { it.star }); foto(x, "95-contrassegnate")
        touch(x, "Contrassegna da sola le mail con certe parole"); val i = Robolectric.buildActivity(SettingsScreen::class.java, Shadows.shadowOf(x).nextStartedActivity).setup().get(); waitFor("regole") { c(i, "Salva la regola") }
        fields(i).first { it.hint?.toString() == "Parola o frase" }.setText("preventivo"); touch(i, "Salva la regola"); waitFor("regola") { Api.listing(c, "/api/star-rules").size == 1 && c(i, "Togli questa regola") }; foto(i, "96-regole")
        touch(i, "Togli questa regola"); thread.idle(); waitFor("tolta") { Api.listing(c, "/api/star-rules").isEmpty() }
        Actions.star(x, Row(r.head.copy(star = true), r.thread, r.members), false); waitFor("tolto") { Actions.inRunning == 0 }
    }
    /** Reading everything asks twice, and only the second yes does it. */
    @Test fun zb_everything_read() {
        enter(); val before = list().get()
        // The button is there only with something to read, and the tests before this one may have read everything.
        Mail.messages.first().let { m -> Actions.read(before, Row(m, listOf(m), listOf(m)), false) }; waitFor("da leggere") { Actions.inRunning == 0 && Mail.messages.any { !it.read } }
        val x = list().get(); waitFor("tasto") { c(x, "Segna tutto come letto") }; touch(x, "Segna tutto come letto"); assertTrue(c(x, "Segnare tutto come letto?")); written(x, "Segna letti"); waitFor("seconda domanda") { c(x, "Confermi di nuovo?") }; foto(x, "97-conferma")
        written(x, "Annulla"); thread.idle(); assertFalse(c(x, "Confermi di nuovo?")); assertTrue(Mail.messages.any { !it.read })
        // Il titolo apre i modi di vedere l'elenco.
        touch(x, "Posta in arrivo"); waitFor("viste") { c(x, "Elenco semplice") && c(x, "Da leggere") }; foto(x, "98-viste")
    }
    /** The shared entries go below the mailboxes when chosen in the settings. */
    @Test fun zf_spot_del_menu() {
        enter(); val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get(); waitFor("preferenze") { c(i, "Tema") }; section(i, "Elenco"); waitFor("menu") { c(i, "Sotto le caselle") }; touch(i, "Sotto le caselle"); foto(i, "101-menu"); assertTrue(Store.menuBelow(c))
        val x = list().get(); touch(x, "Cartelle"); thread.idle(); val t = views(x.window.decorView).filter { it is TextView && it.isSeen() }.map { (it as TextView).text.toString() }.toList(); foto(x, "102-menu-sotto")
        Store.of(c).edit().remove("menuSotto").commit(); assertTrue(t.lastIndexOf("Contrassegnate") > t.lastIndexOf("Spam"))
    }
    @Test fun zc_pixel_sent() {
        enter(); val x = list().get(); touch(x, "Cartelle"); written(x, "Pixel di lettura"); waitFor("pixel") { c(x, "Le mail che hai inviato chiedendo di sapere") && still(x) }; foto(x, "99-pixel")
    }
    /** The very message opens, from the address the server gives; what the server doesn't find is searched for. */
    @Test fun zd_pixel_opens_the_message() {
        enter(); val x = list().get(); val m = Mail.messages.first(); val sent = JSONObject().put("accountId", m.mailRef.mailbox).put("messageId", "<nessuna@example.com>").put("subject", "Mai seguita")
        x.showSent(sent); waitFor("ricerca") { Mail.place.search == "Mai seguita" }
        val gone = Shadows.shadowOf(x); while (gone.nextStartedActivity != null) Unit
        x.go(android.net.Uri.parse("https://x/mail/${m.mailRef.mailbox}/Posta%2FInviata?open=${m.mailRef.mailbox}.12.7"))
        val r = JSONObject(gone.nextStartedActivity.getStringExtra("rif")!!); assertEquals("Posta/Inviata", r.getString("folder")); assertEquals(7L, r.getLong("uid"))
    }
    @Test fun zg_search_in_one_mailbox() {
        enter(); val x = list().get(); val own = Mail.mailboxes
        fun field() = fields(x).first()
        fun rest() = thread.idleFor(java.time.Duration.ofMillis(400))
        try {
            // With only one there is nothing to choose.
            touch(x, "Cerca"); rest(); assertFalse(c(x, "Casella"))
            Mail.mailboxes = own + Mailbox(JSONObject(own[0].store.toString()).put("id", "altra").put("name", "Lavoro").put("email", "lavoro@example.com").put("color", "#e11d48"))
            field().setText("cena"); rest(); touch(x, "Casella"); rest(); assertEquals("cena casella:", field().text.toString())
            assertTrue(c(x, "Lavoro") && c(x, own[0].email)); foto(x, "95-cerca-casella")
            field().setText("cena casella:lav"); rest(); assertFalse(c(x, own[0].email))
            field().setText("cena casella:"); rest(); touch(x, own[0].email); rest()
            assertEquals("cena casella:${own[0].email} ", field().text.toString()); assertTrue(c(x, "Casella: ${own[0].label}")); foto(x, "96-casella-scelta")
            field().onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); rest()
            waitFor("trovati") { Mail.place.search == "cena casella:${own[0].email}" && Mail.messages.isNotEmpty() && Mail.messages.all { "cena" in it.subjectLine.lowercase() } }
        } finally { Mail.mailboxes = own }
    }
    /** Text size and theme changed in the settings reach a screen that was already open. */
    @Test fun zd_look_resumed() {
        enter(); val e = list(); val before = e.get().resources.configuration.fontScale; val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get(); waitFor("aspetto") { c(i, "Dimensione del testo") }
        written(i, "Massimo"); assertEquals(1.3f, Store.sizeOf(c)); val y = Robolectric.buildActivity(MainActivity::class.java).setup().get(); assertEquals(before * 1.3f, y.resources.configuration.fontScale, .01f)
        e.pause().resume(); thread.idle(); assertTrue("l'elenco già aperto si rifà", e.get().isChangingConfigurations || e.get().resources.configuration.fontScale > before); Store.of(c).edit().remove("dimensione").commit()
    }
    /** The server's manager turns on Google and Microsoft from here. */
    @Test fun zc_two_fingers() {
        val c = Robolectric.buildActivity(android.app.Activity::class.java).setup().get(); var stopped = false
        val inner = object : android.widget.FrameLayout(c) { override fun requestDisallowInterceptTouchEvent(yes: Boolean) { stopped = yes } }
        val p = Page(c) {}; inner.addView(p)
        fun tap(fingers: Int) = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_MOVE, fingers, Array(fingers) { i -> android.view.MotionEvent.PointerProperties().apply { id = i } }, Array(fingers) { i -> android.view.MotionEvent.PointerCoords().apply { x = 10f * i; y = 10f } }, 0, 0, 1f, 1f, 0, 0, 0, 0)
        p.onTouchEvent(tap(1)); if (stopped) throw AssertionError("un dito scorre la pagina")
        p.onTouchEvent(tap(2)); if (!stopped) throw AssertionError("due dita ingrandiscono la mail")
    }
    @Test fun zd_stash() {
        fun inspect(b: Boolean, s: String) { if (!b) throw AssertionError(s) }
        fun j(s: String) = org.json.JSONObject(s)
        inspect(Stash.keepable(j("{\"html\":\"x\"}")) && Stash.keepable(j("{\"remoteContentBlocked\":2,\"remoteContentLoaded\":true}")), "scorta: si tiene")
        for (s in listOf("{\"reads\":{}}", "{\"snoozedUntil\":\"2026-01-01T00:00:00Z\"}", "{\"draft\":true}", "{\"spam\":[\"x\"]}", "{\"remoteContentBlocked\":1}")) inspect(!Stash.keepable(j(s)), "scorta: non si tiene $s")
        inspect(Stash.wholeOne(j("{\"errors\":[],\"pending\":[]}")) && !Stash.wholeOne(j("{\"stale\":true}")) && !Stash.wholeOne(j("{\"pending\":[\"a\"]}")) && !Stash.wholeOne(j("{\"errors\":[{}]}")), "scorta: elenchi interi")
    }
    @Test fun ze_sign_ins() {
        enter(); val i = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.SIGN_INS)).setup().get(); waitFor("accessi") { c(i, "Google (Gmail e calendari)") && c(i, "Da configurare") }
        touch(i, "Configura"); waitFor("passi") { c(i, "Carica il file JSON") }; foto(i, "100-accessi")
    }
    /** A finger turns the sections, and stops at the ends; whoever doesn't run the server finds only the updates in the last one. */
    @Test fun zg_turning_sections() {
        enter(); list(); val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get(); waitFor("aspetto") { c(i, "Dimensione del testo") }
        assertFalse(c(i, "Cerca aggiornamenti"))
        val p = views(i.window.decorView).first { it is SidePages } as SidePages; val wide = p.width.toFloat(); assertTrue(wide > 0)
        fun open(t: String) = views(i.window.decorView).any { x -> x.isSelected && x.contentDescription.let { it == t || it?.startsWith("$t. ") == true } }
        var clock = android.os.SystemClock.uptimeMillis()
        /** From x to x, on the head of the page, where nothing else is moved sideways. */
        fun drag(from: Float, to: Float, down: Float = 0f, lift: Boolean = true) {
            val start = clock
            fun touchIt(what: Int, x: Float, y: Float) { val e = android.view.MotionEvent.obtain(start, clock, what, x, y, 0); p.dispatchTouchEvent(e); e.recycle(); clock += 40 }
            touchIt(android.view.MotionEvent.ACTION_DOWN, from, 30f); for (n in 1..10) touchIt(android.view.MotionEvent.ACTION_MOVE, from + (to - from) * n / 10, 30f + down * n / 10)
            if (lift) { clock += 400; touchIt(android.view.MotionEvent.ACTION_MOVE, to, 30f + down); touchIt(android.view.MotionEvent.ACTION_UP, to, 30f + down); thread.idleFor(java.time.Duration.ofMillis(600)) }
        }
        drag(wide * .2f, wide * .9f); assertTrue("prima di Aspetto non c'è niente", open("Aspetto"))
        drag(wide * .9f, wide * .85f); assertTrue("una spinta piccola torna indietro", open("Aspetto"))
        drag(wide * .5f, wide * .3f, 200f); assertTrue("in giù non cambia sezione", open("Aspetto"))
        drag(wide * .9f, wide * .4f, lift = false); foto(i, "104-scorri"); assertTrue("si vede dove porta", views(p).any { it is TextView && it.text.toString() == "Elenco" })
        val e = android.view.MotionEvent.obtain(clock, clock, android.view.MotionEvent.ACTION_CANCEL, 0f, 0f, 0); p.dispatchTouchEvent(e); e.recycle(); thread.idleFor(java.time.Duration.ofMillis(600)); assertTrue("annullato", open("Aspetto"))
        drag(wide * .9f, wide * .1f); assertTrue("avanti", open("Elenco") && c(i, "Foto dei mittenti")); drag(wide * .1f, wide * .9f); assertTrue("indietro", open("Aspetto"))
        section(i, "Accessi e aggiornamenti"); assertTrue(c(i, "Cerca aggiornamenti")); waitFor("accessi") { c(i, "Google (Gmail e calendari)") }; foto(i, "105-aggiornamenti")
        drag(wide * .9f, wide * .1f); assertTrue("dopo l'ultima non c'è niente", open("Accessi e aggiornamenti"))
        Mail.io!!.put("manager", false); val y = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.SIGN_INS)).setup().get(); thread.idle()
        assertTrue(c(y, "Cerca aggiornamenti") && c(y, "La versione che hai e come aggiornarla")); assertFalse(c(y, "Google (Gmail e calendari)") || c(y, "Utenti")); foto(y, "106-solo-aggiornamenti")
        Mail.forgetIt(c)
    }
    /** The people on the server: who is there, an invitation, the limits. */
    @Test fun zf_users() {
        enter(); val i = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.USERS)).setup().get(); waitFor("utenti") { c(i, "Invita qualcuno") && c(i, "Proprietario") && c(i, "1 persona") }
        thread.idleFor(java.time.Duration.ofSeconds(2)); foto(i, "101-utenti")
        touch(i, "Invita qualcuno"); fields(i).first { it.contentDescription == "Per chi è (solo per ricordartelo)" }.setText("Marco"); touch(i, "Crea l'invito"); waitFor("invito") { c(i, "Manda questo collegamento a chi vuoi invitare") }; foto(i, "102-invito")
        touch(i, "Fatto"); thread.idleFor(java.time.Duration.ofSeconds(1)); waitFor("in attesa") { c(i, "Marco") }
        touch(i, "Cambia"); fields(i).first { it.contentDescription == "Messaggi al giorno" }.setText("150"); foto(i, "103-limiti"); touch(i, "Salva i limiti")
        // On the screen too: until the answer is there, the next touch does nothing on purpose.
        waitFor("limiti") { Api.obj(c, "GET", "/api/users").getJSONObject("limits").getInt("sends") == 150 && !c(i, "Salva i limiti") && views(i.window.decorView).any { it is TextView && it !is EditText && it.isSeen() && it.text.toString() == "150" } }; assertEquals(5, Api.obj(c, "GET", "/api/users").getJSONObject("limits").getInt("accounts"))
        touch(i, "Togli l'invito, Marco"); waitFor("tolto") { !c(i, "Togli l'invito, Marco") }
        // Somebody comes in with an invitation (the session becomes theirs, so one signs in again), and is managed.
        val link = Api.obj(c, "POST", "/api/users/invites", JSONObject().put("note", "")).getString("url")
        Api.text(c, "POST", "/auth/invite/accept", JSONObject().put("code", link.substringAfter("#invito=")).put("username", "bruno").put("password", "un-altra-password-lunga")); enter(); Mail.forgetIt(c)
        val x = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra("scheda", SettingsScreen.USERS)).setup().get(); waitFor("bruno") { c(x, "bruno") && c(x, "2 persone") }
        thread.idleFor(java.time.Duration.ofSeconds(2)); touch(x, "bruno"); foto(x, "104-azioni"); touch(x, "Nomina gestore"); fields(x).first { it.contentDescription == "La tua password di Posta" }.setText("una-password-lunga"); foto(x, "105-gestore")
        written(x, "Nomina gestore"); waitFor("gestore") { c(x, "Gestore") }; thread.idleFor(java.time.Duration.ofSeconds(1)); foto(x, "106-due-utenti")
        touch(x, "bruno"); touch(x, "Elimina utente"); fields(x).first { it.contentDescription == "La tua password di Posta" }.setText("una-password-lunga"); written(x, "Elimina utente"); waitFor("eliminato") { thread.idleFor(java.time.Duration.ofMillis(400)); c(x, "1 persona") }
    }
    /** Con due caselle: menu, inviati di tutte, temi. Per ultima, perché la seconda casella resta. */
    @Test fun zz_two_mailboxes() {
        enter(); val una = Api.listing(c, "/api/accounts")[0]; val bring = una.getJSONObject("imap").getInt("port")
        fun s(p: Int) = JSONObject().put("host", "127.0.0.1").put("port", p).put("tls", "none").put("user", "anna@libero.it").put("password", "x")
        Api.text(c, "POST", "/api/accounts", JSONObject().put("name", "Libero").put("displayName", "Anna").put("email", "anna@libero.it").put("color", "#10b981").put("imap", s(bring)).put("smtp", s(bring - 1)).put("appendSent", true), 60_000)
        for (themeOf in listOf("light", "amoled", "darcula", "sepia")) {
            preference("theme", themeOf); Mail.forgetIt(c); Store.of(c).edit().putString("tema", themeOf).commit()
            val x = list().get(); waitFor("cartelle") { Mail.mailboxes.size == 2 && Mail.mailboxes.all { it.folders != null } }; foto(x, "90-elenco-$themeOf")
            touch(x, "Cartelle"); thread.idleFor(java.time.Duration.ofSeconds(1)); foto(x, "91-menu-$themeOf")
            // The arrow is small, what answers to the finger is not: its far edge opens the folders, not the mailbox.
            if (themeOf == "light") {
                val before = Mail.place; fun arrows(t: String) = views(x.window.decorView).filter { it.isSeen() && it.contentDescription?.toString() == t }.toList()
                fun onTheEdge(t: String) {
                    thread.idle()
                    val b = arrows(t).first(); val k = x.resources.displayMetrics.density; assertTrue("stretta: ${b.width / k} x ${b.height / k}", b.width >= 104 * k - 1 && b.height >= 56 * k - 1)
                    val r = b.parent as View; val at = android.os.SystemClock.uptimeMillis()
                    for (what in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) { val e = android.view.MotionEvent.obtain(at, at + 50, what, b.left + 4 * k, b.top + 6 * k, 0); r.dispatchTouchEvent(e); e.recycle() }
                    thread.idleFor(java.time.Duration.ofSeconds(1))
                }
                val closed = arrows("Mostra le cartelle").size; onTheEdge("Mostra le cartelle"); assertEquals(closed - 1, arrows("Mostra le cartelle").size); assertEquals(before, Mail.place); foto(x, "91-menu-aperta")
                onTheEdge("Nascondi le cartelle"); assertEquals(closed, arrows("Mostra le cartelle").size)
                // The menu drawn again just before the click arrives: the folders open all the same.
                val old = arrows("Mostra le cartelle").first(); MainActivity::class.java.getDeclaredMethod("drawFolders").run { isAccessible = true; invoke(x) }; assertFalse(old.isAttachedToWindow)
                old.performClick(); thread.idle(); assertEquals(closed - 1, arrows("Mostra le cartelle").size)
                onTheEdge("Nascondi le cartelle"); assertEquals(closed, arrows("Mostra le cartelle").size)
            }
            if (themeOf == "light") { touch(x, "Tutti gli inviati"); waitFor("inviati") { Mail.place.folder == Where.SENT && Mail.place.singleOne && Mail.messages.any { it.mailRef.folder == "Sent" } && still(x) }; assertTrue(Mail.messages.all { it.mailRef.folder == "Sent" }); foto(x, "92-inviati") }
            val i = Robolectric.buildActivity(SettingsScreen::class.java).setup().get(); waitFor("temi") { c(i, "AMOLED") }; foto(i, "93-aspetto-$themeOf"); whole(i, "AMOLED")
        }
        // The open message says which mailbox it is in, and its details give the whole date too.
        val y = openUp(list().get(), "Cena di sabato"); fun seen(t: String) = views(y.window.decorView).any { it is TextView && it.isSeen() && t in it.text }
        assertTrue("casella", seen("●  ")); assertFalse(seen("Casella\t")); foto(y, "94-casella")
        written(y, "a io"); assertTrue("dettagli", seen("Casella\t") && seen("Data\t")); assertFalse("una volta sola", seen("●  ")); foto(y, "95-dettagli")
        preference("theme", "system")
    }
    @Test fun p_first_startup() {
        Store.of(c).edit().clear().commit(); val x = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertTrue(x.isFinishing); assertEquals(SettingsScreen::class.java.name, Shadows.shadowOf(x).nextStartedActivity.component!!.className)
    }
}
