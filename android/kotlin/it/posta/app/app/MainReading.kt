package it.posta.app

import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONObject

// Asking the server for the list, and what shows meanwhile. Part of MainActivity.

internal fun MainActivity.passes(d: Where) {
    Mail.emptyOut(d)
    pagesRead = 1
    uploading = false
    renew = false
    showRound(false)
    lookUp = false
    toReload = false
    selected.clear()
    opened.clear()
    closeBeside()
    if (currentPage != 0) showPage(0) else if (panes.menu > 0) drawFolders()
    redraw()
    listing?.run {
        setSelection(0)
        animate().cancel()
        alpha = 0f
        animate().alpha(1f).setDuration(Motion.DROPDOWN)
    }
    readFrom(true)
    thenClose()
}

internal fun MainActivity.asked(
    d: Where,
    cursor: String?,
    quick: Boolean,
    fresh: Boolean,
    /** Something is already on screen: better all the results together than fewer than before. */
    together: Boolean = false,
): JSONObject {
    val p = ArrayList<String>()
    if (d.mailbox != null) {
        p += "accountId=" + Api.escape(d.mailbox)
        p += "folder=" + Api.escape(d.folder)
    } else if (d.together) p += "folder=" + Api.escape(d.folder)
    if (cursor != null) p += "cursor=" + Api.escape(cursor)
    if (d.search.isNotEmpty()) p += "q=" + Api.escape(d.search)
    if (d.notRead) p += "unread=1"
    if (quick) p += "quick=1"
    // Searching, the slower mailboxes don't hold up the others: they come with the next pages.
    if (d.search.isNotEmpty() && !together) p += "fast=1"
    if (fresh) p += "fresh=1"
    if (cursor != null && cursor.startsWith(Kept.HERE)) return Kept.list(this, d, cursor) ?: JSONObject()
    val app = applicationContext
    return try {
        Api.obj(this, "GET", "/api/messages?" + p.joinToString("&"), timeout = 60_000).also { j ->
            Kept.away(false)
            Screen.THREADS.execute { Kept.remember(app, j) }
        }
    } catch (e: java.io.IOException) {
        if (!Kept.lost(e)) throw e
        if (Api.unreachable(e)) Kept.away(true)
        Kept.list(app, d, null)?.takeIf { cursor == null } ?: throw e
    }
}

/** The server is slow: the copy, while it goes on waiting. */
internal fun MainActivity.copyMeanwhile(d: Where) =
    perform({ Kept.list(this, d, null)?.let { it to messages(it, "messages") } }, {}) { x ->
        if (x == null || d != Mail.place || !uploading || Mail.arrival && Mail.messages.isNotEmpty()) return@perform
        Mail.messages = x.second
        Mail.rest = messages(x.first, "related")
        Mail.cursor = x.first.str("cursor")
        pagesRead = 1
        Mail.arrival = true
        redraw()
    }

internal fun MainActivity.messages(j: JSONObject, k: String) = j.optJSONArray(k).subjects().map(::Message)

/**
 * The first page. `quick`: first what this phone already remembers, then the real one. `prepared`: first what the server
 * keeps ready, new mail included, because asking every mailbox takes seconds and the old list would stay there meanwhile.
 */
