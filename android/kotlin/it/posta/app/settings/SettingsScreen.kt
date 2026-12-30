package it.posta.app

import android.Manifest
import android.animation.ValueAnimator
import android.app.NotificationManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.content.res.Configuration
import android.os.*
import android.provider.Settings
import android.text.*
import android.view.*
import android.widget.*
import org.json.JSONObject

/** Le impostazioni di Posta (valgono ovunque), quelle di questo telefono e il server a cui collegarsi. Stesse sezioni del web (`Sections.kt`). */
class SettingsScreen : Screen() {
    override val widest get() = 840
    override val motivo get() = tr("Impostazioni di Posta")
    private lateinit var bodyOf: LinearLayout; private lateinit var scrolls: ScrollView; private lateinit var tabs: FrameLayout; private lateinit var pages: FrameLayout
    private var tab = 0
    /** Certificato mostrato e in attesa di conferma, solo per quell'indirizzo. */
    private var seenFor: String? = null; private var viewKey: String? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        tab = b?.getInt("scheda") ?: intent.getIntExtra("scheda", 0)
        val firstOne = Store.base(this) == null
        bodyOf = v.stack(0); tabs = FrameLayout(this)
        scrolls = ScrollView(this).apply { sideBar(v); clipToPadding = false; addView(bodyOf) }
        pages = SidePages(this, scrolls, { way -> beside(way)?.let(::hintOf) }) { way, far -> beside(way)?.let { go(it.id, far) } }
        below = { g -> scrolls.setPadding(v.dp(16), v.dp(4), v.dp(16), g + v.dp(16)) }
        val head = v.row(v.caption(if (firstOne) tr("Collega il tuo server") else tr("Impostazioni"), 21, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }).apply { setPadding(v.dp(22), v.dp(12), v.dp(16), v.dp(10)); minimumHeight = v.dp(64) }
        if (!firstOne) head.addView(v.glyph(R.drawable.i_close, tr("Chiudi"), bottomOf = v.col.veil) { back() })
        reveal(v.stack(0, head, tabs, pages.apply { layoutParams = spot(FULL, 0, 1f) }))
        redraw()
        if (Mail.io == null && Store.signIn(this) != null) perform({ Api.obj(this, "GET", "/api/me") }) { Mail.io = it; redraw() }
    }
    private val manager get() = Mail.io?.optBoolean("manager") == true
    /** The sign-ins the manager hasn't turned on yet. */
    private val lacking get() = if (manager) FromTheSite.NAMES.keys.filter { it !in Mail.signIns } else emptyList()
    /** An access was turned on or off: the notices follow. */
    internal fun signInsChanged() { tabs.tag = null; tabCards() }
    private var fileRead: ((String) -> Unit)? = null
    /** Lets one choose a small text file, and reads it. */
    internal fun chooseFile(done: (String) -> Unit) { fileRead = done; startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 7) }
    private var picked: ((Uri) -> Unit)? = null
    /** A file chosen or made with the pages of Android. */
    internal fun pick(i: Intent, done: (Uri) -> Unit) { picked = done; try { @Suppress("DEPRECATION") startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), 9) } catch (e: android.content.ActivityNotFoundException) { notice(tr("Questo telefono non lascia scegliere i file.")) } }
    @Deprecated("") override fun onActivityResult(which: Int, outcome: Int, i: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(which, outcome, i)
        val u = i?.data
        if (which == 9) { val f = picked; picked = null; if (outcome == RESULT_OK && u != null) f?.invoke(u); return }
        if (which == 8) { if (outcome == RESULT_OK && u != null) try { Downloads.place(this, u); redraw() } catch (e: SecurityException) { notice(tr("Non posso scrivere in quella cartella.")) }; return }
        val f = fileRead; fileRead = null
        if (which == 7 && u != null && f != null) perform({ contentResolver.openInputStream(u)!!.use { x -> val b = ByteArray(65_536); var n = 0; while (n < b.size) { val k = x.read(b, n, b.size - n); if (k < 0) break; n += k }; String(b, 0, n) } }) { f(it) }
    }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putInt("scheda", tab) }
    /** Permessi e batteria si cambiano fuori da qui: al ritorno si rilegge. */
    override fun onResume() { super.onResume(); if (which == "notifiche" || which == "firme") redraw() }

    private val withPassword get() = Mail.io?.optBoolean("hasPassword") == true
    /** The sections there are for whoever signed in. */
    private val here get() = Sections.ALL.filter { it.id != "assistenti" || withPassword }.filter { it.id != "calendario" || Reminders.alerts != null }.filter { it.id != "firme" || Signatures.known }.filter { it.id != "risposte" || Waiting.known }.filter { it.id != "trasferimenti" || Mail.knows("1.26", "0.40") }.filter { it.id != "utenti" || manager && Mail.io?.has("role") == true }
    /** The section after (1) or before (-1) this one: none at the ends, or while it isn't known yet which there are. */
    private fun beside(way: Int) = if (Mail.io == null || tabs.visibility != View.VISIBLE) null else here.let { l -> l.getOrNull(l.indexOfFirst { it.id == which } + way) }
    /** What is seen behind the page while the finger pushes it away: where it leads. */
    private fun hintOf(x: Section): View = v.stack(14, v.sectionIcon(ICONS.getValue(x.id), x.hue, 46), v.caption(tr(x.label), 13.5, true, Sections.mix(x.hue, v.col.caption, .62f)).apply { gravity = Gravity.CENTER; maxWidth = v.dp(112); layoutParams = spot(CORRECT, above = v.dp(8)) }).apply { gravity = Gravity.CENTER_HORIZONTAL }
    private fun tabCards() {
        val tick = "$withPassword $manager ${here.size} ${Mail.io?.has("role")} ${lacking.size}"
        if (tabs.childCount > 0 && tabs.tag == tick) return
        val from = tabs.getChildAt(0)?.scrollX ?: 0; tabs.tag = tick; tabs.removeAllViews()
        val here = this.here
        if (here.none { it.id == which }) tab = 0
        tabs.addView(v.sectionStrip(here.map { x -> SectionTab(tr(x.label), ICONS.getValue(x.id), x.hue, x.id == "accessi" && lacking.isNotEmpty()) }, here.indexOfFirst { it.id == which }, tr("Da configurare"), from) { go(here[it].id) })
    }
    private val section get() = Sections.ALL.getOrElse(tab) { Sections.ALL[0] }
    private val which get() = section.id
    /** To another section: the page being left slides away while the new one comes in from the side of the one chosen. `far`: how much a finger has already moved it. */
    private fun go(q: String, far: Float = 0f) {
        val to = Sections.at(q); if (to == tab) return
        val way = Sections.way(tab, to); val wide = scrolls.width.toFloat()
        val leaving = if (wide > 0 && scrolls.height > 0 && ValueAnimator.areAnimatorsEnabled()) ImageView(this).apply {
            setImageBitmap(Bitmap.createBitmap(scrolls.width, scrolls.height, Bitmap.Config.ARGB_8888).also { b -> scrolls.draw(Canvas(b).apply { translate(0f, -scrolls.scrollY.toFloat()) }) })
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        } else null
        tab = to; tabs.tag = null; scrolls.scrollTo(0, 0); redraw()
        for (i in pages.childCount - 1 downTo 1) pages.removeViewAt(i)
        if (leaving == null) { scrolls.translationX = 0f; return }
        pages.addView(leaving, FrameLayout.LayoutParams(FULL, FULL))
        fun slide(x: View) = x.animate().setDuration(280).setInterpolator(Motion.CURVE)
        leaving.translationX = far; scrolls.translationX = far + way * wide; slide(scrolls).translationX(0f)
        slide(leaving).translationX(-way * wide).withEndAction { pages.removeView(leaving) }
    }
    /** A small picture of the menu with the shared entries above or below the mailboxes: touching it chooses it. */
    private fun menuPreview(below: Boolean): View {
        val chosenOne = Store.menuBelow(this) == below; val label = if (below) tr("Sotto le caselle") else tr("Sopra le caselle")
        fun una(i: Int, t: String, shade: Int) = v.row(v.figure(i, shade, 12), v.caption(t, 10.5, hue = shade, rows = 1).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(6) } }).apply { minimumHeight = v.dp(19) }
        val shared = v.stack(0, una(R.drawable.i_all, tr("Tutte le caselle"), v.col.accent), una(R.drawable.i_star, tr("Contrassegnate"), v.col.accent), una(R.drawable.i_calendar, tr("Calendario"), v.col.accent)).apply { background = v.rounded(v.col.active, 8); setPadding(v.dp(6), v.dp(3), v.dp(4), v.dp(3)) }
        val mailboxes = v.stack(0).apply { setPadding(v.dp(6), v.dp(4), v.dp(4), v.dp(4)) }
        for (n in Mail.mailboxes.take(2).map { it.label.ifBlank { it.email } }.ifEmpty { listOf(tr("Casella")) }) mailboxes.addView(una(R.drawable.i_unread, n, v.col.text2))
        val mini = (if (below) v.stack(0, mailboxes, shared) else v.stack(0, shared, mailboxes)).apply { background = v.rounded(v.col.surface, 10, v.col.border); v.dp(7).let { setPadding(it, it, it, it) }; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        return v.stack(0, mini, v.caption(label, 13, chosenOne, if (chosenOne) v.col.accent else v.col.caption, 1).apply { gravity = android.view.Gravity.CENTER; layoutParams = spot(above = v.dp(8)) }).apply {
            background = v.tap(v.rounded(if (chosenOne) v.col.active else v.col.surface2, 16), 16); v.dp(9).let { setPadding(it, it, it, it) }; layoutParams = spot(0, bulk = 1f); isSelected = chosenOne; contentDescription = label; accessibilityDelegate = Ui.PUSH
            setOnClickListener { Store.of(context).edit().putBoolean("menuSotto", below).commit(); redraw() }
        }
    }
    private fun redraw() {
        bodyOf.removeAllViews(); v.labels = null
        // Senza essere entrati c'è solo il collegamento al server.
        if (Store.base(this) == null || Store.signIn(this) == null) { tabs.visibility = View.GONE; server(); info(); return }
        tabs.visibility = View.VISIBLE
        // Which tabs there are is known only once the server has said who we are.
        if (Mail.io == null) { bodyOf.addView(v.spin()); if (which !in listOf("assistenti", "utenti")) tabCards(); return }
        tabCards()
        v.labels = Sections.mix(section.hue, v.col.caption, .62f)
        bodyOf.addView(v.sectionHead(tr(section.label), if (which == "accessi" && !manager) tr("La versione che hai e come aggiornarla") else tr(section.about), ICONS.getValue(which), section.hue))
        if (lacking.isNotEmpty() && which != "accessi") bodyOf.addView(v.note(R.drawable.i_warning, if (lacking.size > 1) tr("L'accesso dal sito di Google e Microsoft non è ancora configurato.") else tr("L'accesso dal sito di {0} non è ancora configurato.", FromTheSite.NAMES[lacking[0]]), v.button(tr("Configura"), false, tall = 38) { go("accessi") }, hue = v.col.notificationOf, bottomOf = v.col.veiled(v.col.notificationOf, .14f)))
        when (which) { "aspetto" -> look(); "elenco" -> listLook(); "lettura" -> reading(); "scrittura" -> writing(); "filtri" -> filters(); "notifiche" -> notifications(); "sicurezza" -> { protection(); if (withPassword) Security(this, bodyOf); server(); outbox() }; "calendario" -> CalendarSettings(this, bodyOf); "firme" -> SignatureSettings(this, bodyOf); "risposte" -> Replies(this, bodyOf); "trasferimenti" -> { TransferSettings(this, bodyOf); if (Waiting.known) SettingsFile(this, bodyOf) }; "assistenti" -> Assistants(this, bodyOf); "utenti" -> Users(this, bodyOf, section.hue); else -> { info(); if (manager) ServerSignIns(this, bodyOf) } }
    }
    private fun boxOf(vararg x: View) = v.tab(*x).also(bodyOf::addView)
    /** Un campo con il valore di adesso; toccandolo si sceglie. */
    private fun amid(label: String, keyName: String, choices: List<Pair<Any, String>>, after: () -> Unit = {}): Array<View> {
        fun rightNow() = Mail.prefs.opt(keyName) ?: JSONObject.NULL
        fun said() = choices.find { it.first == rightNow() }?.second ?: rightNow().toString()
        return arrayOf(v.labelOf(label), v.dropdown(said(), label) { t -> choose(label, choices.map { (k, n) -> Entry(n, chosen = k == rightNow()) { Preferences.change(this, keyName, k) { t.text = said(); after() } } }) })
    }
    private fun yes(label: String, keyName: String, help: String? = null, after: () -> Unit = {}): Array<View> {
        lateinit var s: Remover
        s = v.chosen(label, Mail.prefs.optBoolean(keyName)) { newer -> if (newer != Mail.prefs.optBoolean(keyName)) { s.isEnabled = false; save(keyName, newer, { s.isEnabled = true; after() }) { s.isEnabled = true; s.isChecked = !newer } } }
        return listOfNotNull(s, help?.let(v::explain)).toTypedArray()
    }
    private fun save(keyName: String, amount: Any, done: () -> Unit, no: () -> Unit) {
        val newOnes = JSONObject(Mail.prefs.toString()).put(keyName, amount)
        perform({ Api.obj(this, "PUT", "/api/preferences", newOnes) }, { e -> no(); slip(e) }) { Mail.io?.put("preferences", newOnes); done() }
    }

    // ---- aspetto --------------------------------------------------------------------------------------

    private fun look() {
        val redo = { if (MainActivity.follow(this)) recreate() }
        boxOf(v.labelOf(tr("Tema")), v.themes(listOf(Triple("system", tr("Automatico"), null)) + Themes.ALL.map { (k, t) -> Triple(k, tr(t.label), t) }, Mail.prefs.optString("theme").ifEmpty { "system" }) { k -> Preferences.change(this, "theme", k, redo) })
        boxOf(v.labelOf(tr("Colore")), v.dots(Colors.TINTS.map { it.key to it.value.first.toInt() }, Mail.prefs.optString("accent").ifEmpty { "blue" }) { k -> Preferences.change(this, "accent", k, redo) })
        boxOf(v.labelOf(tr("Dimensione del testo")), v.segmenti(listOf(tr("Piccolo"), tr("Normale"), tr("Grande"), tr("Massimo")), maxOf(0, Store.SIZES.indexOf(Store.sizeOf(this)))) { Store.of(this).edit().putFloat("dimensione", Store.SIZES[it]).commit(); recreate() }, v.explain(tr("Vale per tutte le schermate e i messaggi, solo su questo dispositivo.")))
        scaleOf()
        boxOf(*amid(tr("Lingua"), "language", listOf(JSONObject.NULL to tr("Come il dispositivo"), "it" to "Italiano", "en" to "English", "de" to "Deutsch"), redo))
    }
    private fun listLook() {
        rows()
        boxOf(*yes(tr("Foto dei mittenti"), "contactPhotos", tr("Il server le cerca su Gravatar, Libravatar, DuckDuckGo o sul sito del mittente: quei servizi vedono di chi si chiede la foto, mai il tuo indirizzo IP. Spenta, si vedono le iniziali.")))
        boxOf(*amid(tr("Messaggi per pagina"), "pageSize", listOf(25, 50, 100).map { it to it.toString() }))
        val gestures = listOf("none" to tr("Niente"), "archive" to tr("Archivia"), "delete" to tr("Elimina"), "toggleRead" to tr("Letto / da leggere"), "toggleFlag" to tr("Contrassegna"), "snooze" to tr("Posticipa a domani"))
        boxOf(*amid(tr("Scorri a destra"), "swipeRight", gestures), v.stack(0).apply { layoutParams = spot(1, v.dp(14)) }, *amid(tr("Scorri a sinistra"), "swipeLeft", gestures))
        boxOf(v.labelOf(tr("Menu")), v.row(menuPreview(false), menuPreview(true).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(10) }), v.explain(tr("Dove stanno Tutte le caselle, Contrassegnate e le altre voci comuni, solo su questo dispositivo.")),
            v.chosen(tr("Apri il menu scorrendo verso destra"), Store.menuGesture(this)) { yes -> Store.of(this).edit().putBoolean("menuGesto", yes).commit() }.apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = v.dp(10) }, v.explain(tr("Sull'elenco dei messaggi, da sinistra verso destra. Prende il posto dell'azione «Scorri a destra», solo su questo dispositivo.")))
    }
    /** Preview lines in the list, with a made-up message that grows and shrinks with the choice. */
    private fun rows() {
        val caption = v.caption(tr("Ciao, ti scrivo per la cena di sabato: pensavo di trovarci alle otto da me, così abbiamo tempo di cucinare insieme. Porta pure chi vuoi, basta che me lo dici entro venerdì. Se preferisci un altro giorno va bene lo stesso, per esempio domenica a pranzo. Fammi sapere anche se c’è qualcosa che non mangi."), 14.5, hue = v.col.muted).apply { setLineSpacing(0f, 1.06f); ellipsize = TextUtils.TruncateAt.END }
        fun reveal(n: Int) { caption.visibility = if (n == 0) View.GONE else View.VISIBLE; caption.maxLines = maxOf(1, n) }
        reveal(Store.rows(this))
        val tryOut = v.stack(12, v.row(v.caption("Anna Rossi", 16.5, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }, v.caption("09:41", 13.5, hue = v.col.muted)), v.caption(tr("Cena di sabato"), 15, rows = 1), caption)
            .apply { background = v.rounded(v.col.surface2, 16); layoutParams = spot(above = v.dp(10)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        boxOf(v.labelOf(tr("Righe di anteprima nell'elenco")), v.segmenti((0..Store.ROWS_MAX).map { if (it == 0) tr("Nessuna") else it.toString() }, Store.rows(this)) { Store.of(this).edit().putInt("righe", it).commit(); reveal(it) }, tryOut, v.explain(tr("Quanto testo di ogni mail si vede sotto l'oggetto, solo su questo dispositivo.")))
    }
    /** Size of the whole interface: the sample changes while the finger moves, the rest only when asked. */
    private fun scaleOf() {
        val rightNow = Math.round(Store.zoom(this) * 100); var chosen = rightNow; val percent = v.caption("", 14, true, v.col.accent)
        val real = resources.configuration; val points = real.densityDpi * 100f / rightNow; val tryOut = FrameLayout(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS; layoutParams = spot(below = v.dp(10)) }
        fun keep(n: Int) { Store.of(this).edit().putInt("scala", n).commit(); recreate() }
        val uses = v.button(tr("Usa questa dimensione"), tall = 42) { keep(chosen) }.apply { layoutParams = spot(CORRECT, above = v.dp(4)) }
        fun reveal() {
            percent.text = "$chosen%"; uses.visibility = if (chosen == rightNow) View.GONE else View.VISIBLE
            tryOut.removeAllViews(); tryOut.addView(preview(Ui(createConfigurationContext(Configuration(real).apply { densityDpi = Math.round(points * chosen / 100) }))))
        }
        val bar = SeekBar(this).apply {
            max = (Store.ZOOM_MAX - Store.ZOOM_MIN) / Store.ZOOM_PACE; progress = (rightNow - Store.ZOOM_MIN) / Store.ZOOM_PACE; contentDescription = tr("Dimensione dell'interfaccia"); progressTintList = android.content.res.ColorStateList.valueOf(v.col.accent); thumbTintList = progressTintList; layoutParams = spot(FULL, v.dp(44))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(x: SeekBar?, p: Int, from: Boolean) { chosen = Store.ZOOM_MIN + p * Store.ZOOM_PACE; reveal() }; override fun onStartTrackingTouch(x: SeekBar?) {}; override fun onStopTrackingTouch(x: SeekBar?) {} })
        }
        reveal()
        val c = boxOf(v.row(v.labelOf(tr("Dimensione dell'interfaccia")).apply { layoutParams = spot(0, bulk = 1f) }, percent), bar, tryOut, uses)
        if (rightNow != 100) c.addView(v.button(tr("Torna alla dimensione normale"), false, tall = 42) { keep(100) }.apply { layoutParams = spot(CORRECT, above = v.dp(8)) })
        c.addView(v.explain(tr("Rimpicciolisce o ingrandisce tutto insieme: icone, spazi e testo. Solo su questo dispositivo.")))
    }
    /** A made-up row of the list with two buttons, drawn at the size of `p`. */
    private fun preview(p: Ui) = p.stack(12,
        p.row(p.caption("A", 17, true, android.graphics.Color.WHITE).apply { gravity = android.view.Gravity.CENTER; background = p.rounded(p.col.full, 99); layoutParams = spot(p.dp(42), p.dp(42)) },
            p.stack(0, p.row(p.caption("Anna Rossi", 16, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }, p.caption("09:41", 13, hue = p.col.muted)), p.caption(tr("Posta nuova"), 15, rows = 1), p.caption(tr("Mittente, oggetto e inizio del messaggio"), 14, hue = p.col.muted, rows = 1)).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = p.dp(12) } }),
        p.row(p.button(tr("Rispondi"), tall = 40) {}.apply { isClickable = false; layoutParams = spot(CORRECT) }, p.glyph(R.drawable.i_archive, "", bottomOf = p.col.veil) {}.apply { isClickable = false; (layoutParams as LinearLayout.LayoutParams).marginStart = p.dp(8) }).apply { layoutParams = spot(above = p.dp(10)) }
    ).apply { background = p.rounded(p.col.surface2, 16) }
    private fun info() {
        val news = v.explain("").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; visibility = View.GONE }
        boxOf(v.caption("Posta " + Store.version(this), 16, true).apply { layoutParams = spot(below = v.dp(10)) }, v.button(tr("Cerca aggiornamenti"), false, tall = 42) { news.visibility = View.VISIBLE; news.text = tr("Cerco…"); Update.search(this) { t -> runOnUiThread { news.text = t } } }.apply { layoutParams = spot(CORRECT); setOnLongClickListener { fromWhere(); true } }, news,
            *(if (!Update.canAlone) emptyArray<View>() else arrayOf<View>(v.chosen(tr("Aggiorna da sola"), Store.updatesAlone(this)) { yes -> Store.of(this).edit().putBoolean("aggiornaSola", yes).commit() }.apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = v.dp(10) }, v.explain(tr("Con il Wi-Fi, quando non stai usando Posta. La prima volta Android può chiedere conferma.")))))
    }

    /** Holding "Check for updates": another repo, and the token if it is private. */
    private fun fromWhere() {
        val f = Sheet(this, tr("Da dove si aggiorna"))
        val plain = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val repo = v.inputField("", plain or android.text.InputType.TYPE_TEXT_VARIATION_URI).apply { setText(Update.place(this@SettingsScreen)); isSingleLine = true; contentDescription = tr("Repo su GitHub") }
        val ticket = v.inputField(tr("Solo se la repo è privata"), plain or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD).apply { setText(Store.tokenGitHub(this@SettingsScreen) ?: ""); isSingleLine = true; contentDescription = tr("Token di GitHub") }
        f.bodyOf.addView(v.tab(v.labelOf(tr("Repo su GitHub")), repo, v.labelOf(tr("Token di GitHub")).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = v.dp(16) }, ticket, v.explain(tr("Creane uno che legge soltanto quella repo (Contents: Read-only). Resta su questo telefono e va solo a GitHub.")).apply { layoutParams = spot(above = v.dp(8)) }))
        f.bodyOf.addView(v.explain(tr("Da qualunque parte arrivino, si installano solo versioni firmate con la chiave di questa app.")).apply { layoutParams = spot(above = v.dp(12)) })
        val outcome = v.caption("", 14.5, true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; visibility = View.GONE; layoutParams = spot(above = v.dp(12)) }; f.bodyOf.addView(outcome)
        fun iSay(t: String) { outcome.text = t; outcome.visibility = View.VISIBLE }
        /** What is typed, if it makes sense: the repo (null: ours) and the token. */
        fun typed(): Pair<String?, String?>? {
            val t = repo.text.toString().trim(); val r = UpdatePackage.repo(t); val g = ticket.text.toString().trim()
            if (t.isNotEmpty() && r == null) { iSay(tr("Questa non è una repo di GitHub.")); return null }
            if (!g.matches(Regex("[A-Za-z0-9_]*"))) { iSay(tr("Questo non sembra un token di GitHub.")); return null }
            hideKeyboard(); return r.takeIf { it != UpdatePackage.repo(Channel.BASE) } to g.ifEmpty { null }
        }
        // Only the answer to the last try is shown.
        var turn = 0
        f.push(v.button(tr("Prova"), false) { typed()?.let { (r, g) -> val n = ++turn; iSay(tr("Provo…")); Update.sample(this, r, g) { t -> runOnUiThread { if (n == turn) iSay(t) } } } },
            v.button(tr("Salva")) { typed()?.let { (r, g) -> Store.fromWhere(this, r, g); f.shut(); notice(tr("Salvato")) } })
        f.openUp()
    }

    // ---- posta ----------------------------------------------------------------------------------------

    private fun reading() {
        val p = Mail.prefs; val readAgain = { Mail.forget(this) }
        boxOf(*yes(tr("Segna come letti i messaggi aperti"), "markReadOnOpen"))
        // Un server non ancora aggiornato può non averle.
        if (p.has("alwaysShowImages")) boxOf(*yes(tr("Mostra sempre le immagini"), "alwaysShowImages", tr("Le immagini esterne si vedono appena apri un messaggio, senza chiedere. Restano bloccate nello spam, nel cestino e quando il mittente sembra falso. Le scarica il server, ma chi scrive può capire che hai aperto il messaggio.")) { readAgain(); redraw() })
        if (p.optBoolean("alwaysShowImages") && p.has("imagesEverywhere")) boxOf(*yes(tr("Per tutte le mail, senza eccezioni"), "imagesEverywhere", tr("Anche nello spam, nel cestino e quando il mittente sembra falso. Chi manda spam può capire che il tuo indirizzo è attivo. I pixel di tracciamento restano bloccati, se lo hai scelto qui sotto.")) { readAgain(); redraw() })
        if (!p.optBoolean("alwaysShowImages")) bodyOf.addView(domains())
        if (p.has("blockTrackers")) boxOf(*yes(tr("Blocca i pixel di tracciamento degli altri"), "blockTrackers", tr("Le immagini invisibili di Amazon, Google, Mailchimp e simili non si scaricano mai, nemmeno quando mostri le immagini o le permetti a un dominio. Il messaggio aperto ti avvisa se ce n'è uno.")) { readAgain(); redraw() })
        if (p.optBoolean("blockTrackers")) bodyOf.addView(grants())
        if (Mail.knows("1.25", "0.40")) bodyOf.addView(OfflineSettings(this).viewOf)
        downloads()
    }
    private fun writing() {
        val p = Mail.prefs
        if (!Signatures.known) bodyOf.addView(signatures())
        val waits = (listOf(0, 5, 10, 20, 30, 40, 50, 60, 120, 300, 600) + p.optInt("undoSendSeconds", 10)).distinct().sorted()
        boxOf(*amid(tr("Dopo “Invia” aspetta"), "undoSendSeconds", waits.map { it to waitName(it) }), v.explain(tr("Finché non parte puoi fermare il messaggio con “Annulla” o da “In uscita”. Parte anche se chiudi Posta.")))
        if (p.has("askTracking")) boxOf(*yes(tr("“Invia” chiede del pixel di lettura"), "askTracking", tr("Se è spento il messaggio parte subito, senza pixel. Per metterlo c’è l’occhio in basso, accanto ad “Allega file”.")))
        bodyOf.addView(BigFiles(this).settingsOf())
    }
    private fun filters() {
        val p = Mail.prefs
        boxOf(*yes(tr("Posta smart"), "smartInbox", tr("Divide la posta nuova in Persone, Notifiche e Newsletter. Il gruppo di un mittente si corregge dal messaggio aperto.")))
        val topicList = v.stack(0); bodyOf.addView(topicList); Categories(this, topicList)
        val ruleList = v.stack(0); bodyOf.addView(ruleList); StarRules(this, ruleList)
        // From the starred list one comes here for the rules.
        for ((which, x0) in listOf("regole" to ruleList, "categorie" to topicList)) if (intent.getBooleanExtra(which, false)) { intent.removeExtra(which); x0.addOnLayoutChangeListener(object : View.OnLayoutChangeListener { override fun onLayoutChange(x: View, a: Int, b: Int, c: Int, d: Int, e: Int, f: Int, g: Int, h: Int) { if (d - b > 0) { x.removeOnLayoutChangeListener(this); scrolls.post { scrolls.scrollTo(0, x.top) } } } }) }
        if (p.has("spamFilter")) bodyOf.addView(spam())
    }
    /** L'avviso "Sembra spam" e ciò che il filtro ha imparato. */
    /** Where attachments go and which open by themselves: on this phone only. */
    private fun downloads() {
        fun change(u: android.net.Uri?) { Downloads.place(this, u); redraw() }
        fun ask() = try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 8) } catch (e: android.content.ActivityNotFoundException) { notice(tr("Questo telefono non lascia scegliere la cartella.")) }
        val chosen = Downloads.place(this) != null
        boxOf(*listOfNotNull(v.labelOf(tr("Salva gli allegati in")), v.dropdown(Downloads.placeName(this), tr("Salva gli allegati in")) { ask() }, if (chosen) v.button(tr("Torna a Download"), false, tall = 42) { change(null) }.apply { layoutParams = spot(CORRECT, above = v.dp(10)) } else null,
            v.explain(tr("Solo su questo telefono. “Scarica tutti” ci crea una cartella con l’oggetto della mail."))).toTypedArray())
        boxOf(v.chosen(tr("Leggi i PDF dentro Posta"), Store.pdfInside(this)) { Store.pdfInside(this, it) }, v.explain(tr("Spento, un tocco li scarica e si aprono con l’app del telefono. Il lettore si carica solo quando apri un PDF. Solo su questo telefono.")))
        fun yes(k: Downloads.Kind, label: String) = v.chosen(label, Downloads.opens(this, k)) { Downloads.opens(this, k, it) }
        boxOf(v.labelOf(tr("Apri da soli, appena scaricati")), yes(Downloads.Kind.PDF, "PDF"), yes(Downloads.Kind.OFFICE, tr("Word, Excel, PowerPoint, Visio e simili")), yes(Downloads.Kind.PROGRAMS, tr("Programmi e app")), yes(Downloads.Kind.ARCHIVES, tr("Archivi (.zip, .rar e simili)")),
            v.explain(tr("Si aprono con l’app predefinita del telefono. Lascia spenti i programmi se non sei sicuro: un allegato può essere pericoloso. Dallo spam non si apre mai niente da solo.")))
    }

    private fun spam(): View {
        val c = v.tab(*yes(tr("Avvisami se un messaggio sembra spam"), "spamFilter", tr("Impara da ciò che segni con “È spam” e “Non è spam”. Il messaggio resta in arrivo: decidi tu. Tutto avviene sul tuo server, che non conserva le parole ma solo impronte illeggibili.")) { Mail.forget(this); redraw() })
        if (!Mail.prefs.optBoolean("spamFilter")) return c
        val howMany = v.explain(""); lateinit var learn: TextView; lateinit var forget: TextView
        fun reveal(j: JSONObject) {
            val s = j.optInt("spam"); val b = j.optInt("ham")
            howMany.text = (listOf(tr("Messaggi imparati: {0} di spam, {1} buoni. Per riconoscere le parole ne servono almeno 10 e 10.", s, b)) + j.optJSONArray("errors").subjects().map { it.optString("error") }).joinToString(" ")
            forget.visibility = if (s + b > 0) View.VISIBLE else View.GONE
        }
        fun call(how: String, via: String) {
            learn.isEnabled = false; forget.isEnabled = false; learn.text = tr("Un momento…")
            fun ready() { learn.isEnabled = true; forget.isEnabled = true; learn.text = tr("Impara dalla posta che ho già") }
            perform({ Api.obj(this, how, via, timeSpan = 120_000) }, { e -> ready(); slip(e) }) { j -> ready(); reveal(j); Mail.forget(this) }
        }
        learn = v.button(tr("Impara dalla posta che ho già"), false, tall = 42) { call("POST", "/api/spam/learn") }.apply { layoutParams = spot(CORRECT, above = v.dp(10)) }
        forget = v.button(tr("Dimentica tutto"), false, bare = true, tall = 42) { ask(tr("Dimentica tutto"), tr("Dimenticare tutto quello che il filtro ha imparato?"), tr("Dimentica tutto"), true) { call("DELETE", "/api/spam") } }.apply { layoutParams = spot(CORRECT, above = v.dp(4)); visibility = View.GONE }
        c.addView(learn); c.addView(forget); c.addView(howMany)
        perform({ Api.obj(this, "GET", "/api/spam") }, { }) { reveal(it) }
        return c
    }
    private fun waitName(n: Int) = when { n == 0 -> tr("Non aspettare: parte subito"); n < 60 -> tr("{0} secondi", n); n == 60 -> tr("1 minuto"); else -> tr("{0} minuti", n / 60) }

    /** La firma di tutte le caselle e, per chi ne ha più di una, quelle diverse. */
    private fun signatures(): View {
        val c = v.tab(v.labelOf(tr("Firma"))); val inner = v.stack(0); var mailbox: String? = null
        fun its() = Mail.prefs.optJSONObject("signatures") ?: JSONObject()
        fun label(id: String?) = if (id == null) tr("Tutte le caselle") else (Mail.mailboxes.find { it.id == id }?.label ?: "") + if (its().has(id)) " " + tr("(diversa)") else ""
        fun putIn(s: String?, then: () -> Unit = {}) { val id = mailbox; if (id == null) Preferences.change(this, "signature", s ?: "", then) else Preferences.change(this, "signatures", JSONObject(its().toString()).apply { if (s == null) remove(id) else put(id, s) }, then) }
        lateinit var which: TextView
        fun reveal() {
            inner.removeAllViews(); which.text = label(mailbox); val id = mailbox; val itsOwn = id != null && its().has(id)
            if (id != null) inner.addView(v.chosen(tr("Firma diversa per questa casella"), itsOwn) { yes -> putIn(if (yes) Mail.prefs.optString("signature") else null) { reveal() } })
            if (id != null && !itsOwn) return
            val saved = if (id == null) Mail.prefs.optString("signature") else its().optString(id)
            val ok = v.button(tr("Salva"), tall = 42) {}.apply { visibility = View.GONE; layoutParams = spot(CORRECT, above = v.dp(10)) }
            val t = v.inputField(tr("Nessuna firma"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply { setText(saved); minLines = 3; gravity = Gravity.TOP; filters = arrayOf(InputFilter.LengthFilter(2000)); whenChanged { ok.visibility = if (it == saved) View.GONE else View.VISIBLE } }
            ok.setOnClickListener { hideKeyboard(); putIn(t.text.toString()) { notice(tr("Firma salvata")); reveal() } }
            inner.addView(t); inner.addView(ok)
        }
        which = v.dropdown("", tr("Casella della firma")) { choose(tr("Casella della firma"), (listOf<String?>(null) + Mail.mailboxes.map { it.id }).map { id -> Entry(label(id), chosen = id == mailbox) { mailbox = id; reveal() } }) }
        if (Mail.mailboxes.size > 1) c.addView(which, spot(below = v.dp(9)))
        c.addView(inner); reveal(); return c
    }
    /** A chi si è permesso di sapere quando si aprono i suoi messaggi. Si aggiungono dal messaggio; senza, il riquadro non c'è. */
    private fun grants(): View {
        val c = v.tab().apply { visibility = View.GONE }
        fun reveal(l: List<String>) {
            c.removeAllViews(); c.visibility = if (l.isEmpty()) View.GONE else View.VISIBLE
            c.addView(v.labelOf(tr("Possono sapere quando apri i loro messaggi")))
            c.addView(v.listing(l.map { n -> v.row(v.caption(n, 15.5, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }, v.glyph(R.drawable.i_close, tr("Togli {0}", n), inner = 17) { perform({ org.json.JSONArray(Api.text(this, "DELETE", "/api/pixel-allowed/" + Uri.encode(n))).strings() }) { Mail.forget(this); reveal(it) } }) }))
        }
        // Un server non ancora aggiornato non ha l'elenco.
        perform({ org.json.JSONArray(Api.text(this, "GET", "/api/pixel-allowed")).strings() }, {}) { reveal(it) }
        return c
    }
    /** I domini le cui immagini si vedono senza chiedere. */
    private fun domains(): View {
        val c = v.tab(v.labelOf(tr("Mostra sempre le immagini di"))); val list = v.stack(0).apply { addView(v.explain(tr("Carico…"))) }
        val inputField = v.inputField("example.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { contentDescription = tr("Dominio da ammettere"); isSingleLine = true; filters = arrayOf(InputFilter.LengthFilter(300)) }
        fun reveal(l: List<JSONObject>) {
            list.removeAllViews()
            if (l.isEmpty()) list.addView(v.explain(tr("Nessuno: le immagini restano bloccate finché non le chiedi tu.")).apply { layoutParams = spot(below = v.dp(10)) })
            else list.addView(v.listing(l.map { d -> val n = d.optString("display"); v.row(v.caption(n, 15.5, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }, v.glyph(R.drawable.i_close, tr("Togli {0}", n), inner = 17) { perform({ org.json.JSONArray(Api.text(this, "DELETE", "/api/image-domains/" + Uri.encode(d.optString("domain")))).subjects() }) { Mail.forget(this); reveal(it) } }) }))
        }
        c.addView(list)
        c.addView(v.row(inputField.apply { layoutParams = spot(0, bulk = 1f) }, v.button(tr("Aggiungi"), false) { val d = inputField.text.toString().trim(); if (d.isNotEmpty()) { hideKeyboard(); perform({ org.json.JSONArray(Api.text(this, "POST", "/api/image-domains", JSONObject().put("domain", d))).subjects() }) { Mail.forget(this); inputField.setText(""); reveal(it) } } }.apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } }))
        c.addView(v.explain(tr("Vale anche per i sottodomini, mai per i messaggi che falliscono il controllo del mittente (DMARC).")))
        perform({ Api.listing(this, "/api/image-domains") }, { list.removeAllViews(); list.addView(v.caption(Api.explain(this, it), 14, hue = v.col.danger)) }) { reveal(it) }
        return c
    }

    // ---- notifiche ------------------------------------------------------------------------------------

    private fun notifications() {
        val a = boxOf(v.labelOf(tr("Su questo dispositivo")), v.chosen(tr("Avvisami della posta nuova"), Store.notices(this)) { yes -> Store.of(this).edit().putBoolean("avvisi", yes).commit(); Notices.wake(this); redraw() })
        if (!Store.notices(this)) return
        yes(tr("Solo per i messaggi di persone"), "notifyPeopleOnly").forEach(a::addView)
        a.addView(v.explain(tr("L'app resta collegata al tuo server: gli avvisi non passano da Google.")))
        boxOf(*amid(tr("Cosa mostrano"), "notificationContent", listOf("preview" to tr("Mittente, oggetto e inizio del messaggio"), "full" to tr("Mittente e oggetto"), "minimal" to tr("Con privacy: solo “Nuovo messaggio” e la casella"))))
        Sounds.settings(this)?.let(bodyOf::addView)
        fun iconButton(n: String, perform: () -> Unit) = v.button(n, false, tall = 42, perform = perform).apply { layoutParams = spot(CORRECT, above = v.dp(10)) }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            boxOf(v.caption(tr("Android non lascia mostrare gli avvisi di Posta."), 15.5), iconButton(tr("Permetti le notifiche")) { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) })
        doNotDisturb(::iconButton)
        boxOf(v.explain(if (Notices.tick > 0) tr("Ultimo segno dal server alle {0}.", When.rightNow(this, Notices.tick)) else tr("In questo momento il server non risponde agli avvisi.")).apply { layoutParams = spot() })
        if (!Notices.freeUp(this))
            boxOf(v.explain(tr("Per risparmiare batteria Android ferma il collegamento quando il telefono riposa, e gli avvisi arrivano solo riaprendo Posta. Se raggiungi il server con una VPN, togli il risparmio batteria anche alla sua app.")).apply { layoutParams = spot() }, iconButton(tr("Lascia attivi gli avvisi a telefono fermo")) { Notices.askBattery(this) })
        Notices.channels(this)
        if (getSystemService(NotificationManager::class.java).getNotificationChannel(Notices.CHANNEL_STATE).importance != NotificationManager.IMPORTANCE_NONE)
            boxOf(v.explain(tr("Per questo Android mostra sempre la notifica “Avvisi attivi”. Puoi spegnere solo quella: la posta nuova continua ad arrivare.")).apply { layoutParams = spot() }, iconButton(tr("Nascondi la notifica fissa")) { startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, Notices.CHANNEL_STATE)) })
    }

    /** Alerts that get through "Do not disturb": Android wants its own permission, which only the user can give. */
    private fun doNotDisturb(iconButton: (String, () -> Unit) -> View) {
        Notices.channels(this)
        val passes = Notices.passes(this); val wants = Store.of(this).getBoolean("disturba", false)
        fun channel() = startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, Notices.MAIL))
        val c = boxOf(v.chosen(tr("Avvisami anche con “Non disturbare”"), wants || passes) { yes ->
            Store.of(this).edit().putBoolean("disturba", yes).commit(); Notices.channels(this)
            // Turned on by hand in Android's own settings: only there can it be turned off.
            if (!yes && Notices.passes(this)) channel()
            redraw()
        }, v.explain(tr("La posta nuova suona e si vede anche quando il telefono è in “Non disturbare”. Nel silenzio totale Android tace comunque.")))
        when (Notices.lacks(wants, Notices.grant(this), passes)) {
            "permesso" -> { c.addView(v.caption(tr("Manca il permesso di Android: cerca Posta nell'elenco e accendila."), 15).apply { layoutParams = spot(above = v.dp(10)) }); c.addView(iconButton(tr("Dai il permesso")) { Notices.askGrant(this) }) }
            "canale" -> { c.addView(v.caption(tr("Hai cambiato tu questi avvisi nelle impostazioni di Android: accendi lì “Ignora Non disturbare”."), 15).apply { layoutParams = spot(above = v.dp(10)) }); c.addView(iconButton(tr("Apri le impostazioni degli avvisi"), ::channel)) }
        }
    }

    // ---- questo telefono ------------------------------------------------------------------------------

    private fun protection() {
        val b = boxOf(v.labelOf(tr("Blocco dell'app")))
        if (!Lock.possibile(this)) {
            b.addView(v.explain(tr("Per chiedere l'impronta o il volto quando si apre Posta, il telefono deve avere un blocco schermo.")))
            b.addView(v.button(tr("Imposta il blocco schermo"), false, tall = 42) { try { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } catch (e: ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_SETTINGS)) } }.apply { layoutParams = spot(CORRECT, above = v.dp(10)) })
        } else {
            // Si cambia solo dopo la verifica, sia per accenderlo sia per spegnerlo.
            b.addView(v.chosen(tr("Chiedi impronta o volto per aprire Posta"), Store.lock(this)) { yes -> Lock.ask(this, if (yes) tr("Attiva il blocco di Posta") else tr("Togli il blocco di Posta"), { Store.of(this).edit().putBoolean("blocco", yes).commit(); Lock.hideAway(this); redraw() }, ::redraw) })
            b.addView(v.explain(tr("All'apertura e dopo un minuto che non la usi. Va bene anche il PIN del telefono. Le notifiche mostrano comunque chi scrive: cosa si vede lo scegli nelle impostazioni di Posta.")))
        }
    }
    private fun outbox() { bodyOf.addView(v.button(tr("Esci da questo telefono"), false, R.drawable.i_leave, redOne = true) { leave(this) }.apply { layoutParams = spot(below = v.dp(12)) }) }

    // ---- server ---------------------------------------------------------------------------------------

    private fun server() {
        val address = v.inputField("https://posta.example.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { isSingleLine = true; contentDescription = tr("Indirizzo di Posta") }
        val outcome = v.caption("", 14.5, hue = v.col.danger).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; visibility = View.GONE; layoutParams = spot(above = v.dp(8)) }
        val fingerprint = v.caption("", 13).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); setPadding(0, v.dp(8), 0, v.dp(8)) }
        val certificateInfo = v.stack(0, v.caption(tr("Riconosci questo server?"), 16, true), v.explain(tr("Il suo certificato è fatto in casa, quindi non lo garantisce nessuno. Confronta l'impronta con quella del server: se è diversa, qualcuno potrebbe essere in mezzo.")), fingerprint, v.explain(tr("Se lo accetti, Posta si collegherà solo a chi ha questo certificato."))).apply { background = v.rounded(v.col.surface2, 18); v.dp(14).let { setPadding(it, it, it, it) }; layoutParams = spot(above = v.dp(10)) }
        lateinit var linkUp: TextView
        fun says(s: String) { outcome.text = s; outcome.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE }
        fun cleanUp() { seenFor = null; viewKey = null; certificateInfo.visibility = View.GONE; says(""); linkUp.text = tr("Collega") }
        fun finished(base: String, keyName: String?, e: Net.Outcome) {
            linkUp.isEnabled = true
            if (e.mistake != null) { cleanUp(); says(tr(e.mistake)); return }
            if (!e.ok) { seenFor = base; viewKey = e.keyName; fingerprint.text = e.fingerprint; certificateInfo.visibility = View.VISIBLE; linkUp.text = tr("È il mio server, collega"); return }
            val m = Store.of(this).edit().putString("indirizzo", base).putString("chiave", keyName)
            // Su un altro server l'accesso e i dati di prima non devono restare.
            if (base != Store.base(this)) { m.putLong("ultimo", 0).putString("accesso", ""); Mail.forgetIt(this) }
            // An invitation link carries both the server and the code to get in.
            if (Store.signIn(this) == null || base != Store.base(this)) m.putString("invito", Invitation.code(address.text.toString()) ?: "")
            m.commit()
            startActivity(Intent(this, MainActivity::class.java).setAction("it.posta.app.NUOVO").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)); finish()
        }
        linkUp = v.button(tr("Collega")) {
            val base = Net.address(address.text.toString())
            if (base == null) { cleanUp(); says(tr("Indirizzo non valido: deve iniziare con https://")) }
            else { val keyName = if (base == seenFor) viewKey else null; linkUp.isEnabled = false; says(""); hideKeyboard(); perform({ Net.tryOut(base, keyName) }) { finished(base, keyName, it) } }
        }
        address.whenChanged { cleanUp() }
        boxOf(v.labelOf(tr("Indirizzo di Posta")), address, v.explain(tr("È lo stesso indirizzo che apriresti nel browser.")), outcome, certificateInfo, linkUp.apply { layoutParams = spot(above = v.dp(12)) })
        cleanUp()
    }

    internal companion object {
        private val ICONS = mapOf("aspetto" to R.drawable.i_palette, "elenco" to R.drawable.i_list, "lettura" to R.drawable.i_read, "scrittura" to R.drawable.i_write, "filtri" to R.drawable.i_filter, "firme" to R.drawable.i_signature, "risposte" to R.drawable.i_ready, "notifiche" to R.drawable.i_bell, "calendario" to R.drawable.i_calendar, "trasferimenti" to R.drawable.i_transfer, "sicurezza" to R.drawable.i_shield, "assistenti" to R.drawable.i_assistant, "utenti" to R.drawable.i_people, "accessi" to R.drawable.i_key)
        val FILTERS = Sections.at("filtri"); val ANSWERS = Sections.at("risposte"); val SECURITY = Sections.at("sicurezza"); val USERS = Sections.at("utenti"); val SIGN_INS = Sections.at("accessi")
        fun leave(s: Screen) = s.ask(s.tr("Uscire da Posta?"), s.tr("Per leggere la posta dovrai rientrare con nome utente e password."), s.tr("Esci"), true) {
            s.perform({ try { Api.text(s, "POST", "/auth/logout") } catch (e: java.io.IOException) { "" } }) { Store.signIn(s, null); Notices.wake(s); s.goneOut() }
        }
    }
}
