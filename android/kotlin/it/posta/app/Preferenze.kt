package it.posta.app

import org.json.JSONObject

/** Le preferenze stanno sul server e valgono su ogni dispositivo. */
internal object Preferenze {
    fun cambia(s: Schermata, chiave: String, valore: Any, fatto: () -> Unit = {}) {
        val io = Posta.io ?: return
        val nuove = JSONObject(Posta.preferenze.toString()).put(chiave, valore)
        s.fai({ Api.ogg(s, "PUT", "/api/preferences", nuove) }) { p -> io.put("preferences", if (p.has("theme")) p else nuove); fatto() }
    }
}
