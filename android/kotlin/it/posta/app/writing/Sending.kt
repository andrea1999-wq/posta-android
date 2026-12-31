package it.posta.app

import android.content.Intent
import android.os.*
import android.text.*
import android.view.*
import android.widget.*
import java.io.OutputStream
import java.util.UUID
import org.json.*

// Sending, now or later, and the question about the pixel. Part of Compose.

internal fun Compose.uploadingState(sendAction: Boolean, moment: Long? = null) =
    commonFields()
        .put(
            "forwardFrom",
            forwarded
                ?.takeIf { oldAttachments.isNotEmpty() }
                ?.let { r ->
                    JSONObject(r.toString())
                        .put(
                            "indices",
                            JSONArray(oldAttachments.filter { it.str("part") == null }.map { it.getInt("index") }),
                        )
                        .put("parts", JSONArray(oldAttachments.mapNotNull { it.str("part") }))
                } ?: JSONObject.NULL,
        )
        .put("autosave", saving)
        .apply {
            if (sendAction)
                put("undoSeconds", Mail.prefs.optInt("undoSendSeconds", 10))
                    .put("sendAt", moment?.let { java.time.Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
                    .apply {
                        Waiting.answerBy(
                                moment
                                    ?: (System.currentTimeMillis() + Mail.prefs.optInt("undoSendSeconds", 10) * 1000L),
                                answering.days,
                            )
                            ?.let { put("awaitUntil", it) }
                    }
        }

internal fun Compose.form(route: String, uploadingState: JSONObject): JSONObject {
    val sep = "posta" + UUID.randomUUID().toString().replace("-", "")
    fun OutputStream.says(s: String) = write(s.toByteArray())
    return Api.openUp(this, "POST", route, "multipart/form-data; boundary=$sep", 180_000) { o ->
            o.says("--$sep\r\nContent-Disposition: form-data; name=\"payload\"\r\n\r\n$uploadingState\r\n")
            for (f in new) {
                val label = f.label.replace(Regex("[\\p{Cntrl}]"), "_").replace("\"", "%22")
                o.says(
                    "--$sep\r\nContent-Disposition: form-data; name=\"files\"; filename=\"$label\"\r\nContent-Type: ${f.kind.replace(Regex("[\\r\\n]"), "")}\r\n\r\n"
                )
                (contentResolver.openInputStream(f.uri) ?: throw java.io.IOException(f.label)).use { it.copyTo(o) }
                o.says("\r\n")
            }
            o.says("--$sep--\r\n")
        }
        .inputStream
        .use { JSONObject(Net.readFrom(it, 1 shl 20)) }
}

/** `moment` null: it leaves after the wait chosen in the settings. */
internal fun Compose.send(moment: Long?) {
    if (ready && !sending) caption.read { leaveNow(moment) }
}

internal fun Compose.leaveNow(moment: Long?) {
    if (!ready || sending) return
    if (listOf(a, cc, ccn).all { clean(it).isEmpty() }) {
        notice(tr("Aggiungi almeno un destinatario"))
        return
    }
    // With another mailbox chosen, what was fine before may be too much.
    limit().let {
        if (it >= 0 && bulk() > it) {
            notice(
                tr(
                    "Gli allegati pesano {0}: con questa casella possono pesare al massimo {1} in tutto.",
                    Weight.mega(bulk()),
                    Weight.mega(it),
                )
            )
            return
        }
    }
    val sendNow = { trace: Boolean, tellAbout: Boolean ->
        sending = true
        turnOn(false)
        hideKeyboard()
        val file = Weight.withAttachments(oldAttachments.size + new.size, bulk()) { t, x -> tr(t, *x) }
        notice(if (file.isEmpty()) tr("Invio…") else tr("Invio…") + " " + file)
        val c = uploadingState(true, moment).put("track", trace).put("trackNotice", tellAbout)
        perform(
            { form("/api/send", c) },
            { e ->
                sending = false
                turnOn(true)
                showError(e)
            },
        ) { r ->
            Screen.toCompose = false
            ready = false
            // First it closes: a notice shown here would go away with this screen, together with its buttons.
            finish()
            val queue = r.optJSONObject("queued")
            if (queue != null)
                Screen.say(
                    if (queue.optBoolean("scheduled"))
                        Weight.joinUp(tr("Parte {0}", When.returning(this, instant(queue.str("sendAt")))), file)
                    else file,
                    tr("Annulla"),
                    // A message with a time chosen has its own page for leaving earlier.
                    if (queue.optBoolean("scheduled")) null
                    else
                        tr("Invia ora") to
                            { s: Screen ->
                                s.perform({
                                    Api.text(
                                        s,
                                        "POST",
                                        "/api/outbox/" + Api.escape(queue.getString("id")) + "/send-now",
                                        timeout = 60_000,
                                    )
                                }) {
                                    Screen.news()
                                    s.notice(s.tr("Invio…"))
                                }
                            },
                    // Never more than the chosen wait, even if the phone's clock is behind.
                    if (queue.optBoolean("scheduled")) 0
                    else
                        android.os.SystemClock.elapsedRealtime() +
                            (instant(queue.str("sendAt")) - System.currentTimeMillis()).coerceIn(
                                1000,
                                maxOf(1, Mail.prefs.optInt("undoSendSeconds", 10)) * 1000L,
                            ),
                ) { s ->
                    s.perform({ Api.obj(s, "POST", "/api/outbox/" + Api.escape(queue.getString("id")) + "/cancel") }) {
                        x ->
                        Screen.news()
                        x.optJSONObject("draft")?.let {
                            s.startActivity(Intent(s, Compose::class.java).putExtra("bozza", it.toString()))
                        } ?: s.notice(s.tr("Invio annullato"))
                    }
                }
            else Screen.say(Weight.joinUp(r.str("warning")?.let { tr("Inviato. {0}", it) } ?: tr("Inviato"), file))
            Screen.news()
        }
    }
    // Asked every time, if so chosen in the settings and the eye wasn't used: without an answer nothing leaves.
    val question = {
        if (pixel < 0 && asksPixel()) {
            hideKeyboard()
            pixelQuestion(tr("No, invia e basta"), R.drawable.i_send) { sendNow(it > 0, it == 2) }
        } else sendNow(pixel > 0, pixel == 2)
    }
    if (subjectLine.text.isBlank())
        ask(tr("Senza oggetto?"), tr("Il messaggio non ha un oggetto."), tr("Invia lo stesso"), perform = question)
    else question()
}

/** An older server doesn't have the choice: it's asked, as before. */
internal fun Compose.asksPixel() = Mail.prefs.optBoolean("askTracking", true)

internal fun Compose.pixelQuestion(no: String, glyph: Int, then: (Int) -> Unit) =
    choose(
        tr("Vuoi sapere se viene aperto?"),
        listOf(
            Screen.Entry(no, glyph, note = tr("Nessun tracciamento.")) { then(0) },
            Screen.Entry(
                tr("Sì, nascosto"),
                R.drawable.i_eye_off,
                note = tr("Chi riceve non viene avvisato, ma può scoprirlo."),
            ) {
                then(1)
            },
            Screen.Entry(
                tr("Sì, con un avviso"),
                R.drawable.i_eye,
                note = tr("Una riga in fondo al messaggio lo dice a chi riceve."),
            ) {
                then(2)
            },
        ),
        tr("Chi blocca le immagini non risulta. Nell'Unione Europea di regola serve il consenso di chi riceve."),
    )

internal fun Compose.markWait() {
    val yes = answering.days > 0
    waits.isSelected = yes
    waits.background = v.tap(if (yes) v.rounded(v.col.active, 99) else null, 99)
    waits.imageTintList = android.content.res.ColorStateList.valueOf(if (yes) v.col.accent else v.col.text2)
}

internal fun Compose.markPixel() {
    eye.setImageResource(if (pixel <= 0) R.drawable.i_eye_off else R.drawable.i_eye)
    eye.imageTintList = android.content.res.ColorStateList.valueOf(if (pixel <= 0) v.col.text2 else v.col.accent)
    eye.contentDescription =
        tr(
            when (pixel) {
                1 -> "Pixel di lettura: acceso, nascosto"
                2 -> "Pixel di lettura: acceso, con avviso"
                else -> "Pixel di lettura: spento"
            }
        )
}
