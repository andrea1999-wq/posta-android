package it.posta.app

import android.content.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.Base64
import android.view.*
import android.widget.*
import java.io.IOException
import org.json.*

/** Una conversazione aperta: i messaggi uno sotto l'altro, i più vecchi chiusi. Disposta come web/src/components/Reader.tsx sul telefono. */
class Lettura : Schermata() {
    private lateinit var rif: Rif
    private var riga: Riga? = null
    private lateinit var corpo: LinearLayout; private lateinit var oggetto: TextView; private lateinit var piede: LinearLayout; private lateinit var tutti: View; private lateinit var scorre: ScrollView
    private val aperti = HashSet<Rif>()
    /** L'icona dei pixel di ogni messaggio: si vede solo se ce ne sono. */
    private val occhi = HashMap<Rif, ImageButton>()
    /** The virus and fraud check of each message: its shield, where the outcome goes, and the outcome. */
    private class Controllo(val scudo: ImageButton, val dove: LinearLayout) { var esito: JSONObject? = null; var inCorso = false; var mostrato = false }
    private val controlli = HashMap<Rif, Controllo>()
    /** The two icons next to the shield: white or dark background, and the version of the message. */
    private val aspetti = HashMap<Rif, Pair<ImageButton, ImageButton>>()
    override val spazioAvvisi get() = 96

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        rif = Rif(JSONObject(intent.getStringExtra("rif") ?: run { finish(); return }))
        riga = Posta.aperta?.takeIf { r -> r.filo.any { it.rif == rif } }
        // Next to "Back", on two lines at most: touched it shows whole, kept pressed it is copied.
        oggetto = v.testo("", 17.5, true, righe = 2).apply {
            layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(4) }
            setOnClickListener { maxLines = if (maxLines == 2) 12 else 2 }
            setOnLongClickListener { riga?.let { copia(it.testa.oggetto) }; true }
        }
        val alto = v.fila(v.icona(R.drawable.i_indietro, tr("Indietro"), v.col.testo, 0, 44) { indietro() }, oggetto).apply { setPadding(v.dp(6), v.dp(6), v.dp(16), v.dp(6)); setBackgroundColor(v.col.superficie) }
        corpo = v.colonna(0)
        scorre = ScrollView(this).apply { barraLaterale(v); clipToPadding = false; setBackgroundColor(v.col.superficie); addView(corpo) }
        piede = v.fila().apply { visibility = View.GONE; clipChildren = false; clipToPadding = false }
        // Small, at the bottom right; keeping one pressed says its name.
        for ((n, i, m) in listOf(Triple(tr("Rispondi a tutti"), R.drawable.i_rispondi_tutti, "replyAll"), Triple(tr("Rispondi"), R.drawable.i_rispondi, "reply"))) {
            val primo = m == "reply"
            val tasto = v.icona(i, n, if (primo) android.graphics.Color.WHITE else v.col.testo, if (primo) v.col.pieno else v.col.superficie, 58, 25) { rispondi(m) }.apply { elevation = v.dp(4).toFloat(); (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(10) }
            // "Reply all" shows up once the message is read, if there is more than one address.
            if (!primo) { tutti = tasto; tasto.visibility = View.GONE }
            piede.addView(tasto)
        }
        val tutto = FrameLayout(this).apply { clipChildren = false; addView(scorre, FrameLayout.LayoutParams(PIENO, PIENO)); addView(piede, FrameLayout.LayoutParams(GIUSTO, GIUSTO, Gravity.BOTTOM or Gravity.END)) }
        sotto = { g -> piede.setPadding(v.dp(12), v.dp(8), v.dp(14), g + v.dp(12)); scorre.setPadding(0, 0, 0, g + v.dp(82)) }
        mostra(v.colonna(0, alto, v.linea(), tutto.apply { layoutParams = posto(PIENO, 0, 1f) }))
        val r = riga
        if (r != null) {
            // Aperti di serie: l'ultimo e quelli non ancora letti.
            aperti += r.filo.last().rif; r.filo.filter { !it.letto }.mapTo(aperti) { it.rif }
            disegna(); segnaLetto()
        } else { aperti += rif; carica(rif, null, null) }
    }
    private fun segnaLetto() { val r = riga ?: return; if (!r.letta && Posta.preferenze.optBoolean("markReadOnOpen", true)) { Azioni.letto(this, r, true); aggiorna() } }
    /** Le azioni cambiano i messaggi in memoria: la conversazione aperta li segue. */
    private fun aggiorna() {
        val r = riga ?: return; val ora = (Posta.messaggi + Posta.altri).associateBy { it.rif }
        fun nuovo(m: Messaggio) = ora[m.rif] ?: m
        riga = Riga(nuovo(r.testa), r.filo.map(::nuovo), r.membri.map(::nuovo))
    }
    override fun ridisegna() = aggiorna()
    /** What can be done with the conversation, in "More" next to each open message: as web/src/components/MessageMenu.tsx. */
    private fun comandi(): List<Voce> {
        val r = riga ?: return emptyList(); val uso = Posta.uso(r.testa.rif.casella, r.testa.rif.cartella); val cestino = Posta.uso(rif.casella, rif.cartella) == "trash"
        return listOfNotNull(
            Voce(tr("Inoltra"), R.drawable.i_inoltra) { rispondi("forward") },
            if (r.letta) Voce(tr("Segna da leggere"), R.drawable.i_non_letto) { Azioni.letto(this, r, false); finish() } else Voce(tr("Segna letto"), R.drawable.i_letto) { Azioni.letto(this, r, true); aggiorna() },
            if (r.stella) Voce(tr("Togli il contrassegno"), R.drawable.i_stella_piena, tinta = v.col.stella) { Azioni.stella(this, r, false); aggiorna() } else Voce(tr("Contrassegna"), R.drawable.i_stella) { Azioni.stella(this, r, true); aggiorna() },
            Voce(tr("Archivia"), R.drawable.i_archivia) { Azioni.archivia(this, r); finish() },
            Voce(tr("Posticipa"), R.drawable.i_sveglia) { Azioni.quando(this, tr("Posticipa")) { Azioni.posticipa(this, listOf(r), it); finish() } },
            Voce(tr("Sposta in…"), R.drawable.i_sposta) { Azioni.scegliCartella(this, listOf(r)) { finish() } },
            if (uso in MIE || Posta.argomenti.isEmpty()) null else Voce(tr("Categoria"), R.drawable.i_categorie) { Argomento.scegli(this, r) },
            mittente(r)?.let { m -> Voce(tr("Gruppo del mittente"), R.drawable.i_gruppo) { Azioni.scegliGruppo(this, m, r.gruppo) } },
            if (uso in MIE) null else Voce(if (uso == "junk") tr("Non è spam") else tr("È spam"), if (uso == "junk") R.drawable.i_scudo else R.drawable.i_spam) { if (Azioni.spam(this, listOf(r), uso != "junk")) finish() else avviso(tr("Questa casella non ha una cartella Spam.")) },
            Voce(tr("Elimina"), R.drawable.i_elimina, rosso = true) { Azioni.elimina(this, r); if (!cestino) finish() })
    }
    private fun mittente(r: Riga) = r.filo.last().da.firstOrNull()?.takeIf { !Posta.mio(it.indirizzo) }

    private fun disegna() {
        val r = riga ?: return
        val t = r.testa.oggetto.ifBlank { tr("(senza oggetto)") }
        oggetto.text = if (r.filo.size == 1) t else android.text.SpannableStringBuilder("$t  ${r.filo.size}").apply { val da = t.length + 2; setSpan(android.text.style.RelativeSizeSpan(.58f), da, length, 0); setSpan(android.text.style.ForegroundColorSpan(v.col.tenue), da, length, 0) }
        corpo.removeAllViews(); controlli.clear(); aspetti.clear()
        r.filo.forEachIndexed { i, m -> if (i > 0) corpo.addView(v.linea()); corpo.addView(scheda(m), posto()) }
        piede.visibility = View.VISIBLE
    }
    private fun scheda(m: Messaggio): View {
        val r = riga!!; val solo = r.filo.size == 1; val chi = m.da.firstOrNull(); val nome = chi?.vista ?: tr("(mittente sconosciuto)")
        val dentro = v.colonna(0).apply { clipToPadding = false; setPadding(v.dp(17), 0, v.dp(17), v.dp(16)) }
        val esito = v.colonna(0); val dettagli = v.testo("", 13.5, colore = v.col.tenue).apply { setTextIsSelectable(true); setLineSpacing(0f, 1.15f); visibility = View.GONE; setPadding(v.dp(17), 0, v.dp(17), v.dp(12)) }
        val breve = v.testo(m.anteprima, 14, colore = v.col.tenue, righe = 1)
        val sotto = v.testo(tr("a {0}", m.a.joinToString(", ") { if (Posta.mio(it.indirizzo)) tr("io") else it.vista }.ifEmpty { tr("(nascosti)") }), 13.5, colore = v.col.tenue, righe = 1)
        val chiaro = v.testo(nome, 16.5, true, righe = 1)
        val scudo = v.icona(R.drawable.i_scudo_vuoto, tr("Controlla se ci sono virus o truffe"), v.col.testo2, v.col.velo, 40, 19) { controlli[m.rif]?.let { if (it.mostrato) nascondi(it) else controlla(m.rif, true) } }
        controlli[m.rif] = Controllo(scudo, esito)
        val occhio = v.icona(R.drawable.i_pixel, tr("Pixel di tracciamento"), v.col.testo2, v.col.velo, 40, 19) {}.apply { visibility = View.GONE; (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }
        occhi[m.rif] = occhio
        fun muta(i: Int) = v.icona(i, "", v.col.testo2, v.col.velo, 40, 19) {}.apply { visibility = View.GONE; (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }
        val sfondo = muta(R.drawable.i_sole); val altro = muta(R.drawable.i_puntini).apply { contentDescription = tr("Altro"); tooltipText = tr("Altro"); tag = true; setOnClickListener { scegli(null, comandi()) } }; aspetti[m.rif] = sfondo to altro
        val data = v.testo(Quando.elenco(this, m.data), 13, colore = v.col.tenue).apply { setPadding(v.dp(8), 0, v.dp(9), 0) }
        val meta = v.colonna(0, chiaro, breve, sotto).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } }
        val testa = v.fila(Avatar(v).apply { metti(chi) }, meta, data, scudo, sfondo, occhio, altro).apply { setPadding(v.dp(17), v.dp(15), v.dp(13), v.dp(13)) }
        fun apri(si: Boolean) {
            breve.visibility = if (si) View.GONE else View.VISIBLE; val q = if (si) View.VISIBLE else View.GONE
            dentro.visibility = q; sotto.visibility = q; scudo.visibility = q; esito.visibility = q; if (!si) dettagli.visibility = View.GONE
            occhio.visibility = if (si && Posta.letti[m.rif]?.optJSONObject("trackers") != null) View.VISIBLE else View.GONE
            for (x in listOf(sfondo, altro)) x.visibility = if (si && x.tag == true) View.VISIBLE else View.GONE
            if (si) aperti += m.rif else aperti -= m.rif
            if (si && dentro.childCount == 0) carica(m.rif, dentro, null)
        }
        // Il nome apre gli indirizzi; il resto della testata richiude il messaggio, se ce ne sono altri.
        val mostraChi = { val d = Posta.letti[m.rif]; dettagli.text = chiTutti(m, d); dettagli.visibility = if (dettagli.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        testa.background = v.tocco(null, 0); testa.accessibilityDelegate = Vista.PULSANTE
        testa.setOnClickListener { if (solo) mostraChi() else apri(dentro.visibility != View.VISIBLE) }
        meta.setOnClickListener { if (dentro.visibility == View.VISIBLE) mostraChi() else apri(true) }
        val tutto = v.colonna(0, testa, dettagli, esito.apply { setPadding(v.dp(17), 0, v.dp(17), 0) }, dentro).apply { setBackgroundColor(v.col.superficie) }
        apri(m.rif in aperti)
        return tutto
    }
    private fun chiTutti(m: Messaggio, d: JSONObject?): CharSequence {
        val casella = Posta.caselle.find { it.id == m.rif.casella }
        return android.text.TextUtils.concat(Indirizzi.disegnate(v, Indirizzi.righe(m.da, d?.persone("to")?.ifEmpty { null } ?: m.a, d?.persone("cc").orEmpty(), d?.persone("bcc").orEmpty(), ::tr)), "\n\n" + listOfNotNull(Quando.intera(this, m.data), if (Posta.caselle.size > 1) casella?.nome else null).joinToString("\n"))
    }

    private fun nascondi(c: Controllo) { c.mostrato = false; c.dove.removeAllViews() }
    /**
     * Viruses and signs of fraud. The server says it, once per message: by itself when a message is opened, and then it only
     * colours the shield unless it is really dangerous; with everything it found when the shield is touched (`chiesto`).
     */
    private fun controlla(q: Rif, chiesto: Boolean) {
        val k = controlli[q] ?: return; val dove = k.dove
        fun solo(x: View) { dove.removeAllViews(); dove.addView(x) }
        if (chiesto) k.mostrato = true
        k.esito?.let { if (k.mostrato) solo(esito(it, k)); return }
        val attesa = v.fila(v.aspetta().apply { layoutParams = posto(v.dp(18), v.dp(18)) }, v.testo(tr("Controllo allegati, mittente e collegamenti…"), 14, colore = v.col.testo2).apply { setPadding(v.dp(11), 0, 0, 0) }).apply { background = v.tondo(v.col.superficie2, 18); setPadding(v.dp(14), v.dp(12), v.dp(14), v.dp(12)); layoutParams = posto(sotto = v.dp(12)) }
        if (k.mostrato) solo(attesa)
        if (k.inCorso) return
        k.inCorso = true
        fai({ Api.ogg(this, "POST", "/api/message/check", q.json().put("once", true), 95_000) }, { e -> k.inCorso = false; if (k.mostrato) solo(v.nota(R.drawable.i_attento, tr("Controllo non riuscito: {0}", Api.spiega(this, e)), v.bottone(tr("Riprova"), false, alto = 40) { controlla(q, true) })) }) { j ->
            k.inCorso = false; k.esito = j; val come = j.optString("verdict")
            k.scudo.setImageResource(scudoDi(come)); k.scudo.imageTintList = android.content.res.ColorStateList.valueOf(tintaDi(come)); titoloDi(come).let { k.scudo.contentDescription = it; k.scudo.tooltipText = it }
            if (come == "danger") k.mostrato = true
            if (k.mostrato) solo(esito(j, k))
        }
    }
    private fun scudoDi(come: String) = when (come) { "ok" -> R.drawable.i_scudo; "danger" -> R.drawable.i_scudo_no; else -> R.drawable.i_scudo_attento }
    private fun tintaDi(come: String) = when (come) { "ok" -> v.col.successo; "danger" -> v.col.pericolo; else -> v.col.notifica }
    private fun titoloDi(come: String) = when (come) { "ok" -> tr("Non ho trovato niente di sospetto"); "danger" -> tr("Questo messaggio è pericoloso"); else -> tr("Fai attenzione") }
    private fun esito(j: JSONObject, k: Controllo): View {
            val come = j.optString("verdict"); val tinta = tintaDi(come)
            val c = v.colonna(0, v.fila(v.figura(scudoDi(come), tinta, 21), v.testo(titoloDi(come), 15.5, true).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(10) } }, v.icona(R.drawable.i_chiudi, tr("Chiudi"), misura = 36, dentro = 17) { nascondi(k) }))
            for (n in j.optJSONArray("notes").oggetti()) { val l = n.optString("level"); c.addView(v.fila(v.figura(when (l) { "ok" -> R.drawable.i_fatto; "info" -> R.drawable.i_info; else -> R.drawable.i_attento }, when (l) { "ok" -> v.col.successo; "danger" -> v.col.pericolo; "warning" -> v.col.stella; else -> v.col.tenue }, 16), v.testo(n.optString("text"), 14.5, colore = v.col.testo2).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(10) } }).apply { gravity = Gravity.TOP; layoutParams = posto(sopra = v.dp(7)) }) }
            c.addView(v.spiega(if (come == "ok") tr("Non è una garanzia: se il messaggio ti chiede soldi, dati o fretta, verifica per un'altra via.") else tr("Nel dubbio non aprire allegati e collegamenti e non rispondere: contatta il mittente per un'altra via.")).apply { layoutParams = posto(sopra = v.dp(10)) })
            return c.apply { background = v.tondo(v.col.velata(tinta, .11f), 18); setPadding(v.dp(14), v.dp(8), v.dp(8), v.dp(13)); layoutParams = posto(sotto = v.dp(12)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    }

    /** Legge il messaggio. `remoto` null: decide il server secondo le impostazioni; vero: con le immagini. */
    private fun carica(q: Rif, dove: LinearLayout?, remoto: Boolean?, /** Per questa volta passano anche i pixel. */ pixel: Boolean = false) {
        val gia = if (remoto == null) Posta.letti[q] else null
        if (gia != null && dove != null) { riempi(q, dove, gia); return }
        (dove ?: corpo).run { removeAllViews(); addView(v.gira()) }
        // Already opened once: from the phone, unless the list says something that can change by itself.
        val r = riga?.filo?.find { it.rif == q }; val app = applicationContext; val da = Scorta.giro
        val k = if (remoto == null && !pixel && r != null && r.torna == 0L && !r.sembraSpam && r.aperture == null && !r.bozza) Scorta.messaggio(q, Posta.preferenze) else null
        fai({ k?.let { Scorta.leggi(app, it) } ?: Api.ogg(this, "GET", "/api/message?" + q.chiesta + (if (remoto == true) "&remote=1" else "") + if (pixel) "&pixel=1" else "", tempo = 75_000).also { d -> if (k != null && Scorta.tenibile(d)) FILI.execute { Scorta.scrivi(app, k, d, da) } } }, { e ->
            (dove ?: corpo).run {
                removeAllViews()
                addView(v.colonna(if (dove == null) 18 else 0, v.testo(if (e is Api.Errore && e.scaduto) tr("Il messaggio non è più qui.") else Api.spiega(this@Lettura, e), 15, colore = v.col.testo2), v.bottone(tr("Riprova"), false) { carica(q, dove, remoto, pixel) }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(10)) }))
            }
        }) { d ->
            Posta.letti[q] = d
            if (dove != null) riempi(q, dove, d) else { val m = Messaggio(d); riga = Riga(m, listOf(m), listOf(m)); disegna(); segnaLetto() }
        }
    }
    private fun rileggi(q: Rif, dove: LinearLayout) { Posta.scorda(this); carica(q, dove, null) }

    private fun riempi(q: Rif, dove: LinearLayout, d: JSONObject) {
        dove.removeAllViews()
        if (q == riga?.filo?.last()?.rif) tutti.visibility = if (aTutti(d, Posta::mio)) View.VISIBLE else View.GONE
        // What we wrote ourselves needs no check.
        if (Posta.uso(q.casella, q.cartella) !in MIE && !d.optBoolean("draft") && d.persone("from").none { Posta.mio(it.indirizzo) && Posta.uso(q.casella, q.cartella) == null }) controlla(q, false)
        fun tasto(n: String, nudo: Boolean = false, f: () -> Unit) = v.bottone(n, false, nudo = nudo, alto = 40, fai = f)
        d.str("snoozedUntil")?.let { t -> dove.addView(v.nota(R.drawable.i_sveglia, tr("Posticipato: torna nella posta in arrivo {0}.", Quando.torna(this, istante(t))), tasto(tr("Riporta ora")) { riga?.let { Azioni.riporta(this, it); finish() } })) }
        val spam = d.optJSONArray("spam").stringhe()
        if (spam.isNotEmpty()) {
            val pulsanti = ArrayList<View>()
            // Aperto da un avviso, l'elenco delle cartelle può non esserci ancora: si chiede al tocco.
            val note = Posta.caselle.find { it.id == q.casella }?.cartelle
            fun dove(l: List<Cartella>) = l.find { it.uso == "junk" }
            fun via(f: Cartella) { riga?.let { Azioni.sposta(this, listOf(it), f); finish() } }
            if (note == null || dove(note) != null) pulsanti += tasto(tr("È spam")) {
                if (note != null) via(dove(note)!!) else fai({ dove(Api.lista(this, "/api/folders").find { it.optString("accountId") == q.casella }?.optJSONArray("folders").oggetti().map(::Cartella)) }) { f -> if (f != null) via(f) else avviso(tr("Questa casella non ha una cartella Spam.")) }
            }
            // Resta dov'è: il server impara e toglie l'avviso.
            pulsanti += tasto(tr("Non è spam"), true) { fai({ Api.testo(this, "POST", "/api/not-spam", JSONObject().put("messages", org.json.JSONArray().put(q.json())), 60_000) }) { Azioni.dopo(this, tr("Fatto: ne terrò conto."), emptyList()); rileggi(q, dove) } }
            dove.addView(v.nota(R.drawable.i_spam, tr("Sembra spam.") + " " + spam.joinToString(" "), *pulsanti.toTypedArray(), colore = v.col.pericolo))
        }
        val html = d.str("html"); val bloccate = d.optInt("remoteContentBlocked"); val dominio = d.optJSONObject("senderDomain")
        if (html != null && bloccate > 0 && !d.optBoolean("remoteContentLoaded")) {
            val falso = d.str("allowlistSkipped") == "dmarc-fail" && dominio != null
            val pulsanti = arrayListOf<View>(tasto(tr("Mostra immagini")) { carica(q, dove, true) })
            if (dominio != null && !falso) pulsanti += tasto(tr("Sempre da {0}", dominio.optString("display")), true) { fai({ Api.testo(this, "POST", "/api/image-domains", JSONObject().put("domain", dominio.optString("domain"))) }) { rileggi(q, dove) } }
            if (!falso && Posta.preferenze.has("alwaysShowImages") && !Posta.preferenze.optBoolean("alwaysShowImages") && Posta.uso(q.casella, q.cartella) !in listOf("junk", "trash"))
                pulsanti += tasto(tr("Sempre, da tutti"), true) { Preferenze.cambia(this, "alwaysShowImages", true) { rileggi(q, dove); avviso(tr("Fatto. Si cambia nelle impostazioni.")) } }
            dove.addView(v.nota(R.drawable.i_senza_immagini, if (falso) tr("Attenzione: il controllo del mittente (DMARC) per {0} è fallito. Immagini bloccate.", dominio!!.optString("display")) else tr("Contenuti esterni bloccati ({0}) per proteggere la tua privacy.", bloccate), *pulsanti.toTypedArray()))
        }
        occhi[q]?.let { o -> val t = d.optJSONObject("trackers"); o.visibility = if (t == null) View.GONE else View.VISIBLE
            if (t != null) { o.imageTintList = android.content.res.ColorStateList.valueOf(if (passa(d, t)) v.col.notifica else v.col.testo2); o.setOnClickListener { pixel(q, dove, d, t) } } }
        d.optJSONObject("reads")?.let { r -> val n = r.optInt("opens"); dove.addView(v.nota(if (n > 0) R.drawable.i_occhio else R.drawable.i_occhio_no, aperture(r, d.persone("to").size + d.persone("cc").size + d.persone("bcc").size > 1))) }
        d.str("code")?.let { c -> dove.addView(v.nota(R.drawable.i_chiave, tr("Codice monouso") + "  " + c, tasto(tr("Copia")) { Dati.copiaSegreto(this, c); avviso(tr("Copiato")) })) }
        d.optJSONObject("unsubscribe")?.let { u ->
            val posto = FrameLayout(this).apply { layoutParams = posto() }
            fun metti(x: View) { posto.removeAllViews(); posto.addView(x, FrameLayout.LayoutParams(PIENO, GIUSTO).apply { bottomMargin = v.dp(12) }) }
            metti(v.nota(R.drawable.i_iscrizioni, tr("È una newsletter o una lista."), tasto(if (u.optString("kind") == "pagina") tr("Disiscriviti sul sito") else tr("Disiscriviti")) { disiscrivi(q, u) { metti(v.nota(R.drawable.i_fatto, tr("Richiesta accettata. Può servire qualche giorno perché smettano."))) } },
                tasto(tr("Non è una newsletter"), true) { d.persone("from").firstOrNull()?.let { p -> fai({ Api.testo(this, "POST", "/api/categories", JSONObject().put("address", p.indirizzo).put("category", "notification")) }) { novita(); rileggi(q, dove); avviso(tr("Fatto: vale anche per i prossimi messaggi.")) } } }))
            dove.addView(posto)
        }
        val allegati = d.optJSONArray("attachments").oggetti().filter { !it.optBoolean("inline") }
        for (x in allegati) dove.addView(Allegati(this, q, ::collegamento).riga(x))

        val testo = d.str("text")
        fun semplice() = v.testo("", 16).apply { autoLinkMask = Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES; text = testo ?: ""; setLinkTextColor(v.col.accento); setTextIsSelectable(true); setLineSpacing(0f, 1.15f); movementMethod = LinkMovementMethod.getInstance(); layoutParams = posto(sopra = v.dp(4)) }
        fun stampe(html: () -> String?) = listOf(Voce(tr("Stampa"), R.drawable.i_stampa) { Stampa.avvia(this, d, html(), allegati) }, Voce(tr("Esporta in PDF"), R.drawable.i_pdf) { Stampa.avvia(this, d, html(), allegati, pdf = true) })
        if (html == null) {
            aspetti[q]?.second?.let { altro -> altro.tag = true; altro.visibility = View.VISIBLE; altro.setOnClickListener { scegli(null, comandi() + stampe { null }) } }
            dove.addView(semplice()); return
        }
        val posto = v.colonna(0); var intero: String = html; var chiara = false; var soloTesto = false; var pagina: Pagina? = null
        val css = d.optString("css"); val grafico = d.str("htmlStyle") == "designed"
        fun mostra() {
            posto.removeAllViews()
            // A designed message takes the whole width; plain text keeps the margins of the rest.
            posto.layoutParams = posto(lato = if (grafico && !soloTesto) -v.dp(17) else 0)
            if (soloTesto) { posto.addView(semplice()); return }
            val p = pagina ?: try { Pagina(this, ::collegamento).also { pagina = it } } catch (e: RuntimeException) { posto.addView(v.testo(testo ?: tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio."), 16)); return }
            p.mostra(intero, css, grafico, v.col, chiara); posto.addView(p, posto())
        }
        aspetti[q]?.let { (sfondo, altro) ->
            fun segna() {
                sfondo.tag = v.col.scuro && !soloTesto; sfondo.visibility = if (sfondo.tag == true) View.VISIBLE else View.GONE
                sfondo.setImageResource(if (chiara) R.drawable.i_luna else R.drawable.i_sole); (if (chiara) tr("Messaggio su sfondo scuro") else tr("Messaggio su sfondo bianco")).let { sfondo.contentDescription = it; sfondo.tooltipText = it }
            }
            sfondo.setOnClickListener { chiara = !chiara; segna(); mostra() }
            altro.tag = true; altro.visibility = View.VISIBLE
            altro.setOnClickListener { scegli(null, comandi() + stampe { if (soloTesto) null else intero }, cima = if (testo == null) null else { chiudi -> v.versioni(listOf(Triple("HTML", tr("Versione HTML"), R.drawable.i_html), Triple(tr("Testo"), tr("Solo testo"), R.drawable.i_testo)), if (soloTesto) 1 else 0) { chiudi(); soloTesto = it == 1; segna(); mostra() } }) }
            segna()
        }
        dove.addView(posto); mostra()
        if (d.optBoolean("partial")) immagini(q, d, html) { intero = it; mostra() }
    }
    /** Chi ha scritto sa, o può già sapere, che il messaggio è stato aperto. */
    private fun passa(d: JSONObject, t: JSONObject) = t.optJSONArray("passed").stringhe().isNotEmpty() || !t.optBoolean("blocked") && d.optBoolean("remoteContentLoaded")
    /** Chi c'è dietro i pixel di un messaggio e a chi permetterli, come web/src/components/Pixel.tsx. */
    private fun pixel(q: Rif, dove: LinearLayout, d: JSONObject, t: JSONObject) {
        val nomi = t.optJSONArray("names").stringhe(); val passati = t.optJSONArray("passed").stringhe(); val fermo = t.optBoolean("blocked"); val quanti = t.optInt("count")
        fun primi(l: List<String>) = l.take(3).joinToString(", ") + if (l.size > 3) "…" else ""
        val frasi = listOfNotNull(
            if (quanti == 0) null else if (fermo) tr("Pixel di tracciamento bloccato ({0}): serviva a sapere se e quando apri il messaggio.", primi(nomi)) else if (d.optBoolean("remoteContentLoaded")) tr("Questo messaggio ha un pixel di tracciamento ({0}): chi l'ha mandato può sapere che l'hai aperto.", primi(nomi)) else tr("Questo messaggio ha un pixel di tracciamento ({0}): si attiva se mostri le immagini.", primi(nomi)),
            if (passati.isEmpty()) null else tr("Un pixel di tracciamento è passato ({0}): si è riconosciuto solo dopo averlo caricato, quindi chi l'ha mandato può sapere che hai aperto il messaggio.", primi(passati)))
        fun permetti(chi: String, si: Boolean) = fai({ if (si) Api.testo(this, "POST", "/api/pixel-allowed", JSONObject().put("who", chi)) else Api.testo(this, "DELETE", "/api/pixel-allowed/" + Api.q(chi)) }) { rileggi(q, dove) }
        val voci = ArrayList<Voce>()
        if (fermo && quanti > 0) {
            voci += Voce(tr("Solo per questo messaggio"), R.drawable.i_fatto) { carica(q, dove, true, true) }
            val chi = d.persone("from").firstOrNull()?.indirizzo; val dominio = d.optJSONObject("senderDomain")
            // Un mittente che non supera i controlli potrebbe essere un altro: niente permessi a suo nome.
            if (!chi.isNullOrBlank() && dominio != null && d.str("allowlistSkipped") == null) {
                voci += Voce(tr("Sempre a {0}", chi), R.drawable.i_fatto) { permetti(chi, true) }
                voci += Voce(tr("Sempre a tutto {0}", dominio.optString("display")), R.drawable.i_fatto) { permetti(dominio.optString("domain"), true) }
            }
        }
        t.str("allowedBy")?.let { chi -> voci += Voce(tr("Blocca di nuovo {0}", chi), R.drawable.i_scudo) { permetti(chi, false) } }
        scegli(tr("Pixel di tracciamento"), voci, (frasi + (nomi + passati).distinct().joinToString(" · ") + if (fermo && quanti > 0) listOf(tr("Lascia che sappia quando apri") + ":") else emptyList()).joinToString("\n\n"))
    }
    private fun aperture(r: JSONObject, tanti: Boolean) = aperture(this, r, tanti)
    /** Di un messaggio grande le immagini interne arrivano a parte. */
    private fun immagini(q: Rif, d: JSONObject, html: String, fatto: (String) -> Unit) {
        val posti = Regex("data-posta-part=\"([0-9.]+)\""); val parti = posti.findAll(html).map { it.groupValues[1] }.toSet()
        val l = d.optJSONArray("attachments").oggetti().filter { it.str("part") in parti && it.optString("mimeType").matches(Regex("image/(png|jpe?g|gif|webp|avif|bmp)", RegexOption.IGNORE_CASE)) && it.optLong("size") < 10 shl 20 }
        if (l.isEmpty()) return
        fai({ l.mapNotNull { x -> try { x.getString("part") to "data:${x.getString("mimeType")};base64," + Base64.encodeToString(Api.apri(this, "GET", "/api/attachment?${q.chiesta}&part=${Api.q(x.getString("part"))}", tempo = 120_000).inputStream.use { it.readBytes() }, Base64.NO_WRAP) } catch (e: IOException) { null } }.toMap() }) { m ->
            if (m.isNotEmpty()) fatto(posti.replace(html) { x -> m[x.groupValues[1]]?.let { "src=\"$it\" ${x.value}" } ?: x.value })
        }
    }
    private fun disiscrivi(q: Rif, u: JSONObject, fatto: () -> Unit) {
        when (u.optString("kind")) {
            "clic" -> chiedi(tr("Disiscriviti"), tr("Chiedere a {0} di non mandarti più questi messaggi? Chi li manda saprà che li hai aperti. Se è spam, meglio di no.", u.optString("host")), tr("Disiscriviti")) { fai({ Api.testo(this, "POST", "/api/message/unsubscribe", q.json(), 60_000) }) { fatto() } }
            "mail" -> startActivity(Intent(this, Scrivi::class.java).putExtra("mailto", u.optString("mailto")).putExtra("casella", q.casella))
            "pagina" -> collegamento(Uri.parse(u.optString("url")))
        }
    }
    /** I collegamenti escono nel browser, dopo aver detto dove portano. */
    private fun collegamento(u: Uri) {
        val s = u.scheme?.lowercase()
        if (s == "mailto") { startActivity(Intent(this, Scrivi::class.java).putExtra("mailto", u.toString()).putExtra("casella", rif.casella)); return }
        if (s != "http" && s != "https" && s != "tel") return
        if (s == "tel") { apriNelBrowser(u.toString()); return }
        val f = Foglio(this, u.host ?: tr("Apri"))
        f.corpo.addView(v.testo(u.toString().take(600), 14.5, colore = v.col.testo2).apply { setTextIsSelectable(true) })
        f.pulsanti(v.bottone(tr("Copia"), false) { f.chiudi(); copia(u.toString()) }, v.bottone(tr("Apri")) { f.chiudi(); apriNelBrowser(u.toString()) }); f.apri()
    }

    /** Si risponde all'ultimo messaggio della conversazione. */
    private fun rispondi(modo: String) { val m = riga?.filo?.last() ?: return; startActivity(Intent(this, Scrivi::class.java).putExtra("modo", modo).putExtra("a", m.rif.json().toString())) }

    internal companion object {
        /** Folders with what we wrote. */
        private val MIE = listOf("sent", "drafts")
        /** Come web/src/openings.ts. */
        fun aperture(s: Schermata, r: JSONObject, tanti: Boolean): String {
            val n = r.optInt("opens"); val prima = r.str("first"); val ultima = r.str("last")
            if (n > 0 && prima != null) {
                val quando = Quando.intera(s, istante(prima)); val t = if (tanti) s.tr("Aperto da almeno un destinatario: {0}", quando) else s.tr("Aperto: {0}", quando)
                return if (n > 1 && ultima != null) t + " · " + s.tr("{0} volte, l'ultima {1}", n, Quando.intera(s, istante(ultima))) else t
            }
            return if (r.optBoolean("auto")) s.tr("Forse aperto: il programma del destinatario scarica le immagini da solo, quindi non si può dire.") else s.tr("Non risulta aperto. Se il destinatario blocca le immagini, non si può sapere.")
        }
    }
}
