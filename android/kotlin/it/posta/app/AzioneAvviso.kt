package it.posta.app

import android.app.NotificationManager
import android.content.*
import android.os.*
import android.widget.Toast
import org.json.*

/** The buttons under a notification: mark as read, archive, delete. The notification leaves only once the server has done it. */
class AzioneAvviso : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (Dati.blocco(c) || i.getStringExtra("base") != Dati.base(c)) return
        val tag = i.data?.schemeSpecificPart ?: return; val rif = JSONObject(i.getStringExtra("rif") ?: return)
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
