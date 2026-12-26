package it.posta.app

import android.app.*
import android.content.*
import android.content.pm.PackageInstaller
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
 * La prima volta Android chiede conferma, da allora si aggiorna da sola quando non la si sta usando.
 */
class Aggiorna : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != ESITO) return
        val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (s == PackageInstaller.STATUS_SUCCESS) return
        if (s != PackageInstaller.STATUS_PENDING_USER_ACTION) { Log.w("Posta", "aggiornamento non riuscito: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)); return }
        @Suppress("DEPRECATION") val conferma = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
        val v = i.getStringExtra("versione")
        Dati.di(c).edit().putString("proposta", v).apply()
        conferma.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Schermata.davanti) try { c.startActivity(conferma); return } catch (e: RuntimeException) { Log.i("Posta", "conferma: $e") }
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
        private const val DOPO = 3 * 3600_000L
        private const val RIPROVA = 14 * 60_000L
        private val gira = AtomicBoolean()
        @Volatile private var prossima = 0L

        /** Si può chiamare spesso: cerca solo quando è ora. `esito` se lo chiede l'utente. */
        fun cerca(c: Context, esito: ((String) -> Unit)? = null) {
            if (Canale.BASE.isEmpty()) { esito?.invoke(Testi.di(c, "Questa versione non si aggiorna da sola.")); return }
            if (esito == null && (SystemClock.elapsedRealtime() < prossima || Schermata.occupata())) return
            if (!gira.compareAndSet(false, true)) { esito?.invoke(Testi.di(c, "Sto già cercando.")); return }
            val a = c.applicationContext
            Thread({
                prossima = SystemClock.elapsedRealtime() + RIPROVA
                val t = try { prova(a, esito != null) } catch (e: Exception) { Log.i("Posta", "aggiornamenti: $e"); Testi.di(a, "Non riesco a cercare aggiornamenti: controlla il collegamento a Internet.") } finally { gira.set(false) }
                esito?.invoke(t)
            }, "aggiornamenti").start()
        }
        private fun chiedi(cosa: String): HttpsURLConnection {
            // Certificati normali. GitHub rinvia a un altro indirizzo: Android segue i rinvii solo se restano cifrati.
            val h = URL(Canale.BASE + "/" + cosa).openConnection() as HttpsURLConnection
            h.connectTimeout = 15_000; h.readTimeout = 20_000; h.useCaches = false
            h.setRequestProperty("Accept-Encoding", "identity")
            val s = h.responseCode
            if (s != 200) { h.disconnect(); throw IOException("HTTP $s") }
            return h
        }
        /** Copia al massimo `max` byte: oltre, è un errore. */
        private fun copia(i: InputStream, o: OutputStream, max: Long) {
            val b = ByteArray(65536); var tot = 0L
            while (true) { val n = i.read(b); if (n <= 0) return; tot += n; if (tot > max) throw IOException("più grande del previsto"); o.write(b, 0, n) }
        }
        private fun prova(c: Context, chiesto: Boolean): String {
            var h = chiedi("latest/download/ultima.txt")
            val o = ByteArrayOutputStream()
            try { h.inputStream.use { copia(it, o, 65536) } } finally { h.disconnect() }
            val a = JSONObject(Pacchetto.verificato(o.toByteArray(), Canale.FIRMA) ?: throw SecurityException("la firma dell'aggiornamento non è valida"))
            val x = a.optJSONObject("android")
            val p = Pacchetto(a.optString("versione"), x?.optString("file"), x?.optString("sha256"), x?.optLong("misura") ?: 0)
            val d = File(c.cacheDir, "aggiornamento")
            if (!p.buono(Dati.versione(c))) { d.deleteRecursively(); prossima = SystemClock.elapsedRealtime() + DOPO; return Testi.di(c, "Hai già la versione più recente.") }
            // Già proposta: non si ripete la domanda a ogni giro, basta l'avviso rimasto o il pulsante nelle impostazioni.
            if (!chiesto && p.versione == Dati.di(c).getString("proposta", null)) { prossima = SystemClock.elapsedRealtime() + DOPO; return "" }
            val f = File(d, "Posta-${p.versione}.apk")
            if (p.sha256 != impronta(f)) {
                d.deleteRecursively(); d.mkdirs()
                h = chiedi("download/v${p.versione}/${p.file}")
                h.readTimeout = 60_000
                try { h.inputStream.use { i -> f.outputStream().use { copia(i, it, p.misura) } } } finally { h.disconnect() }
                if (p.sha256 != impronta(f)) { f.delete(); throw SecurityException("il pacchetto non corrisponde a quello firmato") }
            }
            if (!chiesto && Schermata.occupata()) return ""
            installa(c, f, p.versione!!)
            return Testi.di(c, "Installo la versione {0}…", p.versione)
        }
        private fun impronta(f: File): String? {
            val m = MessageDigest.getInstance("SHA-256")
            try { f.inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n <= 0) break; m.update(b, 0, n) } } } catch (e: IOException) { return null }
            return m.digest().joinToString("") { "%02x".format(it) }
        }
        private fun installa(c: Context, f: File, versione: String) {
            val q = c.packageManager.packageInstaller
            for (s in q.mySessions) try { q.abandonSession(s.sessionId) } catch (e: RuntimeException) { Log.i("Posta", "sessione: $e") }
            val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            p.setAppPackageName(c.packageName)
            p.setSize(f.length())
            if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            val id = q.createSession(p)
            q.openSession(id).use { s ->
                f.inputStream().use { i -> s.openWrite("posta.apk", 0, f.length()).use { o -> i.copyTo(o); s.fsync(o) } }
                // Android ci scrive dentro l'esito, quindi dev'essere modificabile; è diretto solo a questa classe.
                val i = Intent(c, Aggiorna::class.java).setAction(ESITO).putExtra("versione", versione)
                s.commit(PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender)
            }
        }
    }
}
