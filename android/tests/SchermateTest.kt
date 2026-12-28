package it.posta.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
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

/** Le schermate vere, collegate al server di prova (android/tests/server.mjs). POSTA_FOTO: dove lasciare le immagini. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SchermateTest {
    private val base = System.getenv("POSTA_SERVER")!!
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private val filo get() = Shadows.shadowOf(Looper.getMainLooper())

    private fun aspetta(cosa: String, s: Int = 20, f: () -> Boolean) {
        val fine = System.currentTimeMillis() + s * 1000
        while (System.currentTimeMillis() < fine) { filo.idle(); if (f()) return; Thread.sleep(30) }
        fail("non succede: $cosa. A schermo: " + aperte.filter { !it.isDestroyed }.joinToString(" / ") { a -> a.javaClass.simpleName + ": " + viste(a.window.decorView).filter { it is TextView && it.siVede() }.joinToString("|") { (it as TextView).text } })
    }
    private fun viste(v: View): Sequence<View> = sequenceOf(v) + if (v is ViewGroup) (0 until v.childCount).asSequence().flatMap { viste(v.getChildAt(it)) } else emptySequence()
    private fun View.siVede(): Boolean { var x: View? = this; while (x != null) { if (x.visibility != View.VISIBLE) return false; x = x.parent as? View }; return true }
    private fun trova(a: Activity, t: String) = viste(a.window.decorView).filter { it.siVede() && (it is TextView && t in it.text.toString() || it.contentDescription?.toString() == t) }.toList()
    private fun c(a: Activity, t: String) = trova(a, t).isNotEmpty()
    private fun tocca(a: Activity, t: String) { trova(a, t).firstNotNullOf { v -> generateSequence(v) { it.parent as? View }.firstOrNull { it.hasOnClickListeners() } }.performClick(); filo.idle() }
    /** Il riquadro non è rifilato da ciò che lo contiene. */
    private fun intero(a: Activity, nome: String) { if (System.getenv("POSTA_FOTO") == null) return; val x = viste(a.window.decorView).first { it.contentDescription == nome }; assertTrue("$nome rifilato", x.top >= 0 && x.bottom <= (x.parent as View).height) }
    /** Una password scritta non si deve mai leggere. */
    private fun coperte(a: Activity) = viste(a.window.decorView).filter { it is EditText && it.inputType and 0xfff == 0x81 }.forEach { assertTrue("password leggibile: ${it.contentDescription ?: (it as EditText).hint}", (it as EditText).transformationMethod is android.text.method.PasswordTransformationMethod) }
    private fun foto(a: Activity, nome: String) {
        coperte(a)
        val d = System.getenv("POSTA_FOTO") ?: return
        val v = a.window.decorView; val w = a.resources.displayMetrics.widthPixels; val h = a.resources.displayMetrics.heightPixels
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h); filo.idle()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(d, "$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    /** Fra più scritte uguali quella del foglio che sta sopra. */
    private fun scritta(a: Activity, t: String) { viste(a.window.decorView).filter { it.siVede() && it is TextView && it.text.toString() == t }.last().let { v -> generateSequence<View>(v) { it.parent as? View }.first { it.hasOnClickListeners() } }.performClick(); filo.idle() }
    private fun campi(a: Activity) = viste(a.window.decorView).filter { it is EditText && it.siVede() }.map { it as EditText }.toList()
    private fun fermo(a: Activity) = viste(a.window.decorView).none { it is ProgressBar && it.siVede() }
    private fun inCorso(n: Int) = Azioni::class.java.getDeclaredField("inCorso").run { isAccessible = true; set(null, n) }
    private fun collega() { val e = Rete.prova(base, null); Dati.di(c).edit().putString("indirizzo", base).putString("chiave", e.chiave).putBoolean("avvisi", false).commit() }
    private fun entra() { collega(); Dati.accesso(c, ""); Api.testo(c, "POST", "/auth/password/login", JSONObject().put("username", "anna").put("password", "una-password-lunga").put("code", "")); assertNotNull(Dati.accesso(c)) }
    private fun preferenza(k: String, v: Any) { val p = Api.ogg(c, "GET", "/api/me").getJSONObject("preferences").put(k, v); Api.testo(c, "PUT", "/api/preferences", p) }
    private val aperte = mutableListOf<Activity>()
    @Before fun prima() { RuntimeEnvironment.getApplication().registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(a: Activity, b: android.os.Bundle?) { aperte += a }
        override fun onActivityStarted(a: Activity) {}; override fun onActivityResumed(a: Activity) {}; override fun onActivityPaused(a: Activity) {}; override fun onActivityStopped(a: Activity) {}; override fun onActivitySaveInstanceState(a: Activity, b: android.os.Bundle) {}; override fun onActivityDestroyed(a: Activity) {} }); inCorso(0); Posta.dimentica(); Schermata.daDire = null; Schermata.aScrivere = false }
    private fun elenco(): org.robolectric.android.controller.ActivityController<MainActivity> { val x = Robolectric.buildActivity(MainActivity::class.java).setup(); aspetta("elenco") { c(x.get(), "Fattura di dicembre") && Posta.io != null && Posta.caselle.isNotEmpty() }; return x }
    private fun riga(x: MainActivity, oggetto: String): Int { val l = viste(x.window.decorView).first { it is ListView } as ListView; return (0 until l.adapter.count).first { (l.getItemAtPosition(it) as? Riga)?.testa?.oggetto?.contains(oggetto) == true } }
    private fun apri(x: MainActivity, oggetto: String): Lettura {
        val l = viste(x.window.decorView).first { it is ListView } as ListView; val n = riga(x, oggetto)
        l.performItemClick(null, n, n.toLong()); val i = Shadows.shadowOf(x).nextStartedActivity
        val y = Robolectric.buildActivity(Lettura::class.java, i).setup().get()
        aspetta("messaggio") { viste(y.window.decorView).none { it is ProgressBar } && Azioni.inCorso == 0 }; return y
    }

    @Test fun a_collegaEdEntra() {
        val i = Robolectric.buildActivity(Impostazioni::class.java).setup().get()
        (viste(i.window.decorView).first { it is EditText && it.siVede() } as EditText).setText(base)
        tocca(i, "Collega"); aspetta("impronta") { c(i, "Riconosci questo server?") }; foto(i, "1-certificato")
        tocca(i, "È il mio server, collega"); aspetta("collegato") { i.isFinishing }
        assertEquals(base, Dati.base(c)); assertNotNull(Dati.chiave(c))
        Dati.di(c).edit().putBoolean("avvisi", false).commit()
        val m = Robolectric.buildActivity(MainActivity::class.java, Shadows.shadowOf(i).nextStartedActivity).setup().get()
        // Quando arrivano i modi di entrare la scheda si ridisegna: i campi vanno presi dopo.
        aspetta("modi") { c(m, "Crea un utente") }
        val (nome, parola) = viste(m.window.decorView).filter { it is EditText && it.siVede() }.map { it as EditText }.toList()
        foto(m, "2-accesso")
        nome.setText("anna"); parola.setText("sbagliata"); tocca(m, "Entra"); aspetta("errore") { trova(m, "Entra").first().isEnabled }; assertNull(Dati.accesso(c))
        parola.setText("una-password-lunga"); tocca(m, "Entra"); aspetta("elenco") { c(m, "Fattura di dicembre") }
        assertTrue(Dati.accesso(c)!!.startsWith("__Host-posta="))
    }
    @Test fun b_elenco() {
        entra(); val x = elenco().get(); aspetta("fermo") { viste(x.window.decorView).none { it is ProgressBar && it.siVede() } }
        foto(x, "3-elenco")
        val l = viste(x.window.decorView).first { it is ListView } as ListView
        fun r() = l.getItemAtPosition(riga(x, "Cena di sabato")) as Riga
        // Le risposte in Inviati possono arrivare un attimo dopo.
        aspetta("conversazione") { r().filo.size == 3 }; val r = r()
        assertEquals(3, r.filo.size); assertEquals(2, r.membri.size)
        // Scorrendo arrivano le pagine dopo.
        aspetta("tutte le pagine") { l.setSelection(l.adapter.count - 1); foto(x, "3b-fondo"); Posta.cursore == null }
        assertEquals(75, Posta.messaggi.size)
        tocca(x, "Cartelle"); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(x, "4-cartelle"); assertTrue(c(x, "Viaggi")); assertTrue(c(x, "Spam"))
        tocca(x, "Bozze"); aspetta("bozze") { c(x, "Idee per il regalo") }
    }
    @Test fun c_lettura() {
        entra(); val x = elenco().get()
        val y = apri(x, "Cena di sabato"); foto(y, "5-lettura")
        val w = viste(y.window.decorView).first { it is WebView } as WebView
        assertFalse(w.settings.javaScriptEnabled); assertTrue(w.settings.blockNetworkLoads); assertFalse(w.settings.allowFileAccess)
        assertTrue("alle 20" in Shadows.shadowOf(w).lastLoadDataWithBaseURL.data)
        assertTrue(Posta.messaggi.filter { "Cena" in it.oggetto }.all { it.letto })
        assertTrue(c(apri(x, "Fattura"), "Fattura 2026-12.pdf"))
    }
    @Test fun d_immagini() {
        entra(); preferenza("alwaysShowImages", false); val x = elenco().get()
        val y = apri(x, "Offerte"); foto(y, "6-immagini")
        fun html() = Shadows.shadowOf(viste(y.window.decorView).first { it is WebView } as WebView).lastLoadDataWithBaseURL.data
        assertTrue(c(y, "Contenuti esterni bloccati (1)")); tocca(y, "Pixel di tracciamento"); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(y, "6c-pixel"); assertTrue(c(y, "Pixel di tracciamento bloccato (Amazon)")); assertTrue(c(y, "Sempre a news@negozio.example.com")); @Suppress("DEPRECATION") y.onBackPressed(); filo.idle(); assertFalse("data:image/png" in html())
        tocca(y, "Sempre, da tutti"); aspetta("immagini") { !c(y, "Contenuti esterni") && viste(y.window.decorView).any { it is WebView } }
        assertTrue(Posta.letti.values.any { it.optBoolean("remoteContentLoaded") }); assertFalse("awstrack" in html()); foto(y, "6b-sempre")
        assertTrue(Api.ogg(c, "GET", "/api/me").getJSONObject("preferences").getBoolean("alwaysShowImages"))
        // Nello spam restano bloccate anche così.
        val s = Api.ogg(c, "GET", "/api/messages?accountId=${Posta.caselle[0].id}&folder=Spam").getJSONArray("messages").getJSONObject(0)
        val z = Robolectric.buildActivity(Lettura::class.java, Intent().putExtra("rif", Rif(s).json().toString())).setup().get(); aspetta("spam") { c(z, "Contenuti esterni bloccati (1)") }
        assertFalse(c(z, "Sempre, da tutti"))
    }
    @Test fun e_azioni() {
        entra(); val ctrl = elenco(); val x = ctrl.get()
        val r = (viste(x.window.decorView).first { it is ListView } as ListView).getItemAtPosition(riga(x, "Messaggio vecchio 3")) as Riga
        Azioni.archivia(x, r); x.ridisegna(); assertTrue(Posta.messaggi.none { it.rif == r.testa.rif })
        aspetta("archiviato") { Azioni.inCorso == 0 && c(x, "Archiviato") }; foto(x, "7-annulla")
        tocca(x, "Annulla"); aspetta("tornato") { Posta.messaggi.any { it.oggetto == r.testa.oggetto } }
        // Se il server rifiuta, il messaggio torna al suo posto.
        val finto = Riga(r.testa.copy(rif = r.testa.rif.copy(validita = "1")), r.filo, listOf(r.testa.copy(rif = r.testa.rif.copy(validita = "1")))); Posta.messaggi = Posta.messaggi + finto.testa
        Azioni.elimina(x, finto); assertTrue(Posta.messaggi.none { it.rif.validita == "1" }); aspetta("rifiutato") { Azioni.inCorso == 0 }
    }
    @Test fun f_scrittura() {
        entra(); preferenza("signature", "Anna"); preferenza("undoSendSeconds", 0); val x = elenco().get(); val y = apri(x, "Fattura")
        tocca(y, "Rispondi"); val s = Robolectric.buildActivity(Scrivi::class.java, Shadows.shadowOf(y).nextStartedActivity).setup().get()
        aspetta("pronto") { trova(s, "Invia").first().isEnabled }
        val campi = campi(s)
        assertTrue("studio@example.com" in campi[0].text); assertEquals("Re: Fattura di dicembre", campi[1].text.toString()); assertTrue(campi[2].text.trimEnd().endsWith("Anna"))
        campi[2].text.insert(0, "Grazie <mille> & a presto"); foto(s, "8-risposta")
        tocca(s, "Pixel di lettura: Senza pixel"); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(s, "8c-tracciamento"); assertTrue(c(s, "Dice se e quando il messaggio viene aperto.")); tocca(s, "Pixel con messaggio sotto"); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(s, "8d-pixel-scelto")
        assertFalse(s.isFinishing); assertTrue(trova(s, "Pixel di lettura: Pixel con messaggio sotto").isNotEmpty()); tocca(s, "Invia"); aspetta("spedito") { s.isFinishing }
        aspetta("in Inviati") { Api.ogg(c, "GET", "/api/messages?accountId=${Posta.caselle[0].id}&folder=Sent&fresh=1").getJSONArray("messages").getJSONObject(0).getString("subject") == "Re: Fattura di dicembre" }
        val m = Rif(Api.ogg(c, "GET", "/api/messages?accountId=${Posta.caselle[0].id}&folder=Sent").getJSONArray("messages").getJSONObject(0)); val d = Api.ogg(c, "GET", "/api/message?" + m.chiesta)
        assertTrue(d.getString("html"), "Grazie &lt;mille&gt; &amp; a presto" in d.getString("html") && "in allegato la fattura" in d.getString("html") && "posta-avviso" in d.getString("html")); assertTrue(d.has("reads"))
    }
    @Test fun g_bozzaESalvataggio() {
        entra(); val b = elenco().get(); val id = Posta.caselle[0].id
        val j = Api.ogg(c, "GET", "/api/messages?accountId=$id&folder=Drafts").getJSONArray("messages").getJSONObject(0)
        val k = Robolectric.buildActivity(Scrivi::class.java, Intent().putExtra("bozza", Rif(j).json().toString())).setup(); val s = k.get(); aspetta("bozza") { trova(s, "Invia").first().isEnabled }
        val t = viste(s.window.decorView).filter { it is EditText && it.siVede() }.last() as EditText; assertEquals("Ciao Luca, pensavo a un libro.", t.text.toString()); t.append(" Che dici?")
        k.pause().stop()
        aspetta("salvato da solo") { Api.lista(c, "/api/autosaves").isNotEmpty() }
        val a = Api.ogg(c, "GET", "/api/autosaves/" + Api.lista(c, "/api/autosaves")[0].getString("id")); assertTrue(a.getString("html"), "<b>pensavo</b>" in a.getString("html") && "Che dici?" in a.getString("html"))
        k.restart().start().resume(); @Suppress("DEPRECATION") s.onBackPressed(); filo.idle()
        foto(s, "8b-chiudi"); assertTrue(c(s, "Salvare la bozza?")); scritta(s, "Salva bozza"); aspetta("bozza salvata") { s.isFinishing }
        aspetta("salvataggio tolto") { Api.lista(c, "/api/autosaves").isEmpty() }
        assertNotNull(b)
    }
    @Test fun h_impostazioniETemaScuro() {
        entra(); elenco()
        val i = Robolectric.buildActivity(Impostazioni::class.java).setup().get(); aspetta("preferenze") { c(i, "Tema") }; foto(i, "9-impostazioni"); tocca(i, "Lettura"); aspetta("lettura") { c(i, "Mostra sempre le immagini") }
        val s = trova(i, "Mostra sempre le immagini").first { it is CompoundButton } as CompoundButton; val prima = s.isChecked; s.isChecked = !prima
        aspetta("cambiata") { Api.ogg(c, "GET", "/api/me").getJSONObject("preferences").getBoolean("alwaysShowImages") == !prima }
        preferenza("theme", "dark"); Posta.dimentica(); Dati.di(c).edit().putString("tema", "dark").commit()
        val x = elenco().get(); assertTrue(x.v.col.scuro); foto(x, "10-scuro"); foto(apri(x, "Offerte"), "11-lettura-scura")
        preferenza("theme", "system")
    }
    /** Un'azione ancora in viaggio non deve far sembrare vuoto un elenco appena aperto. */
    @Test fun k_azioneInViaggio() { entra(); inCorso(1); val x = elenco().get(); assertFalse(c(x, "Qui non c’è niente")); inCorso(0) }
    @Test fun i_accessoScaduto() { entra(); val x = elenco().get(); Dati.accesso(c, "__Host-posta=finto"); Schermata.novita(); aspetta("fuori") { Dati.accesso(c) == null && Posta.messaggi.isEmpty() } }

    @Implements(android.hardware.biometrics.BiometricPrompt::class) class Finta {
        companion object { var chi: android.hardware.biometrics.BiometricPrompt.AuthenticationCallback? = null; var volte = 0 }
        @Implementation fun authenticate(s: android.os.CancellationSignal, e: java.util.concurrent.Executor, x: android.hardware.biometrics.BiometricPrompt.AuthenticationCallback) { chi = x; volte++ }
    }
    private fun passa(s: Long) = ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(s))
    private fun si() { Finta.chi!!.onAuthenticationSucceeded(null); filo.idle() }
    private fun no() { Finta.chi!!.onAuthenticationError(10, "no"); filo.idle() }
    private fun coperta(a: Activity, dentro: String): Boolean { val su = c(a, "Posta è bloccata"); assertEquals("contenuto visibile solo se scoperto", !su, c(a, dentro)); return su }
    private fun conBlocco(acceso: Boolean = true) {
        for ((k, v) in listOf("aperto" to false, "uscita" to 0L, "rifiuto" to -60_000L, "inCorso" to null, "chiesto" to 0L)) Blocco::class.java.getDeclaredField(k).run { isAccessible = true; set(null, v) }
        Finta.volte = 0; Finta.chi = null
        Shadows.shadowOf(c.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        Dati.di(c).edit().putString("indirizzo", "https://posta.example.com").putString("accesso", "").putBoolean("avvisi", false).putBoolean("blocco", acceso).commit(); passa(120)
    }
    @Test @Config(shadows = [Finta::class], sdk = [29, 30, 33, 35]) fun l_blocco() {
        conBlocco(); val k = Robolectric.buildActivity(MainActivity::class.java).setup(); val x = k.get()
        assertTrue(coperta(x, "Entra")); assertEquals(1, Finta.volte)
        // Una schermata del sistema in mezzo non fa ripetere la richiesta.
        k.pause().resume(); assertEquals(1, Finta.volte)
        si(); assertFalse(coperta(x, "Entra"))
        k.pause().stop(); passa(30); k.restart().start().resume(); assertFalse(coperta(x, "Entra")); assertEquals(1, Finta.volte)
        k.pause().stop(); passa(61); k.restart().start().resume(); assertTrue(coperta(x, "Entra")); assertEquals(2, Finta.volte)
        // Un rifiuto non apre e non insiste; una richiesta sostituita non vale più.
        no(); assertTrue(coperta(x, "Entra")); k.pause().stop(); k.restart().start().resume(); assertEquals(2, Finta.volte)
        tocca(x, "Sblocca"); assertEquals(3, Finta.volte); val vecchia = Finta.chi!!; tocca(x, "Sblocca")
        vecchia.onAuthenticationSucceeded(null); assertTrue(coperta(x, "Entra")); si(); assertFalse(coperta(x, "Entra"))
    }
    @Test @Config(shadows = [Finta::class]) fun m_avvisoCoperto() {
        conBlocco(); Dati.accesso(c, "__Host-posta=finto"); val k = Robolectric.buildActivity(MainActivity::class.java).setup(); val x = k.get()
        k.pause(); k.newIntent(Intent(c, MainActivity::class.java).putExtra("apri", "/?open=a.1.2")); k.resume(); assertTrue(c(x, "Posta è bloccata")); assertFalse(c(x, "Posta in arrivo"))
        val y = Robolectric.buildActivity(Lettura::class.java, Shadows.shadowOf(x).nextStartedActivity).setup().get(); assertTrue(coperta(y, "Archivia"))
    }
    @Test @Config(shadows = [Finta::class]) fun n_senzaBloccoSchermo() {
        conBlocco(false); assertFalse(coperta(Robolectric.buildActivity(MainActivity::class.java).setup().get(), "Entra"))
        Dati.di(c).edit().putBoolean("blocco", true).commit(); Shadows.shadowOf(c.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(false)
        assertFalse(coperta(Robolectric.buildActivity(MainActivity::class.java).setup().get(), "Entra")); assertEquals(0, Finta.volte)
    }
    @Test @Config(shadows = [Finta::class], sdk = [29, 35]) fun o_impostazioniProtette() {
        val nome = "Chiedi impronta o volto per aprire Posta"
        conBlocco(); Dati.accesso(c, "__Host-posta=finto"); Posta.io = JSONObject().put("hasPassword", true).put("preferences", JSONObject())
        val x = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "sicurezza")).setup().get()
        assertTrue(coperta(x, nome)); no(); assertTrue(coperta(x, nome)); tocca(x, "Sblocca"); si(); assertFalse(coperta(x, nome))
        // L'interruttore cambia solo dopo la verifica, in tutti e due i versi.
        fun leva() = trova(x, nome).first { it is CompoundButton } as CompoundButton
        leva().performClick(); assertTrue(Dati.blocco(c)); no(); assertTrue(Dati.blocco(c)); assertTrue(leva().isChecked)
        leva().performClick(); si(); assertFalse(Dati.blocco(c)); assertFalse(leva().isChecked)
        leva().performClick(); no(); assertFalse(Dati.blocco(c)); leva().performClick(); si(); assertTrue(Dati.blocco(c))
        if (android.os.Build.VERSION.SDK_INT < 33) assertTrue(x.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0)
    }
    @Test fun q_schedeImpostazioni() {
        entra(); elenco(); preferenza("alwaysShowImages", false); Posta.dimentica()
        val i = Robolectric.buildActivity(Impostazioni::class.java).setup().get(); aspetta("aspetto") { c(i, "Dimensione del testo") }
        tocca(i, "Lettura"); aspetta("domini") { c(i, "Nessuno: le immagini restano bloccate") }; foto(i, "20-posta")
        val d = viste(i.window.decorView).first { it.contentDescription == "Dominio da ammettere" } as EditText; d.setText("Negozio.example.com"); scritta(i, "Aggiungi"); aspetta("aggiunto") { c(i, "Togli negozio.example.com") }
        assertEquals("negozio.example.com", Api.lista(c, "/api/image-domains")[0].getString("domain")); tocca(i, "Togli negozio.example.com"); aspetta("tolto") { c(i, "Nessuno: le immagini") }
        tocca(i, "Notifiche"); foto(i, "21-notifiche"); tocca(i, "Sicurezza"); aspetta("sicurezza") { fermo(i) && c(i, "questo") && c(i, "Attività recente") }; assertTrue(c(i, "Non attiva: chi scopre")); foto(i, "22-sicurezza")
        tocca(i, "Attiva"); filo.idle(); campi(i).first { it.contentDescription == "La tua password" }.setText("una-password-lunga"); tocca(i, "Continua"); aspetta("qr") { c(i, "Oppure copia lì questo codice:") }; foto(i, "23-due-passaggi"); tocca(i, "Annulla")
        tocca(i, "Assistenti"); aspetta("assistenti") { c(i, "Collega un assistente") }; tocca(i, "Collega un assistente"); foto(i, "24-assistente")
        campi(i).first { it.contentDescription == "La tua password di Posta" }.setText("una-password-lunga"); tocca(i, "Crea la chiave"); aspetta("chiave") { c(i, "Fatto. Copia la chiave adesso") }; foto(i, "25-chiave"); tocca(i, "L'ho copiata"); aspetta("in elenco") { c(i, "Claude") && c(i, "Preparare bozze") }
    }
    @Test fun r_calendario() {
        entra(); val x = elenco().get(); tocca(x, "Cartelle"); tocca(x, "Calendario"); aspetta("eventi") { c(x, "Ferie di Natale") }; foto(x, "30-calendario")
        val mese = viste(x.window.decorView).filterIsInstance<TextView>().first { Regex("\\p{L}+ 20\\d\\d").matches(it.text) }; assertEquals("mese tagliato", 0, mese.layout.getEllipsisCount(0))
        tocca(x, "Nuovo evento"); filo.idle(); foto(x, "31-evento"); tocca(x, "Salva"); assertTrue(Shadows.shadowOf(x).let { c(x, "Dai un titolo") })
        campi(x)[0].setText("Dentista"); tocca(x, "Salva"); aspetta("creato") { c(x, "Dentista") && !c(x, "Nuovo evento\u0000") }
        tocca(x, "Settimana"); aspetta("settimana") { fermo(x) }; foto(x, "32-settimana"); tocca(x, "Elenco"); aspetta("elenco") { c(x, "Dentista") }; foto(x, "33-elenco")
        tocca(x, "Dentista"); filo.idle(); foto(x, "34-dettaglio"); tocca(x, "Elimina"); filo.idle(); scritta(x, "Elimina"); aspetta("tolto") { !c(x, "Dentista") }
        tocca(x, "Mese"); tocca(x, "Gestisci i calendari"); aspetta("fonti") { c(x, "Feste") && c(x, "Ufficio") }; foto(x, "35-calendari")
    }
    /** Moving, stretching and the form: what is sent is only what changed. */
    @Test fun ra_eventi() {
        fun ok(si: Boolean, che: String) = assertTrue(che, si)
        val g = java.time.LocalDate.of(2026, 12, 26)
        val z = java.time.ZoneId.systemDefault()
        fun ist(d: java.time.LocalDate, h: Int, mi: Int = 0) = d.atTime(h, mi).atZone(z).toInstant().toString()
        fun evento(da: String, a: String, intero: Boolean = false) = Evento(org.json.JSONObject().put("calendarId", "c").put("title", "x").put("start", da).put("end", a).put("allDay", intero).put("reminders", org.json.JSONArray(listOf(15))).put("guests", org.json.JSONArray(listOf(org.json.JSONObject().put("address", "anna@example.com").put("name", "Anna").put("state", "yes")))))
        val e = evento(ist(g, 9), ist(g, 10)); ok(Giorni.spostato(e, 1, 30) == (ist(g.plusDays(1), 9, 30) to ist(g.plusDays(1), 10, 30)), "spostato")
        ok(Giorni.allungato(e, 30).second == ist(g, 10, 30) && Giorni.allungato(e, -300).second == ist(g, 9, 15), "allungato, mai meno di un quarto d'ora")
        ok(Giorni.spostato(evento("2026-12-26", "2026-12-28", true), 3) == ("2026-12-29" to "2026-12-31"), "spostato intero")
        val com = Modulo.di(e); ok(com.json(com).let { !it.has("reminders") && !it.has("guests") }, "ciò che non cambia non parte")
        val j = com.copy(promemoria = listOf(5, 60), invitati = "", da = "k").json(com); ok(j.getJSONArray("reminders").length() == 2 && j.getJSONArray("guests").length() == 0 && j.getString("from") == "k", "promemoria e invitati")
        val q = Modulo.proposto(org.json.JSONObject().put("title", "Cena").put("start", ist(g, 20)).put("end", ist(g, 22)).put("allDay", false).put("location", "Da Anna"), "c", g.atTime(8, 0), listOf(15)); ok(q.titolo == "Cena" && q.dal == g && q.alleDa.hour == 20 && q.alleA.hour == 22 && q.luogo == "Da Anna" && q.promemoria == listOf(15), "proposto da una mail")
        ok(Modulo.proposto(org.json.JSONObject().put("title", "x"), "c", g.atTime(8, 0), emptyList()).let { it.dal == g && it.alleDa.hour == 9 }, "proposto senza giorno")
    }
    @Test fun s_uscita() {
        entra(); elenco(); preferenza("signature", "")
        val w = Robolectric.buildActivity(Scrivi::class.java, Intent().putExtra("mailto", "mailto:luca@example.com?subject=Per%20domani&body=Ciao")).setup().get(); aspetta("pronto") { trova(w, "Invia").first().isEnabled }
        tocca(w, "Programma l'invio"); foto(w, "43-programma"); tocca(w, "Domani mattina"); filo.idle(); aspetta("programmato") { w.isFinishing }
        assertEquals("Per domani", Api.lista(c, "/api/outbox").single().getString("subject"))
        Posta.dimentica(); val x = elenco().get(); aspetta("in uscita") { Posta.uscita.isNotEmpty() }; tocca(x, "Cartelle"); foto(x, "40-cartelle"); tocca(x, "Posta in uscita"); aspetta("foglio") { c(x, "Per domani") }; foto(x, "41-uscita")
        tocca(x, "Ferma e modifica"); aspetta("scrittura") { Shadows.shadowOf(x).peekNextStartedActivity() != null }
        val s = Robolectric.buildActivity(Scrivi::class.java, Shadows.shadowOf(x).nextStartedActivity).setup().get(); aspetta("bozza") { trova(s, "Invia").first().isEnabled }; assertEquals("Per domani", campi(s).first { "domani" in it.text }.text.toString()); assertTrue(Api.lista(c, "/api/outbox").isEmpty()); foto(s, "42-scrivi")
    }
    /** Durante l'attesa si può fermare, e il pixel scelto resta, oppure far partire subito. */
    @Test fun sb_inviaOra() {
        entra(); preferenza("signature", ""); preferenza("undoSendSeconds", 60); elenco()
        fun scrivi(i: Intent) = Robolectric.buildActivity(Scrivi::class.java, i).setup().get().also { w -> aspetta("pronto") { trova(w, "Invia").first().isEnabled } }
        val w = scrivi(Intent().putExtra("mailto", "mailto:luca@example.com?subject=Subito&body=Ciao")); tocca(w, "Pixel di lettura: Senza pixel"); filo.idle(); tocca(w, "Pixel senza messaggio"); filo.idle(); tocca(w, "Invia"); aspetta("in attesa") { w.isFinishing }
        val y = elenco().get(); aspetta("avviso") { c(y, "Invia ora") && c(y, "Annulla") }; filo.idleFor(java.time.Duration.ofSeconds(1)); foto(y, "44-invia-ora")
        tocca(y, "Annulla"); aspetta("ripreso") { Shadows.shadowOf(y).peekNextStartedActivity() != null }
        val s = scrivi(Shadows.shadowOf(y).nextStartedActivity); assertTrue(c(s, "Pixel di lettura: Pixel senza messaggio")); tocca(s, "Invia"); aspetta("in attesa") { s.isFinishing }
        val z = elenco().get(); aspetta("avviso") { c(z, "Invia ora") }; assertEquals(1, Api.lista(c, "/api/outbox").size); tocca(z, "Invia ora")
        aspetta("partito prima del minuto") { Api.lista(c, "/api/outbox").isEmpty() }; preferenza("undoSendSeconds", 0)
    }
    /** Posta certificata: il messaggio vero al posto della busta, che si apre a richiesta; un .eml si legge anche dentro l'altro. */
    @Test fun sc_pec() {
        entra(); elenco(); val j = Api.ogg(c, "GET", "/api/messages?accountId=${Posta.caselle[0].id}&folder=Viaggi").getJSONArray("messages").oggetti().first { it.getString("subject").startsWith("POSTA CERT") }
        val y = Robolectric.buildActivity(Lettura::class.java, Intent().putExtra("rif", Rif(j).json().toString())).setup().get()
        aspetta("originale") { c(y, "Contratto firmato") && c(y, "Contratto.pdf") && fermo(y) }; filo.idle(); foto(y, "53-pec")
        assertTrue(c(y, "Mostra la busta")); assertFalse(c(y, "daticert.xml")); tocca(y, "Mostra la busta"); assertTrue(c(y, "daticert.xml") && c(y, "Nascondi la busta")); foto(y, "54-busta")
        tocca(y, "Nascondi la busta"); assertFalse(c(y, "daticert.xml"))
        tocca(y, "Altro"); filo.idleFor(java.time.Duration.ofSeconds(1)); assertTrue(c(y, "Stampa") && c(y, "Esporta in PDF") && !c(y, "Solo testo")); foto(y, "55-stampa"); filo.idle()
        // Il PDF va da solo in Download; se il telefono non lo permette si dice e resta la finestra di stampa.
        val (vero, scritto) = Stampa.adattatore to java.io.ByteArrayOutputStream(); for (n in 1..9) Shadows.shadowOf(y.contentResolver).registerOutputStream(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, n.toLong()), scritto)
        fun pronta() = Stampa::class.java.getDeclaredField("pagina").run { isAccessible = true; get(null) as WebView }.let { Shadows.shadowOf(it).webViewClient.onPageFinished(it, null) }
        try {
            Stampa.adattatore = { _, _ -> object : android.print.PrintDocumentAdapter() {
                override fun onLayout(a: android.print.PrintAttributes?, b: android.print.PrintAttributes, s: android.os.CancellationSignal, r: LayoutResultCallback, x: android.os.Bundle?) = r.onLayoutFinished(android.print.PrintDocumentInfo.Builder("x").build(), true)
                override fun onWrite(p: Array<out android.print.PageRange>, d: android.os.ParcelFileDescriptor, s: android.os.CancellationSignal, r: WriteResultCallback) { java.io.FileOutputStream(d.fileDescriptor).write("%PDF-finto".toByteArray()); r.onWriteFinished(p) }
            } }
            tocca(y, "Esporta in PDF"); filo.idle(); pronta(); aspetta("pdf") { c(y, "Contratto firmato.pdf è in Download") }; assertEquals("%PDF-finto", scritto.toString()); foto(y, "56-pdf"); assertFalse(c(y, "Continua"))
            Stampa.adattatore = { _, _ -> null }; tocca(y, "Altro"); filo.idleFor(java.time.Duration.ofSeconds(1)); tocca(y, "Esporta in PDF"); filo.idle(); pronta(); filo.idleFor(java.time.Duration.ofSeconds(1)); assertTrue(c(y, "Continua")); tocca(y, "Annulla"); filo.idle()
        } finally { Stampa.adattatore = vero }
        tocca(y, "bozza.eml"); aspetta("eml interno") { if (c(y, "Controllo allegati, mittente")) tocca(y, "bozza.eml"); c(y, "Ecco la prima bozza.") && c(y, "Stampa") }; filo.idleFor(java.time.Duration.ofSeconds(1)); foto(y, "57-eml")
        val d = Posta.letti[Rif(j)]!!; assertTrue(Stampa.titolo(y, d).endsWith("POSTA CERTIFICATA Contratto firmato")); assertFalse("<b>x" in Stampa.testata(y, JSONObject().put("subject", "<b>x")))
    }
    private fun viaggio(oggetto: String): Lettura { val j = Api.ogg(c, "GET", "/api/messages?accountId=${Posta.caselle[0].id}&folder=Viaggi").getJSONArray("messages").oggetti().first { it.getString("subject") == oggetto }; return Robolectric.buildActivity(Lettura::class.java, Intent().putExtra("rif", Rif(j).json().toString())).setup().get() }
    /** Un appuntamento per posta: si sceglie dove, poi si aggiorna da solo dov'è, e se l'annullano si toglie. */
    @Test fun sg_inviti() {
        entra(); elenco(); preferenza("inviteTarget", ""); fun eventi() = Api.ogg(c, "GET", "/api/events?from=${java.time.Instant.now()}&to=${java.time.Instant.now().plusSeconds(864000)}&tz=UTC").getJSONArray("events").oggetti().filter { it.getString("title") == "Controllo della vista" }
        val y = viaggio("Appuntamento confermato"); aspetta("invito") { c(y, "Aggiungi senza rispondere") && fermo(y) }; assertEquals("una volta sola", 1, trova(y, "Aggiungi senza rispondere").size); assertTrue(c(y, "Controllo della vista") && c(y, "Via Roma 1")); foto(y, "59-invito")
        aspetta("calendari") { filo.idle(); tocca(y, "Aggiungi senza rispondere"); filo.idleFor(java.time.Duration.ofSeconds(1)); c(y, "Dove lo metto?") }; assertTrue(c(y, "Un'altra app") && c(y, "Lavoro") && !c(y, "Feste")); foto(y, "60-invito-dove"); tocca(y, "Lavoro")
        aspetta("aggiunto") { c(y, "✓ Aggiunto al calendario") && !c(y, "Aggiungi senza rispondere") }; foto(y, "61-invito-fatto"); assertEquals(1, eventi().size); val prima = eventi()[0].getString("start")
        tocca(y, "Fai sempre così"); aspetta("ricordato") { Posta.preferenze.optString("inviteTarget").length > 5 }
        val z = viaggio("Appuntamento spostato"); aspetta("spostato") { c(z, "Aggiorna nel calendario") }; assertTrue(c(z, "è segnato così")); foto(z, "62-invito-spostato"); tocca(z, "Aggiorna nel calendario"); aspetta("aggiornato") { c(z, "✓ Aggiornato nel calendario") }; assertTrue(eventi().size == 1 && eventi()[0].getString("start") > prima)
        val w = viaggio("Appuntamento annullato"); aspetta("annullato") { c(w, "Togli dal calendario") }; assertTrue(c(w, "Annullato da chi l'ha mandato.")); foto(w, "63-invito-annullato"); tocca(w, "Togli dal calendario"); aspetta("tolto") { c(w, "✓ Tolto dal calendario") }; assertTrue(eventi().isEmpty())
        // Dalle impostazioni si passa a un'altra app: il file si apre subito.
        val i = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "lettura")).setup().get(); aspetta("impostazioni") { c(i, "Nel calendario Lavoro") }; tocca(i, "Nel calendario Lavoro"); filo.idleFor(java.time.Duration.ofSeconds(1)); assertTrue(c(i, "Chiedi ogni volta dove metterli")); tocca(i, "Aprili con un'altra app")
        aspetta("preferenza") { Posta.preferenze.optString("inviteTarget") == "app" && c(i, "Aprili con un'altra app") }; foto(i, "64-inviti-impostazioni")
        val k = viaggio("Appuntamento confermato"); aspetta("altra app") { c(k, "Apri con un'altra app") && c(k, "Scegli dove") }; val scritto = java.io.ByteArrayOutputStream(); for (n in 1..9) Shadows.shadowOf(k.contentResolver).registerOutputStream(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, n.toLong()), scritto)
        tocca(k, "Apri con un'altra app"); aspetta("aperto") { generateSequence { Shadows.shadowOf(k).nextStartedActivity }.any { it.type == "text/calendar" } }; assertTrue("BEGIN:VEVENT" in scritto.toString()); preferenza("inviteTarget", "")
        // Answering only: the calendar is left alone, and the answer stays marked.
        preferenza("inviteTarget", "app"); Posta.dimentica(); elenco(); val r = viaggio("Appuntamento confermato"); aspetta("domanda") { c(r, "Ci sarai?") && c(r, "Forse") }; tocca(r, "Forse"); aspetta("risposto") { trova(r, "Forse").any { it.isSelected } }; foto(r, "64b-invito-risposta"); preferenza("inviteTarget", "")
    }
    /** Una fattura tedesca in XML si legge come un messaggio. */
    @Test fun sh_fattura() {
        entra(); elenco(); val y = viaggio("Rechnung RE-2026-118"); aspetta("allegato") { c(y, "xrechnung.xml") && fermo(y) }; foto(y, "65-allegato-fattura"); tocca(y, "Leggi fattura"); aspetta("fattura") { /* Touched while the check was still running: it says to wait. */ if (c(y, "Controllo allegati, mittente")) tocca(y, "Leggi fattura"); c(y, "Mostrata com'è scritta nel file") && c(y, "Stampa") }; filo.idleFor(java.time.Duration.ofSeconds(1)); foto(y, "65-fattura")
        assertFalse(c(y, "(mittente sconosciuto)")); assertTrue(viste(y.window.decorView).filter { it is WebView }.any { "Muster GmbH" in Shadows.shadowOf(it as WebView).lastLoadDataWithBaseURL.data })
    }
    /** Una cartella del telefono finta: tiene in memoria ciò che le si scrive. */
    class Cartelle : android.content.ContentProvider() {
        val file = java.util.TreeMap<String, String>()
        override fun onCreate() = true
        override fun query(u: android.net.Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = android.database.MatrixCursor(arrayOf("document_id")).apply { addRow(arrayOf(android.provider.DocumentsContract.getDocumentId(u))) }
        override fun call(m: String, a: String?, e: android.os.Bundle?): android.os.Bundle? {
            @Suppress("DEPRECATION") val u = e!!.getParcelable<android.net.Uri>("uri")!!; val id = android.provider.DocumentsContract.getDocumentId(u)
            if (m == "android:deleteDocument") { file.keys.filter { it == id || it.startsWith("$id/") }.forEach(file::remove); return android.os.Bundle() }
            val n = id + "/" + e.getString("_display_name"); file[n] = e.getString("mime_type")!!; return android.os.Bundle().apply { putParcelable("uri", android.provider.DocumentsContract.buildDocumentUriUsingTree(u, n)) }
        }
        override fun getType(u: android.net.Uri) = null
        override fun insert(u: android.net.Uri, v: android.content.ContentValues?) = null
        override fun delete(u: android.net.Uri, s: String?, a: Array<String>?) = 0
        override fun update(u: android.net.Uri, v: android.content.ContentValues?, s: String?, a: Array<String>?) = 0
    }
    /** Scarica tutti: una cartella con l'oggetto, in Download o in quella scelta nelle impostazioni. */
    @Test fun sk_scaricaTutti() {
        entra(); elenco(); val y = viaggio("Rechnung RE-2026-118"); aspetta("allegati") { c(y, "Scarica tutti (2)") && fermo(y) }; foto(y, "65-scarica-tutti"); val r = Shadows.shadowOf(y.contentResolver)
        val scritto = java.io.ByteArrayOutputStream(); for (n in 1..60) r.registerOutputStream(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, n.toLong()), scritto)
        tocca(y, "Scarica tutti (2)"); aspetta("salvati") { c(y, "Salvati nella cartella Rechnung RE-2026-118") }; assertTrue("zwei Stunden" in scritto.toString() && "Muster GmbH" in scritto.toString())
        assertEquals(listOf("xrechnung.xml", "Stunden.txt"), r.insertStatements.takeLast(2).map { it.contentValues.getAsString("_display_name") }); assertTrue(r.insertStatements.takeLast(2).all { it.contentValues.getAsString("relative_path") == "Download/Rechnung RE-2026-118" })
        // Con una cartella scelta.
        val finte = Robolectric.buildContentProvider(Cartelle::class.java).create("prova.documenti").get(); val scelta = android.provider.DocumentsContract.buildTreeDocumentUri("prova.documenti", "primary:Documenti/Posta")
        val i = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "lettura")).setup().get(); aspetta("impostazioni") { c(i, "Nella cartella Download") }; tocca(i, "Cambia"); val chiesto = Shadows.shadowOf(i).nextStartedActivityForResult; assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, chiesto.intent.action)
        Shadows.shadowOf(i).receiveResult(chiesto.intent, Activity.RESULT_OK, Intent().setData(scelta)); aspetta("scelta") { c(i, "Documenti/Posta") }; foto(i, "28-cartella")
        val nella = "primary:Documenti/Posta/Rechnung RE-2026-118"; val dentro = java.io.ByteArrayOutputStream(); for (n in listOf("xrechnung.xml", "Stunden.txt")) r.registerOutputStream(android.provider.DocumentsContract.buildDocumentUriUsingTree(scelta, "$nella/$n"), dentro)
        filo.idleFor(java.time.Duration.ofSeconds(20)); tocca(y, "Scarica tutti (2)"); aspetta("nella scelta") { finte.file.size == 3 && c(y, "Salvati nella cartella") }; assertEquals(setOf(nella, "$nella/xrechnung.xml", "$nella/Stunden.txt"), finte.file.keys.toSet()); assertTrue("zwei Stunden" in dentro.toString())
        tocca(i, "Usa Download"); aspetta("di nuovo Download") { c(i, "Nella cartella Download") }; assertNull(Scaricati.scelta(c))
    }
    /** Tutta la posta in un file, e un file di nuovo dentro. */
    @Test fun sj_trasferimenti() {
        fun impostazioni() = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "lettura")).setup().get()
        fun finito(a: Activity, t: String) = aspetta(t, 40) { filo.idleFor(java.time.Duration.ofSeconds(1)); trova(a, t).any { "% ·" !in (it as TextView).text } && !Trasporto.scarico }
        entra(); elenco(); val i = impostazioni(); aspetta("riquadro") { c(i, "Importa ed esporta la posta") && c(i, "Tutte le cartelle") }
        val zip = java.io.ByteArrayOutputStream(); for (n in 1..40) Shadows.shadowOf(c.contentResolver).registerOutputStream(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, n.toLong()), zip)
        tocca(i, "Esporta"); finito(i, "Esportati: ")
        val nomi = java.util.zip.ZipInputStream(zip.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() }; assertTrue("$nomi", "Inbox.mbox" in nomi && "Viaggi.mbox" in nomi)
        val m = "From: Marco <marco@example.com>\r\nSubject: Vecchio appunto\r\nDate: Tue, 02 Jan 2024 10:20:30 +0000\r\nMessage-ID: <appunto@example.com>\r\n\r\nCiao\r\n".toByteArray(); val casella = Posta.caselle[0].id
        Trasporto.importa(c, "appunto.eml", m.size.toLong(), { m.inputStream() }, casella, "Viaggi", 1); assertNull(Trasporto.errore); val x = impostazioni(); finito(x, "Importati: 1")
        val r = viste(x.window.decorView).first { it is ScrollView } as ScrollView; r.scrollTo(0, 100_000); foto(x, "70-trasferimenti")
        assertTrue(Api.ogg(c, "GET", "/api/messages?accountId=$casella&folder=Viaggi&fresh=1").getJSONArray("messages").oggetti().any { it.getString("subject") == "Vecchio appunto" })
        // Con la password: il file da solo non si legge, Posta la chiede e poi lo rilegge.
        fun parola(a: Activity, n: String) = viste(a.window.decorView).first { it is EditText && it.siVede() && it.contentDescription == n } as EditText
        fun leva() = trova(i, "Proteggi il file con una password").first() as CompoundButton
        leva().performClick(); filo.idle(); parola(i, "Password del file").setText("una lunga"); parola(i, "Ripeti la password").setText("un'altra"); zip.reset(); tocca(i, "Esporta"); assertFalse(Trasporto.scarico)
        parola(i, "Ripeti la password").setText("una lunga"); (viste(i.window.decorView).first { it is ScrollView } as ScrollView).scrollTo(0, 100_000); foto(i, "71-con-password"); tocca(i, "Esporta"); assertTrue(Trasporto.scarico); finito(i, "Esportati: "); assertFalse(leva().isChecked); assertNull(Trasporto.errore); val chiusi = zip.toByteArray()
        assertTrue(chiusi.size > 500); assertThrows(Exception::class.java) { java.util.zip.ZipInputStream(chiusi.inputStream()).use { z -> while (z.nextEntry != null) z.readBytes() } }
        Trasporto.importa(c, "chiuso.zip", chiusi.size.toLong(), { chiusi.inputStream() }, casella, null, 1); assertNull(Trasporto.errore); val k = impostazioni(); aspetta("chiede") { c(k, "chiuso.zip è protetto") }
        fun importa() { viste(k.window.decorView).last { it.siVede() && it.contentDescription == "Importa" }.performClick(); filo.idle() }
        parola(k, "Password del file").setText("sbagliata"); (viste(k.window.decorView).first { it is ScrollView } as ScrollView).scrollTo(0, 100_000); foto(k, "72-chiede-password"); importa(); aspetta("sbagliata") { c(k, "Password sbagliata. Riprova.") }
        parola(k, "Password del file").setText("una lunga"); importa(); finito(k, "già presenti: "); assertNull(Trasporto.chiuso)
        Trasporto.importa(c, "x.png", 5, { "ciao!".byteInputStream() }, casella, null, 1); finito(impostazioni(), "Nessun messaggio importato")
        // Il file cambia mentre si manda: si dice, e non resta niente a metà.
        Trasporto.importa(c, "corto.eml", 50, { "ciao!".byteInputStream() }, casella, null, 1); assertNotNull(Trasporto.errore); assertNull(Trasporto.carico); Trasporto.errore = null
    }
    /** Un PDF si sfoglia dentro Posta: si scorre, si ingrandisce, si scarica. Robolectric non ha il motore dei PDF: qui ce n'è uno finto. */
    @Test fun si_pdf() {
        val vero = LettorePdf.apri; var chiuso = false; val fatte = java.util.Collections.synchronizedSet(HashSet<Int>())
        class Finto : FontePdf {
            override val pagine = 30
            override fun misura(i: Int) = if (i == 1) 842 to 595 else 595 to 842
            override fun disegna(i: Int, su: Bitmap, dove: android.graphics.Rect, come: android.graphics.Matrix) { fatte += i; Canvas(su).run { clipRect(dove); concat(come); val p = android.graphics.Paint().apply { textSize = 40f }; drawText("Pagina ${i + 1}", 50f, 90f, p); p.textSize = 12f; for (r in 1..20) drawText("Riga $r: testo di prova", 50f, 120f + r * 30, p) } }
            override fun collegamenti(i: Int) = listOf(android.graphics.RectF(50f, 60f, 300f, 100f) to android.net.Uri.parse("https://example.com/conto"), android.graphics.RectF(50f, 300f, 300f, 400f) to android.net.Uri.parse("javascript:alert(1)"))
            override fun chiudi() { chiuso = true }
        }
        try {
            LettorePdf.apri = { f, k -> assertTrue(f.readText().startsWith("%PDF")); if (k != "prova") throw SecurityException(); Finto() }
            entra(); val m = apri(elenco().get(), "Fattura"); aspetta("messaggi") { fermo(m) && c(m, "Studio") }; if (!c(m, "Fattura 2026-12.pdf")) tocca(m, "Studio Verdi"); aspetta("allegato") { c(m, "Fattura 2026-12.pdf") && fermo(m) }; while (Shadows.shadowOf(m).nextStartedActivity != null) Unit
            tocca(m, "Fattura 2026-12.pdf"); val i = Shadows.shadowOf(m).nextStartedActivity; assertEquals(LettorePdf::class.java.name, i.component!!.className)
            val q = Robolectric.buildActivity(LettorePdf::class.java, i).setup(); val y = q.get()
            aspetta("password") { c(y, "Questo PDF è protetto da password.") }; campi(y)[0].setText("no"); tocca(y, "Apri"); aspetta("sbagliata") { c(y, "Password sbagliata. Riprova.") }; foto(y, "66-pdf-password"); campi(y)[0].setText("prova"); tocca(y, "Apri")
            aspetta("pagine") { trova(y, "1 / 30").any { it.width > (it as TextView).paint.measureText("1 / 30") } }; val f = viste(y.window.decorView).first { it is FogliPdf } as FogliPdf
            fun disegna() { f.draw(Canvas(Bitmap.createBitmap(f.width, f.height, Bitmap.Config.ARGB_8888))) }
            aspetta("disegnate") { disegna(); 0 in fatte && 1 in fatte }; filo.idleFor(java.time.Duration.ofMillis(300)); foto(y, "67-pdf"); assertTrue("solo le vicine: $fatte", fatte.size <= 5)
            fun dito(a: Int, px: Float, py: Float, t: Long) = MotionEvent.obtain(t, t, a, px, py, 0).let { f.dispatchTouchEvent(it); it.recycle() }
            // Il collegamento si chiede prima; quello pericoloso non fa niente.
            val k = (f.width - 2 * y.v.dp(10)) / 595f; fun tap(px: Float, py: Float) { val t = android.os.SystemClock.uptimeMillis(); dito(MotionEvent.ACTION_DOWN, px, py, t); dito(MotionEvent.ACTION_UP, px, py, t); filo.idleFor(java.time.Duration.ofMillis(500)) }
            tap(y.v.dp(10) + 100 * k, y.v.dp(10) + 350 * k); Thread.sleep(200); filo.idle(); assertFalse(y.foglioAperto); tap(y.v.dp(10) + 100 * k, y.v.dp(10) + 80 * k); aspetta("collegamento") { c(y, "https://example.com/conto") }; y.chiudiFogli(); filo.idleFor(java.time.Duration.ofSeconds(1))
            f.ingrandisci(3f, 200f, 300f); assertEquals(3f, f.zoom); assertEquals(400f, f.x, 1f); assertEquals(600f, f.y, 1f); filo.idleFor(java.time.Duration.ofMillis(300)); Thread.sleep(400); filo.idle(); foto(y, "68-pdf-zoom")
            f.ingrandisci(0.2f, 0f, 0f); assertEquals(1f, f.zoom); assertEquals(0f, f.x)
            f.ingrandisci(6f, 0f, 1e7f); f.ingrandisci(1f, 0f, f.height.toFloat()); filo.idle(); assertTrue(c(y, "30 / 30")); assertFalse(f.canScrollVertically(1)); aspetta("ultima") { disegna(); 29 in fatte }
            val scritto = java.io.ByteArrayOutputStream(); for (n in 1..20) Shadows.shadowOf(y.contentResolver).registerOutputStream(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, n.toLong()), scritto)
            tocca(y, "Scarica Fattura 2026-12.pdf"); aspetta("scaricato") { c(y, "Fattura 2026-12.pdf è in Download") }; assertEquals("si apre da solo", Intent.ACTION_VIEW to "application/pdf", Shadows.shadowOf(y).nextStartedActivity.let { it.action to it.type }); assertTrue(scritto.toString().startsWith("%PDF"))
            q.pause().stop().destroy(); aspetta("chiuso") { chiuso && File(c.cacheDir, "lettore").list()!!.isEmpty() }
            // Un file che non è un PDF si può almeno scaricare.
            LettorePdf.apri = { _, _ -> throw java.io.IOException() }; val r = Robolectric.buildActivity(LettorePdf::class.java, i).setup().get(); aspetta("rovinato") { c(r, "Questo PDF non si può mostrare") }; foto(r, "69-pdf-rovinato")
        } finally { LettorePdf.apri = vero }
    }
    @Test fun sd_codice() {
        entra(); elenco(); val j = Api.ogg(c, "GET", "/api/messages?accountId=${Posta.caselle[0].id}&folder=Viaggi").getJSONArray("messages").oggetti().first { "verify" in it.getString("subject") }
        val y = Robolectric.buildActivity(Lettura::class.java, Intent().putExtra("rif", Rif(j).json().toString())).setup().get(); aspetta("codice") { c(y, "Copia codice") && fermo(y) }; foto(y, "58-codice"); tocca(y, "Copia codice")
        assertEquals("048213", y.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
    }
    /** Lo spazio dopo un indirizzo intero separa, e il cursore va avanti. */
    @Test fun se_destinatari() {
        assertEquals("a@example.com, b@example.com,c@example.com", Destinatari.dividi("a@example.com\n b@example.com;c@example.com")); for (x in listOf("Mario Ro", "a@example.com <a@example.com>", "a@example.com, ", "\"Rossi; M a@example.com x\" <m@example.com>")) assertEquals(x, Destinatari.dividi(x))
        entra(); val w = Robolectric.buildActivity(Scrivi::class.java).setup().get(); aspetta("pronto") { trova(w, "Invia").first().isEnabled }; tocca(w, "Cc/Ccn")
        val campi = viste(w.window.decorView).filterIsInstance<MultiAutoCompleteTextView>().toList(); assertEquals(3, campi.size)
        for (k in campi) { k.setText(""); for (l in "luca@example.com eva@example.com ") k.text.insert(k.selectionEnd, l.toString()); assertEquals("luca@example.com, eva@example.com, ", k.text.toString()); assertEquals(k.length(), k.selectionEnd) }
        foto(w, "59-destinatari")
    }
    /** Verso destra si apre il menu solo se scelto; di serie resta l'azione sul messaggio. */
    @Test fun sf_menuColDito() {
        entra(); fun scorri(x: Activity, fino: Float) { val d = x.window.decorView; val t = android.os.SystemClock.uptimeMillis(); val y = d.height * .5f; fun e(a: Int, px: Float) = MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), a, px, y, 0).let { d.dispatchTouchEvent(it); it.recycle() }
            e(MotionEvent.ACTION_DOWN, 60f); var p = 60f; while (p < fino) { p += 40f; e(MotionEvent.ACTION_MOVE, p) }; if (fino > 600f) foto(x, "60-menu-col-dito"); e(MotionEvent.ACTION_UP, p); filo.idleFor(java.time.Duration.ofSeconds(1)) }
        fun aperto(x: Activity) = c(x, "Iscrizioni")
        val x = elenco().get(); val largo = x.window.decorView.width; scorri(x, largo * .2f); assertFalse("di serie spento", aperto(x))
        Dati.di(c).edit().putBoolean("menuGesto", true).commit(); scorri(x, largo * .12f); assertFalse("troppo poco", aperto(x)); scorri(x, largo * .7f); assertTrue(aperto(x)); foto(x, "61-menu-aperto")
        Dati.di(c).edit().remove("menuGesto").commit()
        val i = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "elenco")).setup().get(); aspetta("voce") { c(i, "Apri il menu scorrendo verso destra") }
    }
    @Test fun t_iscrizioniEVirus() {
        entra(); val x = elenco().get(); tocca(x, "Cartelle"); tocca(x, "Iscrizioni"); aspetta("newsletter") { c(x, "Negozio") && c(x, "Disiscriviti") && fermo(x) }; foto(x, "50-iscrizioni")
        val y = apri(elenco().get(), "Offerte"); val titoli = listOf("Non ho trovato niente di sospetto", "Fai attenzione", "Questo messaggio è pericoloso")
        // The check starts by itself and only colours the shield; the outcome opens and closes with a tap.
        fun scudo() = viste(y.window.decorView).firstOrNull { it is ImageButton && it.contentDescription?.toString() in titoli }
        aspetta("controllo da solo", 100) { scudo() != null }; foto(y, "51-virus"); val titolo = scudo()!!.contentDescription.toString(); fun aperto() = viste(y.window.decorView).any { it is TextView && it.siVede() && it.text.toString() == titolo }
        assertEquals("aperto da solo solo se pericoloso", titolo == titoli[2], aperto()); val prima = aperto(); scudo()!!.performClick(); filo.idle(); assertEquals(!prima, aperto()); foto(y, "52-esito"); assertFalse(c(y, "Controllo non riuscito"))
    }
    @Test fun w_pixelNellApp() {
        entra(); elenco(); fun apriHotel(): Lettura { Posta.letti.clear(); val r = Rif(Api.ogg(c, "GET", "/api/messages?accountId=${Posta.caselle[0].id}&folder=Viaggi").getJSONArray("messages").getJSONObject(0)); return Robolectric.buildActivity(Lettura::class.java, Intent().putExtra("rif", r.json().toString())).setup().get().also { y -> aspetta("letto") { c(y, "La tua prenotazione") && fermo(y) } } }
        preferenza("alwaysShowImages", false); fun info(y: Lettura) { tocca(y, "Pixel di tracciamento"); filo.idle() }
        val z = apriHotel(); info(z); assertTrue(c(z, "Pixel di tracciamento bloccato")); tocca(z, "Sempre a hotel@example.com"); aspetta("permesso") { fermo(z) && Posta.letti.values.any { it.optJSONObject("trackers")?.str("allowedBy") == "hotel@example.com" } }
        info(z); tocca(z, "Blocca di nuovo hotel@example.com"); aspetta("di nuovo fermo") { fermo(z) && Posta.letti.values.any { it.optJSONObject("trackers")?.optBoolean("blocked") == true } }
        // Quello che non si riconosce prima si scopre dopo averlo scaricato: lo si dice.
        preferenza("alwaysShowImages", true); val y = apriHotel(); info(y); assertTrue(c(y, "Un pixel di tracciamento è passato")); assertTrue(c(y, "Pixel di tracciamento bloccato")); foto(y, "70-pixel"); preferenza("alwaysShowImages", false)
    }
    @Test fun x_accessoDalBrowser() {
        entra(); val mio = Dati.accesso(c); val m = Robolectric.buildActivity(MainActivity::class.java).create().get(); DalBrowser.vai(m)
        fun codice(): String { val u = generateSequence { Shadows.shadowOf(m).nextStartedActivity }.first { "?app=" in it.dataString.orEmpty() }.dataString!!; Dati.accesso(c, mio); return Api.ogg(c, "POST", "/auth/app/code", JSONObject().put("challenge", u.substringAfter("?app="))).getString("code") }
        fun torna(k: String) = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("it.posta.app:/accesso?code=$k"))).setup().get()
        val k = codice(); Dati.accesso(c, ""); val x = torna(k); aspetta("entrata") { c(x, "Fattura di dicembre") }; assertNotEquals(mio, Dati.accesso(c))
        // Un codice arrivato senza averlo chiesto da qui non fa niente.
        val altro = JSONObject().put("challenge", DalBrowser.impronta("altro")); val z = Api.ogg(c, "POST", "/auth/app/code", altro).getString("code"); Dati.accesso(c, ""); Posta.dimentica(); val q = torna(z); filo.idle(); Thread.sleep(500); filo.idle(); assertNull(Dati.accesso(c)); assertTrue(c(q, "Entra"))
    }
    @Test fun u_formattazione() {
        entra(); val x = elenco().get(); val e = Editore(x.v)
        for (h in listOf("<p>Ciao <b>Luca</b> e <i>Anna</i></p>", "<ul><li>uno</li><li>due</li></ul>", "<ol><li>uno</li><li>due</li></ol>", "<p>vedi <a href=\"https://example.com/x?a=1&amp;b=2\">qui</a></p>")) { e.apri(h); val uno = e.html(); for (t in Regex("<(b|i|ul|ol|li|a)[ >]").findAll(h)) assertTrue("$h -> $uno", t.value.dropLast(1) in uno); e.apri(uno); assertEquals(uno, e.html()) }
        e.setText("a <script> & b"); assertTrue(e.html(), "&lt;script&gt; &amp; b" in e.html())
        e.setText("prova"); e.setSelection(0, 5); e.cambia(Editore.Segno.GRASSETTO); assertTrue(e.html(), "<b>prova</b>" in e.html()); e.cambia(Editore.Segno.GRASSETTO); assertFalse("<b>" in e.html())
    }
    @Test fun v_caselle() {
        entra(); val x = elenco().get(); tocca(x, "Cartelle"); Caselle(x) {}; filo.idle(); aspetta("caselle") { c(x, "Casa") }; foto(x, "60-caselle")
        tocca(x, "Aggiungi casella"); filo.idle(); foto(x, "61-nuova"); assertTrue(x.v.campo("", 0x81).apply { isSingleLine = true }.transformationMethod is android.text.method.PasswordTransformationMethod); assertTrue(c(x, "Outlook e Hotmail")); intero(x, "Gmail")
    }
    @Test fun y_spam() {
        entra(); val x = elenco().get(); fun quale() = Posta.messaggi.first { it.oggetto == "Messaggio vecchio 6" }
        assertTrue(quale().sembraSpam); assertEquals(1, Posta.messaggi.count { it.sembraSpam })
        val l = viste(x.window.decorView).first { it is ListView } as ListView; l.setSelection(riga(x, "Messaggio vecchio 6")); foto(x, "80-elenco-spam"); assertTrue(c(x, "Sembra spam"))
        val y = apri(x, "Messaggio vecchio 6"); aspetta("avviso", 5) { c(y, "Sembra spam.") }; assertTrue(c(y, "È spam")); foto(y, "81-sembra-spam")
        // Senza l'elenco delle cartelle il pulsante c'è lo stesso.
        val note = Posta.caselle[0].cartelle; Posta.caselle[0].cartelle = null; assertTrue(c(apri(x, "Messaggio vecchio 6"), "È spam")); Posta.caselle[0].cartelle = note
        tocca(y, "Non è spam"); aspetta("tolto") { fermo(y) && !c(y, "Sembra spam.") && c(y, "Testo di prova") }
        val i = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "filtri")).setup().get()
        aspetta("impostazioni") { c(i, "Messaggi imparati: 0 di spam") }; foto(i, "82-impostazioni-spam")
        tocca(i, "Impara dalla posta che ho già"); aspetta("imparato", 40) { c(i, "Messaggi imparati: 1 di spam") }
    }
    /** Starred: the mark, the number in sight, the unified list, a rule and its removal. */
    @Test fun za_contrassegnate() {
        entra(); val x = elenco().get(); fun quella() = Posta.messaggi.first { it.oggetto == "Fattura di dicembre" }
        val r = Riga(quella(), listOf(quella()), listOf(quella())); if (!r.stella) Azioni.stella(x, r, true); aspetta("contrassegnata") { Azioni.inCorso == 0 && quella().stella }
        tocca(x, "Cartelle"); scritta(x, "Contrassegnate"); aspetta("contrassegnate") { Posta.dove.cartella == Dove.STELLE && Posta.messaggi.any { it.oggetto == "Fattura di dicembre" } && fermo(x) }; assertTrue(Posta.messaggi.all { it.stella }); foto(x, "95-contrassegnate")
        tocca(x, "Contrassegna da sola le mail con certe parole"); val i = Robolectric.buildActivity(Impostazioni::class.java, Shadows.shadowOf(x).nextStartedActivity).setup().get(); aspetta("regole") { c(i, "Salva la regola") }
        campi(i).first { it.hint?.toString() == "Parola o frase" }.setText("preventivo"); tocca(i, "Salva la regola"); aspetta("regola") { Api.lista(c, "/api/star-rules").size == 1 && c(i, "preventivo") && c(i, "Togli questa regola") }; foto(i, "96-regole")
        tocca(i, "Togli questa regola"); filo.idle(); aspetta("tolta") { Api.lista(c, "/api/star-rules").isEmpty() }
        Azioni.stella(x, Riga(r.testa.copy(stella = true), r.filo, r.membri), false); aspetta("tolto") { Azioni.inCorso == 0 }
    }
    /** The three dots with every command, the coloured edge, and the categories in the menu, in the list and in the settings. */
    @Test fun zc_puntiniECategorie() {
        entra(); val x = elenco().get(); aspetta("categorie", 40) { Posta.argomenti.any { it.id == "bills" && it.tutte > 0 } || run { x.cartelle(); false } }; foto(x, "98-strisce")
        tocca(x, "Cartelle"); aspetta("menu") { c(x, "Bollette e fatture") }; filo.idleFor(java.time.Duration.ofSeconds(1)); foto(x, "98-menu-categorie")
        scritta(x, "Bollette e fatture"); aspetta("categoria") { Posta.dove.argomento == "bills" && Posta.messaggi.any { it.oggetto == "Fattura di dicembre" } && fermo(x) }; assertTrue(Posta.messaggi.all { it.argomento == "bills" }); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(x, "98-categoria")
        val y = apri(x, "Fattura di dicembre"); aspetta("aperta") { c(y, "Altro") && fermo(y) }; assertTrue(c(y, "Archivia") && c(y, "Elimina") && !c(y, "Posticipa")); foto(y, "98-lettura")
        tocca(y, "Altro"); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(y, "98-puntini")
        assertTrue("stella", c(y, "Contrassegna") || c(y, "Togli il contrassegno")); for (n in listOf("Inoltra", "Segna da leggere", "Archivia", "Posticipa", "Sposta in…", "Categoria", "Gruppo del mittente", "È spam", "Elimina", "Stampa", "Esporta in PDF")) assertTrue(n, c(y, n))
        scritta(y, "Categoria"); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(y, "98-scegli-categoria"); scritta(y, "Lavoro"); filo.idleFor(java.time.Duration.ofSeconds(1)); scritta(y, "Solo questa")
        fun dove() = Api.ogg(c, "GET", "/api/messages?accountId=${Posta.caselle[0].id}&folder=INBOX").getJSONArray("messages").oggetti().first { it.getString("subject") == "Fattura di dicembre" }.optString("topic")
        aspetta("spostata") { dove() == "work" }
        val i = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "filtri").putExtra("categorie", true)).setup().get(); aspetta("impostazioni") { c(i, "Dividi le mail in categorie") && c(i, "Aggiungi una categoria") }; foto(i, "98-categorie-impostazioni")
        tocca(i, "Aggiungi una categoria"); campi(i).first { it.hint?.toString() == "Nome della categoria" }.setText("Casa"); scritta(i, "Salva"); aspetta("aggiunta") { Posta.argomenti.any { it.nome == "Casa" && !it.serie } }
        tocca(i, "Elimina: Casa"); filo.idleFor(java.time.Duration.ofSeconds(1)); scritta(i, "Elimina"); aspetta("eliminata") { Posta.argomenti.none { it.nome == "Casa" } }
    }
    /** Reading everything asks twice, and only the second yes does it. */
    @Test fun zb_tuttoLetto() {
        entra(); val x = elenco().get(); aspetta("conteggio dei non letti") { c(x, "Segna tutto come letto") && Posta.messaggi.any { !it.letto } }; tocca(x, "Segna tutto come letto"); assertTrue(c(x, "Segnare tutto come letto?")); scritta(x, "Segna letti"); aspetta("seconda domanda") { c(x, "Confermi di nuovo?") }; foto(x, "97-conferma")
        scritta(x, "Annulla"); filo.idle(); assertFalse(c(x, "Confermi di nuovo?")); assertTrue(Posta.messaggi.any { !it.letto })
        // Il titolo apre i modi di vedere l'elenco.
        tocca(x, "Posta in arrivo"); aspetta("viste") { c(x, "Elenco semplice") && c(x, "Da leggere") }; foto(x, "98-viste")
    }
    /** The shared entries go below the mailboxes when chosen in the settings. */
    @Test fun zf_postoDelMenu() {
        entra(); val i = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "elenco")).setup().get(); aspetta("menu") { c(i, "Sotto le caselle") }; tocca(i, "Sotto le caselle"); foto(i, "101-menu"); assertTrue(Dati.menuSotto(c))
        val x = elenco().get(); tocca(x, "Cartelle"); filo.idle(); val t = viste(x.window.decorView).filter { it is TextView && it.siVede() }.map { (it as TextView).text.toString() }.toList(); foto(x, "102-menu-sotto")
        Dati.di(c).edit().remove("menuSotto").commit(); assertTrue(t.lastIndexOf("Contrassegnate") > t.lastIndexOf("Spam"))
    }
    @Test fun zc_pixelInviati() {
        entra(); val x = elenco().get(); tocca(x, "Cartelle"); scritta(x, "Pixel di lettura"); aspetta("pixel") { c(x, "Le mail che hai inviato chiedendo di sapere") && fermo(x) }; foto(x, "99-pixel")
    }
    /** Text size and theme changed in the settings reach a screen that was already open. */
    @Test fun zd_aspettoRipreso() {
        entra(); val e = elenco(); val prima = e.get().resources.configuration.fontScale; val i = Robolectric.buildActivity(Impostazioni::class.java).setup().get(); aspetta("aspetto") { c(i, "Dimensione del testo") }
        scritta(i, "Massimo"); assertEquals(1.3f, Dati.dimensione(c)); val y = Robolectric.buildActivity(MainActivity::class.java).setup().get(); assertEquals(prima * 1.3f, y.resources.configuration.fontScale, .01f)
        e.pause().resume(); aspetta("l'elenco già aperto si rifà") { e.get().resources.configuration.fontScale > prima }; Dati.di(c).edit().remove("dimensione").commit()
    }
    /** The manager invites, the guest gets in from the first screen, then comes back in with a link and is finally removed. */
    @Test fun zea_utenti() {
        entra(); fun apri() = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "utenti")).setup().get()
        fun link(x: Activity) = viste(x.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }.first { "#invito=" in it }
        val i = apri(); aspetta("utenti") { c(i, "anna") && c(i, "Proprietario") }
        tocca(i, "Invita qualcuno"); campi(i).last().setText("Bea"); tocca(i, "Crea l'invito"); aspetta("collegamento") { c(i, "Manda questo collegamento a chi vuoi invitare") }; filo.idleFor(java.time.Duration.ofSeconds(1)); foto(i, "101-invito")
        val url = link(i); tocca(i, "Fatto"); filo.idleFor(java.time.Duration.ofSeconds(1)); aspetta("in attesa") { c(i, "in attesa, scade il") && c(i, "Bea") }; foto(i, "101b-utenti")
        val anna = Dati.accesso(c); Dati.accesso(c, null)
        // A phone where Posta was just installed: the link is enough, server and code together.
        Dati.di(c).edit().remove("indirizzo").commit(); val p = Robolectric.buildActivity(Impostazioni::class.java).setup().get(); campi(p).first().setText(url); tocca(p, "Collega"); aspetta("impronta") { c(p, "Riconosci questo server?") }
        tocca(p, "È il mio server, collega"); aspetta("collegato") { p.isFinishing }; Dati.di(c).edit().putBoolean("avvisi", false).commit()
        val m = Robolectric.buildActivity(MainActivity::class.java, Shadows.shadowOf(p).nextStartedActivity).setup().get(); aspetta("invitata") { c(m, "Sei stato invitato: scegli come entrare.") }; foto(m, "102-invitata")
        campi(m).let { it[0].setText("bea"); it[1].setText("una frase molto lunga"); it[2].setText("una frase molto lunga") }; tocca(m, "Crea utente"); aspetta("dentro") { Dati.accesso(c) != null }
        assertEquals("bea", Api.ogg(c, "GET", "/api/me").getString("name")); Dati.accesso(c, anna); Posta.dimentica()
        // Bea lost her password.
        val j = apri(); aspetta("bea c'è") { c(j, "bea") }; filo.idleFor(java.time.Duration.ofSeconds(1)); foto(j, "101c-persone"); tocca(j, "bea"); filo.idleFor(java.time.Duration.ofSeconds(1)); assertTrue(c(j, "Limiti") && c(j, "Nomina gestore") && c(j, "Cedi il server")); foto(j, "103-gestisci"); tocca(j, "Ha perso la password")
        campi(j).last().setText("una-password-lunga"); tocca(j, "Crea il collegamento"); aspetta("rientro") { c(j, "Manda questo collegamento a bea") }; val ritorno = link(j)
        Dati.accesso(c, null); val n = Robolectric.buildActivity(MainActivity::class.java).setup().get(); aspetta("modi") { c(n, "Crea un utente") }; tocca(n, "Ho un invito"); foto(n, "104-incolla")
        campi(n).single().setText("https://altro.example.com/" + ritorno.substring(ritorno.indexOf('#'))); tocca(n, "Continua"); assertTrue(c(n, "Questo invito è per un altro server: tocca «Cambia server» e incollalo lì."))
        campi(n).single().setText(ritorno); tocca(n, "Continua"); aspetta("ciao") { c(n, "Ciao bea, scegli una password nuova.") }; foto(n, "105-rientro")
        campi(n).forEach { it.setText("una frase tutta nuova") }; tocca(n, "Entra"); aspetta("rientrata") { Dati.accesso(c) != null }; assertEquals("bea", Api.ogg(c, "GET", "/api/me").getString("name"))
        // Whoever doesn't manage the server doesn't even see the tab.
        Posta.dimentica(); val b = Robolectric.buildActivity(Impostazioni::class.java).setup().get(); aspetta("bea") { Posta.io != null && c(b, "Assistenti") }; assertFalse(c(b, "Utenti"))
        Dati.accesso(c, anna); Posta.dimentica(); val k = apri(); aspetta("elenco") { c(k, "bea") }; filo.idleFor(java.time.Duration.ofSeconds(1)); tocca(k, "bea"); filo.idleFor(java.time.Duration.ofSeconds(1)); tocca(k, "Elimina utente"); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(k, "106-elimina")
        campi(k).last().setText("una-password-lunga"); trova(k, "Elimina utente").last().performClick(); aspetta("eliminata") { filo.idleFor(java.time.Duration.ofSeconds(1)); !c(k, "bea") && c(k, "anna") && c(k, "tu") && c(k, "Proprietario") }
    }
    /** A new version is proposed when the app opens; from the settings one chooses where updates come from. */
    @Test fun zda_aggiornamenti() {
        entra(); Dati.di(c).edit().remove("rimandata").commit(); val x = elenco().get(); aspetta("fermo") { fermo(x) }; x.proponi("9.9.9"); filo.idleFor(java.time.Duration.ofSeconds(1)); assertTrue(c(x, "È uscita la versione 9.9.9")); foto(x, "107-novita")
        tocca(x, "Non ora"); assertEquals("9.9.9", Dati.di(c).getString("rimandata", null)); assertFalse(c(x, "È uscita la versione"))
        x.proponi("9.9.9"); filo.idleFor(java.time.Duration.ofSeconds(1)); tocca(x, "Scarica e installa"); aspetta("risposta") { c(x, "Questa versione non si aggiorna da sola.") }
        val i = Robolectric.buildActivity(Impostazioni::class.java).setup().get(); aspetta("aspetto") { c(i, "Cerca aggiornamenti") }
        // Both versions, the licence, and updating by itself: on from the start, and remembered when turned off.
        aspetta("versione del server") { c(i, "Versione del server: ") }; assertTrue(c(i, "con licenza AGPL-3.0")); assertFalse(c(i, "Ratatoskr"))
        assertTrue(Dati.aggiornaSola(c)); val leva = trova(i, "Aggiorna da sola").first() as CompoundButton; assertTrue(leva.isChecked); foto(i, "107b-info"); generateSequence<View>(leva) { it.parent as? View }.first { it is ScrollView }.let { (it as ScrollView).fullScroll(View.FOCUS_DOWN); filo.idle() }; foto(i, "107b-info"); leva.isChecked = false; assertFalse(Dati.aggiornaSola(c)); leva.isChecked = true; assertTrue(Dati.aggiornaSola(c))
        trova(i, "Cerca aggiornamenti").first().performLongClick(); filo.idleFor(java.time.Duration.ofSeconds(1)); assertTrue(c(i, "Da dove si aggiorna")); foto(i, "108-da-dove")
        campi(i).last().setText("non un token!"); tocca(i, "Prova"); assertTrue(c(i, "Questo non sembra un token di GitHub.")); campi(i).last().setText(""); campi(i).let { it[it.size - 2] }.setText("https://altro.example.com/a/b"); scritta(i, "Salva"); assertTrue(c(i, "Questa non è una repo di GitHub."))
        campi(i).let { it[it.size - 2] }.setText("https://github.com/anna/posta"); scritta(i, "Salva"); assertEquals("anna/posta", Dati.aggiornaDa(c)); Dati.aggiornaDa(c, null, null)
    }
    /** The mail of the last days is on the phone: without the server it can be read and searched, and it goes away on signing out. */
    @Test fun zdb_senzaServer() {
        Scorta.chiaveDiProva = ByteArray(32) { 7 }; val dove = File(c.noBackupFilesDir, "scorta")
        // On a connection that is paid for it takes a few at a time: after the other tests there are more of them.
        @Suppress("DEPRECATION") Shadows.shadowOf(c.getSystemService(android.net.ConnectivityManager::class.java)).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, android.net.ConnectivityManager.TYPE_WIFI, 0, true, android.net.NetworkInfo.State.CONNECTED))
        try {
            entra(); val m = Api.ogg(c, "GET", "/api/messages?limit=100").getJSONArray("messages").oggetti().map(::Messaggio); val cena = m.first { "Cena" in it.oggetto && "Perfetto" in it.anteprima }; val nonLetti = m.filter { !it.letto }.map { it.rif }.toSet()
            Scorta.aggiorna(c, true); aspetta("raccolta", 40) { Scorta.corpo(c, cena.rif) != null && Scorta.corpo(c, m.first { "Offerte" in it.oggetto }.rif) != null && Scorta.peso(c) > 20_000 }
            assertEquals("raccogliere non è leggere", nonLetti, Api.ogg(c, "GET", "/api/messages?limit=100").getJSONArray("messages").oggetti().map(::Messaggio).filter { !it.letto }.map { it.rif }.toSet())
            assertFalse(Scorta.corpo(c, m.first { "Offerte" in it.oggetto }.rif)!!.optBoolean("remoteContentLoaded"))
            assertTrue(dove.listFiles()!!.none { f -> f.readBytes().toString(Charsets.ISO_8859_1).let { "alle 20" in it || "example.com" in it } })
            val i = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "lettura")).setup().get(); aspetta("scheda") { c(i, "Leggi la posta anche senza server") && c(i, "Occupa") }; foto(i, "109-scorta-scelta"); assertTrue(c(i, "30 giorni"))
            // Nobody answers any more at that address.
            Posta.dimentica(); Dati.di(c).edit().putString("indirizzo", "https://127.0.0.1:9").commit()
            val x = Robolectric.buildActivity(MainActivity::class.java).setup().get(); aspetta("elenco dal telefono") { c(x, "Fattura di dicembre") && c(x, "Senza collegamento") && fermo(x) }; foto(x, "110-senza-server")
            assertTrue(Scorta.staccato); assertEquals("Casa", Posta.caselle.first().nome)
            val y = apri(x, "Cena di sabato"); aspetta("copia") { c(y, "Copia salvata sul telefono") }; foto(y, "111-copia"); assertTrue(viste(y.window.decorView).filter { it is WebView }.any { "alle 20" in Shadows.shadowOf(it as WebView).lastLoadDataWithBaseURL.data }); assertEquals(0, Azioni.inCorso)
            assertEquals(listOf(cena.rif), Scorta.elenco(c, Dove(cerca = "perfetto sabato"))!!.first.map { it.rif }); assertTrue(Scorta.elenco(c, Dove(cerca = "perfetto zzz"))!!.first.isEmpty()); assertEquals(setOf("Fattura di dicembre"), Scorta.elenco(c, Dove(cerca = "da:studio@example.com"))!!.first.map { it.oggetto }.toSet()); assertEquals(cena.rif, Scorta.elenco(c, Dove(cerca = "oggetto:\"cena di\" PERFÈTTO"))!!.first.single().rif)
            // It answers again: the list is the server's once more.
            Dati.di(c).edit().putString("indirizzo", base).commit(); tocca(x, "Riprova"); aspetta("tornato") { !Scorta.staccato && !c(x, "Senza collegamento") && Posta.cursore != null }
            Dati.accesso(c, null); assertFalse(dove.exists()); assertNull(Scorta.elenco(c, Dove()))
        } finally { Scorta.chiaveDiProva = null; Dati.di(c).edit().putString("indirizzo", base).commit(); dove.deleteRecursively() }
    }
    /** The server's manager turns on Google and Microsoft from here. */
    @Test fun ze_accessi() {
        entra(); val i = Robolectric.buildActivity(Impostazioni::class.java, Intent().putExtra("scheda", "accessi")).setup().get(); aspetta("accessi") { c(i, "Google (Gmail e calendari)") && c(i, "Da configurare") }
        tocca(i, "Configura"); aspetta("passi") { c(i, "Carica il file JSON") }; foto(i, "100-accessi")
    }
    /** Con due caselle: menu, inviati di tutte, temi. Per ultima, perché la seconda casella resta. */
    @Test fun zz_dueCaselle() {
        entra(); val una = Api.lista(c, "/api/accounts")[0]; val porta = una.getJSONObject("imap").getInt("port")
        fun s(p: Int) = JSONObject().put("host", "127.0.0.1").put("port", p).put("tls", "none").put("user", "anna@libero.it").put("password", "x")
        Api.testo(c, "POST", "/api/accounts", JSONObject().put("name", "Libero").put("displayName", "Anna").put("email", "anna@libero.it").put("color", "#10b981").put("imap", s(porta)).put("smtp", s(porta - 1)).put("appendSent", true), 60_000)
        for (tema in listOf("light", "amoled", "darcula", "sepia")) {
            preferenza("theme", tema); Posta.dimentica(); Dati.di(c).edit().putString("tema", tema).commit()
            val x = elenco().get(); aspetta("cartelle") { Posta.caselle.size == 2 && Posta.caselle.all { it.cartelle != null } }; foto(x, "90-elenco-$tema")
            tocca(x, "Cartelle"); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(x, "91-menu-$tema")
            if (tema == "light") { tocca(x, "Tutti gli inviati"); aspetta("inviati") { Posta.dove.cartella == Dove.INVIATI && Posta.dove.unica && Posta.messaggi.any { it.rif.cartella == "Sent" } && fermo(x) }; assertTrue(Posta.messaggi.all { it.rif.cartella == "Sent" }); foto(x, "92-inviati") }
            val i = Robolectric.buildActivity(Impostazioni::class.java).setup().get(); aspetta("temi") { c(i, "AMOLED") }; foto(i, "93-aspetto-$tema"); intero(i, "AMOLED")
        }
        preferenza("theme", "system")
    }
    @Test fun zg_ricerca() {
        entra(); Api.testo(c, "POST", "/api/searches/remove", JSONObject()); val x = elenco().get()
        tocca(x, "Cerca"); aspetta("pagina di ricerca") { c(x, "Le tue ricerche compariranno qui") }; foto(x, "45-cerca")
        // I filtri si accendono e si spengono, e dopo "da:" si suggeriscono le persone.
        fun campo() = campi(x).single()
        scritta(x, "Con allegati"); assertEquals("ha:allegato", campo().text.toString()); scritta(x, "Con allegati"); assertEquals("", campo().text.toString())
        scritta(x, "Da"); assertEquals("da:", campo().text.toString()); campo().append("stud"); aspetta("contatti") { filo.idleFor(java.time.Duration.ofMillis(200)); c(x, "studio@example.com") }; foto(x, "45b-contatti")
        tocca(x, "studio@example.com"); aspetta("trovata") { Posta.dove.cerca == "da:studio@example.com" && fermo(x) && Posta.arrivata }
        assertEquals(listOf("Fattura di dicembre"), Posta.messaggi.map { it.oggetto }.distinct()); filo.idleFor(java.time.Duration.ofSeconds(1)); foto(x, "45c-trovate")
        // Il server se la ricorda, e indietro si torna a tutto l'elenco.
        aspetta("ricordata") { Api.testo(c, "GET", "/api/searches").let { "da:studio@example.com" in it } }
        @Suppress("DEPRECATION") x.onBackPressed(); assertEquals("", Posta.dove.cerca); aspetta("elenco") { c(x, "Cena di sabato") }
        tocca(x, "Cerca"); aspetta("recenti") { c(x, "Ricerche recenti") }; filo.idleFor(java.time.Duration.ofSeconds(1)); foto(x, "45d-recenti")
        tocca(x, "Togli dalle ricerche recenti"); aspetta("tolta") { "studio" !in Api.testo(c, "GET", "/api/searches") }
        @Suppress("DEPRECATION") x.onBackPressed(); filo.idleFor(java.time.Duration.ofSeconds(1)); assertFalse(c(x, "Con allegati")); assertTrue(c(x, "Cena di sabato"))
    }
    @Test fun zh_dimensione() {
        entra(); elenco(); fun impostazioni() = Robolectric.buildActivity(Impostazioni::class.java).setup().get()
        val prima = impostazioni(); val punti = prima.resources.configuration.densityDpi
        val barra = viste(prima.window.decorView).first { it is SeekBar } as SeekBar; assertFalse(c(prima, "Usa questa dimensione"))
        barra.progress = barra.max; assertTrue(c(prima, "130%")); foto(prima, "46-dimensione"); tocca(prima, "Usa questa dimensione")
        val dopo = impostazioni(); assertEquals(Math.round(punti * 1.3f), dopo.resources.configuration.densityDpi); foto(dopo, "46b-grande")
        foto(elenco().get(), "46c-elenco-grande"); tocca(dopo, "Torna alla dimensione normale"); assertEquals(punti, impostazioni().resources.configuration.densityDpi)
    }
    @Test fun p_primoAvvio() {
        Dati.di(c).edit().clear().commit(); val x = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertTrue(x.isFinishing); assertEquals(Impostazioni::class.java.name, Shadows.shadowOf(x).nextStartedActivity.component!!.className)
    }
}

/** Only the tests whose name begins like one of those asked for (POSTA_SOLO, separated by commas); without it, all of them. */
object Solo {
    @JvmStatic fun main(a: Array<String>) {
        val soli = System.getenv("POSTA_SOLO")?.split(",")?.filter { it.isNotBlank() }.orEmpty(); val tutto = org.junit.runner.Request.aClass(SchermateTest::class.java)
        val scelti = if (soli.isEmpty()) tutto else tutto.filterWith(object : org.junit.runner.manipulation.Filter() {
            override fun shouldRun(d: org.junit.runner.Description) = d.isSuite || soli.any { d.methodName.startsWith(it) }
            override fun describe() = soli.joinToString()
        })
        val r = org.junit.runner.JUnitCore().apply { addListener(org.junit.internal.TextListener(System.out)) }.run(scelti); System.exit(if (r.wasSuccessful()) 0 else 1)
    }
}
