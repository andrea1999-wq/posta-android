package it.posta.app

import android.content.Intent
import android.net.Uri
import android.os.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.*

// The attachments and the links to the big files. Part of Compose.

internal fun Compose.pickPhoto() =
    startActivityForResult(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
        2,
    )

internal fun Compose.putPhoto(u: Uri) =
    perform({ Photo.read(this, u) }) { src ->
        if (src == null) notice(tr("Immagine non leggibile"))
        else {
            caption.inText()
            caption.call("insertImage", src, 0, 0)
        }
    }

/** One line for each file, above the signature. */
internal fun Compose.putLink(l: List<BigFiles.Link>) {
    fun h(x: String) = TextUtils.htmlEncode(x)
    for (f in l) caption.call(
        "insert",
        "<div data-file=\"\"><a href=\"${h(f.url)}\">${h(f.label)}</a> (${h(Weight.mega(f.measured))}, ${h(f.cloudDrive)})</div>",
    )
}

internal fun Compose.removeLink(f: BigFiles.Link) {
    caption.call("removeLink", f.url)
    linked -= f
    orphans -= f.id
    BigFiles.takeAway(applicationContext, f.id)
}

internal fun Compose.drawAttachments() {
    attachments.removeAllViews()
    fun one(label: String, measured: Long, takeAway: () -> Unit) =
        attachments.addView(
            v.row(
                    v.figure(R.drawable.i_attachment, v.col.text2, 18),
                    v.caption(label, 14, rows = 1).apply {
                        layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(10) }
                    },
                    v.caption(
                        if (measured >= 0) android.text.format.Formatter.formatShortFileSize(this, measured) else "",
                        12,
                        hue = v.col.muted,
                    ),
                    v.glyph(R.drawable.i_close, tr("Togli {0}", label)) {
                        takeAway()
                        drawAttachments()
                    },
                )
                .apply {
                    background = v.rounded(v.col.surface2, 16)
                    setPadding(v.dp(14), 0, v.dp(4), 0)
                    minimumHeight = v.dp(48)
                    layoutParams = spot(above = v.dp(8))
                }
        )
    for (x in oldAttachments.toList()) one(x.optString("filename"), x.optLong("size", -1)) { oldAttachments -= x }
    for (x in new.toList()) one(x.label, x.measured) { new -= x }
    val max = limit()
    val withWeight = max >= 0 && attachments.childCount > 0
    for (x in linked.toList()) one(x.label + " · " + x.cloudDrive, x.measured) { removeLink(x) }
    if (withWeight)
        attachments.addView(
            v.caption(
                    tr("{0} su {1} al massimo", Weight.mega(bulk()), Weight.mega(max)),
                    12.5,
                    hue = if (bulk() > max) v.col.danger else v.col.muted,
                )
                .apply { setPadding(v.dp(14), v.dp(8), 0, 0) }
        )
}
