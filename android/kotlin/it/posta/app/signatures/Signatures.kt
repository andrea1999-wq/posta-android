package it.posta.app

import android.content.Context
import org.json.*

/**
 * Which signature goes under a message, as signatures/choose.ts on the site. The list stays in memory while the app is
 * open.
 */
internal object Signatures {
    @Volatile
    var all = emptyList<JSONObject>()
        private set

    /** A server that has them. An older one has a plain text for each mailbox. */
    val known
        get() = Mail.prefs.has("signatureUse")

    /** The signatures for everybody, put in by the server while a message leaves. */
    val officeKnown
        get() = Mail.knows("1.29", "99")

    /** What will be added to a message of this mailbox, said to whoever writes; null if nothing. */
    fun office(c: Context, r: JSONObject): String? {
        val instead = r.optJSONArray("instead").strings()
        val below = r.optJSONArray("below").strings()
        val names = (instead.take(1) + below).joinToString(", ")
        return if (instead.isNotEmpty())
            Texts.of(c, "Alla partenza la tua firma lascia il posto a quella decisa da chi gestisce: {0}", names)
        else if (below.isNotEmpty()) Texts.of(c, "Alla partenza sotto la tua firma si aggiunge: {0}", names) else null
    }

    /**
     * Reads them again; to call away from the screen. The first time the server gives a name to those written before,
     * and notes where each one goes.
     */
    fun load(c: Context) {
        if (!known) return
        all = Api.listing(c, "/api/signatures")
        if (Mail.prefs.isNull("signatureUse")) {
            val me = Api.obj(c, "GET", "/api/me")
            Screen.THREAD.post { Mail.me = me }
        }
    }

    fun forgetIt() {
        all = emptyList()
    }

    /** Put in the list what the server has just saved, or take it away (`x` null). */
    fun put(id: String, x: JSONObject?) {
        val n = all.indexOfFirst { it.optString("id") == id }
        all =
            if (x == null) all.filterIndexed { i, _ -> i != n }
            else if (n < 0) all + x else all.mapIndexed { i, y -> if (i == n) x else y }
    }

    /** With an id it changes that one, without it makes a new one. */
    fun save(c: Context, x: JSONObject): JSONObject {
        val id = x.str("id")
        return (if (id == null) Api.obj(c, "POST", "/api/signatures", x)
            else Api.obj(c, "PUT", "/api/signatures/" + Api.escape(id), x))
            .also { put(it.optString("id"), it) }
    }

    fun using(): JSONObject =
        Mail.prefs.optJSONObject("signatureUse")?.let { JSONObject(it.toString()) }
            ?: JSONObject().put("line", true).put("photo", 800).put("boxes", JSONObject())

    fun template(x: JSONObject) = x.optBoolean("template")

    /** Those a mailbox can use: its own, and those for all. Without a mailbox (empty) only those for all. */
    fun usable(l: List<JSONObject>, account: String) = l.filter {
        !template(it) && it.str("accountId").let { a -> a == null || a == account }
    }

    /** The one that goes by itself. One since deleted, or moved to another mailbox, counts as not chosen. */
    fun chosen(l: List<JSONObject>, using: JSONObject, account: String, reply: Boolean): JSONObject? {
        val mine = usable(l, account)
        val boxes = using.optJSONObject("boxes")
        for ((mailbox, kind) in
            listOf(account to "reply", "" to "reply", account to "fresh", "" to "fresh").drop(if (reply) 0 else 2)) {
            val b = boxes?.optJSONObject(mailbox) ?: continue
            if (b.isNull(kind)) continue
            val id = b.optString(kind)
            if (id.isEmpty()) return null
            mine
                .find { it.optString("id") == id }
                ?.let {
                    return it
                }
        }
        return null
    }

    /** What goes under the text. Without a signature its place stays, so that one can be put there later. */
    fun block(x: JSONObject?, line: Boolean) =
        "<div class=\"posta-firma\">" +
            (x?.let { (if (line) "<div>-- </div>" else "") + it.optString("html") } ?: "") +
            "</div>"

    /** Under a message of this mailbox. */
    fun under(account: String, reply: Boolean): String {
        if (known && all.isNotEmpty())
            return using().let { u -> block(chosen(all, u, account, reply), u.optBoolean("line", true)) }
        val old = (Mail.prefs.optJSONObject("signatures")?.str(account) ?: Mail.prefs.optString("signature")).trim()
        return if (old.isEmpty()) "" else "<div class=\"posta-firma\">-- <br>" + Page.fromText(old) + "</div>"
    }

    /** What the signature says, on one line. */
    fun plainText(x: JSONObject) =
        MARKS.entries
            .fold(x.optString("html").replace(Regex("<[^>]*>"), " ")) { t, (k, y) -> t.replace(k, y) }
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(90)

    private val MARKS =
        linkedMapOf("&nbsp;" to " ", "&middot;" to "·", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&amp;" to "&")

    /** Without its id it's a new one; in the same place its name says so. */
    fun copy(x: JSONObject, to: String?, named: (String) -> String): JSONObject {
        val y = JSONObject(x.toString())
        y.remove("id")
        if (y.str("accountId") == to) y.put("name", named(x.optString("name")).take(60))
        return y.put("accountId", to ?: JSONObject.NULL)
    }
}
