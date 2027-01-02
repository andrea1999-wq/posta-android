package it.posta.app

import android.app.*
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.*
import android.view.*
import android.widget.*
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/** What all the screens have in common: bars, theme, lock, background jobs and messages at the bottom. */
abstract class Screen : Activity() {
    internal lateinit var v: Ui
    private lateinit var rootOf: FrameLayout
    /** The screen's content, inside the system's margins. */
    internal lateinit var inner: FrameLayout
    private lateinit var shut: LinearLayout
    private var thinBar: View? = null
    private val sheets = ArrayList<Sheet>()
    /** Left, top, right, bottom: system bars, camera and keyboard. */
    private var borders = intArrayOf(0, 0, 0, 0)
    /** Whoever wants to reach the very bottom of the screen is told how much space to leave. */
    internal var below: ((Int) -> Unit)? = null
    /** How high the notices sit: above the bar, where there is one. */
    protected open val noticeSpace
        get() = 14

    /** The widest the content gets, in dp, in the middle of a large window. 0: all of it. */
    protected open val widest
        get() = 0

    /** A system window (date, time) open right now. */
    internal var openDialog: Dialog? = null

    internal fun tr(keyName: String, vararg values: Any?) = Texts.of(this, keyName, *values)

    /** On its way out: what there is to say is said by the next one. */
    protected var isLeaving = false

    /** To be said when the app is unlocked. */
    protected open val reason
        get() = tr("Apri Posta")

    /** Something new reached the server, and this screen is in front. */
    internal open fun newMail() {}

    /** The actions changed the messages in memory. */
    internal open fun repaint() {}

    internal fun folderName(f: Folder) =
        when (f.usage) {
            "inbox" -> tr("Posta in arrivo")
            "sent" -> tr("Inviati")
            "drafts" -> tr("Bozze")
            "archive" -> tr("Archivio")
            "junk" -> tr("Spam")
            "trash" -> tr("Cestino")
            "all" -> tr("Tutti i messaggi")
            "flagged" -> tr("Con la stella")
            "snoozed" -> tr("Posticipati")
            else -> f.label.ifEmpty { f.route }
        }

    /**
     * Theme, colour, language, text and interface size this screen was opened with: changed in the settings, it is made
     * again on return.
     */
    private var look: List<Any?> = emptyList()

    private fun lookNow(c: Context) =
        Store.of(c).let {
            listOf(
                it.getString("tema", null),
                it.getString("accento", null),
                it.getString("lingua", null),
                Store.textScale(c),
                Store.zoom(c),
                Store.rows(c),
            )
        }

