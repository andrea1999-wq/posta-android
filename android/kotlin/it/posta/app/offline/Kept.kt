package it.posta.app

import android.content.Context
import java.io.*
import org.json.*

/**
 * The mail of the last days kept on this phone, to be read when the server can't be reached; encrypted as the rest of
 * what stays here (`Vault.kt`). Always there: one only chooses its room. While the copy is shown one can read and
 * search, not act. Not on the main thread, unless said.
 */
internal object Kept {
    /** The cursor of a list made here: the server has never seen it. */
    const val HERE = "offline:"
    private const val PAGE = 100
    private const val DAY = 86_400_000L
    private const val ROWS = "righe"
    val vault =
        Vault(
            { File(it.noBackupFilesDir, "copia") },
            "posta-copia",
            { megabytes(it).toLong() shl 20 },
            /** The heaviest attachment kept. */
            40 shl 20,
            400 * DAY,
            lasting = true,
        )
    private var rows: HashMap<MailRef, JSONObject>? = null
    /** The server didn't answer: what is shown is the copy. Also from the main thread. */
    @Volatile
    var away = false
        private set

    // ---- the choices, on this phone ----------------------------------------------------------------------

    private const val DAYS = 90
    /** How often it is brought up to date. */
    const val EVERY = 60 * 60_000L
    /** How long the server has before the copy is shown in its place. */
    const val WAIT = 5_000L

    fun megabytes(c: Context) = Store.of(c).getInt("copiaMb", 1000)

    fun onlyWifi(c: Context) = Store.of(c).getBoolean("copiaWifi", true)

    /** When the last round ended; 0: never. */
    fun updated(c: Context) = Store.of(c).getLong("copiaDel", 0)

    /** The server answered, or it didn't. True if it changed. */
    fun away(yes: Boolean): Boolean {
        val before = away
        away = yes
        return before != away
    }

    /** The server isn't there, or it is the mailbox's own service that doesn't answer. */
    fun lost(e: Exception) = Api.unreachable(e) || e is Api.Failure && (e.status == 502 || e.status == 504)

    // ---- what is kept ------------------------------------------------------------------------------------

    private fun body(q: MailRef) = "m " + q.asked

    /** Older than this isn't kept. */
    fun since() = System.currentTimeMillis() - DAYS * DAY

    private fun all(c: Context): HashMap<MailRef, JSONObject> =
        rows
            ?: HashMap<MailRef, JSONObject>().also { m ->
                vault.json(c, ROWS)?.optJSONArray("l").subjects().forEach { m[MailRef(it)] = it }
                rows = m
            }

    @Synchronized fun messages(c: Context) = all(c).values.map(::Message)

    fun save(c: Context, from: Int = vault.turn) {
        val t = synchronized(this) { JSONObject().put("l", JSONArray(all(c).values)).toString() }
        vault.save(c, ROWS, t.toByteArray(), from)
    }

    /** Written down and out of memory, until they are needed again. */
    @Synchronized
    fun rest(c: Context, from: Int = vault.turn) {
        if (rows == null || Collect.working) return
        save(c, from)
        rows = null
    }

    /** The rows of a list just arrived from the server. */
    @Synchronized
    fun remember(c: Context, j: JSONObject) {
        if (j.optBoolean("stale")) return
        val day = since()
        val l = all(c)
        for (m in j.optJSONArray("messages").subjects() + j.optJSONArray("related").subjects()) if (
            instant(m.str("date")) >= day
        )
            l[MailRef(m)] = m
    }

    /** An action the server carried out. */
    @Synchronized
    fun acted(c: Context, which: List<MailRef>, deed: JSONObject) {
        val k = deed.optString("type")
        if (k != "seen" && k != "flagged") return drop(c, which)
        for (q in which) all(c)[q]?.put(k, deed.optBoolean("value"))
    }

    @Synchronized
    fun drop(c: Context, which: Collection<MailRef>) {
        for (q in which) {
            all(c).remove(q)
            vault.forget(c, body(q))
        }
    }

    /** Those that have become too old go, with their text. */
    fun trim(c: Context) {
        val day = since()
        drop(c, messages(c).filter { it.data < day }.map { it.mailRef })
        vault.room(c)
    }

    /**
     * Those in these folders that the server no longer lists. Only among `before`: one arrived meanwhile isn't missing,
     * it is new.
     */
    fun gone(c: Context, before: Set<MailRef>, seen: Set<MailRef>, places: Set<Pair<String, String>>) =
        drop(c, before.filter { it !in seen && (it.mailbox to it.folder) in places })

    fun has(c: Context, q: MailRef) = vault.has(c, body(q))

    /** Its age on disk is that of the message: when the room is over, the oldest mail goes first. */
    fun put(c: Context, q: MailRef, d: JSONObject, date: Long, from: Int = vault.turn) {
        if (date >= since()) vault.save(c, body(q), d.toString().toByteArray(), from, date)
    }

    fun message(c: Context, q: MailRef) = vault.json(c, body(q))

    // ---- in place of the server --------------------------------------------------------------------------

    /**
     * What the server would answer, from the copy. Null: never collected yet, an empty list would look like an empty
     * mailbox.
     */
    fun list(c: Context, d: Where, cursor: String?): JSONObject? {
        if (updated(c) == 0L) return null
        val (here, others) = Find.pick(messages(c), d) { q -> message(c, q)?.optString("text").orEmpty() }
        val from = minOf(cursor?.removePrefix(HERE)?.toIntOrNull() ?: 0, here.size)
        val to = minOf(from + PAGE, here.size)
        fun rows(l: List<Message>) = synchronized(this) { JSONArray(l.mapNotNull { all(c)[it.mailRef] }) }
        return JSONObject()
            .put("copy", true)
            .put("messages", rows(here.subList(from, to)))
            .put("related", rows(if (from == 0) others else emptyList()))
            .apply { if (to < here.size) put("cursor", HERE + to) }
    }

    /** What the server says at this address, and what it said last time if it isn't there. */
    fun text(c: Context, route: String): String =
        try {
            val from = vault.turn
            Api.text(c, "GET", route).also { vault.save(c, "r $route", it.toByteArray(), from) }
        } catch (e: IOException) {
            if (!lost(e)) throw e
            vault.load(c, "r $route")?.toString(Charsets.UTF_8) ?: throw e
        }

    /** An attachment: from the server, and once opened from here too. */
    fun attachment(c: Context, asked: String): InputStream {
        val from = vault.turn
        return try {
            val h = Api.openUp(c, "GET", "/api/attachment?$asked", timeout = 120_000)
            val n = h.contentLengthLong
            // Kept only if it isn't too big to go through the memory.
            if (n !in 0..(20L shl 20)) h.inputStream
            else
                h.inputStream
                    .use { it.readBytes() }
                    .let {
                        vault.save(c, "a $asked", it, from)
                        ByteArrayInputStream(it)
                    }
        } catch (e: IOException) {
            if (!lost(e)) throw e
            ByteArrayInputStream(vault.load(c, "a $asked") ?: throw e)
        }
    }

    /** Signed out. Also from the main thread. */
    fun emptyOut(c: Context) {
        synchronized(this) { rows = null }
        away = false
        vault.emptyOut(c)
        Store.of(c).edit().remove("copiaDel").apply()
    }
}
