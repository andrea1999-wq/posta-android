package it.posta.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

/** The app's pages: mail, calendar and folders; the sign-in if nobody is signed in. */
class MainActivity : Screen() {
    internal var listing: Scrollable? = null
    /**
     * The header, always in sight: folder and view, starred to read, search. Under it, moving with the list, the
     * mailbox.
     */
    internal lateinit var heading: TextView
    internal lateinit var view: TextView
    internal lateinit var stars: FrameLayout
    internal lateinit var howManyStars: TextView
    internal lateinit var searchButton: ImageButton
    /** The way back to every mailbox's inbox, when looking elsewhere. */
    internal lateinit var allInboxes: ImageButton
    internal lateinit var searchPlace: FrameLayout
    internal lateinit var account: TextView
    internal lateinit var unreadOnly: TextView
    internal lateinit var selectAllButton: ImageButton
    internal var tintsOpened = false
    internal lateinit var placeholder: LinearLayout
    internal lateinit var placeholderText: TextView
    internal lateinit var swapDates: TextView
    internal lateinit var spinner: ProgressBar
    internal lateinit var others: ProgressBar
    internal lateinit var search: TextView
    internal lateinit var lookup: Lookup
    internal lateinit var header: LinearLayout
    internal lateinit var notices: LinearLayout
    internal lateinit var selectionBar: LinearLayout
    internal lateinit var writeOut: ImageButton
    internal lateinit var mailPage: FrameLayout
    internal lateinit var subfolders: LinearLayout
    /** The menu that comes in from the left: the veil, the panel and the row at the bottom. */
    internal lateinit var menu: FrameLayout
    internal lateinit var panel: LinearLayout
    internal lateinit var drawer: Drawer
    internal lateinit var menuFooter: LinearLayout
    internal var calendar: Calendar? = null
    internal lateinit var pages: FrameLayout
    /** 0 mail, 1 calendar. */
    internal var currentPage = 0
    /**
     * How the window is shared out, the message open next to the list and its place, and the room to leave at the
     * bottom (`MainPanes.kt`).
     */
    internal var panes = Panes(0, 0)
    internal var conversation: Conversation? = null
    internal lateinit var beside: FrameLayout
    internal var bottomRoom = 0
    internal var choices: List<Piece> = emptyList()
    internal val opened = HashSet<String>()
    /** The mailboxes opened or closed by hand in the menu. */
    internal val opening = HashMap<String, Boolean>()
    /** The chosen messages, when acting on more than one. */
    internal val selected = LinkedHashSet<MailRef>()
    internal var uploading = false
    /** A refresh asked for by pulling the list is running: only then the wheel at the top shows. */
    internal var renew = false
    /** Searching, some mailboxes haven't answered yet. */
    internal var lookUp = false
    internal var toReload = false
    internal var pagesRead = 1
    override val noticeSpace
        get() = if (listing == null) 14 else 90

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        currentPage = minOf(1, b?.getInt("pagina") ?: 0)
        Notices.channels(this)
        if (b == null) openUp(intent)
        else {
            launch()
            b.getString("aperta")?.let { if (panes.two && currentPage == 0) readHere(MailRef(JSONObject(it))) }
        }
    }

    override fun onSaveInstanceState(b: Bundle) {
        super.onSaveInstanceState(b)
        b.putInt("pagina", currentPage)
        conversation?.let {
            Mail.opened = it.row
            b.putString("aperta", it.mailRef.json().toString())
        }
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        newShape()
    }

    override fun onDestroy() {
        conversation?.shut()
        conversation = null
        super.onDestroy()
    }

    public override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        openUp(i)
    }

    private fun openUp(i: Intent) {
        if (Store.base(this) == null) {
            startActivity(Intent(this, SettingsScreen::class.java))
            finish()
            return
        }
        val deed = i.action
        val store = i.data
        val place = Net.route(i.getStringExtra("apri"))
        // Rotating or reopening the app must not repeat the same action.
        i.removeExtra("apri")
        i.data = null
        i.action = Intent.ACTION_MAIN
        if (deed == "it.posta.app.NUOVO" || listing == null) launch()
        if (deed == "it.posta.app.IMPOSTAZIONI") startActivity(Intent(this, SettingsScreen::class.java))
        if (store?.scheme == "it.posta.app") {
            FromTheBrowser.comeBack(this, store, ::launch)
            return
        }
        if (Store.signIn(this) == null) return
        if (store != null && "mailto".equals(store.scheme, true))
            startActivity(Intent(this, Compose::class.java).putExtra("mailto", store.toString()))
        else if (EventFile.isOne(store)) EventFile.open(this, store!!)
        else if (place != null && place != "/") go(Uri.parse("https://x$place"))
    }

    /** The addresses of the notifications: those of the web page (web/src/core/routing.ts). */
    internal fun go(u: Uri) {
        if (u.getQueryParameter("settings") != null) {
            startActivity(Intent(this, SettingsScreen::class.java))
            return
        }
        if (u.getQueryParameter("awaited") != null) {
            Waiting(this)
            return
        }
        val p = u.pathSegments
        if (p.firstOrNull() == "calendar" || p.firstOrNull() == "calendario") {
            showPage(1)
            try {
                u.getQueryParameter("day")?.let(java.time.LocalDate::parse)?.let { calendar?.showDay(it) }
            } catch (e: java.time.DateTimeException) {}
            return
        }
        val o =
            Regex("([A-Za-z0-9_-]{1,64})\\.(\\d{1,20})\\.(\\d{1,10})")
                .matchEntire(u.getQueryParameter("open") ?: "")
                ?.groupValues ?: return
        val singleFolder = Where.SINGLE.values.find { p.size == 1 && it.second == p[0] }?.first
        // Among the starred ones the address also says the message's own folder.
        val folder =
            if (p.size >= 3 && p[0] == "mail") p.drop(2).joinToString("/")
            else if (singleFolder == null) "INBOX"
            else
                u.getQueryParameter("in")
                    ?: Mail.mailboxes.find { it.id == o[1] }?.folders?.find { it.usage == singleFolder }?.route
                    ?: return
        Mail.opened = null
        readHere(MailRef(o[1], folder, o[3].toLong(), o[2]))
    }

    /**
     * That very message in Sent. Its subject is only searched for with an older server, or when the mailbox doesn't
     * find it.
     */
    internal fun showSent(m: JSONObject) {
        val c = m.optString("accountId")
        perform(
            {
                Net.route(
                    Api.obj(
                            this,
                            "GET",
                            "/api/tracked/open?accountId=" +
                                Api.escape(c) +
                                "&messageId=" +
                                Api.escape(m.optString("messageId")),
                        )
                        .optString("url")
                )!!
            },
            {
                passes(
                    Where(
                        c,
                        Mail.mailboxes.find { it.id == c }?.folders?.find { it.usage == "sent" }?.route ?: "Sent",
                        m.optString("subject"),
                    )
                )
            },
        ) {
            go(Uri.parse("https://x$it"))
        }
    }

    internal fun launch() {
        conversation?.shut()
        conversation = null
        listing = null
        calendar = null
        selected.clear()
        closeSheets()
        serverIsBack()
        if (Store.signIn(this) == null) {
            below = null
            currentPage = 0
            SignIn(this, ::launch)
            return
        }
        build()
        redraw()
        if (Mail.me == null) begin()
        else {
            readFrom(false)
            if (Mail.mailboxes.isEmpty()) folders()
        }
        if (
            Build.VERSION.SDK_INT >= 33 &&
                (Store.notices(this) || Store.appointments(this)) &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        )
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
    }

    /**
     * Without the server there are no mailboxes and no settings: a page of its own says so, and starts over once it
     * answers.
     */
    internal var still: View? = null
    internal val retryLater = Runnable {
        if (still != null) {
            if (front) retryServer() else waitForServer()
        }
    }

    /** The mailboxes with their folders, the unread counts and the outgoing mail. */
    internal fun folders() {
        perform({ JSONArray(Kept.text(this, "/api/accounts")).subjects().map(::Mailbox) }, {}) { l ->
            Mail.mailboxes = l.onEach { c ->
                Mail.mailboxes
                    .find { it.id == c.id }
                    ?.let {
                        c.folders = it.folders
                        c.mistake = it.mistake
                    }
            }
            drawFolders()
            redraw()
            perform(
                { JSONArray(Kept.text(this, "/api/folders")).subjects().associateBy { it.getString("accountId") } },
                {},
            ) { f ->
                for (c in Mail.mailboxes) f[c.id]?.let { x ->
                    c.folders = x.optJSONArray("folders").subjects().map(::Folder)
                    c.mistake = x.str("error")
                }
                drawFolders()
                redraw()
            }
        }
        perform({ Api.listing(this, "/api/outbox") }, {}) {
            Mail.outbox = it
            drawFolders()
        }
        askAnswers()
        perform(
            { Api.obj(this, "GET", "/api/topics", timeout = 60_000) },
            { e ->
                if ((e as? Api.Failure)?.status == 404 && Mail.topics.isNotEmpty()) {
                    Mail.topics = emptyList()
                    drawFolders()
                    redraw()
                }
            },
        ) { j ->
            val p = j.optBoolean("preparing")
            val l = Topic.renew(Mail.topics, Topic.parse(j), p)
            val newer = l != Mail.topics || p != Mail.prepare
            Mail.topics = l
            Mail.prepare = p
            if (newer) {
                drawFolders()
                redraw()
            }
            // Still reading: the numbers come a little later.
            if (j.optBoolean("preparing")) {
                THREAD.removeCallbacks(refresh)
                THREAD.postDelayed(refresh, 15_000)
            }
        }
        perform(
            { Api.obj(this, "GET", "/api/starred/unread", timeout = 60_000).optInt("unread") },
            { e ->
                if ((e as? Api.Failure)?.status == 404) {
                    Mail.recent = false
                    Mail.stars = 0
                    drawFolders()
                    redraw()
                }
            },
        ) { n ->
            val newer = n != Mail.stars || !Mail.recent
            Mail.stars = n
            Mail.recent = true
            if (newer) {
                drawFolders()
                redraw()
            }
        }
    }

    private val refresh = Runnable { if (listing != null && !isDestroyed) folders() }

    // ---- layout --------------------------------------------------------------------------------------

    internal fun showPage(n: Int) {
        if (listing == null) return
        hideKeyboard()
        currentPage = n
        if (n == 1 && calendar == null) calendar = Calendar(this).also { it.footer(listing!!.paddingBottom) }
        val x = if (n == 1) calendar!!.view else mailPage
        if (pages.getChildAt(0) !== x) {
            pages.removeAllViews()
            pages.addView(x, FrameLayout.LayoutParams(FULL, FULL))
            x.alpha = 0f
            x.animate().alpha(1f).setDuration(Motion.DROPDOWN)
        }
        writeOut.setImageResource(if (n == 1) R.drawable.i_plus else R.drawable.i_write)
        (if (n == 1) tr("Nuovo evento") else tr("Scrivi")).let {
            writeOut.contentDescription = it
            writeOut.tooltipText = it
        }
        placeWriteOut()
        if (panes.menu > 0) drawFolders()
        writeOut.visibility = if (n == 0 && selected.isNotEmpty()) View.GONE else View.VISIBLE
        if (n == 1) calendar!!.readFrom()
    }

    // ---- list ----------------------------------------------------------------------------------------

    internal val spinnerTall
        get() = v.dp(60)

    // ---- folders -------------------------------------------------------------------------------------

    /** The menu is sliding: drawing waits, or the slide would be lost in the work. */
    internal var inMotion = false
    internal var listLater = false
    internal var foldersAfter = false
    /** What was asked for with the menu open, once it is out of the way. */
    internal var menuAfter: (() -> Unit)? = null

    override fun repaint() {
        conversation?.renew()
        redraw()
    }

    internal fun redraw() {
        val l = listing ?: return
        if (inMotion) {
            listLater = true
            return
        }
        val d = Mail.place
        val usage = d.usage
        val mailbox = Mail.mailboxes.find { it.id == d.mailbox }
        val folder = mailbox?.folders?.find { it.route == d.folder }
        val label =
            if (d.together) togetherName(d)
            else if (d.mailbox == null) tr("Posta in arrivo")
            else folder?.let(::folderName) ?: if (d.folder == "INBOX") tr("Posta in arrivo") else d.folder
        heading.text = label
        // Where what is to read is counted it can also be marked all at once.
        val from = Mail.unreadOnly(d)
        account.text =
            mailbox?.run { this.label.ifBlank { email } }
                ?: Mail.mailboxes.singleOrNull()?.run { this.label.ifBlank { email } }
                ?: tr("Tutte le caselle")
        unreadOnly.text = if (from > 0) tr("{0} da leggere", from) else ""
        selectAllButton.visibility = if (from > 0) View.VISIBLE else View.GONE
        stars.visibility = if (Mail.stars > 0 && !(d.singleFolder && usage == "flagged")) View.VISIBLE else View.GONE
        howManyStars.text = if (Mail.stars > 99) "99+" else Mail.stars.toString()
        tr("Contrassegnate da leggere: {0}", Mail.stars).let {
            stars.getChildAt(0).contentDescription = it
            stars.getChildAt(0).tooltipText = it
        }
        allInboxes.visibility = if (d.singleInbox) View.GONE else View.VISIBLE
        // One more button: the name gives up some room, so it still fits.
        heading.textSize = if (d.singleInbox) 22f else 19f
        heading.maxWidth =
            (if (panes.two) v.dp(panes.list) else resources.displayMetrics.widthPixels) -
                v.dp(46 * 2 + 42 * (if (d.singleInbox) 2 else 3) + 54)
        showSearch()
        lookup.inputField.hint =
            if (d.mailbox == null && Mail.mailboxes.size > 1) tr("Cerca in tutte le caselle")
            else tr("Cerca in questa cartella")
        notices.removeAllViews()
        if (Kept.away)
            notices.addView(
                v.note(
                        R.drawable.i_disk,
                        tr(
                            "Server non raggiungibile: vedi la copia di questo telefono, aggiornata {0}.",
                            When.full(this, Kept.updated(this)),
                        ),
                    )
                    .apply { layoutParams = spot(side = v.dp(12), below = v.dp(8)) }
            )
        if (Mail.me != null && Mail.mailboxes.isEmpty() && Mail.arrival)
            notices.addView(
                v.tab(
                    v.caption(tr("Collega la prima casella"), 18, true),
                    v.explain(tr("Aggiungi una casella di posta per cominciare.")),
                    v.button(tr("Aggiungi casella"), glyph = R.drawable.i_plus) {
                            Mailboxes(this) {
                                folders()
                                readFrom(false)
                            }
                        }
                        .apply { layoutParams = spot(CORRECT, above = v.dp(12)) },
                ),
                spot(above = v.dp(12)),
            )
        if (d.singleFolder && usage == "flagged" && Mail.recent)
            notices.addView(
                v.button(
                        tr("Contrassegna da sola le mail con certe parole"),
                        false,
                        R.drawable.i_star,
                        bare = true,
                        tall = 40,
                    ) {
                        startActivity(
                            Intent(this, SettingsScreen::class.java)
                                .putExtra("scheda", SettingsScreen.FILTERS)
                                .putExtra("regole", true)
                        )
                    }
                    .apply {
                        textSize = 14f
                        gravity = Gravity.START or Gravity.CENTER_VERTICAL
                        setPadding(v.dp(8), v.dp(4), v.dp(8), v.dp(4))
                    }
            )
        val rows = Conversations.groupUp(Mail.messages, Mail.rest, usage != "drafts" && d.search.isEmpty())
        val smart = usage == "inbox" && d.search.isEmpty() && !d.notRead && Mail.prefs.optBoolean("smartInbox")
        view.text =
            if (d.notRead) tr("Da leggere")
            else if (smart) tr("Posta smart")
            else if (usage != "inbox") tr("Tutti i messaggi") else tr("Elenco semplice")
        val shown = rows.map { it.head.mailRef }
        val oldAll = last?.takeIf { it.first == d }?.second.orEmpty()
        last = d to shown
        val added = if (l.firstVisiblePosition == 0) Motion.arrivals(oldAll, shown) else emptySet()
        val gone = Motion.vanished(oldAll, shown)
        val before = if (added.isEmpty() && gone.isEmpty()) emptyMap() else spots()
        fun tab(x: List<Any>) = x.mapIndexed { i, c -> Piece(c, i == 0, i == x.size - 1) }
        choices =
            if (smart) {
                val g = rows.groupBy { if (it.isRead && it.head.mailRef !in Mail.keep) "seen" else it.cluster }
                listOf(
                        "person" to tr("Persone"),
                        "notification" to tr("Notifiche"),
                        "newsletter" to tr("Newsletter"),
                        "seen" to tr("Già letti"),
                    )
                    .flatMap { (k, n) ->
                        val r = g[k] ?: return@flatMap emptyList()
                        val all = k in listOf("person", "seen") || k in opened || r.size <= 5
                        tab(
                            listOf<Any>(Head(k, n, r)) +
                                (if (all) r else r.take(4)) +
                                if (all) emptyList() else listOf(Rest(k, r.size - 4))
                        )
                    }
            } else tab(rows)
        drawChosen(rows)
        placeholder.visibility =
            if (choices.isEmpty() && !uploading && !lookUp && Mail.arrival && Mail.mailboxes.isNotEmpty()) View.VISIBLE
            else View.GONE
        others.visibility = if (Mail.cursor != null && (choices.isNotEmpty() || lookUp)) View.VISIBLE else View.GONE
        val reversed = MailFilter.datesReversed(d.search)
        swapDates.visibility = if (reversed) View.VISIBLE else View.GONE
        if (!uploading)
            placeholderText.text =
                if (reversed) tr("Le date sono invertite: il primo giorno viene dopo l’ultimo.")
                else if (d.search.isNotEmpty()) tr("Nessun messaggio trovato.")
                else if (d.notRead) tr("Hai letto tutto.") else tr("Qui non c’è niente.")
        for ((k, x) in before) if (k in gone) fade(l, x)
        ((l.adapter as HeaderViewListAdapter).wrappedAdapter as Rows).notifyDataSetChanged()
        if (before.isNotEmpty()) moveIt(l, added, before.mapValues { it.value.top })
        if (leftTheList(gone)) closeBeside()
    }

    /** What the list showed last, to tell new mail from another list. */
    private var last: Pair<Where, List<MailRef>>? = null

    override fun newMail() {
        if (listing == null) return
        if (Store.signIn(this) == null) {
            goneOut()
            return
        }
        redraw()
        readFrom(false, prepared = true)
        THREAD.removeCallbacks(refresh)
        THREAD.postDelayed(refresh, 1200)
    }

    override fun onResume() {
        super.onResume()
        THREAD.removeCallbacks(collecting)
        THREAD.postDelayed(collecting, 5_000)
        Notices.collect(this)
        if (Store.signIn(this) != null) Update.watch(this) { n -> runOnUiThread { propose(n) } }
        if (listing != null && Mail.me != null) {
            if (Store.signIn(this) == null) {
                goneOut()
                return
            }
            if (follow(this)) {
                recreate()
                return
            }
            redraw()
            readFrom(false, prepared = true)
            folders()
            if (currentPage == 1) calendar?.readFrom()
        }
    }

    /** Until 0.39 the copy of the mail was in another folder. */
    internal fun oldCopy() {
        val d = java.io.File(noBackupFilesDir, "scorta")
        if (d.exists()) THREADS.execute { d.deleteRecursively() }
    }

    /** While the app is in front, the copy is kept up to date. */
    private val collecting =
        object : Runnable {
            override fun run() {
                Collect.tick(this@MainActivity)
                THREAD.postDelayed(this, 30_000)
            }
        }

    override fun onPause() {
        super.onPause()
        THREAD.removeCallbacks(collecting)
        if (Store.base(this) != null) Notices.wake(this)
        val a = applicationContext
        THREAD.postDelayed({ Update.byItself(a) }, 60_000)
    }

    override fun back() {
        when {
            Lock.closed(this) || listing == null -> moveTaskToBack(true)
            lookup.opened -> lookup.shut()
            selected.isNotEmpty() && currentPage == 0 -> {
                selected.clear()
                redraw()
            }
            menuIsOpen -> closeMenu()
            conversation != null && currentPage == 0 -> closeBeside()
            currentPage != 0 -> showPage(0)
            Mail.place.search.isNotEmpty() -> passes(Mail.place.copy(search = ""))
            Mail.place != Where() -> passes(Where())
            else -> moveTaskToBack(true)
        }
    }

    internal companion object {
        /** Theme, tint and language chosen in Posta apply here too. True if anything changed. */
        fun follow(c: android.content.Context): Boolean {
            val p = Mail.prefs
            val d = Store.of(c)
            val before = d.getString("tema", null) to d.getString("accento", null)
            d.edit().putString("tema", p.str("theme")).putString("accento", p.str("accent")).commit()
            val languageChanged = Texts.follow(c, p.str("language"))
            if (languageChanged) Notices.channels(c)
            fun t(s: String?) = s ?: "system"
            return languageChanged ||
                t(before.first) != t(p.str("theme")) ||
                (before.second ?: "blue") != (p.str("accent") ?: "blue")
        }
    }
}
