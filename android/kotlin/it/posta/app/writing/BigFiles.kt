package it.posta.app

import android.net.Uri
import android.widget.LinearLayout
import org.json.JSONObject

/** Uploading in pieces, as web/src/writing/bigFiles.ts: no Android here, so it can be tested. */
internal object Uploading {
    class Stopped : Exception()

    /** What the server answers: where to go on from, and the link when it's all there. */
    class Point(val after: Long, val link: String?)

    /** The connection or the service is momentarily missing: worth another try. */
    fun transient(e: Exception) =
        when (e) {
            is Api.GoneOut -> false
            is Api.Failure -> e.status in listOf(408, 503, 504)
            else -> e is java.io.IOException
        }

    fun submit(
        measured: Long,
        piece: Int,
        still: () -> Boolean,
        doneAll: (Long) -> Unit,
        waitFor: (Long) -> Unit,
        lock: Exception,
        one: (Long, Int) -> Point,
    ): String {
        var from = 0L
        var drops = 0
        while (true) {
            if (still()) throw Stopped()
            val p =
                try {
                    one(from, minOf(piece.toLong(), measured - from).toInt())
                } catch (e: Exception) {
                    if (still()) throw Stopped()
                    if (!transient(e) || ++drops > 5) throw e
                    waitFor(1000L * drops)
                    continue
                }
            if (p.link != null) return p.link
            if (p.after > from) drops = 0 else if (++drops > 5) throw lock
            from = p.after.coerceIn(0, measured)
            doneAll(from)
        }
    }
}

/** Files that don't fit in a message go to the user's own Google Drive or OneDrive, and the message carries a link. */
internal class BigFiles(private val s: Screen) {
    class File(val uri: Uri, val label: String, val kind: String, val measured: Long)

    class Link(val id: String, val url: String, val label: String, val measured: Long, val cloudDrive: String)

    private val v = s.v

    /** An older server doesn't have the page: then only the reason is said, as before. */
    fun propose(files: List<File>, reason: String, email: String, done: (List<Link>) -> Unit) =
        s.perform({ Api.obj(s, "GET", "/api/drives") }, { s.notice(reason) }) { reveal(it, files, reason, email, done) }

    private fun reveal(d: JSONObject, files: List<File>, reason: String, email: String, done: (List<Link>) -> Unit) {
        val mine = d.optJSONArray("drives").subjects()
        val rest = d.optJSONArray("available").strings().filter { it in DRIVES }
        if (mine.isEmpty() && rest.isEmpty()) return s.notice(reason)
        val f =
            Sheet(
                s,
                s.tr(
                    if (files.size == 1) "Il file è troppo grande per la mail"
                    else "I file sono troppo grandi per la mail"
                ),
            )
        f.body.addView(v.caption(reason, 15, hue = v.col.text2))
        if (mine.isEmpty()) {
            f.body.addView(
                v.caption(
                        s.tr("Puoi caricarlo nel tuo spazio e mandare un link. Prima collega il servizio che usi:"),
                        15,
                    )
                    .apply { layoutParams = spot(above = v.dp(12), below = v.dp(8)) }
            )
            f.body.addView(
                linkUp(f, rest, email) {
                    f.shut()
                    propose(files, reason, email, done)
                }
            )
            f.push(v.button(s.tr("Annulla"), false) { f.shut() })
            f.openUp()
            return
        }
        var chosen = mine[0]
        val explain = v.caption("", 15)
        val place = v.caption("", 14, hue = v.col.muted).apply { layoutParams = spot(above = v.dp(12)) }
        fun writeOut() {
            val n = label(chosen)
            explain.text =
                listOf(
                        s.tr("Chi riceve troverà nella mail un link per scaricare da {0}, non un allegato.", n),
                        s.tr("Chiunque abbia il link può aprire il file, ma non cambiarlo."),
                        s.tr("Il file occupa il tuo spazio e resta lì finché non lo elimini."),
                    )
                    .joinToString("\n") { "• $it" }
            place.text = n + " · " + chosen.optString("email")
        }
        writeOut()
        f.body.addView(
            explain.apply {
                setLineSpacing(0f, 1.15f)
                layoutParams = spot(above = v.dp(12))
            }
        )
        f.body.addView(place)
        if (mine.size > 1)
            f.body.addView(
                v.button(s.tr("Cambia"), false, tall = 40) {
                        s.choose(
                            s.tr("Dove caricarli"),
                            mine.map { x ->
                                Screen.Entry(
                                    label(x) + " · " + x.optString("email"),
                                    if (x.optString("kind") == "google") R.drawable.i_google
                                    else R.drawable.i_microsoft,
                                    x === chosen,
                                ) {
                                    chosen = x
                                    writeOut()
                                }
                            },
                        )
                    }
                    .apply { layoutParams = spot(above = v.dp(8)) }
            )
        f.push(
            v.button(s.tr("Annulla"), false) { f.shut() },
            v.button(s.tr("Carica e metti il link")) {
                f.shut()
                upload(chosen, files, done)
            },
        )
        f.openUp()
    }

