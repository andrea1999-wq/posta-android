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
abstract class Schermata : Activity() {
    internal lateinit var v: Vista
    private lateinit var radice: FrameLayout
    /** Il contenuto della schermata, dentro i margini del sistema. */
    internal lateinit var dentro: FrameLayout
    private lateinit var chiusa: LinearLayout
    private var barretta: View? = null
    private val fogli = ArrayList<Foglio>()
    /** Sinistra, sopra, destra, sotto: barre del sistema, fotocamera e tastiera. */
    private var bordi = intArrayOf(0, 0, 0, 0)
    /** Chi vuole arrivare fino in fondo allo schermo riceve quanto spazio lasciare lui. */
    internal var sotto: ((Int) -> Unit)? = null
    /** Quanto stanno in alto gli avvisi: sopra la barra, dove c'è. */
    protected open val spazioAvvisi get() = 14
    /** Una finestra del sistema (data, ora) aperta adesso. */
    internal var finestra: Dialog? = null

    internal fun tr(chiave: String, vararg valori: Any?) = Testi.di(this, chiave, *valori)
    /** Da dire quando ci si sblocca. */
    protected open val motivo get() = tr("Apri Posta")
    /** Al server è arrivato qualcosa di nuovo, e questa schermata è davanti. */
    protected open fun nuovaPosta() {}
    /** Le azioni hanno cambiato i messaggi in memoria. */
    internal open fun ridisegna() {}
    internal fun nomeCartella(f: Cartella) = when (f.uso) {
        "inbox" -> tr("Posta in arrivo"); "sent" -> tr("Inviati"); "drafts" -> tr("Bozze"); "archive" -> tr("Archivio"); "junk" -> tr("Spam"); "trash" -> tr("Cestino")
        "all" -> tr("Tutti i messaggi"); "flagged" -> tr("Con la stella"); "snoozed" -> tr("Posticipati"); else -> f.nome.ifEmpty { f.percorso }
    }

