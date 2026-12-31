package it.posta.app

import android.net.Uri
import org.json.JSONObject

/** An .ics opened from the phone, from the downloads or from another app: its appointments, to be put in a calendar. */
internal object EventFile {
    /** As on the server (format/received.rs). */
    const val LARGEST = 2 * 1024 * 1024

    /**
     * Only what another app hands over ("content"): the address of a file could be made to point inside this app's own
     * folder.
     */
    fun isOne(u: Uri?) = u != null && u.scheme == "content"

    fun open(s: Screen, u: Uri) =
        s.perform(
            {
                val version = Mail.me?.optString("version") ?: JSONObject(Kept.text(s, "/api/me")).optString("version")
                if (!Mail.has(version, "1.38", "99")) null
                else (s.contentResolver.openInputStream(u) ?: throw java.io.IOException("file")).use(::textIn)
            },
            { s.notice(s.tr("Questo file non si riesce a leggere.")) },
        ) { t ->
            if (t == null) s.notice(s.tr("Per aprire i file .ics il server di Posta va aggiornato."))
            else if (t.isEmpty()) s.notice(s.tr("Questo file è troppo grande per essere un evento."))
            else show(s, t)
        }

    /**
     * Its text, empty if it's too large. Old programs don't write UTF-8: then each byte is a character, as on the
     * server.
     */
    fun textIn(i: java.io.InputStream): String {
        val o = java.io.ByteArrayOutputStream()
        val b = ByteArray(8192)
        while (true) {
            val n = i.read(b)
            if (n < 0) break
            o.write(b, 0, n)
            if (o.size() > LARGEST) return ""
        }
        return try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(o.toByteArray())).toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            String(o.toByteArray(), Charsets.ISO_8859_1)
        }
    }

    private fun show(s: Screen, content: String) {
        val f = Sheet(s, s.tr("Evento"))
        val said = s.v.explain(s.tr("Un momento…"))
        val origin =
            InviteOrigin.OnDevice(content) { e ->
                if (e == null) f.body.removeView(said) else said.text = Api.explain(s, e)
            }
        val events = Invites(s, origin, listOf(JSONObject().put("mimeType", "text/calendar")))
        f.body.addView(said)
        f.body.addView(events.view)
        f.openUp()
        events.look()
    }
}
