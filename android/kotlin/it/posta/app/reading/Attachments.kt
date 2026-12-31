package it.posta.app

import android.content.*
import android.net.Uri
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.View
import org.json.JSONObject

/**
 * The attachments of a message: the rest is downloaded, attached messages (.eml) and electronic invoices are read here,
 * also one inside another.
 */
internal class Attachments(
    private val s: Screen,
    private val q: MailRef,
    private val connection: (Uri) -> Unit,
    /** What the check of the message said, if it's over. */
    private val check: () -> JSONObject? = { null },
) {
    private val v = s.v

    /** `rootOf` hangs from the message itself, `inner` is the way down from there, as in web/src/core/api.ts. */
    private fun pathOf(rootOf: JSONObject, inner: List<Int>) =
        q.asked +
            "&" +
            (rootOf.str("part")?.let { "part=" + Api.escape(it) } ?: "index=${rootOf.getInt("index")}") +
            if (inner.isEmpty()) "" else "&inside=" + inner.joinToString(".")

    /** With a virus inside, only after a yes. */
    private fun whenSafe(l: List<JSONObject>, go: () -> Unit) {
        val bad =
            blockedIn(
                check()?.optJSONArray("blocked")?.let { b -> (0 until b.length()).map { i -> b.optString(i) } },
                l.map { it.optString("filename") },
            )
        if (bad.isEmpty()) go()
        else
            s.ask(
                s.tr("Allegato pericoloso"),
                s.tr("L'antivirus ha bloccato {0}. Aprilo solo se sai per certo cos'è.", bad.joinToString(", ")),
                s.tr("Scarica lo stesso"),
                red = true,
            ) {
                go()
            }
    }

    /** All the rows; with two or more there's also a button for the whole lot. */
    fun rows(
        l: List<JSONObject>,
        subject: String?,
        inner: List<Int> = emptyList(),
        rootOf: JSONObject? = null,
    ): List<View> =
        l.map { mailRow(it, if (rootOf == null) inner else inner + it.getInt("index"), rootOf ?: it) } +
            if (l.size < 2) emptyList<View>()
            else
                listOf<View>(
                    v.button(s.tr("Scarica tutti ({0})", l.size), false, R.drawable.i_download, tall = 42) {
                            whenSafe(if (rootOf == null) l else listOf(rootOf)) { all(l, subject, inner, rootOf) }
                        }
                        .apply { layoutParams = spot(CORRECT, below = v.dp(12)) }
                )

    fun mailRow(x: JSONObject, inner: List<Int> = emptyList(), rootOf: JSONObject = x): View {
        val label = x.optString("filename")
        val message = eMessage(label, x.optString("mimeType"))
        val invoice = !message && x.optBoolean("invoice")
        val pdf = label.endsWith(".pdf", ignoreCase = true)
        // A PDF is already made to be read: the invoice inside it has a button of its own.
        val reads = Store.pdfInside(s) && (pdf || PdfReader.isPdf(x))
        val open: () -> Unit =
            if (message) ({ readFrom(x, inner, rootOf) })
            else if (invoice && !pdf) ({ invoice(x, inner, rootOf) })
            else if (reads)
                ({
                    s.startActivity(
                        Intent(s, PdfReader::class.java).putExtra("nome", label).putExtra("dove", pathOf(rootOf, inner))
                    )
                })
            else ({ download(x, inner, rootOf) })
        val tap = { whenSafe(listOf(rootOf), open) }
        val apart = message || invoice || reads
        val end =
            if (apart)
                v.glyph(R.drawable.i_download, s.tr("Scarica"), v.col.muted, 0, 40, 17) {
                    whenSafe(listOf(rootOf)) { download(x, inner, rootOf) }
                }
            else v.figure(R.drawable.i_download, v.col.muted, 17)
        return v.row(
                v.figure(if (invoice) R.drawable.i_receipt else R.drawable.i_attachment, v.col.accent, 18),
                v.caption(label, 14.5, true, rows = 1).apply {
                    layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(11) }
                    ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                },
                v.caption(
                        android.text.format.Formatter.formatShortFileSize(s, x.optLong("size")),
                        13,
                        hue = v.col.muted,
                    )
                    .apply { setPadding(v.dp(10), 0, v.dp(10), 0) },
            )
            .apply {
                if (invoice && pdf)
                    addView(
                        v.glyph(R.drawable.i_receipt, s.tr("Vedi la fattura"), v.col.accent, 0, 40, 18) {
                            whenSafe(listOf(rootOf)) { invoice(x, inner, rootOf) }
                        }
                    )
                addView(end)
                background = v.tap(v.rounded(v.col.surface2, 16))
                setPadding(v.dp(14), 0, v.dp(if (apart) 4 else 14), 0)
                minimumHeight = v.dp(50)
                accessibilityDelegate = Ui.PUSH
                layoutParams = spot(below = v.dp(8))
                setOnClickListener { tap() }
            }
    }

    /** An electronic invoice on a sheet like the one of the pixels: the server reads it, here it's only drawn. */
    private fun invoice(x: JSONObject, inner: List<Int>, rootOf: JSONObject) {
        val f = Sheet(s, s.tr("Fattura"))
        f.push(v.button(s.tr("Scarica"), false, R.drawable.i_download) { download(x, inner, rootOf) })
        f.body.addView(v.spin())
        f.openUp()
        s.perform(
            { Api.obj(s, "GET", "/api/attachment/invoice?" + pathOf(rootOf, inner), timeout = 75_000) },
            { e ->
                f.body.removeAllViews()
                f.body.addView(v.caption(Api.explain(s, e), 15, hue = v.col.text2))
            },
        ) { d ->
            if (f.isOpen) {
                f.body.removeAllViews()
                reveal(f, d)
            }
        }
    }

    private fun reveal(f: Sheet, d: JSONObject) {
        fun wide(x: View) = x.apply { layoutParams = spot(0, bulk = 1f) }
        for (i in d.optJSONArray("invoices").subjects()) {
            f.body.addView(
                v.row(
                    wide(v.caption(i.optString("title"), 19, true)),
                    v.caption(i.optString("total"), 19, true, v.col.accent).apply { setPadding(v.dp(12), 0, 0, 0) },
                )
            )
            f.body.addView(
                v.caption(
                        listOfNotNull(
                                i.str("date")?.ifEmpty { null },
                                i.str("format")?.ifEmpty { null },
                                if (i.optBoolean("signed")) s.tr("Firmata (firma non verificata)") else null,
                            )
                            .joinToString(" · "),
                        13.5,
                        hue = v.col.muted,
                    )
                    .apply { setPadding(0, v.dp(3), 0, v.dp(12)) }
            )
            for (z in i.optJSONArray("sections").subjects()) {
                f.body.addView(v.labelOf(z.optString("title")))
                f.body.addView(
                    v.stack(0).apply {
                        background = v.rounded(v.col.surface2, 16)
                        setPadding(v.dp(14), v.dp(6), v.dp(14), v.dp(6))
                        layoutParams = spot(below = v.dp(16))
                        for (r in z.optJSONArray("rows").subjects()) {
                            val label = v.caption(r.optString("label"), 14, hue = v.col.text2)
                            val note = r.str("note")?.ifEmpty { null }
                            val left =
                                if (note == null) label
                                else
                                    v.stack(
                                        0,
                                        label.apply { setTextColor(v.col.caption) },
                                        v.caption(note, 13, hue = v.col.muted),
                                    )
                            addView(
                                v.row(
                                        left.apply { layoutParams = spot(0, bulk = 1f) },
                                        v.caption(r.optString("value"), 14.5, true).apply {
                                            layoutParams =
                                                if (z.optBoolean("lines")) spot(CORRECT) else spot(0, bulk = 1.5f)
                                            gravity = android.view.Gravity.END
                                            setTextIsSelectable(true)
                                            setPadding(v.dp(12), 0, 0, 0)
                                        },
                                    )
                                    .apply {
                                        gravity = android.view.Gravity.TOP
                                        setPadding(0, v.dp(6), 0, v.dp(6))
                                    }
                            )
                        }
                    }
                )
            }
        }
        d.str("warning")?.let { f.body.addView(v.explain(it)) }
    }

    /** An attached message, on its own sheet. A server older than 0.22.3 can't open it: it is offered to download. */
    private fun readFrom(x: JSONObject, inner: List<Int>, rootOf: JSONObject) {
        val f = Sheet(s, x.optString("filename"), whole = true)
        f.push(v.button(s.tr("Scarica"), false, R.drawable.i_download) { download(x, inner, rootOf) })
        fun upload(pictures: Boolean) {
            f.body.removeAllViews()
            f.body.addView(v.spin())
            s.perform(
                {
                    Api.obj(
                        s,
                        "GET",
                        "/api/attachment/message?" + pathOf(rootOf, inner) + if (pictures) "&remote=1" else "",
                        timeout = 75_000,
                    )
                },
                { e ->
                    f.body.removeAllViews()
                    f.body.addView(
                        v.caption(
                            if (e is Api.Failure && e.status == 404 && inner.isEmpty())
                                s.tr("Non posso aprirlo qui: scaricalo.")
                            else Api.explain(s, e),
                            15,
                            hue = v.col.text2,
                        )
                    )
                },
            ) { d ->
                if (f.isOpen) {
                    f.body.removeAllViews()
                    reveal(f, d, inner, rootOf) { upload(true) }
                }
            }
        }
        f.openUp()
        upload(false)
    }

    private fun reveal(f: Sheet, d: JSONObject, inner: List<Int>, rootOf: JSONObject, withPictures: () -> Unit) {
        val html = d.str("html")
        val attachments = d.optJSONArray("attachments").subjects().filter { html == null || !it.optBoolean("inline") }
        f.body.addView(
            v.caption(d.str("subject") ?: s.tr("(senza oggetto)"), 19, true).apply { setTextIsSelectable(true) }
        )
        f.body.addView(
            v.caption("", 13.5, hue = v.col.text2).apply {
                text =
                    android.text.TextUtils.concat(
                        Addresses.drawn(
                            v,
                            Addresses.rows(d.people("from"), d.people("to"), d.people("cc"), emptyList(), s::tr),
                        ),
                        d.str("date")?.let { "\n\n" + When.full(s, instant(it)) } ?: "",
                    )
                setTextIsSelectable(true)
                setPadding(0, v.dp(6), 0, v.dp(12))
            }
        )
        val blocked = d.optInt("remoteContentBlocked")
        if (html != null && blocked > 0 && !d.optBoolean("remoteContentLoaded"))
            f.body.addView(
                v.note(
                    R.drawable.i_no_images,
                    s.tr("Contenuti esterni bloccati ({0}) per proteggere la tua privacy.", blocked),
                    v.button(s.tr("Mostra immagini"), false, tall = 40) { withPictures() },
                )
            )
        for (r in rows(attachments, d.str("subject"), inner, rootOf)) f.body.addView(r)
        fun caption(t: String) =
            v.caption("", 16).apply {
                autoLinkMask = Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES
                text = t
                setLinkTextColor(v.col.accent)
                setTextIsSelectable(true)
                movementMethod = LinkMovementMethod.getInstance()
            }
        if (html == null) {
            f.body.addView(caption(d.str("text") ?: ""))
            return
        }
        val p =
            try {
                Page(s, connection)
            } catch (e: RuntimeException) {
                f.body.addView(
                    caption(
                        d.str("text")
                            ?: s.tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio.")
                    )
                )
                return
            }
        p.reveal(html, d.optString("css"), d.str("htmlStyle") == "designed", v.col)
        f.body.addView(p, spot())
    }

    /** Fetches one attachment and leaves it where the settings say; some kinds then open by themselves. */
    fun download(x: JSONObject, inner: List<Int> = emptyList(), rootOf: JSONObject = x) {
        val label = Downloads.fileName(x.optString("filename"))
        val declared = x.optString("mimeType")
        val kind = Downloads.mimeType(label, declared)
        s.notice(s.tr("Scarico {0}…", label))
        val c = s.applicationContext
        val batch = Downloads.Batch(c)
        s.perform(
            { batch.write(label, kind) { fetch(c, inner, rootOf) } },
            { e -> s.notice(s.tr("{0} non scaricato: {1}", label, Api.explain(s, e))) },
        ) { u ->
            s.notice(
                if (batch.fellBack) s.tr("La cartella scelta non c’è più: {0} è in Download", label)
                else s.tr("{0} è in {1}", label, batch.where),
                s.tr("Apri"),
            ) { s ->
                Downloads.show(s, u, kind)
            }
            // Nothing opens by itself from the spam, nor if in the meantime one went elsewhere.
            if (
                Screen.front &&
                    Mail.usage(q.mailbox, q.folder) != "junk" &&
                    Downloads.kindOf(label, declared)?.let { Downloads.canOpen(s, it) } == true
            )
                Downloads.show(s, u, kind)
        }
    }

    private fun fetch(c: Context, inner: List<Int>, rootOf: JSONObject) = Kept.attachment(c, pathOf(rootOf, inner))

    /** Every attachment, in a folder with the name of the message. One that fails doesn't stop the others. */
    private fun all(l: List<JSONObject>, subject: String?, inner: List<Int>, rootOf: JSONObject?) {
        val c = s.applicationContext
        val batch = Downloads.Batch(c, Downloads.folderName(subject))
        s.notice(s.tr("Scarico {0} allegati…", l.size))
        s.perform({
            var last: Exception? = null
            val done = l.count { x ->
                val label = Downloads.fileName(x.optString("filename"))
                try {
                    batch.write(label, Downloads.mimeType(label, x.optString("mimeType"))) {
                        fetch(c, if (rootOf == null) inner else inner + x.getInt("index"), rootOf ?: x)
                    }
                    true
                } catch (e: Api.GoneOut) {
                    throw e
                } catch (e: Exception) {
                    last = e
                    false
                }
            }
            if (done == 0) throw last!!
            done
        }) { done ->
            s.notice(
                if (done < l.size) s.tr("Scaricati {0} allegati su {1}, in {2}", done, l.size, batch.where)
                else s.tr("{0} allegati in {1}", done, batch.where)
            )
        }
    }

    companion object {
        /** Which of these the antivirus has blocked; an older server doesn't say. */
        fun blockedIn(bad: List<String>?, labels: List<String>) = labels.filter { bad != null && it in bad }

        /** As web/src/reading/components/AttachmentViewer.tsx. */
        fun eMessage(label: String, kind: String) =
            kind == "message/rfc822" || label.endsWith(".eml", ignoreCase = true)
    }
}
