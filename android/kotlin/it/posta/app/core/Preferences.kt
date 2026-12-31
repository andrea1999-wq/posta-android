package it.posta.app

import org.json.JSONObject

/** The preferences are on the server and apply on every device. */
internal object Preferences {
    fun change(s: Screen, keyName: String, amount: Any, done: () -> Unit = {}) {
        val me = Mail.me ?: return
        val added = JSONObject(Mail.prefs.toString()).put(keyName, amount)
        s.perform({ Api.obj(s, "PUT", "/api/preferences", added) }) { p ->
            me.put("preferences", if (p.has("theme")) p else added)
            done()
        }
    }
}
