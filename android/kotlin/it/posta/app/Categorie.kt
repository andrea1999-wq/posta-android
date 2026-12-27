package it.posta.app

// From the work of vinciraia99 (AGPL-3.0).
import android.text.InputType
import android.view.*
import android.widget.*
import org.json.*

/** A category the received mail is divided into, as in web/src/components/Topics.tsx. The server chooses, here they are shown and changed. */
internal data class Argomento(val id: String, val nome: String, /** Not added by hand. */ val serie: Boolean, val tutte: Int, val nuove: Int, /** Kept, but out of the menu. */ val nascosta: Boolean = false) {
    var regole: List<JSONObject> = emptyList()
    constructor(j: JSONObject) : this(j.getString("id"), j.optString("name"), j.optBoolean("builtin"), j.optInt("total"), j.optInt("unread"), j.optBoolean("hidden")) { regole = j.optJSONArray("rules").oggetti() }
    val icona get() = ICONE[id] ?: R.drawable.i_gruppo
    companion object {
        val ICONE = mapOf("work" to R.drawable.i_lavoro, "orders" to R.drawable.i_pacco, "market" to R.drawable.i_negozio, "bank" to R.drawable.i_banca, "bills" to R.drawable.i_ricevuta, "payslip" to R.drawable.i_euro, "security" to R.drawable.i_scudo,
            "social" to R.drawable.i_persone, "promo" to R.drawable.i_megafono, "travel" to R.drawable.i_aereo, "events" to R.drawable.i_calendario_ora, "paperwork" to R.drawable.i_testo, "tech" to R.drawable.i_computer, "games" to R.drawable.i_gioco)
        /** In the menu: those with some mail, and those added by hand even when empty; never those hidden. */
        fun visibili(l: List<Argomento>) = l.filter { !it.nascosta && (it.tutte > 0 || !it.serie) }
        /** Everything the server has, even if empty; nothing if they are off. */
        fun tutte(j: JSONObject) = if (j.optBoolean("on")) j.optJSONArray("topics").oggetti().map(::Argomento) else emptyList()
        /** While the server reads everything again it may not know the numbers yet: the last ones stay, or the menu would come and go. */
        fun rinnova(prima: List<Argomento>, ora: List<Argomento>, prepara: Boolean) = if (!prepara || ora.any { it.tutte > 0 }) ora else ora.map { a ->
            prima.find { it.id == a.id }?.let { p -> a.copy(tutte = p.tutte, nuove = p.nuove).also { it.regole = a.regole } } ?: a }
        /** Corrects a message: first where it goes, then whether the sender's others go there too. */
        fun scegli(s: Schermata, r: Riga) {
            val m = r.membri.lastOrNull() ?: r.testa; val chi = m.da.firstOrNull()
            fun manda(id: String?, tutti: Boolean) = s.fai({ Api.ogg(s, "POST", "/api/topics/said", JSONObject().put("messages", JSONArray(r.membri.map { it.rif.json() })).put("topic", id ?: JSONObject.NULL).put("sender", tutti), 60_000) }) { j ->
                Posta.argomenti = tutte(j); Azioni.cambiato(); s.avviso(Posta.argomenti.find { it.id == id }?.let { s.tr("Spostata nella categoria “{0}”.", it.nome) } ?: s.tr("Tolta dalle categorie.")) }
            fun poi(id: String?) = if (chi == null) manda(id, false) else s.scegli(s.tr("Per quali mail?"), listOf(Schermata.Voce(s.tr("Tutte quelle di {0}", chi.vista), R.drawable.i_utente) { manda(id, true) }, Schermata.Voce(s.tr("Solo questa"), R.drawable.i_letto) { manda(id, false) }))
            s.scegli(s.tr("Categoria"), Posta.argomenti.map { a -> Schermata.Voce(a.nome, a.icona, a.id == m.argomento) { poi(a.id) } } + Schermata.Voce(s.tr("Nessuna categoria"), R.drawable.i_chiudi, m.argomento == null) { poi(null) })
        }
    }
}

