package it.posta.app

import android.os.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.*

// Starting from another message: replying, forwarding, a draft, and the original below. Part of Compose.

internal fun Compose.reply(way: String, d: JSONObject) {
    val my = mailbox().email.lowercase()
    val senders = d.people("from")
    val a0 = d.people("to")
    val own = senders.any { it.address.lowercase() == my }
    val o = d.optString("subject")
    val html = original(d)
    chain = JSONArray(d.optJSONArray("references").strings() + listOfNotNull(d.str("messageId")))
    val mailRef = MailRef(d).json()
    fun h(s: String) = TextUtils.htmlEncode(s)
    if (way == "forward") {
        subjectLine.setText(
            if (Regex("^\\s*(fwd?|wg|vs|i|inoltro)\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(o)) o else "Fwd: $o"
        )
        val t =
            listOfNotNull(
                "---------- " + tr("Messaggio inoltrato") + " ----------",
                tr("Da") + ": " + senders.joinToString(", ") { it.whole },
                tr("Data") + ": " + When.full(this, instant(d.str("date"))),
                tr("Oggetto") + ": $o",
                tr("A") + ": " + a0.joinToString(", ") { it.whole },
                d.people("cc").joinToString(", ") { it.whole }.ifEmpty { null }?.let { "Cc: $it" },
            )
        quoted = "<p>" + t.joinToString("<br>", transform = ::h) + "</p><div>$html</div>"
        forwarded = mailRef
        oldAttachments += d.optJSONArray("attachments").subjects().filter { !it.optBoolean("inline") }
    } else {
        subjectLine.setText(
            if (Regex("^\\s*(re|aw|sv|antw|r|rif)\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(o)) o else "Re: $o"
        )
        val recipients = d.people("replyTo").ifEmpty { senders }
        val seen = hashSetOf(my)
        val dest =
            if (way == "replyAll") (if (own) a0 else recipients + a0).filter { seen.add(it.address.lowercase()) }
            else if (own) a0 else recipients
        a.setText(dest.ifEmpty { recipients }.asRecipients())
        if (way == "replyAll") cc.setText(d.people("cc").filter { seen.add(it.address.lowercase()) }.asRecipients())
        quoted =
            "<p>" +
                h(
                    tr(
                        "{0}, {1} ha scritto:",
                        When.full(this, instant(d.str("date"))),
                        senders.firstOrNull()?.whole ?: tr("qualcuno"),
                    )
                ) +
                "</p><blockquote type=\"cite\">$html</blockquote>"
        answers = d.str("messageId")
        answerA = mailRef
    }
    putIn("")
}

/** The line that announces the pixel is valid for that sending, not for a resumed draft or a quote. */
internal fun Compose.original(d: JSONObject) =
    d.str("html")?.let { Page.withoutNotice(it) } ?: Page.fromText(d.str("text") ?: "")

internal fun Compose.fromDraft(d: JSONObject) {
    a.setText(d.people("to").asRecipients())
    cc.setText(d.people("cc").asRecipients())
    ccn.setText(d.people("bcc").asRecipients())
    subjectLine.setText(d.optString("subject"))
    answers = d.str("inReplyTo")
    chain = d.optJSONArray("references") ?: JSONArray()
    draft = MailRef(d).json()
    forwarded = draft
    oldAttachments += d.optJSONArray("attachments").subjects().filter { !it.optBoolean("inline") }
    openHtml(original(d))
}

/** The written part can be edited; the quoted one stays whole, as it is. */
internal fun Compose.openHtml(html: String) {
    val n = Page.whereQuote(html)
    quoted = if (n >= 0) html.substring(n) else ""
    caption.start(if (n >= 0) html.substring(0, n) else html)
}

internal fun Compose.showOriginal(newer: Boolean) {
    val yes = quoted.isNotEmpty() && quotation.isChecked
    quotation.visibility = if (quoted.isEmpty()) View.GONE else View.VISIBLE
    editOriginal.visibility = if (yes) View.VISIBLE else View.GONE
    view.visibility = editOriginal.visibility
    if (newer) {
        for (i in 0 until view.childCount) (view.getChildAt(i) as? Page)?.destroy()
        view.removeAllViews()
    }
    // Without a system WebView there is nothing to show it with: it is sent all the same.
    if (yes && view.childCount == 0)
        try {
            view.addView(Page(this) {}.apply { reveal(quoted, "", true, v.col) }, spot())
        } catch (e: RuntimeException) {
            editOriginal.visibility = View.GONE
        }
}

/**
 * The original on a page of its own: the message's scripts stay forbidden (CSP), only ours can read back what was
 * written.
 */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
internal fun Compose.changeOriginal() {
    if (isOpen != null || sending) return
    hideKeyboard()
    var initial: String? = null
    val p = Page(this) {}
    fun readFrom(then: (String) -> Unit) =
        p.evaluateJavascript("document.body.innerHTML") { r ->
            (JSONTokener(r ?: "null").nextValue() as? String)?.let(then)
        }
    p.settings.javaScriptEnabled = true
    p.sideBar(v)
    p.onReady = {
        if (initial == null)
            p.evaluateJavascript(
                "document.body.contentEditable='true';document.body.style.minHeight='90vh';document.body.style.outline='none'"
            ) {
                readFrom { initial = it }
            }
    }
    val done =
        v.button(tr("Fatto"), tall = 40) {
            if (initial == null) closeOriginal()
            else
                readFrom { after ->
                    if (after != initial) {
                        quoted = if (Page.placeholder(after)) "" else after
                        showOriginal(true)
                    }
                    closeOriginal()
                }
        }
    val head =
        v.row(
                v.caption(tr("Messaggio originale"), 20, true, rows = 1).apply {
                    layoutParams = spot(0, bulk = 1f)
                },
                v.button(tr("Annulla"), false, tall = 40) { closeOriginal() }
                    .apply { layoutParams = spot(CORRECT).apply { marginEnd = v.dp(8) } },
                done.apply { layoutParams = spot(CORRECT) },
            )
            .apply { setPadding(v.dp(20), v.dp(8), v.dp(12), v.dp(8)) }
    p.reveal(quoted, "", true, v.col)
    isOpen =
        v.stack(0, head, p.apply { layoutParams = spot(FULL, 0, 1f) }).apply {
            isClickable = true
            setBackgroundColor(v.col.sheet.takeIf { !v.col.dark } ?: v.col.bottom)
            tag = p
        }
    everything.getChildAt(0).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    everything.addView(isOpen, FrameLayout.LayoutParams(FULL, FULL))
    p.requestFocus()
}

internal fun Compose.closeOriginal() {
    val x = isOpen ?: return
    isOpen = null
    hideKeyboard()
    everything.removeView(x)
    (x.tag as Page).destroy()
    everything.getChildAt(0).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
}

internal fun Compose.resumeIt(d: JSONObject) {
    a.setText(d.optString("to"))
    cc.setText(d.optString("cc"))
    ccn.setText(d.optString("bcc"))
    subjectLine.setText(d.optString("subject"))
    answers = d.str("inReplyTo")
    chain = d.optJSONArray("references") ?: JSONArray()
    forwarded = d.optJSONObject("forwardFrom")
    draft = d.optJSONObject("replaceDraft")
    answerA = d.optJSONObject("answering")
    oldAttachments += d.optJSONArray("forwardAttachments").subjects()
    openHtml(d.optString("html"))
    val f = d.optJSONArray("files").strings()
    if (f.isNotEmpty()) notice(tr("Riallega questi file: {0}", f.joinToString(", ")))
}
