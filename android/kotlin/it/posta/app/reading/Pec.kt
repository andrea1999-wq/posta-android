package it.posta.app

import org.json.JSONObject

/**
 * Italian certified mail (PEC): the real message is inside the envelope of the provider, as an attachment. As
 * web/src/reading/pec.ts.
 */
internal object Pec {
    private val GOOD = listOf("accettazione", "avvenuta-consegna", "presa-in-carico")
    /** What changes between the envelope and the message inside. */
    private val CONTENTS =
        listOf(
            "text",
            "html",
            "css",
            "htmlStyle",
            "partial",
            "remoteContentBlocked",
            "remoteContentLoaded",
            "attachments",
        )

    /** The real message, to show in place of the envelope. A receipt is read as it is. */
    fun original(d: JSONObject): JSONObject? =
        d.optJSONObject("pec")
            ?.takeIf { it.optString("kind") != "receipt" }
            ?.let {
                d.optJSONArray("attachments").subjects().find { it.optString("filename").equals("postacert.eml", true) }
            }

    /** An anomaly, or a receipt that says it didn't arrive. */
    fun trouble(p: JSONObject) =
        p.optString("kind") == "anomaly" || p.optString("kind") == "receipt" && p.optString("receipt") !in GOOD

    /**
     * What the envelope declares. Never "certified" said by us: the signature isn't verified, and anyone can write
     * those headers.
     */
    fun label(p: JSONObject, tr: (String) -> String): String {
        val t =
            when (p.optString("kind")) {
                "message" ->
                    tr("Posta certificata (PEC): questo è il messaggio originale, dentro la busta del gestore.")
                "anomaly" -> tr("Busta di anomalia PEC: il messaggio non arriva da una casella certificata.")
                else ->
                    when (p.optString("receipt")) {
                        "accettazione" -> tr("Ricevuta PEC: il gestore ha accettato il messaggio.")
                        "avvenuta-consegna" -> tr("Ricevuta PEC: il messaggio è stato consegnato.")
                        "presa-in-carico" ->
                            tr("Ricevuta PEC: il gestore del destinatario ha preso in carico il messaggio.")
                        "non-accettazione" -> tr("Ricevuta PEC: il gestore non ha accettato il messaggio.")
                        "preavviso-errore-consegna" -> tr("Ricevuta PEC: il messaggio non risulta ancora consegnato.")
                        "rilevazione-virus" -> tr("Ricevuta PEC: il messaggio è stato fermato per un virus.")
                        else -> tr("Ricevuta PEC: il messaggio non è stato consegnato.")
                    }
            }
        return t + " " + tr("La firma del gestore non è verificata.")
    }

    /** Reads the message inside, if there is one, and puts it in view. */
    fun open(s: android.content.Context, q: MailRef, d: JSONObject, pictures: Boolean) {
        val a = original(d) ?: return
        if (d.has("other")) return
        put(
            d,
            a,
            Api.obj(
                s,
                "GET",
                "/api/attachment/message?" +
                    q.asked +
                    "&" +
                    (a.str("part")?.let { "part=" + Api.escape(it) } ?: "index=${a.optInt("index")}") +
                    if (pictures) "&remote=1" else "",
                timeout = 75_000,
            ),
        )
    }

    /** `a`: the attachment the message `m` was in. Its own attachments are reached through it. */
    fun put(d: JSONObject, a: JSONObject, m: JSONObject) {
        d.put(
                "other",
                JSONObject().apply { for (k in CONTENTS) m.opt(k)?.takeIf { k != "partial" }?.let { put(k, it) } },
            )
            .put("envelope", a)
        swapEnvelope(d)
    }

    /** From the message to its envelope, and back. */
    fun swapEnvelope(d: JSONObject) {
        val other = d.optJSONObject("other") ?: return
        val now = JSONObject()
        for (k in CONTENTS) {
            d.opt(k)?.let { now.put(k, it) }
            d.put(k, other.opt(k))
        }
        d.put("other", now).put("inside", !d.optBoolean("inside"))
    }
}
