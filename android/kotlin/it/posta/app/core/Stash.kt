package it.posta.app

import android.content.Context
import java.io.File
import org.json.JSONObject

/**
 * Messages already opened and the lists as they were last time, kept on the phone: they open at once and without asking
 * the server again. Encrypted with a key that only this phone can open, in the folder Android empties by itself when
 * room is short. Signing out throws it all away. Never from the main thread, except `emptyOut`.
 */
internal object Stash {
    private val vault =
        Vault({ File(it.cacheDir, "scorta") }, "posta-scorta", { 80L shl 20 }, 6 shl 20, 7 * 86_400_000L)
    val turn
        get() = vault.turn

    /** What may have changed on its own stays out: openings, snoozes, warnings, drafts, pictures not loaded. */
    fun keepable(d: JSONObject) =
        !d.has("reads") &&
            d.str("snoozedUntil") == null &&
            !d.optBoolean("draft") &&
            d.optJSONArray("spam").strings().isEmpty() &&
            (d.optInt("remoteContentBlocked") == 0 || d.optBoolean("remoteContentLoaded"))

    /** A whole first page, from every mailbox. */
    fun isWhole(j: JSONObject) =
        !j.optBoolean("stale") &&
            (j.optJSONArray("pending")?.length() ?: 0) == 0 &&
            (j.optJSONArray("errors")?.length() ?: 0) == 0

    fun mailMessage(q: MailRef, p: JSONObject) =
        "m ${q.asked} ${p.optBoolean("blockTrackers")} ${p.optBoolean("alwaysShowImages")} ${p.optBoolean("imagesEverywhere")}"

    fun list(d: Where) = "l ${d.mailbox}\n${d.folder}\n${d.notRead}\n${d.search.trim().lowercase()}"

    fun readFrom(c: Context, entry: String): JSONObject? = vault.json(c, entry)

    /** `from`: `turn` when it was asked for. */
    fun writeOut(c: Context, entry: String, j: JSONObject, from: Int) =
        vault.save(c, entry, j.toString().toByteArray(), from)

    /** All of it: signing out, or a choice that changes how messages look. */
    fun emptyOut(c: Context) = vault.emptyOut(c)
}
