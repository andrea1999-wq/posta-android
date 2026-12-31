package it.posta.app

import android.app.NotificationManager
import android.content.*
import android.os.*
import android.widget.Toast
import org.json.*

/**
 * The buttons under a notification: mark as read, archive, delete, copy the one-time code. The notification leaves only
 * once the server has done it.
 */
class NoticeAction : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val tag = i.data?.schemeSpecificPart ?: return
        val mailRef = JSONObject(i.getStringExtra("rif") ?: return)
        if (i.action == Notices.COPY) {
            // The notification stays: the message can still be marked as read or deleted. From Android 13 the system
            // says it's copied.
            Store.copySecret(c, i.getStringExtra("codice") ?: return)
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(c, Texts.of(c, "Copiato"), Toast.LENGTH_SHORT).show()
            return
        }
        val deed = JSONObject().put("type", i.action).apply { if (i.action == "seen") put("value", true) }
        val waiting = goAsync()
        Thread {
            val e =
                try {
                    Api.text(
                        c,
                        "POST",
                        "/api/messages/actions",
                        JSONObject().put("messages", JSONArray().put(mailRef)).put("action", deed),
                        9_000,
                    )
                    null
                } catch (x: Exception) {
                    x
                }
            Handler(Looper.getMainLooper()).post {
                if (e == null) {
                    c.getSystemService(NotificationManager::class.java).cancel(tag, Notices.N_MAIL)
                    Notices.collect(c, setOf(tag))
                    Screen.news()
                } else Toast.makeText(c, Api.explain(c, e), Toast.LENGTH_LONG).show()
                waiting.finish()
            }
        }
            .start()
    }
}
