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
class MainActivity : Schermata() {
    private var lista: Scorrevole? = null
    private lateinit var piccolo: TextView; private lateinit var titolo: TextView; private lateinit var sotto1: TextView; private lateinit var vuoto: LinearLayout; private lateinit var vuotoTesto: TextView
    private lateinit var giro: ProgressBar; private lateinit var cerca: EditText; private lateinit var testata: LinearLayout; private lateinit var filtro: TextView; private lateinit var avvisi: LinearLayout
    private lateinit var scelta: LinearLayout; private lateinit var barra: LinearLayout; private lateinit var scrivi: ImageButton
    private lateinit var pagPosta: FrameLayout; private lateinit var pagCartelle: ScrollView; private lateinit var cartelleDentro: LinearLayout; private lateinit var numeretto: TextView
    private var calendario: Calendario? = null
    private lateinit var pagine: FrameLayout
    /** 0 posta, 1 calendario, 2 cartelle. */
    private var pagina = 0
    private var voci: List<Pezzo> = emptyList()
    private val aperte = HashSet<String>(); private val chiuse = HashSet<String>()
    /** I messaggi scelti, quando si agisce su più di uno. */
    private val scelti = LinkedHashSet<Rif>()
    private var caricando = false; private var rileggere = false; private var lette = 1
    override val spazioAvvisi get() = if (lista == null) 14 else 90