internal fun MainActivity.readFrom(quick: Boolean, fresh: Boolean = false, prepared: Boolean = false) {
    if (uploading) {
        toReload = true
        if (fresh) {
            renew = true
            showRound(true)
        }
        return
    }
    val d = Mail.place
    val g = Actions.turn
    uploading = true
    // Only a refresh asked for with the finger shows; all the others stay in the background.
    if (fresh) {
        renew = true
        showRound(true)
    }
    fun ending() {
        if (d != Mail.place) return
        uploading = false
        redraw()
        if (toReload) {
            toReload = false
            readFrom(false, fresh = renew)
        } else if (renew) {
            renew = false
            showRound(false)
        }
    }
    if (Mail.messages.isEmpty() && !fresh)
        Screen.THREAD.postDelayed({ if (uploading && d == Mail.place && !isDestroyed) copyMeanwhile(d) }, Kept.WAIT)
    val app = applicationContext
    val from = Stash.turn
    val full = Mail.messages.isNotEmpty()
    perform(
        {
            // The list as it was last time, from the phone; the real one is asked for right after.
            val ready = if (quick) Stash.readFrom(app, Stash.list(d))?.put("stale", true) else null
            val j =
                ready
                    ?: asked(d, null, quick || prepared && d.search.isEmpty(), fresh, full).also {
                        if (Stash.isWhole(it) && !it.optBoolean("copy"))
                            Screen.THREADS.execute { Stash.writeOut(app, Stash.list(d), it, from) }
                    }
            Triple(j, messages(j, "messages"), messages(j, "related"))
        },
        { e ->
            ending()
            if (d == Mail.place) {
                if (Mail.messages.isEmpty()) {
                    placeholderText.text = Api.explain(this, e)
                    swapDates.visibility = View.GONE
                    placeholder.visibility = View.VISIBLE
                } else showError(e)
            }
        },
    ) { (j, new, rest) ->
        if (d != Mail.place) return@perform
        // An action started in the meantime makes this answer old.
        if (Mail.arrival && (g != Actions.turn || Actions.inRunning > 0)) {
            toReload = Actions.inRunning == 0
            ending()
            return@perform
        }
        Mail.arrival = true
        val there = new.mapTo(HashSet()) { it.mailRef }
        val bottom = new.lastOrNull()?.data ?: 0
        if (pagesRead > 1 && d.search.isEmpty() && !j.optBoolean("reset")) {
            Mail.messages = new + Mail.messages.filter { it.mailRef !in there && it.data < bottom }
            Mail.rest = (rest + Mail.rest).distinctBy { it.mailRef }
        } else {
            Mail.messages = new
            Mail.rest = rest
            Mail.cursor = j.str("cursor")
            pagesRead = 1
        }
        j.optJSONArray("errors").subjects().firstOrNull()?.let { x ->
            notice(
                Mail.mailboxes
                    .find { it.id == x.optString("accountId") }
                    ?.label
                    .let { n -> if (n == null) "" else "$n: " } + x.optString("error")
            )
        }
        if (j.optBoolean("stale")) toReload = true
        lookUp = inInbox(j)
        ending()
        if (lookUp && !uploading && d == Mail.place) loadMore()
    }
}

/** Searching: some mailboxes are still looking. */
internal fun MainActivity.inInbox(j: JSONObject) =
    (j.optJSONArray("pending")?.length() ?: 0) > 0 && j.str("cursor") != null

internal fun MainActivity.loadMore() {
    val c = Mail.cursor ?: return
    val d = Mail.place
    val g = Actions.turn
    if (uploading) return
    uploading = true
    perform(
        {
            val j = asked(d, c, false, false)
            Triple(j, messages(j, "messages"), messages(j, "related"))
        },
        { e ->
            if (d == Mail.place) {
                uploading = false
                lookUp = false
                Mail.cursor = null
                redraw()
                showError(e)
                thenReload()
            }
        },
    ) { (j, new, rest) ->
        if (d != Mail.place) return@perform
        uploading = false
        if (toReload) {
            thenReload()
            return@perform
        }
        if (g != Actions.turn) return@perform
        pagesRead++
        Mail.messages =
            (Mail.messages + new)
                .distinctBy { it.mailRef }
                .let { l -> if (d.search.isEmpty()) l else l.sortedByDescending { it.data } }
        Mail.rest = (Mail.rest + rest).distinctBy { it.mailRef }
        Mail.cursor = j.str("cursor")
        lookUp = inInbox(j)
        redraw()
        if (lookUp && !uploading) loadMore()
    }
}

/** Asked while older mail was loading. */
internal fun MainActivity.thenReload() {
    if (toReload) {
        toReload = false
        readFrom(false, fresh = renew)
    }
}