/** In the settings: categories on or off, added, renamed, with their rules, deleted. */
internal class Categorie(private val s: Schermata, dove: LinearLayout) {
    private val v = s.v; private val c = v.scheda().apply { visibility = View.GONE }
    private var j: JSONObject? = null; private var occupato = false; private var errore: String? = null
    /** The one being changed; empty: a new one. */
    private var aperta: String? = null
    private var nome = ""; private var regole = ArrayList<JSONObject>(); private var parola = Contrassegni.Parola()
    private val nomi = linkedMapOf("any" to s.tr("Oggetto o testo"), "subject" to s.tr("Oggetto"), "text" to s.tr("Testo"), "from" to s.tr("Mittente"))
    init {
        dove.addView(c)
        // An older server has none, and one that doesn't keep the mail on disk can't: the card stays hidden.
        s.fai({ Api.ogg(s, "GET", "/api/topics", tempo = 60_000) }, {}) { arriva(it) }
    }
    private fun arriva(x: JSONObject) { j = x; Posta.argomenti = Argomento.rinnova(Posta.argomenti, Argomento.tutte(x), x.optBoolean("preparing")); Posta.prepara = x.optBoolean("preparing"); c.visibility = if (x.optBoolean("available")) View.VISIBLE else View.GONE; disegna() }
    private fun fai(metodo: String, via: String, corpo: JSONObject? = null) {
        if (occupato) return
        occupato = true; errore = null; s.nascondiTastiera(); disegna()
        s.fai({ Api.ogg(s, metodo, "/api/topics$via", corpo, 95_000) }, { occupato = false; errore = Api.spiega(s, it); disegna() }) { occupato = false; aperta = null; arriva(it); Azioni.cambiato() }
    }
    private fun apri(a: Argomento?) { aperta = a?.id ?: ""; nome = a?.nome ?: ""; regole = ArrayList(a?.regole.orEmpty()); parola = Contrassegni.Parola(); disegna() }
    private fun disegna() {
        val x = j ?: return; val accese = x.optBoolean("on")
        c.removeAllViews()
        c.addView(v.scelta(s.tr("Dividi le mail in categorie"), accese) { fai("PUT", "/settings", JSONObject().put("on", it)) })
        c.addView(v.spiega(s.tr("Lavoro, acquisti, banca, bollette… Le mail restano dove sono: le categorie sono un altro modo di vederle, nel menu. Il server impara dalle tue mail e dalle tue correzioni, e niente esce da lì.")))
        if (accese) {
            if (x.optBoolean("preparing")) c.addView(v.spiega(s.tr("Sto leggendo le mail per dividerle: fra poco compaiono anche i numeri.")))
            val tutte = Argomento.tutte(x)
            if (tutte.isNotEmpty()) c.addView(v.lista(tutte.map { a -> if (aperta == a.id) modulo() else v.fila(v.figura(a.icona, v.col.testo2, 19), v.testo(a.nome, 15.5, colore = if (a.nascosta) v.col.tenue else v.col.testo).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } },
                v.testo(if (a.tutte > 0) a.tutte.toString() else "", 13.5, colore = v.col.tenue), v.icona(if (a.nascosta) R.drawable.i_occhio_no else R.drawable.i_occhio, s.tr(if (a.nascosta) "Mostra nel menu" else "Nascondi dal menu") + ": " + a.nome, dentro = 17) { fai("PUT", "/" + Api.q(a.id) + "/menu", JSONObject().put("on", a.nascosta)) }, v.icona(R.drawable.i_scrivi, s.tr("Modifica") + ": " + a.nome, dentro = 17) { apri(a) }, v.icona(R.drawable.i_elimina, s.tr("Elimina") + ": " + a.nome, dentro = 17) {
                    s.chiedi(s.tr("Eliminare la categoria “{0}”?", a.nome), s.tr("Le mail non si toccano: restano nelle loro cartelle."), s.tr("Elimina"), true) { fai("DELETE", "/" + Api.q(a.id)) } }) }).apply { layoutParams = posto(sopra = v.dp(10), sotto = v.dp(10)) })
            if (aperta == "") c.addView(modulo()) else c.addView(v.bottone(s.tr("Aggiungi una categoria"), false, R.drawable.i_piu, alto = 42) { apri(null) })
            if (x.optInt("removed") > 0) c.addView(v.bottone(s.tr("Rimetti quelle di serie"), false, nudo = true, alto = 42) { fai("POST", "/defaults") })
            val proposte = x.optJSONArray("suggestions").oggetti()
            if (proposte.isNotEmpty()) c.addView(v.spiega(s.tr("Scrivono spesso e non sono in nessuna categoria:")))
            for (p in proposte) c.addView(v.bottone(p.optString("name") + " · " + p.optString("words"), false, R.drawable.i_piu, nudo = true, alto = 42) { fai("POST", "", scritta(p.optString("name"), listOf(regola("from", p.optString("words"))))) })
        }
        errore?.let { c.addView(v.testo(it, 14, colore = v.col.pericolo).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; layoutParams = posto(sopra = v.dp(8)) }) }
    }
    /** Name and rules of a category, new or already there. */
    private fun modulo(): View {
        val m = v.colonna(0); lateinit var salva: TextView
        fun pronta() { val p = parola.testo.trim(); val si = !occupato && nome.isNotBlank() && p.length != 1; salva.isEnabled = si; salva.alpha = if (si) 1f else .45f }
        fun campo(aiuto: String, ora: String, cambia: (String) -> Unit) = v.campo(aiuto, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply { setText(ora); isSingleLine = true; contentDescription = aiuto
            addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}; override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}; override fun afterTextChanged(t: android.text.Editable) { cambia(t.toString()); pronta() } }) }
        m.addView(campo(s.tr("Nome della categoria"), nome) { nome = it }.apply { filters = arrayOf(android.text.InputFilter.LengthFilter(40)) })
        for (r in regole.toList()) m.addView(v.fila(v.testo(Contrassegni.descrivi(r, nomi, s.tr(" e "), s.tr(" oppure ")), 15).apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_chiudi, s.tr("Togli questa regola"), dentro = 17) { regole.remove(r); disegna() }))
        m.addView(v.spiega(s.tr("Regola precisa, se vuoi: le mail con queste parole vanno sempre qui.")))
        m.addView(v.tendina(nomi.getValue(parola.posto), s.tr("Dove cercare")) { t -> s.scegli(s.tr("Dove cercare"), nomi.map { (k, n) -> Schermata.Voce(n, scelta = k == parola.posto) { parola.posto = k; t.text = n } }) }.apply { layoutParams = posto(sopra = v.dp(8), sotto = v.dp(6)) })
        m.addView(campo(s.tr("Parola o frase"), parola.testo) { parola.testo = it })
        m.addView(v.bottone(s.tr("Un’altra regola"), false, R.drawable.i_piu, nudo = true, alto = 42) { if (parola.testo.trim().length >= 2) { regole.add(regola(parola.posto, parola.testo)); parola = Contrassegni.Parola(); disegna() } })
        salva = v.bottone(if (occupato) s.tr("Un momento…") else s.tr("Salva"), alto = 42) {
            // What is still being typed counts too.
            val tutti = regole + if (parola.testo.trim().length >= 2) listOf(regola(parola.posto, parola.testo)) else emptyList()
            val id = aperta.orEmpty(); fai(if (id.isEmpty()) "POST" else "PUT", if (id.isEmpty()) "" else "/" + Api.q(id), scritta(nome, tutti))
        }
        m.addView(v.fila(v.bottone(s.tr("Annulla"), false, nudo = true, alto = 42) { aperta = null; s.nascondiTastiera(); disegna() }.apply { layoutParams = posto(0, peso = 1f) }, salva.apply { layoutParams = posto(0, peso = 1f) }))
        pronta(); return m
    }
    companion object {
        fun regola(dove: String, parole: String): JSONObject = JSONObject().put("all", true).put("conditions", JSONArray().put(JSONObject().put("in", dove).put("words", parole.trim())))
        fun scritta(nome: String, regole: List<JSONObject>): JSONObject = JSONObject().put("name", nome.trim()).put("rules", JSONArray(regole))
    }
}
