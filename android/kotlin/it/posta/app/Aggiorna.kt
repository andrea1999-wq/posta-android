package it.posta.app

import android.app.*
import android.content.*
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.os.*
import android.util.Log
import java.io.*
import java.net.URL
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import org.json.*

/**
 * Aggiornamenti dalle release di GitHub: se non si raggiunge non succede nulla.
 * Vale solo ciò che è firmato con la nostra chiave; poi Android controlla anche la firma dell'app.
 * Another repo can be chosen by holding "Check for updates", with a token if it is private: the signature asked for stays the same.
 * From Android 12, on a network that isn't paid for, new versions install by themselves while the app isn't used (it can be turned off).
 * Where that can't be done, opening the app looks for a new version and asks; the last yes is then asked by Android itself.
 */
class Aggiorna : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != ESITO) return
        val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (s == PackageInstaller.STATUS_SUCCESS) return
        if (s != PackageInstaller.STATUS_PENDING_USER_ACTION) { Log.w("Posta", "aggiornamento non riuscito: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)); return }
        @Suppress("DEPRECATION") val conferma = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
        val v = i.getStringExtra("versione")
        conferma.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Schermata.davanti && !i.getBooleanExtra("sola", false)) try { c.startActivity(conferma); return } catch (e: RuntimeException) { Log.i("Posta", "conferma: $e") }
        val n = c.getSystemService(NotificationManager::class.java)
        n.createNotificationChannel(NotificationChannel(CANALE, Testi.di(c, "Aggiornamenti"), NotificationManager.IMPORTANCE_DEFAULT))
        n.notify(N, Notification.Builder(c, CANALE).setSmallIcon(R.drawable.segno).setColor(Vista.BLU).setContentTitle(Testi.di(c, "Aggiornamento di Posta"))
            .setContentText(Testi.di(c, "La versione {0} è pronta: tocca per installarla.", v))
            .setContentIntent(PendingIntent.getActivity(c, N, conferma, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).setAutoCancel(true).build())
    }

    internal companion object {
        private const val ESITO = "it.posta.app.INSTALLATO"
        private const val CANALE = "aggiornamenti"
        private const val N = 3
        private const val DOPO = 3600_000L
        private const val RIPROVA = 14 * 60_000L
        private val gira = AtomicBoolean()
        @Volatile private var prossima = 0L
        @Volatile private var prossimaSola = 0L

        /** Android lets an app update itself in silence only from version 12. */
        val puoSola get() = Build.VERSION.SDK_INT >= 31
        private fun sola(c: Context) = puoSola && Dati.aggiornaSola(c) && !c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        /** One try a day for each version: if Android wants a yes, or it fails, it doesn't insist. */
        private fun daProvare(c: Context, v: String) = Dati.di(c).let { Pacchetto.daProporre(v, it.getString("solaVersione", null), it.getLong("solaIl", 0), System.currentTimeMillis()) }
        /** Looks and installs without asking, only while nobody is using the app. Called now and then by the service and after leaving the app. */
        fun daSola(c: Context) {
            if (Canale.FIRMA.isEmpty() || SystemClock.elapsedRealtime() < prossimaSola || Schermata.occupata() || !sola(c) || !gira.compareAndSet(false, true)) return
            val a = c.applicationContext; prossimaSola = SystemClock.elapsedRealtime() + RIPROVA
            Thread({
                try {
                    val apri = ultima(da(a), Dati.gettoneGitHub(a)); val p = trova(a, apri)
                    if (p != null && daProvare(a, p.versione!!)) {
                        val f = prendi(a, p, apri)
                        // Someone may have opened the app meanwhile: the package stays ready for the next time.
                        if (Schermata.occupata() || Azioni.inCorso > 0) return@Thread
                        Dati.di(a).edit().putString("solaVersione", p.versione).putLong("solaIl", System.currentTimeMillis()).commit()
                        installa(a, f, p.versione, true)
                    }
                    prossimaSola = SystemClock.elapsedRealtime() + 3 * DOPO
                } catch (e: Exception) { Log.i("Posta", "aggiornamenti: $e") } finally { gira.set(false) }
            }, "aggiornamenti").start()
        }

        /** When the app comes to the front: at most once an hour, and in silence if there is nothing new or no network. `nuova` gets the version, on another thread. */
        fun guarda(c: Context, nuova: (String) -> Unit) {
            if (Canale.FIRMA.isEmpty() || SystemClock.elapsedRealtime() < prossima || !gira.compareAndSet(false, true)) return
            val a = c.applicationContext; prossima = SystemClock.elapsedRealtime() + RIPROVA
            Thread({
                val p = try { trova(a, ultima(da(a), Dati.gettoneGitHub(a))).also { prossima = SystemClock.elapsedRealtime() + DOPO } } catch (e: Exception) { Log.i("Posta", "aggiornamenti: $e"); null } finally { gira.set(false) }
                val v = p?.versione; val d = Dati.di(a)
                // It is about to install by itself: no need to ask.
                if (v != null && sola(a) && Dati.avvisi(a) && daProvare(a, v)) return@Thread
                if (v != null && Pacchetto.daProporre(v, d.getString("rimandata", null), d.getLong("rimandataIl", 0), System.currentTimeMillis())) nuova(v)
            }, "aggiornamenti").start()
        }
        /** It could not be shown now: the next time the app comes to the front it looks again. */
        fun riguarda() { prossima = 0 }
        /** "Not now": the same version is proposed again after a day. */
        fun rimanda(c: Context, versione: String) = Dati.di(c).edit().putString("rimandata", versione).putLong("rimandataIl", System.currentTimeMillis()).apply()

        /** The user asked: looks, downloads and hands the package to Android, which asks for the last yes. `esito` gets what to tell them. */
        fun cerca(c: Context, esito: (String) -> Unit) {
            // Without a key to check them with, updates are never installed, wherever they come from.
            if (Canale.FIRMA.isEmpty()) { esito(Testi.di(c, "Questa versione non si aggiorna da sola.")); return }
            if (!gira.compareAndSet(false, true)) { esito(Testi.di(c, "Sto già cercando.")); return }
            val a = c.applicationContext
            Thread({
                val t = try { scarica(a) }
                    catch (e: Manca) { Log.i("Posta", "aggiornamenti: $e"); if (e.stato == 401) Testi.di(a, "GitHub non accetta il token: è scaduto o sbagliato.") else Testi.di(a, "Non trovo aggiornamenti in {0}. Se la repo è privata serve un token: tieni premuto “Cerca aggiornamenti”.", da(a)) }
                    catch (e: SecurityException) { Log.w("Posta", "aggiornamenti: $e"); Testi.di(a, "Gli aggiornamenti di questa repo non sono firmati con la chiave di questa app.") }
                    catch (e: Exception) { Log.i("Posta", "aggiornamenti: $e"); Testi.di(a, "Non riesco a cercare aggiornamenti: controlla il collegamento a Internet.") } finally { gira.set(false) }
                esito(t)
            }, "aggiornamenti").start()
        }
        /** Tries a repo and a token before they are saved: reads and checks the notice, installs nothing. */
        fun prova(c: Context, repo: String?, gettone: String?, esito: (String) -> Unit) {
            if (Canale.FIRMA.isEmpty()) { esito(Testi.di(c, "Questa versione non si aggiorna da sola.")); return }
            val a = c.applicationContext
            Thread({
                esito(try { Testi.di(a, "Funziona: l'ultima versione è la {0}.", avviso(ultima(repo ?: nostra, gettone)).versione) }
                catch (e: Manca) { if (e.stato == 401) Testi.di(a, "GitHub non accetta il token: è scaduto o sbagliato.") else if (gettone == null) Testi.di(a, "Non trovo aggiornamenti qui. Se la repo è privata serve il token.") else Testi.di(a, "Non trovo aggiornamenti qui: controlla la repo e che il token possa leggerla.") }
                catch (e: SecurityException) { Testi.di(a, "Gli aggiornamenti di questa repo non sono firmati con la chiave di questa app.") }
                catch (e: Exception) { Log.i("Posta", "aggiornamenti: $e"); Testi.di(a, "Non riesco a cercare aggiornamenti: controlla il collegamento a Internet.") })
            }, "aggiornamenti").start()
        }
        private class Manca(val stato: Int) : IOException("HTTP $stato")
        private val nostra get() = Pacchetto.repo(Canale.BASE) ?: ""
        /** "user/repo" the updates come from. */
        fun da(c: Context) = Dati.aggiornaDa(c) ?: nostra
        private fun chiedi(indirizzo: String, gettone: String? = null, tipo: String? = null): HttpsURLConnection {
            var u = URL(indirizzo)
            // Ordinary certificates. GitHub sends elsewhere for the files: followed by hand, encrypted only, and the token doesn't go along.
            repeat(6) {
                if (u.protocol != "https") throw IOException("rinvio non cifrato")
                val h = u.openConnection() as HttpsURLConnection
                h.connectTimeout = 15_000; h.readTimeout = 20_000; h.useCaches = false; h.instanceFollowRedirects = false
                h.setRequestProperty("Accept-Encoding", "identity")
                if (tipo != null) h.setRequestProperty("Accept", tipo)
                if (gettone != null && Pacchetto.conGettone(u)) h.setRequestProperty("Authorization", "Bearer $gettone")
                val s = h.responseCode
                if (s == 200) return h
                val poi = h.getHeaderField("Location"); h.disconnect()
                if (s !in 301..308 || poi == null) throw if (s in listOf(401, 403, 404)) Manca(s) else IOException("HTTP $s")
                u = URL(u, poi)
            }
            throw IOException("troppi rinvii")
        }
        /** Opens a file of the latest release by name. A private repo answers only through the API. */
        private fun ultima(repo: String, g: String?): (String, String?) -> HttpsURLConnection {
            if (g == null) return { nome, versione -> chiedi("https://github.com/$repo/releases/" + (if (versione == null) "latest/download/" else "download/v$versione/") + nome) }
            val h = chiedi("https://api.github.com/repos/$repo/releases/latest", g, "application/vnd.github+json"); val o = ByteArrayOutputStream()
            try { h.inputStream.use { copia(it, o, 2L shl 20) } } finally { h.disconnect() }
            val l = JSONObject(o.toString("UTF-8")).optJSONArray("assets").oggetti()
            return { nome, _ -> chiedi(l.find { it.optString("name") == nome }?.optString("url") ?: throw Manca(404), g, "application/octet-stream") }
        }
        /** Copia al massimo `max` byte: oltre, è un errore. */
        private fun copia(i: InputStream, o: OutputStream, max: Long) {
            val b = ByteArray(65536); var tot = 0L
            while (true) { val n = i.read(b); if (n <= 0) return; tot += n; if (tot > max) throw IOException("più grande del previsto"); o.write(b, 0, n) }
        }
        private fun avviso(apri: (String, String?) -> HttpsURLConnection): Pacchetto {
            val h = apri("ultima.txt", null); val o = ByteArrayOutputStream()
            try { h.inputStream.use { copia(it, o, 65536) } } finally { h.disconnect() }
            val a = JSONObject(Pacchetto.verificato(o.toByteArray(), Canale.FIRMA) ?: throw SecurityException("la firma dell'aggiornamento non è valida"))
            val x = a.optJSONObject("android")
            return Pacchetto(a.optString("versione"), x?.optString("file"), x?.optString("sha256"), x?.optLong("misura") ?: 0)
        }
        /** The version announced by the latest release, if newer than this one. */
        private fun trova(c: Context, apri: (String, String?) -> HttpsURLConnection) = avviso(apri).takeIf { it.buono(Dati.versione(c)) }
        private fun scarica(c: Context): String {
            val apri = ultima(da(c), Dati.gettoneGitHub(c)); val p = trova(c, apri); val d = File(c.cacheDir, "aggiornamento")
            if (p == null) { d.deleteRecursively(); return Testi.di(c, "Hai già la versione più recente.") }
            installa(c, prendi(c, p, apri), p.versione!!, false)
            return Testi.di(c, "La versione {0} è pronta: conferma nella finestra di Android.", p.versione)
        }
        /** The package, downloaded unless it is already here, and checked against the signed notice. */
        private fun prendi(c: Context, p: Pacchetto, apri: (String, String?) -> HttpsURLConnection): File {
            val d = File(c.cacheDir, "aggiornamento"); val f = File(d, "Posta-${p.versione}.apk")
            if (p.sha256 != impronta(f)) {
                d.deleteRecursively(); d.mkdirs()
                val h = apri(p.file!!, p.versione); h.readTimeout = 60_000
                try { h.inputStream.use { i -> f.outputStream().use { copia(i, it, p.misura) } } } finally { h.disconnect() }
                if (p.sha256 != impronta(f)) { f.delete(); throw IOException("il pacchetto non corrisponde a quello firmato") }
            }
            return f
        }
        private fun impronta(f: File): String? {
            val m = MessageDigest.getInstance("SHA-256")
            try { f.inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n <= 0) break; m.update(b, 0, n) } } } catch (e: IOException) { return null }
            return m.digest().joinToString("") { "%02x".format(it) }
        }
        private fun installa(c: Context, f: File, versione: String, sola: Boolean) {
            val q = c.packageManager.packageInstaller
            for (s in q.mySessions) try { q.abandonSession(s.sessionId) } catch (e: RuntimeException) { Log.i("Posta", "sessione: $e") }
            val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            p.setAppPackageName(c.packageName)
            p.setSize(f.length())
            // By itself without Android's window, when Android agrees; asked by hand, the window always shows.
            if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(if (sola) PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED else PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            val id = q.createSession(p)
            q.openSession(id).use { s ->
                f.inputStream().use { i -> s.openWrite("posta.apk", 0, f.length()).use { o -> i.copyTo(o); s.fsync(o) } }
                // Android ci scrive dentro l'esito, quindi dev'essere modificabile; è diretto solo a questa classe.
                val i = Intent(c, Aggiorna::class.java).setAction(ESITO).putExtra("versione", versione).putExtra("sola", sola)
                s.commit(PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender)
            }
        }
    }
}
