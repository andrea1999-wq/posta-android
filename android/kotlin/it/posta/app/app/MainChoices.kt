package it.posta.app

import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONObject

// Acting on several messages: the bar of the selectionBar ones, and marking a whole list as read. Part of MainActivity.

internal fun MainActivity.chooseRow(r: Row) {
    if (!selected.remove(r.head.mailRef)) selected += r.head.mailRef
    redraw()
}

internal fun MainActivity.drawChosen(rows: List<Row>) {
    selected.retainAll(rows.mapTo(HashSet()) { it.head.mailRef })
    selectionBar.visibility = if (selected.isEmpty()) View.GONE else View.VISIBLE
    writeOut.visibility = if (selected.isEmpty() || currentPage != 0) View.VISIBLE else View.GONE
    if (selected.isEmpty()) return
    val l = rows.filter { it.head.mailRef in selected }
    val unreadOnly = l.any { !it.isRead }
    val without = l.any { !it.star }
    fun thenClear(f: () -> Unit) = {
        f()
        selected.clear()
        redraw()
    }
    selectionBar.removeAllViews()
    selectionBar.addView(
        v.caption(l.size.toString(), 16, true, rows = 1).apply {
            contentDescription = if (l.size == 1) tr("{0} scelto", 1) else tr("{0} scelti", l.size)
        },
        spot(CORRECT).apply { marginEnd = v.dp(6) },
    )
    fun add(i: Int, n: String, f: () -> Unit) =
        selectionBar.addView(
            v.glyph(i, n, measured = 40, inner = 19, perform = f).apply {
                layoutParams = LinearLayout.LayoutParams(0, v.dp(46), 1f)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }
        )
    add(
        if (unreadOnly) R.drawable.i_read else R.drawable.i_unread,
        if (unreadOnly) tr("Segna letti") else tr("Segna da leggere"),
        thenClear { Actions.markRead(this, l, unreadOnly) },
    )
    add(
        if (without) R.drawable.i_star else R.drawable.i_star_full,
        if (without) tr("Contrassegna") else tr("Togli il contrassegno"),
        thenClear { Actions.stars(this, l, without) },
    )
    add(R.drawable.i_archive, tr("Archivia"), thenClear { Actions.archive(this, l) })
    add(R.drawable.i_alarm, tr("Posticipa")) {
        Actions.moment(this, tr("Posticipa")) { thenClear { Actions.snooze(this, l, it) }() }
    }
    if (l.all { it.head.mailRef.mailbox == l[0].head.mailRef.mailbox })
        add(R.drawable.i_move, tr("Sposta in…")) { Actions.chooseFolder(this, l, thenClear {}) }
    val spam = l.all { Mail.usage(it.head.mailRef.mailbox, it.head.mailRef.folder) == "junk" }
    add(
        if (spam) R.drawable.i_inbox else R.drawable.i_spam,
        if (spam) tr("Non è spam") else tr("È spam"),
        thenClear { if (!Actions.spam(this, l, !spam)) notice(tr("Questa casella non ha una cartella Spam.")) },
    )
    add(R.drawable.i_delete, tr("Elimina"), thenClear { Actions.discard(this, l) })
    add(R.drawable.i_close, tr("Annulla la scelta"), thenClear {})
}

/** Asked twice, wherever it was touched: it can change tens of thousands of messages. */
internal fun MainActivity.everythingRead(d: Where) =
    ask(
        tr("Segnare tutto come letto?"),
        if (d.together) togetherName(d)
        else Mail.mailboxes.find { it.id == d.mailbox }?.label ?: tr("Tutte le caselle"),
        tr("Segna letti"),
    ) {
        ask(
            tr("Confermi di nuovo?"),
            tr(
                "Vale anche per le mail che non vedi nell'elenco. Se sono migliaia può volerci qualche minuto, e allora non si può annullare."
            ),
            tr("Sì, segna tutto"),
            true,
        ) {
            markEverything(d)
        }
    }

/**
 * With thousands of messages the server goes on by itself: the page gets an event at the end, here we look at the
 * numbers.
 */
internal fun MainActivity.waitForRead(d: Where, before: Int, quietRounds: Int = 0) {
    Screen.THREAD.postDelayed(
        {
            if (isDestroyed || listing == null || quietRounds > 11) return@postDelayed
            perform(
                {
                    if (d.folder == Where.STARS)
                        Mail.stars = Api.obj(this, "GET", "/api/starred/unread", timeout = 60_000).optInt("unread")
                    Api.listing(this, "/api/folders").associateBy { it.getString("accountId") }
                },
                { waitForRead(d, before, quietRounds + 1) },
            ) { f ->
                for (c in Mail.mailboxes) f[c.id]?.let { x ->
                    if (x.str("error") == null) c.folders = x.optJSONArray("folders").subjects().map(::Folder)
                }
                val n = Mail.unreadOnly(d)
                drawFolders()
                redraw()
                if (n == 0) {
                    notice(tr("Fatto: hai letto tutto"))
                    newMail()
                } else waitForRead(d, n, if (n < before) 0 else quietRounds + 1)
            }
        },
        10_000,
    )
}

internal fun MainActivity.markEverything(d: Where) {
    notice(tr("Segno tutto come letto: ti avviso quando ho finito"))
    perform({
        Api.obj(
            this,
            "POST",
            "/api/folders/read",
            JSONObject().put("accountId", d.mailbox ?: JSONObject.NULL).put("folder", d.folder),
            60_000,
        )
    }) { j ->
        if (j.optBoolean("pending")) {
            waitForRead(d, Mail.unreadOnly(d))
            return@perform
        }
        val doneAll =
            j.optJSONArray("marked").subjects().flatMap { m ->
                val u = m.getJSONArray("uids")
                (0 until u.length()).map {
                    MailRef(m.getString("accountId"), m.getString("folder"), u.getLong(it), m.getString("uidValidity"))
                        .json()
                }
            }
        val mistake = j.optJSONArray("errors").subjects().firstOrNull()
        if (mistake != null) notice(mistake.optString("error"))
        else if (doneAll.isEmpty()) notice(tr("Non c'era niente da leggere"))
        else
            notice(
                if (doneAll.size == 1) tr("Un messaggio segnato letto")
                else tr("{0} messaggi segnati letti", doneAll.size),
                tr("Annulla"),
            ) { s ->
                s.perform({
                    doneAll.chunked(1000).forEach {
                        Api.text(
                            s,
                            "POST",
                            "/api/messages/actions",
                            JSONObject()
                                .put("messages", org.json.JSONArray(it))
                                .put("action", JSONObject().put("type", "seen").put("value", false)),
                            60_000,
                        )
                    }
                }) {
                    Screen.news()
                }
            }
        newMail()
    }
}
