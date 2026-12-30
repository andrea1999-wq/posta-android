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

/** Ciò che hanno in comune tutte le schermate: barre, tema, blocco, lavori in sottofondo e messaggi in basso. */
abstract class Screen : Activity() {
    internal lateinit var v: Ui
    private lateinit var rootOf: FrameLayout
    /** Il contenuto della schermata, dentro i margini del sistema. */
    internal lateinit var inner: FrameLayout
    private lateinit var shutOne: LinearLayout
    private var thinBar: View? = null
    private val sheets = ArrayList<Sheet>()
    /** Sinistra, sopra, destra, sotto: barre del sistema, fotocamera e tastiera. */
    private var borders = intArrayOf(0, 0, 0, 0)
    /** Chi vuole arrivare fino in fondo allo schermo riceve quanto spazio lasciare lui. */
    internal var below: ((Int) -> Unit)? = null
    /** Quanto stanno in alto gli avvisi: sopra la barra, dove c'è. */
    protected open val noticeSpace get() = 14
    /** The widest the content gets, in dp, in the middle of a large window. 0: all of it. */
    protected open val widest get() = 0
    /** Una finestra del sistema (data, ora) aperta adesso. */
    internal var windowOf: Dialog? = null

    internal fun tr(keyName: String, vararg valuesOf: Any?) = Texts.of(this, keyName, *valuesOf)
    /** Da dire quando ci si sblocca. */
    protected open val motivo get() = tr("Apri Posta")
    /** Al server è arrivato qualcosa di nuovo, e questa schermata è davanti. */
    internal open fun newMail() {}
    /** Le azioni hanno cambiato i messaggi in memoria. */
    internal open fun repaint() {}
    internal fun folderName(f: Folder) = when (f.usage) {
        "inbox" -> tr("Posta in arrivo"); "sent" -> tr("Inviati"); "drafts" -> tr("Bozze"); "archive" -> tr("Archivio"); "junk" -> tr("Spam"); "trash" -> tr("Cestino")
        "all" -> tr("Tutti i messaggi"); "flagged" -> tr("Con la stella"); "snoozed" -> tr("Posticipati"); else -> f.label.ifEmpty { f.route }
    }

