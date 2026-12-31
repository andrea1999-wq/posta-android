package it.posta.app

import android.content.Intent
import android.os.*
import android.view.*
import android.widget.*

// The rows of the list: how they are drawn, how they move, what a swipe does. Part of MainActivity.

internal fun MainActivity.rowA(n: Int) = choices.getOrNull(n - 1)?.content as? Row

/** The rows on screen. */
internal fun MainActivity.spots(): Map<MailRef, View> {
    val l = listing ?: return emptyMap()
    return (0 until l.childCount)
        .mapNotNull { i -> rowA(l.firstVisiblePosition + i)?.let { it.head.mailRef to l.getChildAt(i) } }
        .toMap()
}

/** A picture of a row that is going away fades out where the row was. */
internal fun MainActivity.fade(l: ListView, x: View) {
    if (x.width == 0 || x.height == 0 || !android.animation.ValueAnimator.areAnimatorsEnabled()) return
    val photo = android.graphics.Bitmap.createBitmap(x.width, x.height, android.graphics.Bitmap.Config.ARGB_8888)
    x.draw(android.graphics.Canvas(photo))
    val f =
        android.graphics.drawable.BitmapDrawable(resources, photo).apply { setBounds(x.left, x.top, x.right, x.bottom) }
    l.overlay.add(f)
    android.animation.ObjectAnimator.ofInt(f, "alpha", 255, 0).apply {
        duration = 220
        addListener(
            object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    l.overlay.remove(f)
                }
            }
        )
        start()
    }
}

/** New mail fades in while the others slide to their new place. */
internal fun MainActivity.moveIt(l: ListView, added: Set<MailRef>, before: Map<MailRef, Int>) =
    l.viewTreeObserver.addOnPreDrawListener(
        object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                l.viewTreeObserver.removeOnPreDrawListener(this)
                for (i in 0 until l.childCount) {
                    val x = l.getChildAt(i)
                    val k = rowA(l.firstVisiblePosition + i)?.head?.mailRef ?: continue
                    if (k in added) {
                        x.alpha = 0f
                        x.translationY = -v.dp(12).toFloat()
                    } else before[k]?.let { x.translationY = (it - x.top).toFloat() } ?: continue
                    x.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(Motion.CURVE)
                }
                return true
            }
        }
    )

internal fun MainActivity.gestureDeed(rightSide: Boolean) =
    Mail.prefs.optString(if (rightSide) "swipeRight" else "swipeLeft", if (rightSide) "archive" else "delete")

internal fun MainActivity.gestureLook(a: String, r: Row): Pair<Int, Int>? =
    when (a) {
        "delete" -> 0xFFE0323C.toInt() to R.drawable.i_delete
        "archive" ->
            if (Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder) == "archive") null
            else 0xFF16A34A.toInt() to R.drawable.i_archive
        "toggleRead" -> 0xFF1A68F5.toInt() to if (r.isRead) R.drawable.i_unread else R.drawable.i_read
        "toggleFlag" -> 0xFFB87D00.toInt() to if (r.star) R.drawable.i_star else R.drawable.i_star_full
        "snooze" ->
            if (Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder) == "snoozed") null
            else 0xFF7C4BD0.toInt() to R.drawable.i_alarm
        else -> null
    }

internal fun MainActivity.act(a: String, r: Row): Boolean {
    val leaves =
        when (a) {
            "delete" -> {
                Actions.discard(this, r)
                Mail.messages.none { it.mailRef == r.head.mailRef }
            }
            "archive" -> {
                Actions.archive(this, r)
                true
            }
            "toggleRead" -> {
                Actions.read(this, r, !r.isRead)
                false
            }
            "toggleFlag" -> {
                Actions.star(this, r, !r.star)
                false
            }
            "snooze" -> {
                Actions.snooze(
                    this,
                    listOf(r),
                    java.time.LocalDate.now()
                        .plusDays(1)
                        .atTime(8, 0)
                        .atZone(java.time.ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli(),
                )
                true
            }
            else -> false
        }
    if (leaves) {
        if (conversation?.holds(r) == true) closeBeside() else redraw()
    } else Screen.THREAD.postDelayed({ if (!isDestroyed) redraw() }, 170)
    return leaves
}

internal fun MainActivity.readRow(r: Row) {
    if (r.head.draft || Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder) == "drafts") {
        startActivity(Intent(this, Compose::class.java).putExtra("bozza", r.head.mailRef.json().toString()))
        return
    }
    Mail.opened = r
    readHere(r.head.mailRef)
}

