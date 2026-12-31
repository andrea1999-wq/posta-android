package it.posta.app

import android.content.Intent
import android.graphics.Color
import android.os.*
import android.view.*
import android.widget.*

// The menu that comes in from the left: drawing it, opening it, closing it. Part of MainActivity.

internal fun MainActivity.drawFolders() {
    // Closed, nobody sees it: it's filled when it opens. While it moves, drawing it again would make it stutter.
    if (listing == null || panes.menu == 0 && menu.visibility != View.VISIBLE) return
    if (inMotion) {
        foldersAfter = true
        return
    }
    val from = Mail.mailboxes.sumOf { it.unreadOnly }
    subfolders.removeAllViews()
    subfolders.addView(
        v.row(
                ImageView(this).apply {
                    setImageResource(R.mipmap.icon)
                    clipToOutline = true
                    outlineProvider =
                        object : ViewOutlineProvider() {
                            override fun getOutline(x: View, o: android.graphics.Outline) =
                                o.setRoundRect(0, 0, x.width, x.height, v.dp(8).toFloat())
                        }
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    layoutParams = spot(v.dp(30), v.dp(30))
                },
                v.caption("Posta", 21, true).apply {
                    layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) }
                },
                v.glyph(
                    R.drawable.i_palette,
                    tr("Cambia colore"),
                    if (tintsOpened) v.col.accent else v.col.text2,
                    if (tintsOpened) v.col.active else 0,
                ) {
                    tintsOpened = !tintsOpened
                    drawFolders()
                },
            )
            .apply { setPadding(v.dp(18), v.dp(10), v.dp(10), v.dp(8)) }
    )
    if (tintsOpened && Mail.me != null)
        subfolders.addView(
            v.dots(
                Colors.TINTS.map { it.key to it.value.first.toInt() },
                Mail.prefs.optString("accent").ifEmpty { "blue" },
            ) { k ->
                Preferences.change(this, "accent", k) { if (MainActivity.follow(this)) recreate() }
            },
            spot(side = v.dp(14), below = v.dp(8)),
        )
    val d = Mail.place
    val many = Mail.mailboxes.size > 1
    val mail = currentPage == 0
    // The common entries and each mailbox have a box of their own; a mailbox's has a hint of its colour.
    var group = subfolders
    fun newer(bottom: Int, edge: Int = 0) {
        group =
            v.stack(0).apply {
                background = v.rounded(bottom, 24, edge)
                setPadding(0, v.dp(4), 0, v.dp(4))
            }
        subfolders.addView(group, spot(side = v.dp(10), below = v.dp(10)))
    }
    fun entry(
        glyph: Int,
        label: String,
        n: Int,
        chosen: Boolean,
        indent: Int = 0,
        red: Boolean = false,
        highlighted: Boolean = false,
        long: (() -> Unit)? = null,
        perform: () -> Unit,
    ) {
        val shade = if (chosen) v.col.accent else if (red) v.col.danger else v.col.caption
        group.addView(
            v.row(
                    v.figure(glyph, if (chosen || red) shade else v.col.text2, 20),
                    v.caption(label, 15.5, chosen || n > 0, shade, 1).apply {
                        layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(16) }
                    },
                    v.caption(
                            if (n > 0) n.toString() else "",
                            if (highlighted) 12 else 13.5,
                            true,
                            if (highlighted) Color.WHITE else if (chosen) v.col.accent else v.col.text2,
                        )
                        .apply {
                            if (highlighted && n > 0) {
                                gravity = Gravity.CENTER
                                background = v.rounded(v.col.full, 99)
                                minWidth = v.dp(22)
                                minHeight = v.dp(20)
                                setPadding(v.dp(6), 0, v.dp(6), 0)
                            }
                        },
                )
                .apply {
                    setPadding(v.dp(12 + indent), 0, v.dp(16), 0)
                    minimumHeight = v.dp(48)
                    background = v.tap(if (chosen) v.rounded(v.col.active, 99) else null, 99)
                    isSelected = chosen
                    accessibilityDelegate = Ui.PUSH
                    setOnClickListener { perform() }
                    if (long != null)
                        setOnLongClickListener {
                            long()
                            true
                        }
                },
            spot(side = v.dp(4)),
        )
    }
    fun pagesRead(x: Where): () -> Unit = {
        choose(null, listOf(Screen.Entry(tr("Segna tutto come letto"), R.drawable.i_all_read) { everythingRead(x) }))
    }
    fun singleFolder(glyph: Int, which: String, n: Int = 0, highlighted: Boolean = false) =
        entry(
            glyph,
            singleName(which),
            n,
            mail && d.mailbox == null && d.folder == which,
            highlighted = highlighted,
            long = if (which == Where.STARS || which == Where.SPAM) pagesRead(Where(folder = which)) else null,
        ) {
            passes(Where(folder = which))
        }
    fun shared() {
        newer(v.col.box)
        if (many)
            entry(R.drawable.i_all, tr("Tutte le caselle"), from, mail && d.singleInbox, long = pagesRead(Where())) {
                passes(Where())
            }
        // With a single mailbox only the starred ones say something its own folders don't.
        if (Mail.recent && Mail.mailboxes.isNotEmpty())
            singleFolder(
                if (Mail.stars > 0) R.drawable.i_star_full else R.drawable.i_star,
                Where.STARS,
                Mail.stars,
                true,
            )
        if (many) singleFolder(R.drawable.i_send, Where.SENT)
        if (many && Mail.sa225) singleFolder(R.drawable.i_drafts, Where.DRAFTS)
        if (many && Mail.recent) {
            singleFolder(R.drawable.i_spam, Where.SPAM, Mail.mailboxes.sumOf { it.unreadOnly("junk") })
            singleFolder(R.drawable.i_delete, Where.TRASH)
        }
        entry(R.drawable.i_calendar, tr("Calendario"), 0, currentPage == 1) {
            showPage(1)
            thenClose()
        }
        if (Mail.mailboxes.isNotEmpty())
            entry(R.drawable.i_subscriptions, tr("Iscrizioni"), 0, false) {
                closeMenu { Subscriptions(this) { c, who -> passes(Where(c, search = who)) } }
            }
        if (Mail.recent && Mail.mailboxes.isNotEmpty())
            entry(R.drawable.i_pixel, tr("Pixel di lettura"), 0, false) { closeMenu { Openings(this, this::showSent) } }
        if (Mail.outbox.isNotEmpty())
            entry(
                R.drawable.i_clock,
                tr("Posta in uscita"),
                Mail.outbox.size,
                false,
                red = Mail.outbox.any { it.optString("state") == "failed" },
            ) {
                closeMenu {
                    Outbox(this) {
                        drawFolders()
                        readFrom(false)
                    }
                }
            }
        if (Mail.awaited.isNotEmpty())
            entry(
                R.drawable.i_hourglass,
                tr("Aspetto risposta"),
                Mail.awaited.size,
                false,
                red = Mail.awaited.any { it.optBoolean("late") },
            ) {
                closeMenu { Waiting(this) }
            }
        if (Mail.away)
            entry(R.drawable.i_palm, tr("Risposta automatica"), 0, false) {
                closeMenu {
                    startActivity(Intent(this, SettingsScreen::class.java).putExtra("scheda", SettingsScreen.ANSWERS))
                }
            }
    }
    /** The categories, in a box that opens and closes like a mailbox. */
    fun topicList() {
        val themes = Topic.visible(Mail.topics)
        if (themes.isEmpty() && !(Mail.prepare && Mail.topics.isNotEmpty())) return
        val opened = opening[Where.TOPIC] ?: true
        newer(v.col.box)
        group.addView(
            v.row(
                    v.figure(R.drawable.i_categories, v.col.text2, 19),
                    v.caption(tr("Categorie"), 15, true, rows = 1).apply {
                        layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(16) }
                    },
                    v.glyph(R.drawable.i_write, tr("Aggiungi o cambia le categorie"), inner = 18) {
                        closeMenu {
                            startActivity(
                                Intent(this, SettingsScreen::class.java)
                                    .putExtra("scheda", SettingsScreen.FILTERS)
                                    .putExtra("categorie", true)
                            )
                        }
                    },
                    v.figure(R.drawable.i_right, v.col.muted, 18).apply { rotation = if (opened) 90f else 0f },
                )
                .apply {
                    setPadding(v.dp(12), 0, v.dp(16), 0)
                    minimumHeight = v.dp(56)
                    background = v.tap(null, 99)
                    accessibilityDelegate = Ui.PUSH
                    setOnClickListener {
                        opening[Where.TOPIC] = !opened
                        drawFolders()
                    }
                },
            spot(side = v.dp(4)),
        )
        if (opened && themes.isEmpty())
            group.addView(
                v.caption(tr("Le sto preparando…"), 14, hue = v.col.muted).apply {
                    setPadding(v.dp(22), 0, v.dp(22), v.dp(12))
                }
            )
        if (opened)
            for (a in themes) Where(folder = Where.TOPIC + a.id).let { x ->
                entry(
                    a.glyph,
                    a.label,
                    a.new,
                    mail && d == x.copy(search = d.search, notRead = d.notRead),
                    long = pagesRead(x),
                ) {
                    passes(x)
                }
            }
    }
    val below = Store.menuBelow(this)
    if (!below) {
        shared()
        topicList()
    }
    for (c in Mail.mailboxes) {
        // With several mailboxes all of them are seen first: folders only for the open one, or for those opened by
        // hand.
        val opened = opening[c.id] ?: (!many || d.mailbox == c.id)
        newer(v.col.boxOf(c.hue), v.col.edge(c.hue))
        val inner = v.stack(0)
        fun fill() {
            val before = group
            group = inner
            inner.removeAllViews()
            c.mistake?.let { e ->
                inner.addView(
                    v.caption(e, 14, hue = v.col.danger).apply { setPadding(v.dp(22), 0, v.dp(22), v.dp(10)) }
                )
            }
            if (c.folders == null) {
                if (c.mistake == null) inner.addView(v.spin())
            } else
                for (f in c.inOrder()) if (f.openable)
                    entry(
                        Actions.glyph(f.usage),
                        folderName(f),
                        if (f.usage in listOf("sent", "drafts", "trash", "snoozed")) 0 else f.notRead,
                        mail && (d.mailbox == c.id || d.mailbox == null && !many) && d.folder == f.route,
                        if (f.usage == null) f.inner * 16 else 0,
                        long = pagesRead(Where(c.id, f.route)),
                    ) {
                        passes(Where(c.id, f.route))
                    }
            group = before
        }
        val howMany = v.caption("", 13.5, true, v.col.text2)
        val arrow =
            v.figure(R.drawable.i_right, v.col.muted, 18).apply {
                (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(8)
            }
        // Small to look at, as on the site, and wide to touch: the number and the arrow are one button as tall as the
        // row, seen only while pressed.
        // A finger aiming at the arrow must not open the mailbox.
        val dropdown =
            v.row(howMany, arrow).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                setPadding(v.dp(16), 0, v.dp(16), 0)
                minimumWidth = v.dp(104)
                minimumHeight = v.dp(56)
                background = v.tap(null, 99)
                accessibilityDelegate = Ui.PUSH
            }
        fun status(yes: Boolean) {
            howMany.text = if (!yes && c.unreadOnly > 0) c.unreadOnly.toString() else ""
            dropdown.contentDescription = if (yes) tr("Nascondi le cartelle") else tr("Mostra le cartelle")
        }
        dropdown.setOnClickListener {
            val yes = !(opening[c.id] ?: opened)
            opening[c.id] = yes
            status(yes)
            // Drawn again between the finger and the click: this one is no longer on the screen, the new one has to
            // show it.
            if (!dropdown.isAttachedToWindow) {
                drawFolders()
                return@setOnClickListener
            }
            arrow.animate().rotation(if (yes) 90f else 0f).setDuration(Motion.DROPDOWN).setInterpolator(Motion.CURVE)
            if (yes) fill()
            Motion.dropdown(inner, yes)
        }
        status(opened)
        if (opened) {
            arrow.rotation = 90f
            fill()
        }
        group.addView(
            v.row(
                    v.figure(Logos.mono(c), v.col.logo(c.hue), 19),
                    v.caption(c.label.ifBlank { c.email }, 15, true, rows = 1).apply {
                        layoutParams =
                            spot(0, bulk = 1f).apply {
                                marginStart = v.dp(16)
                                marginEnd = v.dp(8)
                            }
                    },
                    dropdown,
                )
                .apply {
                    setPadding(v.dp(12), 0, 0, 0)
                    minimumHeight = v.dp(56)
                    background = v.tap(null, 99)
                    accessibilityDelegate = Ui.PUSH
                    setOnClickListener { passes(Where(c.id)) }
                    setOnLongClickListener {
                        pagesRead(Where(c.id))()
                        true
                    }
                },
            spot(side = v.dp(4)),
        )
        group.addView(inner, spot())
    }
    if (below) {
        topicList()
        shared()
    }
    menuFooter.removeAllViews()
    fun option(i: Int, n: String, f: () -> Unit) =
        menuFooter.addView(v.glyph(i, n, measured = 38, inner = 18) { closeMenu(f) })
    menuFooter.addView(
        v.caption(Mail.me?.optString("name") ?: "", 13, hue = v.col.text2, rows = 1),
        spot(0, bulk = 1f).apply { marginStart = v.dp(16) },
    )
    if (Mail.me != null)
        option(R.drawable.i_mailboxes, tr("Caselle")) {
            Mailboxes(this) {
                folders()
                readFrom(false)
            }
        }
    option(R.drawable.i_settings, tr("Impostazioni")) { startActivity(Intent(this, SettingsScreen::class.java)) }
    if (Mail.me != null) option(R.drawable.i_leave, tr("Esci")) { SettingsScreen.leave(this) }
}

