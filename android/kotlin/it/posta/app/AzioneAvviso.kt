package it.posta.app

import android.app.NotificationManager
import android.content.*
import android.os.*
import android.widget.Toast
import org.json.*

/** The buttons under a notification: mark as read, archive, delete, copy the one-time code. The notification leaves only once the server has done it. */
class AzioneAvviso : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val tag = i.data?.schemeSpecificPart ?: return; val rif = JSONObject(i.getStringExtra("rif") ?: return)
        if (i.action == Avvisi.COPIA) {
            // The notification stays: the message can still be marked as read or deleted. From Android 13 the system says it's copied.
            Dati.copiaSegreto(c, i.getStringExtra("codice") ?: return)
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(c, Testi.di(c, "Copiato"), Toast.LENGTH_SHORT).show()
            return
        }
        val azione = JSONObject().put("type", i.action).apply { if (i.action == "seen") put("value", true) }
        val attesa = goAsync()
        Thread {
            val e = try { Api.testo(c, "POST", "/api/messages/actions", JSONObject().put("messages", JSONArray().put(rif)).put("action", azione), 9_000); null } catch (x: Exception) { x }
            Handler(Looper.getMainLooper()).post {
                if (e == null) { c.getSystemService(NotificationManager::class.java).cancel(tag, Avvisi.N_POSTA); Avvisi.raccogli(c, setOf(tag)); Schermata.novita() }
                else Toast.makeText(c, Api.spiega(c, e), Toast.LENGTH_LONG).show()
                attesa.finish()
            }
        }.start()
    }
}