/** The rows of the list: messages, titles of the groups, and "show more". */
internal class Rows(private val s: MainActivity) : BaseAdapter() {
    override fun getCount() = s.choices.size

    override fun getItem(n: Int) = s.choices[n].content

    override fun getItemId(n: Int) = n.toLong()

    override fun getViewTypeCount() = 3

    override fun getItemViewType(n: Int) =
        when (s.choices[n].content) {
            is Row -> 0
            is Head -> 1
            else -> 2
        }

    override fun isEnabled(n: Int) = s.choices[n].content is Row

    override fun areAllItemsEnabled() = false

    override fun getView(n: Int, x: View?, p: ViewGroup): View {
        val q = s.choices[n]
        return when (val r = q.content) {
            is Row ->
                ((x as? RowView)
                        ?: RowView(s) { vr ->
                            (0 until s.listing!!.childCount)
                                .firstOrNull { s.listing!!.getChildAt(it) === vr }
                                ?.let { s.rowA(s.listing!!.firstVisiblePosition + it) }
                                ?.let(s::chooseRow)
                        })
                    .apply {
                        fill(
                            s,
                            q,
                            Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder) in listOf("sent", "drafts"),
                            r.head.mailRef in s.selected,
                            Mail.place.mailbox == null && Mail.mailboxes.size > 1,
                            s.conversation?.holds(r) == true,
                        )
                    }
            is Head ->
                Card(s).apply {
                    if (n > 0) card.addView(s.v.line(), FrameLayout.LayoutParams(FULL, 1, Gravity.TOP))
                    val shade =
                        when (r.which) {
                            "person" -> s.v.col.person
                            "notification" -> s.v.col.notification
                            "newsletter" -> s.v.col.newsletter
                            else -> s.v.col.muted
                        }
                    val f =
                        s.v
                            .row(
                                s.v.figure(
                                    when (r.which) {
                                        "person" -> R.drawable.i_people
                                        "notification" -> R.drawable.i_bell
                                        "newsletter" -> R.drawable.i_newsletter
                                        else -> R.drawable.i_read
                                    },
                                    shade,
                                    16,
                                ),
                                s.v.caption(r.label, 16, true, shade).apply {
                                    layoutParams = spot(CORRECT).apply { marginStart = s.v.dp(8) }
                                },
                            )
                            .apply {
                                setPadding(s.v.dp(19), s.v.dp(6), s.v.dp(9), 0)
                                minimumHeight = s.v.dp(50)
                            }
                    if (r.which != "seen") {
                        f.addView(
                            s.v.caption(r.rows.size.toString(), 13, true, s.v.col.muted),
                            spot(0, bulk = 1f).apply { marginStart = s.v.dp(8) },
                        )
                        f.addView(
                            s.v.glyph(R.drawable.i_mark_read, s.tr("Segna tutti letti"), inner = 18) {
                                Actions.markRead(s, r.rows, true)
                                r.rows.forEach { Mail.keep -= it.head.mailRef }
                                s.redraw()
                            }
                        )
                        f.addView(
                            s.v.glyph(R.drawable.i_archive, s.tr("Archivia tutti"), inner = 18) {
                                Actions.archive(s, r.rows)
                                s.redraw()
                            }
                        )
                    }
                    card.addView(f)
                }
            else ->
                Card(s).apply {
                    card.addView(
                        s.v
                            .caption(
                                s.v.withIcon(
                                    s.tr("Mostra altri {0}", (r as Rest).howMany),
                                    R.drawable.i_down,
                                    s.v.col.accent,
                                    15,
                                ),
                                14.5,
                                true,
                                s.v.col.accent,
                            )
                            .apply {
                                gravity = Gravity.CENTER
                                minHeight = s.v.dp(48)
                                background = s.v.tap(null)
                                accessibilityDelegate = Ui.PUSH
                                setOnClickListener {
                                    s.opened += r.which
                                    s.redraw()
                                }
                            }
                    )
                }
        }
    }
}
