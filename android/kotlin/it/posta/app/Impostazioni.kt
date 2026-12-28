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
import android.os.*
import android.provider.Settings
import android.text.*
import android.view.*
import android.widget.*
import org.json.JSONObject

/** Le impostazioni di Posta (valgono ovunque), quelle di questo telefono e il server a cui collegarsi. Stesse sezioni del web (`Sections.kt`). */
class Impostazioni : Schermata() {
    override val motivo get() = tr("Impostazioni di Posta")
    private lateinit var corpo: LinearLayout; private lateinit var scorre: ScrollView; private lateinit var linguette: FrameLayout; private lateinit var pagine: FrameLayout
    private var scheda = 0
    /** Certificato mostrato e in attesa di conferma, solo per quell'indirizzo. */
    private var vistoPer: String? = null; private var vistaChiave: String? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        scheda = Sezioni.dove(b?.getString("scheda") ?: intent.getStringExtra("scheda"))
        val primo = Dati.base(this) == null
        corpo = v.colonna(0); linguette = FrameLayout(this)
        scorre = ScrollView(this).apply { isVerticalScrollBarEnabled = false; clipToPadding = false; addView(corpo) }
        pagine = Pagine(this, scorre, { verso -> vicina(verso)?.let(::accenno) }) { verso, lontano -> vicina(verso)?.let { vai(it.id, lontano) } }
        sotto = { g -> scorre.setPadding(v.dp(16), v.dp(4), v.dp(16), g + v.dp(16)) }
        val testa = v.fila(v.testo(if (primo) tr("Collega il tuo server") else tr("Impostazioni"), 21, true, righe = 1).apply { layoutParams = posto(0, peso = 1f) }).apply { setPadding(v.dp(22), v.dp(12), v.dp(16), v.dp(10)); minimumHeight = v.dp(64) }
        if (!primo) testa.addView(v.icona(R.drawable.i_chiudi, tr("Chiudi"), fondo = v.col.velo) { indietro() })
        mostra(v.colonna(0, testa, linguette, pagine.apply { layoutParams = posto(PIENO, 0, 1f) }))
        disegna()
        if (Posta.io == null && Dati.accesso(this) != null) fai({ Api.ogg(this, "GET", "/api/me") }) { Posta.io = it; disegna() }
    }
    private val gestore get() = Posta.io?.optBoolean("manager") == true
    /** The sign-ins the manager hasn't turned on yet. */
    private val mancano get() = if (gestore) DalSito.NOMI.keys.filter { it !in Posta.accessi } else emptyList()
    /** An access was turned on or off: the notices follow. */
    internal fun accessiCambiati() { linguette.tag = null; schede() }
    private var fileLetto: ((String) -> Unit)? = null
    /** Lets one choose a small text file, and reads it. */
    internal fun scegliFile(fatto: (String) -> Unit) { fileLetto = fatto; startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 7) }
    private var documento: ((android.net.Uri) -> Unit)? = null
    /** Un file di qualunque grandezza: lo legge chi lo ha chiesto. */
    internal fun scegliDocumento(fatto: (android.net.Uri) -> Unit) { documento = fatto; startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 8) }
    @Deprecated("") override fun onActivityResult(quale: Int, esito: Int, i: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(quale, esito, i)
        val u = i?.data; if (quale == 8) { val d = documento; documento = null; if (u != null && u.scheme == "content" && u.authority != packageName) d?.invoke(u); return }
        if (quale == 9) { if (u != null) { try { Scaricati.scegli(this, u) } catch (e: SecurityException) { sbaglio(e) }; disegna() }; return }
        val f = fileLetto; fileLetto = null
        if (quale == 7 && u != null && f != null) fai({ contentResolver.openInputStream(u)!!.use { x -> val b = ByteArray(65_536); var n = 0; while (n < b.size) { val k = x.read(b, n, b.size - n); if (k < 0) break; n += k }; String(b, 0, n) } }) { f(it) }
    }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putString("scheda", quale) }
    /** Permessi e batteria si cambiano fuori da qui: al ritorno si rilegge. */
    override fun onResume() { super.onResume(); if (quale == "notifiche") disegna() }

    private val conPassword get() = Posta.io?.optBoolean("hasPassword") == true
    /** The sections there are for whoever signed in. */
    private val qui get() = Sezioni.TUTTE.filter { it.id != "assistenti" || conPassword }.filter { it.id != "accessi" || gestore }.filter { it.id != "utenti" || gestore && Posta.io?.has("role") == true }
    /** The section after (1) or before (-1) this one: none at the ends, or while it isn't known yet which there are. */
    private fun vicina(verso: Int) = if (Posta.io == null || linguette.visibility != View.VISIBLE) null else qui.let { l -> l.getOrNull(l.indexOfFirst { it.id == quale } + verso) }
    /** What is seen behind the page while the finger pushes it away: where it leads. */
    private fun accenno(x: Sezione): View = v.colonna(14, v.iconaSezione(x.icona, x.tinta, 46), v.testo(tr(x.nome), 13.5, true, Sezioni.misto(x.tinta, v.col.testo, .62f)).apply { gravity = Gravity.CENTER; maxWidth = v.dp(112); layoutParams = posto(GIUSTO, sopra = v.dp(8)) }).apply { gravity = Gravity.CENTER_HORIZONTAL }
    private fun schede() {
        val segno = "$conPassword $gestore ${Posta.io?.has("role")} ${mancano.size}"
        if (linguette.childCount > 0 && linguette.tag == segno) return
        val da = linguette.getChildAt(0)?.scrollX ?: 0; linguette.tag = segno; linguette.removeAllViews(); val qui = this.qui
        if (qui.none { it.id == quale }) scheda = 0
        linguette.addView(v.striscia(qui, qui.indexOfFirst { it.id == quale }, { tr(it) }, if (mancano.isEmpty()) null else "accessi", tr("Da configurare"), da) { vai(qui[it].id) })
    }
    private val sezione get() = Sezioni.TUTTE[scheda]
    private val quale get() = sezione.id
    /** To another section: the page being left slides away while the new one comes in from the side of the one chosen. `lontano`: how much a finger has already moved it. */
    private fun vai(q: String, lontano: Float = 0f) {
        val a = Sezioni.dove(q); if (a == scheda) return
        val verso = Sezioni.verso(scheda, a); val largo = scorre.width.toFloat()
        val via = if (largo > 0 && scorre.height > 0 && ValueAnimator.areAnimatorsEnabled()) ImageView(this).apply {
            setImageBitmap(Bitmap.createBitmap(scorre.width, scorre.height, Bitmap.Config.ARGB_8888).also { b -> scorre.draw(Canvas(b).apply { translate(0f, -scorre.scrollY.toFloat()) }) })
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        } else null
        scheda = a; linguette.tag = null; scorre.scrollTo(0, 0); disegna()
        for (i in pagine.childCount - 1 downTo 1) pagine.removeViewAt(i)
        if (via == null) { scorre.translationX = 0f; return }
        pagine.addView(via, FrameLayout.LayoutParams(PIENO, PIENO))
        fun scivola(x: View) = x.animate().setDuration(280).setInterpolator(Moto.CURVA)
        via.translationX = lontano; scorre.translationX = lontano + verso * largo; scivola(scorre).translationX(0f)
        scivola(via).translationX(-verso * largo).withEndAction { pagine.removeView(via) }
    }
    /** A small picture of the menu with the shared entries above or below the mailboxes: touching it chooses it. */
    private fun anteprimaMenu(sotto: Boolean): View {
        val scelto = Dati.menuSotto(this) == sotto; val nome = if (sotto) tr("Sotto le caselle") else tr("Sopra le caselle")
        fun una(i: Int, t: String, tinta: Int) = v.fila(v.figura(i, tinta, 12), v.testo(t, 10.5, colore = tinta, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(6) } }).apply { minimumHeight = v.dp(19) }
        val comuni = v.colonna(0, una(R.drawable.i_tutte, tr("Tutte le caselle"), v.col.accento), una(R.drawable.i_stella, tr("Contrassegnate"), v.col.accento), una(R.drawable.i_calendario, tr("Calendario"), v.col.accento)).apply { background = v.tondo(v.col.attivo, 8); setPadding(v.dp(6), v.dp(3), v.dp(4), v.dp(3)) }
        val caselle = v.colonna(0).apply { setPadding(v.dp(6), v.dp(4), v.dp(4), v.dp(4)) }
        for (n in Posta.caselle.take(2).map { it.nome.ifBlank { it.email } }.ifEmpty { listOf(tr("Casella")) }) caselle.addView(una(R.drawable.i_non_letto, n, v.col.testo2))
        val mini = (if (sotto) v.colonna(0, caselle, comuni) else v.colonna(0, comuni, caselle)).apply { background = v.tondo(v.col.superficie, 10, v.col.bordo); v.dp(7).let { setPadding(it, it, it, it) }; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        return v.colonna(0, mini, v.testo(nome, 13, scelto, if (scelto) v.col.accento else v.col.testo, 1).apply { gravity = android.view.Gravity.CENTER; layoutParams = posto(sopra = v.dp(8)) }).apply {
            background = v.tocco(v.tondo(if (scelto) v.col.attivo else v.col.superficie2, 16), 16); v.dp(9).let { setPadding(it, it, it, it) }; layoutParams = posto(0, peso = 1f); isSelected = scelto; contentDescription = nome; accessibilityDelegate = Vista.PULSANTE
            setOnClickListener { Dati.di(context).edit().putBoolean("menuSotto", sotto).commit(); disegna() }
        }
    }
    private fun disegna() {
        corpo.removeAllViews(); v.etichette = null
        // Senza essere entrati c'è solo il collegamento al server.
        if (Dati.base(this) == null || Dati.accesso(this) == null) { linguette.visibility = View.GONE; server(); info(); return }
        linguette.visibility = View.VISIBLE
        // Which tabs there are is known only once the server has said who we are.
        if (Posta.io == null) { corpo.addView(v.gira()); if (quale !in listOf("assistenti", "utenti", "accessi")) schede(); return }
        schede()
        v.etichette = Sezioni.misto(sezione.tinta, v.col.testo, .62f)
        corpo.addView(v.testaSezione(tr(sezione.nome), tr(sezione.che), sezione.icona, sezione.tinta))
        if (mancano.isNotEmpty() && quale != "accessi") corpo.addView(v.nota(R.drawable.i_attento, if (mancano.size > 1) tr("L'accesso dal sito di Google e Microsoft non è ancora configurato.") else tr("L'accesso dal sito di {0} non è ancora configurato.", DalSito.NOMI[mancano[0]]), v.bottone(tr("Configura"), false, alto = 38) { vai("accessi") }, colore = v.col.notifica, fondo = v.col.velata(v.col.notifica, .14f)))
        when (quale) { "aspetto" -> aspetto(); "elenco" -> elenco(); "lettura" -> lettura(); "scrittura" -> scrittura(); "filtri" -> filtri(); "notifiche" -> notifiche(); "sicurezza" -> { protezione(); if (conPassword) Sicurezza(this, corpo); server(); uscita() }; "assistenti" -> Assistenti(this, corpo); "utenti" -> Utenti(this, corpo, sezione.tinta); else -> Accessi(this, corpo) }
    }
    private fun riquadro(vararg x: View) = v.scheda(*x).also(corpo::addView)
    /** Un campo con il valore di adesso; toccandolo si sceglie. */
    private fun fra(nome: String, chiave: String, voci: List<Pair<Any, String>>, dopo: () -> Unit = {}): Array<View> {
        fun ora() = Posta.preferenze.opt(chiave) ?: JSONObject.NULL
        fun detto() = voci.find { it.first == ora() }?.second ?: ora().toString()
        return arrayOf(v.etichetta(nome), v.tendina(detto(), nome) { t -> scegli(nome, voci.map { (k, n) -> Voce(n, scelta = k == ora()) { Preferenze.cambia(this, chiave, k) { t.text = detto(); dopo() } } }) })
    }
    private fun si(nome: String, chiave: String, aiuto: String? = null, dopo: () -> Unit = {}): Array<View> {
        lateinit var s: Leva
        s = v.scelta(nome, Posta.preferenze.optBoolean(chiave)) { nuovo -> if (nuovo != Posta.preferenze.optBoolean(chiave)) { s.isEnabled = false; salva(chiave, nuovo, { s.isEnabled = true; dopo() }) { s.isEnabled = true; s.isChecked = !nuovo } } }
        return listOfNotNull(s, aiuto?.let(v::spiega)).toTypedArray()
    }
    private fun salva(chiave: String, valore: Any, fatto: () -> Unit, no: () -> Unit) {
        val nuove = JSONObject(Posta.preferenze.toString()).put(chiave, valore)
        fai({ Api.ogg(this, "PUT", "/api/preferences", nuove) }, { e -> no(); sbaglio(e) }) { Posta.io?.put("preferences", nuove); fatto() }
    }

    // ---- aspetto --------------------------------------------------------------------------------------

    private fun aspetto() {
        val rifai = { if (MainActivity.segui(this)) recreate() }
        riquadro(v.etichetta(tr("Tema")), v.temi(listOf(Triple("system", tr("Automatico"), null)) + Temi.TUTTI.map { (k, t) -> Triple(k, tr(t.nome), t) }, Posta.preferenze.optString("theme").ifEmpty { "system" }) { k -> Preferenze.cambia(this, "theme", k, rifai) })
        riquadro(v.etichetta(tr("Colore")), v.pallini(Colori.TINTE.map { it.key to it.value.first.toInt() }, Posta.preferenze.optString("accent").ifEmpty { "blue" }) { k -> Preferenze.cambia(this, "accent", k, rifai) })
        riquadro(v.etichetta(tr("Dimensione del testo")), v.segmenti(listOf(tr("Piccolo"), tr("Normale"), tr("Grande"), tr("Massimo")), maxOf(0, Dati.DIMENSIONI.indexOf(Dati.dimensione(this)))) { Dati.di(this).edit().putFloat("dimensione", Dati.DIMENSIONI[it]).commit(); recreate() }, v.spiega(tr("Vale per tutte le schermate e i messaggi, solo su questo dispositivo.")))
        grandezza()
        riquadro(*fra(tr("Lingua"), "language", listOf(JSONObject.NULL to tr("Come il dispositivo"), "it" to "Italiano", "en" to "English", "de" to "Deutsch"), rifai))
        info()
    }
    /** How the list and the menu look. */
    private fun elenco() {
        riquadro(*si(tr("Foto dei mittenti"), "contactPhotos", tr("Il server le cerca su Gravatar, Libravatar, DuckDuckGo o sul sito del mittente: quei servizi vedono di chi si chiede la foto, mai il tuo indirizzo IP. Spenta, si vedono le iniziali.")))
        val gesti = listOf("none" to tr("Niente"), "archive" to tr("Archivia"), "delete" to tr("Elimina"), "toggleRead" to tr("Letto / da leggere"), "toggleFlag" to tr("Contrassegna"), "snooze" to tr("Posticipa a domani"))
        riquadro(*fra(tr("Scorri a destra"), "swipeRight", gesti), v.colonna(0).apply { layoutParams = posto(1, v.dp(14)) }, *fra(tr("Scorri a sinistra"), "swipeLeft", gesti))
        riquadro(*fra(tr("Messaggi per pagina"), "pageSize", listOf(25, 50, 100).map { it to it.toString() }))
        riquadro(v.etichetta(tr("Menu")), v.fila(anteprimaMenu(false), anteprimaMenu(true).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(10) }), v.spiega(tr("Dove stanno Tutte le caselle, Contrassegnate e le altre voci comuni, solo su questo dispositivo.")),
            v.scelta(tr("Apri il menu scorrendo verso destra"), Dati.menuGesto(this)) { si -> Dati.di(this).edit().putBoolean("menuGesto", si).commit() }.apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = v.dp(10) }, v.spiega(tr("Sull'elenco dei messaggi, da sinistra verso destra. Prende il posto dell'azione «Scorri a destra», solo su questo dispositivo.")))
    }
    /** Dove finiscono i file scaricati, solo su questo telefono. */
    private fun cartella() {
        val u = Scaricati.scelta(this); val cambia = v.bottone(tr("Cambia"), false, alto = 42) { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 9) }
        val pulsanti = if (u == null) v.fila(cambia) else v.fila(cambia, v.bottone(tr("Usa Download"), false, nudo = true, alto = 42) { Scaricati.scegli(this, null); disegna() }.apply { layoutParams = posto(GIUSTO).apply { marginStart = v.dp(8) } })
        riquadro(v.etichetta(tr("Dove salvare i file scaricati")), v.testo(u?.let(Scaricati::percorso) ?: tr("Nella cartella Download"), 15.5).apply { layoutParams = posto(sotto = v.dp(10)) }, pulsanti, v.spiega(tr("Vale per gli allegati e per tutto ciò che scarichi, solo su questo dispositivo.")).apply { layoutParams = posto(sopra = v.dp(8)) })
    }
    /** Size of the whole interface: the sample changes while the finger moves, the rest only when asked. */
    private fun grandezza() {
        val ora = Math.round(Dati.scala(this) * 100); var scelta = ora; val percento = v.testo("", 14, true, v.col.accento)
        val vera = resources.configuration; val punti = vera.densityDpi * 100f / ora; val prova = FrameLayout(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS; layoutParams = posto(sotto = v.dp(10)) }
        fun tieni(n: Int) { Dati.di(this).edit().putInt("scala", n).commit(); recreate() }
        val usa = v.bottone(tr("Usa questa dimensione"), alto = 42) { tieni(scelta) }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(4)) }
        fun mostra() {
            percento.text = "$scelta%"; usa.visibility = if (scelta == ora) View.GONE else View.VISIBLE
            prova.removeAllViews(); prova.addView(anteprima(Vista(createConfigurationContext(android.content.res.Configuration(vera).apply { densityDpi = Math.round(punti * scelta / 100) }))))
        }
        val barra = SeekBar(this).apply {
            max = (Dati.SCALA_MAX - Dati.SCALA_MIN) / Dati.SCALA_PASSO; progress = (ora - Dati.SCALA_MIN) / Dati.SCALA_PASSO; contentDescription = tr("Dimensione dell'interfaccia"); progressTintList = android.content.res.ColorStateList.valueOf(v.col.accento); thumbTintList = progressTintList; layoutParams = posto(PIENO, v.dp(44))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(x: SeekBar?, p: Int, da: Boolean) { scelta = Dati.SCALA_MIN + p * Dati.SCALA_PASSO; mostra() }; override fun onStartTrackingTouch(x: SeekBar?) {}; override fun onStopTrackingTouch(x: SeekBar?) {} })
        }
        mostra()
        val c = riquadro(v.fila(v.etichetta(tr("Dimensione dell'interfaccia")).apply { layoutParams = posto(0, peso = 1f) }, percento), barra, prova, usa)
        if (ora != 100) c.addView(v.bottone(tr("Torna alla dimensione normale"), false, alto = 42) { tieni(100) }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(8)) })
        c.addView(v.spiega(tr("Rimpicciolisce o ingrandisce tutto insieme: icone, spazi e testo. Solo su questo dispositivo.")))
    }
    /** A made-up row of the list with two buttons, drawn at the size of `p`. */
    private fun anteprima(p: Vista) = p.colonna(12,
        p.fila(p.testo("A", 17, true, android.graphics.Color.WHITE).apply { gravity = android.view.Gravity.CENTER; background = p.tondo(p.col.pieno, 99); layoutParams = posto(p.dp(42), p.dp(42)) },
            p.colonna(0, p.fila(p.testo("Anna Rossi", 16, true, righe = 1).apply { layoutParams = posto(0, peso = 1f) }, p.testo("09:41", 13, colore = p.col.tenue)), p.testo(tr("Posta nuova"), 15, righe = 1), p.testo(tr("Mittente, oggetto e inizio del messaggio"), 14, colore = p.col.tenue, righe = 1)).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = p.dp(12) } }),
        p.fila(p.bottone(tr("Rispondi"), alto = 40) {}.apply { isClickable = false; layoutParams = posto(GIUSTO) }, p.icona(R.drawable.i_archivia, "", fondo = p.col.velo) {}.apply { isClickable = false; (layoutParams as LinearLayout.LayoutParams).marginStart = p.dp(8) }).apply { layoutParams = posto(sopra = p.dp(10)) }
    ).apply { background = p.tondo(p.col.superficie2, 16) }
    private fun info() {
        val novita = v.spiega("").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; visibility = View.GONE }
        val server = v.testo("", 14, colore = v.col.testo2).apply { visibility = View.GONE; layoutParams = posto(sotto = v.dp(10)) }
        fun dico(io: JSONObject?) { io?.str("version")?.let { server.text = tr("Versione del server: {0}", it); server.visibility = View.VISIBLE } }
        // The server updates by itself too: asked again every time, not remembered.
        dico(Posta.io); if (Dati.accesso(this) != null) fai({ Api.ogg(this, "GET", "/api/me") }, {}) { dico(it) }
        val sola = if (Aggiorna.puoSola) arrayOf<View>(v.scelta(tr("Aggiorna da sola"), Dati.aggiornaSola(this)) { si -> Dati.di(this).edit().putBoolean("aggiornaSola", si).commit() }.apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = v.dp(10) }, v.spiega(tr("Con il Wi-Fi, quando non stai usando Posta. La prima volta Android può chiedere conferma."))) else emptyArray()
        riquadro(v.testo("Posta " + Dati.versione(this), 16, true).apply { layoutParams = posto(sotto = v.dp(4)) }, server, v.bottone(tr("Cerca aggiornamenti"), false, alto = 42) { novita.visibility = View.VISIBLE; novita.text = tr("Cerco…"); Aggiorna.cerca(this) { t -> runOnUiThread { novita.text = t } } }.apply { layoutParams = posto(GIUSTO); setOnLongClickListener { daDove(); true } }, novita, *sola,
            v.spiega(tr("Posta è software libero, con licenza {0}.", "AGPL-3.0")).apply { layoutParams = posto(sopra = v.dp(10)); setOnClickListener { apriNelBrowser("https://github.com/andrea1999-wq/posta-api") } })
    }

    /** Holding "Check for updates": another repo, and the token if it is private. */
    private fun daDove() {
        val f = Foglio(this, tr("Da dove si aggiorna")); val semplice = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val repo = v.campo("", semplice or InputType.TYPE_TEXT_VARIATION_URI).apply { setText(Aggiorna.da(this@Impostazioni)); isSingleLine = true; contentDescription = tr("Repo su GitHub") }
        val gettone = v.campo(tr("Solo se la repo è privata"), semplice or InputType.TYPE_TEXT_VARIATION_PASSWORD).apply { setText(Dati.gettoneGitHub(this@Impostazioni) ?: ""); isSingleLine = true; contentDescription = tr("Token di GitHub") }
        f.corpo.addView(v.etichetta(tr("Repo su GitHub"))); f.corpo.addView(repo); f.corpo.addView(v.etichetta(tr("Token di GitHub")).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = v.dp(16) }); f.corpo.addView(gettone)
        f.corpo.addView(v.spiega(tr("Creane uno che legge soltanto quella repo (Contents: Read-only). Resta su questo telefono e va solo a GitHub.")).apply { layoutParams = posto(sopra = v.dp(8)) })
        f.corpo.addView(v.spiega(tr("Da qualunque parte arrivino, si installano solo versioni firmate con la chiave di questa app.")).apply { layoutParams = posto(sopra = v.dp(12)) })
        val esito = v.testo("", 14.5, true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; visibility = View.GONE; layoutParams = posto(sopra = v.dp(12)) }; f.corpo.addView(esito)
        fun dico(t: String) { esito.text = t; esito.visibility = View.VISIBLE }
        /** What is typed, if it makes sense: the repo (null: ours) and the token. */
        fun scritti(): Pair<String?, String?>? {
            val t = repo.text.toString().trim(); val r = Pacchetto.repo(t); val g = gettone.text.toString().trim()
            if (t.isNotEmpty() && r == null) { dico(tr("Questa non è una repo di GitHub.")); return null }
            if (!g.matches(Regex("[A-Za-z0-9_]*"))) { dico(tr("Questo non sembra un token di GitHub.")); return null }
            nascondiTastiera(); return r.takeIf { it != Pacchetto.repo(Canale.BASE) } to g.ifEmpty { null }
        }
        // Only the answer to the last try is shown.
        var giro = 0
        f.pulsanti(v.bottone(tr("Prova"), false) { scritti()?.let { (r, g) -> val n = ++giro; dico(tr("Provo…")); Aggiorna.prova(this, r, g) { t -> runOnUiThread { if (n == giro) dico(t) } } } },
            v.bottone(tr("Salva")) { scritti()?.let { (r, g) -> Dati.aggiornaDa(this, r, g); f.chiudi(); avviso(tr("Salvato")) } })
        f.apri()
    }

    // ---- posta ----------------------------------------------------------------------------------------

    /** Reading what one receives, and keeping it. */
    private fun lettura() {
        val p = Posta.preferenze; val rileggi = { Posta.letti.clear() }
        riquadro(*si(tr("Segna come letti i messaggi aperti"), "markReadOnOpen"))
        // Un server non ancora aggiornato può non averle.
        if (p.has("alwaysShowImages")) riquadro(*si(tr("Mostra sempre le immagini"), "alwaysShowImages", tr("Le immagini esterne si vedono appena apri un messaggio, senza chiedere. Restano bloccate nello spam, nel cestino e quando il mittente sembra falso. Le scarica il server, ma chi scrive può capire che hai aperto il messaggio.")) { rileggi(); disegna() })
        if (!p.optBoolean("alwaysShowImages")) corpo.addView(domini())
        if (p.has("blockTrackers")) riquadro(*si(tr("Blocca i pixel di tracciamento degli altri"), "blockTrackers", tr("Le immagini invisibili di Amazon, Google, Mailchimp e simili non si scaricano mai, nemmeno quando mostri le immagini o le permetti a un dominio. Il messaggio aperto ti avvisa se ce n'è uno.")) { rileggi(); disegna() })
        if (p.optBoolean("blockTrackers")) corpo.addView(permessi())
        cartella()
        if (p.has("inviteTarget")) inviti()
        scorta()
        corpo.addView(Trasferisci(this).vista)
    }
    private fun scrittura() {
        val p = Posta.preferenze
        corpo.addView(firme())
        val attese = (listOf(0, 5, 10, 20, 30, 40, 50, 60, 120, 300, 600) + p.optInt("undoSendSeconds", 10)).distinct().sorted()
        riquadro(*fra(tr("Dopo “Invia” aspetta"), "undoSendSeconds", attese.map { it to nomeAttesa(it) }), v.spiega(tr("Finché non parte puoi fermare il messaggio con “Annulla” o da “In uscita”. Parte anche se chiudi Posta.")))
        corpo.addView(FileGrandi(this).impostazioni())
    }
    private fun filtri() {
        val p = Posta.preferenze
        riquadro(*si(tr("Posta smart"), "smartInbox", tr("Divide la posta nuova in Persone, Notifiche e Newsletter. Il gruppo di un mittente si corregge dal messaggio aperto.")))
        val categorie = v.colonna(0); corpo.addView(categorie); Categorie(this, categorie)
        val regole = v.colonna(0); corpo.addView(regole); Contrassegni(this, regole)
        if (p.has("spamFilter")) corpo.addView(spam())
        // From the starred list one comes here for the rules, from the menu for the categories.
        for ((quale, x0) in listOf("regole" to regole, "categorie" to categorie)) if (intent.getBooleanExtra(quale, false)) { intent.removeExtra(quale); x0.addOnLayoutChangeListener(object : View.OnLayoutChangeListener { override fun onLayoutChange(x: View, a: Int, b: Int, c: Int, d: Int, e: Int, f: Int, g: Int, h: Int) { if (d - b > 0) { x.removeOnLayoutChangeListener(this); scorre.post { scorre.scrollTo(0, x.top) } } } }) }
    }
    /** The mail kept on this phone, for when the server can't be reached. */
    private fun scorta() {
        val c = v.colonna(0); val quanto = v.spiega("")
        fun conta() { if (Scorta.accesa(this)) fai({ Scorta.peso(this) }, {}) { n -> val o = Scorta.ora(this); quanto.text = tr("Occupa {0}.", android.text.format.Formatter.formatShortFileSize(this, n)) + if (o > 0) " " + tr("Aggiornata: {0}.", Quando.corta(this, o)) else "" } }
        fun giorni() {
            c.removeAllViews(); if (!Scorta.accesa(this)) return
            c.addView(v.segmenti(Scorta.GIORNI.map { tr("{0} giorni", it) }, Scorta.GIORNI.indexOf(Scorta.giorni(this))) { Scorta.giorni(this, Scorta.GIORNI[it]) }.apply { layoutParams = posto(sopra = v.dp(12)) }); c.addView(quanto); conta()
        }
        riquadro(v.scelta(tr("Leggi la posta anche senza server"), Scorta.accesa(this)) { si -> Scorta.accendi(this, si); giorni() }, v.spiega(tr("Tiene su questo telefono, cifrati, i messaggi degli ultimi giorni e gli allegati che apri. Si cancellano quando esci.")), c)
        giorni()
    }
    /** Dove vanno gli appuntamenti (.ics) ricevuti per posta. */
    private fun inviti() {
        val c = v.scheda(); corpo.addView(c)
        fun mostra(l: List<Agenda>, letti: Boolean) {
            c.removeAllViews(); val ora = Posta.preferenze.optString("inviteTarget")
            // Un calendario che non c'è più vale come non aver scelto.
            val voci = listOf("" to tr("Chiedi ogni volta dove metterli")) + l.map { it.id to tr("Nel calendario {0}", it.nome) } + ("app" to tr("Aprili con un'altra app"))
            val nome = tr("Appuntamenti ricevuti per posta")
            c.addView(v.etichetta(nome)); c.addView(v.tendina((voci.find { it.first == ora } ?: voci[0]).second.takeIf { letti || ora.isEmpty() || ora == "app" } ?: "…", nome) { scegli(nome, voci.map { (k, n) -> Voce(n, scelta = k == ora) { Preferenze.cambia(this, "inviteTarget", k) { mostra(l, letti) } } }) })
            c.addView(v.spiega(tr("Vale per gli allegati .ics, come inviti e prenotazioni: li aggiungi con un tocco dal messaggio, e se cambiano si aggiornano lì. La risposta parte solo se la scegli tu.") + if (letti && l.isEmpty()) " " + tr("Per salvarli in Posta collega prima un calendario in cui si può scrivere.") else ""))
        }
        mostra(emptyList(), false)
        fai({ Api.lista(this, "/api/calendars").flatMap { it.optJSONArray("calendars").oggetti() }.map(::Agenda).filter { it.scrive } }, {}) { mostra(it, true) }
    }
    /** L'avviso "Sembra spam" e ciò che il filtro ha imparato. */
    private fun spam(): View {
        val c = v.scheda(*si(tr("Avvisami se un messaggio sembra spam"), "spamFilter", tr("Impara da ciò che segni con “È spam” e “Non è spam”. Il messaggio resta in arrivo: decidi tu. Tutto avviene sul tuo server, che non conserva le parole ma solo impronte illeggibili.")) { Posta.letti.clear(); disegna() })
        if (!Posta.preferenze.optBoolean("spamFilter")) return c
        val quanti = v.spiega(""); lateinit var impara: TextView; lateinit var scorda: TextView
        fun mostra(j: JSONObject) {
            val s = j.optInt("spam"); val b = j.optInt("ham")
            quanti.text = (listOf(tr("Messaggi imparati: {0} di spam, {1} buoni. Per riconoscere le parole ne servono almeno 10 e 10.", s, b)) + j.optJSONArray("errors").oggetti().map { it.optString("error") }).joinToString(" ")
            scorda.visibility = if (s + b > 0) View.VISIBLE else View.GONE
        }
        fun chiama(come: String, via: String) {
            impara.isEnabled = false; scorda.isEnabled = false; impara.text = tr("Un momento…")
            fun pronto() { impara.isEnabled = true; scorda.isEnabled = true; impara.text = tr("Impara dalla posta che ho già") }
            fai({ Api.ogg(this, come, via, tempo = 120_000) }, { e -> pronto(); sbaglio(e) }) { j -> pronto(); mostra(j); Posta.letti.clear() }
        }
        impara = v.bottone(tr("Impara dalla posta che ho già"), false, alto = 42) { chiama("POST", "/api/spam/learn") }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(10)) }
        scorda = v.bottone(tr("Dimentica tutto"), false, nudo = true, alto = 42) { chiedi(tr("Dimentica tutto"), tr("Dimenticare tutto quello che il filtro ha imparato?"), tr("Dimentica tutto"), true) { chiama("DELETE", "/api/spam") } }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(4)); visibility = View.GONE }
        c.addView(impara); c.addView(scorda); c.addView(quanti)
        fai({ Api.ogg(this, "GET", "/api/spam") }, { }) { mostra(it) }
        return c
    }
    private fun nomeAttesa(n: Int) = when { n == 0 -> tr("Non aspettare: parte subito"); n < 60 -> tr("{0} secondi", n); n == 60 -> tr("1 minuto"); else -> tr("{0} minuti", n / 60) }

    /** La firma di tutte le caselle e, per chi ne ha più di una, quelle diverse. */
    private fun firme(): View {
        val c = v.scheda(v.etichetta(tr("Firma"))); val dentro = v.colonna(0); var casella: String? = null
        fun sue() = Posta.preferenze.optJSONObject("signatures") ?: JSONObject()
        fun nome(id: String?) = if (id == null) tr("Tutte le caselle") else (Posta.caselle.find { it.id == id }?.nome ?: "") + if (sue().has(id)) " " + tr("(diversa)") else ""
        fun metti(s: String?, poi: () -> Unit = {}) { val id = casella; if (id == null) Preferenze.cambia(this, "signature", s ?: "", poi) else Preferenze.cambia(this, "signatures", JSONObject(sue().toString()).apply { if (s == null) remove(id) else put(id, s) }, poi) }
        lateinit var quale: TextView
        fun mostra() {
            dentro.removeAllViews(); quale.text = nome(casella); val id = casella; val sua = id != null && sue().has(id)
            if (id != null) dentro.addView(v.scelta(tr("Firma diversa per questa casella"), sua) { si -> metti(if (si) Posta.preferenze.optString("signature") else null) { mostra() } })
            if (id != null && !sua) return
            val salvata = if (id == null) Posta.preferenze.optString("signature") else sue().optString(id)
            val ok = v.bottone(tr("Salva"), alto = 42) {}.apply { visibility = View.GONE; layoutParams = posto(GIUSTO, sopra = v.dp(10)) }
            val t = v.campo(tr("Nessuna firma"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply { setText(salvata); minLines = 3; gravity = Gravity.TOP; filters = arrayOf(InputFilter.LengthFilter(2000)); quandoCambia { ok.visibility = if (it == salvata) View.GONE else View.VISIBLE } }
            ok.setOnClickListener { nascondiTastiera(); metti(t.text.toString()) { avviso(tr("Firma salvata")); mostra() } }
            dentro.addView(t); dentro.addView(ok)
        }
        quale = v.tendina("", tr("Casella della firma")) { scegli(tr("Casella della firma"), (listOf<String?>(null) + Posta.caselle.map { it.id }).map { id -> Voce(nome(id), scelta = id == casella) { casella = id; mostra() } }) }
        if (Posta.caselle.size > 1) c.addView(quale, posto(sotto = v.dp(9)))
        c.addView(dentro); mostra(); return c
    }
    /** A chi si è permesso di sapere quando si aprono i suoi messaggi. Si aggiungono dal messaggio; senza, il riquadro non c'è. */
    private fun permessi(): View {
        val c = v.scheda().apply { visibility = View.GONE }
        fun mostra(l: List<String>) {
            c.removeAllViews(); c.visibility = if (l.isEmpty()) View.GONE else View.VISIBLE
            c.addView(v.etichetta(tr("Possono sapere quando apri i loro messaggi")))
            c.addView(v.lista(l.map { n -> v.fila(v.testo(n, 15.5, righe = 1).apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_chiudi, tr("Togli {0}", n), dentro = 17) { fai({ org.json.JSONArray(Api.testo(this, "DELETE", "/api/pixel-allowed/" + Uri.encode(n))).stringhe() }) { Posta.letti.clear(); mostra(it) } }) }))
        }
        // Un server non ancora aggiornato non ha l'elenco.
        fai({ org.json.JSONArray(Api.testo(this, "GET", "/api/pixel-allowed")).stringhe() }, {}) { mostra(it) }
        return c
    }
    /** I domini le cui immagini si vedono senza chiedere. */
    private fun domini(): View {
        val c = v.scheda(v.etichetta(tr("Mostra sempre le immagini di"))); val elenco = v.colonna(0).apply { addView(v.spiega(tr("Carico…"))) }
        val campo = v.campo("example.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { contentDescription = tr("Dominio da ammettere"); isSingleLine = true; filters = arrayOf(InputFilter.LengthFilter(300)) }
        fun mostra(l: List<JSONObject>) {
            elenco.removeAllViews()
            if (l.isEmpty()) elenco.addView(v.spiega(tr("Nessuno: le immagini restano bloccate finché non le chiedi tu.")).apply { layoutParams = posto(sotto = v.dp(10)) })
            else elenco.addView(v.lista(l.map { d -> val n = d.optString("display"); v.fila(v.testo(n, 15.5, righe = 1).apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_chiudi, tr("Togli {0}", n), dentro = 17) { fai({ org.json.JSONArray(Api.testo(this, "DELETE", "/api/image-domains/" + Uri.encode(d.optString("domain")))).oggetti() }) { Posta.letti.clear(); mostra(it) } }) }))
        }
        c.addView(elenco)
        c.addView(v.fila(campo.apply { layoutParams = posto(0, peso = 1f) }, v.bottone(tr("Aggiungi"), false) { val d = campo.text.toString().trim(); if (d.isNotEmpty()) { nascondiTastiera(); fai({ org.json.JSONArray(Api.testo(this, "POST", "/api/image-domains", JSONObject().put("domain", d))).oggetti() }) { Posta.letti.clear(); campo.setText(""); mostra(it) } } }.apply { layoutParams = posto(GIUSTO).apply { marginStart = v.dp(8) } }))
        c.addView(v.spiega(tr("Vale anche per i sottodomini, mai per i messaggi che falliscono il controllo del mittente (DMARC).")))
        fai({ Api.lista(this, "/api/image-domains") }, { elenco.removeAllViews(); elenco.addView(v.testo(Api.spiega(this, it), 14, colore = v.col.pericolo)) }) { mostra(it) }
        return c
    }

    // ---- notifiche ------------------------------------------------------------------------------------

    private fun notifiche() {
        val a = riquadro(v.etichetta(tr("Su questo dispositivo")), v.scelta(tr("Avvisami della posta nuova"), Dati.avvisi(this)) { si -> Dati.di(this).edit().putBoolean("avvisi", si).commit(); Avvisi.sveglia(this); disegna() })
        if (!Dati.avvisi(this)) return
        si(tr("Solo per i messaggi di persone"), "notifyPeopleOnly").forEach(a::addView)
        a.addView(v.spiega(tr("L'app resta collegata al tuo server: gli avvisi non passano da Google.")))
        if (Posta.preferenze.has("eventReminders")) si(tr("Promemoria degli appuntamenti"), "eventReminders").forEach(a::addView)
        riquadro(*fra(tr("Cosa mostrano"), "notificationContent", listOf("preview" to tr("Mittente, oggetto e inizio del messaggio"), "full" to tr("Mittente e oggetto"), "minimal" to tr("Solo “Nuovo messaggio” e la casella"))))
        fun tasto(n: String, fai: () -> Unit) = v.bottone(n, false, alto = 42, fai = fai).apply { layoutParams = posto(GIUSTO, sopra = v.dp(10)) }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            riquadro(v.testo(tr("Android non lascia mostrare gli avvisi di Posta."), 15.5), tasto(tr("Permetti le notifiche")) { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) })
        if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))
            riquadro(v.spiega(tr("A telefono fermo Android può sospendere il collegamento e gli avvisi arriverebbero in ritardo.")).apply { layoutParams = posto() }, tasto(tr("Lascia attivi gli avvisi a telefono fermo")) { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) })
        Avvisi.canali(this)
        if (getSystemService(NotificationManager::class.java).getNotificationChannel(Avvisi.CANALE_STATO).importance != NotificationManager.IMPORTANCE_NONE)
            riquadro(v.spiega(tr("Per questo Android mostra sempre la notifica “Avvisi attivi”. Puoi spegnere solo quella: la posta nuova continua ad arrivare.")).apply { layoutParams = posto() }, tasto(tr("Nascondi la notifica fissa")) { startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, Avvisi.CANALE_STATO)) })
    }

    // ---- questo telefono ------------------------------------------------------------------------------

    private fun protezione() {
        val b = riquadro(v.etichetta(tr("Blocco dell'app")))
        if (!Blocco.possibile(this)) {
            b.addView(v.spiega(tr("Per chiedere l'impronta o il volto quando si apre Posta, il telefono deve avere un blocco schermo.")))
            b.addView(v.bottone(tr("Imposta il blocco schermo"), false, alto = 42) { try { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } catch (e: ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_SETTINGS)) } }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(10)) })
        } else {
            // Si cambia solo dopo la verifica, sia per accenderlo sia per spegnerlo.
            b.addView(v.scelta(tr("Chiedi impronta o volto per aprire Posta"), Dati.blocco(this)) { si -> Blocco.chiedi(this, if (si) tr("Attiva il blocco di Posta") else tr("Togli il blocco di Posta"), { Dati.di(this).edit().putBoolean("blocco", si).commit(); Blocco.nascondi(this); disegna() }, ::disegna) })
            b.addView(v.spiega(tr("All'apertura e dopo un minuto che non la usi. Va bene anche il PIN del telefono. Le notifiche mostrano comunque chi scrive: cosa si vede lo scegli nelle impostazioni di Posta.")))
        }
    }
    private fun uscita() { corpo.addView(v.bottone(tr("Esci da questo telefono"), false, R.drawable.i_esci, rosso = true) { esci(this) }.apply { layoutParams = posto(sotto = v.dp(12)) }) }

    // ---- server ---------------------------------------------------------------------------------------

    private fun server() {
        val indirizzo = v.campo("https://posta.example.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { isSingleLine = true; contentDescription = tr("Indirizzo di Posta") }
        val esito = v.testo("", 14.5, colore = v.col.pericolo).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; visibility = View.GONE; layoutParams = posto(sopra = v.dp(8)) }
        val impronta = v.testo("", 13).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); setPadding(0, v.dp(8), 0, v.dp(8)) }
        val certificato = v.colonna(0, v.testo(tr("Riconosci questo server?"), 16, true), v.spiega(tr("Il suo certificato è fatto in casa, quindi non lo garantisce nessuno. Confronta l'impronta con quella del server: se è diversa, qualcuno potrebbe essere in mezzo.")), impronta, v.spiega(tr("Se lo accetti, Posta si collegherà solo a chi ha questo certificato."))).apply { background = v.tondo(v.col.superficie2, 18); v.dp(14).let { setPadding(it, it, it, it) }; layoutParams = posto(sopra = v.dp(10)) }
        lateinit var collega: TextView
        fun dice(s: String) { esito.text = s; esito.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE }
        fun pulisci() { vistoPer = null; vistaChiave = null; certificato.visibility = View.GONE; dice(""); collega.text = tr("Collega") }
        fun finito(base: String, chiave: String?, e: Rete.Esito) {
            collega.isEnabled = true
            if (e.errore != null) { pulisci(); dice(tr(e.errore)); return }
            if (!e.ok) { vistoPer = base; vistaChiave = e.chiave; impronta.text = e.impronta; certificato.visibility = View.VISIBLE; collega.text = tr("È il mio server, collega"); return }
            val m = Dati.di(this).edit().putString("indirizzo", base).putString("chiave", chiave)
            // Su un altro server l'accesso e i dati di prima non devono restare.
            if (base != Dati.base(this)) { m.putLong("ultimo", 0).putString("accesso", ""); Scorta.svuota(this); Posta.dimentica() }
            // An invitation link carries both the server and the code to get in.
            if (Dati.accesso(this) == null || base != Dati.base(this)) m.putString("invito", Utenti.codice(indirizzo.text.toString()) ?: "")
            m.commit()
            startActivity(Intent(this, MainActivity::class.java).setAction("it.posta.app.NUOVO").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)); finish()
        }
        collega = v.bottone(tr("Collega")) {
            val base = Rete.indirizzo(indirizzo.text.toString())
            if (base == null) { pulisci(); dice(tr("Indirizzo non valido: deve iniziare con https://")) }
            else { val chiave = if (base == vistoPer) vistaChiave else null; collega.isEnabled = false; dice(""); nascondiTastiera(); fai({ Rete.prova(base, chiave) }) { finito(base, chiave, it) } }
        }
        indirizzo.quandoCambia { pulisci() }
        riquadro(v.etichetta(tr("Indirizzo di Posta")), indirizzo, v.spiega(tr("È lo stesso indirizzo che apriresti nel browser. Se ti hanno invitato, incolla qui il collegamento.")), esito, certificato, collega.apply { layoutParams = posto(sopra = v.dp(12)) })
        pulisci()
    }

    internal companion object {
        fun esci(s: Schermata) = s.chiedi(s.tr("Uscire da Posta?"), s.tr("Per leggere la posta dovrai rientrare con nome utente e password."), s.tr("Esci"), true) {
            s.fai({ try { Api.testo(s, "POST", "/auth/logout") } catch (e: java.io.IOException) { "" } }) { Dati.accesso(s, null); Avvisi.sveglia(s); s.uscito() }
        }
    }
}
