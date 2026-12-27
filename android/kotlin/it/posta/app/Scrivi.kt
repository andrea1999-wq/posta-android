package it.posta.app

import android.content.Intent
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import android.text.*
import android.view.*
import android.widget.*
import java.io.OutputStream
import java.util.UUID
import org.json.*

/** Un messaggio da scrivere: nuovo, risposta, inoltro o bozza ripresa. */
class Scrivi : Schermata() {
    private lateinit var da: TextView; private lateinit var a: CampoIndirizzi; private lateinit var cc: CampoIndirizzi; private lateinit var ccn: CampoIndirizzi
    private lateinit var oggetto: EditText; private lateinit var testo: Editore; private lateinit var allegati: LinearLayout; private lateinit var altri: LinearLayout; private lateinit var piu: TextView; private lateinit var citazione: Leva
    private lateinit var manda: TextView; private lateinit var orologio: ImageButton; private lateinit var salva: TextView; private lateinit var occhio: ImageButton
    /** The reading pixel chosen with the button: 0 none, 1 hidden, 2 with a notice. Always none at the start. */
    private var pixel = 0
    /** Bytes the attachments can weigh in all with each mailbox, once known. An older server doesn't say it. */
    private val limiti = HashMap<String, Long>()
    private fun limite() = if (caselle.isEmpty()) -1 else limiti[casella().id] ?: -1
    private fun peso() = vecchi.sumOf { maxOf(0L, it.optLong("size", 0)) } + nuovi.sumOf { maxOf(0L, it.misura) }
    private fun chiediLimite() { val c = casella().id; if (c !in limiti) fai({ Api.ogg(this, "GET", "/api/send-limit?accountId=" + Api.q(c)) }, { }) { limiti[c] = it.optLong("files", -1); disegnaAllegati() } }
    private var scelta = 0
    override val spazioAvvisi get() = 74
    private var caselle: List<Casella> = emptyList()
    /** L'originale sotto la risposta, così com'è. */
    private var citato = ""
    /** The original as it will be sent, under what is written, and the page over everything to change it. */
    private lateinit var vista: LinearLayout; private lateinit var tutto: FrameLayout; private lateinit var modifica: View
    private var aperto: View? = null
    private var risponde: String? = null; private var catena = JSONArray()
    private var rispostaA: JSONObject? = null; private var bozza: JSONObject? = null; private var inoltrato: JSONObject? = null
    private val vecchi = ArrayList<JSONObject>()
    private class Nuovo(val uri: Uri, val nome: String, val tipo: String, val misura: Long)
    private val nuovi = ArrayList<Nuovo>()
    /** Files gone to Drive or OneDrive: the message carries their link. The orphans are in no draft and no message sent. */
    private val collegati = ArrayList<Grandi.Link>(); private val orfani = HashSet<String>()
    private var firma = ""; private var pronto = false; private var inviando = false; private var prima = ""
    private var salvataggio = UUID.randomUUID().toString()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        fun riga(nome: String, x: View, vararg dopo: View) = v.fila(v.testo(nome, 15, colore = v.col.tenue).apply { minWidth = v.dp(66) }, x.apply { layoutParams = posto(0, peso = 1f) }, *dopo).apply { minimumHeight = v.dp(46) }
        da = v.testo("", 16, righe = 1).apply { gravity = Gravity.CENTER_VERTICAL; minHeight = v.dp(46); contentDescription = tr("Da"); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { scegliCasella() }
            setCompoundDrawablesRelative(null, null, getDrawable(R.drawable.i_giu)!!.mutate().apply { setTint(v.col.testo2); setBounds(0, 0, v.dp(17), v.dp(17)) }, null) }
        a = indirizzi(); cc = indirizzi(); ccn = indirizzi()
        oggetto = nudo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        testo = Editore(v).apply { background = null; textSize = 16f; setTextColor(v.col.testo); setHintTextColor(v.col.tenue); setLinkTextColor(v.col.accento); importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO; gravity = Gravity.TOP; minLines = 8; setLineSpacing(0f, 1.15f); setPadding(0, v.dp(10), 0, v.dp(14)); hint = tr("Scrivi qui…"); layoutParams = posto() }
        altri = v.colonna(0, riga("Cc", cc), v.linea(), riga(tr("Ccn"), ccn), v.linea()).apply { visibility = View.GONE }
        allegati = v.colonna(0)
        citazione = v.scelta(tr("Aggiungi sotto il messaggio originale"), true) { mostraOriginale(false) }.apply { visibility = View.GONE; textSize = 15f; setTextColor(v.col.testo2) }
        vista = v.colonna(0); modifica = v.bottone(tr("Modifica il messaggio originale"), false, R.drawable.i_scrivi, alto = 40) { cambiaOriginale() }.apply { visibility = View.GONE; layoutParams = posto(GIUSTO, sopra = v.dp(4), sotto = v.dp(8)) }
        piu = v.testo("Cc/Ccn", 13.5, true, v.col.accento).apply { setPadding(v.dp(12), v.dp(12), 0, v.dp(12)); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { altri.visibility = View.VISIBLE; visibility = View.GONE } }
        val titolo = v.testo(tr("Nuovo messaggio"), 22, true, righe = 1).apply { layoutParams = posto(0, peso = 1f) }
        oggetto.quandoCambia { titolo.text = it.ifBlank { tr("Nuovo messaggio") } }
        val testa = v.fila(titolo, v.icona(R.drawable.i_elimina, tr("Butta via"), dentro = 19) { butta() }, v.icona(R.drawable.i_chiudi, tr("Chiudi"), dentro = 19) { indietro() }).apply { setPadding(v.dp(20), v.dp(8), v.dp(10), v.dp(4)) }
        val dentro = v.colonna(0, riga(tr("Da"), da), v.linea(), riga(tr("A"), a, piu), v.linea(), altri, riga(tr("Oggetto"), oggetto), v.linea(), formato(), testo, allegati, citazione, modifica, vista).apply { setPadding(v.dp(20), 0, v.dp(20), v.dp(16)) }
        manda = v.bottone(tr("Invia"), icona = R.drawable.i_invia, alto = 44) { invia(null) }.apply { background = v.tocco(meta(true)); setPadding(v.dp(16), 0, v.dp(14), 0) }
        orologio = v.icona(R.drawable.i_calendario_ora, tr("Programma l'invio"), android.graphics.Color.WHITE, misura = 44, dentro = 18) { nascondiTastiera(); Azioni.quando(this, tr("Invia")) { invia(it) } }.apply { background = v.tocco(meta(false)); layoutParams = posto(v.dp(42), v.dp(44)).apply { marginStart = v.dp(1) } }
        salva = v.bottone(tr("Salva bozza"), false, alto = 44) { salvaBozza(false) }.apply { maxLines = 1; setPadding(v.dp(15), 0, v.dp(15), 0); layoutParams = posto(GIUSTO).apply { marginStart = v.dp(7) } }
        occhio = v.icona(R.drawable.i_occhio_no, tr("Pixel di lettura: spento"), misura = 44, dentro = 19) { nascondiTastiera(); domandaPixel(tr("No, senza pixel"), R.drawable.i_occhio_no) { pixel = it; segnaPixel() } }.apply { visibility = View.GONE }
        val piede = v.fila(manda, orologio, salva, View(this).apply { layoutParams = posto(0, 1, 1f) }, occhio, v.icona(R.drawable.i_allegato, tr("Allega file"), misura = 44, dentro = 19) { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 1) }).apply { setPadding(v.dp(12), v.dp(7), v.dp(8), v.dp(9)) }
        tutto = FrameLayout(this).apply { addView(v.colonna(0, testa, ScrollView(this@Scrivi).apply { isFillViewport = true; barraLaterale(v); layoutParams = posto(PIENO, 0, 1f); addView(dentro) }, piede).apply { setBackgroundColor(v.col.foglio.takeIf { !v.col.scuro } ?: v.col.fondo) }) }
        mostra(tutto)
        accendi(false)
        aScrivere = true
        b?.getString("salvataggio")?.let { intent.putExtra("ripresa", it) }
        prepara()
    }
    /** Le due metà del pulsante per spedire: subito, o più tardi. */
    private fun meta(sinistra: Boolean) = android.graphics.drawable.GradientDrawable().apply { val r = v.dp(22).toFloat(); setColor(v.col.pieno); cornerRadii = if (sinistra) floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r) else floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f) }
    private fun accendi(si: Boolean) { for (x in listOf(manda, orologio, salva)) { x.isEnabled = si; x.alpha = if (si) 1f else .55f } }
    private fun formato(): View {
        val f = v.fila().apply { setPadding(0, v.dp(4), 0, v.dp(4)) }; val segni = ArrayList<Pair<ImageButton, () -> Boolean>>()
        fun tasto(i: Int, n: String, acceso: (() -> Boolean)?, fai: () -> Unit) { val b = v.icona(i, n, dentro = 17, fai = fai).apply { layoutParams = LinearLayout.LayoutParams(0, v.dp(40), 1f); scaleType = ImageView.ScaleType.CENTER_INSIDE; isFocusable = false }; f.addView(b); if (acceso != null) segni += b to acceso }
        fun riga() = f.addView(View(this).apply { setBackgroundColor(v.col.bordo) }, posto(v.dp(1), v.dp(22), lato = v.dp(3)))
        for ((i, n, k) in listOf(Triple(R.drawable.i_grassetto, tr("Grassetto"), Editore.Segno.GRASSETTO), Triple(R.drawable.i_corsivo, tr("Corsivo"), Editore.Segno.CORSIVO), Triple(R.drawable.i_sottolineato, tr("Sottolineato"), Editore.Segno.SOTTOLINEATO), Triple(R.drawable.i_barrato, tr("Barrato"), Editore.Segno.BARRATO))) tasto(i, n, { testo.acceso(k) }) { testo.requestFocus(); testo.cambia(k) }
        riga()
        for ((i, n, k) in listOf(Triple(R.drawable.i_puntini, tr("Elenco puntato"), Editore.Riga.PUNTI), Triple(R.drawable.i_numeri, tr("Elenco numerato"), Editore.Riga.NUMERI), Triple(R.drawable.i_citazione, tr("Citazione"), Editore.Riga.CITAZIONE))) tasto(i, n, { testo.riga() == k }) { testo.requestFocus(); testo.cambia(k) }
        tasto(R.drawable.i_collega, tr("Link"), null) { link() }
        riga(); tasto(R.drawable.i_pulisci, tr("Togli formattazione"), null) { testo.pulisci() }
        testo.mosso = { for ((b, acceso) in segni) { val si = acceso(); if (si != b.isSelected) { b.isSelected = si; b.imageTintList = android.content.res.ColorStateList.valueOf(if (si) v.col.accento else v.col.testo2); b.background = v.tocco(if (si) v.tondo(v.col.attivo, 12) else null, 12) } } }
        return f
    }
    private fun link() {
        val i = testo.selectionStart; val j = testo.selectionEnd
        val f = Foglio(this, tr("Link")); val c = v.campo("https://…", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { isSingleLine = true; contentDescription = tr("Indirizzo del link (https://…)") }
        f.corpo.addView(c)
        f.pulsanti(v.bottone(tr("Aggiungi")) {
            val u = c.text.toString().trim()
            if (!Regex("(https?://|mailto:).+", RegexOption.IGNORE_CASE).matches(u)) avviso(tr("I link devono iniziare con https://, http:// o mailto:"))
            else { f.chiudi(); testo.requestFocus(); if (i >= 0 && j <= testo.length()) testo.setSelection(i, j); testo.collega(u) }
        }); f.apri()
    }
    private fun nomeCasella(c: Casella) = c.dati.optString("displayName").let { if (it.isBlank()) c.email else "$it <${c.email}>" }
    private fun scegliCasella() { if (caselle.size > 1) scegli(tr("Da"), caselle.mapIndexed { i, c -> Voce(nomeCasella(c), scelta = i == scelta) { scelta = i; da.text = nomeCasella(c); cambiaFirma(); disegnaAllegati(); chiediLimite() } }) }
    private fun nudo(tipo: Int) = EditText(this).apply { inputType = tipo; background = null; textSize = 16f; setTextColor(v.col.testo); setHintTextColor(v.col.tenue); importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO }
    private fun indirizzi() = CampoIndirizzi(v, this).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_MULTI_LINE; background = null; textSize = 16f; setTextColor(v.col.testo); threshold = 2; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        setAdapter(object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1) {
            override fun getFilter() = object : Filter() {
                override fun performFiltering(s: CharSequence?): FilterResults { val l = if (s.isNullOrBlank()) emptyList() else try { Api.lista(this@Scrivi, "/api/recipients?q=" + Api.q(s.trim())).map { Persona(it).intero } } catch (e: Exception) { emptyList() }; return FilterResults().apply { values = l; count = l.size } }
                @Suppress("UNCHECKED_CAST") override fun publishResults(s: CharSequence?, r: FilterResults) { clear(); addAll(r.values as List<String>); if (r.count > 0) notifyDataSetChanged() else notifyDataSetInvalidated() }
            }
        })
    }

    /** Legge ciò che serve dal server, poi riempie i campi. */
    private fun prepara() {
        val modo = intent.getStringExtra("modo"); val verso = intent.getStringExtra("a")?.let { Rif(JSONObject(it)) }; val vecchia = intent.getStringExtra("bozza")?.let { Rif(JSONObject(it)) }; val ripresa = intent.getStringExtra("ripresa")
        fai({
            if (Posta.io == null) { val io = Api.ogg(this, "GET", "/api/me"); FILO.post { if (Posta.io == null) Posta.io = io } }
            val c = Posta.caselle.ifEmpty { Api.lista(this, "/api/accounts").map(::Casella) }
            // Da citare serve la versione senza immagini esterne, così non finiscono nella risposta.
            val d = when { ripresa != null -> Api.ogg(this, "GET", "/api/autosaves/" + Api.q(ripresa)); verso != null || vecchia != null -> Api.ogg(this, "GET", "/api/message?" + (verso ?: vecchia)!!.chiesta + "&remote=0", tempo = 75_000); else -> null }
            c to d
        }, { e -> aScrivere = false; finish(); dillo(Api.spiega(this, e)) }) { (c, d) ->
            if (c.isEmpty()) { aScrivere = false; finish(); dillo(tr("Aggiungi una casella di posta per cominciare.")); return@fai }
            caselle = c
            val quale = d?.str("accountId") ?: intent.getStringExtra("casella") ?: Posta.dove.casella
            scelta = maxOf(0, c.indexOfFirst { it.id == quale }); da.text = nomeCasella(casella())
            when { ripresa != null -> { salvataggio = ripresa; riprendi(d!!) }; vecchia != null -> daBozza(d!!); verso != null -> rispondi(modo!!, d!!); else -> { intent.getStringExtra("mailto")?.let(::daIndirizzo); metti(testo.text.toString()) } }
            for (x in listOf(a, cc, ccn)) x.chiudi()
            occhio.visibility = if (chiedePixel()) View.GONE else View.VISIBLE
            mostraOriginale(true)
            if (cc.text.isNotEmpty() || ccn.text.isNotEmpty()) { altri.visibility = View.VISIBLE; piu.visibility = View.GONE }
            disegnaAllegati()
            chiediLimite()
            pronto = true; accendi(true); prima = impronta()
            if (a.text.isEmpty()) a.requestFocus() else { testo.requestFocus(); testo.setSelection(0) }
        }
    }
    private fun casella() = caselle[scelta]
    private fun firmaDi(id: String) = (Posta.preferenze.optJSONObject("signatures")?.str(id) ?: Posta.preferenze.optString("signature")).trim()
    /** Il testo con sotto la firma della casella. */
    private fun metti(t: String) { firma = firmaDi(casella().id); testo.setText(t + if (firma.isEmpty()) "" else "\n\n-- \n$firma") }
    private fun cambiaFirma() {
        if (bozza != null) return
        val dopo = firmaDi(casella().id); if (dopo == firma) return
        val coda = if (firma.isEmpty()) "" else "\n\n-- \n$firma"
        // Ritoccata a mano: si lascia com'è.
        if (!testo.text.endsWith(coda)) return
        val n = testo.text.length; testo.text.replace(n - coda.length, n, if (dopo.isEmpty()) "" else "\n\n-- \n$dopo"); firma = dopo
    }
    private fun List<Persona>.scritte() = joinToString("") { it.intero + ", " }
    private fun daIndirizzo(s: String) {
        val m = try { android.net.MailTo.parse(s) } catch (e: RuntimeException) { return }
        a.setText(m.to?.let { if (it.isBlank()) "" else "$it, " }); oggetto.setText(m.subject?.replace(Regex("[\r\n]+"), " ")); testo.setText(m.body)
        val h = m.headers.mapKeys { it.key.lowercase() }; cc.setText(h["cc"]); ccn.setText(h["bcc"])
    }
    private fun rispondi(modo: String, d: JSONObject) {
        val mia = casella().email.lowercase(); val mittenti = d.persone("from"); val a0 = d.persone("to"); val mio = mittenti.any { it.indirizzo.lowercase() == mia }
        val o = d.optString("subject"); val html = originale(d)
        catena = JSONArray(d.optJSONArray("references").stringhe() + listOfNotNull(d.str("messageId")))
        val rif = Rif(d).json()
        fun h(s: String) = TextUtils.htmlEncode(s)
        if (modo == "forward") {
            oggetto.setText(if (Regex("^\\s*(fwd?|wg|vs|i|inoltro)\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(o)) o else "Fwd: $o")
            val t = listOfNotNull("---------- " + tr("Messaggio inoltrato") + " ----------", tr("Da") + ": " + mittenti.joinToString(", ") { it.intero }, tr("Data") + ": " + Quando.intera(this, istante(d.str("date"))), tr("Oggetto") + ": $o", tr("A") + ": " + a0.joinToString(", ") { it.intero }, d.persone("cc").joinToString(", ") { it.intero }.ifEmpty { null }?.let { "Cc: $it" })
            citato = "<p>" + t.joinToString("<br>", transform = ::h) + "</p><div>$html</div>"
            inoltrato = rif; vecchi += d.optJSONArray("attachments").oggetti().filter { !it.optBoolean("inline") }
        } else {
            oggetto.setText(if (Regex("^\\s*(re|aw|sv|antw|r|rif)\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(o)) o else "Re: $o")
            val primi = d.persone("replyTo").ifEmpty { mittenti }
            val visti = hashSetOf(mia)
            val dest = if (modo == "replyAll") (if (mio) a0 else primi + a0).filter { visti.add(it.indirizzo.lowercase()) } else if (mio) a0 else primi
            a.setText(dest.ifEmpty { primi }.scritte())
            if (modo == "replyAll") cc.setText(d.persone("cc").filter { visti.add(it.indirizzo.lowercase()) }.scritte())
            citato = "<p>" + h(tr("{0}, {1} ha scritto:", Quando.intera(this, istante(d.str("date"))), mittenti.firstOrNull()?.intero ?: tr("qualcuno"))) + "</p><blockquote type=\"cite\">$html</blockquote>"
            risponde = d.str("messageId"); rispostaA = rif
        }
        metti("")
    }
    /** La riga che annuncia il pixel vale per l'invio di allora, non per una bozza ripresa o una citazione. */
    private fun originale(d: JSONObject) = d.str("html")?.let { Pagina.senzaAvviso(it) } ?: Pagina.daTesto(d.str("text") ?: "")
    private fun daBozza(d: JSONObject) {
        a.setText(d.persone("to").scritte()); cc.setText(d.persone("cc").scritte()); ccn.setText(d.persone("bcc").scritte()); oggetto.setText(d.optString("subject"))
        risponde = d.str("inReplyTo"); catena = d.optJSONArray("references") ?: JSONArray()
        bozza = Rif(d).json(); inoltrato = bozza; vecchi += d.optJSONArray("attachments").oggetti().filter { !it.optBoolean("inline") }
        apriHtml(originale(d))
    }
    /** La parte scritta si può ritoccare; quella citata resta intera, com'è. */
    private fun apriHtml(html: String) {
        val n = Pagina.doveCita(html)
        citato = if (n >= 0) html.substring(n) else ""
        testo.apri(if (n >= 0) html.substring(0, n) else html)
    }
    private fun mostraOriginale(nuovo: Boolean) {
        val si = citato.isNotEmpty() && citazione.isChecked
        citazione.visibility = if (citato.isEmpty()) View.GONE else View.VISIBLE
        modifica.visibility = if (si) View.VISIBLE else View.GONE; vista.visibility = modifica.visibility
        if (nuovo) { for (i in 0 until vista.childCount) (vista.getChildAt(i) as? Pagina)?.destroy(); vista.removeAllViews() }
        // Without a system WebView there is nothing to show it with: it is sent all the same.
        if (si && vista.childCount == 0) try { vista.addView(Pagina(this) {}.apply { mostra(citato, "", true, v.col) }, posto()) } catch (e: RuntimeException) { modifica.visibility = View.GONE }
    }
    /** The original on a page of its own: the message's scripts stay forbidden (CSP), only ours can read back what was written. */
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private fun cambiaOriginale() {
        if (aperto != null || inviando) return
        nascondiTastiera()
        var inizio: String? = null
        val p = Pagina(this) {}
        fun leggi(poi: (String) -> Unit) = p.evaluateJavascript("document.body.innerHTML") { r -> (JSONTokener(r ?: "null").nextValue() as? String)?.let(poi) }
        p.settings.javaScriptEnabled = true; p.isVerticalScrollBarEnabled = true
        p.pronta = { if (inizio == null) p.evaluateJavascript("document.body.contentEditable='true';document.body.style.minHeight='90vh';document.body.style.outline='none'") { leggi { inizio = it } } }
        val fatto = v.bottone(tr("Fatto"), alto = 40) { if (inizio == null) chiudiOriginale() else leggi { dopo -> if (dopo != inizio) { citato = if (Pagina.vuoto(dopo)) "" else dopo; mostraOriginale(true) }; chiudiOriginale() } }
        val testa = v.fila(v.testo(tr("Messaggio originale"), 20, true, righe = 1).apply { layoutParams = posto(0, peso = 1f) }, v.bottone(tr("Annulla"), false, alto = 40) { chiudiOriginale() }.apply { layoutParams = posto(GIUSTO).apply { marginEnd = v.dp(8) } }, fatto.apply { layoutParams = posto(GIUSTO) }).apply { setPadding(v.dp(20), v.dp(8), v.dp(12), v.dp(8)) }
        p.mostra(citato, "", true, v.col)
        aperto = v.colonna(0, testa, p.apply { layoutParams = posto(PIENO, 0, 1f) }).apply { isClickable = true; setBackgroundColor(v.col.foglio.takeIf { !v.col.scuro } ?: v.col.fondo); tag = p }
        tutto.getChildAt(0).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        tutto.addView(aperto, FrameLayout.LayoutParams(PIENO, PIENO)); p.requestFocus()
    }
    private fun chiudiOriginale() {
        val x = aperto ?: return; aperto = null; nascondiTastiera(); tutto.removeView(x); (x.tag as Pagina).destroy()
        tutto.getChildAt(0).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }
    private fun riprendi(d: JSONObject) {
        a.setText(d.optString("to")); cc.setText(d.optString("cc")); ccn.setText(d.optString("bcc")); oggetto.setText(d.optString("subject")); risponde = d.str("inReplyTo"); catena = d.optJSONArray("references") ?: JSONArray()
        inoltrato = d.optJSONObject("forwardFrom"); bozza = d.optJSONObject("replaceDraft"); rispostaA = d.optJSONObject("answering"); vecchi += d.optJSONArray("forwardAttachments").oggetti()
        apriHtml(d.optString("html"))
        val f = d.optJSONArray("files").stringhe(); if (f.isNotEmpty()) avviso(tr("Riallega questi file: {0}", f.joinToString(", ")))
    }

    // ---- allegati -----------------------------------------------------------------------------------

    @Deprecated("") override fun onActivityResult(n: Int, esito: Int, i: Intent?) {
        if (n != 1 || esito != RESULT_OK || i == null) return
        val l = i.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } } ?: listOfNotNull(i.data)
        val scelti = ArrayList<Nuovo>()
        // Solo documenti scelti dall'utente: mai file interni dell'app.
        for (u in l) if (u.scheme == "content" && u.authority != packageName) {
            var nome = "allegato"; var misura = -1L
            try { contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) { nome = it.getString(0) ?: nome; misura = if (it.isNull(1)) -1 else it.getLong(1) } } } catch (e: RuntimeException) { }
            scelti += Nuovo(u, nome, contentResolver.getType(u) ?: "application/octet-stream", misura)
        }
        val max = limite(); val bene = Peso.entrano(scelti.map { it.misura }, peso(), max); val fuori = scelti.filterIndexed { n, _ -> !bene[n] }
        nuovi += scelti.filterIndexed { n, _ -> bene[n] }
        disegnaAllegati()
        val enorme = fuori.find { it.misura > max }
        val motivo = if (enorme != null) tr("“{0}” pesa {1}: con questa casella gli allegati possono pesare al massimo {2} in tutto.", enorme.nome, Peso.mega(enorme.misura), Peso.mega(max))
        else if (fuori.isNotEmpty()) tr("Non c’è più posto per {0}: con questa casella gli allegati possono pesare al massimo {1} in tutto.", fuori.joinToString(", ") { "“${it.nome}”" }, Peso.mega(max)) else return
        Grandi(this).proponi(fuori.map { Grandi.File(it.uri, it.nome, it.tipo, it.misura) }, motivo, casella().email) { l ->
            collegati += l; orfani += l.map { it.id }; mettiLink(l); disegnaAllegati()
        }
    }
    /** One line for each file, above the signature. */
    private fun mettiLink(l: List<Grandi.Link>) {
        val coda = if (firma.isEmpty()) "" else "\n\n-- \n$firma"
        val t = testo.text; var qui = if (coda.isNotEmpty() && t.toString().endsWith(coda)) t.length - coda.length else t.length
        for (f in l) {
            val capo = if (qui == 0 || t[qui - 1] == '\n') "" else "\n"
            t.insert(qui, capo + f.nome + " (" + Peso.mega(f.misura) + ", " + f.disco + ")\n"); qui += capo.length
            t.setSpan(android.text.style.URLSpan(f.url), qui, qui + f.nome.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            qui = t.indexOf("\n", qui) + 1
        }
    }
    private fun togliLink(f: Grandi.Link) {
        val t = testo.text
        for (x in t.getSpans(0, t.length, android.text.style.URLSpan::class.java)) if (x.url == f.url) {
            val a = t.getSpanStart(x); var b = t.getSpanEnd(x); val dopo = " (" + Peso.mega(f.misura) + ", " + f.disco + ")"
            t.removeSpan(x); if (t.startsWith(dopo, b)) b += dopo.length; if (b < t.length && t[b] == '\n') b++
            t.delete(a, b)
        }
        collegati -= f; orfani -= f.id; Grandi.togli(applicationContext, f.id)
    }
    private fun disegnaAllegati() {
        allegati.removeAllViews()
        fun uno(nome: String, misura: Long, togli: () -> Unit) = allegati.addView(v.fila(v.figura(R.drawable.i_allegato, v.col.testo2, 18), v.testo(nome, 14, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(10) } }, v.testo(if (misura >= 0) android.text.format.Formatter.formatShortFileSize(this, misura) else "", 12, colore = v.col.tenue), v.icona(R.drawable.i_chiudi, tr("Togli {0}", nome)) { togli(); disegnaAllegati() })
            .apply { background = v.tondo(v.col.superficie2, 16); setPadding(v.dp(14), 0, v.dp(4), 0); minimumHeight = v.dp(48); layoutParams = posto(sopra = v.dp(8)) })
        for (x in vecchi.toList()) uno(x.optString("filename"), x.optLong("size", -1)) { vecchi -= x }
        for (x in nuovi.toList()) uno(x.nome, x.misura) { nuovi -= x }
        val max = limite(); val conPeso = max >= 0 && allegati.childCount > 0
        for (x in collegati.toList()) uno(x.nome + " · " + x.disco, x.misura) { togliLink(x) }
        if (conPeso) allegati.addView(v.testo(tr("{0} su {1} al massimo", Peso.mega(peso()), Peso.mega(max)), 12.5, colore = if (peso() > max) v.col.pericolo else v.col.tenue).apply { setPadding(v.dp(14), v.dp(8), 0, 0) })
    }

    // ---- salvare e spedire --------------------------------------------------------------------------

    private fun html(): String {
        val scritto = testo.html()
        return scritto + if (citato.isNotEmpty() && citazione.isChecked) "<br>$citato" else ""
    }
    private fun pulito(e: EditText) = e.text.toString().trim().trimEnd(',').trim()
    private fun comune() = JSONObject().put("accountId", casella().id).put("to", pulito(a)).put("cc", pulito(cc)).put("bcc", pulito(ccn)).put("subject", oggetto.text.toString()).put("html", html()).put("inReplyTo", risponde ?: JSONObject.NULL).put("references", catena)
        .put("replaceDraft", bozza ?: JSONObject.NULL).put("answering", rispostaA ?: JSONObject.NULL)
    private fun carico(invio: Boolean, quando: Long? = null) = comune().put("forwardFrom", inoltrato?.takeIf { vecchi.isNotEmpty() }?.let { r -> JSONObject(r.toString()).put("indices", JSONArray(vecchi.filter { it.str("part") == null }.map { it.getInt("index") })).put("parts", JSONArray(vecchi.mapNotNull { it.str("part") })) } ?: JSONObject.NULL)
        .put("autosave", salvataggio).apply { if (invio) put("undoSeconds", Posta.preferenze.optInt("undoSendSeconds", 10)).put("sendAt", quando?.let { java.time.Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL) }
    private fun modulo(percorso: String, carico: JSONObject): JSONObject {
        val sep = "posta" + UUID.randomUUID().toString().replace("-", "")
        fun OutputStream.dice(s: String) = write(s.toByteArray())
        return Api.apri(this, "POST", percorso, "multipart/form-data; boundary=$sep", 180_000) { o ->
            o.dice("--$sep\r\nContent-Disposition: form-data; name=\"payload\"\r\n\r\n$carico\r\n")
            for (f in nuovi) {
                val nome = f.nome.replace(Regex("[\\p{Cntrl}]"), "_").replace("\"", "%22")
                o.dice("--$sep\r\nContent-Disposition: form-data; name=\"files\"; filename=\"$nome\"\r\nContent-Type: ${f.tipo.replace(Regex("[\\r\\n]"), "")}\r\n\r\n")
                (contentResolver.openInputStream(f.uri) ?: throw java.io.IOException(f.nome)).use { it.copyTo(o) }
                o.dice("\r\n")
            }
            o.dice("--$sep--\r\n")
        }.inputStream.use { JSONObject(Rete.leggi(it, 1 shl 20)) }
    }
    /** `quando` null: parte dopo l'attesa scelta nelle impostazioni. */
    private fun invia(quando: Long?) {
        if (!pronto || inviando) return
        if (listOf(a, cc, ccn).all { pulito(it).isEmpty() }) { avviso(tr("Aggiungi almeno un destinatario")); return }
        // With another mailbox chosen, what was fine before may be too much.
        limite().let { if (it >= 0 && peso() > it) { avviso(tr("Gli allegati pesano {0}: con questa casella possono pesare al massimo {1} in tutto.", Peso.mega(peso()), Peso.mega(it))); return } }
        val via = { traccia: Boolean, avvisa: Boolean ->
            inviando = true; accendi(false); nascondiTastiera()
            val file = Peso.conAllegati(vecchi.size + nuovi.size, peso()) { t, x -> tr(t, *x) }
            avviso(if (file.isEmpty()) tr("Invio…") else tr("Invio…") + " " + file)
            val c = carico(true, quando).put("track", traccia).put("trackNotice", avvisa)
            fai({ modulo("/api/send", c) }, { e -> inviando = false; accendi(true); sbaglio(e) }) { r ->
                aScrivere = false; pronto = false
                // First it closes: a notice shown here would go away with this screen, together with its buttons.
                finish()
                val coda = r.optJSONObject("queued")
                if (coda != null) dillo(if (coda.optBoolean("scheduled")) Peso.unisci(tr("Parte {0}", Quando.torna(this, istante(coda.str("sendAt")))), file) else file, tr("Annulla"),
                    // A message with a time chosen has its own page for leaving earlier.
                    if (coda.optBoolean("scheduled")) null else tr("Invia ora") to { s: Schermata -> s.fai({ Api.testo(s, "POST", "/api/outbox/" + Api.q(coda.getString("id")) + "/send-now", tempo = 60_000) }) { novita(); s.avviso(s.tr("Invio…")) } },
                    // Never more than the chosen wait, even if the phone's clock is behind.
                    if (coda.optBoolean("scheduled")) 0 else android.os.SystemClock.elapsedRealtime() + (istante(coda.str("sendAt")) - System.currentTimeMillis()).coerceIn(1000, maxOf(1, Posta.preferenze.optInt("undoSendSeconds", 10)) * 1000L)) { s -> s.fai({ Api.ogg(s, "POST", "/api/outbox/" + Api.q(coda.getString("id")) + "/cancel") }) { x -> novita(); x.optJSONObject("draft")?.let { s.startActivity(Intent(s, Scrivi::class.java).putExtra("bozza", it.toString())) } ?: s.avviso(s.tr("Invio annullato")) } }
                else dillo(Peso.unisci(r.str("warning")?.let { tr("Inviato. {0}", it) } ?: tr("Inviato"), file))
                novita()
            }
        }
        // Asked every time, if so chosen in the settings: without an answer nothing leaves.
        val domanda = { if (chiedePixel()) { nascondiTastiera(); domandaPixel(tr("No, invia e basta"), R.drawable.i_invia) { via(it > 0, it == 2) } } else via(pixel > 0, pixel == 2) }
        if (oggetto.text.isBlank()) chiedi(tr("Senza oggetto?"), tr("Il messaggio non ha un oggetto."), tr("Invia lo stesso"), fai = domanda) else domanda()
    }
    /** An older server doesn't have the choice: it's asked, as before. */
    private fun chiedePixel() = Posta.preferenze.optBoolean("askTracking", true)
    private fun domandaPixel(no: String, icona: Int, poi: (Int) -> Unit) = scegli(tr("Vuoi sapere se viene aperto?"), listOf(
        Voce(no, icona, nota = tr("Nessun tracciamento.")) { poi(0) },
        Voce(tr("Sì, nascosto"), R.drawable.i_occhio_no, nota = tr("Chi riceve non viene avvisato, ma può scoprirlo.")) { poi(1) },
        Voce(tr("Sì, con un avviso"), R.drawable.i_occhio, nota = tr("Una riga in fondo al messaggio lo dice a chi riceve.")) { poi(2) }),
        tr("Chi blocca le immagini non risulta. Nell'Unione Europea di regola serve il consenso di chi riceve."))
    private fun segnaPixel() {
        occhio.setImageResource(if (pixel == 0) R.drawable.i_occhio_no else R.drawable.i_occhio)
        occhio.imageTintList = android.content.res.ColorStateList.valueOf(if (pixel == 0) v.col.testo2 else v.col.accento)
        occhio.contentDescription = tr(when (pixel) { 0 -> "Pixel di lettura: spento"; 1 -> "Pixel di lettura: acceso, nascosto"; else -> "Pixel di lettura: acceso, con avviso" })
    }
    /** Mette il messaggio nelle Bozze; gli allegati da lì in poi stanno nella bozza. */
    private fun salvaBozza(esci: Boolean) {
        if (!pronto || inviando) return
        inviando = true; accendi(false); salva.text = tr("Salvo…"); val c = carico(false); val fatta = impronta()
        fun fine() { inviando = false; accendi(true); salva.text = tr("Salva bozza") }
        fai({ val r = modulo("/api/drafts", c).optJSONObject("draft"); r to if (r != null && !esci && (nuovi.isNotEmpty() || vecchi.isNotEmpty())) Api.ogg(this, "GET", "/api/message?" + Rif(r).chiesta + "&remote=0", tempo = 75_000) else null }, { e -> fine(); sbaglio(e) }) { (r, d) ->
            fine(); scartaSalvataggio(); novita(); orfani.clear()
            if (esci) { pronto = false; aScrivere = false; finish(); dillo(tr("Bozza salvata")); return@fai }
            // Il salvataggio automatico di prima è stato buttato: il prossimo è nuovo.
            salvataggio = UUID.randomUUID().toString()
            val uguale = impronta() == fatta
            if (r != null) bozza = r
            if (d != null) { inoltrato = r; vecchi.clear(); vecchi += d.optJSONArray("attachments").oggetti().filter { !it.optBoolean("inline") }; nuovi.clear(); disegnaAllegati() }
            if (uguale) prima = impronta()
            avviso(tr("Bozza salvata"))
        }
    }
    private fun impronta() = listOf(a, cc, ccn, oggetto, testo).joinToString("\u0000") { if (it === testo) testo.html() else it.text.toString() } + vecchi.size + "," + nuovi.size + "\u0000" + citazione.isChecked + citato
    private fun scartaSalvataggio() { val c = applicationContext; val id = salvataggio; FILI.execute { try { Api.testo(c, "DELETE", "/api/autosaves/" + Api.q(id)) } catch (e: Exception) { } } }
    // Nobody will get these links: the files must not stay there for nothing.
    private fun esci() { orfani.forEach { Grandi.togli(applicationContext, it) }; scartaSalvataggio(); pronto = false; aScrivere = false; finish() }
    private fun toccato() = pronto && (impronta() != prima || intent.getStringExtra("ripresa") != null)
    private fun butta() { if (inviando) return; if (!toccato()) indietro() else chiedi(tr("Butta via"), tr("Buttare questo messaggio?"), tr("Butta via"), true, ::esci) }
    override fun indietro() {
        if (aperto != null) { chiudiOriginale(); return }
        if (inviando) return
        if (!toccato()) { if (pronto) esci() else { aScrivere = false; finish() }; return }
        scegli(tr("Salvare la bozza?"), listOf(Voce(tr("Salva bozza"), R.drawable.i_bozze) { salvaBozza(true) }, Voce(tr("Continua a scrivere"), R.drawable.i_scrivi) {}, Voce(tr("Butta via"), R.drawable.i_elimina, rosso = true, fai = ::esci)))
    }
    /** Se Android chiude l'app mentre è dietro, ciò che si stava scrivendo è già sul server. */
    override fun onStop() {
        super.onStop()
        if (!pronto || inviando || impronta() == prima) return
        val c = applicationContext; val id = salvataggio
        val s = comune().put("forwardFrom", inoltrato ?: JSONObject.NULL).put("forwardAttachments", JSONArray(vecchi)).put("files", JSONArray(nuovi.map { it.nome }))
        FILI.execute { try { Api.testo(c, "PUT", "/api/autosaves/" + Api.q(id), s) } catch (e: Exception) { android.util.Log.i("Posta", "salvataggio: $e") } }
    }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); if (pronto && impronta() != prima) b.putString("salvataggio", salvataggio) }
    override fun onDestroy() { if (isFinishing) aScrivere = false; super.onDestroy() }
}
