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

internal fun bloccati(nomi: List<String>, vietati: List<String>) = nomi.filter { it in vietati }.distinct()

/** Una conversazione aperta: i messaggi uno sotto l'altro, i più vecchi chiusi. Disposta come web/src/components/Reader.tsx sul telefono. */
class Lettura : Schermata() {
    private lateinit var rif: Rif
    private var riga: Riga? = null
    private lateinit var corpo: LinearLayout; private lateinit var oggetto: TextView; private lateinit var piede: LinearLayout; private lateinit var scorre: ScrollView
    private val aperti = HashSet<Rif>()
    /** L'icona dei pixel di ogni messaggio: si vede solo se ce ne sono. */
    private val occhi = HashMap<Rif, ImageButton>()
    /** The virus and fraud check of each message: its shield, where the outcome goes, and the outcome. */
    private class Controllo(val scudo: ImageButton, val dove: LinearLayout) { var esito: JSONObject? = null; var inCorso = false; var mostrato = false }
    private val controlli = HashMap<Rif, Controllo>()
    /** The two icons next to the shield: white or dark background, and the version of the message. */
    private val aspetti = HashMap<Rif, Pair<ImageButton, ImageButton>>()
    override val spazioAvvisi get() = 84

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        rif = Rif(JSONObject(intent.getStringExtra("rif") ?: run { finish(); return }))
        riga = Posta.aperta?.takeIf { r -> r.filo.any { it.rif == rif } }
        fun conRiga(f: (Riga) -> Unit) = { riga?.let(f); Unit }
        fun tasto(i: Int, n: String, f: (Riga) -> Unit) = v.icona(i, n, dentro = 19, fai = conRiga(f)).apply { layoutParams = LinearLayout.LayoutParams(v.dp(52), v.dp(44)); scaleType = ImageView.ScaleType.CENTER_INSIDE }
        // As in web/src/components/Reader.tsx: here only the two used most, everything else is in "More" next to the message.
        val barra = v.gruppo(tasto(R.drawable.i_archivia, tr("Archivia")) { Azioni.archivia(this, it); finish() }, tasto(R.drawable.i_elimina, tr("Elimina")) { elimina(it) })
        val alto = v.fila(v.icona(R.drawable.i_indietro, tr("Indietro"), v.col.testo, v.col.superficie, 44) { indietro() }, View(this).apply { layoutParams = posto(0, 1, 1f) }, barra.apply { layoutParams = posto(GIUSTO, v.dp(46)) }).apply { setPadding(v.dp(12), v.dp(8), v.dp(12), v.dp(8)) }
        oggetto = v.testo("", 26, true).apply { setTextIsSelectable(true); setPadding(v.dp(18), v.dp(10), v.dp(18), v.dp(14)) }
        corpo = v.colonna(0)
        scorre = ScrollView(this).apply { isVerticalScrollBarEnabled = false; clipToPadding = false; addView(v.colonna(0, oggetto, corpo)) }
        piede = v.fila().apply { visibility = View.GONE; clipChildren = false; clipToPadding = false }
        for ((n, i, m) in listOf(Triple(tr("Rispondi"), R.drawable.i_rispondi, "reply"), Triple(tr("Tutti"), R.drawable.i_rispondi_tutti, "replyAll"), Triple(tr("Inoltra"), R.drawable.i_inoltra, "forward"))) {
            val primo = m == "reply"
            piede.addView(v.bottone(n, primo, i, alto = 40) { rispondi(m) }.apply { if (!primo) background = v.tocco(v.tondo(v.col.vetro, 99, v.col.bordoVetro), 99); textSize = 14f; setPadding(v.dp(6), 0, v.dp(6), 0); maxLines = 1; elevation = v.dp(3).toFloat(); layoutParams = posto(0, v.dp(40), if (primo) 1.15f else 1f).apply { marginStart = if (primo) 0 else v.dp(6) } })
        }
        stringi()
        val tutto = FrameLayout(this).apply { clipChildren = false; addView(scorre, FrameLayout.LayoutParams(PIENO, PIENO)); addView(piede, FrameLayout.LayoutParams(PIENO, GIUSTO, Gravity.BOTTOM)) }
        sotto = { g -> piede.setPadding(v.dp(12), v.dp(8), v.dp(12), g + v.dp(8)); scorre.setPadding(0, 0, 0, g + v.dp(62)) }
        mostra(v.colonna(0, alto, tutto.apply { layoutParams = posto(PIENO, 0, 1f) }))
        val r = riga
        if (r != null) {
            // Aperti di serie: l'ultimo e quelli non ancora letti.
            aperti += r.filo.last().rif; r.filo.filter { !it.letto }.mapTo(aperti) { it.rif }
            disegna(); segnaLetto()
        } else { aperti += rif; carica(rif, null, null) }
    }
    /** I tre pulsanti in fondo dividono lo spazio secondo le parole: "Weiterleiten" è lungo il doppio di "Allen". Se non basta, scritte più piccole. */
    private fun stringi() {
        val l = (0 until piede.childCount).map { piede.getChildAt(it) as TextView }; val c = resources.configuration
        val posto = v.dp(c.screenWidthDp - 24 - 8 * (l.size - 1)); val libero = View.MeasureSpec.UNSPECIFIED; var misura = 15.5f
        fun larghi() = l.map { it.measure(libero, libero); it.measuredWidth }
        var w = larghi()
        while (w.sum() > posto && misura > 10f) { misura -= .5f; l.forEach { it.textSize = misura }; w = larghi() }
        val resto = (posto - w.sum()).coerceAtLeast(0) / l.size
        l.forEachIndexed { i, b -> b.ellipsize = android.text.TextUtils.TruncateAt.END; (b.layoutParams as LinearLayout.LayoutParams).let { it.width = 0; it.weight = (w[i] + resto).toFloat() } }
    }
    private fun segnaLetto() { val r = riga ?: return; if (!r.letta && !Scorta.staccato && Posta.preferenze.optBoolean("markReadOnOpen", true)) { Azioni.letto(this, r, true); aggiorna() } }
    /** Le azioni cambiano i messaggi in memoria: la conversazione aperta li segue. */
    private fun aggiorna() {
        val r = riga ?: return; val ora = (Posta.messaggi + Posta.altri).associateBy { it.rif }
        fun nuovo(m: Messaggio) = ora[m.rif] ?: m
        riga = Riga(nuovo(r.testa), r.filo.map(::nuovo), r.membri.map(::nuovo))
    }
    override fun ridisegna() = aggiorna()
    private fun elimina(r: Riga) { val cestino = Posta.uso(rif.casella, rif.cartella) == "trash"; Azioni.elimina(this, r); if (!cestino) finish() }
    /** What can be done with the conversation, in "More" next to the newest message: as web/src/components/MessageMenu.tsx. */
    private fun comandi(): List<Voce> {
        val r = riga ?: return emptyList(); val uso = Posta.uso(r.testa.rif.casella, r.testa.rif.cartella)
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
            Voce(tr("Elimina"), R.drawable.i_elimina, rosso = true) { elimina(r) })
    }
    private fun mittente(r: Riga) = r.filo.last().da.firstOrNull()?.takeIf { !Posta.mio(it.indirizzo) }

    private fun disegna() {
        val r = riga ?: return
        val t = r.testa.oggetto.ifBlank { tr("(senza oggetto)") }
        oggetto.text = if (r.filo.size == 1) t else android.text.SpannableStringBuilder("$t  ${r.filo.size}").apply { val da = t.length + 2; setSpan(android.text.style.RelativeSizeSpan(.58f), da, length, 0); setSpan(android.text.style.ForegroundColorSpan(v.col.tenue), da, length, 0) }
        corpo.removeAllViews(); controlli.clear(); aspetti.clear()
        for (m in r.filo) corpo.addView(scheda(m), posto(lato = v.dp(12), sotto = v.dp(10)))
        piede.visibility = View.VISIBLE
    }
    private fun scheda(m: Messaggio): View {
        val r = riga!!; val solo = r.filo.size == 1; val chi = m.da.firstOrNull(); val nome = chi?.vista ?: tr("(mittente sconosciuto)")
        val dentro = v.colonna(0).apply { setPadding(v.dp(17), 0, v.dp(17), v.dp(16)) }
        val esito = v.colonna(0); val dettagli = v.testo("", 14, colore = v.col.testo2).apply { background = v.tondo(v.col.velo, 16); layoutParams = posto(lato = v.dp(17), sotto = v.dp(12)); movementMethod = android.text.method.LinkMovementMethod.getInstance(); setLineSpacing(0f, 1.15f); visibility = View.GONE; setPadding(v.dp(15), v.dp(11), v.dp(15), v.dp(12)) }
        val breve = v.testo(m.anteprima, 14, colore = v.col.tenue, righe = 1)
        val sotto = v.testo(tr("a {0}", m.a.joinToString(", ") { if (Posta.mio(it.indirizzo)) tr("io") else it.vista }.ifEmpty { tr("(nascosti)") }), 13.5, colore = v.col.tenue, righe = 1)
        val chiaro = v.testo(nome, 16.5, true, righe = 1)
        val verso = android.graphics.drawable.RotateDrawable().apply {
            drawable = getDrawable(R.drawable.i_giu)!!.mutate().apply { setTint(v.col.tenue) }
            fromDegrees = 0f; toDegrees = 180f
            setBounds(0, 0, v.dp(15), v.dp(15))
        }
        sotto.compoundDrawablePadding = v.dp(4)
        sotto.setCompoundDrawablesRelative(null, null, verso, null)
        var giro: android.animation.ValueAnimator? = null
        fun freccia(aperta: Boolean) {
            giro?.cancel()
            val fine = if (aperta) 10000 else 0
            if (!sotto.isShown || verso.level == fine) { verso.level = fine; return }
            giro = android.animation.ValueAnimator.ofInt(verso.level, fine).apply {
                duration = 160
                addUpdateListener { verso.level = it.animatedValue as Int }
                start()
            }
        }
        val account = Posta.caselle.takeIf { it.size > 1 }?.find { it.id == m.rif.casella }?.let { c ->
            val t = android.text.SpannableString("●  ${c.email.ifBlank { c.nome }}").apply { setSpan(android.text.style.ForegroundColorSpan(c.colore), 0, 1, 0) }
            v.testo(t, 13, colore = v.col.tenue, righe = 1).apply { setPadding(v.dp(17),0,v.dp(17),v.dp(10)) }
        }
        val scudo = v.icona(R.drawable.i_scudo_vuoto, tr("Controlla se ci sono virus o truffe"), v.col.testo2, v.col.velo, 40, 19) { controlli[m.rif]?.let { if (it.mostrato) nascondi(it) else controlla(m.rif, true) } }
        controlli[m.rif] = Controllo(scudo, esito)
        val occhio = v.icona(R.drawable.i_pixel, tr("Pixel di tracciamento"), v.col.testo2, v.col.velo, 40, 19) {}.apply { visibility = View.GONE; (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }
        occhi[m.rif] = occhio
        fun muta(i: Int) = v.icona(i, "", v.col.testo2, v.col.velo, 40, 19) {}.apply { visibility = View.GONE; (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }
        val sfondo = muta(R.drawable.i_sole); val altro = muta(R.drawable.i_altro).apply { contentDescription = tr("Altro"); tooltipText = tr("Altro") }; aspetti[m.rif] = sfondo to altro
        val data = v.testo(Quando.elenco(this, m.data), 13, colore = v.col.tenue).apply { setPadding(v.dp(8), 0, v.dp(9), 0) }
        val meta = v.colonna(0, chiaro, breve, sotto).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } }
        val testa = v.fila(Avatar(v).apply { metti(chi) }, meta, data, scudo, sfondo, occhio, altro).apply { setPadding(v.dp(17), v.dp(15), v.dp(13), v.dp(13)) }
        fun apri(si: Boolean) {
            breve.visibility = if (si) View.GONE else View.VISIBLE; val q = if (si) View.VISIBLE else View.GONE
            dentro.visibility = q; sotto.visibility = q; scudo.visibility = q; esito.visibility = q; if (!si) { dettagli.visibility = View.GONE; freccia(false) }; account?.visibility = if (dettagli.visibility == View.VISIBLE) View.GONE else q
            occhio.visibility = if (si && Posta.letti[m.rif]?.optJSONObject("trackers") != null) View.VISIBLE else View.GONE
            for (x in listOf(sfondo, altro)) x.visibility = if (si && x.tag == true) View.VISIBLE else View.GONE
            if (si) aperti += m.rif else aperti -= m.rif
            if (si && dentro.childCount == 0) carica(m.rif, dentro, null)
        }
        // Il nome apre gli indirizzi; il resto della testata richiude il messaggio, se ce ne sono altri.
        val mostraChi = { val d = Posta.letti[m.rif]; dettagli.text = chiTutti(m, d); val mostra = dettagli.visibility != View.VISIBLE; dettagli.visibility = if (mostra) View.VISIBLE else View.GONE; account?.visibility = if (mostra) View.GONE else View.VISIBLE; freccia(mostra) }
        account?.setOnClickListener { mostraChi() }
        testa.background = v.tocco(null, 24); testa.accessibilityDelegate = Vista.PULSANTE
        testa.setOnClickListener { if (solo) mostraChi() else apri(dentro.visibility != View.VISIBLE) }
        meta.setOnClickListener { if (dentro.visibility == View.VISIBLE) mostraChi() else apri(true) }
        val tutto = v.colonna(0, testa, *listOfNotNull(account).toTypedArray(), dettagli, esito.apply { setPadding(v.dp(17), 0, v.dp(17), 0) }, dentro).apply { background = v.tondo(v.col.superficie, 24, v.col.contorno); clipToOutline = true }
        apri(m.rif in aperti)
        return tutto
    }
    /** Everyone's whole address: a touch copies it. */
    private fun chiTutti(m: Messaggio, d: JSONObject?): CharSequence {
        fun l(p: List<Persona>) = p.joinToString(", ") { if (it.nome.isBlank()) it.indirizzo else "${it.nome} <${it.indirizzo}>" }
        val cc = d?.persone("cc").orEmpty(); val ccn = d?.persone("bcc").orEmpty(); val casella = Posta.caselle.find { it.id == m.rif.casella }
        return listOfNotNull(tr("Da") + ": " + l(m.da), tr("A") + ": " + l(m.a).ifEmpty { tr("(nascosti)") }, if (cc.isEmpty()) null else "Cc: " + l(cc), if (ccn.isEmpty()) null else tr("Ccn") + ": " + l(ccn), tr("Data") + ": " + Quando.intera(this, m.data), if (Posta.caselle.size > 1) casella?.let { tr("Casella") + ": " + it.email.ifBlank { it.nome } } else null).joinToString("\n").let { t -> android.text.SpannableString(t).apply {
            var da = 0
            for (a in (m.da + m.a + cc + ccn).map { it.indirizzo }.filter { it.isNotEmpty() }) {
                val i = t.indexOf(a, da); if (i < 0) continue; da = i + a.length
                setSpan(object : android.text.style.ClickableSpan() { override fun onClick(x: View) = copia(a); override fun updateDrawState(p: android.text.TextPaint) { p.color = v.col.accento } }, i, da, 0)
            }
        } }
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
        var arrivato = false; var copiato = false; val base = remoto == null && !pixel
        /** The copy on the phone, if there is one and the server hasn't answered yet. */
        fun copia(senza: () -> Unit) = fai({ if (base) Scorta.corpo(this, q) else null }, { senza() }) { d -> if (d == null) senza() else if (!arrivato && !copiato) { copiato = true; mostrato(q, dove, d.put(SALVATO, true)) } }
        if (base) if (Scorta.staccato) copia {} else FILO.postDelayed({ if (!arrivato && !isDestroyed) copia {} }, 3000)
        fai({ Api.ogg(this, "GET", "/api/message?" + q.chiesta + (if (remoto == true) "&remote=1" else "") + if (pixel) "&pixel=1" else "", tempo = 75_000) }, { e -> fun errore() = (dove ?: corpo).run {
                removeAllViews()
                addView(v.colonna(if (dove == null) 18 else 0, v.testo(if (e is Api.Errore && e.scaduto) tr("Il messaggio non è più qui.") else Api.spiega(this@Lettura, e), 15, colore = v.col.testo2), v.bottone(tr("Riprova"), false) { carica(q, dove, remoto, pixel) }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(10)) }))
            }
            if (Scorta.assente(e)) copia(::errore) else { arrivato = true; errore() }
        }) { d ->
            arrivato = true; Posta.letti[q] = d; if (!pixel) Scorta.letto(this, q, d)
            mostrato(q, dove, d)
        }
    }
    private fun mostrato(q: Rif, dove: LinearLayout?, d: JSONObject) {
            if (dove != null) riempi(q, dove, d) else { val m = Messaggio(d); riga = Riga(m, listOf(m), listOf(m)); disegna(); segnaLetto() }
    }
    private fun rileggi(q: Rif, dove: LinearLayout) { Posta.letti.clear(); carica(q, dove, null) }

    private fun riempi(q: Rif, dove: LinearLayout, d: JSONObject) {
        fun tasto(n: String, nudo: Boolean = false, f: () -> Unit) = v.bottone(n, false, nudo = nudo, alto = 40, fai = f)
        dove.removeAllViews(); val salvato = d.optBoolean(SALVATO)
        if (salvato) dove.addView(v.nota(R.drawable.i_telefono, tr("Copia salvata sul telefono: il server non risponde."), tasto(tr("Riprova")) { carica(q, dove, null) }))
        // What we wrote ourselves needs no check.
        if (!salvato && Posta.uso(q.casella, q.cartella) !in MIE && !d.optBoolean("draft") && d.persone("from").none { Posta.mio(it.indirizzo) && Posta.uso(q.casella, q.cartella) == null }) controlla(q, false)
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
        // Posta certificata: il messaggio vero è allegato alla busta del gestore, e si mostra al suo posto.
        val pec = d.optJSONObject("pec"); val originale = Pec.originale(d); var dentro: JSONObject? = null; var apriBusta = originale == null
        val busta = if (originale == null) dove else v.colonna(0).apply { visibility = View.GONE; layoutParams = posto() }
        val vero = v.colonna(0).apply { layoutParams = posto() }
        var stampaBusta: (Boolean) -> Unit = {}
        fun carta(pdf: Boolean = false) { val e = dentro; if (e != null) Stampa.apri(this, e, e.str("html"), "${d.persone("from").firstOrNull()?.indirizzo ?: ""}, ${Quando.intera(this, istante(d.str("date")))}", pdf) else stampaBusta(pdf) }
        val html = d.str("html"); val bloccate = d.optInt("remoteContentBlocked"); val dominio = d.optJSONObject("senderDomain")
        if (html != null && bloccate > 0 && !d.optBoolean("remoteContentLoaded") && !salvato) {
            val falso = d.str("allowlistSkipped") == "dmarc-fail" && dominio != null
            val pulsanti = arrayListOf<View>(tasto(tr("Solo per questa volta")) { carica(q, dove, true) })
            if (dominio != null && !falso) pulsanti += tasto(tr("Sempre da {0}", dominio.optString("display")), true) { fai({ Api.testo(this, "POST", "/api/image-domains", JSONObject().put("domain", dominio.optString("domain"))) }) { rileggi(q, dove) } }
            if (!falso && Posta.preferenze.has("alwaysShowImages") && !Posta.preferenze.optBoolean("alwaysShowImages") && Posta.uso(q.casella, q.cartella) !in listOf("junk", "trash"))
                pulsanti += tasto(tr("Sempre, da tutti"), true) { Preferenze.cambia(this, "alwaysShowImages", true) { rileggi(q, dove); avviso(tr("Fatto. Si cambia nelle impostazioni.")) } }
            busta.addView(v.nota(R.drawable.i_senza_immagini, if (falso) tr("Attenzione: il controllo del mittente (DMARC) per {0} è fallito. Immagini bloccate.", dominio!!.optString("display")) else tr("Contenuti esterni bloccati ({0}) per proteggere la tua privacy.", bloccate), *pulsanti.toTypedArray()))
        }
        occhi[q]?.let { o -> val t = d.optJSONObject("trackers"); o.visibility = if (t == null) View.GONE else View.VISIBLE
            if (t != null) { o.imageTintList = android.content.res.ColorStateList.valueOf(if (passa(d, t)) v.col.notifica else v.col.testo2); o.setOnClickListener { pixel(q, dove, d, t) } } }
        d.str("code")?.let { k -> dove.addView(v.nota(R.drawable.i_chiave, tr("Codice") + ": " + k, v.bottone(tr("Copia codice"), icona = R.drawable.i_copia, alto = 40) { copia(k) })) }
        d.optJSONObject("reads")?.let { r -> val n = r.optInt("opens"); dove.addView(v.nota(if (n > 0) R.drawable.i_occhio else R.drawable.i_occhio_no, aperture(r, d.persone("to").size + d.persone("cc").size + d.persone("bcc").size > 1))) }
        d.optJSONObject("unsubscribe")?.let { u ->
            val posto = FrameLayout(this).apply { layoutParams = posto() }
            fun metti(x: View) { posto.removeAllViews(); posto.addView(x, FrameLayout.LayoutParams(PIENO, GIUSTO).apply { bottomMargin = v.dp(12) }) }
            metti(v.nota(R.drawable.i_iscrizioni, if (d.optBoolean("unsubscribeForged")) tr("È una newsletter, ma il mittente potrebbe essere falso. Disiscriviti solo se lo conosci.") else tr("È una newsletter o una lista."), tasto(if (u.optString("kind") == "pagina") tr("Disiscriviti sul sito") else tr("Disiscriviti")) { disiscrivi(q, u, d.optBoolean("unsubscribeForged")) { metti(v.nota(R.drawable.i_fatto, tr("Richiesta accettata. Può servire qualche giorno perché smettano."))) } }))
            dove.addView(posto)
        }
        val allegati = d.optJSONArray("attachments").oggetti().filter { !it.optBoolean("inline") }
        for (x in allegati) busta.addView(allegato(q, x, via(x), emptyList()))
        if (allegati.size > 1) busta.addView(tutti(q, d.optString("subject"), allegati.map { it to via(it) }))
        Inviti(this, q).let { i -> allegati.filter(Inviti::eIcs).take(Inviti.MASSIMO).forEach { x -> i.mostra(x, via(x), busta) } }
        if (pec != null) {
            val male = pec.optString("kind") == "anomaly" || pec.optString("kind") == "receipt" && pec.optString("receipt") !in listOf("accettazione", "avvenuta-consegna", "presa-in-carico")
            var gira: TextView? = null
            if (originale != null) gira = tasto(tr("Mostra la busta")) { apriBusta = !apriBusta; busta.visibility = if (apriBusta) View.VISIBLE else View.GONE; gira!!.text = if (apriBusta) tr("Nascondi la busta") else tr("Mostra la busta") }
            dove.addView(v.nota(if (male) R.drawable.i_attento else R.drawable.i_scudo_vuoto, nomePec(pec) + " " + tr("La firma del gestore non è verificata."), *listOfNotNull(gira).toTypedArray()))
        }
        if (originale != null) { dove.addView(vero); dove.addView(busta) }

        val testo = d.str("text")
        fun semplice() = testo(testo)
        val posto = v.colonna(0); var intero: String? = html; var chiara = false; var soloTesto = false; var pagina: Pagina? = null
        val css = d.optString("css"); val grafico = d.str("htmlStyle") == "designed"
        fun mostra() {
            posto.removeAllViews()
            val h = intero; if (soloTesto || h == null) { posto.addView(semplice()); return }
            val p = pagina ?: try { Pagina(if (chiara && !v.col.scuro) Pagina.notte(this) else this, ::collegamento).also { pagina = it } } catch (e: RuntimeException) { posto.addView(v.testo(testo ?: tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio."), 16)); return }
            p.mostra(h, css, grafico, if (chiara && !v.col.scuro) Colori(this, true) else v.col, chiara && v.col.scuro); posto.addView(p, posto())
        }
        stampaBusta = { pdf -> Stampa.apri(this, d, intero.takeIf { !soloTesto }, pdf = pdf) }; var tinge: (Boolean) -> Unit = {}
        aspetti[q]?.let { (sfondo, altro) ->
            fun segna() {
                val bianco = v.col.scuro == chiara
                sfondo.tag = if (originale != null) v.col.scuro && dentro?.str("html") != null else html != null && !soloTesto; sfondo.visibility = if (sfondo.tag == true) View.VISIBLE else View.GONE
                sfondo.setImageResource(if (bianco) R.drawable.i_luna else R.drawable.i_sole); (if (bianco) tr("Messaggio su sfondo scuro") else tr("Messaggio su sfondo bianco")).let { sfondo.contentDescription = it; sfondo.tooltipText = it }
            }
            sfondo.setOnClickListener { chiara = !chiara; pagina?.let { posto.removeView(it); it.destroy() }; pagina = null; segna(); mostra(); tinge(chiara) }
            altro.tag = true; altro.visibility = View.VISIBLE
            fun voce(nome: String, solo: Boolean) = Voce(nome, if (soloTesto == solo) R.drawable.i_fatto else 0) { soloTesto = solo; segna(); mostra() }
            altro.setOnClickListener { scegli(null, (if (html != null && testo != null && apriBusta) listOf(voce(tr("Versione HTML"), false), voce(tr("Solo testo"), true)) else emptyList()) +
                (if (riga?.filo?.last()?.rif == q) comandi() else emptyList()) + listOf(Voce(tr("Stampa"), R.drawable.i_stampa) { carta() }, Voce(tr("Esporta in PDF"), R.drawable.i_pdf) { carta(true) })) }
            segna()
            if (originale != null) interno(q, vero, via(originale), emptyList()) { e, colora -> dentro = e; tinge = colora; colora(chiara); segna() }
        }
        busta.addView(posto); mostra()
        if (html != null && d.optBoolean("partial")) immagini(q, d, html) { intero = it; mostra() }
    }
    /** Dove sta un allegato del messaggio, per il server. */
    private fun via(x: JSONObject) = Pec.via(x)
    private fun eEml(x: JSONObject) = Pec.eEml(x)
    /** Ciò che la busta dichiara. Mai "certificato" da noi: chiunque può scrivere quelle intestazioni. */
    private fun nomePec(p: JSONObject) = when (p.optString("kind")) {
        "message" -> tr("Posta certificata (PEC): questo è il messaggio originale, dentro la busta del gestore.")
        "anomaly" -> tr("Busta di anomalia PEC: il messaggio non arriva da una casella certificata.")
        else -> when (p.optString("receipt")) {
            "accettazione" -> tr("Ricevuta PEC: il gestore ha accettato il messaggio.")
            "avvenuta-consegna" -> tr("Ricevuta PEC: il messaggio è stato consegnato.")
            "presa-in-carico" -> tr("Ricevuta PEC: il gestore del destinatario ha preso in carico il messaggio.")
            "non-accettazione" -> tr("Ricevuta PEC: il gestore non ha accettato il messaggio.")
            "preavviso-errore-consegna" -> tr("Ricevuta PEC: il messaggio non risulta ancora consegnato.")
            "rilevazione-virus" -> tr("Ricevuta PEC: il messaggio è stato fermato per un virus.")
            else -> tr("Ricevuta PEC: il messaggio non è stato consegnato.")
        }
    }
    /** Un allegato: toccandolo si scarica, o si legge se è un messaggio, una fattura o un PDF. Messaggi e fatture hanno anche il loro pulsante, come sul web. `via` e `dentro`: come arrivarci. */
    private fun protetto(q: Rif, nomi: List<String>, azione: () -> Unit) {
        val c = controlli[q]
        if (c?.inCorso == true && c.esito == null) { avviso(tr("Controllo allegati, mittente e collegamenti…")); return }
        val b = c?.esito?.optJSONArray("blocked")
        val presi = bloccati(nomi, if (b == null) emptyList() else (0 until b.length()).map { b.optString(it) })
        if (presi.isEmpty()) azione() else chiedi(tr("Allegato pericoloso"), tr("L'antivirus ha bloccato {0}. Aprilo solo se sai per certo cos'è.", presi.joinToString(", ")), tr("Scarica lo stesso"), rosso = true, fai = azione)
    }

    private fun allegato(q: Rif, x: JSONObject, via: String, dentro: List<Int>): View {
        val nome = x.optString("filename"); val fattura = x.optBoolean("invoice"); val interno = (eEml(x) || fattura) && dentro.size < 5; val pdf = LettorePdf.ePdf(x); val leggibile = interno || pdf; val prendi = { scarica(q, x, strada(via, dentro)) }
        val sfoglia = { startActivity(Intent(this, LettorePdf::class.java).putExtra("nome", nome).putExtra("dove", "${q.chiesta}&${strada(via, dentro)}")) }
        val tocco = { if (pdf) sfoglia() else if (interno) leggi(q, nome, via, dentro) else prendi() }
        val giu = if (leggibile) v.icona(R.drawable.i_scarica, tr("Scarica {0}", nome), v.col.tenue, misura = 42, dentro = 17) { protetto(q, listOf(nome)) { prendi() } } else v.figura(R.drawable.i_scarica, v.col.tenue, 17)
        val riga = v.fila(v.figura(if (fattura) R.drawable.i_fattura else if (pdf) R.drawable.i_pdf else if (leggibile) R.drawable.i_letto else R.drawable.i_allegato, v.col.accento, 18), v.testo(nome, 14.5, true, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(11) }; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }, v.testo(android.text.format.Formatter.formatShortFileSize(this, x.optLong("size")), 13, colore = v.col.tenue).apply { setPadding(v.dp(10), 0, v.dp(if (leggibile) 0 else 10), 0) }, giu)
            .apply { background = v.tocco(v.tondo(v.col.superficie2, 16)); setPadding(v.dp(14), 0, v.dp(if (leggibile) 3 else 14), 0); minimumHeight = v.dp(50); accessibilityDelegate = Vista.PULSANTE; layoutParams = posto(sotto = v.dp(8)); setOnClickListener { protetto(q, listOf(nome)) { tocco() } } }
        if (!interno) return riga
        return v.colonna(0, riga, v.bottone(if (fattura) tr("Leggi fattura") else tr("Leggi"), false, if (fattura) R.drawable.i_fattura else R.drawable.i_letto, alto = 42) { protetto(q, listOf(nome)) { leggi(q, nome, via, dentro) } }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = v.dp(10) } }).apply { layoutParams = posto() }
    }
    private fun strada(via: String, dentro: List<Int>) = via + if (dentro.isEmpty()) "" else "&inside=" + dentro.joinToString(".")
    private fun leggi(q: Rif, nome: String, via: String, dentro: List<Int>) {
        val f = Foglio(this, nome, intero = true, grigio = false)
        interno(q, f.corpo, via, dentro) { e, _ -> val carta = { pdf: Boolean -> Stampa.apri(this, e, e.str("html"), pdf = pdf) }; f.pulsanti(v.bottone(tr("Stampa"), false, R.drawable.i_stampa) { carta(false) }, v.bottone(tr("Esporta in PDF"), false, R.drawable.i_pdf) { carta(true) }) }
        f.apri()
    }
    /** Il messaggio dentro un .eml. Le immagini esterne solo a richiesta: di chi l'ha mandato non si sa niente. */
    private fun interno(q: Rif, dove: LinearLayout, via: String, dentro: List<Int>, remoto: Boolean = false, pronto: (JSONObject, (Boolean) -> Unit) -> Unit) {
        dove.removeAllViews(); dove.addView(v.gira())
        fun ancora(immagini: Boolean) = interno(q, dove, via, dentro, immagini, pronto)
        val chiesto = Pec.percorso(q, strada(via, dentro))
        fai({ if (remoto) Api.ogg(this, "GET", "$chiesto&remote=1", tempo = 75_000) else Scorta.pezzo(this, q, chiesto, 75_000) }, { e -> dove.removeAllViews(); dove.addView(v.nota(R.drawable.i_attento, Api.spiega(this, e), v.bottone(tr("Riprova"), false, alto = 40) { ancora(remoto) })) }) { d ->
            dove.removeAllViews()
            val chi = d.persone("from").firstOrNull()
            dove.addView(v.testo(d.optString("subject").ifBlank { tr("(senza oggetto)") }, 17, true).apply { setTextIsSelectable(true) })
            if (d.optBoolean("invoice")) dove.addView(v.testo(tr("Mostrata com'è scritta nel file: conti, mittente e IBAN non sono verificati."), 13.5, colore = v.col.tenue).apply { setLineSpacing(0f, 1.15f); layoutParams = posto(sopra = v.dp(4), sotto = v.dp(12)) })
            else dove.addView(v.testo(listOfNotNull(if (chi == null) tr("(mittente sconosciuto)") else if (chi.nome.isBlank()) chi.indirizzo else "${chi.nome} <${chi.indirizzo}>", tr("a {0}", d.persone("to").joinToString(", ") { it.vista }.ifEmpty { tr("(nascosti)") }), d.persone("cc").joinToString(", ") { it.vista }.ifEmpty { null }?.let { "Cc: $it" }, d.str("date")?.let { Quando.intera(this, istante(it)) }).joinToString("\n"), 13.5, colore = v.col.tenue).apply { setTextIsSelectable(true); setLineSpacing(0f, 1.15f); layoutParams = posto(sopra = v.dp(4), sotto = v.dp(12)) })
            val html = d.str("html"); val bloccate = d.optInt("remoteContentBlocked")
            if (html != null && bloccate > 0 && !d.optBoolean("remoteContentLoaded")) dove.addView(v.nota(R.drawable.i_senza_immagini, tr("Contenuti esterni bloccati ({0}) per proteggere la tua privacy.", bloccate), v.bottone(tr("Solo per questa volta"), false, alto = 40) { ancora(true) }))
            val allegati = d.optJSONArray("attachments").oggetti().filter { !it.optBoolean("inline") }
            for (x in allegati) dove.addView(allegato(q, x, via, dentro + x.getInt("index")))
            if (allegati.size > 1) dove.addView(tutti(q, d.optString("subject"), allegati.map { it to strada(via, dentro + it.getInt("index")) }))
            Inviti(this, q).let { i -> allegati.filter(Inviti::eIcs).take(Inviti.MASSIMO).forEach { x -> i.mostra(x, strada(via, dentro + x.getInt("index")), dove) } }
            val p = if (html == null) null else try { Pagina(this, ::collegamento) } catch (e: RuntimeException) { null }
            fun colora(chiara: Boolean) { p?.mostra(html!!, d.optString("css"), d.str("htmlStyle") == "designed", v.col, chiara) }
            if (p != null) { colora(false); dove.addView(p, posto()) } else dove.addView(testo(d.str("text")))
            pronto(d, ::colora)
        }
    }
    private fun testo(t: String?) = v.testo("", 16).apply { autoLinkMask = Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES; text = t ?: ""; setLinkTextColor(v.col.accento); setTextIsSelectable(true); setLineSpacing(0f, 1.15f); movementMethod = LinkMovementMethod.getInstance(); layoutParams = posto(sopra = v.dp(4)) }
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
    private fun disiscrivi(q: Rif, u: JSONObject, falso: Boolean, fatto: () -> Unit) {
        when (u.optString("kind")) {
            "clic" -> chiedi(tr("Disiscriviti"), if (falso) tr("Chiedere a {0} di non mandarti più questi messaggi? Il mittente potrebbe essere falso. Se non lo conosci, la richiesta conferma solo che il tuo indirizzo è in uso.", u.optString("host")) else tr("Chiedere a {0} di non mandarti più questi messaggi? Chi li manda saprà che li hai aperti. Se è spam, meglio di no.", u.optString("host")), tr("Disiscriviti")) { fai({ Api.testo(this, "POST", "/api/message/unsubscribe", q.json().put("forged", falso), 60_000) }) { fatto() } }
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

    /** Tutti insieme, in una cartella con l'oggetto del messaggio. Se uno non arriva non resta niente: di un file che manca non si accorgerebbe nessuno. */
    private fun tutti(q: Rif, oggetto: String, l: List<Pair<JSONObject, String>>): View {
        val c = applicationContext; var lavora = false; val scritta = tr("Scarica tutti ({0})", l.size); lateinit var b: TextView
        b = v.bottone(scritta, false, R.drawable.i_cartella, alto = 42) {
            protetto(q, l.map { it.first.optString("filename") }) {
            if (lavora) return@protetto
            lavora = true
            fun conta(n: Int) { b.text = tr("Scarico {0} di {1}…", n, l.size) }
            conta(1); val cartella = Scaricati.sicuro(oggetto).ifEmpty { tr("Allegati") }
            fai({
                val dove = Scaricati.dove(c, cartella); val fatti = ArrayList<Uri>()
                try {
                    for ((i, a) in l.withIndex()) {
                        val (x, strada) = a; runOnUiThread { conta(i + 1) }
                        fatti += Scaricati.metti(c, Scaricati.nome(x.optString("filename")), tipoDi(x), dove) { o -> Scorta.allegato(c, "${q.chiesta}&$strada").use { it.copyTo(o) } }.uri
                    }
                } catch (e: Exception) { fatti.forEach { Scaricati.butta(c, it) }; dove.genitore?.let { Scaricati.butta(c, it) }; throw e }
            }, { e -> lavora = false; b.text = scritta; avviso(tr("{0} non scaricato: {1}", cartella, Api.spiega(this, e))) }) { lavora = false; b.text = scritta; avviso(tr("Salvati nella cartella {0}", cartella)) }
            }
        }
        return b.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = v.dp(10) } }
    }
    private fun tipoDi(x: JSONObject) = if (Inviti.eIcs(x)) "text/calendar" else if (LettorePdf.ePdf(x)) "application/pdf" else x.optString("mimeType").ifEmpty { "application/octet-stream" }
    /** Gli allegati finiscono nella cartella scelta, o in Download. `apri`: e subito nell'app che li sa leggere. */
    internal fun scarica(q: Rif, x: JSONObject, strada: String, apri: Boolean = false) {
        val nome = Scaricati.nome(x.optString("filename")); val tipo = tipoDi(x)
        if (!apri) avviso(tr("Scarico {0}…", nome))
        val c = applicationContext
        fai({
            val h = Scorta.allegato(c, "${q.chiesta}&$strada")
            Scaricati.metti(c, nome, tipo) { o -> h.use { it.copyTo(o) } }
        }, { e -> avviso(tr("{0} non scaricato: {1}", nome, Api.spiega(this, e))) }) { x -> if (apri) Scaricati.vedi(this, x.uri, tipo) else Scaricati.detto(this, nome, x, tipo) }
    }
    /** Si risponde all'ultimo messaggio della conversazione. */
    private fun rispondi(modo: String) { val m = riga?.filo?.last() ?: return; startActivity(Intent(this, Scrivi::class.java).putExtra("modo", modo).putExtra("a", m.rif.json().toString())) }

    internal companion object {

        /** Put on a message read from the phone. */
        private const val SALVATO = "salvato"
        /** Folders with what we wrote. */
        private val MIE = listOf("sent", "drafts")
        /** Come web/src/openings.ts. */
        fun aperture(s: Schermata, r: JSONObject, tanti: Boolean): String {
            val n = r.optInt("opens"); val prima = r.str("first"); val ultima = r.str("last")
            if (n > 0 && prima != null) {
                val quando = Quando.intera(s, istante(prima)); val t = if (tanti) s.tr("Probabilmente letto da almeno un destinatario: {0}", quando) else s.tr("Probabilmente letto: {0}", quando)
                return if (n > 1 && ultima != null) t + " · " + s.tr("{0} volte, l'ultima {1}", n, Quando.intera(s, istante(ultima))) else t
            }
            return if (r.optBoolean("auto")) s.tr("Scaricato in automatico da un programma: forse non è stato letto.") else s.tr("Non risulta aperto. Se il destinatario blocca le immagini, non si può sapere.")
        }
    }
}
