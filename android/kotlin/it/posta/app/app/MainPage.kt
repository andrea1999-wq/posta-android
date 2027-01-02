package it.posta.app

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.*
import android.view.*
import android.widget.*

// The page of the mail: the header, the search, the list with its gestures. Part of MainActivity.

internal fun MainActivity.build() {
    panes = Panes.of(this)
    mailPage = mailPageView().let { if (panes.two) sideBySide(it) else it }
    lookup = Lookup(this) { q -> passes(Mail.place.copy(search = q)) }
    subfolders = v.stack(0)
    val scrolls =
        ScrollView(this).apply {
            sideBar(v)
            addView(subfolders)
        }
    menuFooter =
        v.row().apply {
            minimumHeight = v.dp(46)
            setPadding(0, 0, v.dp(8), 0)
        }
    panel =
        v.stack(0, scrolls.apply { layoutParams = spot(FULL, 0, 1f) }, v.line(), menuFooter).apply {
            setBackgroundColor(v.col.menu)
            isClickable = true
            if (panes.menu == 0) elevation = v.dp(12).toFloat()
        }
    menu =
        FrameLayout(this).apply {
            setBackgroundColor(0x6B0A0C14)
            isClickable = true
            visibility = View.GONE
            setOnClickListener { closeMenu() }
            if (panes.menu == 0)
                addView(
                    panel,
                    FrameLayout.LayoutParams(
                        minOf(v.dp(330), resources.displayMetrics.widthPixels - v.dp(52)),
                        FULL,
                    ),
                )
        }
    writeOut =
        v.glyph(R.drawable.i_write, tr("Scrivi"), Color.WHITE, measured = 62, inner = 24) {
                if (currentPage == 1) calendar?.newEvent() else startActivity(Intent(this, Compose::class.java))
            }
            .apply {
                background = v.tap(v.rounded(v.col.full, 20), 20)
                elevation = v.dp(8).toFloat()
            }
    pages = FrameLayout(this)
    oldCopy()
    drawer =
        Drawer(this, menu, panel, ::prepareMenu, ::menuSettle) {
            currentPage == 0 && listing != null && selected.isEmpty() && Store.menuGesture(this)
        }
    drawer.still = panes.menu > 0
    val from = v.dp(panes.menu)
    val everything = drawer.apply {
        if (panes.menu > 0) addView(panel, FrameLayout.LayoutParams(from, FULL))
        addView(pages, FrameLayout.LayoutParams(FULL, FULL).apply { leftMargin = from })
        addView(
            writeOut,
            FrameLayout.LayoutParams(v.dp(62), v.dp(62), Gravity.BOTTOM or Gravity.END).apply {
                rightMargin = v.dp(14)
            },
        )
        addView(
            lookup.view.apply { elevation = v.dp(10).toFloat() },
            FrameLayout.LayoutParams(if (panes.two) v.dp(panes.list) else FULL, FULL).apply { leftMargin = from },
        )
        addView(menu.apply { elevation = v.dp(12).toFloat() }, FrameLayout.LayoutParams(FULL, FULL))
    }
    below = { b ->
        bottomRoom = b
        conversation?.below(b)
        (writeOut.layoutParams as FrameLayout.LayoutParams).let {
            it.bottomMargin = b + v.dp(14)
            writeOut.layoutParams = it
        }
        (selectionBar.layoutParams as FrameLayout.LayoutParams).let {
            it.bottomMargin = b + v.dp(14)
            selectionBar.layoutParams = it
        }
        val footer = b + v.dp(96)
        listing?.setPadding(0, 0, 0, footer)
        lookup.view.setPadding(0, 0, 0, b)
        panel.setPadding(0, 0, 0, if (b <= v.dp(36)) 0 else b)
        calendar?.footer(footer)
    }
    reveal(everything)
    drawFolders()
    showPage(currentPage)
}

