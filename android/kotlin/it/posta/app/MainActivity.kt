package it.posta.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONObject

/** Le pagine dell'app: posta, calendario e cartelle; se non si è entrati, l'accesso. */
class MainActivity : Screen() {
    private var listing: Scrollable? = null
    /** The header, always in sight: folder and view, starred to read, search. Under it, moving with the list, the mailbox. */
    private lateinit var heading: TextView; private lateinit var viewOf: TextView; private lateinit var stars: FrameLayout; private lateinit var howManyStars: TextView; private lateinit var slow: ImageButton; /** The way back to every mailbox's inbox, when looking elsewhere. */ private lateinit var allThe: ImageButton; private lateinit var searchPlace: FrameLayout
    private lateinit var account: TextView; private lateinit var unreadOnly: TextView; private lateinit var everyone: ImageButton; private var tintsOpened = false
    private lateinit var placeholder: LinearLayout; private lateinit var placeholderText: TextView
    private lateinit var turn: ProgressBar; private lateinit var others: ProgressBar; private lateinit var search: TextView; private lateinit var lookup: Lookup; private lateinit var header: LinearLayout; private lateinit var notices: LinearLayout
    private lateinit var chosen: LinearLayout; private lateinit var writeOut: ImageButton
    private lateinit var mailPage: FrameLayout; private lateinit var subfolders: LinearLayout
    /** Il menu che entra da sinistra: il velo, il pannello e la riga in fondo. */
    private lateinit var menu: FrameLayout; private lateinit var panel: LinearLayout; private lateinit var drawer: Drawer; private lateinit var menuFooter: LinearLayout
    private var calendar: Calendar? = null
    private lateinit var pages: FrameLayout
    /** 0 posta, 1 calendario. */
    private var pageOf = 0
    private var choices: List<Piece> = emptyList()
    private val openedOnes = HashSet<String>()
    /** Le caselle aperte o chiuse a mano nel menu. */
    private val opening = HashMap<String, Boolean>()
    /** I messaggi scelti, quando si agisce su più di uno. */
    private val chosenOnes = LinkedHashSet<MailRef>()
    private var uploading = false; /** The first page is being read: the wheel at the top is about that, not about older mail. */ private var renew = false; /** Searching, some mailboxes haven't answered yet. */ private var lookUp = false; private var toReload = false; private var lette = 1
    override val noticeSpace get() = if (listing == null) 14 else 90

