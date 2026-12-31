package it.posta.app

import android.content.Context
import android.net.*
import android.os.*
import android.util.Log
import java.io.IOException
import org.json.*

/**
 * The round that fills the copy, as web/src/offline/collect.ts: the lists of the last days, then the messages still
 * missing.
 */
internal object Collect {
    private class Stopped : IOException("fermata")

    @Volatile
    var working = false
        private set

    private var latest = 0L

    /**
     * From the app in front and from the notices: when it's time. With the server away it's tried again a little
     * sooner.
     */
    fun tick(c: Context) {
        if (Store.signIn(c) == null || Kept.onlyWifi(c) && !unmetered(c)) return
        if (latest == 0L || SystemClock.elapsedRealtime() - latest >= if (Kept.away) 60_000L else Kept.EVERY)
            collectNow(c)
    }

    /** A network one doesn't pay by weight. */
    private fun unmetered(c: Context) =
        c.getSystemService(ConnectivityManager::class.java).run {
            getNetworkCapabilities(activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
        }

    @Synchronized
    fun collectNow(x: Context) {
        val c = x.applicationContext
        if (working) return
        working = true
        latest = SystemClock.elapsedRealtime()
        Thread(
                {
                    val lock =
                        c.getSystemService(PowerManager::class.java)
                            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Posta:copia")
                    lock.acquire(10 * 60_000L)
                    var back = false
                    val from = Kept.vault.turn
                    try {
                        round(c, from)
                        checkSameSession(from)
                        Store.of(c).edit().putLong("copiaDel", System.currentTimeMillis()).commit()
                        back = Kept.away(false)
                    } catch (e: IOException) {
                        if (Kept.lost(e)) back = Kept.away(true)
                        Log.i("Posta", "copia: " + e.javaClass.simpleName)
                    } catch (e: JSONException) {
                        Log.w("Posta", "copia illeggibile")
                    } finally {
                        working = false
                        if (!Screen.front) Kept.rest(c, from) else if (Kept.vault.turn == from) Kept.save(c, from)
                        if (lock.isHeld) lock.release()
                    }
                    if (back) Screen.THREAD.post { Screen.news() }
                },
                "copia",
            )
            .apply { priority = Thread.MIN_PRIORITY }
            .start()
    }

    /** Signed out meanwhile. */
    private fun checkSameSession(from: Int) {
        if (Kept.vault.turn != from) throw Stopped()
    }

    private fun round(c: Context, from: Int) {
        // An older server doesn't give the messages for the copy.
        if (!Mail.has(JSONObject(Kept.text(c, "/api/me")).optString("version"), "1.25", "0.40")) throw Stopped()
        Kept.text(c, "/api/accounts")
        val folders = JSONArray(Kept.text(c, "/api/folders")).subjects()
        for (f in listOf("INBOX", Where.SENT)) pages(c, from, f, folders)
        Kept.trim(c)
        // It can be read from now on, while the texts come.
        Kept.save(c, from)
        var bad = 0
        Kept.messages(c)
            .filter { !Kept.has(c, it.mailRef) }
            .sortedByDescending { it.data }
            .forEachIndexed { n, m ->
                checkSameSession(from)
                // The newest first, until the room chosen is almost full.
                if (n % 20 == 0 && Kept.vault.nearlyFull(c)) return
                try {
                    Kept.put(c, m.mailRef, fetchMessage(c, m.mailRef), m.data, from)
                    bad = 0
                } catch (e: Api.Failure) {
                    if (e is Api.GoneOut || Api.unreachable(e)) throw e
                    if (e.expired || e.status == 404) Kept.drop(c, listOf(m.mailRef)) else if (++bad > 5) return
                }
                // Slowly: whoever is reading comes first.
                SystemClock.sleep(120)
            }
    }

    /** The server doesn't take it as opened. With the pictures inside, which on the phone would come apart. */
    private fun fetchMessage(c: Context, q: MailRef): JSONObject {
        val d = Api.obj(c, "GET", "/api/offline/message?" + q.asked, timeout = 75_000)
        d.str("html")
            ?.takeIf { d.optBoolean("partial") }
            ?.let { h -> d.put("html", Page.filled(h, Page.fetched(c, q, d, h))).put("partial", false) }
        Pec.open(c, q, d, false)
        return d
    }

    /** All the pages, back to the day; what the server no longer has there goes from here too. */
    private fun pages(c: Context, from: Int, folder: String, folders: List<JSONObject>) {
        val before = Kept.messages(c).mapTo(HashSet()) { it.mailRef }
        val seen = HashSet<MailRef>()
        val silent = HashSet<String>()
        var cursor: String? = null
        do {
            val j =
                Api.obj(
                    c,
                    "GET",
                    "/api/messages?limit=100" +
                        (if (folder == "INBOX") "" else "&folder=" + Api.escape(folder)) +
                        if (cursor == null) "" else "&cursor=" + Api.escape(cursor),
                    timeout = 60_000,
                )
            checkSameSession(from)
            if (j.optBoolean("reset") || j.optBoolean("stale")) return
            Kept.remember(c, j)
            j.optJSONArray("errors").subjects().mapTo(silent) { it.optString("accountId") }
            silent += j.optJSONArray("pending").strings()
            val l = j.optJSONArray("messages").subjects().map(::Message)
            l.mapTo(seen) { it.mailRef }
            cursor = j.str("cursor")?.takeIf { l.isEmpty() || l.any { it.data >= Kept.since() } }
        } while (cursor != null)
        Kept.gone(c, before, seen, places(folder, folders, silent))
    }

    /** The folders this list is made of; those of a mailbox that didn't answer aren't looked at. */
    fun places(folder: String, folders: List<JSONObject>, silent: Set<String>): Set<Pair<String, String>> =
        folders
            .filter { it.optString("accountId") !in silent }
            .flatMap { m ->
                m.optJSONArray("folders")
                    .subjects()
                    .filter {
                        if (folder == "INBOX") it.optString("path") == "INBOX" else it.optString("specialUse") == "sent"
                    }
                    .map { m.optString("accountId") to it.optString("path") }
            }
            .toSet()
}