internal fun MainActivity.mailPageView(): FrameLayout {
    heading =
        v.caption("", 22, rows = 1).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
            letterSpacing = -.01f
            layoutParams = spot(CORRECT, bulk = 0f)
        }
    view =
        v.caption("", 13, hue = v.col.accent, rows = 1).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
        }
    // What was searched, over its results: tapped, it opens the search page again.
    search =
        v.caption("", 16, rows = 1).apply {
            background = v.tap(v.rounded(v.col.veil, 99), 99)
            gravity = Gravity.CENTER_VERTICAL
            minHeight = v.dp(46)
            setPadding(v.dp(16), 0, v.dp(16), 0)
            setCompoundDrawablesRelative(
                getDrawable(R.drawable.i_search)!!.mutate().apply {
                    setTint(v.col.muted)
                    setBounds(0, 0, v.dp(18), v.dp(18))
                },
                null,
                null,
                null,
            )
            compoundDrawablePadding = v.dp(11)
            accessibilityDelegate = Ui.PUSH
            setOnClickListener { lookup.openUp(Mail.place.search) }
        }
    notices = v.stack(0).apply { setPadding(v.dp(12), 0, v.dp(12), 0) }
    account =
        v.caption("", 16, hue = v.col.text2, rows = 1).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
        }
    unreadOnly = v.caption("", 13.5, hue = v.col.muted, rows = 1)
    selectAllButton =
        v.glyph(R.drawable.i_all_read, tr("Segna tutto come letto"), v.col.muted, measured = 46, inner = 21) {
            everythingRead(Mail.place)
        }
    val top =
        v.stack(
            0,
            v.row(
                    v.row(
                            v.figure(R.drawable.i_user, v.col.muted, 20),
                            account.apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(22) } },
                            unreadOnly,
                        )
                        .apply {
                            minimumHeight = v.dp(54)
                            setPadding(v.dp(21), 0, v.dp(8), 0)
                            background = v.tap(null, 0)
                            accessibilityDelegate = Ui.PUSH
                            setOnClickListener { openMenu() }
                            layoutParams = spot(0, bulk = 1f)
                        },
                    selectAllButton,
                )
                .apply { setPadding(0, 0, v.dp(6), 0) },
            notices,
        )
    // Older mail on its way: among the rows, with nothing behind it.
    others =
        v.spinner().apply {
            visibility = View.GONE
            contentDescription = tr("Carico…")
        }
    val l =
        Scrollable(this).apply {
            divider = null
            setBackgroundColor(Color.TRANSPARENT)
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            sideBar(v)
            clipToPadding = false
            itemsCanFocus = true
            addHeaderView(top, null, false)
            addFooterView(
                FrameLayout(this@mailPageView).apply {
                    addView(
                        others,
                        FrameLayout.LayoutParams(v.dp(26), v.dp(26), Gravity.CENTER).apply {
                            setMargins(0, v.dp(18), 0, v.dp(18))
                        },
                    )
                },
                null,
                false,
            )
            adapter = Rows(this@mailPageView)
            setOnItemClickListener { _, _, n, _ ->
                rowA(n)?.let { if (selected.isNotEmpty()) chooseRow(it) else readRow(it) }
            }
            setOnItemLongClickListener { _, _, n, _ ->
                rowA(n)?.let { r -> Actions.menu(this@mailPageView, r, { chooseRow(r) }) { redraw() } }
                true
            }
            setOnScrollListener(
                object : AbsListView.OnScrollListener {
                    override fun onScrollStateChanged(x: AbsListView?, s: Int) {}

                    override fun onScroll(x: AbsListView?, first: Int, seen: Int, total: Int) {
                        if (choices.isNotEmpty() && first + seen > total - 12) loadMore()
                    }
                }
            )
            gesture = { rightSide, n ->
                if (selected.isNotEmpty() || rightSide && Store.menuGesture(this@mailPageView)) null
                else rowA(n)?.let { gestureLook(gestureDeed(rightSide), it) }
            }
            done = { rightSide, n -> rowA(n)?.let { act(gestureDeed(rightSide), it) } ?: false }
            pull = { q ->
                if (!renew) {
                    if (q > 0) {
                        spinner.animate().cancel()
                        spinner.visibility = View.VISIBLE
                        spinner.translationY = Motion.spinner(q, spinnerTall)
                    } else showRound(false)
                }
            }
            pulled = {
                readFrom(false, fresh = true)
                folders()
            }
        }
    listing = l
    val label =
        v.stack(
                0,
                v.row(
                    heading,
                    v.figure(R.drawable.i_down, v.col.caption, 18).apply {
                        (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(4)
                    },
                ),
                view,
            )
            .apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(v.dp(8), v.dp(4), v.dp(8), v.dp(4))
                background = v.tap(null, 14)
                accessibilityDelegate = Ui.PUSH
                tooltipText = tr("Come vedere l'elenco")
                setOnClickListener { views() }
                layoutParams = spot(0, FULL, 1f)
            }
    howManyStars =
        v.caption("", 10.5, true, Color.WHITE).apply {
            gravity = Gravity.CENTER
            minWidth = v.dp(18)
            minHeight = v.dp(17)
            setPadding(v.dp(4), 0, v.dp(4), 0)
            background = v.rounded(v.col.full, 99)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    stars =
        FrameLayout(this).apply {
            visibility = View.GONE
            addView(
                v.glyph(R.drawable.i_star_full, "", v.col.accent, measured = 46, inner = 22) {
                    passes(Where(folder = Where.STARS))
                },
                FrameLayout.LayoutParams(v.dp(46), v.dp(46)),
            )
            addView(
                howManyStars,
                FrameLayout.LayoutParams(CORRECT, CORRECT, Gravity.TOP or Gravity.END).apply { topMargin = v.dp(2) },
            )
        }
    searchButton = v.glyph(R.drawable.i_search, tr("Cerca"), measured = 42, inner = 24) { openSearch() }
    val calendar = v.glyph(R.drawable.i_calendar, tr("Calendario"), measured = 42, inner = 24) { showPage(1) }
    allInboxes =
        v.glyph(R.drawable.i_all, tr("Tutte le caselle"), v.col.accent, v.col.active, measured = 42, inner = 22) {
            passes(Where())
        }
    header =
        v.row(
                v.glyph(R.drawable.i_menu, tr("Cartelle"), measured = 46, inner = 25) { openMenu() }
                    .apply { if (panes.menu > 0) visibility = View.GONE },
                label,
                stars,
                searchButton,
                allInboxes,
                calendar,
            )
            .apply { setPadding(v.dp(8), 0, v.dp(8), 0) }
    searchPlace =
        FrameLayout(this).apply {
            visibility = View.GONE
            setPadding(v.dp(14), v.dp(2), v.dp(14), v.dp(8))
            addView(search, FrameLayout.LayoutParams(FULL, CORRECT))
        }
    selectionBar =
        v.row().apply {
            background = v.rounded(v.col.surface, 99, v.col.border)
            elevation = v.dp(10).toFloat()
            isClickable = true
            setPadding(v.dp(18), 0, v.dp(6), 0)
            visibility = View.GONE
        }
    placeholderText =
        v.caption("", 15.5, hue = v.col.muted).apply {
            gravity = Gravity.CENTER
            layoutParams = spot(above = v.dp(10))
        }
    swapDates =
        v.button(tr("Scambia le date"), false) {
                val d = Mail.place
                passes(d.copy(search = MailFilter.datesSwapped(d.search, Texts.language(this))))
            }
            .apply {
                visibility = View.GONE
                layoutParams = spot(above = v.dp(14))
            }
    placeholder =
        v.stack(
                0,
                v.figure(R.drawable.i_mark_read, v.col.veiled(v.col.muted, .55f), 34),
                placeholderText,
                swapDates,
            )
            .apply {
                gravity = Gravity.CENTER
                setPadding(v.dp(32), v.dp(100), v.dp(32), 0)
            }
    // A full circle in the opposite tone of the theme, or it gets lost over the rows.
    val (bottom, tick) = if (v.col.dark) Color.WHITE to 0xFF17181C.toInt() else 0xFF17181C.toInt() to Color.WHITE
    spinner =
        v.spinner().apply {
            background = v.rounded(bottom, 99)
            elevation = v.dp(4).toFloat()
            v.dp(7).let { setPadding(it, it, it, it) }
            indeterminateTintList = android.content.res.ColorStateList.valueOf(tick)
            visibility = View.GONE
            translationY = Motion.spinner(0f, spinnerTall)
        }
    val below =
        FrameLayout(this).apply {
            addView(l, FrameLayout.LayoutParams(FULL, FULL))
            addView(placeholder, FrameLayout.LayoutParams(FULL, FULL))
            addView(
                spinner,
                FrameLayout.LayoutParams(v.dp(42), v.dp(42), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                    topMargin = v.dp(10)
                },
            )
        }
    return FrameLayout(this).apply {
        setBackgroundColor(v.col.surface)
        addView(
            v.stack(
                0,
                header.apply { layoutParams = spot(FULL, v.dp(64)) },
                searchPlace,
                below.apply { layoutParams = spot(FULL, 0, 1f) },
            ),
            FrameLayout.LayoutParams(FULL, FULL),
        )
        addView(
            selectionBar,
            FrameLayout.LayoutParams(FULL, v.dp(62), Gravity.BOTTOM).apply {
                v.dp(14).let { setMargins(it, 0, it, it) }
            },
        )
    }
}

