package it.posta.app

import android.content.*
import android.os.*
import android.view.*
import android.widget.*
import org.json.*

// The shield: the check of a message and what it found. Part of Conversation.

internal fun Conversation.hideAway(c: Conversation.Checker) {
    c.shown = false
    c.place.removeAllViews()
}

/**
 * Viruses and signs of fraud. The server says it, once per message: by itself when a message is opened, and then the
 * warning shows if the shield is orange or red; with everything it found when the shield is touched (`askedFor`).
 */
internal fun Conversation.inspect(q: MailRef, askedFor: Boolean) {
    val k = checks[q] ?: return
    val place = k.place
    fun only(x: View) {
        place.removeAllViews()
        place.addView(x)
    }
    if (askedFor) k.shown = true
    k.outcome?.let {
        if (k.shown) only(outcome(it, k))
        return
    }
    val waiting =
        v.row(
                v.spinner().apply { layoutParams = spot(v.dp(18), v.dp(18)) },
                v.caption(tr("Controllo allegati, mittente e collegamenti…"), 14, hue = v.col.text2).apply {
                    setPadding(v.dp(11), 0, 0, 0)
                },
            )
            .apply {
                background = v.rounded(v.col.surface2, 18)
                setPadding(v.dp(14), v.dp(12), v.dp(14), v.dp(12))
                layoutParams = spot(below = v.dp(12))
            }
    if (k.shown) only(waiting)
    if (k.inRunning) return
    k.inRunning = true
    perform(
        { Api.obj(s, "POST", "/api/message/check", q.json().put("once", true), 95_000) },
        { e ->
            k.inRunning = false
            if (k.shown)
                only(
                    v.note(
                        R.drawable.i_warning,
                        tr("Controllo non riuscito: {0}", Api.explain(s, e)),
                        v.button(tr("Riprova"), false, tall = 40) { inspect(q, true) },
                    )
                )
        },
    ) { j ->
        k.inRunning = false
        k.outcome = j
        val how = j.optString("verdict")
        k.shield.setImageResource(shieldOf(how))
        k.shield.imageTintList = android.content.res.ColorStateList.valueOf(tintOf(how))
        titleOf(how).let {
            k.shield.contentDescription = it
            k.shield.tooltipText = it
        }
        if (how != "ok") k.shown = true
        if (k.shown) only(outcome(j, k))
    }
}

internal fun Conversation.shieldOf(how: String) =
    when (how) {
        "ok" -> R.drawable.i_shield
        "danger" -> R.drawable.i_shield_off
        else -> R.drawable.i_shield_warning
    }

internal fun Conversation.tintOf(how: String) =
    when (how) {
        "ok" -> v.col.success
        "danger" -> v.col.danger
        else -> v.col.notification
    }

internal fun Conversation.titleOf(how: String) =
    when (how) {
        "ok" -> tr("Non ho trovato niente di sospetto")
        "danger" -> tr("Questo messaggio è pericoloso")
        else -> tr("Fai attenzione")
    }

internal fun Conversation.outcome(j: JSONObject, k: Conversation.Checker): View {
    val how = j.optString("verdict")
    val shade = tintOf(how)
    val c =
        v.stack(
            0,
            v.row(
                v.figure(shieldOf(how), shade, 21),
                v.caption(titleOf(how), 15.5, true).apply {
                    layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(10) }
                },
                v.glyph(R.drawable.i_close, tr("Chiudi"), measured = 36, inner = 17) { hideAway(k) },
            ),
        )
    for (n in j.optJSONArray("notes").subjects()) {
        val l = n.optString("level")
        c.addView(
            v.row(
                    v.figure(
                        when (l) {
                            "ok" -> R.drawable.i_done
                            "info" -> R.drawable.i_info
                            else -> R.drawable.i_warning
                        },
                        when (l) {
                            "ok" -> v.col.success
                            "danger" -> v.col.danger
                            "warning" -> v.col.star
                            else -> v.col.muted
                        },
                        16,
                    ),
                    v.caption(n.optString("text"), 14.5, hue = v.col.text2).apply {
                        layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(10) }
                    },
                )
                .apply {
                    gravity = Gravity.TOP
                    layoutParams = spot(above = v.dp(7))
                }
        )
    }
    c.addView(
        v.explain(
                if (how == "ok")
                    tr("Non è una garanzia: se il messaggio ti chiede soldi, dati o fretta, verifica per un'altra via.")
                else
                    tr(
                        "Nel dubbio non aprire allegati e collegamenti e non rispondere: contatta il mittente per un'altra via."
                    )
            )
            .apply { layoutParams = spot(above = v.dp(10)) }
    )
    return c.apply {
        background = v.rounded(v.col.veiled(shade, .11f), 18)
        setPadding(v.dp(14), v.dp(8), v.dp(8), v.dp(13))
        layoutParams = spot(below = v.dp(12))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
}

/** Reads the message. `remote` null: the server decides from the settings; true: with the images. */
internal fun Conversation.upload(
    q: MailRef,
    place: LinearLayout?,
    remote: Boolean?,
    /** For this time the pixels get through too. */
    pixel: Boolean = false,
) {
    val already = if (remote == null) Mail.fetched[q] else null
    if (already != null && place != null) {
        fill(q, place, already)
        return
    }
    (place ?: body).run {
        removeAllViews()
        addView(v.spin())
    }
    // Already opened once: from the phone, unless the list says something that can change by itself.
    val r = mailRow?.thread?.find { it.mailRef == q }
    val app = s.applicationContext
    val from = Stash.turn
    val k =
        if (
            remote == null && !pixel && r != null && r.returnsAt == 0L && !r.seemsSpam && r.openings == null && !r.draft
        )
            Stash.mailMessage(q, Mail.prefs)
        else null
    perform(
        {
            k?.let { Stash.readFrom(app, it) }?.also { Pec.open(s, q, it, remote == true) }
                ?: try {
                    Api.obj(
                            s,
                            "GET",
                            "/api/message?" +
                                q.asked +
                                (if (remote == true) "&remote=1" else "") +
                                if (pixel) "&pixel=1" else "",
                            timeout = 75_000,
                        )
                        .also { d ->
                            Pec.open(s, q, d, remote == true)
                            val keep = k != null && Stash.keepable(d)
                            if (keep || !d.optBoolean("draft"))
                                Screen.THREADS.execute {
                                    if (keep) Stash.writeOut(app, k!!, d, from)
                                    if (!d.optBoolean("draft") && !d.optBoolean("partial"))
                                        Kept.put(app, q, d, instant(d.str("date")))
                                }
                        }
                } catch (e: java.io.IOException) {
                    (if (Kept.lost(e)) Kept.message(app, q) else null) ?: throw e
                }
        },
        { e ->
            (place ?: body).run {
                removeAllViews()
                addView(
                    v.stack(
                        if (place == null) 18 else 0,
                        v.caption(
                            if (e is Api.Failure && e.expired) tr("Il messaggio non è più qui.") else Api.explain(s, e),
                            15,
                            hue = v.col.text2,
                        ),
                        v.button(tr("Riprova"), false) { upload(q, place, remote, pixel) }
                            .apply { layoutParams = spot(CORRECT, above = v.dp(10)) },
                    )
                )
            }
        },
    ) { d ->
        Mail.fetched[q] = d
        if (over) return@perform
        if (place != null) fill(q, place, d)
        else {
            val m = Message(d)
            mailRow = Row(m, listOf(m), listOf(m))
            redraw()
            markRead()
        }
    }
}