    override fun attachBaseContext(c: Context) {
        super.attachBaseContext(c)
        Motion.isOn = Store.motion(c)
        val night =
            when (Themes.night(Store.of(c).getString("tema", null))) {
                false -> Configuration.UI_MODE_NIGHT_NO
                true -> Configuration.UI_MODE_NIGHT_YES
                null -> 0
            }
        val textScale = Store.textScale(c)
        val zoom = Store.zoom(c)
        look = lookNow(c)
        if (night == 0 && textScale == 1f && zoom == 1f) return
        applyOverrideConfiguration(
            Configuration().apply {
                uiMode = night
                if (textScale != 1f) fontScale = c.resources.configuration.fontScale * textScale
                if (zoom != 1f) densityDpi = Math.round(c.resources.configuration.densityDpi * zoom)
            }
        )
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (!Motion.isOn) still()
        v = Ui(this)
        rootOf = FrameLayout(this)
        inner = FrameLayout(this)
        rootOf.setOnApplyWindowInsetsListener { _, i ->
            if (Build.VERSION.SDK_INT >= 30) {
                val m =
                    i.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                    )
                edges(m.left, m.top, m.right, m.bottom)
                WindowInsets.CONSUMED
            } else
                @Suppress("DEPRECATION")
                {
                    edges(
                        i.systemWindowInsetLeft,
                        i.systemWindowInsetTop,
                        i.systemWindowInsetRight,
                        i.systemWindowInsetBottom,
                    )
                    i.consumeSystemWindowInsets()
                }
        }
        rootOf.addView(inner, FrameLayout.LayoutParams(FULL, FULL))
        shut =
            v.stack(
                24,
                v.figure(R.drawable.i_padlock, v.col.accent, 34),
                v.caption(tr("Posta è bloccata"), 24, true).apply { layoutParams = spot(CORRECT, above = v.dp(14)) },
                v.button(tr("Sblocca"), glyph = R.drawable.i_fingerprint, perform = ::unlock).apply {
                    layoutParams = spot(CORRECT, above = v.dp(16))
                },
            )
        shut.gravity = Gravity.CENTER
        shut.isClickable = true
        rootOf.addView(shut, FrameLayout.LayoutParams(FULL, FULL))
        setContentView(rootOf)
        bars()
        cover()
    }

    /** The content never ends up under the system bars, the camera or the keyboard. */
    private fun edges(s: Int, a: Int, d: Int, g: Int) {
        borders = intArrayOf(s, a, d, g)
        // The keyboard is much taller than the gesture bar: nothing is ever drawn down there.
        val upTo = below != null && g < v.dp(120)
        val room = if (widest == 0) 0 else maxOf(0, (resources.displayMetrics.widthPixels - s - d - v.dp(widest)) / 2)
        inner.setPadding(s + room, a, d + room, if (upTo) 0 else g)
        shut.setPadding(s, a, d, g)
        below?.invoke(if (upTo) g else 0)
        sheets.forEach { it.edges(borders) }
        (thinBar?.layoutParams as? FrameLayout.LayoutParams)?.let {
            it.bottomMargin = g + v.dp(noticeSpace)
            thinBar?.requestLayout()
        }
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        edges(borders[0], borders[1], borders[2], borders[3])
    }

    internal fun reveal(x: View) {
        inner.removeAllViews()
        inner.addView(x, FrameLayout.LayoutParams(FULL, FULL))
        edges(borders[0], borders[1], borders[2], borders[3])
        cover()
    }

    /**
     * The whole screen `x` pixels to the right, with the one it came from in sight, darker the less of it is seen. Only
     * for a screen with a see-through window (`Theme.Reading`).
     */
    internal fun pushAside(x: Float) {
        inner.translationX = x
        if (x == 0f) {
            inner.background = null
            rootOf.setBackgroundColor(v.col.bottom)
            return
        }
        inner.setBackgroundColor(v.col.bottom)
        val seen = (x / maxOf(1, rootOf.width)).coerceIn(0f, 1f)
        rootOf.setBackgroundColor(Color.argb((VEIL * (1 - seen)).toInt(), 0, 0, 0))
    }

    /** What is behind may not know yet of what was done here, as a message now read. */
    internal fun freshenBehind() = onScreen.filter { it !== this && !it.isDestroyed }.forEach { it.repaint() }

    internal fun putIn(f: Sheet) {
        hideKeyboard()
        sheets += f
        rootOf.addView(f.view, rootOf.indexOfChild(shut), FrameLayout.LayoutParams(FULL, FULL))
        f.edges(borders)
        cover()
    }

    internal fun takeAway(f: Sheet) {
        if (sheets.remove(f)) {
            hideKeyboard()
            f.goDown { rootOf.removeView(f.view) }
        }
    }

    internal fun closeSheets() = sheets.toList().forEach { it.shut() }

    internal val sheetIsOpen
        get() = sheets.isNotEmpty()

    @Suppress("DEPRECATION")
    private fun bars() {
        rootOf.setBackgroundColor(v.col.bottom)
        shut.setBackgroundColor(v.col.bottom)
        val darkIcons = !v.col.dark
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            val q =
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (darkIcons) q else 0, q)
        } else
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    if (darkIcons) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                    else 0
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
    }

    /** Covers everything until whoever holds the phone proves to be the owner. */
    private fun cover(): Boolean {
        val yes = Lock.closed(this)
        shut.visibility = if (yes) View.VISIBLE else View.GONE
        inner.visibility = if (yes) View.INVISIBLE else View.VISIBLE
        sheets.forEach { it.view.visibility = inner.visibility }
        if (yes) openDialog?.dismiss()
        thinBar?.visibility = if (yes) View.INVISIBLE else View.VISIBLE
        return yes
    }

    /** Behind a see-through screen there may be another one, covered as well. */
    private fun unlock() = Lock.ask(this, reason, { onScreen.toList().forEach { it.cover() } }, { cover() })

    override fun onStart() {
        super.onStart()
        onScreen += this
        cover()
    }

    override fun onStop() {
        super.onStop()
        onScreen -= this
    }

    override fun onResume() {
        super.onResume()
        if (look != lookNow(this)) recreate()
        front = true
        frontScreen = WeakReference(this)
        Lock.hideAway(this)
        if (!cover()) Lock.inner() else if (Lock.byItself()) unlock()
        toTell?.let { d ->
            toTell = null
            notice(d.caption, d.pushButton, d.action, d.leavesAt, isDown = d.perform)
        }
    }

    /**
     * Out of sight. The notices keep the app alive all day: what can be read again doesn't stay in memory meanwhile.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) Mail.lighter(applicationContext)
    }

    override fun onPause() {
        super.onPause()
        front = false
        Lock.outside()
        if (isFinishing) {
            hideKeyboard()
            if (!Motion.isOn) still()
        }
    }

    /** One screen in place of the other, without the system's movement. */
    @Suppress("DEPRECATION") internal fun still() = overridePendingTransition(0, 0)

    /** Does `job` in the background and then `done` here, if the screen is still there. */
    internal fun <T> perform(job: () -> T, mistake: (Exception) -> Unit = ::showError, done: (T) -> Unit) =
        THREADS.execute {
            val r =
                try {
                    Result.success(job())
                } catch (e: Exception) {
                    Result.failure(e)
                }
            THREAD.post {
                if (!isDestroyed) r.fold(done) { e -> if (e is Api.GoneOut) goneOut() else mistake(e as Exception) }
            }
        }

    internal fun showError(e: Exception) = notice(Api.explain(this, e))

    /** The server no longer recognises the sign-in: back to the start, leaving nothing in memory. */
    internal fun goneOut() {
        Mail.forgetIt(this)
        startActivity(
            android.content
                .Intent(this, MainActivity::class.java)
                .setAction("it.posta.app.NUOVO")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        if (this !is MainActivity) finish()
    }

    /** A line at the bottom, with an optional button. */
    internal fun notice(
        caption: String,
        pushButton: String? = null,
        /** A second button, before the main one. */
        action: Pair<String, (Screen) -> Unit>? = null,
        /** When the message leaves (uptime): it counts down, with `caption` after, and stays until then. */
        leavesAt: Long = 0,
        /** How long it stays, without a departure. */
        lasts: Long = if (pushButton != null) 7000 else 4500,
        isDown: (Screen) -> Unit = {},
    ) {
        thinBar?.let(rootOf::removeView)
        val written = v.caption(caption, 14.5, hue = Color.WHITE)
        val f =
            v.row(
                written.apply {
                    layoutParams = spot(0, bulk = 1f)
                    accessibilityLiveRegion =
                        if (leavesAt > 0) View.ACCESSIBILITY_LIVE_REGION_NONE else View.ACCESSIBILITY_LIVE_REGION_POLITE
                }
            )
        f.background = v.rounded(if (v.col.dark) 0xFF3A3C44.toInt() else 0xFF22252D.toInt(), 25)
        f.setPadding(v.dp(20), v.dp(4), v.dp(8), v.dp(4))
        f.minimumHeight = v.dp(50)
        f.elevation = v.dp(8).toFloat()
        fun takeDown() {
            if (thinBar === f) {
                thinBar = null
                rootOf.removeView(f)
            }
        }
        for ((label, perform) in listOfNotNull(action, pushButton?.let { it to isDown })) f.addView(
            v.caption(label, 15, true, 0xFF8FBEFF.toInt()).apply {
                setPadding(v.dp(14), v.dp(11), v.dp(14), v.dp(11))
                background = v.tap(null, 99)
                accessibilityDelegate = Ui.PUSH
                setOnClickListener {
                    takeDown()
                    perform(this@Screen)
                }
            }
        )
        thinBar = f
        rootOf.addView(
            f,
            FrameLayout.LayoutParams(
                    if (resources.displayMetrics.widthPixels > v.dp(640)) v.dp(560) else FULL,
                    CORRECT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
                )
                .apply { v.dp(14).let { setMargins(it, it, it, borders[3] + v.dp(noticeSpace)) } },
        )
        cover()
        if (leavesAt <= 0) {
            THREAD.postDelayed(::takeDown, lasts)
            return
        }
        fun countDown() {
            if (thinBar !== f || isDestroyed) return
            val remaining = leavesAt - android.os.SystemClock.elapsedRealtime()
            if (remaining <= 0) {
                takeDown()
                return
            }
            val tell = Weight.joinUp(SendWait.departure(remaining) { t, x -> tr(t, x) }, caption)
            if (written.text.toString() != tell) written.text = tell
            THREAD.postDelayed(::countDown, 250)
        }
        countDown()
    }

    internal fun ask(heading: String, caption: String, yes: String, red: Boolean = false, perform: () -> Unit) {
        val f = Sheet(this, heading)
        f.body.addView(v.caption(caption, 15.5, hue = v.col.text2).apply { setLineSpacing(0f, 1.1f) })
        f.push(
            v.button(tr("Annulla"), false) { f.shut() },
            v.button(yes, red = red) {
                f.shut()
                perform()
            },
        )
        f.openUp()
    }

    /** A list of choices that rises from the bottom. */
    /** `top` goes above everything else; the function it receives closes the sheet. */
    internal fun choose(
        heading: String?,
        choices: List<Entry>,
        explain: String? = null,
        top: ((() -> Unit) -> View)? = null,
    ) {
        val f = Sheet(this, null)
        top?.let { f.body.addView(it { f.shut() }) }
        if (heading != null)
            f.body.addView(
                v.caption(heading, 13.5, true, v.col.muted).apply { setPadding(v.dp(12), v.dp(2), v.dp(12), v.dp(8)) }
            )
        if (explain != null)
            f.body.addView(
                v.caption(explain, 14, hue = v.col.muted).apply { setPadding(v.dp(12), 0, v.dp(12), v.dp(8)) }
            )
        for (x in choices) f.body.addView(
            v.row().apply {
                val shade = if (x.red) v.col.danger else v.col.caption
                if (x.glyph != 0)
                    addView(
                        v.figure(x.glyph, if (x.red) shade else x.shade.takeIf { it != 0 } ?: v.col.text2, 21).apply {
                            (layoutParams as LinearLayout.LayoutParams).marginEnd = v.dp(15)
                        }
                    )
                if (x.logo != 0)
                    addView(
                        ImageView(this@Screen).apply {
                            setImageResource(x.logo)
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        },
                        spot(v.dp(24), v.dp(24)).apply { marginEnd = v.dp(14) },
                    )
                val label = v.caption(x.label, 16.5, x.chosen || x.note != null, if (x.chosen) v.col.accent else shade)
                addView(
                    if (x.note == null) label else v.stack(0, label, v.caption(x.note, 13.5, hue = v.col.muted)),
                    spot(0, bulk = 1f),
                )
                if (x.chosen) addView(v.figure(R.drawable.i_done, v.col.accent, 19))
                minimumHeight = v.dp(52)
                setPadding(v.dp(12), v.dp(6), v.dp(12), v.dp(6))
                background = v.tap(null, 16)
                isSelected = x.chosen
                accessibilityDelegate = Ui.PUSH
                setOnClickListener {
                    f.shut()
                    x.perform()
                }
            }
        )
        f.openUp()
    }

    internal fun hideKeyboard() {
        currentFocus?.let {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .hideSoftInputFromWindow(it.windowToken, 0)
        }
    }

    internal fun chooseDay(current: java.time.LocalDate, done: (java.time.LocalDate) -> Unit) {
        openDialog =
            DatePickerDialog(
                    this,
                    { _, a, m, g -> done(java.time.LocalDate.of(a, m + 1, g)) },
                    current.year,
                    current.monthValue - 1,
                    current.dayOfMonth,
                )
                .also { it.show() }
    }

    internal fun chooseTime(current: java.time.LocalTime, done: (java.time.LocalTime) -> Unit) {
        openDialog =
            TimePickerDialog(
                    this,
                    { _, h, m -> done(java.time.LocalTime.of(h, m)) },
                    current.hour,
                    current.minute,
                    android.text.format.DateFormat.is24HourFormat(this),
                )
                .also { it.show() }
    }

    internal fun openInTheBrowser(u: String) =
        try {
            startActivity(
                android.content
                    .Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))
                    .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
            )
        } catch (e: android.content.ActivityNotFoundException) {
            notice(tr("Nessuna app per aprire questo collegamento"))
        }

    /** A link found in a mail: in the browser chosen in the settings, if there is one. */
    internal fun openLink(u: String) {
        if (!Browsers.open(this, u)) openInTheBrowser(u)
    }

    internal fun copyOut(s: String) {
        getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(android.content.ClipData.newPlainText("", s))
        notice(tr("Copiato"))
    }

    /** Back closes the open sheet first. */
    protected open fun back() = finish()

    @Deprecated("")
    final override fun onBackPressed() {
        val f = sheets.lastOrNull()
        if (f != null && !Lock.closed(this)) f.back() else back()
    }

    override fun onDestroy() {
        openDialog?.dismiss()
        super.onDestroy()
    }

    /** The top bar: back arrow, title, buttons. */
    @Suppress("DEPRECATION")
    internal fun bar(heading: String, vararg push: View) =
        v.row(
                v.glyph(R.drawable.i_back, tr("Indietro"), v.col.caption, v.col.surface) { onBackPressed() },
                v.caption(heading, 21, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f, side = v.dp(12)) },
                *push,
            )
            .apply {
                minimumHeight = v.dp(60)
                setPadding(v.dp(12), 0, v.dp(12), 0)
            }

    internal class Entry(
        val label: String,
        val glyph: Int = 0,
        val chosen: Boolean = false,
        val red: Boolean = false,
        val shade: Int = 0,
        /** Below the name. */
        val note: String? = null,
        /** In place of the icon, with its own colours. */
        val logo: Int = 0,
        val perform: () -> Unit,
    )

    internal class Said(
        val caption: String,
        val pushButton: String?,
        val action: Pair<String, (Screen) -> Unit>?,
        val leavesAt: Long,
        val perform: (Screen) -> Unit,
    )

    internal companion object {
        private const val VEIL = 90
        /** Those started and not stopped: the one in front, and what a see-through one leaves in sight. */
        private val onScreen = LinkedHashSet<Screen>()
        @Volatile var front = false
        /** There is a message left halfway. */
        @Volatile var toCompose = false

        fun busy() = front || toCompose

        /** The next screen to come to the front says it. */
        var toTell: Said? = null
        private var frontScreen = WeakReference<Screen>(null)
        val THREAD = Handler(Looper.getMainLooper())
        val THREADS = Executors.newCachedThreadPool()

        /** A line at the bottom of the screen in front, or of the next one. */
        fun say(
            caption: String,
            pushButton: String? = null,
            action: Pair<String, (Screen) -> Unit>? = null,
            leavesAt: Long = 0,
            perform: (Screen) -> Unit = {},
        ) {
            val s = frontScreen.get()
            if (front && s != null && !s.isFinishing && !s.isLeaving) s.notice(caption, pushButton, action, leavesAt, isDown = perform)
            else toTell = Said(caption, pushButton, action, leavesAt, perform)
        }

        fun news() {
            THREAD.post { if (front) frontScreen.get()?.newMail() }
        }
    }
}
