package it.mail.app

import android.content.*
import android.net.Uri
import android.provider.MediaStore
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.View
import java.io.IOException
import org.json.JSONObject

/** The attachments of a message: the rest is downloaded, attached messages (.eml) are read here, also one inside another. */
internal class Attachments(private val s: Screen, private val q: MailRef, private val connection: (Uri) -> Unit) {
    private val v = s.v
    /** `radice` hangs from the message itself, `dentro` is the way down from there, as in web/src/api.ts. */
    private fun asked(rootOf: JSONObject, dentro: List<Int>) = q.asked + "&" + (rootOf.str("part")?.let { "part=" + Api.q(it) } ?: "index=${rootOf.getInt("index")}") + if (dentro.isEmpty()) "" else "&inside=" + dentro.joinToString(".")

    fun mailRow(x: JSONObject, dentro: List<Int> = emptyList(), rootOf: JSONObject = x): View {
        val opens = eMessage(x.optString("filename"), x.optString("mimeType"))
        val down = v.glyph(R.drawable.i_download, s.tr("Scarica"), v.col.muted, 0, 40, 17) { download(x, dentro, rootOf) }
        return v.row(v.figure(R.drawable.i_attachment, v.col.accent, 18), v.caption(x.optString("filename"), 14.5, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(11) }; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }, v.caption(android.text.format.Formatter.formatShortFileSize(s, x.optLong("size")), 13, hue = v.col.muted).apply { setPadding(v.dp(10), 0, v.dp(10), 0) }, if (opens) down else v.figure(R.drawable.i_download, v.col.muted, 17))
            .apply { background = v.tap(v.rounded(v.col.surface2, 16)); setPadding(v.dp(14), 0, v.dp(if (opens) 4 else 14), 0); minimumHeight = v.dp(50); accessibilityDelegate = Ui.PUSH; layoutParams = spot(below = v.dp(8)); setOnClickListener { if (opens) readFrom(x, dentro, rootOf) else download(x, dentro, rootOf) } }
    }

    /** An attached message, on its own sheet. A server older than 0.22.3 can't open it: it is offered to download. */
    private fun readFrom(x: JSONObject, dentro: List<Int>, rootOf: JSONObject) {
        val f = Sheet(s, x.optString("filename"), whole = true)
        f.push(v.button(s.tr("Scarica"), false, R.drawable.i_download) { download(x, dentro, rootOf) })
        fun upload(pictures: Boolean) {
            f.bodyOf.removeAllViews(); f.bodyOf.addView(v.spin())
            s.perform({ Api.ogg(s, "GET", "/api/attachment/message?" + asked(rootOf, dentro) + if (pictures) "&remote=1" else "", timeSpan = 75_000) }, { e ->
                f.bodyOf.removeAllViews(); f.bodyOf.addView(v.caption(if (e is Api.Failure && e.status == 404 && dentro.isEmpty()) s.tr("Non posso aprirlo qui: scaricalo.") else Api.explain(s, e), 15, hue = v.col.text2))
            }) { d -> if (f.isOpen) { f.bodyOf.removeAllViews(); reveal(f, d, dentro, rootOf) { upload(true) } } }
        }
        f.openUp(); upload(false)
    }
    private fun reveal(f: Sheet, d: JSONObject, dentro: List<Int>, rootOf: JSONObject, withPictures: () -> Unit) {
        val html = d.str("html"); val attachments = d.optJSONArray("attachments").subjects().filter { html == null || !it.optBoolean("inline") }
        f.bodyOf.addView(v.caption(d.str("subject") ?: s.tr("(senza oggetto)"), 19, true).apply { setTextIsSelectable(true) })
        f.bodyOf.addView(v.caption("", 13.5, hue = v.col.text2).apply { text = android.text.TextUtils.concat(Addresses.drawn(v, Addresses.rows(d.people("from"), d.people("to"), d.people("cc"), emptyList(), s::tr)), d.str("date")?.let { "\n\n" + When.wholeOne(s, instant(it)) } ?: ""); setTextIsSelectable(true); setPadding(0, v.dp(6), 0, v.dp(12)) })
        val blocked = d.optInt("remoteContentBlocked")
        if (html != null && blocked > 0 && !d.optBoolean("remoteContentLoaded")) f.bodyOf.addView(v.note(R.drawable.i_no_images, s.tr("Contenuti esterni bloccati ({0}) per proteggere la tua privacy.", blocked), v.button(s.tr("Mostra immagini"), false, tall = 40) { withPictures() }))
        for (a in attachments) f.bodyOf.addView(mailRow(a, dentro + a.getInt("index"), rootOf))
        fun caption(t: String) = v.caption("", 16).apply { autoLinkMask = Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES; text = t; setLinkTextColor(v.col.accent); setTextIsSelectable(true); movementMethod = LinkMovementMethod.getInstance() }
        if (html == null) { f.bodyOf.addView(caption(d.str("text") ?: "")); return }
        val p = try { Page(s, connection) } catch (e: RuntimeException) { f.bodyOf.addView(caption(d.str("text") ?: s.tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio."))); return }
        p.reveal(html, d.optString("css"), d.str("htmlStyle") == "designed", v.col); f.bodyOf.addView(p, spot())
    }

    /** Attachments end up in Download. */
    fun download(x: JSONObject, dentro: List<Int> = emptyList(), rootOf: JSONObject = x) {
        val label = x.optString("filename").replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|]"), "_").take(150).ifBlank { "allegato" }; val kind = x.optString("mimeType").ifEmpty { "application/octet-stream" }
        s.notice(s.tr("Scarico {0}…", label))
        val c = s.applicationContext; val r = s.contentResolver
        s.perform({
            val h = Api.openUp(c, "GET", "/api/attachment?" + asked(rootOf, dentro), timeSpan = 120_000)
            val k = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, label); put(MediaStore.Downloads.MIME_TYPE, kind); put(MediaStore.Downloads.IS_PENDING, 1) }
            val u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, k) ?: throw IOException("Download")
            try { h.inputStream.use { i -> r.openOutputStream(u)!!.use { i.copyTo(it) } } } catch (e: Exception) { r.delete(u, null, null); throw e }
            k.clear(); k.put(MediaStore.Downloads.IS_PENDING, 0); r.update(u, k, null, null)
            u
        }, { e -> s.notice(s.tr("{0} non scaricato: {1}", label, Api.explain(s, e))) }) { u ->
            s.notice(s.tr("{0} è in Download", label), s.tr("Apri")) { s -> try { s.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, kind).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (e: ActivityNotFoundException) { s.notice(s.tr("Nessuna app per aprire questo file")) } }
        }
    }

    companion object {
        /** As web/src/components/AttachmentViewer.tsx. */
        fun eMessage(label: String, kind: String) = kind == "message/rfc822" || label.endsWith(".eml", ignoreCase = true)
    }
}
