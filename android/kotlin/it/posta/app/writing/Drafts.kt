package it.posta.app

import android.os.*
import android.text.*
import android.view.*
import android.widget.*
import java.util.UUID
import org.json.*

// Drafts: saving, and leaving without losing anything. Part of Compose.

/** Puts the message in Drafts; from then on the attachments are in the draft. */
internal fun Compose.saveDraft(leave: Boolean) {
    if (ready && !sending) caption.read { keepDraft(leave) }
}

internal fun Compose.keepDraft(leave: Boolean) {
    if (!ready || sending) return
    sending = true
    turnOn(false)
    save.text = tr("Salvo…")
    val c = uploadingState(false)
    val savedFingerprint = fingerprint()
    fun ending() {
        sending = false
        turnOn(true)
        save.text = tr("Salva bozza")
    }
    perform(
        {
            val r = form("/api/drafts", c).optJSONObject("draft")
            r to
                if (r != null && !leave && (new.isNotEmpty() || oldAttachments.isNotEmpty()))
                    Api.obj(this, "GET", "/api/message?" + MailRef(r).asked + "&remote=0", timeout = 75_000)
                else null
        },
        { e ->
            ending()
            showError(e)
        },
    ) { (r, d) ->
        ending()
        dropSaving()
        Screen.news()
        orphans.clear()
        if (leave) {
            ready = false
            Screen.toCompose = false
            finish()
            Screen.say(tr("Bozza salvata"))
            return@perform
        }
        // The earlier automatic save was thrown away: the next one is new.
        saving = UUID.randomUUID().toString()
        val same = fingerprint() == savedFingerprint
        if (r != null) draft = r
        if (d != null) {
            forwarded = r
            oldAttachments.clear()
            oldAttachments += d.optJSONArray("attachments").subjects().filter { !it.optBoolean("inline") }
            new.clear()
            drawAttachments()
        }
        if (same) before = fingerprint()
        notice(tr("Bozza salvata"))
    }
}

internal fun Compose.fingerprint(html: String = caption.html) =
    listOf(a, cc, ccn, subjectLine).joinToString("\u0000") { it.text.toString() } +
        "\u0000" +
        html +
        oldAttachments.size +
        "," +
        new.size +
        "\u0000" +
        quotation.isChecked +
        quoted

internal fun Compose.dropSaving() {
    val c = applicationContext
    val id = saving
    Screen.THREADS.execute {
        try {
            Api.text(c, "DELETE", "/api/autosaves/" + Api.escape(id))
        } catch (e: Exception) {}
    }
}

// Nobody will get these links: the files must not stay there for nothing.
internal fun Compose.leave() {
    orphans.forEach { BigFiles.takeAway(applicationContext, it) }
    dropSaving()
    ready = false
    Screen.toCompose = false
    finish()
}

internal fun Compose.touched() = ready && (fingerprint() != before || intent.getStringExtra("ripresa") != null)

internal fun Compose.throwAway() {
    if (sending) return
    if (!touched()) back() else ask(tr("Butta via"), tr("Buttare questo messaggio?"), tr("Butta via"), true, ::leave)
}

internal fun Compose.askBeforeLeaving(html: String) {
    if (isDestroyed || sending) return
    if (!touched()) {
        if (ready) leave()
        else {
            Screen.toCompose = false
            finish()
        }
        return
    }
    choose(
        tr("Salvare la bozza?"),
        listOf(
            Screen.Entry(tr("Salva bozza"), R.drawable.i_drafts) { saveDraft(true) },
            Screen.Entry(tr("Continua a scrivere"), R.drawable.i_write) {},
            Screen.Entry(tr("Butta via"), R.drawable.i_delete, red = true, perform = ::leave),
        ),
    )
}