/** The wheel comes down from under the header, and goes back up there when done. */
internal fun MainActivity.showRound(yes: Boolean) {
    if (yes) {
        spinner.visibility = View.VISIBLE
        spinner
            .animate()
            .translationY(0f)
            .setDuration(Motion.DROPDOWN)
            .setInterpolator(Motion.CURVE)
            .withEndAction(null)
    } else if (spinner.visibility == View.VISIBLE)
        spinner
            .animate()
            .translationY(Motion.spinner(0f, spinnerTall))
            .setDuration(Motion.DROPDOWN)
            .setInterpolator(Motion.CURVE)
            .withEndAction { spinner.visibility = View.GONE }
}

/** How to see this list: plain, split in groups, only what is still to read. */
internal fun MainActivity.views() {
    val d = Mail.place
    val smart = Mail.prefs.optBoolean("smartInbox")
    fun all(then: () -> Unit) = {
        if (d.notRead) passes(d.copy(notRead = false))
        then()
    }
    fun smart(yes: Boolean) {
        if (smart != yes) Preferences.change(this, "smartInbox", yes) { redraw() }
    }
    // Smart mail splits people, notifications and newsletters: only the inbox has them mixed.
    val toRead =
        listOf(
            Screen.Entry(tr("Da leggere"), R.drawable.i_read, d.notRead) { passes(d.copy(notRead = !d.notRead)) },
            Screen.Entry(tr("Aggiorna"), R.drawable.i_refresh) {
                readFrom(false, fresh = true)
                folders()
            },
        )
    // Results are never split either: there the choice would change nothing on screen.
    if (d.usage != "inbox" || d.search.isNotEmpty()) {
        val plain = if (d.usage == "inbox") tr("Elenco semplice") else tr("Tutti i messaggi")
        choose(null, listOf(Screen.Entry(plain, R.drawable.i_unread, !d.notRead, perform = all {})) + toRead)
        return
    }
    choose(
        null,
        listOf(
            Screen.Entry(
                tr("Elenco semplice"),
                R.drawable.i_unread,
                !d.notRead && !smart,
                perform = all { smart(false) },
            ),
            Screen.Entry(tr("Posta smart"), R.drawable.i_people, !d.notRead && smart, perform = all { smart(true) }),
        ) + toRead,
    )
}

internal fun MainActivity.openSearch() {
    if (Mail.place.search.isNotEmpty()) passes(Mail.place.copy(search = "")) else lookup.openUp("")
}

internal fun MainActivity.showSearch() {
    val yes = Mail.place.search.isNotEmpty()
    search.text = Mail.place.search
    searchPlace.visibility = if (yes) View.VISIBLE else View.GONE
    searchButton.setImageResource(if (yes) R.drawable.i_close else R.drawable.i_search)
    searchButton.isSelected = yes
    (if (yes) tr("Chiudi") else tr("Cerca")).let {
        searchButton.contentDescription = it
        searchButton.tooltipText = it
    }
}
