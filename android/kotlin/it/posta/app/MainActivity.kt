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
    /** The header, always in sight: folder and view, starred to read, search. Under it, moving with the list, the mailbox. */
    private lateinit var titolo: TextView; private lateinit var vista: TextView; private lateinit var stelle: FrameLayout; private lateinit var quanteStelle: TextView; private lateinit var lente: ImageButton; /** The way back to every mailbox's inbox, when looking elsewhere. */ private lateinit var tutteLe: ImageButton; private lateinit var cercaDove: FrameLayout
    private lateinit var account: TextView; private lateinit var daLeggere: TextView; private lateinit var tutti: ImageButton; private var tinteAperte = false
    private lateinit var vuoto: LinearLayout; private lateinit var vuotoTesto: TextView
    private lateinit var giro: ProgressBar; private lateinit var altre: ProgressBar; private lateinit var cerca: TextView; private lateinit var ricerca: Ricerca; private lateinit var testata: LinearLayout; private lateinit var avvisi: LinearLayout
    private lateinit var scelta: LinearLayout; private lateinit var scrivi: ImageButton
    private lateinit var pagPosta: FrameLayout; private lateinit var cartelleDentro: LinearLayout
    /** Il menu che entra da sinistra: il velo, il pannello e la riga in fondo. */
    private lateinit var menu: FrameLayout; private lateinit var pannello: LinearLayout; private lateinit var cassetto: Cassetto; private lateinit var piedeMenu: LinearLayout
    private var calendario: Calendario? = null
    private lateinit var pagine: FrameLayout
    /** 0 posta, 1 calendario. */
    private var pagina = 0
    private var voci: List<Pezzo> = emptyList()
    private val aperte = HashSet<String>()
    /** Le caselle aperte o chiuse a mano nel menu. */
    private val apertura = HashMap<String, Boolean>()
    /** I messaggi scelti, quando si agisce su più di uno. */
    private val scelti = LinkedHashSet<Rif>()
    private var caricando = false; /** The first page is being read: the wheel at the top is about that, not about older mail. */ private var aggiorna = false; /** Searching, some mailboxes haven't answered yet. */ private var cercano = false; private var rileggere = false; private var lette = 1
    override val spazioAvvisi get() = if (lista == null) 14 else 90

    override fun onCreate(b: Bundle?) { super.onCreate(b); pagina = minOf(1, b?.getInt("pagina") ?: 0); Avvisi.canali(this); if (b == null) apri(intent) else avvia() }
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
        val unica = Dove.UNICHE.values.find { p.size == 1 && it.second == p[0] }?.first
        // Among the starred ones the address also says the message's own folder.
        val cartella = if (p.size >= 3 && p[0] == "mail") p.drop(2).joinToString("/") else if (unica == null) "INBOX" else u.getQueryParameter("in") ?: Posta.caselle.find { it.id == o[1] }?.cartelle?.find { it.uso == unica }?.percorso ?: return
        Posta.aperta = null
        startActivity(Intent(this, Lettura::class.java).putExtra("rif", Rif(o[1], cartella, o[3].toLong(), o[2]).json().toString()))
    }

    private fun avvia() {
        lista = null; calendario = null; scelti.clear(); chiudiFogli(); viaFermo()
        if (Dati.accesso(this) == null) { sotto = null; pagina = 0; Accesso(this, ::avvia); return }
        costruisci(); disegna()
        if (Posta.io == null) inizia() else { leggi(false); if (Posta.caselle.isEmpty()) cartelle() }
        if (Build.VERSION.SDK_INT >= 33 && Dati.avvisi(this) && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
    }
    /** Without the server there are no mailboxes and no settings: a page of its own says so, and starts over once it answers. */
    private var fermo: View? = null
    private val ritenta = Runnable { if (fermo != null) { if (davanti) riprovaServer() else aspettaServer() } }
    private fun aspettaServer() { FILO.removeCallbacks(ritenta); FILO.postDelayed(ritenta, 5_000) }
    private fun riprovaServer() {
        FILO.removeCallbacks(ritenta)
        fai({ Api.ogg(this, "GET", "/api/me") }, { e -> if (Api.irraggiungibile(e)) aspettaServer() else { viaFermo(); sbaglio(e) } }) { viaFermo(); avvia() }
    }
    private fun viaFermo() { FILO.removeCallbacks(ritenta); fermo?.let { (it.parent as? ViewGroup)?.removeView(it) }; fermo = null }
    private fun senzaServer() {
        if (fermo != null) return
        val f = v.colonna(28, v.figura(R.drawable.i_aggiorna, v.col.tenue, 44), v.testo(tr("Il server non risponde"), 21, true).apply { gravity = Gravity.CENTER; layoutParams = posto(sopra = v.dp(16)) },
            v.testo(tr("Forse si sta riavviando, oppure manca la rete o la VPN. Riprovo da sola ogni pochi secondi."), 15.5, colore = v.col.testo2).apply { gravity = Gravity.CENTER; layoutParams = posto(sopra = v.dp(8), sotto = v.dp(20)) },
            v.bottone(tr("Riprova")) { riprovaServer() }).apply { gravity = Gravity.CENTER; setBackgroundColor(v.col.fondo); isClickable = true }
        fermo = f; dentro.addView(f, FrameLayout.LayoutParams(PIENO, PIENO)); aspettaServer()
    }
    private fun inizia() {
        leggi(true)
        fai({ Api.ogg(this, "GET", "/api/me") }, { e -> if (Posta.io == null && Api.irraggiungibile(e)) senzaServer() else sbaglio(e) }) { io ->
            Posta.io = io
            val cambia = segui(this)
            if (cambia) { recreate(); return@fai }
            disegna(); disegnaCartelle(); chiediContenuto(); chiediBatteria()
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
        fai({ Api.ogg(this, "GET", "/api/topics", tempo = 60_000) }, { e -> if ((e as? Api.Errore)?.stato == 404 && Posta.argomenti.isNotEmpty()) { Posta.argomenti = emptyList(); disegnaCartelle(); disegna() } }) { j -> val p = j.optBoolean("preparing"); val l = Argomento.aggiorna(Posta.argomenti, Argomento.tutti(j), p); val nuovo = l != Posta.argomenti || p != Posta.prepara; Posta.argomenti = l; Posta.prepara = p; if (nuovo) { disegnaCartelle(); disegna() }
            // Still reading: the numbers come a little later.
            if (j.optBoolean("preparing")) { FILO.removeCallbacks(rinfresca); FILO.postDelayed(rinfresca, 15_000) } }
        fai({ Api.ogg(this, "GET", "/api/starred/unread", tempo = 60_000).optInt("unread") }, { e -> if ((e as? Api.Errore)?.stato == 404) { Posta.recente = false; Posta.stelle = 0; disegnaCartelle(); disegna() } }) { n -> val nuovo = n != Posta.stelle || !Posta.recente; Posta.stelle = n; Posta.recente = true; if (nuovo) { disegnaCartelle(); disegna() } }
    }
    private val rinfresca = Runnable { if (lista != null && !isDestroyed) cartelle() }

    // ---- struttura -----------------------------------------------------------------------------------

    private fun costruisci() {
        pagPosta = paginaPosta()
        ricerca = Ricerca(this) { q -> passa(Posta.dove.copy(cerca = q)) }
        cartelleDentro = v.colonna(0)
        val scorre = ScrollView(this).apply { barraLaterale(v); addView(cartelleDentro) }
        piedeMenu = v.fila().apply { minimumHeight = v.dp(56); setPadding(0, 0, v.dp(8), 0) }
        pannello = v.colonna(0, scorre.apply { layoutParams = posto(PIENO, 0, 1f) }, v.linea(), piedeMenu).apply { setBackgroundColor(v.col.menu); isClickable = true; elevation = v.dp(12).toFloat() }
        menu = FrameLayout(this).apply { setBackgroundColor(0x6B0A0C14); isClickable = true; visibility = View.GONE; setOnClickListener { chiudiMenu() }; addView(pannello, FrameLayout.LayoutParams(minOf(v.dp(330), resources.displayMetrics.widthPixels - v.dp(52)), PIENO)) }
        scrivi = v.icona(R.drawable.i_scrivi, tr("Scrivi"), Color.WHITE, misura = 62, dentro = 24) { if (pagina == 1) calendario?.nuovo() else startActivity(Intent(this, Scrivi::class.java)) }.apply { background = v.tocco(v.tondo(v.col.pieno, 20), 20); elevation = v.dp(8).toFloat() }
        pagine = FrameLayout(this)
        cassetto = Cassetto(this, menu, pannello, ::preparaMenu, ::posaMenu)
        val tutto = cassetto.apply {
            addView(pagine, FrameLayout.LayoutParams(PIENO, PIENO))
            addView(scrivi, FrameLayout.LayoutParams(v.dp(62), v.dp(62), Gravity.BOTTOM or Gravity.END).apply { rightMargin = v.dp(14) })
            addView(ricerca.vista.apply { elevation = v.dp(10).toFloat() }, FrameLayout.LayoutParams(PIENO, PIENO))
            addView(menu.apply { elevation = v.dp(12).toFloat() }, FrameLayout.LayoutParams(PIENO, PIENO))
        }
        sotto = { b ->
            (scrivi.layoutParams as FrameLayout.LayoutParams).let { it.bottomMargin = b + v.dp(14); scrivi.layoutParams = it }
            (scelta.layoutParams as FrameLayout.LayoutParams).let { it.bottomMargin = b + v.dp(14); scelta.layoutParams = it }
            val piede = b + v.dp(96); lista?.setPadding(0, 0, 0, piede); ricerca.vista.setPadding(0, 0, 0, b); pannello.setPadding(0, 0, 0, b); calendario?.piede(piede)
        }
        mostra(tutto)
        disegnaCartelle(); pagina(pagina)
    }
    private fun pagina(n: Int) {
        if (lista == null) return
        nascondiTastiera(); pagina = n
        if (n == 1 && calendario == null) calendario = Calendario(this).also { it.piede(lista!!.paddingBottom) }
        val x = if (n == 1) calendario!!.vista else pagPosta
        if (pagine.getChildAt(0) !== x) { pagine.removeAllViews(); pagine.addView(x, FrameLayout.LayoutParams(PIENO, PIENO)); x.alpha = 0f; x.animate().alpha(1f).setDuration(Moto.TENDINA) }
        scrivi.setImageResource(if (n == 1) R.drawable.i_piu else R.drawable.i_scrivi); (if (n == 1) tr("Nuovo evento") else tr("Scrivi")).let { scrivi.contentDescription = it; scrivi.tooltipText = it }
        scrivi.visibility = if (n == 0 && scelti.isNotEmpty()) View.GONE else View.VISIBLE
        if (n == 1) calendario!!.leggi()
    }

    // ---- elenco --------------------------------------------------------------------------------------

    private fun paginaPosta(): FrameLayout {
        titolo = v.testo("", 22, righe = 1).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0); letterSpacing = -.01f; layoutParams = posto(GIUSTO, peso = 0f) }
        vista = v.testo("", 13, colore = v.col.accento, righe = 1).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0) }
        // What was searched, over its results: tapped, it opens the search page again.
        cerca = v.testo("", 16, righe = 1).apply { background = v.tocco(v.tondo(v.col.velo, 99), 99); gravity = Gravity.CENTER_VERTICAL; minHeight = v.dp(46); setPadding(v.dp(16), 0, v.dp(16), 0); setCompoundDrawablesRelative(getDrawable(R.drawable.i_cerca)!!.mutate().apply { setTint(v.col.tenue); setBounds(0, 0, v.dp(18), v.dp(18)) }, null, null, null); compoundDrawablePadding = v.dp(11); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { ricerca.apri(Posta.dove.cerca) } }
        avvisi = v.colonna(0).apply { setPadding(v.dp(12), 0, v.dp(12), 0) }
        account = v.testo("", 16, colore = v.col.testo2, righe = 1).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0) }
        daLeggere = v.testo("", 13.5, colore = v.col.tenue, righe = 1)
        tutti = v.icona(R.drawable.i_tutti_letti, tr("Segna tutto come letto"), v.col.tenue, misura = 46, dentro = 21) { tuttoLetto(Posta.dove) }
        val cima = v.colonna(0, v.fila(v.fila(v.figura(R.drawable.i_utente, v.col.tenue, 20), account.apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(22) } }, daLeggere).apply { minimumHeight = v.dp(54); setPadding(v.dp(21), 0, v.dp(8), 0); background = v.tocco(null, 0); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { apriMenu() }; layoutParams = posto(0, peso = 1f) }, tutti).apply { setPadding(0, 0, v.dp(6), 0) }, avvisi)
        // Older mail on its way: among the rows, with nothing behind it.
        altre = v.aspetta().apply { visibility = View.GONE; contentDescription = tr("Carico…") }
        val l = Scorrevole(this).apply {
            divider = null; setBackgroundColor(Color.TRANSPARENT); selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT); barraLaterale(v); clipToPadding = false; itemsCanFocus = true
            addHeaderView(cima, null, false); addFooterView(FrameLayout(this@MainActivity).apply { addView(altre, FrameLayout.LayoutParams(v.dp(26), v.dp(26), Gravity.CENTER).apply { setMargins(0, v.dp(18), 0, v.dp(18)) }) }, null, false); adapter = Righe()
            setOnItemClickListener { _, _, n, _ -> rigaA(n)?.let { if (scelti.isNotEmpty()) scegliRiga(it) else leggiRiga(it) } }
            setOnItemLongClickListener { _, _, n, _ -> rigaA(n)?.let { r -> Azioni.menu(this@MainActivity, r, { scegliRiga(r) }) { disegna() } }; true }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(x: AbsListView?, s: Int) {}
                override fun onScroll(x: AbsListView?, primo: Int, visti: Int, tutti: Int) {
                    if (voci.isNotEmpty() && primo + visti > tutti - 12) ancora()
                }
            })
            gesto = { destra, n -> if (scelti.isNotEmpty()) null else rigaA(n)?.let { aspettoGesto(azioneGesto(destra), it) } }
            fatto = { destra, n -> rigaA(n)?.let { agisci(azioneGesto(destra), it) } ?: false }
            tira = { q -> if (!aggiorna) { if (q > 0) { giro.animate().cancel(); giro.visibility = View.VISIBLE; giro.translationY = Moto.rotella(q, altoGiro) } else mostraGiro(false) } }
            tirato = { leggi(false, fresco = true); cartelle() }
        }
        lista = l
        val nome = v.colonna(0, v.fila(titolo, v.figura(R.drawable.i_giu, v.col.testo, 18).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(4) }), vista).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(v.dp(8), v.dp(4), v.dp(8), v.dp(4)); background = v.tocco(null, 14); accessibilityDelegate = Vista.PULSANTE; tooltipText = tr("Come vedere l'elenco"); setOnClickListener { viste() }; layoutParams = posto(0, PIENO, 1f) }
        quanteStelle = v.testo("", 10.5, true, Color.WHITE).apply { gravity = Gravity.CENTER; minWidth = v.dp(18); minHeight = v.dp(17); setPadding(v.dp(4), 0, v.dp(4), 0); background = v.tondo(v.col.pieno, 99); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        stelle = FrameLayout(this).apply { visibility = View.GONE; addView(v.icona(R.drawable.i_stella_piena, "", v.col.accento, misura = 46, dentro = 22) { passa(Dove(cartella = Dove.STELLE)) }, FrameLayout.LayoutParams(v.dp(46), v.dp(46))); addView(quanteStelle, FrameLayout.LayoutParams(GIUSTO, GIUSTO, Gravity.TOP or Gravity.END).apply { topMargin = v.dp(2) }) }
        lente = v.icona(R.drawable.i_cerca, tr("Cerca"), misura = 42, dentro = 24) { apriCerca() }
        val calendario = v.icona(R.drawable.i_calendario, tr("Calendario"), misura = 42, dentro = 24) { pagina(1) }
        tutteLe = v.icona(R.drawable.i_tutte, tr("Tutte le caselle"), v.col.accento, v.col.attivo, misura = 42, dentro = 22) { passa(Dove()) }
        testata = v.fila(v.icona(R.drawable.i_menu, tr("Cartelle"), misura = 46, dentro = 25) { apriMenu() }, nome, stelle, lente, tutteLe, calendario).apply { setPadding(v.dp(8), 0, v.dp(8), 0) }
        cercaDove = FrameLayout(this).apply { visibility = View.GONE; setPadding(v.dp(14), v.dp(2), v.dp(14), v.dp(8)); addView(cerca, FrameLayout.LayoutParams(PIENO, GIUSTO)) }
        scelta = v.fila().apply { background = v.tondo(v.col.superficie, 99, v.col.bordo); elevation = v.dp(10).toFloat(); isClickable = true; setPadding(v.dp(18), 0, v.dp(6), 0); visibility = View.GONE }
        vuotoTesto = v.testo("", 15.5, colore = v.col.tenue).apply { gravity = Gravity.CENTER; layoutParams = posto(sopra = v.dp(10)) }
        vuoto = v.colonna(0, v.figura(R.drawable.i_segna_letti, v.col.velata(v.col.tenue, .55f), 34), vuotoTesto).apply { gravity = Gravity.CENTER; setPadding(v.dp(32), v.dp(100), v.dp(32), 0) }
        // A full circle in the opposite tone of the theme, or it gets lost over the rows.
        val (fondo, segno) = if (v.col.scuro) Color.WHITE to 0xFF17181C.toInt() else 0xFF17181C.toInt() to Color.WHITE
        giro = v.aspetta().apply { background = v.tondo(fondo, 99); elevation = v.dp(4).toFloat(); v.dp(7).let { setPadding(it, it, it, it) }; indeterminateTintList = android.content.res.ColorStateList.valueOf(segno); visibility = View.GONE; translationY = Moto.rotella(0f, altoGiro) }
        val sotto = FrameLayout(this).apply {
            addView(l, FrameLayout.LayoutParams(PIENO, PIENO)); addView(vuoto, FrameLayout.LayoutParams(PIENO, PIENO))
            addView(giro, FrameLayout.LayoutParams(v.dp(42), v.dp(42), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = v.dp(10) })
        }
        return FrameLayout(this).apply {
            setBackgroundColor(v.col.superficie)
            addView(v.colonna(0, testata.apply { layoutParams = posto(PIENO, v.dp(64)) }, cercaDove, sotto.apply { layoutParams = posto(PIENO, 0, 1f) }), FrameLayout.LayoutParams(PIENO, PIENO))
            addView(scelta, FrameLayout.LayoutParams(PIENO, v.dp(62), Gravity.BOTTOM).apply { v.dp(14).let { setMargins(it, 0, it, it) } })
        }
    }
    private val altoGiro get() = v.dp(60)
    private val giroTardi = Runnable { if (aggiorna) mostraGiro(true) }
    /** The wheel comes down from under the header, and goes back up there when done. */
    private fun mostraGiro(si: Boolean) {
        FILO.removeCallbacks(giroTardi)
        if (si) { giro.visibility = View.VISIBLE; giro.animate().translationY(0f).setDuration(Moto.TENDINA).setInterpolator(Moto.CURVA).withEndAction(null) }
        else if (giro.visibility == View.VISIBLE) giro.animate().translationY(Moto.rotella(0f, altoGiro)).setDuration(Moto.TENDINA).setInterpolator(Moto.CURVA).withEndAction { giro.visibility = View.GONE }
    }
    /** How to see this list: plain, split in groups, only what is still to read. */
    private fun viste() {
        val d = Posta.dove; val smart = Posta.preferenze.optBoolean("smartInbox")
        fun tutte(poi: () -> Unit) = { if (d.nonLetti) passa(d.copy(nonLetti = false)); poi() }
        fun smart(si: Boolean) { if (smart != si) Preferenze.cambia(this, "smartInbox", si) { disegna() } }
        // Smart mail splits people, notifications and newsletters: only the inbox has them mixed.
        val leggere = listOf(Voce(tr("Da leggere"), R.drawable.i_letto, d.nonLetti) { passa(d.copy(nonLetti = !d.nonLetti)) }, Voce(tr("Aggiorna"), R.drawable.i_aggiorna) { leggi(false, fresco = true); cartelle() })
        if (d.uso != "inbox") { scegli(null, listOf(Voce(tr("Tutti i messaggi"), R.drawable.i_non_letto, !d.nonLetti, fai = tutte {})) + leggere); return }
        scegli(null, listOf(Voce(tr("Elenco semplice"), R.drawable.i_non_letto, !d.nonLetti && !smart, fai = tutte { smart(false) }), Voce(tr("Posta smart"), R.drawable.i_persone, !d.nonLetti && smart, fai = tutte { smart(true) })) + leggere)
    }
    private fun apriCerca() { if (Posta.dove.cerca.isNotEmpty()) passa(Posta.dove.copy(cerca = "")) else ricerca.apri("") }
    private fun mostraCerca() { val si = Posta.dove.cerca.isNotEmpty(); cerca.text = Posta.dove.cerca; cercaDove.visibility = if (si) View.VISIBLE else View.GONE; lente.setImageResource(if (si) R.drawable.i_chiudi else R.drawable.i_cerca); lente.isSelected = si; (if (si) tr("Chiudi") else tr("Cerca")).let { lente.contentDescription = it; lente.tooltipText = it } }
    private fun rigaA(n: Int) = voci.getOrNull(n - 1)?.cosa as? Riga
    private fun scegliRiga(r: Riga) { if (!scelti.remove(r.testa.rif)) scelti += r.testa.rif; disegna() }
    private fun disegnaScelta(righe: List<Riga>) {
        scelti.retainAll(righe.mapTo(HashSet()) { it.testa.rif })
        scelta.visibility = if (scelti.isEmpty()) View.GONE else View.VISIBLE; scrivi.visibility = if (scelti.isEmpty() || pagina != 0) View.VISIBLE else View.GONE
        if (scelti.isEmpty()) return
        val l = righe.filter { it.testa.rif in scelti }; val daLeggere = l.any { !it.letta }; val senza = l.any { !it.stella }
        fun via(f: () -> Unit) = { f(); scelti.clear(); disegna() }
        scelta.removeAllViews()
        scelta.addView(v.testo(l.size.toString(), 16, true, righe = 1).apply { contentDescription = if (l.size == 1) tr("{0} scelto", 1) else tr("{0} scelti", l.size) }, posto(GIUSTO).apply { marginEnd = v.dp(6) })
        fun una(i: Int, n: String, f: () -> Unit) = scelta.addView(v.icona(i, n, misura = 40, dentro = 19, fai = f).apply { layoutParams = LinearLayout.LayoutParams(0, v.dp(46), 1f); scaleType = ImageView.ScaleType.CENTER_INSIDE })
        una(if (daLeggere) R.drawable.i_letto else R.drawable.i_non_letto, if (daLeggere) tr("Segna letti") else tr("Segna da leggere"), via { Azioni.letti(this, l, daLeggere) })
        una(if (senza) R.drawable.i_stella else R.drawable.i_stella_piena, if (senza) tr("Contrassegna") else tr("Togli il contrassegno"), via { Azioni.stelle(this, l, senza) })
        una(R.drawable.i_archivia, tr("Archivia"), via { Azioni.archivia(this, l) })
        una(R.drawable.i_sveglia, tr("Posticipa")) { Azioni.quando(this, tr("Posticipa")) { via { Azioni.posticipa(this, l, it) }() } }
        if (l.all { it.testa.rif.casella == l[0].testa.rif.casella }) una(R.drawable.i_sposta, tr("Sposta in…")) { Azioni.scegliCartella(this, l, via { }) }
        val spam = l.all { Posta.uso(it.testa.rif.casella, it.testa.rif.cartella) == "junk" }
        una(if (spam) R.drawable.i_arrivo else R.drawable.i_spam, if (spam) tr("Non è spam") else tr("È spam"), via { if (!Azioni.spam(this, l, !spam)) avviso(tr("Questa casella non ha una cartella Spam.")) })
        una(R.drawable.i_elimina, tr("Elimina"), via { Azioni.elimina(this, l) })
        una(R.drawable.i_chiudi, tr("Annulla la scelta"), via { })
    }
    /** Asked twice, wherever it was touched: it can change tens of thousands of messages. */
    private fun tuttoLetto(d: Dove) = chiedi(tr("Segnare tutto come letto?"), if (d.insieme) nomeInsieme(d) else Posta.caselle.find { it.id == d.casella }?.nome ?: tr("Tutte le caselle"), tr("Segna letti")) {
        chiedi(tr("Confermi di nuovo?"), tr("Vale anche per le mail che non vedi nell'elenco. Se sono migliaia può volerci qualche minuto, e allora non si può annullare."), tr("Sì, segna tutto"), true) { segnaTutto(d) }
    }
    /** With thousands of messages the server goes on by itself: the page gets an event at the end, here we look at the numbers. */
    private fun aspettaLetti(d: Dove, prima: Int, ferme: Int = 0) { FILO.postDelayed({
        if (isDestroyed || lista == null || ferme > 11) return@postDelayed
        fai({ if (d.cartella == Dove.STELLE) Posta.stelle = Api.ogg(this, "GET", "/api/starred/unread", tempo = 60_000).optInt("unread"); Api.lista(this, "/api/folders").associateBy { it.getString("accountId") } }, { aspettaLetti(d, prima, ferme + 1) }) { f ->
            for (c in Posta.caselle) f[c.id]?.let { x -> if (x.str("error") == null) c.cartelle = x.optJSONArray("folders").oggetti().map(::Cartella) }
            val n = Posta.daLeggere(d); disegnaCartelle(); disegna()
            if (n == 0) { avviso(tr("Fatto: hai letto tutto")); nuovaPosta() } else aspettaLetti(d, n, if (n < prima) 0 else ferme + 1)
        }
    }, 10_000) }
    private fun segnaTutto(d: Dove) { avviso(tr("Segno tutto come letto: ti avviso quando ho finito")); fai({ Api.ogg(this, "POST", "/api/folders/read", JSONObject().put("accountId", d.casella ?: JSONObject.NULL).put("folder", d.cartella), 60_000) }) { j ->
        if (j.optBoolean("pending")) { aspettaLetti(d, Posta.daLeggere(d)); return@fai }
        val fatti = j.optJSONArray("marked").oggetti().flatMap { m -> val u = m.getJSONArray("uids"); (0 until u.length()).map { Rif(m.getString("accountId"), m.getString("folder"), u.getLong(it), m.getString("uidValidity")).json() } }
        val errore = j.optJSONArray("errors").oggetti().firstOrNull()
        if (errore != null) avviso(errore.optString("error"))
        else if (fatti.isEmpty()) avviso(tr("Non c'era niente da leggere"))
        else avviso(if (fatti.size == 1) tr("Un messaggio segnato letto") else tr("{0} messaggi segnati letti", fatti.size), tr("Annulla")) { s ->
            s.fai({ fatti.chunked(1000).forEach { Api.testo(s, "POST", "/api/messages/actions", JSONObject().put("messages", org.json.JSONArray(it)).put("action", JSONObject().put("type", "seen").put("value", false)), 60_000) } }) { novita() } }
        nuovaPosta()
    } }

    /** Once per phone: notifications start out without saying who wrote, and few would look for where to change it. */
    private fun chiediContenuto() {
        val d = Dati.di(this)
        if (Posta.preferenze.optString("notificationContent") != "minimal" || !Dati.avvisi(this) || d.getBoolean("contenutoChiesto", false)) return
        d.edit().putBoolean("contenutoChiesto", true).apply()
        fun una(k: String, nome: String, icona: Int) = Voce(nome, icona, k == "minimal") { if (k != "minimal") Preferenze.cambia(this, "notificationContent", k) { avviso(tr("Fatto. Si cambia nelle impostazioni.")) } }
        scegli(tr("Cosa mostrano gli avvisi"), listOf(una("preview", tr("Mittente, oggetto e inizio del messaggio"), R.drawable.i_letto), una("full", tr("Mittente e oggetto"), R.drawable.i_persone), una("minimal", tr("Con privacy: solo “Nuovo messaggio” e la casella"), R.drawable.i_campana)))
    }

    /** Once per phone. Without it Android cuts the network of a resting phone, and mail is announced only when the app opens. */
    private fun chiediBatteria() {
        val d = Dati.di(this)
        if (foglioAperto || !Dati.avvisi(this) || d.getBoolean("batteriaChiesta", false) || Avvisi.libera(this)) return
        d.edit().putBoolean("batteriaChiesta", true).apply()
        chiedi(tr("Ricevere le mail anche ad app chiusa?"), tr("Per risparmiare batteria Android ferma il collegamento quando il telefono riposa, e gli avvisi arrivano solo riaprendo Posta. Se raggiungi il server con una VPN, togli il risparmio batteria anche alla sua app."), tr("Lascia attiva")) { Avvisi.chiediBatteria(this) }
    }

    // ---- cartelle ------------------------------------------------------------------------------------

    private fun disegnaCartelle() {
        // Closed, nobody sees it: it's filled when it opens. While it moves, drawing it again would make it stutter.
        if (lista == null || menu.visibility != View.VISIBLE) return
        if (inMoto) { cartelleDopo = true; return }
        val da = Posta.caselle.sumOf { it.daLeggere }
        cartelleDentro.removeAllViews()
        cartelleDentro.addView(v.fila(ImageView(this).apply { setImageResource(R.mipmap.icona); clipToOutline = true; outlineProvider = object : ViewOutlineProvider() { override fun getOutline(x: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, x.width, x.height, v.dp(8).toFloat()) }; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; layoutParams = posto(v.dp(30), v.dp(30)) }, v.testo("Posta", 21, true).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } },
            v.icona(R.drawable.i_tavolozza, tr("Cambia colore"), if (tinteAperte) v.col.accento else v.col.testo2, if (tinteAperte) v.col.attivo else 0) { tinteAperte = !tinteAperte; disegnaCartelle() }).apply { setPadding(v.dp(18), v.dp(10), v.dp(10), v.dp(8)) })
        if (tinteAperte && Posta.io != null) cartelleDentro.addView(v.pallini(Colori.TINTE.map { it.key to it.value.first.toInt() }, Posta.preferenze.optString("accent").ifEmpty { "blue" }) { k -> Preferenze.cambia(this, "accent", k) { if (segui(this)) recreate() } }, posto(lato = v.dp(14), sotto = v.dp(8)))
        val d = Posta.dove; val molte = Posta.caselle.size > 1; val posta = pagina == 0
        // The common entries and each mailbox have a box of their own; a mailbox's has a hint of its colour.
        var riquadro = cartelleDentro
        fun nuovo(fondo: Int, orlo: Int = 0) { riquadro = v.colonna(0).apply { background = v.tondo(fondo, 24, orlo); setPadding(0, v.dp(4), 0, v.dp(4)) }; cartelleDentro.addView(riquadro, posto(lato = v.dp(10), sotto = v.dp(10))) }
        fun voce(icona: Int, nome: String, n: Int, scelta: Boolean, rientro: Int = 0, rosso: Boolean = false, evidente: Boolean = false, lungo: (() -> Unit)? = null, fai: () -> Unit) {
            val tinta = if (scelta) v.col.accento else if (rosso) v.col.pericolo else v.col.testo
            riquadro.addView(v.fila(v.figura(icona, if (scelta || rosso) tinta else v.col.testo2, 20), v.testo(nome, 15.5, scelta || n > 0, tinta, 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(16) } }, v.testo(if (n > 0) n.toString() else "", if (evidente) 12 else 13.5, true, if (evidente) Color.WHITE else if (scelta) v.col.accento else v.col.testo2).apply { if (evidente && n > 0) { gravity = Gravity.CENTER; background = v.tondo(v.col.pieno, 99); minWidth = v.dp(22); minHeight = v.dp(20); setPadding(v.dp(6), 0, v.dp(6), 0) } }).apply {
                setPadding(v.dp(12 + rientro), 0, v.dp(16), 0); minimumHeight = v.dp(48); background = v.tocco(if (scelta) v.tondo(v.col.attivo, 99) else null, 99); isSelected = scelta; accessibilityDelegate = Vista.PULSANTE
                setOnClickListener { fai() }; if (lungo != null) setOnLongClickListener { lungo(); true }
            }, posto(lato = v.dp(4)))
        }
        fun lette(x: Dove): () -> Unit = { scegli(null, listOf(Voce(tr("Segna tutto come letto"), R.drawable.i_tutti_letti) { tuttoLetto(x) })) }
        fun unica(icona: Int, quale: String, n: Int = 0, evidente: Boolean = false) = voce(icona, nomeUnica(quale), n, posta && d.casella == null && d.cartella == quale, evidente = evidente, lungo = if (quale == Dove.STELLE || quale == Dove.SPAM) lette(Dove(cartella = quale)) else null) { passa(Dove(cartella = quale)) }
        fun comuni() {
        nuovo(v.col.riquadro)
        if (molte) voce(R.drawable.i_tutte, tr("Tutte le caselle"), da, posta && d.arrivoUnico, lungo = lette(Dove())) { passa(Dove()) }
        // With a single mailbox only the starred ones say something its own folders don't.
        if (Posta.recente && Posta.caselle.isNotEmpty()) unica(if (Posta.stelle > 0) R.drawable.i_stella_piena else R.drawable.i_stella, Dove.STELLE, Posta.stelle, true)
        if (molte) unica(R.drawable.i_invia, Dove.INVIATI)
        if (molte && Posta.sa225) unica(R.drawable.i_bozze, Dove.BOZZE)
        if (molte && Posta.recente) { unica(R.drawable.i_spam, Dove.SPAM, Posta.caselle.sumOf { it.daLeggere("junk") }); unica(R.drawable.i_elimina, Dove.CESTINO) }
        voce(R.drawable.i_calendario, tr("Calendario"), 0, pagina == 1) { pagina(1); chiudiPoi() }
        if (Posta.caselle.isNotEmpty()) voce(R.drawable.i_iscrizioni, tr("Iscrizioni"), 0, false) { chiudiMenu { Iscrizioni(this) { c, chi -> passa(Dove(c, cerca = chi)) } } }
        if (Posta.recente && Posta.caselle.isNotEmpty()) voce(R.drawable.i_pixel, tr("Pixel di lettura"), 0, false) { chiudiMenu { Tracciate(this) { c, oggetto -> passa(Dove(c, Posta.caselle.find { it.id == c }?.cartelle?.find { it.uso == "sent" }?.percorso ?: "Sent", oggetto)) } } }
        if (Posta.uscita.isNotEmpty()) voce(R.drawable.i_orologio, tr("Posta in uscita"), Posta.uscita.size, false, rosso = Posta.uscita.any { it.optString("state") == "failed" }) { chiudiMenu { Uscita(this) { disegnaCartelle(); leggi(false) } } }
        }
        /** The categories, in a box that opens and closes like a mailbox. */
        fun categorie() {
            val temi = Argomento.visibili(Posta.argomenti); if (temi.isEmpty() && !(Posta.prepara && Posta.argomenti.isNotEmpty())) return
            val aperta = apertura[Dove.ARGOMENTO] ?: true
            nuovo(v.col.riquadro)
            riquadro.addView(v.fila(v.figura(R.drawable.i_categorie, v.col.testo2, 19), v.testo(tr("Categorie"), 15, true, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(16) } },
                v.icona(R.drawable.i_scrivi, tr("Aggiungi o cambia le categorie"), dentro = 18) { chiudiMenu { startActivity(Intent(this, Impostazioni::class.java).putExtra("scheda", 1).putExtra("categorie", true)) } }, v.figura(R.drawable.i_destra, v.col.testo2, 22).apply { rotation = if (aperta) 90f else 0f }).apply {
                setPadding(v.dp(12), 0, v.dp(16), 0); minimumHeight = v.dp(56); background = v.tocco(null, 99); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { apertura[Dove.ARGOMENTO] = !aperta; disegnaCartelle() } }, posto(lato = v.dp(4)))
            if (aperta && temi.isEmpty()) riquadro.addView(v.testo(tr("Le sto preparando…"), 14, colore = v.col.tenue).apply { setPadding(v.dp(22), 0, v.dp(22), v.dp(12)) })
            if (aperta) for (a in temi) Dove(cartella = Dove.ARGOMENTO + a.id).let { x -> voce(a.icona, a.nome, a.nuovi, posta && d == x.copy(cerca = d.cerca, nonLetti = d.nonLetti), lungo = lette(x)) { passa(x) } }
        }
        val sotto = Dati.menuSotto(this)
        if (!sotto) { comuni(); categorie() }
        for (c in Posta.caselle) {
            // Con più caselle si vedono prima tutte: le cartelle solo di quella aperta, o di quelle aperte a mano.
            val aperta = apertura[c.id] ?: (!molte || d.casella == c.id)
            nuovo(v.col.riquadro(c.colore), v.col.orlo(c.colore))
            val dentro = v.colonna(0)
            fun riempi() {
                val prima = riquadro; riquadro = dentro; dentro.removeAllViews()
                c.errore?.let { e -> dentro.addView(v.testo(e, 14, colore = v.col.pericolo).apply { setPadding(v.dp(22), 0, v.dp(22), v.dp(10)) }) }
                if (c.cartelle == null) { if (c.errore == null) dentro.addView(v.gira()) }
                else for (f in c.ordinate()) if (f.apribile) voce(Azioni.icona(f.uso), nomeCartella(f), if (f.uso in listOf("sent", "drafts", "trash", "snoozed")) 0 else f.nonLetti, posta && (d.casella == c.id || d.casella == null && !molte) && d.cartella == f.percorso, if (f.uso == null) f.dentro * 16 else 0, lungo = lette(Dove(c.id, f.percorso))) { passa(Dove(c.id, f.percorso)) }
                riquadro = prima
            }
            val quanti = v.testo("", 13.5, true, v.col.testo2)
            val freccia = v.figura(R.drawable.i_destra, v.col.testo2, 22).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(8) }
            // The number and the arrow are one wide button, as tall as the row: a finger aiming at the arrow must not open the mailbox.
            val tendina = v.fila(quanti, freccia).apply { gravity = Gravity.CENTER; setPadding(v.dp(16), 0, v.dp(16), 0); minimumWidth = v.dp(104); minimumHeight = v.dp(56); background = v.tocco(v.tondo(v.col.velo, 99), 99); accessibilityDelegate = Vista.PULSANTE }
            fun stato(si: Boolean) { quanti.text = if (!si && c.daLeggere > 0) c.daLeggere.toString() else ""; tendina.contentDescription = if (si) tr("Nascondi le cartelle") else tr("Mostra le cartelle") }
            tendina.setOnClickListener {
                val si = !(apertura[c.id] ?: aperta); apertura[c.id] = si; stato(si)
                freccia.animate().rotation(if (si) 90f else 0f).setDuration(Moto.TENDINA).setInterpolator(Moto.CURVA)
                if (si) riempi()
                Moto.tendina(dentro, si)
            }
            stato(aperta); if (aperta) { freccia.rotation = 90f; riempi() }
            riquadro.addView(v.fila(v.figura(Loghi.mono(c), v.col.logo(c.colore), 19), v.testo(c.nome.ifBlank { c.email }, 15, true, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(16); marginEnd = v.dp(8) } }, tendina).apply {
                setPadding(v.dp(12), 0, 0, 0); minimumHeight = v.dp(56); background = v.tocco(null, 99); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { passa(Dove(c.id)) }; setOnLongClickListener { lette(Dove(c.id))(); true }
            }, posto(lato = v.dp(4)))
            riquadro.addView(dentro, posto())
        }
        if (sotto) { categorie(); comuni() }
        piedeMenu.removeAllViews()
        fun una(i: Int, n: String, f: () -> Unit) = piedeMenu.addView(v.icona(i, n) { chiudiMenu(f) })
        piedeMenu.addView(v.testo(Posta.io?.optString("name") ?: "", 14, colore = v.col.testo2, righe = 1), posto(0, peso = 1f).apply { marginStart = v.dp(18) })
        if (Posta.io != null) una(R.drawable.i_caselle, tr("Caselle")) { Caselle(this) { cartelle(); leggi(false) } }
        una(R.drawable.i_impostazioni, tr("Impostazioni")) { startActivity(Intent(this, Impostazioni::class.java)) }
        if (Posta.io != null) una(R.drawable.i_esci, tr("Esci")) { Impostazioni.esci(this) }
    }
    /** The name of a list that takes from all mailboxes. */
    private fun nomeInsieme(d: Dove) = d.argomento?.let { id -> Posta.argomenti.find { it.id == id }?.nome ?: tr("Categoria") } ?: nomeUnica(d.cartella)
    private fun nomeUnica(quale: String) = when (quale) { Dove.STELLE -> tr("Contrassegnate"); Dove.INVIATI -> tr("Tutti gli inviati"); Dove.SPAM -> tr("Tutto lo spam"); Dove.BOZZE -> tr("Tutte le bozze"); else -> tr("Tutto il cestino") }
    private val menuAperto get() = lista != null && menu.visibility == View.VISIBLE
    internal fun apriMenu() { preparaMenu(); posaMenu(true) }
    /** Filled and visible, but still outside the screen. */
    private fun preparaMenu() { nascondiTastiera(); pannello.animate().cancel(); inMoto = false; menu.visibility = View.VISIBLE; disegnaCartelle(); cartelle(); cassetto.sposta(-cassetto.largo()) }
    /** The menu is sliding: drawing waits, or the slide would be lost in the work. */
    private var inMoto = false; private var elencoDopo = false; private var cartelleDopo = false
    /** What was asked for with the menu open, once it is out of the way. */
    private var poiMenu: (() -> Unit)? = null
    /** From wherever the panel is, to fully open or closed. */
    private fun posaMenu(aperto: Boolean) {
        val meta = if (aperto) 0f else -cassetto.largo()
        pannello.animate().cancel(); inMoto = true
        if (aperto) poiMenu = null
        pannello.animate().translationX(meta).setDuration(Moto.durata((meta - pannello.translationX) / cassetto.largo(), aperto)).setInterpolator(Moto.CURVA).withLayer().setUpdateListener { cassetto.sposta(pannello.translationX) }.withEndAction {
            cassetto.sposta(meta); if (!aperto) menu.visibility = View.GONE
            inMoto = false
            if (cartelleDopo) { cartelleDopo = false; disegnaCartelle() }
            if (elencoDopo) { elencoDopo = false; disegna() }
            poiMenu.also { poiMenu = null }?.invoke()
        }
    }
    /** It slides away the way it came; `poi` when it's gone. */
    private fun chiudiMenu(poi: (() -> Unit)? = null) { if (menuAperto) { poiMenu = poi; posaMenu(false) } else poi?.invoke() }
    /** After the page behind has been drawn, so the slide starts with the phone at rest. */
    private fun chiudiPoi() { if (menuAperto) pannello.postOnAnimation { pannello.post { chiudiMenu() } } }
    private fun passa(d: Dove) {
        Posta.svuota(d); lette = 1; caricando = false; aggiorna = false; cercano = false; rileggere = false; scelti.clear(); aperte.clear()
        if (pagina != 0) pagina(0)
        disegna(); lista?.run { setSelection(0); animate().cancel(); alpha = 0f; animate().alpha(1f).setDuration(Moto.TENDINA) }; leggi(true)
        chiudiPoi()
    }

    private fun chiesta(d: Dove, cursore: String?, svelta: Boolean, fresco: Boolean, /** Something is already on screen: better all the results together than fewer than before. */ insieme: Boolean = false): JSONObject {
        val p = ArrayList<String>()
        if (d.casella != null) { p += "accountId=" + Api.q(d.casella); p += "folder=" + Api.q(d.cartella) } else if (d.insieme) p += "folder=" + Api.q(d.cartella)
        if (cursore != null) p += "cursor=" + Api.q(cursore)
        if (d.cerca.isNotEmpty()) p += "q=" + Api.q(d.cerca)
        if (d.nonLetti) p += "unread=1"
        if (svelta) p += "quick=1"
        // Searching, the slower mailboxes don't hold up the others: they come with the next pages.
        if (d.cerca.isNotEmpty() && !insieme) p += "fast=1"
        if (fresco) p += "fresh=1"
        return Api.ogg(this, "GET", "/api/messages?" + p.joinToString("&"), tempo = 60_000)
    }
    private fun messaggi(j: JSONObject, k: String) = j.optJSONArray(k).oggetti().map(::Messaggio)
    /** La prima pagina. `svelta`: prima ciò che il server ricorda già, poi quella vera. */
    private fun leggi(svelta: Boolean, fresco: Boolean = false) {
        if (caricando) { rileggere = true; if (fresco) mostraGiro(true); return }
        val d = Posta.dove; val g = Azioni.giro
        caricando = true; aggiorna = true
        // A refresh nobody asked for shows only if it takes a while.
        if (Posta.messaggi.isEmpty() || fresco) mostraGiro(true) else FILO.postDelayed(giroTardi, 700)
        fun fine() { if (d != Posta.dove) return; caricando = false; aggiorna = false; disegna(); if (rileggere) { rileggere = false; leggi(false) } else mostraGiro(false) }
        val app = applicationContext; val da = Scorta.giro; val piena = Posta.messaggi.isNotEmpty()
        fai({
            // The list as it was last time, from the phone; the real one is asked for right after.
            val pronto = if (svelta) Scorta.leggi(app, Scorta.elenco(d))?.put("stale", true) else null
            val j = pronto ?: chiesta(d, null, svelta, fresco, piena).also { if (Scorta.intera(it)) FILI.execute { Scorta.scrivi(app, Scorta.elenco(d), it, da) } }
            Triple(j, messaggi(j, "messages"), messaggi(j, "related")) }, { e -> fine(); if (d == Posta.dove) { if (Posta.messaggi.isEmpty()) { vuotoTesto.text = Api.spiega(this, e); vuoto.visibility = View.VISIBLE } else sbaglio(e) } }) { (j, nuovi, altri) ->
            if (d != Posta.dove) return@fai
            // Un'azione partita nel frattempo rende vecchia questa risposta.
            if (Posta.arrivata && (g != Azioni.giro || Azioni.inCorso > 0)) { rileggere = Azioni.inCorso == 0; fine(); return@fai }
            Posta.arrivata = true
            val ci = nuovi.mapTo(HashSet()) { it.rif }; val fondo = nuovi.lastOrNull()?.data ?: 0
            if (lette > 1 && d.cerca.isEmpty() && !j.optBoolean("reset")) { Posta.messaggi = nuovi + Posta.messaggi.filter { it.rif !in ci && it.data < fondo }; Posta.altri = (altri + Posta.altri).distinctBy { it.rif } }
            else { Posta.messaggi = nuovi; Posta.altri = altri; Posta.cursore = j.str("cursor"); lette = 1 }
            j.optJSONArray("errors").oggetti().firstOrNull()?.let { x -> avviso(Posta.caselle.find { it.id == x.optString("accountId") }?.nome.let { n -> if (n == null) "" else "$n: " } + x.optString("error")) }
            if (j.optBoolean("stale")) rileggere = true
            cercano = inArrivo(j)
            fine()
            if (cercano && !caricando && d == Posta.dove) ancora()
        }
    }
    /** Searching: some mailboxes are still looking. */
    private fun inArrivo(j: JSONObject) = (j.optJSONArray("pending")?.length() ?: 0) > 0 && j.str("cursor") != null
    private fun ancora() {
        val c = Posta.cursore ?: return; val d = Posta.dove; val g = Azioni.giro
        if (caricando) return
        caricando = true
        fai({ val j = chiesta(d, c, false, false); Triple(j, messaggi(j, "messages"), messaggi(j, "related")) }, { e -> if (d == Posta.dove) { caricando = false; cercano = false; Posta.cursore = null; disegna(); sbaglio(e); poiRileggi() } }) { (j, nuovi, altri) ->
            if (d != Posta.dove) return@fai
            caricando = false
            if (rileggere) { poiRileggi(); return@fai }
            if (g != Azioni.giro) return@fai
            lette++
            Posta.messaggi = (Posta.messaggi + nuovi).distinctBy { it.rif }.let { l -> if (d.cerca.isEmpty()) l else l.sortedByDescending { it.data } }; Posta.altri = (Posta.altri + altri).distinctBy { it.rif }; Posta.cursore = j.str("cursor")
            cercano = inArrivo(j)
            disegna()
            if (cercano && !caricando) ancora()
        }
    }
    /** Asked while older mail was loading. */
    private fun poiRileggi() { if (rileggere) { rileggere = false; leggi(false, fresco = true) } }

    override fun ridisegna() { disegna() }
    private fun disegna() {
        val l = lista ?: return
        if (inMoto) { elencoDopo = true; return }
        val d = Posta.dove; val uso = d.uso
        val casella = Posta.caselle.find { it.id == d.casella }; val cartella = casella?.cartelle?.find { it.percorso == d.cartella }
        val nome = if (d.insieme) nomeInsieme(d) else if (d.casella == null) tr("Posta in arrivo") else cartella?.let(::nomeCartella) ?: if (d.cartella == "INBOX") tr("Posta in arrivo") else d.cartella
        titolo.text = nome
        // Where what is to read is counted it can also be marked all at once.
        val da = Posta.daLeggere(d)
        account.text = casella?.run { this.nome.ifBlank { email } } ?: Posta.caselle.singleOrNull()?.run { this.nome.ifBlank { email } } ?: tr("Tutte le caselle")
        daLeggere.text = if (da > 0) tr("{0} da leggere", da) else ""; tutti.visibility = if (da > 0) View.VISIBLE else View.GONE
        stelle.visibility = if (Posta.stelle > 0 && !(d.unica && uso == "flagged")) View.VISIBLE else View.GONE; quanteStelle.text = if (Posta.stelle > 99) "99+" else Posta.stelle.toString()
        tr("Contrassegnate da leggere: {0}", Posta.stelle).let { stelle.getChildAt(0).contentDescription = it; stelle.getChildAt(0).tooltipText = it }
        tutteLe.visibility = if (d.arrivoUnico) View.GONE else View.VISIBLE
        // One more button: the name gives up some room, so it still fits.
        titolo.textSize = if (d.arrivoUnico) 22f else 19f; titolo.maxWidth = resources.displayMetrics.widthPixels - v.dp(46 * 2 + 42 * (if (d.arrivoUnico) 2 else 3) + 54)
        mostraCerca()
        ricerca.campo.hint = if (d.casella == null && Posta.caselle.size > 1) tr("Cerca in tutte le caselle") else tr("Cerca in questa cartella")
        avvisi.removeAllViews()
        if (Posta.io != null && Posta.caselle.isEmpty() && Posta.arrivata) avvisi.addView(v.scheda(v.testo(tr("Collega la prima casella"), 18, true), v.spiega(tr("Aggiungi una casella di posta per cominciare.")), v.bottone(tr("Aggiungi casella"), icona = R.drawable.i_piu) { Caselle(this) { cartelle(); leggi(false) } }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(12)) }), posto(sopra = v.dp(12)))
        if (d.unica && uso == "flagged" && Posta.recente) avvisi.addView(v.bottone(tr("Contrassegna da sola le mail con certe parole"), false, R.drawable.i_stella, nudo = true, alto = 40) { startActivity(Intent(this, Impostazioni::class.java).putExtra("scheda", 1).putExtra("regole", true)) }.apply { textSize = 14f; gravity = Gravity.START or Gravity.CENTER_VERTICAL; setPadding(v.dp(8), v.dp(4), v.dp(8), v.dp(4)) })
        val righe = Conversazioni.raggruppa(Posta.messaggi, Posta.altri, uso != "drafts" && d.cerca.isEmpty())
        val smart = uso == "inbox" && d.cerca.isEmpty() && !d.nonLetti && Posta.preferenze.optBoolean("smartInbox")
        vista.text = if (d.nonLetti) tr("Da leggere") else if (smart) tr("Posta smart") else if (uso != "inbox") tr("Tutti i messaggi") else tr("Elenco semplice")
        val ora = righe.map { it.testa.rif }; val vecchie = ultime?.takeIf { it.first == d }?.second.orEmpty(); ultime = d to ora
        val nuove = if (l.firstVisiblePosition == 0) Moto.arrivate(vecchie, ora) else emptySet(); val via = Moto.sparite(vecchie, ora)
        val prima = if (nuove.isEmpty() && via.isEmpty()) emptyMap() else posti()
        fun scheda(x: List<Any>) = x.mapIndexed { i, c -> Pezzo(c, i == 0, i == x.size - 1) }
        voci = if (smart) {
            val g = righe.groupBy { if (it.letta && it.testa.rif !in Posta.tieni) "seen" else it.gruppo }
            listOf("person" to tr("Persone"), "notification" to tr("Notifiche"), "newsletter" to tr("Newsletter"), "seen" to tr("Già letti")).flatMap { (k, n) ->
                val r = g[k] ?: return@flatMap emptyList(); val tutte = k in listOf("person", "seen") || k in aperte || r.size <= 5
                scheda(listOf<Any>(Testa(k, n, r)) + (if (tutte) r else r.take(4)) + if (tutte) emptyList() else listOf(Altri(k, r.size - 4)))
            }
        } else scheda(righe)
        disegnaScelta(righe)
        vuoto.visibility = if (voci.isEmpty() && !caricando && !cercano && Posta.arrivata && Posta.caselle.isNotEmpty()) View.VISIBLE else View.GONE
        altre.visibility = if (Posta.cursore != null && (voci.isNotEmpty() || cercano)) View.VISIBLE else View.GONE
        if (!caricando) vuotoTesto.text = if (d.cerca.isNotEmpty()) tr("Nessun messaggio trovato.") else if (d.nonLetti) tr("Hai letto tutto.") else tr("Qui non c’è niente.")
        for ((k, x) in prima) if (k in via) sfuma(l, x)
        ((l.adapter as HeaderViewListAdapter).wrappedAdapter as Righe).notifyDataSetChanged()
        if (prima.isNotEmpty()) muovi(l, nuove, prima.mapValues { it.value.top })
    }
    /** What the list showed last, to tell new mail from another list. */
    private var ultime: Pair<Dove, List<Rif>>? = null
    /** The rows on screen. */
    private fun posti(): Map<Rif, View> { val l = lista ?: return emptyMap(); return (0 until l.childCount).mapNotNull { i -> rigaA(l.firstVisiblePosition + i)?.let { it.testa.rif to l.getChildAt(i) } }.toMap() }
    /** A picture of a row that is going away fades out where the row was. */
    private fun sfuma(l: ListView, x: View) {
        if (x.width == 0 || x.height == 0 || !android.animation.ValueAnimator.areAnimatorsEnabled()) return
        val foto = android.graphics.Bitmap.createBitmap(x.width, x.height, android.graphics.Bitmap.Config.ARGB_8888); x.draw(android.graphics.Canvas(foto))
        val f = android.graphics.drawable.BitmapDrawable(resources, foto).apply { setBounds(x.left, x.top, x.right, x.bottom) }
        l.overlay.add(f)
        android.animation.ObjectAnimator.ofInt(f, "alpha", 255, 0).apply { duration = 220; addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { l.overlay.remove(f) } }); start() }
    }
    /** New mail fades in while the others slide to their new place. */
    private fun muovi(l: ListView, nuove: Set<Rif>, prima: Map<Rif, Int>) = l.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener { override fun onPreDraw(): Boolean {
        l.viewTreeObserver.removeOnPreDrawListener(this)
        for (i in 0 until l.childCount) { val x = l.getChildAt(i); val k = rigaA(l.firstVisiblePosition + i)?.testa?.rif ?: continue
            if (k in nuove) { x.alpha = 0f; x.translationY = -v.dp(12).toFloat() } else prima[k]?.let { x.translationY = (it - x.top).toFloat() } ?: continue
            x.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(Moto.CURVA) }
        return true
    } })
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
                    if (n > 0) carta.addView(v.linea(), FrameLayout.LayoutParams(PIENO, 1, Gravity.TOP)); val tinta = when (r.quale) { "person" -> v.col.persona; "notification" -> v.col.notifica; "newsletter" -> v.col.giornale; else -> v.col.tenue }
                    val f = v.fila(v.figura(when (r.quale) { "person" -> R.drawable.i_persone; "notification" -> R.drawable.i_campana; "newsletter" -> R.drawable.i_giornale; else -> R.drawable.i_letto }, tinta, 16), v.testo(r.nome, 16, true, tinta).apply { layoutParams = posto(GIUSTO).apply { marginStart = v.dp(8) } }).apply { setPadding(v.dp(19), v.dp(6), v.dp(9), 0); minimumHeight = v.dp(50) }
                    if (r.quale != "seen") { f.addView(v.testo(r.righe.size.toString(), 13, true, v.col.tenue), posto(0, peso = 1f).apply { marginStart = v.dp(8) }); f.addView(v.icona(R.drawable.i_segna_letti, tr("Segna tutti letti"), dentro = 18) { Azioni.letti(s, r.righe, true); r.righe.forEach { Posta.tieni -= it.testa.rif }; disegna() }); f.addView(v.icona(R.drawable.i_archivia, tr("Archivia tutti"), dentro = 18) { Azioni.archivia(s, r.righe); disegna() }) }
                    carta.addView(f)
                }
                else -> Carta(s).apply { carta.addView(v.testo(v.conIcona(tr("Mostra altri {0}", (r as Altri).quanti), R.drawable.i_giu, v.col.accento, 15), 14.5, true, v.col.accento).apply { gravity = Gravity.CENTER; minHeight = v.dp(48); background = v.tocco(null); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { aperte += r.quale; disegna() } }) }
            }
        }
    }

    private fun azioneGesto(destra: Boolean) = Posta.preferenze.optString(if (destra) "swipeRight" else "swipeLeft", if (destra) "archive" else "delete")
    private fun aspettoGesto(a: String, r: Riga): Pair<Int, Int>? = when (a) {
        "delete" -> 0xFFE0323C.toInt() to R.drawable.i_elimina
        "archive" -> if (Posta.uso(r.testa.rif.casella, r.testa.rif.cartella) == "archive") null else 0xFF16A34A.toInt() to R.drawable.i_archivia
        "toggleRead" -> 0xFF1A68F5.toInt() to if (r.letta) R.drawable.i_non_letto else R.drawable.i_letto
        "toggleFlag" -> 0xFFB87D00.toInt() to if (r.stella) R.drawable.i_stella else R.drawable.i_stella_piena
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
    override fun onResume() { super.onResume(); Avvisi.raccogli(this); if (Dati.accesso(this) != null) Aggiorna.guarda(this) { n -> runOnUiThread { proponi(n) } }; if (lista != null && Posta.io != null) { if (Dati.accesso(this) == null) { uscito(); return }; if (segui(this)) { recreate(); return }; disegna(); leggi(false); cartelle(); if (pagina == 1) calendario?.leggi() } }
    override fun onPause() { super.onPause(); if (Dati.base(this) != null) Avvisi.sveglia(this) }
    /** A new version, once the app is in front, unlocked and with nothing else open. */
    private fun proponi(versione: String) {
        if (isFinishing || isDestroyed || !davanti) { Aggiorna.ripeti(); return }
        if (foglioAperto || Blocco.chiuso(this)) { FILO.postDelayed({ proponi(versione) }, 3000); return }
        val f = Foglio(this, tr("Aggiornamento di Posta"))
        val t = v.testo(tr("È uscita la versione {0}. Vuoi scaricarla e installarla adesso? L'app si chiude per aggiornarsi, poi la riapri.", versione), 15.5, colore = v.col.testo2).apply { setLineSpacing(0f, 1.1f); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        f.corpo.addView(t); var si = false
        f.chiuso = { if (!si) Aggiorna.rimanda(this, versione) }
        f.pulsanti(v.bottone(tr("Non ora"), false) { f.chiudi() }, v.bottone(tr("Scarica e installa")) {
            si = true; f.pulsanti(); t.text = tr("Scarico la versione {0}…", versione); Aggiorna.cerca(this) { r -> runOnUiThread { t.text = r } }
        }); f.apri()
    }
    override fun indietro() {
        when {
            Blocco.chiuso(this) || lista == null -> moveTaskToBack(true)
            ricerca.aperta -> ricerca.chiudi()
            scelti.isNotEmpty() && pagina == 0 -> { scelti.clear(); disegna() }
            menuAperto -> chiudiMenu()
            pagina != 0 -> pagina(0)
            Posta.dove.cerca.isNotEmpty() -> passa(Posta.dove.copy(cerca = ""))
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