    /** Theme, colour, language, text and interface size this screen was opened with: changed in the settings, it is made again on return. */
    private var aspetto: List<Any?> = emptyList()
    private fun aspettoOra(c: Context) = Dati.di(c).let { listOf(it.getString("tema", null), it.getString("accento", null), it.getString("lingua", null), Dati.dimensione(c), Dati.scala(c), Dati.righe(c)) }
    override fun attachBaseContext(c: Context) {
        super.attachBaseContext(c)
        val notte = when (Temi.notte(Dati.di(c).getString("tema", null))) { false -> Configuration.UI_MODE_NIGHT_NO; true -> Configuration.UI_MODE_NIGHT_YES; null -> 0 }
        val dimensione = Dati.dimensione(c); val scala = Dati.scala(c); aspetto = aspettoOra(c)
        if (notte == 0 && dimensione == 1f && scala == 1f) return
        applyOverrideConfiguration(Configuration().apply { uiMode = notte; if (dimensione != 1f) fontScale = c.resources.configuration.fontScale * dimensione; if (scala != 1f) densityDpi = Math.round(c.resources.configuration.densityDpi * scala) })
    }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        v = Vista(this)
        radice = FrameLayout(this); dentro = FrameLayout(this)
        radice.setOnApplyWindowInsetsListener { _, i ->
            if (Build.VERSION.SDK_INT >= 30) { val m = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()); margini(m.left, m.top, m.right, m.bottom); WindowInsets.CONSUMED }
            else @Suppress("DEPRECATION") { margini(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom); i.consumeSystemWindowInsets() }
        }
        radice.addView(dentro, FrameLayout.LayoutParams(PIENO, PIENO))
        chiusa = v.colonna(24, v.figura(R.drawable.i_lucchetto, v.col.accento, 34), v.testo(tr("Posta è bloccata"), 24, true).apply { layoutParams = posto(GIUSTO, sopra = v.dp(14)) }, v.bottone(tr("Sblocca"), icona = R.drawable.i_impronta, fai = ::sblocca).apply { layoutParams = posto(GIUSTO, sopra = v.dp(16)) })
        chiusa.gravity = Gravity.CENTER
        chiusa.isClickable = true
        radice.addView(chiusa, FrameLayout.LayoutParams(PIENO, PIENO))
        setContentView(radice)
        barre()
        copri()
    }
    /** Il contenuto non finisce mai sotto le barre del sistema, la fotocamera o la tastiera. */
    private fun margini(s: Int, a: Int, d: Int, g: Int) {
        bordi = intArrayOf(s, a, d, g)
        // La tastiera è ben più alta della barra dei gesti: lì sotto non si disegna mai.
        val fino = sotto != null && g < v.dp(120)
        dentro.setPadding(s, a, d, if (fino) 0 else g); chiusa.setPadding(s, a, d, g); sotto?.invoke(if (fino) g else 0)
        fogli.forEach { it.margini(bordi) }
        (barretta?.layoutParams as? FrameLayout.LayoutParams)?.let { it.bottomMargin = g + v.dp(spazioAvvisi); barretta?.requestLayout() }
    }
    internal fun mostra(x: View) {
        dentro.removeAllViews(); dentro.addView(x, FrameLayout.LayoutParams(PIENO, PIENO))
        margini(bordi[0], bordi[1], bordi[2], bordi[3]); copri()
    }
    internal fun metti(f: Foglio) { nascondiTastiera(); fogli += f; radice.addView(f.vista, radice.indexOfChild(chiusa), FrameLayout.LayoutParams(PIENO, PIENO)); f.margini(bordi); copri() }
    internal fun togli(f: Foglio) { if (fogli.remove(f)) { nascondiTastiera(); f.scendi { radice.removeView(f.vista) } } }
    internal fun chiudiFogli() = fogli.toList().forEach { it.chiudi() }
    internal val foglioAperto get() = fogli.isNotEmpty()

    @Suppress("DEPRECATION") private fun barre() {
        radice.setBackgroundColor(v.col.fondo); chiusa.setBackgroundColor(v.col.fondo)
        val chiare = !v.col.scuro
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            val q = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (chiare) q else 0, q)
        } else window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            if (chiare) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        window.statusBarColor = Color.TRANSPARENT; window.navigationBarColor = Color.TRANSPARENT
    }

    /** Copre tutto finché chi ha in mano il telefono non dimostra di essere il proprietario. */
    private fun copri(): Boolean {
        val si = Blocco.chiuso(this)
        chiusa.visibility = if (si) View.VISIBLE else View.GONE
        dentro.visibility = if (si) View.INVISIBLE else View.VISIBLE
        fogli.forEach { it.vista.visibility = dentro.visibility }
        if (si) finestra?.dismiss()
        barretta?.visibility = if (si) View.INVISIBLE else View.VISIBLE
        return si
    }
    private fun sblocca() = Blocco.chiedi(this, motivo, { copri() }, { copri() })
    override fun onStart() { super.onStart(); copri() }
    override fun onResume() {
        super.onResume()
        if (aspetto != aspettoOra(this)) recreate()
        davanti = true; ora = WeakReference(this)
        Blocco.nascondi(this)
        if (!copri()) Blocco.dentro() else if (Blocco.daSolo()) sblocca()
        daDire?.let { d -> daDire = null; avviso(d.testo, d.pulsante, d.altro, d.parte, d.fai) }
    }
    override fun onPause() { super.onPause(); davanti = false; Blocco.fuori(); if (isFinishing) nascondiTastiera() }

    /** Fa `lavoro` in sottofondo e poi `fatto` qui, se la schermata c'è ancora. */
    internal fun <T> fai(lavoro: () -> T, errore: (Exception) -> Unit = ::sbaglio, fatto: (T) -> Unit) = FILI.execute {
        val r = try { Result.success(lavoro()) } catch (e: Exception) { Result.failure(e) }
        FILO.post { if (!isDestroyed) r.fold(fatto) { e -> if (e is Api.Uscito) uscito() else errore(e as Exception) } }
    }
    internal fun sbaglio(e: Exception) = avviso(Api.spiega(this, e))
    /** Il server non riconosce più l'accesso: si torna all'inizio, senza lasciare nulla in memoria. */
    internal fun uscito() { Posta.dimentica(); startActivity(android.content.Intent(this, MainActivity::class.java).setAction("it.posta.app.NUOVO").addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)); if (this !is MainActivity) finish() }

    /** Una riga in basso, con un eventuale pulsante. */
    internal fun avviso(testo: String, pulsante: String? = null, /** A second button, before the main one. */ altro: Pair<String, (Schermata) -> Unit>? = null, /** When the message leaves (uptime): it counts down, with `testo` after, and stays until then. */ parte: Long = 0, premuto: (Schermata) -> Unit = {}) {
        barretta?.let(radice::removeView)
        val scritta = v.testo(testo, 14.5, colore = Color.WHITE)
        val f = v.fila(scritta.apply { layoutParams = posto(0, peso = 1f); accessibilityLiveRegion = if (parte > 0) View.ACCESSIBILITY_LIVE_REGION_NONE else View.ACCESSIBILITY_LIVE_REGION_POLITE })
        f.background = v.tondo(if (v.col.scuro) 0xFF3A3C44.toInt() else 0xFF22252D.toInt(), 25); f.setPadding(v.dp(20), v.dp(4), v.dp(8), v.dp(4)); f.minimumHeight = v.dp(50); f.elevation = v.dp(8).toFloat()
        fun via() { if (barretta === f) { barretta = null; radice.removeView(f) } }
        for ((nome, fai) in listOfNotNull(altro, pulsante?.let { it to premuto })) f.addView(v.testo(nome, 15, true, 0xFF8FBEFF.toInt()).apply { setPadding(v.dp(14), v.dp(11), v.dp(14), v.dp(11)); background = v.tocco(null, 99); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { via(); fai(this@Schermata) } })
        barretta = f
        radice.addView(f, FrameLayout.LayoutParams(PIENO, GIUSTO, Gravity.BOTTOM).apply { v.dp(14).let { setMargins(it, it, it, bordi[3] + v.dp(spazioAvvisi)) } })
        copri()
        if (parte <= 0) { FILO.postDelayed(::via, if (pulsante != null) 7000 else 4500); return }
        fun conta() { if (barretta !== f || isDestroyed) return; val manca = parte - android.os.SystemClock.elapsedRealtime(); if (manca <= 0) { via(); return }; val dire = Peso.unisci(Attesa.partenza(manca) { t, x -> tr(t, x) }, testo); if (scritta.text.toString() != dire) scritta.text = dire; FILO.postDelayed(::conta, 250) }
        conta()
    }
    internal fun chiedi(titolo: String, testo: String, si: String, rosso: Boolean = false, fai: () -> Unit) {
        val f = Foglio(this, titolo)
        f.corpo.addView(v.testo(testo, 15.5, colore = v.col.testo2).apply { setLineSpacing(0f, 1.1f) })
        f.pulsanti(v.bottone(tr("Annulla"), false) { f.chiudi() }, v.bottone(si, rosso = rosso) { f.chiudi(); fai() })
        f.apri()
    }
    /** Un elenco di scelte che sale dal basso. */
    /** `cima` goes above everything else; the function it receives closes the sheet. */
    internal fun scegli(titolo: String?, voci: List<Voce>, spiega: String? = null, cima: ((() -> Unit) -> View)? = null) {
        val f = Foglio(this, null)
        cima?.let { f.corpo.addView(it { f.chiudi() }) }
        if (titolo != null) f.corpo.addView(v.testo(titolo, 13.5, true, v.col.tenue).apply { setPadding(v.dp(12), v.dp(2), v.dp(12), v.dp(8)) })
        if (spiega != null) f.corpo.addView(v.testo(spiega, 14, colore = v.col.tenue).apply { setPadding(v.dp(12), 0, v.dp(12), v.dp(8)) })
        for (x in voci) f.corpo.addView(v.fila().apply {
            val tinta = if (x.rosso) v.col.pericolo else v.col.testo
            if (x.icona != 0) addView(v.figura(x.icona, if (x.rosso) tinta else x.tinta.takeIf { it != 0 } ?: v.col.testo2, 21).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = v.dp(15) })
            if (x.logo != 0) addView(ImageView(this@Schermata).apply { setImageResource(x.logo); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, posto(v.dp(24), v.dp(24)).apply { marginEnd = v.dp(14) })
            val nome = v.testo(x.nome, 16.5, x.scelta || x.nota != null, if (x.scelta) v.col.accento else tinta)
            addView(if (x.nota == null) nome else v.colonna(0, nome, v.testo(x.nota, 13.5, colore = v.col.tenue)), posto(0, peso = 1f))
            if (x.scelta) addView(v.figura(R.drawable.i_fatto, v.col.accento, 19))
            minimumHeight = v.dp(52); setPadding(v.dp(12), v.dp(6), v.dp(12), v.dp(6)); background = v.tocco(null, 16); isSelected = x.scelta; accessibilityDelegate = Vista.PULSANTE
            setOnClickListener { f.chiudi(); x.fai() }
        })
        f.apri()
    }
    internal fun nascondiTastiera() { currentFocus?.let { getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) } }
    internal fun scegliGiorno(ora: java.time.LocalDate, fatto: (java.time.LocalDate) -> Unit) { finestra = DatePickerDialog(this, { _, a, m, g -> fatto(java.time.LocalDate.of(a, m + 1, g)) }, ora.year, ora.monthValue - 1, ora.dayOfMonth).also { it.show() } }
    internal fun scegliOra(ora: java.time.LocalTime, fatto: (java.time.LocalTime) -> Unit) { finestra = TimePickerDialog(this, { _, h, m -> fatto(java.time.LocalTime.of(h, m)) }, ora.hour, ora.minute, android.text.format.DateFormat.is24HourFormat(this)).also { it.show() } }
    internal fun apriNelBrowser(u: String) = try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u)).addCategory(android.content.Intent.CATEGORY_BROWSABLE)) } catch (e: android.content.ActivityNotFoundException) { avviso(tr("Nessuna app per aprire questo collegamento")) }
    internal fun copia(s: String) { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", s)); avviso(tr("Copiato")) }

    /** Indietro chiude prima il foglio aperto. */
    protected open fun indietro() = finish()
    @Deprecated("") final override fun onBackPressed() { val f = fogli.lastOrNull(); if (f != null && !Blocco.chiuso(this)) f.indietro() else indietro() }
    override fun onDestroy() { finestra?.dismiss(); super.onDestroy() }
    /** La barra in alto: freccia indietro, titolo, pulsanti. */
    @Suppress("DEPRECATION") internal fun barra(titolo: String, vararg pulsanti: View) = v.fila(v.icona(R.drawable.i_indietro, tr("Indietro"), v.col.testo, v.col.superficie) { onBackPressed() }, v.testo(titolo, 21, true, righe = 1).apply { layoutParams = posto(0, peso = 1f, lato = v.dp(12)) }, *pulsanti).apply { minimumHeight = v.dp(60); setPadding(v.dp(12), 0, v.dp(12), 0) }

    internal class Voce(val nome: String, val icona: Int = 0, val scelta: Boolean = false, val rosso: Boolean = false, val tinta: Int = 0, /** Sotto il nome. */ val nota: String? = null, /** Al posto dell'icona, con i suoi colori. */ val logo: Int = 0, val fai: () -> Unit)
    internal class Detto(val testo: String, val pulsante: String?, val altro: Pair<String, (Schermata) -> Unit>?, val parte: Long, val fai: (Schermata) -> Unit)
    internal companion object {
        @Volatile var davanti = false
        /** C'è un messaggio lasciato a metà. */
        @Volatile var aScrivere = false
        /** Si sta usando: non è il momento di aggiornarsi. */
        fun occupata() = davanti || aScrivere
        /** Lo dice la prossima schermata che torna davanti. */
        var daDire: Detto? = null
        private var ora = WeakReference<Schermata>(null)
        val FILO = Handler(Looper.getMainLooper())
        val FILI = Executors.newCachedThreadPool()
        /** Una riga in basso sulla schermata che è davanti, o sulla prossima. */
        fun dillo(testo: String, pulsante: String? = null, altro: Pair<String, (Schermata) -> Unit>? = null, parte: Long = 0, fai: (Schermata) -> Unit = {}) { val s = ora.get(); if (davanti && s != null && !s.isFinishing) s.avviso(testo, pulsante, altro, parte, fai) else daDire = Detto(testo, pulsante, altro, parte, fai) }
        fun novita() { FILO.post { if (davanti) ora.get()?.nuovaPosta() } }
    }
}