    private fun upload(cloudDrive: JSONObject, files: List<File>, done: (List<Link>) -> Unit) {
        val grandTotal = files.sumOf { it.measured }.coerceAtLeast(1)
        val n = label(cloudDrive)
        val still = java.util.concurrent.atomic.AtomicBoolean()
        val f = Sheet(s, s.tr("Caricamento"))
        val bar =
            android.widget.ProgressBar(s, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progressTintList = android.content.res.ColorStateList.valueOf(v.col.accent)
            }
        val written = v.caption("", 14, hue = v.col.text2)
        fun mark(x: Long) {
            bar.progress = (x * 1000 / grandTotal).toInt()
            written.text = s.tr("Carico su {0}: {1}% di {2}", n, x * 100 / grandTotal, Weight.mega(grandTotal))
        }
        mark(0)
        f.body.addView(bar)
        f.body.addView(written)
        f.push(v.button(s.tr("Annulla"), false) { f.shut() })
        // Closing it, in any way, stops the upload.
        var finished = false
        f.closed = { if (!finished) still.set(true) }
        f.openUp()
        val lock = java.io.IOException(s.tr("Il caricamento non va avanti: riprova più tardi."))
        val c = s.applicationContext
        s.perform(
            {
                val readyAll = ArrayList<Link>()
                var before = 0L
                try {
                    for (x in files) {
                        val r =
                            Api.obj(
                                c,
                                "POST",
                                "/api/uploads",
                                JSONObject()
                                    .put("driveId", cloudDrive.optString("id"))
                                    .put("name", x.label)
                                    .put("type", x.kind)
                                    .put("size", x.measured),
                                60_000,
                            )
                        val id = r.getString("id")
                        val already = before
                        try {
                            Reader(c, x.uri).use { l ->
                                val url =
                                    Uploading.submit(
                                        x.measured,
                                        r.getInt("chunk"),
                                        { still.get() || s.isDestroyed },
                                        { k -> Screen.THREAD.post { mark(already + k) } },
                                        Thread::sleep,
                                        lock,
                                    ) { from, howMany ->
                                        val b = l.piece(from, howMany)
                                        val p =
                                            Api.openUp(
                                                    c,
                                                    "PUT",
                                                    "/api/uploads/" + Api.escape(id) + "?from=$from",
                                                    "application/octet-stream",
                                                    600_000,
                                                ) { o ->
                                                    o.write(b)
                                                }
                                                .inputStream
                                                .use { JSONObject(Net.readFrom(it, 65536)) }
                                        Uploading.Point(p.getLong("next"), p.str("url"))
                                    }
                                readyAll += Link(id, url, x.label, x.measured, n)
                            }
                        } catch (e: Exception) {
                            throwAway(c, id)
                            throw e
                        }
                        before += x.measured
                        val sent = before
                        Screen.THREAD.post { mark(sent) }
                    }
                    if (still.get()) throw Uploading.Stopped()
                    readyAll
                } catch (e: Exception) {
                    readyAll.forEach { throwAway(c, it.id) }
                    throw e
                }
            },
            { e ->
                finished = true
                f.shut()
                if (e !is Uploading.Stopped) s.showError(e)
            },
        ) {
            finished = true
            f.shut()
            if (still.get()) it.forEach { x -> takeAway(c, x.id) } else done(it)
        }
    }

