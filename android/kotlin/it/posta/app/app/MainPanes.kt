package it.posta.app

import android.content.Intent
import android.view.*
import android.widget.*

// On a tablet: the message next to the list, and with more room the menu too, always in sight. Part of MainActivity.

/**
 * How the window is shared out, in dp. `list` 0: a phone, one thing at a time. `menu` 0: it comes in from the left when
 * asked for.
 */
internal data class Panes(val list: Int, val menu: Int) {
    val two
        get() = list > 0

    internal companion object {
        /** A phone lying on its side is wide but low: there one thing at a time reads better. */
        fun of(wide: Int, tall: Int): Panes {
            if (wide < 700 || tall < 480) return Panes(0, 0)
            val menu = if (wide >= 1100) 288 else 0
            return Panes(((wide - menu) * .4f).toInt().coerceIn(320, 440), menu)
        }

        /** The window of now, whatever the size chosen for the interface. */
        fun of(s: Screen): Panes =
            s.resources.displayMetrics.run { of((widthPixels / density).toInt(), (heightPixels / density).toInt()) }
    }
}

/** The list on the left and the open message on the right, with a line in between. */
internal fun MainActivity.sideBySide(list: View): FrameLayout {
    beside = FrameLayout(this).apply { setBackgroundColor(v.col.surface) }
    nothingOpen()
    return FrameLayout(this).apply {
        addView(
            v.row(
                list.apply { layoutParams = spot(v.dp(panes.list), FULL) },
                View(context).apply {
                    setBackgroundColor(v.col.border)
                    layoutParams = spot(1, FULL)
                },
                beside.apply { layoutParams = spot(0, FULL, 1f) },
            ),
            FrameLayout.LayoutParams(FULL, FULL),
        )
    }
}

private fun MainActivity.nothingOpen() {
    beside.removeAllViews()
    beside.addView(
        v.stack(
                32,
                v.figure(R.drawable.i_read, v.col.veiled(v.col.muted, .55f), 44),
                v.caption(tr("Scegli un messaggio da leggere"), 15.5, hue = v.col.muted).apply {
                    gravity = Gravity.CENTER
                    layoutParams = spot(above = v.dp(12))
                },
            )
            .apply { gravity = Gravity.CENTER },
        FrameLayout.LayoutParams(FULL, FULL),
    )
}

/** It comes in by itself (`SwipeBack.comeIn`): not with the system's movement too. */
private fun MainActivity.openAlone(q: MailRef) {
    startActivity(Intent(this, Reading::class.java).putExtra("rif", q.json().toString()))
    still()
}

/** Opens a message where there is room: next to the list, or on a screen of its own. */
internal fun MainActivity.readHere(q: MailRef) {
    if (!panes.two || listing == null) {
        openAlone(q)
        return
    }
    if (currentPage != 0) showPage(0)
    if (conversation?.mailRef == q) {
        Mail.opened = conversation?.row
        openAlone(q)
        return
    }
    conversation?.shut()
    beside.removeAllViews()
    lateinit var opened: Conversation
    opened = Conversation(this, q, beside = true) { if (conversation === opened) closeBeside() }
    conversation = opened
    opened.below(bottomRoom)
    beside.addView(opened.view, FrameLayout.LayoutParams(FULL, FULL))
    redraw()
}

internal fun MainActivity.closeBeside() {
    val c = conversation ?: return
    conversation = null
    c.shut()
    nothingOpen()
    redraw()
}

/**
 * The open message left the list, archived or deleted from there: it leaves from here too. Read, it may leave a list of
 * unread mail and stay open.
 */
internal fun MainActivity.leftTheList(gone: Set<MailRef>): Boolean {
    val r = conversation?.row ?: return false
    return !Mail.place.notRead &&
        r.head.mailRef in gone &&
        (Mail.messages + Mail.rest).none { m -> r.thread.any { it.mailRef == m.mailRef } }
}

/** The button that writes stays on the list, away from those that answer. */
internal fun MainActivity.placeWriteOut() {
    writeOut.layoutParams =
        (writeOut.layoutParams as FrameLayout.LayoutParams).apply {
            val onList = panes.two && currentPage == 0
            gravity = Gravity.BOTTOM or if (onList) Gravity.START else Gravity.END
            leftMargin = if (onList) v.dp(panes.menu + panes.list - 62 - 14) else 0
        }
}

/** The window changed shape: turned, split with another app, unfolded. What was open stays open. */
internal fun MainActivity.newShape() {
    val now = Panes.of(this)
    if (listing == null || now == panes) return
    val open = conversation?.let { it.mailRef to it.row }
    val from = listing!!.firstVisiblePosition
    launch()
    listing?.setSelection(from)
    if (open != null) {
        Mail.opened = open.second
        readHere(open.first)
    }
}