    override fun onCreate(b: Bundle?) { super.onCreate(b); pagina = b?.getInt("pagina") ?: 0; Avvisi.canali(this); if (b == null) apri(intent) else avvia() }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putInt("pagina", pagina) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); apri(i) }

    private fun apri(i: Intent) {
        if (Dati.base(this) == null) { startActivity(Intent(this, Impostazioni::class.java)); finish(); return }
        val azione = i.action; val dati = i.data; val dove = Rete.percorso(i.getStringExtra("apri"))
        // Ruotare o riaprire l'app non deve rifare la stessa azione.
        i.removeExtra("apri"); i.data = null; i.action = Intent.ACTION_MAIN
        if (azione == "it.posta.app.NUOVO" || lista == null) avvia()
        if (azione == "it.posta.app.IMPOSTAZIONI") startActivity(Intent(this, Impostazioni::class.java))
        if (dati?.scheme == "it.posta.app") { DalBrowser.torna(this, dati, ::avvia); return }
        if (Dati.accesso(this) == null) return
        if (dati != null && "mailto".equals(dati.scheme, true)) startActivity(Intent(this, Scrivi::class.java).putExtra("mailto", dati.toString()))
        else if (dove != null && dove != "/") vai(Uri.parse("https://x$dove"))
    }
    /** Gli indirizzi degli avvisi: sono quelli della pagina web (web/src/routing.ts). */
    private fun vai(u: Uri) {
        if (u.getQueryParameter("settings") != null) { startActivity(Intent(this, Impostazioni::class.java)); return }
        val p = u.pathSegments
        if (p.firstOrNull() == "calendar" || p.firstOrNull() == "calendario") { pagina(1); return }
        val o = Regex("([A-Za-z0-9_-]{1,64})\\.(\\d{1,20})\\.(\\d{1,10})").matchEntire(u.getQueryParameter("open") ?: "")?.groupValues ?: return
        val cartella = if (p.size >= 3 && p[0] == "mail") p.drop(2).joinToString("/") else "INBOX"
        Posta.aperta = null
        startActivity(Intent(this, Lettura::class.java).putExtra("rif", Rif(o[1], cartella, o[3].toLong(), o[2]).json().toString()))
    }

    private fun avvia() {
        lista = null; calendario = null; scelti.clear(); chiudiFogli()
        if (Dati.accesso(this) == null) { sotto = null; pagina = 0; Accesso(this, ::avvia); return }
        costruisci(); disegna()
        if (Posta.io == null) inizia() else { leggi(false); if (Posta.caselle.isEmpty()) cartelle() }
        if (Build.VERSION.SDK_INT >= 33 && Dati.avvisi(this) && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
    }
    private fun inizia() {
        leggi(true)
        fai({ Api.ogg(this, "GET", "/api/me") }, ::sbaglio) { io ->
            Posta.io = io
            val cambia = segui(this)
            if (cambia) { recreate(); return@fai }
            disegna(); disegnaCartelle()
            Avvisi.sveglia(this)
        }
        cartelle()
        fai({ Api.lista(this, "/api/autosaves") }, {}) { l -> l.firstOrNull()?.let { a -> avviso(tr("Hai un messaggio lasciato a metà"), tr("Riprendi")) { s -> s.startActivity(Intent(s, Scrivi::class.java).putExtra("ripresa", a.getString("id"))) } } }
    }
    /** Le caselle con le loro cartelle, i numeri da leggere e la posta in uscita. */
    internal fun cartelle() {
        fai({ Api.lista(this, "/api/accounts").map(::Casella) }, {}) { l ->
            Posta.caselle = l.onEach { c -> Posta.caselle.find { it.id == c.id }?.let { c.cartelle = it.cartelle; c.errore = it.errore } }
            disegnaCartelle(); disegna()
            fai({ Api.lista(this, "/api/folders").associateBy { it.getString("accountId") } }, {}) { f ->
                for (c in Posta.caselle) f[c.id]?.let { x -> c.cartelle = x.optJSONArray("folders").oggetti().map(::Cartella); c.errore = x.str("error") }
                disegnaCartelle(); disegna()
            }
        }
        fai({ Api.lista(this, "/api/outbox") }, {}) { Posta.uscita = it; disegnaCartelle() }
    }
    private val rinfresca = Runnable { if (lista != null && !isDestroyed) cartelle() }

    // ---- struttura -----------------------------------------------------------------------------------

    private fun costruisci() {
        pagPosta = paginaPosta()
        cartelleDentro = v.colonna(0)
        pagCartelle = ScrollView(this).apply { isVerticalScrollBarEnabled = false; clipToPadding = false; addView(cartelleDentro) }
        numeretto = v.testo("", 11, true, Color.WHITE).apply { background = v.tondo(Colori.ROSSO, 99); gravity = Gravity.CENTER; minWidth = v.dp(19); minHeight = v.dp(19); setPadding(v.dp(5), 0, v.dp(5), 0); visibility = View.GONE }
        barra = v.fila().apply { background = v.tondo(v.col.vetro, 99, v.col.bordoVetro); elevation = v.dp(8).toFloat(); isClickable = true; v.dp(5).let { setPadding(it, it, it, it) } }
        listOf(Triple(tr("Posta"), R.drawable.i_arrivo) { if (pagina == 0) { if (Posta.dove == Dove()) lista?.smoothScrollToPosition(0) else passa(Dove()) } else pagina(0) }, Triple(tr("Calendario"), R.drawable.i_calendario) { pagina(1) }, Triple(tr("Cartelle"), R.drawable.i_cartella) { pagina(2) }, Triple(tr("Opzioni"), R.drawable.i_impostazioni) { startActivity(Intent(this, Impostazioni::class.java)) }).forEachIndexed { i, (n, ic, f) ->
            val col = v.colonna(0, v.figura(ic, v.col.testo2, 22).apply { (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL }, v.testo(n, 11, true, v.col.testo2, 1).apply { gravity = Gravity.CENTER; layoutParams = posto(sopra = v.dp(2)) }).apply { gravity = Gravity.CENTER }
            barra.addView(FrameLayout(this).apply {
                addView(col, FrameLayout.LayoutParams(PIENO, PIENO)); contentDescription = n; isFocusable = true; accessibilityDelegate = Vista.PULSANTE; setOnClickListener { f() }
                if (i == 0) addView(numeretto, FrameLayout.LayoutParams(GIUSTO, v.dp(19), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { leftMargin = v.dp(26); topMargin = v.dp(3) })
            }, posto(0, PIENO, 1f))
        }
        scrivi = v.icona(R.drawable.i_scrivi, tr("Scrivi"), Color.WHITE, misura = 62, dentro = 24) { if (pagina == 1) calendario?.nuovo() else startActivity(Intent(this, Scrivi::class.java)) }.apply { background = v.tocco(v.tondo(v.col.pieno, 99)); elevation = v.dp(8).toFloat() }
        pagine = FrameLayout(this)
        val tutto = FrameLayout(this).apply {
            addView(pagine, FrameLayout.LayoutParams(PIENO, PIENO))
            addView(barra, FrameLayout.LayoutParams(PIENO, v.dp(62), Gravity.BOTTOM).apply { leftMargin = v.dp(14) })
            addView(scrivi, FrameLayout.LayoutParams(v.dp(62), v.dp(62), Gravity.BOTTOM or Gravity.END).apply { rightMargin = v.dp(14) })
        }
        sotto = { b ->
            for (x in listOf(barra, scrivi)) (x.layoutParams as FrameLayout.LayoutParams).let { it.bottomMargin = b + v.dp(14); x.layoutParams = it }
            val piede = b + v.dp(96); lista?.setPadding(0, v.dp(58), 0, piede); pagCartelle.setPadding(0, 0, 0, piede); calendario?.piede(piede)
        }
        mostra(tutto)
        disegnaCartelle(); pagina(pagina)
    }
    private fun pagina(n: Int) {
        if (lista == null) return
        nascondiTastiera(); pagina = n
        if (n == 1 && calendario == null) calendario = Calendario(this).also { it.piede(lista!!.paddingBottom) }
        val x = when (n) { 1 -> calendario!!.vista; 2 -> pagCartelle; else -> pagPosta }
        if (pagine.getChildAt(0) !== x) { pagine.removeAllViews(); pagine.addView(x, FrameLayout.LayoutParams(PIENO, PIENO)) }
        for (i in 0 until barra.childCount) { val si = i == n; val b = barra.getChildAt(i) as FrameLayout; b.isSelected = si; b.background = v.tocco(if (si) v.tondo(v.col.attivo, 99) else null, 99); val c = b.getChildAt(0) as LinearLayout; val t = if (si) v.col.accento else v.col.testo2; (c.getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(t); (c.getChildAt(1) as TextView).setTextColor(t) }
        scrivi.visibility = if (n == 2) View.GONE else View.VISIBLE
        scrivi.setImageResource(if (n == 1) R.drawable.i_piu else R.drawable.i_scrivi); (if (n == 1) tr("Nuovo evento") else tr("Scrivi")).let { scrivi.contentDescription = it; scrivi.tooltipText = it }
        (barra.layoutParams as FrameLayout.LayoutParams).rightMargin = v.dp(if (n == 2) 14 else 86); barra.requestLayout()
        if (n == 1) calendario!!.leggi() else if (n == 2) cartelle()
    }

    // ---- elenco --------------------------------------------------------------------------------------

    private fun paginaPosta(): FrameLayout {
        titolo = v.testo("", 34, true, righe = 2); sotto1 = v.testo("", 15, colore = v.col.tenue, righe = 1)
        cerca = v.cerca(tr("Cerca in questa cartella"), v.col.superficie)
        cerca.setOnEditorActionListener { _, _, _ -> nascondiTastiera(); passa(Posta.dove.copy(cerca = cerca.text.toString().trim())); true }
        cerca.setText(Posta.dove.cerca)
        cerca.addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { if (s.isNullOrEmpty() && Posta.dove.cerca.isNotEmpty()) passa(Posta.dove.copy(cerca = "")) } })
        avvisi = v.colonna(0)
        val cima = v.colonna(0, titolo.apply { layoutParams = posto(lato = v.dp(8)) }, sotto1.apply { layoutParams = posto(lato = v.dp(8), sotto = v.dp(14)) }, cerca, avvisi).apply { setPadding(v.dp(12), v.dp(8), v.dp(12), v.dp(12)) }
        val l = Scorrevole(this).apply {
            divider = null; setBackgroundColor(Color.TRANSPARENT); selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT); isVerticalScrollBarEnabled = false; clipToPadding = false; itemsCanFocus = true
            addHeaderView(cima, null, false); adapter = Righe()
            setOnItemClickListener { _, _, n, _ -> rigaA(n)?.let { if (scelti.isNotEmpty()) scegliRiga(it) else leggiRiga(it) } }
            setOnItemLongClickListener { _, _, n, _ -> rigaA(n)?.let { r -> Azioni.menu(this@MainActivity, r, { scegliRiga(r) }) { disegna() } }; true }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(x: AbsListView?, s: Int) {}
                override fun onScroll(x: AbsListView?, primo: Int, visti: Int, tutti: Int) {
                    if (!::testata.isInitialized) return // chiamato già mentre lo si imposta
                    if (voci.isNotEmpty() && primo + visti > tutti - 12) ancora()
                    val su = primo > 0 || cima.top < v.dp(6)
                    if ((piccolo.visibility == View.VISIBLE) != su) { piccolo.visibility = if (su) View.VISIBLE else View.INVISIBLE; testata.setBackgroundColor(if (su) (if (v.col.scuro) 0xEB000000.toInt() else 0xEBF2F3F7.toInt()) else Color.TRANSPARENT) }
                }
            })
            gesto = { destra, n -> if (scelti.isNotEmpty()) null else rigaA(n)?.let { aspettoGesto(azioneGesto(destra), it) } }
            fatto = { destra, n -> rigaA(n)?.let { agisci(azioneGesto(destra), it) } ?: false }
            tira = { q -> giro.visibility = if (q > 0 || caricando) View.VISIBLE else View.GONE; giro.alpha = if (caricando) 1f else q }
            tirato = { leggi(false, fresco = true); cartelle() }
        }
        lista = l
        piccolo = v.testo("", 17, true, righe = 1).apply { visibility = View.INVISIBLE }
        filtro = v.testo(tr("Da leggere"), 14.5, true).apply { gravity = Gravity.CENTER; minHeight = v.dp(42); setPadding(v.dp(16), 0, v.dp(16), 0); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { passa(Posta.dove.copy(nonLetti = !Posta.dove.nonLetti)) } }
        testata = v.fila(piccolo.apply { layoutParams = posto(0, peso = 1f, lato = v.dp(8)) }, filtro, v.gruppo(v.icona(R.drawable.i_tutti_letti, tr("Segna tutto come letto")) { tuttoLetto(Posta.dove) }, v.icona(R.drawable.i_aggiorna, tr("Aggiorna"), dentro = 18) { leggi(false, fresco = true); cartelle() }).apply { layoutParams = posto(GIUSTO).apply { marginStart = v.dp(8) } }).apply { setPadding(v.dp(12), 0, v.dp(12), 0) }
        scelta = v.fila().apply { background = v.tondo(v.col.vetro, 99, v.col.bordoVetro); elevation = v.dp(6).toFloat(); isClickable = true; setPadding(v.dp(16), 0, v.dp(4), 0); visibility = View.GONE }
        vuotoTesto = v.testo("", 15.5, colore = v.col.tenue).apply { gravity = Gravity.CENTER; layoutParams = posto(sopra = v.dp(10)) }
        vuoto = v.colonna(0, v.figura(R.drawable.i_segna_letti, v.col.velata(v.col.tenue, .55f), 34), vuotoTesto).apply { gravity = Gravity.CENTER; setPadding(v.dp(32), v.dp(160), v.dp(32), 0) }
        giro = v.aspetta()
        return FrameLayout(this).apply {
            addView(l, FrameLayout.LayoutParams(PIENO, PIENO)); addView(vuoto, FrameLayout.LayoutParams(PIENO, PIENO))
            addView(testata, FrameLayout.LayoutParams(PIENO, v.dp(58), Gravity.TOP)); addView(scelta, FrameLayout.LayoutParams(PIENO, v.dp(50), Gravity.TOP).apply { v.dp(10).let { setMargins(it, v.dp(4), it, 0) } })
            addView(giro, FrameLayout.LayoutParams(v.dp(34), v.dp(34), Gravity.TOP or Gravity.START).apply { topMargin = v.dp(12); leftMargin = v.dp(18) })
        }
    }
    private fun rigaA(n: Int) = voci.getOrNull(n - 1)?.cosa as? Riga
    private fun scegliRiga(r: Riga) { if (!scelti.remove(r.testa.rif)) scelti += r.testa.rif; disegna() }
    private fun disegnaScelta(righe: List<Riga>) {
        scelti.retainAll(righe.mapTo(HashSet()) { it.testa.rif })
        scelta.visibility = if (scelti.isEmpty()) View.GONE else View.VISIBLE; testata.visibility = if (scelti.isEmpty()) View.VISIBLE else View.INVISIBLE
        if (scelti.isEmpty()) return
        val l = righe.filter { it.testa.rif in scelti }; val daLeggere = l.any { !it.letta }; val senza = l.any { !it.stella }
        fun via(f: () -> Unit) = { f(); scelti.clear(); disegna() }
        scelta.removeAllViews()
        scelta.addView(v.testo(if (l.size == 1) tr("{0} scelto", 1) else tr("{0} scelti", l.size), 14.5, true, righe = 1), posto(0, peso = 1f))
        fun una(i: Int, n: String, f: () -> Unit) = scelta.addView(v.icona(i, n, misura = 40, dentro = 19, fai = f))
        una(if (daLeggere) R.drawable.i_letto else R.drawable.i_non_letto, if (daLeggere) tr("Segna letti") else tr("Segna da leggere"), via { Azioni.letti(this, l, daLeggere) })
        una(R.drawable.i_bandiera, if (senza) tr("Segna importanti") else tr("Togli importanti"), via { Azioni.stelle(this, l, senza) })
        una(R.drawable.i_archivia, tr("Archivia"), via { Azioni.archivia(this, l) })
        una(R.drawable.i_sveglia, tr("Posticipa")) { Azioni.quando(this, tr("Posticipa")) { via { Azioni.posticipa(this, l, it) }() } }
        if (l.all { it.testa.rif.casella == l[0].testa.rif.casella }) una(R.drawable.i_sposta, tr("Sposta in…")) { Azioni.scegliCartella(this, l, via { }) }
        una(R.drawable.i_elimina, tr("Elimina"), via { Azioni.elimina(this, l) })
        una(R.drawable.i_chiudi, tr("Annulla la scelta"), via { })
    }
    private fun tuttoLetto(d: Dove) = fai({ Api.ogg(this, "POST", "/api/folders/read", JSONObject().put("accountId", d.casella ?: JSONObject.NULL).put("folder", d.cartella), 60_000) }) { j ->
        val fatti = j.optJSONArray("marked").oggetti().flatMap { m -> val u = m.getJSONArray("uids"); (0 until u.length()).map { Rif(m.getString("accountId"), m.getString("folder"), u.getLong(it), m.getString("uidValidity")).json() } }
        val errore = j.optJSONArray("errors").oggetti().firstOrNull()
        if (errore != null) avviso(errore.optString("error"))
        else if (fatti.isEmpty()) avviso(tr("Non c'era niente da leggere"))
        else avviso(if (fatti.size == 1) tr("Un messaggio segnato letto") else tr("{0} messaggi segnati letti", fatti.size), tr("Annulla")) { s ->
            s.fai({ fatti.chunked(1000).forEach { Api.testo(s, "POST", "/api/messages/actions", JSONObject().put("messages", org.json.JSONArray(it)).put("action", JSONObject().put("type", "seen").put("value", false)), 60_000) } }) { novita() } }
        nuovaPosta()
    }

    // ---- cartelle ------------------------------------------------------------------------------------

    private fun disegnaCartelle() {
        if (lista == null) return
        val da = Posta.caselle.sumOf { it.daLeggere }
        numeretto.text = if (da > 99) "99+" else da.toString(); numeretto.visibility = if (da > 0) View.VISIBLE else View.GONE
        cartelleDentro.removeAllViews()
        cartelleDentro.addView(v.testo(tr("Cartelle"), 34, true).apply { setPadding(v.dp(20), v.dp(26), v.dp(20), v.dp(14)) })
        val d = Posta.dove; val molte = Posta.caselle.size > 1
        fun riquadro() = v.colonna(0).apply { background = v.tondo(v.col.superficie, 24); clipToOutline = true; cartelleDentro.addView(this, posto(lato = v.dp(12), sotto = v.dp(12))) }
        fun LinearLayout.voce(icona: Int, nome: String, n: Int, scelta: Boolean, rientro: Int = 0, rosso: Boolean = false, lungo: (() -> Unit)? = null, fai: () -> Unit) {
            if (childCount > 0) addView(v.linea())
            val tinta = if (scelta) v.col.accento else if (rosso) v.col.pericolo else v.col.testo
            addView(v.fila(v.figura(icona, if (rosso) v.col.pericolo else v.col.accento, 21), v.testo(nome, 16, scelta || n > 0, tinta, 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(14) } }, v.testo(if (n > 0) n.toString() else "", 14, true, if (scelta) v.col.accento else v.col.testo2)).apply {
                setPadding(v.dp(20 + rientro), 0, v.dp(20), 0); minimumHeight = v.dp(54); background = v.tocco(android.graphics.drawable.ColorDrawable(if (scelta) v.col.attivo else Color.TRANSPARENT)); isSelected = scelta; accessibilityDelegate = Vista.PULSANTE
                setOnClickListener { fai() }; if (lungo != null) setOnLongClickListener { lungo(); true }
            })
        }
        fun lette(x: Dove): () -> Unit = { scegli(null, listOf(Voce(tr("Segna tutto come letto"), R.drawable.i_tutti_letti) { scegli(tr("Segna tutto come letto?"), listOf(Voce(tr("Continua"), rosso = true) { tuttoLetto(x) })) })) }
        if (molte) {
            cartelleDentro.addView(v.fila(v.figura(R.drawable.i_tutte, v.col.tenue, 15), v.testo(tr("Tutte le caselle"), 14, true, v.col.testo2, 1).apply { layoutParams = posto(GIUSTO).apply { marginStart = v.dp(9) } }).apply { setPadding(v.dp(20), 0, v.dp(32), v.dp(8)) }, posto(lato = v.dp(12)))
            val inviati = Dove(cartella = Dove.INVIATI)
            riquadro().run {
                voce(R.drawable.i_arrivo, tr("Posta in arrivo"), da, d.casella == null && d.unificata == null, lungo = lette(Dove())) { passa(Dove()) }
                voce(R.drawable.i_invia, tr("Inviati"), 0, d.tuttiInviati) { passa(inviati) }
                voce(R.drawable.i_stella, tr("Contrassegnate"), 0, d.unificata == "flagged") { passa(Dove(cartella = "\\Flagged")) }
                voce(R.drawable.i_spam, tr("Spam"), 0, d.unificata == "junk") { passa(Dove(cartella = "\\Junk")) }
                voce(Azioni.icona("trash"), tr("Cestino"), 0, d.unificata == "trash") { passa(Dove(cartella = "\\Trash")) }
            }
        }
        riquadro().run {
            voce(R.drawable.i_calendario, tr("Calendario"), 0, false) { pagina(1) }
            if (Posta.caselle.isNotEmpty()) voce(R.drawable.i_iscrizioni, tr("Iscrizioni"), 0, false) { Iscrizioni(this@MainActivity) { c, chi -> passa(Dove(c, cerca = chi)) } }
            if (Posta.uscita.isNotEmpty()) voce(R.drawable.i_orologio, tr("Posta in uscita"), Posta.uscita.size, false, rosso = Posta.uscita.any { it.optString("state") == "failed" }) { Uscita(this@MainActivity) { disegnaCartelle(); leggi(false) } }
        }
        for (c in Posta.caselle) {
            val chiusa = c.id in chiuse
            cartelleDentro.addView(v.fila(v.figura(if (chiusa) R.drawable.i_destra else R.drawable.i_giu, v.col.tenue, 15), View(this).apply { background = v.tondo(c.colore, 5); layoutParams = posto(v.dp(9), v.dp(9), lato = v.dp(9)) }, v.testo(c.nome.ifBlank { c.email }, 14, true, v.col.testo2, 1)).apply { setPadding(v.dp(20), v.dp(10), v.dp(32), v.dp(8)); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { if (!chiuse.remove(c.id)) chiuse += c.id; disegnaCartelle() } }, posto(lato = v.dp(12)))
            if (chiusa) continue
            c.errore?.let { e -> cartelleDentro.addView(v.testo(e, 14, colore = v.col.pericolo).apply { setPadding(v.dp(32), 0, v.dp(32), v.dp(10)) }) }
            if (c.cartelle == null) { if (c.errore == null) cartelleDentro.addView(v.gira()); continue }
            if (c.cartelle!!.isEmpty()) continue
            riquadro().run { for (f in c.ordinate()) if (f.apribile) voce(Azioni.icona(f.uso), nomeCartella(f), if (f.uso in listOf("sent", "drafts", "trash", "snoozed")) 0 else f.nonLetti, (d.casella == c.id || d.casella == null && !molte) && d.cartella == f.percorso, if (f.uso == null) f.dentro * 16 else 0, lungo = lette(Dove(c.id, f.percorso))) { passa(Dove(c.id, f.percorso)) } }
        }
        if (Posta.io != null) riquadro().addView(v.fila(v.testo(Posta.io!!.optString("name"), 16, righe = 1).apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_caselle, tr("Caselle")) { Caselle(this) { cartelle(); leggi(false) } }, v.icona(R.drawable.i_impostazioni, tr("Impostazioni")) { startActivity(Intent(this, Impostazioni::class.java)) }, v.icona(R.drawable.i_esci, tr("Esci")) { Impostazioni.esci(this) }).apply { setPadding(v.dp(20), v.dp(7), v.dp(12), v.dp(7)) })
    }
    private fun passa(d: Dove) {
        Posta.svuota(d); lette = 1; caricando = false; scelti.clear(); aperte.clear()
        if (cerca.text.toString() != d.cerca) cerca.setText(d.cerca)
        if (pagina != 0) pagina(0)
        disegna(); disegnaCartelle(); lista?.setSelection(0); leggi(true)
    }

    private fun chiesta(d: Dove, cursore: String?, svelta: Boolean, fresco: Boolean): JSONObject {
        val p = ArrayList<String>()
        if (d.casella != null) { p += "accountId=" + Api.q(d.casella); p += "folder=" + Api.q(d.cartella) } else if (d.unificata != null) p += "folder=" + Api.q(d.cartella)
        if (cursore != null) p += "cursor=" + Api.q(cursore)
        if (d.cerca.isNotEmpty()) p += "q=" + Api.q(d.cerca)
        if (d.nonLetti) p += "unread=1"
        if (svelta) p += "quick=1"
        if (fresco) p += "fresh=1"
        return Api.ogg(this, "GET", "/api/messages?" + p.joinToString("&"), tempo = 60_000)
    }
    private fun messaggi(j: JSONObject, k: String) = j.optJSONArray(k).oggetti().map(::Messaggio)
    /** La prima pagina. `svelta`: prima ciò che il server ricorda già, poi quella vera. */
    private fun leggi(svelta: Boolean, fresco: Boolean = false) {
        if (caricando) { rileggere = true; return }
        val d = Posta.dove; val g = Azioni.giro
        caricando = true; giro.visibility = if (Posta.messaggi.isEmpty() || fresco) View.VISIBLE else View.GONE; giro.alpha = 1f
        fun fine() { if (d != Posta.dove) return; caricando = false; giro.visibility = View.GONE; disegna(); if (rileggere) { rileggere = false; leggi(false) } }
        fai({ val j = chiesta(d, null, svelta, fresco); Triple(j, messaggi(j, "messages"), messaggi(j, "related")) }, { e -> fine(); if (d == Posta.dove) { if (Posta.messaggi.isEmpty()) { vuotoTesto.text = Api.spiega(this, e); vuoto.visibility = View.VISIBLE } else sbaglio(e) } }) { (j, nuovi, altri) ->
            if (d != Posta.dove) return@fai
            // Un'azione partita nel frattempo rende vecchia questa risposta.
            if (Posta.arrivata && (g != Azioni.giro || Azioni.inCorso > 0)) { rileggere = Azioni.inCorso == 0; fine(); return@fai }
            Posta.arrivata = true
            val ci = nuovi.mapTo(HashSet()) { it.rif }; val fondo = nuovi.lastOrNull()?.data ?: 0
            if (lette > 1 && !j.optBoolean("reset")) { Posta.messaggi = nuovi + Posta.messaggi.filter { it.rif !in ci && it.data < fondo }; Posta.altri = (altri + Posta.altri).distinctBy { it.rif } }
            else { Posta.messaggi = nuovi; Posta.altri = altri; Posta.cursore = j.str("cursor"); lette = 1 }
            j.optJSONArray("errors").oggetti().firstOrNull()?.let { x -> avviso(Posta.caselle.find { it.id == x.optString("accountId") }?.nome.let { n -> if (n == null) "" else "$n: " } + x.optString("error")) }
            if (j.optBoolean("stale")) rileggere = true
            fine()
        }
    }
    private fun ancora() {
        val c = Posta.cursore ?: return; val d = Posta.dove; val g = Azioni.giro
        if (caricando) return
        caricando = true
        fai({ val j = chiesta(d, c, false, false); Triple(j, messaggi(j, "messages"), messaggi(j, "related")) }, { e -> if (d == Posta.dove) { caricando = false; Posta.cursore = null; sbaglio(e) } }) { (j, nuovi, altri) ->
            if (d != Posta.dove) return@fai
            caricando = false
            if (g != Azioni.giro) return@fai
            lette++
            Posta.messaggi = (Posta.messaggi + nuovi).distinctBy { it.rif }; Posta.altri = (Posta.altri + altri).distinctBy { it.rif }; Posta.cursore = j.str("cursor")
            disegna()
        }
    }

    override fun ridisegna() { disegna() }
    private fun disegna() {
        val l = lista ?: return
        val d = Posta.dove; val uso = d.unificata ?: if (d.casella == null) "inbox" else Posta.uso(d.casella, d.cartella)
        val casella = Posta.caselle.find { it.id == d.casella }; val cartella = casella?.cartelle?.find { it.percorso == d.cartella }
        val nome = when (d.unificata) { "flagged" -> tr("Contrassegnate"); "junk" -> tr("Spam"); "trash" -> tr("Cestino"); "sent" -> tr("Inviati"); else -> null } ?: if (d.casella == null) tr("Posta in arrivo") else cartella?.let(::nomeCartella) ?: if (d.cartella == "INBOX") tr("Posta in arrivo") else d.cartella
        titolo.text = nome; piccolo.text = nome
        val da = if (d.unificata != null) 0 else if (d.casella == null) Posta.caselle.sumOf { it.daLeggere } else cartella?.nonLetti ?: 0
        sotto1.text = listOfNotNull(if (Posta.caselle.size > 1) (if (d.casella == null) tr("Tutte le caselle") else casella?.nome) else null, if (d.unificata != null) null else if (da > 0) tr("{0} da leggere", da) else if (Posta.caselle.any { it.cartelle == null && it.errore == null }) null else tr("Niente da leggere")).joinToString(" · ").ifEmpty { " " }
        cerca.hint = if (d.casella == null && Posta.caselle.size > 1) tr("Cerca in tutte le caselle") else tr("Cerca in questa cartella")
        filtro.background = v.tocco(v.tondo(if (d.nonLetti) v.col.pieno else v.col.superficie, 99)); filtro.setTextColor(if (d.nonLetti) Color.WHITE else v.col.testo2); filtro.isSelected = d.nonLetti
        avvisi.removeAllViews()
        if (Posta.io?.optBoolean("hasPassword") == true && Posta.io?.optBoolean("twoFactor") == false && Posta.caselle.isNotEmpty()) avvisi.addView(v.fila(v.testo(tr("Proteggi la tua posta con la verifica in due passaggi."), 14.5).apply { layoutParams = posto(0, peso = 1f).apply { marginEnd = v.dp(12) } }, v.bottone(tr("Attiva"), alto = 42) { startActivity(Intent(this, Impostazioni::class.java).putExtra("scheda", 3)) }).apply { background = v.tondo(v.col.attivo, 20); setPadding(v.dp(16), v.dp(11), v.dp(14), v.dp(11)) }, posto(sopra = v.dp(12)))
        if (Posta.io != null && Posta.caselle.isEmpty() && Posta.arrivata) avvisi.addView(v.scheda(v.testo(tr("Collega la prima casella"), 18, true), v.spiega(tr("Aggiungi una casella di posta per cominciare.")), v.bottone(tr("Aggiungi casella"), icona = R.drawable.i_piu) { Caselle(this) { cartelle(); leggi(false) } }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(12)) }), posto(sopra = v.dp(12)))
        val righe = Conversazioni.raggruppa(Posta.messaggi, Posta.altri, uso != "drafts" && d.cerca.isEmpty())
        val smart = uso == "inbox" && d.cerca.isEmpty() && !d.nonLetti && Posta.preferenze.optBoolean("smartInbox")
        fun scheda(x: List<Any>) = x.mapIndexed { i, c -> Pezzo(c, i == 0, i == x.size - 1) }
        voci = if (smart) {
            val g = righe.groupBy { if (it.letta && it.testa.rif !in Posta.tieni) "seen" else it.gruppo }
            listOf("person" to tr("Persone"), "notification" to tr("Notifiche"), "newsletter" to tr("Newsletter"), "seen" to tr("Già letti")).flatMap { (k, n) ->
                val r = g[k] ?: return@flatMap emptyList(); val tutte = k in listOf("person", "seen") || k in aperte || r.size <= 5
                scheda(listOf<Any>(Testa(k, n, r)) + (if (tutte) r else r.take(4)) + if (tutte) emptyList() else listOf(Altri(k, r.size - 4)))
            }
        } else scheda(righe)
        disegnaScelta(righe)
        vuoto.visibility = if (voci.isEmpty() && !caricando && Posta.arrivata && Posta.caselle.isNotEmpty()) View.VISIBLE else View.GONE
        if (!caricando) vuotoTesto.text = if (d.cerca.isNotEmpty()) tr("Nessun messaggio trovato.") else if (d.nonLetti) tr("Hai letto tutto.") else tr("Qui non c’è niente.")
        ((l.adapter as HeaderViewListAdapter).wrappedAdapter as Righe).notifyDataSetChanged()
    }
    private inner class Righe : BaseAdapter() {
        override fun getCount() = voci.size
        override fun getItem(n: Int) = voci[n].cosa
        override fun getItemId(n: Int) = n.toLong()
        override fun getViewTypeCount() = 3
        override fun getItemViewType(n: Int) = when (voci[n].cosa) { is Riga -> 0; is Testa -> 1; else -> 2 }
        override fun isEnabled(n: Int) = voci[n].cosa is Riga
        override fun areAllItemsEnabled() = false
        override fun getView(n: Int, x: View?, p: ViewGroup): View {
            val q = voci[n]; val s = this@MainActivity
            return when (val r = q.cosa) {
                is Riga -> ((x as? VistaRiga) ?: VistaRiga(s) { vr -> (0 until lista!!.childCount).firstOrNull { lista!!.getChildAt(it) === vr }?.let { rigaA(lista!!.firstVisiblePosition + it) }?.let(::scegliRiga) }).apply { riempi(s, q, Posta.uso(r.testa.rif.casella, r.testa.rif.cartella) in listOf("sent", "drafts"), r.testa.rif in scelti, Posta.dove.casella == null && Posta.caselle.size > 1) }
                is Testa -> Carta(s).apply {
                    angoli(q); val tinta = when (r.quale) { "person" -> v.col.persona; "notification" -> v.col.notifica; "newsletter" -> v.col.giornale; else -> v.col.tenue }
                    val f = v.fila(v.figura(when (r.quale) { "person" -> R.drawable.i_persone; "notification" -> R.drawable.i_campana; "newsletter" -> R.drawable.i_giornale; else -> R.drawable.i_letto }, tinta, 16), v.testo(r.nome, 16, true, tinta).apply { layoutParams = posto(GIUSTO).apply { marginStart = v.dp(8) } }).apply { setPadding(v.dp(19), v.dp(6), v.dp(9), 0); minimumHeight = v.dp(50) }
                    if (r.quale != "seen") { f.addView(v.testo(r.righe.size.toString(), 13, true, v.col.tenue), posto(0, peso = 1f).apply { marginStart = v.dp(8) }); f.addView(v.icona(R.drawable.i_segna_letti, tr("Segna tutti letti"), dentro = 18) { Azioni.letti(s, r.righe, true); r.righe.forEach { Posta.tieni -= it.testa.rif }; disegna() }); f.addView(v.icona(R.drawable.i_archivia, tr("Archivia tutti"), dentro = 18) { Azioni.archivia(s, r.righe); disegna() }) }
                    carta.addView(f)
                }
                else -> Carta(s).apply { angoli(q); carta.addView(v.testo(v.conIcona(tr("Mostra altri {0}", (r as Altri).quanti), R.drawable.i_giu, v.col.accento, 15), 14.5, true, v.col.accento).apply { gravity = Gravity.CENTER; minHeight = v.dp(48); background = v.tocco(null); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { aperte += r.quale; disegna() } }) }
            }
        }
    }

    private fun azioneGesto(destra: Boolean) = Posta.preferenze.optString(if (destra) "swipeRight" else "swipeLeft", if (destra) "archive" else "delete")
    private fun aspettoGesto(a: String, r: Riga): Pair<Int, Int>? = when (a) {
        "delete" -> 0xFFE0323C.toInt() to R.drawable.i_elimina
        "archive" -> if (Posta.uso(r.testa.rif.casella, r.testa.rif.cartella) == "archive") null else 0xFF16A34A.toInt() to R.drawable.i_archivia
        "toggleRead" -> 0xFF1A68F5.toInt() to if (r.letta) R.drawable.i_non_letto else R.drawable.i_letto
        "toggleFlag" -> 0xFFB87D00.toInt() to R.drawable.i_bandiera
        "snooze" -> if (Posta.uso(r.testa.rif.casella, r.testa.rif.cartella) == "snoozed") null else 0xFF7C4BD0.toInt() to R.drawable.i_sveglia
        else -> null
    }
    private fun agisci(a: String, r: Riga): Boolean {
        val via = when (a) {
            "delete" -> { Azioni.elimina(this, r); Posta.messaggi.none { it.rif == r.testa.rif } }
            "archive" -> { Azioni.archivia(this, r); true }
            "toggleRead" -> { Azioni.letto(this, r, !r.letta); false }
            "toggleFlag" -> { Azioni.stella(this, r, !r.stella); false }
            "snooze" -> { Azioni.posticipa(this, listOf(r), java.time.LocalDate.now().plusDays(1).atTime(8, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()); true }
            else -> false
        }
        if (via) disegna() else FILO.postDelayed({ if (!isDestroyed) disegna() }, 170)
        return via
    }
    private fun leggiRiga(r: Riga) {
        if (r.testa.bozza || Posta.uso(r.testa.rif.casella, r.testa.rif.cartella) == "drafts") { startActivity(Intent(this, Scrivi::class.java).putExtra("bozza", r.testa.rif.json().toString())); return }
        Posta.aperta = r
        startActivity(Intent(this, Lettura::class.java).putExtra("rif", r.testa.rif.json().toString()))
    }

    override fun nuovaPosta() {
        if (lista == null) return
        if (Dati.accesso(this) == null) { uscito(); return }
        disegna(); leggi(false); FILO.removeCallbacks(rinfresca); FILO.postDelayed(rinfresca, 1200)
    }
    override fun onResume() { super.onResume(); if (lista != null && Posta.io != null) { if (Dati.accesso(this) == null) { uscito(); return }; if (segui(this)) { recreate(); return }; disegna(); leggi(false); cartelle(); if (pagina == 1) calendario?.leggi() } }
    override fun onPause() { super.onPause(); if (Dati.base(this) != null) Avvisi.sveglia(this); Aggiorna.cerca(this) }
    override fun indietro() {
        when {
            Blocco.chiuso(this) || lista == null -> moveTaskToBack(true)
            scelti.isNotEmpty() -> { scelti.clear(); disegna() }
            pagina != 0 -> pagina(0)
            Posta.dove != Dove() -> passa(Dove())
            else -> moveTaskToBack(true)
        }
    }
    internal companion object {
        /** Tema, tinta e lingua scelti in Posta valgono anche qui. Vero se è cambiato qualcosa. */
        fun segui(c: android.content.Context): Boolean {
            val p = Posta.preferenze; val d = Dati.di(c); val prima = d.getString("tema", null) to d.getString("accento", null)
            d.edit().putString("tema", p.str("theme")).putString("accento", p.str("accent")).commit()
            val lingua = Testi.segui(c, p.str("language"))
            if (lingua) Avvisi.canali(c)
            fun t(s: String?) = s ?: "system"
            return lingua || t(prima.first) != t(p.str("theme")) || (prima.second ?: "blue") != (p.str("accent") ?: "blue")
        }
    }
}
