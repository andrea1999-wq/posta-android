package it.posta.app

import android.content.*
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.JSONObject

/**
 * Posta's settings (valid everywhere), those of this phone and the server to connect to. Same sections as the web
 * (`Sections.kt`).
 */
class SettingsScreen : Screen() {
    override val widest
        get() = 840

    override val reason
        get() = tr("Impostazioni di Posta")

    internal lateinit var body: LinearLayout
    internal lateinit var scrolls: ScrollView
    private lateinit var tabs: FrameLayout
    private lateinit var pages: FrameLayout
    private var tab = 0
    /** Certificate shown and waiting for confirmation, only for that address. */
    internal var seenFor: String? = null
    internal var viewKey: String? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        tab = b?.getInt("scheda") ?: intent.getIntExtra("scheda", 0)
        val first = Store.base(this) == null
        body = v.stack(0)
        tabs = FrameLayout(this)
        scrolls =
            ScrollView(this).apply {
                sideBar(v)
                clipToPadding = false
                addView(body)
            }
        pages =
            SidePages(this, scrolls, { way -> beside(way)?.let(::sectionHint) }) { way, far ->
                beside(way)?.let { go(it.id, far) }
            }
        below = { g -> scrolls.setPadding(v.dp(16), v.dp(4), v.dp(16), g + v.dp(16)) }
        val head =
            v.row(
                    v.caption(if (first) tr("Collega il tuo server") else tr("Impostazioni"), 21, true, rows = 1)
                        .apply { layoutParams = spot(0, bulk = 1f) }
                )
                .apply {
                    setPadding(v.dp(22), v.dp(12), v.dp(16), v.dp(10))
                    minimumHeight = v.dp(64)
                }
        if (!first) head.addView(v.glyph(R.drawable.i_close, tr("Chiudi"), bottom = v.col.veil) { back() })
        reveal(v.stack(0, head, tabs, pages.apply { layoutParams = spot(FULL, 0, 1f) }))
        redraw()
        if (Mail.me == null && Store.signIn(this) != null)
            perform({ Api.obj(this, "GET", "/api/me") }) {
                Mail.me = it
                redraw()
            }
    }

    private val manager
        get() = Mail.me?.optBoolean("manager") == true

    /** The sign-ins the manager hasn't turned on yet. */
    private val signInsOff
        get() = if (manager) FromTheSite.NAMES.keys.filter { it !in Mail.signIns } else emptyList()

    /** An access was turned on or off: the notices follow. */
    internal fun signInsChanged() {
        tabs.tag = null
        tabCards()
    }

    private var fileRead: ((String) -> Unit)? = null

    /** Lets one choose a small text file, and reads it. */
    internal fun chooseFile(done: (String) -> Unit) {
        fileRead = done
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),
            7,
        )
    }

    private var picked: ((Uri) -> Unit)? = null

    /** A file chosen or made with the pages of Android. */
    internal fun pick(i: Intent, done: (Uri) -> Unit) {
        picked = done
        try {
            @Suppress("DEPRECATION") startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), 9)
        } catch (e: android.content.ActivityNotFoundException) {
            notice(tr("Questo telefono non lascia scegliere i file."))
        }
    }

    @Deprecated("")
    override fun onActivityResult(which: Int, outcome: Int, i: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(which, outcome, i)
        val u = i?.data
        if (which == 9) {
            val f = picked
            picked = null
            if (outcome == RESULT_OK && u != null) f?.invoke(u)
            return
        }
        if (which == 8) {
            if (outcome == RESULT_OK && u != null)
                try {
                    Downloads.place(this, u)
                    redraw()
                } catch (e: SecurityException) {
                    notice(tr("Non posso scrivere in quella cartella."))
                }
            return
        }
        val f = fileRead
        fileRead = null
        if (which == 7 && u != null && f != null)
            perform({
                contentResolver.openInputStream(u)!!.use { x ->
                    val b = ByteArray(65_536)
                    var n = 0
                    while (n < b.size) {
                        val k = x.read(b, n, b.size - n)
                        if (k < 0) break
                        n += k
                    }
                    String(b, 0, n)
                }
            }) {
                f(it)
            }
    }

    override fun onSaveInstanceState(b: Bundle) {
        super.onSaveInstanceState(b)
        b.putInt("scheda", tab)
    }

    /** Permissions and battery are changed outside: they are read again on return. */
    override fun onResume() {
        super.onResume()
        if (which == "notifiche" || which == "firme") redraw()
    }

    private val withPassword
        get() = Mail.me?.optBoolean("hasPassword") == true

    /** The sections there are for whoever signed in. */
    private val here
        get() =
            Sections.ALL.filter { it.id != "assistenti" || withPassword }
                .filter { it.id != "calendario" || Reminders.alerts != null }
                .filter { it.id != "firme" || Signatures.known }
                .filter { it.id != "risposte" || Waiting.known }
                .filter { it.id != "maschere" || Mail.knows("1.42", "99") }
                .filter { it.id != "trasferimenti" || Mail.knows("1.26", "0.40") }
                .filter { it.id != "utenti" || manager && Mail.me?.has("role") == true }

    /** The section after (1) or before (-1) this one: none at the ends, or while it isn't known yet which there are. */
    private fun beside(way: Int) =
        if (Mail.me == null || tabs.visibility != View.VISIBLE) null
        else here.let { l -> l.getOrNull(l.indexOfFirst { it.id == which } + way) }

    /** What is seen behind the page while the finger pushes it away: where it leads. */
    private fun sectionHint(x: Section): View =
        v.stack(
                14,
                v.sectionIcon(ICONS.getValue(x.id), x.hue, 46),
                v.caption(tr(x.label), 13.5, true, Sections.mix(x.hue, v.col.caption, .62f)).apply {
                    gravity = Gravity.CENTER
                    maxWidth = v.dp(112)
                    layoutParams = spot(CORRECT, above = v.dp(8))
                },
            )
            .apply { gravity = Gravity.CENTER_HORIZONTAL }

    private fun tabCards() {
        val tick = "$withPassword $manager ${here.size} ${Mail.me?.has("role")} ${signInsOff.size}"
        if (tabs.childCount > 0 && tabs.tag == tick) return
        val from = tabs.getChildAt(0)?.scrollX ?: 0
        tabs.tag = tick
        tabs.removeAllViews()
        val here = this.here
        if (here.none { it.id == which }) tab = 0
        tabs.addView(
            v.sectionStrip(
                here.map { x ->
                    SectionTab(tr(x.label), ICONS.getValue(x.id), x.hue, x.id == "accessi" && signInsOff.isNotEmpty())
                },
                here.indexOfFirst { it.id == which },
                tr("Da configurare"),
                from,
            ) {
                go(here[it].id)
            }
        )
    }

    private val section
        get() = Sections.ALL.getOrElse(tab) { Sections.ALL[0] }

    private val which
        get() = section.id

    /**
     * To another section: the page being left slides away while the new one comes in from the side of the one chosen.
     * `far`: how much a finger has already moved it.
     */
    private fun go(q: String, far: Float = 0f) {
        val to = Sections.at(q)
        if (to == tab) return
        val way = Sections.way(tab, to)
        val wide = scrolls.width.toFloat()
        val leaving =
            if (wide > 0 && scrolls.height > 0 && Motion.moves())
                ImageView(this).apply {
                    setImageBitmap(
                        Bitmap.createBitmap(scrolls.width, scrolls.height, Bitmap.Config.ARGB_8888).also { b ->
                            scrolls.draw(Canvas(b).apply { translate(0f, -scrolls.scrollY.toFloat()) })
                        }
                    )
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            else null
        tab = to
        tabs.tag = null
        scrolls.scrollTo(0, 0)
        redraw()
        for (i in pages.childCount - 1 downTo 1) pages.removeViewAt(i)
        if (leaving == null) {
            scrolls.translationX = 0f
            return
        }
        pages.addView(leaving, FrameLayout.LayoutParams(FULL, FULL))
        fun slide(x: View) = x.animate().setDuration(Motion.ms(280)).setInterpolator(Motion.CURVE)
        leaving.translationX = far
        scrolls.translationX = far + way * wide
        slide(scrolls).translationX(0f)
        slide(leaving).translationX(-way * wide).withEndAction { pages.removeView(leaving) }
    }

    /** A small picture of the menu with the shared entries above or below the mailboxes: touching it chooses it. */
    internal fun menuPreview(below: Boolean): View {
        val isChosen = Store.menuBelow(this) == below
        val label = if (below) tr("Sotto le caselle") else tr("Sopra le caselle")
        fun sample(i: Int, t: String, shade: Int) =
            v.row(
                    v.figure(i, shade, 12),
                    v.caption(t, 10.5, hue = shade, rows = 1).apply {
                        layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(6) }
                    },
                )
                .apply { minimumHeight = v.dp(19) }
        val shared =
            v.stack(
                    0,
                    sample(R.drawable.i_all, tr("Tutte le caselle"), v.col.accent),
                    sample(R.drawable.i_star, tr("Contrassegnate"), v.col.accent),
                    sample(R.drawable.i_calendar, tr("Calendario"), v.col.accent),
                )
                .apply {
                    background = v.rounded(v.col.active, 8)
                    setPadding(v.dp(6), v.dp(3), v.dp(4), v.dp(3))
                }
        val mailboxes = v.stack(0).apply { setPadding(v.dp(6), v.dp(4), v.dp(4), v.dp(4)) }
        for (n in
            Mail.mailboxes.take(2).map { it.label.ifBlank { it.email } }.ifEmpty { listOf(tr("Casella")) }) mailboxes
            .addView(sample(R.drawable.i_unread, n, v.col.text2))
        val mini =
            (if (below) v.stack(0, mailboxes, shared) else v.stack(0, shared, mailboxes)).apply {
                background = v.rounded(v.col.surface, 10, v.col.border)
                v.dp(7).let { setPadding(it, it, it, it) }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        return v.stack(
                0,
                mini,
                v.caption(label, 13, isChosen, if (isChosen) v.col.accent else v.col.caption, 1).apply {
                    gravity = android.view.Gravity.CENTER
                    layoutParams = spot(above = v.dp(8))
                },
            )
            .apply {
                background = v.tap(v.rounded(if (isChosen) v.col.active else v.col.surface2, 16), 16)
                v.dp(9).let { setPadding(it, it, it, it) }
                layoutParams = spot(0, bulk = 1f)
                isSelected = isChosen
                contentDescription = label
                accessibilityDelegate = Ui.PUSH
                setOnClickListener {
                    Store.of(context).edit().putBoolean("menuSotto", below).commit()
                    redraw()
                }
            }
    }

    internal fun redraw() {
        body.removeAllViews()
        v.labels = null
        // Without being signed in there is only the connection to the server.
        if (Store.base(this) == null || Store.signIn(this) == null) {
            tabs.visibility = View.GONE
            server()
            way()
            info()
            return
        }
        tabs.visibility = View.VISIBLE
        // Which tabs there are is known only once the server has said who we are.
        if (Mail.me == null) {
            body.addView(v.spin())
            if (which !in listOf("assistenti", "utenti")) tabCards()
            return
        }
        tabCards()
        v.labels = Sections.mix(section.hue, v.col.caption, .62f)
        body.addView(
            v.sectionHead(
                tr(section.label),
                if (which == "accessi" && !manager) tr("La versione che hai e come aggiornarla") else tr(section.about),
                ICONS.getValue(which),
                section.hue,
            )
        )
        if (signInsOff.isNotEmpty() && which != "accessi")
            body.addView(
                v.note(
                    R.drawable.i_warning,
                    if (signInsOff.size > 1) tr("L'accesso dal sito di Google e Microsoft non è ancora configurato.")
                    else tr("L'accesso dal sito di {0} non è ancora configurato.", FromTheSite.NAMES[signInsOff[0]]),
                    v.button(tr("Configura"), false, tall = 38) { go("accessi") },
                    hue = v.col.notification,
                    bottom = v.col.veiled(v.col.notification, .14f),
                )
            )
        when (which) {
            "aspetto" -> look()
            "elenco" -> listLook()
            "lettura" -> reading()
            "scrittura" -> writing()
            "filtri" -> filters()
            "notifiche" -> notifications()
            "sicurezza" -> {
                protection()
                if (withPassword) Security(this, body, unused()) else unused()?.let(body::addView)
                server()
                way()
                outbox()
            }
            "calendario" -> CalendarSettings(this, body)
            "firme" -> SignatureSettings(this, body)
            "risposte" -> Replies(this, body)
            "maschere" -> Masks(this, body)
            "trasferimenti" -> {
                TransferSettings(this, body)
                if (Waiting.known) SettingsFile(this, body)
            }
            "assistenti" -> Assistants(this, body)
            "utenti" -> Users(this, body, section.hue)
            else -> {
                info()
                if (manager) ServerSignIns(this, body)
            }
        }
    }

    internal fun boxOf(vararg x: View) = v.tab(*x).also(body::addView)

    /** A field with the current value; touching it opens the choice. */
    internal fun choice(
        label: String,
        keyName: String,
        choices: List<Pair<Any, String>>,
        after: () -> Unit = {},
    ): Array<View> {
        fun currentValue() = Mail.prefs.opt(keyName) ?: JSONObject.NULL
        fun chosenLabel() = choices.find { it.first == currentValue() }?.second ?: currentValue().toString()
        return arrayOf(
            v.labelOf(label),
            v.dropdown(chosenLabel(), label) { t ->
                choose(
                    label,
                    choices.map { (k, n) ->
                        Entry(n, chosen = k == currentValue()) {
                            Preferences.change(this, keyName, k) {
                                t.text = chosenLabel()
                                after()
                            }
                        }
                    },
                )
            },
        )
    }

    internal fun switch(label: String, keyName: String, help: String? = null, after: () -> Unit = {}): Array<View> {
        lateinit var s: Remover
        s =
            v.chosen(label, Mail.prefs.optBoolean(keyName)) { newer ->
                if (newer != Mail.prefs.optBoolean(keyName)) {
                    s.isEnabled = false
                    save(
                        keyName,
                        newer,
                        {
                            s.isEnabled = true
                            after()
                        },
                    ) {
                        s.isEnabled = true
                        s.isChecked = !newer
                    }
                }
            }
        return listOfNotNull(s, help?.let(v::explain)).toTypedArray()
    }

    private fun save(keyName: String, amount: Any, done: () -> Unit, no: () -> Unit) {
        val added = JSONObject(Mail.prefs.toString()).put(keyName, amount)
        perform(
            { Api.obj(this, "PUT", "/api/preferences", added) },
            { e ->
                no()
                showError(e)
            },
        ) {
            Mail.me?.put("preferences", added)
            done()
        }
    }

    internal companion object {
        private val ICONS =
            mapOf(
                "aspetto" to R.drawable.i_palette,
                "elenco" to R.drawable.i_list,
                "lettura" to R.drawable.i_read,
                "scrittura" to R.drawable.i_write,
                "filtri" to R.drawable.i_filter,
                "firme" to R.drawable.i_signature,
                "risposte" to R.drawable.i_ready,
                "maschere" to R.drawable.i_at,
                "notifiche" to R.drawable.i_bell,
                "calendario" to R.drawable.i_calendar,
                "trasferimenti" to R.drawable.i_transfer,
                "sicurezza" to R.drawable.i_shield,
                "assistenti" to R.drawable.i_assistant,
                "utenti" to R.drawable.i_people,
                "accessi" to R.drawable.i_key,
            )
        val FILTERS = Sections.at("filtri")
        val ANSWERS = Sections.at("risposte")
        val SECURITY = Sections.at("sicurezza")
        val USERS = Sections.at("utenti")
        val SIGN_INS = Sections.at("accessi")

        fun leave(s: Screen) =
            s.ask(
                s.tr("Uscire da Posta?"),
                s.tr("Per leggere la posta dovrai rientrare con nome utente e password."),
                s.tr("Esci"),
                true,
            ) {
                s.ask(
                    s.tr("Confermi di nuovo?"),
                    s.tr("Su questo dispositivo non arriveranno più avvisi finché non rientri."),
                    s.tr("Sì, esci"),
                    true,
                ) {
                    signOut(s)
                }
            }

        private fun signOut(s: Screen) =
            s.perform({
                try {
                    Api.text(s, "POST", "/auth/logout")
                } catch (e: java.io.IOException) {
                    ""
                }
            }) {
                Store.signIn(s, null)
                Notices.wake(s)
                s.goneOut()
            }
    }
}