    /** In the settings: the connected spaces, and connecting others. */
    fun settingsBox(): LinearLayout {
        val c = v.tab().apply { visibility = android.view.View.GONE }
        fun redraw(d: JSONObject) {
            val mine = d.optJSONArray("drives").subjects()
            val rest = d.optJSONArray("available").strings().filter { it in DRIVES }
            c.removeAllViews()
            c.visibility = if (mine.isEmpty() && rest.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
            c.addView(v.labelOf(s.tr("File troppo grandi per una mail")))
            if (mine.isNotEmpty())
                c.addView(
                    v.listing(
                        mine.map { x ->
                            v.row(
                                v.caption(label(x) + " · " + x.optString("email"), 15.5, rows = 1).apply {
                                    layoutParams = spot(0, bulk = 1f)
                                },
                                v.glyph(R.drawable.i_close, s.tr("Scollega"), inner = 17) {
                                    s.ask(
                                        s.tr("Scollegare {0}?", label(x)),
                                        s.tr("I file già caricati e i loro link restano."),
                                        s.tr("Scollega"),
                                        true,
                                    ) {
                                        s.perform({
                                            Api.obj(s, "DELETE", "/api/drives/" + Api.escape(x.optString("id")))
                                        }) {
                                            redraw(it)
                                        }
                                    }
                                },
                            )
                        }
                    )
                )
            for (who in rest) c.addView(
                v.button(
                        s.tr("Collega {0}", DRIVES.getValue(who)),
                        false,
                        if (who == "google") R.drawable.i_google else R.drawable.i_microsoft,
                    ) {
                        val f = Sheet(s, s.tr("Collega {0}", DRIVES.getValue(who)))
                        f.body.addView(
                            linkUp(f, listOf(who), "") {
                                f.shut()
                                s.perform({ Api.obj(s, "GET", "/api/drives") }) { redraw(it) }
                            }
                        )
                        f.openUp()
                    }
                    .apply { layoutParams = spot(above = v.dp(8)) }
            )
            c.addView(
                v.explain(
                    s.tr(
                        "Vanno nel tuo spazio e nella mail resta un link di sola lettura. Posta te lo chiede ogni volta, prima di caricare."
                    )
                )
            )
        }
        // An older server doesn't have them.
        s.perform({ Api.obj(s, "GET", "/api/drives") }, {}) { redraw(it) }
        return c
    }

    /** Connecting Google Drive alone, from the sign-ins. */
    fun linkUpGoogle(done: () -> Unit) {
        val f = Sheet(s, s.tr("Collega {0}", "Google Drive"))
        f.body.addView(
            linkUp(f, listOf("google"), "") {
                f.shut()
                done()
            }
        )
        f.openUp()
    }

    private fun linkUp(f: Sheet, who: List<String>, email: String, done: () -> Unit) =
        v.stack(8).apply {
            fun enter(x: String) {
                removeAllViews()
                addView(
                    FromTheSite(
                            f,
                            x,
                            { JSONObject().put("email", email).put("displayName", "").put("color", "") },
                            file = true,
                        ) { _, _ ->
                            done()
                        }
                        .view
                )
            }
            if (who.size == 1) enter(who[0])
            else
                for (x in who) addView(
                    v.button(
                        s.tr("Collega {0}", DRIVES.getValue(x)),
                        false,
                        if (x == "google") R.drawable.i_google else R.drawable.i_microsoft,
                    ) {
                        enter(x)
                    }
                )
        }

    private fun label(d: JSONObject) = DRIVES[d.optString("kind")] ?: d.optString("kind")

    /** The chosen file from any point: it's read again from the start only when going back. */
    private class Reader(private val c: android.content.Context, private val u: Uri) : java.io.Closeable {
        private var i: java.io.InputStream? = null
        private var here = 0L

        fun piece(from: Long, howMany: Int): ByteArray {
            if (i == null || from < here) {
                i?.close()
                i = c.contentResolver.openInputStream(u) ?: throw Lacking()
                here = 0
            }
            val x = i!!
            while (here < from) {
                val n = x.skip(from - here)
                if (n > 0) here += n else if (x.read() < 0) throw Lacking() else here++
            }
            val b = ByteArray(howMany)
            var n = 0
            while (n < howMany) {
                val k = x.read(b, n, howMany - n)
                if (k < 0) throw Lacking()
                n += k
            }
            here += howMany
            return b
        }

        override fun close() {
            i?.close()
        }
    }

    /** The file has gone or got shorter meanwhile: trying again is useless. */
    private class Lacking : IllegalStateException("file")

    companion object {
        val DRIVES = mapOf("google" to "Google Drive", "microsoft" to "OneDrive")

        private fun throwAway(c: android.content.Context, id: String) {
            try {
                Api.text(c, "DELETE", "/api/uploads/" + Api.escape(id))
            } catch (e: Exception) {}
        }

        /** Stops an upload, or deletes the file just uploaded. */
        fun takeAway(c: android.content.Context, id: String) = Screen.THREADS.execute { throwAway(c, id) }
    }
}