    override fun onCreate(b: Bundle?) { super.onCreate(b); pageOf = minOf(1, b?.getInt("pagina") ?: 0); Notices.channels(this); if (b == null) openUp(intent) else launch() }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putInt("pagina", pageOf) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); openUp(i) }

    private fun openUp(i: Intent) {
        if (Store.base(this) == null) { startActivity(Intent(this, SettingsScreen::class.java)); finish(); return }
        val deed = i.action; val store = i.data; val place = Net.route(i.getStringExtra("apri"))
        // Ruotare o riaprire l'app non deve rifare la stessa azione.
        i.removeExtra("apri"); i.data = null; i.action = Intent.ACTION_MAIN
        if (deed == "it.posta.app.NUOVO" || listing == null) launch()
        if (deed == "it.posta.app.IMPOSTAZIONI") startActivity(Intent(this, SettingsScreen::class.java))
        if (store?.scheme == "it.posta.app") { FromTheBrowser.comeBack(this, store, ::launch); return }
        if (Store.signIn(this) == null) return
        if (store != null && "mailto".equals(store.scheme, true)) startActivity(Intent(this, Compose::class.java).putExtra("mailto", store.toString()))
        else if (place != null && place != "/") go(Uri.parse("https://x$place"))
    }
    /** Gli indirizzi degli avvisi: sono quelli della pagina web (web/src/core/routing.ts). */
    internal fun go(u: Uri) {
        if (u.getQueryParameter("settings") != null) { startActivity(Intent(this, SettingsScreen::class.java)); return }
        val p = u.pathSegments
        if (p.firstOrNull() == "calendar" || p.firstOrNull() == "calendario") { pageOf(1); return }
        val o = Regex("([A-Za-z0-9_-]{1,64})\\.(\\d{1,20})\\.(\\d{1,10})").matchEntire(u.getQueryParameter("open") ?: "")?.groupValues ?: return
        val singleOne = Where.SINGLE.values.find { p.size == 1 && it.second == p[0] }?.first
        // Among the starred ones the address also says the message's own folder.
        val folder = if (p.size >= 3 && p[0] == "mail") p.drop(2).joinToString("/") else if (singleOne == null) "INBOX" else u.getQueryParameter("in") ?: Mail.mailboxes.find { it.id == o[1] }?.folders?.find { it.usage == singleOne }?.route ?: return
        Mail.opened = null
        startActivity(Intent(this, Reading::class.java).putExtra("rif", MailRef(o[1], folder, o[3].toLong(), o[2]).json().toString()))
    }

    /** That very message in Sent. Its subject is only searched for with an older server, or when the mailbox doesn't find it. */
    internal fun showSent(m: JSONObject) {
        val c = m.optString("accountId")
        perform({ Net.route(Api.obj(this, "GET", "/api/tracked/open?accountId=" + Api.q(c) + "&messageId=" + Api.q(m.optString("messageId"))).optString("url"))!! },
            { passes(Where(c, Mail.mailboxes.find { it.id == c }?.folders?.find { it.usage == "sent" }?.route ?: "Sent", m.optString("subject"))) }) { go(Uri.parse("https://x$it")) }
    }
    private fun launch() {
        listing = null; calendar = null; chosenOnes.clear(); closeSheets(); viaStill()
        if (Store.signIn(this) == null) { below = null; pageOf = 0; SignIn(this, ::launch); return }
        construct(); redraw()
        if (Mail.io == null) inizia() else { readFrom(false); if (Mail.mailboxes.isEmpty()) folders() }
        if (Build.VERSION.SDK_INT >= 33 && Store.notices(this) && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
    }
    /** Without the server there are no mailboxes and no settings: a page of its own says so, and starts over once it answers. */
    private var still: View? = null
    private val retryLater = Runnable { if (still != null) { if (front) retryServer() else waitForServer() } }
    private fun waitForServer() { THREAD.removeCallbacks(retryLater); THREAD.postDelayed(retryLater, 5_000) }
    private fun retryServer() {
        THREAD.removeCallbacks(retryLater)
        perform({ Api.obj(this, "GET", "/api/me") }, { e -> if (Api.unreachable(e)) waitForServer() else { viaStill(); slip(e) } }) { viaStill(); launch() }
    }
    private fun viaStill() { THREAD.removeCallbacks(retryLater); still?.let { (it.parent as? ViewGroup)?.removeView(it) }; still = null }
    private fun withoutServer() {
        if (still != null) return
        val f = v.stack(28, v.figure(R.drawable.i_refresh, v.col.muted, 44), v.caption(tr("Il server non risponde"), 21, true).apply { gravity = Gravity.CENTER; layoutParams = spot(above = v.dp(16)) },
            v.caption(tr("Forse si sta riavviando, oppure manca la rete o la VPN. Riprovo da sola ogni pochi secondi."), 15.5, hue = v.col.text2).apply { gravity = Gravity.CENTER; layoutParams = spot(above = v.dp(8), below = v.dp(20)) },
            v.button(tr("Riprova")) { retryServer() }).apply { gravity = Gravity.CENTER; setBackgroundColor(v.col.bottomOf); isClickable = true }
        still = f; inner.addView(f, FrameLayout.LayoutParams(FULL, FULL)); waitForServer()
    }
    private fun inizia() {
        readFrom(true)
        perform({ Api.obj(this, "GET", "/api/me") }, { e -> if (Mail.io == null && Api.unreachable(e)) withoutServer() else slip(e) }) { io ->
            Mail.io = io
            val change = follow(this)
            if (change) { recreate(); return@perform }
            redraw(); drawFolders(); askContent(); askBattery()
            Notices.wake(this)
        }
        folders()
        perform({ Api.listing(this, "/api/autosaves") }, {}) { l -> l.firstOrNull()?.let { a -> notice(tr("Hai un messaggio lasciato a metà"), tr("Riprendi")) { s -> s.startActivity(Intent(s, Compose::class.java).putExtra("ripresa", a.getString("id"))) } } }
    }
    /** Le caselle con le loro cartelle, i numeri da leggere e la posta in uscita. */
    internal fun folders() {
        perform({ Api.listing(this, "/api/accounts").map(::Mailbox) }, {}) { l ->
            Mail.mailboxes = l.onEach { c -> Mail.mailboxes.find { it.id == c.id }?.let { c.folders = it.folders; c.mistake = it.mistake } }
            drawFolders(); redraw()
            perform({ Api.listing(this, "/api/folders").associateBy { it.getString("accountId") } }, {}) { f ->
                for (c in Mail.mailboxes) f[c.id]?.let { x -> c.folders = x.optJSONArray("folders").subjects().map(::Folder); c.mistake = x.str("error") }
                drawFolders(); redraw()
            }
        }
        perform({ Api.listing(this, "/api/outbox") }, {}) { Mail.outbox = it; drawFolders() }
        perform({ Api.obj(this, "GET", "/api/topics", timeSpan = 60_000) }, { e -> if ((e as? Api.Failure)?.status == 404 && Mail.topics.isNotEmpty()) { Mail.topics = emptyList(); drawFolders(); redraw() } }) { j -> val p = j.optBoolean("preparing"); val l = Topic.renew(Mail.topics, Topic.everyone(j), p); val newer = l != Mail.topics || p != Mail.prepare; Mail.topics = l; Mail.prepare = p; if (newer) { drawFolders(); redraw() }
            // Still reading: the numbers come a little later.
            if (j.optBoolean("preparing")) { THREAD.removeCallbacks(refresh); THREAD.postDelayed(refresh, 15_000) } }
        perform({ Api.obj(this, "GET", "/api/starred/unread", timeSpan = 60_000).optInt("unread") }, { e -> if ((e as? Api.Failure)?.status == 404) { Mail.recent = false; Mail.stars = 0; drawFolders(); redraw() } }) { n -> val newer = n != Mail.stars || !Mail.recent; Mail.stars = n; Mail.recent = true; if (newer) { drawFolders(); redraw() } }
    }
    private val refresh = Runnable { if (listing != null && !isDestroyed) folders() }

    // ---- struttura -----------------------------------------------------------------------------------

    private fun construct() {
        mailPage = mailPageView()
        lookup = Lookup(this) { q -> passes(Mail.place.copy(search = q)) }
        subfolders = v.stack(0)
        val scrolls = ScrollView(this).apply { sideBar(v); addView(subfolders) }
        menuFooter = v.row().apply { minimumHeight = v.dp(56); setPadding(0, 0, v.dp(8), 0) }
        panel = v.stack(0, scrolls.apply { layoutParams = spot(FULL, 0, 1f) }, v.line(), menuFooter).apply { setBackgroundColor(v.col.menu); isClickable = true; elevation = v.dp(12).toFloat() }
        menu = FrameLayout(this).apply { setBackgroundColor(0x6B0A0C14); isClickable = true; visibility = View.GONE; setOnClickListener { closeMenu() }; addView(panel, FrameLayout.LayoutParams(minOf(v.dp(330), resources.displayMetrics.widthPixels - v.dp(52)), FULL)) }
        writeOut = v.glyph(R.drawable.i_write, tr("Scrivi"), Color.WHITE, measured = 62, inner = 24) { if (pageOf == 1) calendar?.newer() else startActivity(Intent(this, Compose::class.java)) }.apply { background = v.tap(v.rounded(v.col.full, 20), 20); elevation = v.dp(8).toFloat() }
        pages = FrameLayout(this)
        drawer = Drawer(this, menu, panel, ::prepareMenu, ::menuSettle)
        val everything = drawer.apply {
            addView(pages, FrameLayout.LayoutParams(FULL, FULL))
            addView(writeOut, FrameLayout.LayoutParams(v.dp(62), v.dp(62), Gravity.BOTTOM or Gravity.END).apply { rightMargin = v.dp(14) })
            addView(lookup.viewOf.apply { elevation = v.dp(10).toFloat() }, FrameLayout.LayoutParams(FULL, FULL))
            addView(menu.apply { elevation = v.dp(12).toFloat() }, FrameLayout.LayoutParams(FULL, FULL))
        }
        below = { b ->
            (writeOut.layoutParams as FrameLayout.LayoutParams).let { it.bottomMargin = b + v.dp(14); writeOut.layoutParams = it }
            (chosen.layoutParams as FrameLayout.LayoutParams).let { it.bottomMargin = b + v.dp(14); chosen.layoutParams = it }
            val footer = b + v.dp(96); listing?.setPadding(0, 0, 0, footer); lookup.viewOf.setPadding(0, 0, 0, b); panel.setPadding(0, 0, 0, b); calendar?.footer(footer)
        }
        reveal(everything)
        drawFolders(); pageOf(pageOf)
    }
    private fun pageOf(n: Int) {
        if (listing == null) return
        hideKeyboard(); pageOf = n
        if (n == 1 && calendar == null) calendar = Calendar(this).also { it.footer(listing!!.paddingBottom) }
        val x = if (n == 1) calendar!!.viewOf else mailPage
        if (pages.getChildAt(0) !== x) { pages.removeAllViews(); pages.addView(x, FrameLayout.LayoutParams(FULL, FULL)); x.alpha = 0f; x.animate().alpha(1f).setDuration(Motion.DROPDOWN) }
        writeOut.setImageResource(if (n == 1) R.drawable.i_plus else R.drawable.i_write); (if (n == 1) tr("Nuovo evento") else tr("Scrivi")).let { writeOut.contentDescription = it; writeOut.tooltipText = it }
        writeOut.visibility = if (n == 0 && chosenOnes.isNotEmpty()) View.GONE else View.VISIBLE
        if (n == 1) calendar!!.readFrom()
    }

    // ---- elenco --------------------------------------------------------------------------------------

    private fun mailPageView(): FrameLayout {
        heading = v.caption("", 22, rows = 1).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0); letterSpacing = -.01f; layoutParams = spot(CORRECT, bulk = 0f) }
        viewOf = v.caption("", 13, hue = v.col.accent, rows = 1).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0) }
        // What was searched, over its results: tapped, it opens the search page again.
        search = v.caption("", 16, rows = 1).apply { background = v.tap(v.rounded(v.col.veil, 99), 99); gravity = Gravity.CENTER_VERTICAL; minHeight = v.dp(46); setPadding(v.dp(16), 0, v.dp(16), 0); setCompoundDrawablesRelative(getDrawable(R.drawable.i_search)!!.mutate().apply { setTint(v.col.muted); setBounds(0, 0, v.dp(18), v.dp(18)) }, null, null, null); compoundDrawablePadding = v.dp(11); accessibilityDelegate = Ui.PUSH; setOnClickListener { lookup.openUp(Mail.place.search) } }
        notices = v.stack(0).apply { setPadding(v.dp(12), 0, v.dp(12), 0) }
        account = v.caption("", 16, hue = v.col.text2, rows = 1).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0) }
        unreadOnly = v.caption("", 13.5, hue = v.col.muted, rows = 1)
        everyone = v.glyph(R.drawable.i_all_read, tr("Segna tutto come letto"), v.col.muted, measured = 46, inner = 21) { everythingRead(Mail.place) }
        val topOf = v.stack(0, v.row(v.row(v.figure(R.drawable.i_user, v.col.muted, 20), account.apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(22) } }, unreadOnly).apply { minimumHeight = v.dp(54); setPadding(v.dp(21), 0, v.dp(8), 0); background = v.tap(null, 0); accessibilityDelegate = Ui.PUSH; setOnClickListener { openMenu() }; layoutParams = spot(0, bulk = 1f) }, everyone).apply { setPadding(0, 0, v.dp(6), 0) }, notices)
        // Older mail on its way: among the rows, with nothing behind it.
        others = v.waitFor().apply { visibility = View.GONE; contentDescription = tr("Carico…") }
        val l = Scrollable(this).apply {
            divider = null; setBackgroundColor(Color.TRANSPARENT); selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT); sideBar(v); clipToPadding = false; itemsCanFocus = true
            addHeaderView(topOf, null, false); addFooterView(FrameLayout(this@MainActivity).apply { addView(others, FrameLayout.LayoutParams(v.dp(26), v.dp(26), Gravity.CENTER).apply { setMargins(0, v.dp(18), 0, v.dp(18)) }) }, null, false); adapter = Rows()
            setOnItemClickListener { _, _, n, _ -> rowA(n)?.let { if (chosenOnes.isNotEmpty()) chooseRow(it) else readRow(it) } }
            setOnItemLongClickListener { _, _, n, _ -> rowA(n)?.let { r -> Actions.menu(this@MainActivity, r, { chooseRow(r) }) { redraw() } }; true }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(x: AbsListView?, s: Int) {}
                override fun onScroll(x: AbsListView?, firstOne: Int, seenOnes: Int, everyone: Int) {
                    if (choices.isNotEmpty() && firstOne + seenOnes > everyone - 12) again()
                }
            })
            gesture = { rightSide, n -> if (chosenOnes.isNotEmpty()) null else rowA(n)?.let { gestureLook(gestureDeed(rightSide), it) } }
            done = { rightSide, n -> rowA(n)?.let { act(gestureDeed(rightSide), it) } ?: false }
            pull = { q -> if (!renew) { if (q > 0) { turn.animate().cancel(); turn.visibility = View.VISIBLE; turn.translationY = Motion.spinner(q, spinnerTall) } else showRound(false) } }
            pulled = { readFrom(false, fresh = true); folders() }
        }
        listing = l
        val label = v.stack(0, v.row(heading, v.figure(R.drawable.i_down, v.col.caption, 18).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(4) }), viewOf).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(v.dp(8), v.dp(4), v.dp(8), v.dp(4)); background = v.tap(null, 14); accessibilityDelegate = Ui.PUSH; tooltipText = tr("Come vedere l'elenco"); setOnClickListener { views() }; layoutParams = spot(0, FULL, 1f) }
        howManyStars = v.caption("", 10.5, true, Color.WHITE).apply { gravity = Gravity.CENTER; minWidth = v.dp(18); minHeight = v.dp(17); setPadding(v.dp(4), 0, v.dp(4), 0); background = v.rounded(v.col.full, 99); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        stars = FrameLayout(this).apply { visibility = View.GONE; addView(v.glyph(R.drawable.i_star_full, "", v.col.accent, measured = 46, inner = 22) { passes(Where(folder = Where.STARS)) }, FrameLayout.LayoutParams(v.dp(46), v.dp(46))); addView(howManyStars, FrameLayout.LayoutParams(CORRECT, CORRECT, Gravity.TOP or Gravity.END).apply { topMargin = v.dp(2) }) }
        slow = v.glyph(R.drawable.i_search, tr("Cerca"), measured = 42, inner = 24) { openSearch() }
        val calendar = v.glyph(R.drawable.i_calendar, tr("Calendario"), measured = 42, inner = 24) { pageOf(1) }
        allThe = v.glyph(R.drawable.i_all, tr("Tutte le caselle"), v.col.accent, v.col.active, measured = 42, inner = 22) { passes(Where()) }
        header = v.row(v.glyph(R.drawable.i_menu, tr("Cartelle"), measured = 46, inner = 25) { openMenu() }, label, stars, slow, allThe, calendar).apply { setPadding(v.dp(8), 0, v.dp(8), 0) }
        searchPlace = FrameLayout(this).apply { visibility = View.GONE; setPadding(v.dp(14), v.dp(2), v.dp(14), v.dp(8)); addView(search, FrameLayout.LayoutParams(FULL, CORRECT)) }
        chosen = v.row().apply { background = v.rounded(v.col.surface, 99, v.col.border); elevation = v.dp(10).toFloat(); isClickable = true; setPadding(v.dp(18), 0, v.dp(6), 0); visibility = View.GONE }
        placeholderText = v.caption("", 15.5, hue = v.col.muted).apply { gravity = Gravity.CENTER; layoutParams = spot(above = v.dp(10)) }
        placeholder = v.stack(0, v.figure(R.drawable.i_mark_read, v.col.veiled(v.col.muted, .55f), 34), placeholderText).apply { gravity = Gravity.CENTER; setPadding(v.dp(32), v.dp(100), v.dp(32), 0) }
        // A full circle in the opposite tone of the theme, or it gets lost over the rows.
        val (bottomOf, tick) = if (v.col.dark) Color.WHITE to 0xFF17181C.toInt() else 0xFF17181C.toInt() to Color.WHITE
        turn = v.waitFor().apply { background = v.rounded(bottomOf, 99); elevation = v.dp(4).toFloat(); v.dp(7).let { setPadding(it, it, it, it) }; indeterminateTintList = android.content.res.ColorStateList.valueOf(tick); visibility = View.GONE; translationY = Motion.spinner(0f, spinnerTall) }
        val below = FrameLayout(this).apply {
            addView(l, FrameLayout.LayoutParams(FULL, FULL)); addView(placeholder, FrameLayout.LayoutParams(FULL, FULL))
            addView(turn, FrameLayout.LayoutParams(v.dp(42), v.dp(42), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = v.dp(10) })
        }
        return FrameLayout(this).apply {
            setBackgroundColor(v.col.surface)
            addView(v.stack(0, header.apply { layoutParams = spot(FULL, v.dp(64)) }, searchPlace, below.apply { layoutParams = spot(FULL, 0, 1f) }), FrameLayout.LayoutParams(FULL, FULL))
            addView(chosen, FrameLayout.LayoutParams(FULL, v.dp(62), Gravity.BOTTOM).apply { v.dp(14).let { setMargins(it, 0, it, it) } })
        }
    }
    private val spinnerTall get() = v.dp(60)
    private val lateTurn = Runnable { if (renew) showRound(true) }
    /** The wheel comes down from under the header, and goes back up there when done. */
    private fun showRound(yes: Boolean) {
        THREAD.removeCallbacks(lateTurn)
        if (yes) { turn.visibility = View.VISIBLE; turn.animate().translationY(0f).setDuration(Motion.DROPDOWN).setInterpolator(Motion.CURVE).withEndAction(null) }
        else if (turn.visibility == View.VISIBLE) turn.animate().translationY(Motion.spinner(0f, spinnerTall)).setDuration(Motion.DROPDOWN).setInterpolator(Motion.CURVE).withEndAction { turn.visibility = View.GONE }
    }
    /** How to see this list: plain, split in groups, only what is still to read. */
    private fun views() {
        val d = Mail.place; val smart = Mail.prefs.optBoolean("smartInbox")
        fun all(then: () -> Unit) = { if (d.notRead) passes(d.copy(notRead = false)); then() }
        fun smart(yes: Boolean) { if (smart != yes) Preferences.change(this, "smartInbox", yes) { redraw() } }
        // Smart mail splits people, notifications and newsletters: only the inbox has them mixed.
        val toRead = listOf(Entry(tr("Da leggere"), R.drawable.i_read, d.notRead) { passes(d.copy(notRead = !d.notRead)) }, Entry(tr("Aggiorna"), R.drawable.i_refresh) { readFrom(false, fresh = true); folders() })
        if (d.usage != "inbox") { choose(null, listOf(Entry(tr("Tutti i messaggi"), R.drawable.i_unread, !d.notRead, perform = all {})) + toRead); return }
        choose(null, listOf(Entry(tr("Elenco semplice"), R.drawable.i_unread, !d.notRead && !smart, perform = all { smart(false) }), Entry(tr("Posta smart"), R.drawable.i_people, !d.notRead && smart, perform = all { smart(true) })) + toRead)
    }
    private fun openSearch() { if (Mail.place.search.isNotEmpty()) passes(Mail.place.copy(search = "")) else lookup.openUp("") }
    private fun showSearch() { val yes = Mail.place.search.isNotEmpty(); search.text = Mail.place.search; searchPlace.visibility = if (yes) View.VISIBLE else View.GONE; slow.setImageResource(if (yes) R.drawable.i_close else R.drawable.i_search); slow.isSelected = yes; (if (yes) tr("Chiudi") else tr("Cerca")).let { slow.contentDescription = it; slow.tooltipText = it } }
    private fun rowA(n: Int) = choices.getOrNull(n - 1)?.whatIs as? Row
    private fun chooseRow(r: Row) { if (!chosenOnes.remove(r.head.mailRef)) chosenOnes += r.head.mailRef; redraw() }
    private fun drawChosen(rows: List<Row>) {
        chosenOnes.retainAll(rows.mapTo(HashSet()) { it.head.mailRef })
        chosen.visibility = if (chosenOnes.isEmpty()) View.GONE else View.VISIBLE; writeOut.visibility = if (chosenOnes.isEmpty() || pageOf != 0) View.VISIBLE else View.GONE
        if (chosenOnes.isEmpty()) return
        val l = rows.filter { it.head.mailRef in chosenOnes }; val unreadOnly = l.any { !it.isRead }; val without = l.any { !it.star }
        fun via(f: () -> Unit) = { f(); chosenOnes.clear(); redraw() }
        chosen.removeAllViews()
        chosen.addView(v.caption(l.size.toString(), 16, true, rows = 1).apply { contentDescription = if (l.size == 1) tr("{0} scelto", 1) else tr("{0} scelti", l.size) }, spot(CORRECT).apply { marginEnd = v.dp(6) })
        fun una(i: Int, n: String, f: () -> Unit) = chosen.addView(v.glyph(i, n, measured = 40, inner = 19, perform = f).apply { layoutParams = LinearLayout.LayoutParams(0, v.dp(46), 1f); scaleType = ImageView.ScaleType.CENTER_INSIDE })
        una(if (unreadOnly) R.drawable.i_read else R.drawable.i_unread, if (unreadOnly) tr("Segna letti") else tr("Segna da leggere"), via { Actions.readOnes(this, l, unreadOnly) })
        una(if (without) R.drawable.i_star else R.drawable.i_star_full, if (without) tr("Contrassegna") else tr("Togli il contrassegno"), via { Actions.stars(this, l, without) })
        una(R.drawable.i_archive, tr("Archivia"), via { Actions.archive(this, l) })
        una(R.drawable.i_alarm, tr("Posticipa")) { Actions.moment(this, tr("Posticipa")) { via { Actions.snooze(this, l, it) }() } }
        if (l.all { it.head.mailRef.mailbox == l[0].head.mailRef.mailbox }) una(R.drawable.i_move, tr("Sposta in…")) { Actions.chooseFolder(this, l, via { }) }
        val spam = l.all { Mail.usage(it.head.mailRef.mailbox, it.head.mailRef.folder) == "junk" }
        una(if (spam) R.drawable.i_inbox else R.drawable.i_spam, if (spam) tr("Non è spam") else tr("È spam"), via { if (!Actions.spam(this, l, !spam)) notice(tr("Questa casella non ha una cartella Spam.")) })
        una(R.drawable.i_delete, tr("Elimina"), via { Actions.discard(this, l) })
        una(R.drawable.i_close, tr("Annulla la scelta"), via { })
    }
    /** Asked twice, wherever it was touched: it can change tens of thousands of messages. */
    private fun everythingRead(d: Where) = ask(tr("Segnare tutto come letto?"), if (d.together) togetherName(d) else Mail.mailboxes.find { it.id == d.mailbox }?.label ?: tr("Tutte le caselle"), tr("Segna letti")) {
        ask(tr("Confermi di nuovo?"), tr("Vale anche per le mail che non vedi nell'elenco. Se sono migliaia può volerci qualche minuto, e allora non si può annullare."), tr("Sì, segna tutto"), true) { markEverything(d) }
    }
    /** With thousands of messages the server goes on by itself: the page gets an event at the end, here we look at the numbers. */
    private fun waitForRead(d: Where, before: Int, stillOnes: Int = 0) { THREAD.postDelayed({
        if (isDestroyed || listing == null || stillOnes > 11) return@postDelayed
        perform({ if (d.folder == Where.STARS) Mail.stars = Api.obj(this, "GET", "/api/starred/unread", timeSpan = 60_000).optInt("unread"); Api.listing(this, "/api/folders").associateBy { it.getString("accountId") } }, { waitForRead(d, before, stillOnes + 1) }) { f ->
            for (c in Mail.mailboxes) f[c.id]?.let { x -> if (x.str("error") == null) c.folders = x.optJSONArray("folders").subjects().map(::Folder) }
            val n = Mail.unreadOnly(d); drawFolders(); redraw()
            if (n == 0) { notice(tr("Fatto: hai letto tutto")); newMail() } else waitForRead(d, n, if (n < before) 0 else stillOnes + 1)
        }
    }, 10_000) }
    private fun markEverything(d: Where) { notice(tr("Segno tutto come letto: ti avviso quando ho finito")); perform({ Api.obj(this, "POST", "/api/folders/read", JSONObject().put("accountId", d.mailbox ?: JSONObject.NULL).put("folder", d.folder), 60_000) }) { j ->
        if (j.optBoolean("pending")) { waitForRead(d, Mail.unreadOnly(d)); return@perform }
        val doneAll = j.optJSONArray("marked").subjects().flatMap { m -> val u = m.getJSONArray("uids"); (0 until u.length()).map { MailRef(m.getString("accountId"), m.getString("folder"), u.getLong(it), m.getString("uidValidity")).json() } }
        val mistake = j.optJSONArray("errors").subjects().firstOrNull()
        if (mistake != null) notice(mistake.optString("error"))
        else if (doneAll.isEmpty()) notice(tr("Non c'era niente da leggere"))
        else notice(if (doneAll.size == 1) tr("Un messaggio segnato letto") else tr("{0} messaggi segnati letti", doneAll.size), tr("Annulla")) { s ->
            s.perform({ doneAll.chunked(1000).forEach { Api.text(s, "POST", "/api/messages/actions", JSONObject().put("messages", org.json.JSONArray(it)).put("action", JSONObject().put("type", "seen").put("value", false)), 60_000) } }) { news() } }
        newMail()
    } }

    /** Once per phone: notifications start out without saying who wrote, and few would look for where to change it. */
    private fun askContent() {
        val d = Store.of(this)
        if (Mail.prefs.optString("notificationContent") != "minimal" || !Store.notices(this) || d.getBoolean("contenutoChiesto", false)) return
        d.edit().putBoolean("contenutoChiesto", true).apply()
        fun una(k: String, label: String, glyph: Int) = Entry(label, glyph, k == "minimal") { if (k != "minimal") Preferences.change(this, "notificationContent", k) { notice(tr("Fatto. Si cambia nelle impostazioni.")) } }
        choose(tr("Cosa mostrano gli avvisi"), listOf(una("preview", tr("Mittente, oggetto e inizio del messaggio"), R.drawable.i_read), una("full", tr("Mittente e oggetto"), R.drawable.i_people), una("minimal", tr("Con privacy: solo “Nuovo messaggio” e la casella"), R.drawable.i_bell)))
    }

    /** Once per phone. Without it Android cuts the network of a resting phone, and mail is announced only when the app opens. */
    private fun askBattery() {
        val d = Store.of(this)
        if (sheetIsOpen || !Store.notices(this) || d.getBoolean("batteriaChiesta", false) || Notices.freeUp(this)) return
        d.edit().putBoolean("batteriaChiesta", true).apply()
        ask(tr("Ricevere le mail anche ad app chiusa?"), tr("Per risparmiare batteria Android ferma il collegamento quando il telefono riposa, e gli avvisi arrivano solo riaprendo Posta. Se raggiungi il server con una VPN, togli il risparmio batteria anche alla sua app."), tr("Lascia attiva")) { Notices.askBattery(this) }
    }

    // ---- cartelle ------------------------------------------------------------------------------------

    private fun drawFolders() {
        // Closed, nobody sees it: it's filled when it opens. While it moves, drawing it again would make it stutter.
        if (listing == null || menu.visibility != View.VISIBLE) return
        if (inMotion) { foldersAfter = true; return }
        val from = Mail.mailboxes.sumOf { it.unreadOnly }
        subfolders.removeAllViews()
        subfolders.addView(v.row(ImageView(this).apply { setImageResource(R.mipmap.icon); clipToOutline = true; outlineProvider = object : ViewOutlineProvider() { override fun getOutline(x: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, x.width, x.height, v.dp(8).toFloat()) }; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; layoutParams = spot(v.dp(30), v.dp(30)) }, v.caption("Posta", 21, true).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) } },
            v.glyph(R.drawable.i_palette, tr("Cambia colore"), if (tintsOpened) v.col.accent else v.col.text2, if (tintsOpened) v.col.active else 0) { tintsOpened = !tintsOpened; drawFolders() }).apply { setPadding(v.dp(18), v.dp(10), v.dp(10), v.dp(8)) })
        if (tintsOpened && Mail.io != null) subfolders.addView(v.dots(Colors.TINTS.map { it.key to it.value.first.toInt() }, Mail.prefs.optString("accent").ifEmpty { "blue" }) { k -> Preferences.change(this, "accent", k) { if (follow(this)) recreate() } }, spot(side = v.dp(14), below = v.dp(8)))
        val d = Mail.place; val many = Mail.mailboxes.size > 1; val mail = pageOf == 0
        // The common entries and each mailbox have a box of their own; a mailbox's has a hint of its colour.
        var boxOf = subfolders
        fun newer(bottomOf: Int, edge: Int = 0) { boxOf = v.stack(0).apply { background = v.rounded(bottomOf, 24, edge); setPadding(0, v.dp(4), 0, v.dp(4)) }; subfolders.addView(boxOf, spot(side = v.dp(10), below = v.dp(10))) }
        fun entry(glyph: Int, label: String, n: Int, chosen: Boolean, indent: Int = 0, redOne: Boolean = false, evident: Boolean = false, longOne: (() -> Unit)? = null, perform: () -> Unit) {
            val shade = if (chosen) v.col.accent else if (redOne) v.col.danger else v.col.caption
            boxOf.addView(v.row(v.figure(glyph, if (chosen || redOne) shade else v.col.text2, 20), v.caption(label, 15.5, chosen || n > 0, shade, 1).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(16) } }, v.caption(if (n > 0) n.toString() else "", if (evident) 12 else 13.5, true, if (evident) Color.WHITE else if (chosen) v.col.accent else v.col.text2).apply { if (evident && n > 0) { gravity = Gravity.CENTER; background = v.rounded(v.col.full, 99); minWidth = v.dp(22); minHeight = v.dp(20); setPadding(v.dp(6), 0, v.dp(6), 0) } }).apply {
                setPadding(v.dp(12 + indent), 0, v.dp(16), 0); minimumHeight = v.dp(48); background = v.tap(if (chosen) v.rounded(v.col.active, 99) else null, 99); isSelected = chosen; accessibilityDelegate = Ui.PUSH
                setOnClickListener { perform() }; if (longOne != null) setOnLongClickListener { longOne(); true }
            }, spot(side = v.dp(4)))
        }
        fun lette(x: Where): () -> Unit = { choose(null, listOf(Entry(tr("Segna tutto come letto"), R.drawable.i_all_read) { everythingRead(x) })) }
        fun singleOne(glyph: Int, which: String, n: Int = 0, evident: Boolean = false) = entry(glyph, singleName(which), n, mail && d.mailbox == null && d.folder == which, evident = evident, longOne = if (which == Where.STARS || which == Where.SPAM) lette(Where(folder = which)) else null) { passes(Where(folder = which)) }
        fun shared() {
        newer(v.col.boxOf)
        if (many) entry(R.drawable.i_all, tr("Tutte le caselle"), from, mail && d.singleInbox, longOne = lette(Where())) { passes(Where()) }
        // With a single mailbox only the starred ones say something its own folders don't.
        if (Mail.recent && Mail.mailboxes.isNotEmpty()) singleOne(if (Mail.stars > 0) R.drawable.i_star_full else R.drawable.i_star, Where.STARS, Mail.stars, true)
        if (many) singleOne(R.drawable.i_send, Where.SENT)
        if (many && Mail.sa225) singleOne(R.drawable.i_drafts, Where.DRAFTS)
        if (many && Mail.recent) { singleOne(R.drawable.i_spam, Where.SPAM, Mail.mailboxes.sumOf { it.unreadOnly("junk") }); singleOne(R.drawable.i_delete, Where.TRASH) }
        entry(R.drawable.i_calendar, tr("Calendario"), 0, pageOf == 1) { pageOf(1); thenClose() }
        if (Mail.mailboxes.isNotEmpty()) entry(R.drawable.i_subscriptions, tr("Iscrizioni"), 0, false) { closeMenu { Subscriptions(this) { c, who -> passes(Where(c, search = who)) } } }
        if (Mail.recent && Mail.mailboxes.isNotEmpty()) entry(R.drawable.i_pixel, tr("Pixel di lettura"), 0, false) { closeMenu { Openings(this, ::showSent) } }
        if (Mail.outbox.isNotEmpty()) entry(R.drawable.i_clock, tr("Posta in uscita"), Mail.outbox.size, false, redOne = Mail.outbox.any { it.optString("state") == "failed" }) { closeMenu { Outbox(this) { drawFolders(); readFrom(false) } } }
        }
        /** The categories, in a box that opens and closes like a mailbox. */
        fun topicList() {
            val themes = Topic.visibleOnes(Mail.topics); if (themes.isEmpty() && !(Mail.prepare && Mail.topics.isNotEmpty())) return
            val opened = opening[Where.TOPIC] ?: true
            newer(v.col.boxOf)
            boxOf.addView(v.row(v.figure(R.drawable.i_categories, v.col.text2, 19), v.caption(tr("Categorie"), 15, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(16) } },
                v.glyph(R.drawable.i_write, tr("Aggiungi o cambia le categorie"), inner = 18) { closeMenu { startActivity(Intent(this, SettingsScreen::class.java).putExtra("scheda", SettingsScreen.FILTERS).putExtra("categorie", true)) } }, v.figure(R.drawable.i_right, v.col.muted, 18).apply { rotation = if (opened) 90f else 0f }).apply {
                setPadding(v.dp(12), 0, v.dp(16), 0); minimumHeight = v.dp(56); background = v.tap(null, 99); accessibilityDelegate = Ui.PUSH; setOnClickListener { opening[Where.TOPIC] = !opened; drawFolders() } }, spot(side = v.dp(4)))
            if (opened && themes.isEmpty()) boxOf.addView(v.caption(tr("Le sto preparando…"), 14, hue = v.col.muted).apply { setPadding(v.dp(22), 0, v.dp(22), v.dp(12)) })
            if (opened) for (a in themes) Where(folder = Where.TOPIC + a.id).let { x -> entry(a.glyph, a.label, a.new, mail && d == x.copy(search = d.search, notRead = d.notRead), longOne = lette(x)) { passes(x) } }
        }
        val below = Store.menuBelow(this)
        if (!below) { shared(); topicList() }
        for (c in Mail.mailboxes) {
            // Con più caselle si vedono prima tutte: le cartelle solo di quella aperta, o di quelle aperte a mano.
            val opened = opening[c.id] ?: (!many || d.mailbox == c.id)
            newer(v.col.boxOf(c.hue), v.col.edge(c.hue))
            val inner = v.stack(0)
            fun fill() {
                val before = boxOf; boxOf = inner; inner.removeAllViews()
                c.mistake?.let { e -> inner.addView(v.caption(e, 14, hue = v.col.danger).apply { setPadding(v.dp(22), 0, v.dp(22), v.dp(10)) }) }
                if (c.folders == null) { if (c.mistake == null) inner.addView(v.spin()) }
                else for (f in c.inOrder()) if (f.openable) entry(Actions.glyph(f.usage), folderName(f), if (f.usage in listOf("sent", "drafts", "trash", "snoozed")) 0 else f.notRead, mail && (d.mailbox == c.id || d.mailbox == null && !many) && d.folder == f.route, if (f.usage == null) f.inner * 16 else 0, longOne = lette(Where(c.id, f.route))) { passes(Where(c.id, f.route)) }
                boxOf = before
            }
            val howMany = v.caption("", 13.5, true, v.col.text2)
            val arrow = v.figure(R.drawable.i_right, v.col.muted, 18).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(8) }
            // Small to look at, as on the site, and wide to touch: the number and the arrow are one button as tall as the row, seen only while pressed.
            // A finger aiming at the arrow must not open the mailbox.
            val dropdown = v.row(howMany, arrow).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END; setPadding(v.dp(16), 0, v.dp(16), 0); minimumWidth = v.dp(104); minimumHeight = v.dp(56); background = v.tap(null, 99); accessibilityDelegate = Ui.PUSH }
            fun status(yes: Boolean) { howMany.text = if (!yes && c.unreadOnly > 0) c.unreadOnly.toString() else ""; dropdown.contentDescription = if (yes) tr("Nascondi le cartelle") else tr("Mostra le cartelle") }
            dropdown.setOnClickListener {
                val yes = !(opening[c.id] ?: opened); opening[c.id] = yes; status(yes)
                // Drawn again between the finger and the click: this one is no longer on the screen, the new one has to show it.
                if (!dropdown.isAttachedToWindow) { drawFolders(); return@setOnClickListener }
                arrow.animate().rotation(if (yes) 90f else 0f).setDuration(Motion.DROPDOWN).setInterpolator(Motion.CURVE)
                if (yes) fill()
                Motion.dropdown(inner, yes)
            }
            status(opened); if (opened) { arrow.rotation = 90f; fill() }
            boxOf.addView(v.row(v.figure(Logos.mono(c), v.col.logo(c.hue), 19), v.caption(c.label.ifBlank { c.email }, 15, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(16); marginEnd = v.dp(8) } }, dropdown).apply {
                setPadding(v.dp(12), 0, 0, 0); minimumHeight = v.dp(56); background = v.tap(null, 99); accessibilityDelegate = Ui.PUSH; setOnClickListener { passes(Where(c.id)) }; setOnLongClickListener { lette(Where(c.id))(); true }
            }, spot(side = v.dp(4)))
            boxOf.addView(inner, spot())
        }
        if (below) { topicList(); shared() }
        menuFooter.removeAllViews()
        fun una(i: Int, n: String, f: () -> Unit) = menuFooter.addView(v.glyph(i, n) { closeMenu(f) })
        menuFooter.addView(v.caption(Mail.io?.optString("name") ?: "", 14, hue = v.col.text2, rows = 1), spot(0, bulk = 1f).apply { marginStart = v.dp(18) })
        if (Mail.io != null) una(R.drawable.i_mailboxes, tr("Caselle")) { Mailboxes(this) { folders(); readFrom(false) } }
        una(R.drawable.i_settings, tr("Impostazioni")) { startActivity(Intent(this, SettingsScreen::class.java)) }
        if (Mail.io != null) una(R.drawable.i_leave, tr("Esci")) { SettingsScreen.leave(this) }
    }
    /** The name of a list that takes from all mailboxes. */
    private fun togetherName(d: Where) = d.topic?.let { id -> Mail.topics.find { it.id == id }?.label ?: tr("Categoria") } ?: singleName(d.folder)
    private fun singleName(which: String) = when (which) { Where.STARS -> tr("Contrassegnate"); Where.SENT -> tr("Tutti gli inviati"); Where.SPAM -> tr("Tutto lo spam"); Where.DRAFTS -> tr("Tutte le bozze"); else -> tr("Tutto il cestino") }
    private val menuIsOpen get() = listing != null && menu.visibility == View.VISIBLE
    internal fun openMenu() { prepareMenu(); menuSettle(true) }
    /** Filled and visible, but still outside the screen. */
    private fun prepareMenu() { hideKeyboard(); panel.animate().cancel(); inMotion = false; menu.visibility = View.VISIBLE; drawFolders(); folders(); drawer.moveTo(-drawer.wide()) }
    /** The menu is sliding: drawing waits, or the slide would be lost in the work. */
    private var inMotion = false; private var listLater = false; private var foldersAfter = false
    /** What was asked for with the menu open, once it is out of the way. */
    private var menuAfter: (() -> Unit)? = null
    /** From wherever the panel is, to fully open or closed. */
    private fun menuSettle(isOpen: Boolean) {
        val meta = if (isOpen) 0f else -drawer.wide()
        panel.animate().cancel(); inMotion = true
        if (isOpen) menuAfter = null
        panel.animate().translationX(meta).setDuration(Motion.lasting((meta - panel.translationX) / drawer.wide(), isOpen)).setInterpolator(Motion.CURVE).withLayer().setUpdateListener { drawer.moveTo(panel.translationX) }.withEndAction {
            drawer.moveTo(meta); if (!isOpen) menu.visibility = View.GONE
            inMotion = false
            if (foldersAfter) { foldersAfter = false; drawFolders() }
            if (listLater) { listLater = false; redraw() }
            menuAfter.also { menuAfter = null }?.invoke()
        }
    }
    /** It slides away the way it came; `poi` when it's gone. */
    private fun closeMenu(then: (() -> Unit)? = null) { if (menuIsOpen) { menuAfter = then; menuSettle(false) } else then?.invoke() }
    /** After the page behind has been drawn, so the slide starts with the phone at rest. */
    private fun thenClose() { if (menuIsOpen) panel.postOnAnimation { panel.post { closeMenu() } } }
    private fun passes(d: Where) {
        Mail.emptyOut(d); lette = 1; uploading = false; renew = false; lookUp = false; toReload = false; chosenOnes.clear(); openedOnes.clear()
        if (pageOf != 0) pageOf(0)
        redraw(); listing?.run { setSelection(0); animate().cancel(); alpha = 0f; animate().alpha(1f).setDuration(Motion.DROPDOWN) }; readFrom(true)
        thenClose()
    }

    private fun asked(d: Where, caret: String?, quick: Boolean, fresh: Boolean, /** Something is already on screen: better all the results together than fewer than before. */ together: Boolean = false): JSONObject {
        val p = ArrayList<String>()
        if (d.mailbox != null) { p += "accountId=" + Api.q(d.mailbox); p += "folder=" + Api.q(d.folder) } else if (d.together) p += "folder=" + Api.q(d.folder)
        if (caret != null) p += "cursor=" + Api.q(caret)
        if (d.search.isNotEmpty()) p += "q=" + Api.q(d.search)
        if (d.notRead) p += "unread=1"
        if (quick) p += "quick=1"
        // Searching, the slower mailboxes don't hold up the others: they come with the next pages.
        if (d.search.isNotEmpty() && !together) p += "fast=1"
        if (fresh) p += "fresh=1"
        return Api.obj(this, "GET", "/api/messages?" + p.joinToString("&"), timeSpan = 60_000)
    }
    private fun messages(j: JSONObject, k: String) = j.optJSONArray(k).subjects().map(::Message)
    /** La prima pagina. `svelta`: prima ciò che il server ricorda già, poi quella vera. */
    private fun readFrom(quick: Boolean, fresh: Boolean = false) {
        if (uploading) { toReload = true; if (fresh) showRound(true); return }
        val d = Mail.place; val g = Actions.turn
        uploading = true; renew = true
        // A refresh nobody asked for shows only if it takes a while.
        if (Mail.messages.isEmpty() || fresh) showRound(true) else THREAD.postDelayed(lateTurn, 700)
        fun ending() { if (d != Mail.place) return; uploading = false; renew = false; redraw(); if (toReload) { toReload = false; readFrom(false) } else showRound(false) }
        val app = applicationContext; val from = Stash.turn; val fullOne = Mail.messages.isNotEmpty()
        perform({
            // The list as it was last time, from the phone; the real one is asked for right after.
            val ready = if (quick) Stash.readFrom(app, Stash.list(d))?.put("stale", true) else null
            val j = ready ?: asked(d, null, quick, fresh, fullOne).also { if (Stash.wholeOne(it)) THREADS.execute { Stash.writeOut(app, Stash.list(d), it, from) } }
            Triple(j, messages(j, "messages"), messages(j, "related")) }, { e -> ending(); if (d == Mail.place) { if (Mail.messages.isEmpty()) { placeholderText.text = Api.explain(this, e); placeholder.visibility = View.VISIBLE } else slip(e) } }) { (j, new, rest) ->
            if (d != Mail.place) return@perform
            // Un'azione partita nel frattempo rende vecchia questa risposta.
            if (Mail.arrival && (g != Actions.turn || Actions.inRunning > 0)) { toReload = Actions.inRunning == 0; ending(); return@perform }
            Mail.arrival = true
            val there = new.mapTo(HashSet()) { it.mailRef }; val bottomOf = new.lastOrNull()?.data ?: 0
            if (lette > 1 && d.search.isEmpty() && !j.optBoolean("reset")) { Mail.messages = new + Mail.messages.filter { it.mailRef !in there && it.data < bottomOf }; Mail.rest = (rest + Mail.rest).distinctBy { it.mailRef } }
            else { Mail.messages = new; Mail.rest = rest; Mail.caret = j.str("cursor"); lette = 1 }
            j.optJSONArray("errors").subjects().firstOrNull()?.let { x -> notice(Mail.mailboxes.find { it.id == x.optString("accountId") }?.label.let { n -> if (n == null) "" else "$n: " } + x.optString("error")) }
            if (j.optBoolean("stale")) toReload = true
            lookUp = inInbox(j)
            ending()
            if (lookUp && !uploading && d == Mail.place) again()
        }
    }
    /** Searching: some mailboxes are still looking. */
    private fun inInbox(j: JSONObject) = (j.optJSONArray("pending")?.length() ?: 0) > 0 && j.str("cursor") != null
    private fun again() {
        val c = Mail.caret ?: return; val d = Mail.place; val g = Actions.turn
        if (uploading) return
        uploading = true
        perform({ val j = asked(d, c, false, false); Triple(j, messages(j, "messages"), messages(j, "related")) }, { e -> if (d == Mail.place) { uploading = false; lookUp = false; Mail.caret = null; redraw(); slip(e); thenReload() } }) { (j, new, rest) ->
            if (d != Mail.place) return@perform
            uploading = false
            if (toReload) { thenReload(); return@perform }
            if (g != Actions.turn) return@perform
            lette++
            Mail.messages = (Mail.messages + new).distinctBy { it.mailRef }.let { l -> if (d.search.isEmpty()) l else l.sortedByDescending { it.data } }; Mail.rest = (Mail.rest + rest).distinctBy { it.mailRef }; Mail.caret = j.str("cursor")
            lookUp = inInbox(j)
            redraw()
            if (lookUp && !uploading) again()
        }
    }
    /** Asked while older mail was loading. */
    private fun thenReload() { if (toReload) { toReload = false; readFrom(false, fresh = true) } }

    override fun repaint() { redraw() }
    private fun redraw() {
        val l = listing ?: return
        if (inMotion) { listLater = true; return }
        val d = Mail.place; val usage = d.usage
        val mailbox = Mail.mailboxes.find { it.id == d.mailbox }; val folder = mailbox?.folders?.find { it.route == d.folder }
        val label = if (d.together) togetherName(d) else if (d.mailbox == null) tr("Posta in arrivo") else folder?.let(::folderName) ?: if (d.folder == "INBOX") tr("Posta in arrivo") else d.folder
        heading.text = label
        // Where what is to read is counted it can also be marked all at once.
        val from = Mail.unreadOnly(d)
        account.text = mailbox?.run { this.label.ifBlank { email } } ?: Mail.mailboxes.singleOrNull()?.run { this.label.ifBlank { email } } ?: tr("Tutte le caselle")
        unreadOnly.text = if (from > 0) tr("{0} da leggere", from) else ""; everyone.visibility = if (from > 0) View.VISIBLE else View.GONE
        stars.visibility = if (Mail.stars > 0 && !(d.singleOne && usage == "flagged")) View.VISIBLE else View.GONE; howManyStars.text = if (Mail.stars > 99) "99+" else Mail.stars.toString()
        tr("Contrassegnate da leggere: {0}", Mail.stars).let { stars.getChildAt(0).contentDescription = it; stars.getChildAt(0).tooltipText = it }
        allThe.visibility = if (d.singleInbox) View.GONE else View.VISIBLE
        // One more button: the name gives up some room, so it still fits.
        heading.textSize = if (d.singleInbox) 22f else 19f; heading.maxWidth = resources.displayMetrics.widthPixels - v.dp(46 * 2 + 42 * (if (d.singleInbox) 2 else 3) + 54)
        showSearch()
        lookup.inputField.hint = if (d.mailbox == null && Mail.mailboxes.size > 1) tr("Cerca in tutte le caselle") else tr("Cerca in questa cartella")
        notices.removeAllViews()
        if (Mail.io != null && Mail.mailboxes.isEmpty() && Mail.arrival) notices.addView(v.tab(v.caption(tr("Collega la prima casella"), 18, true), v.explain(tr("Aggiungi una casella di posta per cominciare.")), v.button(tr("Aggiungi casella"), glyph = R.drawable.i_plus) { Mailboxes(this) { folders(); readFrom(false) } }.apply { layoutParams = spot(CORRECT, above = v.dp(12)) }), spot(above = v.dp(12)))
        if (d.singleOne && usage == "flagged" && Mail.recent) notices.addView(v.button(tr("Contrassegna da sola le mail con certe parole"), false, R.drawable.i_star, bare = true, tall = 40) { startActivity(Intent(this, SettingsScreen::class.java).putExtra("scheda", SettingsScreen.FILTERS).putExtra("regole", true)) }.apply { textSize = 14f; gravity = Gravity.START or Gravity.CENTER_VERTICAL; setPadding(v.dp(8), v.dp(4), v.dp(8), v.dp(4)) })
        val rows = Conversations.groupUp(Mail.messages, Mail.rest, usage != "drafts" && d.search.isEmpty())
        val smart = usage == "inbox" && d.search.isEmpty() && !d.notRead && Mail.prefs.optBoolean("smartInbox")
        viewOf.text = if (d.notRead) tr("Da leggere") else if (smart) tr("Posta smart") else if (usage != "inbox") tr("Tutti i messaggi") else tr("Elenco semplice")
        val rightNow = rows.map { it.head.mailRef }; val oldAll = lastOnes?.takeIf { it.first == d }?.second.orEmpty(); lastOnes = d to rightNow
        val newOnes = if (l.firstVisiblePosition == 0) Motion.arrivals(oldAll, rightNow) else emptySet(); val via = Motion.vanished(oldAll, rightNow)
        val before = if (newOnes.isEmpty() && via.isEmpty()) emptyMap() else spots()
        fun tab(x: List<Any>) = x.mapIndexed { i, c -> Piece(c, i == 0, i == x.size - 1) }
        choices = if (smart) {
            val g = rows.groupBy { if (it.isRead && it.head.mailRef !in Mail.keep) "seen" else it.cluster }
            listOf("person" to tr("Persone"), "notification" to tr("Notifiche"), "newsletter" to tr("Newsletter"), "seen" to tr("Già letti")).flatMap { (k, n) ->
                val r = g[k] ?: return@flatMap emptyList(); val all = k in listOf("person", "seen") || k in openedOnes || r.size <= 5
                tab(listOf<Any>(Head(k, n, r)) + (if (all) r else r.take(4)) + if (all) emptyList() else listOf(Rest(k, r.size - 4)))
            }
        } else tab(rows)
        drawChosen(rows)
        placeholder.visibility = if (choices.isEmpty() && !uploading && !lookUp && Mail.arrival && Mail.mailboxes.isNotEmpty()) View.VISIBLE else View.GONE
        others.visibility = if (Mail.caret != null && (choices.isNotEmpty() || lookUp)) View.VISIBLE else View.GONE
        if (!uploading) placeholderText.text = if (d.search.isNotEmpty()) tr("Nessun messaggio trovato.") else if (d.notRead) tr("Hai letto tutto.") else tr("Qui non c’è niente.")
        for ((k, x) in before) if (k in via) fade(l, x)
        ((l.adapter as HeaderViewListAdapter).wrappedAdapter as Rows).notifyDataSetChanged()
        if (before.isNotEmpty()) moveIt(l, newOnes, before.mapValues { it.value.top })
    }
    /** What the list showed last, to tell new mail from another list. */
    private var lastOnes: Pair<Where, List<MailRef>>? = null
    /** The rows on screen. */
    private fun spots(): Map<MailRef, View> { val l = listing ?: return emptyMap(); return (0 until l.childCount).mapNotNull { i -> rowA(l.firstVisiblePosition + i)?.let { it.head.mailRef to l.getChildAt(i) } }.toMap() }
    /** A picture of a row that is going away fades out where the row was. */
    private fun fade(l: ListView, x: View) {
        if (x.width == 0 || x.height == 0 || !android.animation.ValueAnimator.areAnimatorsEnabled()) return
        val foto = android.graphics.Bitmap.createBitmap(x.width, x.height, android.graphics.Bitmap.Config.ARGB_8888); x.draw(android.graphics.Canvas(foto))
        val f = android.graphics.drawable.BitmapDrawable(resources, foto).apply { setBounds(x.left, x.top, x.right, x.bottom) }
        l.overlay.add(f)
        android.animation.ObjectAnimator.ofInt(f, "alpha", 255, 0).apply { duration = 220; addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { l.overlay.remove(f) } }); start() }
    }
    /** New mail fades in while the others slide to their new place. */
    private fun moveIt(l: ListView, newOnes: Set<MailRef>, before: Map<MailRef, Int>) = l.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener { override fun onPreDraw(): Boolean {
        l.viewTreeObserver.removeOnPreDrawListener(this)
        for (i in 0 until l.childCount) { val x = l.getChildAt(i); val k = rowA(l.firstVisiblePosition + i)?.head?.mailRef ?: continue
            if (k in newOnes) { x.alpha = 0f; x.translationY = -v.dp(12).toFloat() } else before[k]?.let { x.translationY = (it - x.top).toFloat() } ?: continue
            x.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(Motion.CURVE) }
        return true
    } })
    private inner class Rows : BaseAdapter() {
        override fun getCount() = choices.size
        override fun getItem(n: Int) = choices[n].whatIs
        override fun getItemId(n: Int) = n.toLong()
        override fun getViewTypeCount() = 3
        override fun getItemViewType(n: Int) = when (choices[n].whatIs) { is Row -> 0; is Head -> 1; else -> 2 }
        override fun isEnabled(n: Int) = choices[n].whatIs is Row
        override fun areAllItemsEnabled() = false
        override fun getView(n: Int, x: View?, p: ViewGroup): View {
            val q = choices[n]; val s = this@MainActivity
            return when (val r = q.whatIs) {
                is Row -> ((x as? RowView) ?: RowView(s) { vr -> (0 until listing!!.childCount).firstOrNull { listing!!.getChildAt(it) === vr }?.let { rowA(listing!!.firstVisiblePosition + it) }?.let(::chooseRow) }).apply { fill(s, q, Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder) in listOf("sent", "drafts"), r.head.mailRef in chosenOnes, Mail.place.mailbox == null && Mail.mailboxes.size > 1) }
                is Head -> Card(s).apply {
                    if (n > 0) card.addView(v.line(), FrameLayout.LayoutParams(FULL, 1, Gravity.TOP)); val shade = when (r.which) { "person" -> v.col.person; "notification" -> v.col.notificationOf; "newsletter" -> v.col.newsletter; else -> v.col.muted }
                    val f = v.row(v.figure(when (r.which) { "person" -> R.drawable.i_people; "notification" -> R.drawable.i_bell; "newsletter" -> R.drawable.i_newsletter; else -> R.drawable.i_read }, shade, 16), v.caption(r.label, 16, true, shade).apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } }).apply { setPadding(v.dp(19), v.dp(6), v.dp(9), 0); minimumHeight = v.dp(50) }
                    if (r.which != "seen") { f.addView(v.caption(r.rows.size.toString(), 13, true, v.col.muted), spot(0, bulk = 1f).apply { marginStart = v.dp(8) }); f.addView(v.glyph(R.drawable.i_mark_read, tr("Segna tutti letti"), inner = 18) { Actions.readOnes(s, r.rows, true); r.rows.forEach { Mail.keep -= it.head.mailRef }; redraw() }); f.addView(v.glyph(R.drawable.i_archive, tr("Archivia tutti"), inner = 18) { Actions.archive(s, r.rows); redraw() }) }
                    card.addView(f)
                }
                else -> Card(s).apply { card.addView(v.caption(v.withIcon(tr("Mostra altri {0}", (r as Rest).howMany), R.drawable.i_down, v.col.accent, 15), 14.5, true, v.col.accent).apply { gravity = Gravity.CENTER; minHeight = v.dp(48); background = v.tap(null); accessibilityDelegate = Ui.PUSH; setOnClickListener { openedOnes += r.which; redraw() } }) }
            }
        }
    }

    private fun gestureDeed(rightSide: Boolean) = Mail.prefs.optString(if (rightSide) "swipeRight" else "swipeLeft", if (rightSide) "archive" else "delete")
    private fun gestureLook(a: String, r: Row): Pair<Int, Int>? = when (a) {
        "delete" -> 0xFFE0323C.toInt() to R.drawable.i_delete
        "archive" -> if (Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder) == "archive") null else 0xFF16A34A.toInt() to R.drawable.i_archive
        "toggleRead" -> 0xFF1A68F5.toInt() to if (r.isRead) R.drawable.i_unread else R.drawable.i_read
        "toggleFlag" -> 0xFFB87D00.toInt() to if (r.star) R.drawable.i_star else R.drawable.i_star_full
        "snooze" -> if (Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder) == "snoozed") null else 0xFF7C4BD0.toInt() to R.drawable.i_alarm
        else -> null
    }
    private fun act(a: String, r: Row): Boolean {
        val via = when (a) {
            "delete" -> { Actions.discard(this, r); Mail.messages.none { it.mailRef == r.head.mailRef } }
            "archive" -> { Actions.archive(this, r); true }
            "toggleRead" -> { Actions.read(this, r, !r.isRead); false }
            "toggleFlag" -> { Actions.star(this, r, !r.star); false }
            "snooze" -> { Actions.snooze(this, listOf(r), java.time.LocalDate.now().plusDays(1).atTime(8, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()); true }
            else -> false
        }
        if (via) redraw() else THREAD.postDelayed({ if (!isDestroyed) redraw() }, 170)
        return via
    }
    private fun readRow(r: Row) {
        if (r.head.draft || Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder) == "drafts") { startActivity(Intent(this, Compose::class.java).putExtra("bozza", r.head.mailRef.json().toString())); return }
        Mail.opened = r
        startActivity(Intent(this, Reading::class.java).putExtra("rif", r.head.mailRef.json().toString()))
    }

    override fun newMail() {
        if (listing == null) return
        if (Store.signIn(this) == null) { goneOut(); return }
        redraw(); readFrom(false); THREAD.removeCallbacks(refresh); THREAD.postDelayed(refresh, 1200)
    }
    override fun onResume() { super.onResume(); Notices.collect(this); if (Store.signIn(this) != null) Update.watch(this) { n -> runOnUiThread { propose(n) } }; if (listing != null && Mail.io != null) { if (Store.signIn(this) == null) { goneOut(); return }; if (follow(this)) { recreate(); return }; redraw(); readFrom(false); folders(); if (pageOf == 1) calendar?.readFrom() } }
    override fun onPause() { super.onPause(); if (Store.base(this) != null) Notices.wake(this) }
    /** A new version, once the app is in front, unlocked and with nothing else open. */
    private fun propose(version: String) {
        if (isFinishing || isDestroyed || !front) { Update.repeatOf(); return }
        if (sheetIsOpen || Lock.closed(this)) { THREAD.postDelayed({ propose(version) }, 3000); return }
        val f = Sheet(this, tr("Aggiornamento di Posta"))
        val t = v.caption(tr("È uscita la versione {0}. Vuoi scaricarla e installarla adesso? L'app si chiude per aggiornarsi, poi la riapri.", version), 15.5, hue = v.col.text2).apply { setLineSpacing(0f, 1.1f); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        f.bodyOf.addView(t); var yes = false
        f.closed = { if (!yes) Update.postpone(this, version) }
        f.push(v.button(tr("Non ora"), false) { f.shut() }, v.button(tr("Scarica e installa")) {
            yes = true; f.push(); t.text = tr("Scarico la versione {0}…", version); Update.search(this) { r -> runOnUiThread { t.text = r } }
        }); f.openUp()
    }
    override fun back() {
        when {
            Lock.closed(this) || listing == null -> moveTaskToBack(true)
            lookup.opened -> lookup.shut()
            chosenOnes.isNotEmpty() && pageOf == 0 -> { chosenOnes.clear(); redraw() }
            menuIsOpen -> closeMenu()
            pageOf != 0 -> pageOf(0)
            Mail.place.search.isNotEmpty() -> passes(Mail.place.copy(search = ""))
            Mail.place != Where() -> passes(Where())
            else -> moveTaskToBack(true)
        }
    }
    internal companion object {
        /** Tema, tinta e lingua scelti in Posta valgono anche qui. Vero se è cambiato qualcosa. */
        fun follow(c: android.content.Context): Boolean {
            val p = Mail.prefs; val d = Store.of(c); val before = d.getString("tema", null) to d.getString("accento", null)
            d.edit().putString("tema", p.str("theme")).putString("accento", p.str("accent")).commit()
            val languageNow = Texts.follow(c, p.str("language"))
            if (languageNow) Notices.channels(c)
            fun t(s: String?) = s ?: "system"
            return languageNow || t(before.first) != t(p.str("theme")) || (before.second ?: "blue") != (p.str("accent") ?: "blue")
        }
    }
}
