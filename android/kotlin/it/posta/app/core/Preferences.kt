package it.posta.app

import org.json.JSONObject

/** Le preferenze stanno sul server e valgono su ogni dispositivo. */
internal object Preferences {
    fun change(s: Screen, keyName: String, amount: Any, done: () -> Unit = {}) {
        val io = Mail.io ?: return
        val newOnes = JSONObject(Mail.prefs.toString()).put(keyName, amount)
        s.perform({ Api.obj(s, "PUT", "/api/preferences", newOnes) }) { p -> io.put("preferences", if (p.has("theme")) p else newOnes); done() }
    }
}
