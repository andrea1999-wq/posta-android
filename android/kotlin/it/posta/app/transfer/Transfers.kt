package it.posta.app

import android.content.Context
import android.net.Uri
import android.os.*
import android.provider.*
import java.io.IOException
import org.json.JSONObject

/**
 * The files of a mailbox: saved as they come from the server, or sent to it a piece at a time. As web/src/transfer on
 * the site. They go on with the page of the settings closed.
 */
internal object Transfers {
    /** On the server, waiting for its password. */
    class Arrived(val id: String, val label: String, val mailbox: String, val folder: String?)

    /** Being uploaded: how much, in hundredths. */
    class Going(val label: String) {
        @Volatile var percent = 0
        @Volatile var stop = false
    }

    // What the page shows; only from the main thread.
    var going: Going? = null
        private set

    /** The file with a password, and whether the one given was wrong. */
    var locked: Pair<Arrived, Boolean>? = null
        private set

    /** An export asked for just now, being saved here. */
    var saving = false
        private set

    var changed: () -> Unit = {}

    private fun run(c: Context, what: () -> Unit, end: (Exception?) -> Unit) =
        Thread(
                {
                    // A resting phone would stop halfway.
                    val lock =
                        c.getSystemService(PowerManager::class.java)
                            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Posta:trasferimento")
                    lock.acquire(6 * 3_600_000L)
                    val e =
                        try {
                            what()
                            null
                        } catch (e: Exception) {
                            e
                        } finally {
                            if (lock.isHeld) lock.release()
                        }
                    Screen.THREAD.post {
                        end(e)
                        changed()
                    }
                },
                "trasferimento",
            )
            .start()

    /** Downloads the mailbox, or one folder, into `to`. If it stops halfway the file goes away. */
    fun export(x: Context, mailbox: String, folder: String, password: String, to: Uri) {
        val c = x.applicationContext
        val id = java.util.UUID.randomUUID().toString()
        saving = true
        changed()
        run(
            c,
            {
                try {
                    // `locked`: without the password the server refuses, rather than leave the file open.
                    if (password.isNotEmpty())
                        Api.text(c, "POST", "/api/export", JSONObject().put("id", id).put("password", password))
                    val route =
                        "/api/export?id=$id&accountId=" +
                            Api.escape(mailbox) +
                            (if (folder.isEmpty()) "" else "&folder=" + Api.escape(folder)) +
                            if (password.isEmpty()) "" else "&locked=1"
                    Api.openUp(c, "GET", route, timeout = 600_000).inputStream.use { i ->
                        (c.contentResolver.openOutputStream(to) ?: throw IOException("file")).use {
                            i.copyTo(it, 65_536)
                        }
                    }
                } catch (e: Exception) {
                    try {
                        DocumentsContract.deleteDocument(c.contentResolver, to)
                    } catch (x: Exception) {}
                    throw e
                }
            },
        ) { e ->
            saving = false
            if (e == null) Screen.say(Texts.of(c, "Salvato: {0}", nameAndSize(c, to).first))
            else if (e is Api.Failure) Screen.say(Api.explain(c, e))
        }
    }

    /** Sends the file, then starts the import. */
    fun import(x: Context, mailbox: String, folder: String?, from: Uri) {
        val c = x.applicationContext
        val (label, size) = nameAndSize(c, from)
        val g = Going(label)
        going = g
        changed()
        var arrived: Arrived? = null
        run(
            c,
            {
                if (size <= 0) throw Api.Failure(Texts.of(c, "Non riesco a leggere il file."), 0)
                val r = Api.obj(c, "POST", "/api/import", JSONObject().put("name", label).put("size", size))
                val id = r.getString("id")
                try {
                    send(c, from, id, size, maxOf(1, r.optInt("chunk")), g)
                    arrived = Arrived(id, label, mailbox, folder)
                } catch (e: Exception) {
                    throwAway(c, id)
                    throw e
                }
            },
        ) { e ->
            going = null
            val f = arrived
            if (f != null) begin(c, f, "") else if (e !is Uploading.Stopped && e != null) Screen.say(Api.explain(c, e))
        }
    }

    private fun send(c: Context, from: Uri, id: String, size: Long, chunk: Int, g: Going) {
        var input = c.contentResolver.openInputStream(from) ?: throw IOException("file")
        var at = 0L
        try {
            Uploading.submit(
                size,
                chunk,
                { g.stop },
                { n ->
                    val p = (n * 100 / size).toInt()
                    if (p != g.percent) {
                        g.percent = p
                        Screen.THREAD.post { changed() }
                    }
                },
                { SystemClock.sleep(it) },
                IOException("fermo"),
            ) { offset, howMany ->
                // After a drop the server says where to go on from: the file is read again up to there.
                if (offset != at) {
                    input.close()
                    input = c.contentResolver.openInputStream(from) ?: throw IOException("file")
                    at = 0
                    while (at < offset) {
                        val n = input.skip(offset - at)
                        if (n <= 0) throw IOException("file")
                        at += n
                    }
                }
                val b = ByteArray(howMany)
                var n = 0
                while (n < howMany) {
                    val k = input.read(b, n, howMany - n)
                    if (k < 0) throw Api.Failure(Texts.of(c, "Non riesco a leggere il file."), 0)
                    n += k
                }
                at += n
                val j =
                    JSONObject(
                        Api.openUp(c, "PUT", "/api/import/$id?at=$offset", "application/octet-stream", 600_000) {
                                it.write(b)
                            }
                            .inputStream
                            .use { Net.readFrom(it, 65_536) }
                    )
                val after = j.optLong("received")
                Uploading.Point(after, if (after >= size) "" else null)
            }
        } finally {
            input.close()
        }
    }

    /** Starts the import. A file with a password stays on the server until the right one is written. */
    fun begin(x: Context, f: Arrived, password: String) {
        val c = x.applicationContext
        var asks = false
        run(
            c,
            {
                try {
                    Api.text(
                        c,
                        "POST",
                        "/api/import/${f.id}",
                        JSONObject().put("accountId", f.mailbox).put("folder", f.folder ?: JSONObject.NULL).apply {
                            if (password.isNotEmpty()) put("password", password)
                        },
                    )
                } catch (e: Api.Failure) {
                    if (e.status == 423) asks = true
                    else {
                        throwAway(c, f.id)
                        throw e
                    }
                }
            },
        ) { e ->
            locked = if (asks) f to password.isNotEmpty() else null
            if (e != null) Screen.say(Api.explain(c, e))
        }
    }

    fun giveUp(x: Context) {
        val c = x.applicationContext
        val f = locked?.first ?: return
        locked = null
        Screen.THREADS.execute { throwAway(c, f.id) }
        changed()
    }

    private fun throwAway(c: Context, id: String) {
        try {
            Api.text(c, "DELETE", "/api/import/$id")
        } catch (e: IOException) {}
    }

    /** Its name and its size. */
    fun nameAndSize(c: Context, u: Uri): Pair<String, Long> =
        try {
            c.contentResolver
                .query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { if (it.moveToFirst()) (it.getString(0) ?: "posta") to it.getLong(1) else null }
        } catch (e: RuntimeException) {
            null
        } ?: ("posta" to 0L)
}