/** The name of a list that takes from all mailboxes. */
internal fun MainActivity.togetherName(d: Where) =
    d.topic?.let { id -> Mail.topics.find { it.id == id }?.label ?: tr("Categoria") } ?: singleName(d.folder)

internal fun MainActivity.singleName(which: String) =
    when (which) {
        Where.STARS -> tr("Contrassegnate")
        Where.SENT -> tr("Tutti gli inviati")
        Where.SPAM -> tr("Tutto lo spam")
        Where.DRAFTS -> tr("Tutte le bozze")
        else -> tr("Tutto il cestino")
    }

internal val MainActivity.menuIsOpen
    get() = listing != null && menu.visibility == View.VISIBLE

internal fun MainActivity.openMenu() {
    if (panes.menu > 0) return
    prepareMenu()
    menuSettle(true)
}

/** Filled and visible, but still outside the screen. */
internal fun MainActivity.prepareMenu() {
    hideKeyboard()
    panel.animate().cancel()
    inMotion = false
    menu.visibility = View.VISIBLE
    drawFolders()
    folders()
    drawer.moveTo(-drawer.wide())
}

/** From wherever the panel is, to fully open or closed. */
internal fun MainActivity.menuSettle(isOpen: Boolean) {
    val target = if (isOpen) 0f else -drawer.wide()
    panel.animate().cancel()
    inMotion = true
    if (isOpen) menuAfter = null
    panel
        .animate()
        .translationX(target)
        .setDuration(Motion.lasting((target - panel.translationX) / drawer.wide(), isOpen))
        .setInterpolator(Motion.CURVE)
        .withLayer()
        .setUpdateListener { drawer.moveTo(panel.translationX) }
        .withEndAction {
            drawer.moveTo(target)
            if (!isOpen) menu.visibility = View.GONE
            inMotion = false
            if (foldersAfter) {
                foldersAfter = false
                drawFolders()
            }
            if (listLater) {
                listLater = false
                redraw()
            }
            menuAfter.also { menuAfter = null }?.invoke()
        }
}

/** It slides away the way it came; `then` when it's gone. */
internal fun MainActivity.closeMenu(then: (() -> Unit)? = null) {
    if (menuIsOpen) {
        menuAfter = then
        menuSettle(false)
    } else then?.invoke()
}

/** After the page behind has been drawn, so the slide starts with the phone at rest. */
internal fun MainActivity.thenClose() {
    if (menuIsOpen) panel.postOnAnimation { panel.post { closeMenu() } }
}