    /** Theme, colour, language, text and interface size this screen was opened with: changed in the settings, it is made again on return. */
    private var look: List<Any?> = emptyList()
    private fun lookNow(c: Context) = Store.of(c).let { listOf(it.getString("tema", null), it.getString("accento", null), it.getString("lingua", null), Store.sizeOf(c), Store.zoom(c), Store.rows(c)) }
    override fun attachBaseContext(c: Context) {
        super.attachBaseContext(c)
        val night = when (Themes.night(Store.of(c).getString("tema", null))) { false -> Configuration.UI_MODE_NIGHT_NO; true -> Configuration.UI_MODE_NIGHT_YES; null -> 0 }
        val sizeOf = Store.sizeOf(c); val zoom = Store.zoom(c); look = lookNow(c)
        if (night == 0 && sizeOf == 1f && zoom == 1f) return
        applyOverrideConfiguration(Configuration().apply { uiMode = night; if (sizeOf != 1f) fontScale = c.resources.configuration.fontScale * sizeOf; if (zoom != 1f) densityDpi = Math.round(c.resources.configuration.densityDpi * zoom) })
    }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        v = Ui(this)
        rootOf = FrameLayout(this); inner = FrameLayout(this)
        rootOf.setOnApplyWindowInsetsListener { _, i ->
            if (Build.VERSION.SDK_INT >= 30) { val m = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()); edges(m.left, m.top, m.right, m.bottom); WindowInsets.CONSUMED }
            else @Suppress("DEPRECATION") { edges(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom); i.consumeSystemWindowInsets() }
        }
        rootOf.addView(inner, FrameLayout.LayoutParams(FULL, FULL))
        shutOne = v.stack(24, v.figure(R.drawable.i_padlock, v.col.accent, 34), v.caption(tr("Posta è bloccata"), 24, true).apply { layoutParams = spot(CORRECT, above = v.dp(14)) }, v.button(tr("Sblocca"), glyph = R.drawable.i_fingerprint, perform = ::unlock).apply { layoutParams = spot(CORRECT, above = v.dp(16)) })
        shutOne.gravity = Gravity.CENTER
        shutOne.isClickable = true
        rootOf.addView(shutOne, FrameLayout.LayoutParams(FULL, FULL))
        setContentView(rootOf)
        bars()
        cover()
    }
    /** Il contenuto non finisce mai sotto le barre del sistema, la fotocamera o la tastiera. */
    private fun edges(s: Int, a: Int, d: Int, g: Int) {
        borders = intArrayOf(s, a, d, g)
        // La tastiera è ben più alta della barra dei gesti: lì sotto non si disegna mai.
        val upTo = below != null && g < v.dp(120)
        val room = if (widest == 0) 0 else maxOf(0, (resources.displayMetrics.widthPixels - s - d - v.dp(widest)) / 2)
        inner.setPadding(s + room, a, d + room, if (upTo) 0 else g); shutOne.setPadding(s, a, d, g); below?.invoke(if (upTo) g else 0)
        sheets.forEach { it.edges(borders) }
        (thinBar?.layoutParams as? FrameLayout.LayoutParams)?.let { it.bottomMargin = g + v.dp(noticeSpace); thinBar?.requestLayout() }
    }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); edges(borders[0], borders[1], borders[2], borders[3]) }
    internal fun reveal(x: View) {
        inner.removeAllViews(); inner.addView(x, FrameLayout.LayoutParams(FULL, FULL))
        edges(borders[0], borders[1], borders[2], borders[3]); cover()
    }
    internal fun putIn(f: Sheet) { hideKeyboard(); sheets += f; rootOf.addView(f.viewOf, rootOf.indexOfChild(shutOne), FrameLayout.LayoutParams(FULL, FULL)); f.edges(borders); cover() }
    internal fun takeAway(f: Sheet) { if (sheets.remove(f)) { hideKeyboard(); f.goDown { rootOf.removeView(f.viewOf) } } }
    internal fun closeSheets() = sheets.toList().forEach { it.shut() }
    internal val sheetIsOpen get() = sheets.isNotEmpty()

    @Suppress("DEPRECATION") private fun bars() {
        rootOf.setBackgroundColor(v.col.bottomOf); shutOne.setBackgroundColor(v.col.bottomOf)
        val lightOnes = !v.col.dark
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            val q = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (lightOnes) q else 0, q)
        } else window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            if (lightOnes) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        window.statusBarColor = Color.TRANSPARENT; window.navigationBarColor = Color.TRANSPARENT
    }

    /** Copre tutto finché chi ha in mano il telefono non dimostra di essere il proprietario. */
    private fun cover(): Boolean {
        val yes = Lock.closed(this)
        shutOne.visibility = if (yes) View.VISIBLE else View.GONE
        inner.visibility = if (yes) View.INVISIBLE else View.VISIBLE
        sheets.forEach { it.viewOf.visibility = inner.visibility }
        if (yes) windowOf?.dismiss()
        thinBar?.visibility = if (yes) View.INVISIBLE else View.VISIBLE
        return yes
    }
    private fun unlock() = Lock.ask(this, motivo, { cover() }, { cover() })
    override fun onStart() { super.onStart(); cover() }
    override fun onResume() {
        super.onResume()
        if (look != lookNow(this)) recreate()
        front = true; rightNow = WeakReference(this)
        Lock.hideAway(this)
        if (!cover()) Lock.inner() else if (Lock.byItself()) unlock()
        toTell?.let { d -> toTell = null; notice(d.caption, d.pushButton, d.moreOf, d.part, isDown = d.perform) }
    }
    /** Out of sight. The notices keep the app alive all day: what can be read again doesn't stay in memory meanwhile. */
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_UI_HIDDEN) Mail.lighter(applicationContext) }
    override fun onPause() { super.onPause(); front = false; Lock.outside(); if (isFinishing) hideKeyboard() }

    /** Fa `lavoro` in sottofondo e poi `fatto` qui, se la schermata c'è ancora. */
    internal fun <T> perform(job: () -> T, mistake: (Exception) -> Unit = ::slip, done: (T) -> Unit) = THREADS.execute {
        val r = try { Result.success(job()) } catch (e: Exception) { Result.failure(e) }
        THREAD.post { if (!isDestroyed) r.fold(done) { e -> if (e is Api.GoneOut) goneOut() else mistake(e as Exception) } }
    }
    internal fun slip(e: Exception) = notice(Api.explain(this, e))
    /** Il server non riconosce più l'accesso: si torna all'inizio, senza lasciare nulla in memoria. */
    internal fun goneOut() { Mail.forgetIt(this); startActivity(android.content.Intent(this, MainActivity::class.java).setAction("it.posta.app.NUOVO").addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)); if (this !is MainActivity) finish() }

    /** Una riga in basso, con un eventuale pulsante. */
    internal fun notice(caption: String, pushButton: String? = null, /** A second button, before the main one. */ moreOf: Pair<String, (Screen) -> Unit>? = null, /** When the message leaves (uptime): it counts down, with `testo` after, and stays until then. */ part: Long = 0, /** How long it stays, without a departure. */ lasts: Long = if (pushButton != null) 7000 else 4500, isDown: (Screen) -> Unit = {}) {
        thinBar?.let(rootOf::removeView)
        val written = v.caption(caption, 14.5, hue = Color.WHITE)
        val f = v.row(written.apply { layoutParams = spot(0, bulk = 1f); accessibilityLiveRegion = if (part > 0) View.ACCESSIBILITY_LIVE_REGION_NONE else View.ACCESSIBILITY_LIVE_REGION_POLITE })
        f.background = v.rounded(if (v.col.dark) 0xFF3A3C44.toInt() else 0xFF22252D.toInt(), 25); f.setPadding(v.dp(20), v.dp(4), v.dp(8), v.dp(4)); f.minimumHeight = v.dp(50); f.elevation = v.dp(8).toFloat()
        fun via() { if (thinBar === f) { thinBar = null; rootOf.removeView(f) } }
        for ((label, perform) in listOfNotNull(moreOf, pushButton?.let { it to isDown })) f.addView(v.caption(label, 15, true, 0xFF8FBEFF.toInt()).apply { setPadding(v.dp(14), v.dp(11), v.dp(14), v.dp(11)); background = v.tap(null, 99); accessibilityDelegate = Ui.PUSH; setOnClickListener { via(); perform(this@Screen) } })
        thinBar = f
        rootOf.addView(f, FrameLayout.LayoutParams(if (resources.displayMetrics.widthPixels > v.dp(640)) v.dp(560) else FULL, CORRECT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { v.dp(14).let { setMargins(it, it, it, borders[3] + v.dp(noticeSpace)) } })
        cover()
        if (part <= 0) { THREAD.postDelayed(::via, lasts); return }
        fun conta() { if (thinBar !== f || isDestroyed) return; val lacks = part - android.os.SystemClock.elapsedRealtime(); if (lacks <= 0) { via(); return }; val tell = Weight.joinUp(SendWait.departure(lacks) { t, x -> tr(t, x) }, caption); if (written.text.toString() != tell) written.text = tell; THREAD.postDelayed(::conta, 250) }
        conta()
    }
    internal fun ask(heading: String, caption: String, yes: String, redOne: Boolean = false, perform: () -> Unit) {
        val f = Sheet(this, heading)
        f.bodyOf.addView(v.caption(caption, 15.5, hue = v.col.text2).apply { setLineSpacing(0f, 1.1f) })
        f.push(v.button(tr("Annulla"), false) { f.shut() }, v.button(yes, redOne = redOne) { f.shut(); perform() })
        f.openUp()
    }
    /** Un elenco di scelte che sale dal basso. */
    /** `cima` goes above everything else; the function it receives closes the sheet. */
    internal fun choose(heading: String?, choices: List<Entry>, explain: String? = null, topOf: ((() -> Unit) -> View)? = null) {
        val f = Sheet(this, null)
        topOf?.let { f.bodyOf.addView(it { f.shut() }) }
        if (heading != null) f.bodyOf.addView(v.caption(heading, 13.5, true, v.col.muted).apply { setPadding(v.dp(12), v.dp(2), v.dp(12), v.dp(8)) })
        if (explain != null) f.bodyOf.addView(v.caption(explain, 14, hue = v.col.muted).apply { setPadding(v.dp(12), 0, v.dp(12), v.dp(8)) })
        for (x in choices) f.bodyOf.addView(v.row().apply {
            val shade = if (x.redOne) v.col.danger else v.col.caption
            if (x.glyph != 0) addView(v.figure(x.glyph, if (x.redOne) shade else x.shade.takeIf { it != 0 } ?: v.col.text2, 21).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = v.dp(15) })
            if (x.logo != 0) addView(ImageView(this@Screen).apply { setImageResource(x.logo); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, spot(v.dp(24), v.dp(24)).apply { marginEnd = v.dp(14) })
            val label = v.caption(x.label, 16.5, x.chosen || x.note != null, if (x.chosen) v.col.accent else shade)
            addView(if (x.note == null) label else v.stack(0, label, v.caption(x.note, 13.5, hue = v.col.muted)), spot(0, bulk = 1f))
            if (x.chosen) addView(v.figure(R.drawable.i_done, v.col.accent, 19))
            minimumHeight = v.dp(52); setPadding(v.dp(12), v.dp(6), v.dp(12), v.dp(6)); background = v.tap(null, 16); isSelected = x.chosen; accessibilityDelegate = Ui.PUSH
            setOnClickListener { f.shut(); x.perform() }
        })
        f.openUp()
    }
    internal fun hideKeyboard() { currentFocus?.let { getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) } }
    internal fun chooseDay(rightNow: java.time.LocalDate, done: (java.time.LocalDate) -> Unit) { windowOf = DatePickerDialog(this, { _, a, m, g -> done(java.time.LocalDate.of(a, m + 1, g)) }, rightNow.year, rightNow.monthValue - 1, rightNow.dayOfMonth).also { it.show() } }
    internal fun chooseNow(rightNow: java.time.LocalTime, done: (java.time.LocalTime) -> Unit) { windowOf = TimePickerDialog(this, { _, h, m -> done(java.time.LocalTime.of(h, m)) }, rightNow.hour, rightNow.minute, android.text.format.DateFormat.is24HourFormat(this)).also { it.show() } }
    internal fun openInTheBrowser(u: String) = try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u)).addCategory(android.content.Intent.CATEGORY_BROWSABLE)) } catch (e: android.content.ActivityNotFoundException) { notice(tr("Nessuna app per aprire questo collegamento")) }
    internal fun copyOut(s: String) { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", s)); notice(tr("Copiato")) }

    /** Indietro chiude prima il foglio aperto. */
    protected open fun back() = finish()
    @Deprecated("") final override fun onBackPressed() { val f = sheets.lastOrNull(); if (f != null && !Lock.closed(this)) f.back() else back() }
    override fun onDestroy() { windowOf?.dismiss(); super.onDestroy() }
    /** La barra in alto: freccia indietro, titolo, pulsanti. */
    @Suppress("DEPRECATION") internal fun bar(heading: String, vararg push: View) = v.row(v.glyph(R.drawable.i_back, tr("Indietro"), v.col.caption, v.col.surface) { onBackPressed() }, v.caption(heading, 21, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f, side = v.dp(12)) }, *push).apply { minimumHeight = v.dp(60); setPadding(v.dp(12), 0, v.dp(12), 0) }

    internal class Entry(val label: String, val glyph: Int = 0, val chosen: Boolean = false, val redOne: Boolean = false, val shade: Int = 0, /** Sotto il nome. */ val note: String? = null, /** Al posto dell'icona, con i suoi colori. */ val logo: Int = 0, val perform: () -> Unit)
    internal class Said(val caption: String, val pushButton: String?, val moreOf: Pair<String, (Screen) -> Unit>?, val part: Long, val perform: (Screen) -> Unit)
    internal companion object {
        @Volatile var front = false
        /** C'è un messaggio lasciato a metà. */
        @Volatile var toCompose = false
        fun busy() = front || toCompose
        /** Lo dice la prossima schermata che torna davanti. */
        var toTell: Said? = null
        private var rightNow = WeakReference<Screen>(null)
        val THREAD = Handler(Looper.getMainLooper())
        val THREADS = Executors.newCachedThreadPool()
        /** Una riga in basso sulla schermata che è davanti, o sulla prossima. */
        fun say(caption: String, pushButton: String? = null, moreOf: Pair<String, (Screen) -> Unit>? = null, part: Long = 0, perform: (Screen) -> Unit = {}) { val s = rightNow.get(); if (front && s != null && !s.isFinishing) s.notice(caption, pushButton, moreOf, part, isDown = perform) else toTell = Said(caption, pushButton, moreOf, part, perform) }
        fun news() { THREAD.post { if (front) rightNow.get()?.newMail() } }
    }
}
