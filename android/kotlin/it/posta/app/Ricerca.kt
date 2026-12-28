package it.posta.app

import android.annotation.SuppressLint
import android.transition.*
import android.view.*
import android.widget.*
import org.json.JSONObject

/** The search page: the field on top, the filters, then the latest searches (the same on every device) and, while typing, the contacts below them. */
@SuppressLint("ViewConstructor")
internal class Ricerca(private val s: Schermata, private val cerca: (String) -> Unit) {
    private val v = s.v; private val lingua = Testi.lingua(s)
    private var contatti: List<Persona> = emptyList(); private var giro = 0
    var aperta = false; private set
    val campo = v.cerca(s.tr("Cerca"), v.col.velo)
    private val filtri = v.fila().apply { setPadding(v.dp(14), 0, v.dp(14), 0) }
    private val corpo = v.colonna(0).apply { setPadding(v.dp(8), v.dp(4), v.dp(8), v.dp(20)) }
    private val righe = HashMap<String, View>()
    private val scorre = ScrollView(s).apply { isVerticalScrollBarEnabled = false; addView(corpo) }
    val vista: LinearLayout = v.colonna(0,
        v.fila(v.icona(R.drawable.i_indietro, s.tr("Indietro"), v.col.testo, misura = 46, dentro = 22) { chiudi() }, campo.apply { layoutParams = posto(0, peso = 1f) }).apply { setPadding(v.dp(6), v.dp(9), v.dp(14), v.dp(9)) },
        HorizontalScrollView(s).apply { isHorizontalScrollBarEnabled = false; addView(filtri) },
        scorre.apply { layoutParams = posto(PIENO, 0, 1f) }).apply { setBackgroundColor(v.col.superficie); isClickable = true; visibility = View.GONE }
    private val chiedi = Runnable { suggerisci() }

    init {
        campo.setOnEditorActionListener { _, _, _ -> vai(campo.text.toString()); true }
        campo.addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { if (!aperta) return; Schermata.FILO.removeCallbacks(chiedi); if (testo().isBlank()) { giro++; contatti = emptyList() } else Schermata.FILO.postDelayed(chiedi, 140); disegna() } })
    }
    private fun testo() = campo.text.toString()
    fun apri(q: String) {
        aperta = true; contatti = emptyList(); scrivi(q); disegna(false)
        vista.animate().cancel(); vista.alpha = 0f; vista.visibility = View.VISIBLE; vista.animate().alpha(1f).setDuration(220).withEndAction(null)
        campo.requestFocus(); s.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(campo, 0)
        // Other devices may have searched since. An older server doesn't keep them: those of this phone stay.
        s.fai({ org.json.JSONArray(Api.testo(s, "GET", "/api/searches")).stringhe() }, {}) { Posta.ricerche = it; if (aperta) disegna() }
    }
    fun chiudi() {
        if (!aperta) return
        aperta = false; giro++; s.nascondiTastiera(); campo.clearFocus()
        vista.animate().cancel(); vista.animate().alpha(0f).setDuration(160).withEndAction { vista.visibility = View.GONE }
    }
    private fun vai(q: String) {
        val t = q.trim(); chiudi()
        if (t.isNotEmpty()) { Posta.ricerche = Filtro.aggiungi(Posta.ricerche, t); s.fai({ org.json.JSONArray(Api.testo(s, "POST", "/api/searches", JSONObject().put("q", t))).stringhe() }, {}) { Posta.ricerche = it } }
        cerca(t)
    }
    /** Without one, all of them. */
    private fun togli(q: String?) {
        Posta.ricerche = if (q == null) emptyList() else Posta.ricerche - q; disegna()
        s.fai({ org.json.JSONArray(Api.testo(s, "POST", "/api/searches/remove", JSONObject().apply { if (q != null) put("q", q) })).stringhe() }) { Posta.ricerche = it; if (aperta) disegna() }
    }
    private fun scrivi(q: String) { campo.setText(q); campo.setSelection(campo.text.length) }
    /** Those one can choose from: none when looking at a single one. */
    private fun caselle() = if (Posta.dove.casella == null && Posta.caselle.size > 1) Posta.caselle else emptyList()
    private fun suggerisci() {
        if (Filtro.scegliendo(testo()) != null) { giro++; contatti = emptyList(); disegna(); return }
        val (t, persona) = Filtro.scrivendo(testo()); val g = ++giro
        if (t.isEmpty() || !persona && ':' in t) { contatti = emptyList(); disegna(); return }
        s.fai({ Api.lista(s, "/api/recipients?q=" + Api.q(t)).map(::Persona) }, {}) { if (g == giro && aperta) { contatti = it.take(6); disegna() } }
    }

    private fun tasto(nome: String, acceso: Boolean, fai: () -> Unit) = v.testo(nome, 14, colore = if (acceso) v.col.accento else v.col.testo2, righe = 1).apply {
        gravity = Gravity.CENTER; minHeight = v.dp(36); maxWidth = v.dp(240); setPadding(v.dp(14), 0, v.dp(14), 0); background = v.tocco(v.tondo(if (acceso) v.col.attivo else v.col.velo, 99), 99); isSelected = acceso
        accessibilityDelegate = Vista.PULSANTE; setOnClickListener { fai() }; layoutParams = posto(GIUSTO).apply { marginEnd = v.dp(7) }
    }
    private fun disegnaFiltri() {
        filtri.removeAllViews(); val q = testo()
        for ((f, nome) in (if (caselle().isEmpty()) emptyList() else listOf(Filtro.CASELLA to s.tr("Casella"))) + listOf(Filtro.DA to s.tr("Da"), Filtro.A to s.tr("A"), Filtro.OGGETTO to s.tr("Oggetto"), Filtro.ALLEGATI to s.tr("Con allegati"), Filtro.NON_LETTI to s.tr("Da leggere"), Filtro.STELLA to s.tr("Contrassegnate"), Filtro.DOPO to s.tr("Dal"), Filtro.PRIMA to s.tr("Prima del"))) {
            val x = f.valore(q)?.let { x -> if (f == Filtro.CASELLA) caselle().find { it.email.equals(x, true) }?.nome?.ifBlank { null } ?: x else x }; val conValore = f !in listOf(Filtro.ALLEGATI, Filtro.NON_LETTI, Filtro.STELLA)
            filtri.addView(tasto(if (x != null && conValore) "$nome: $x" else nome, x != null) {
                if (x != null) scrivi(f.senza(testo()))
                else if (f == Filtro.DOPO || f == Filtro.PRIMA) s.scegliGiorno(java.time.LocalDate.now()) { scrivi(f.con(testo(), lingua, it.toString())) }
                else scrivi(f.con(testo(), lingua))
            })
        }
    }
    /** The rows still there stay the same views, so they slide while the others fade in and out. */
    private fun disegna(dolce: Boolean = true) {
        disegnaFiltri()
        val q = testo(); val (t, persona) = Filtro.scrivendo(q)
        val scegliendo = if (caselle().isEmpty()) null else Filtro.scegliendo(q)
        val vecchie = if (persona || scegliendo != null) emptyList() else Filtro.recenti(Posta.ricerche, q, 5); val chi = if (t.isEmpty() || scegliendo != null) emptyList() else contatti
        val l = ArrayList<Pair<String, () -> View>>()
        val sue = if (scegliendo == null) emptyList() else caselle().filter { Filtro.contiene(scegliendo, it.nome, it.email) }
        if (sue.isNotEmpty()) l += "t:caselle" to { titolo(s.tr("Caselle"), null) }
        for (x in sue) l += "k:${x.id}" to { voce(Loghi.mono(x), true, x.nome.ifBlank { x.email }, x.email.takeIf { it != x.nome && x.nome.isNotBlank() }, { scrivi(Filtro.conCasella(testo(), x.email)) }, null) }
        if (vecchie.isNotEmpty()) {
            l += "t:recenti:${q.isBlank()}" to { titolo(s.tr("Ricerche recenti"), if (q.isBlank()) v.bottone(s.tr("Cancella tutto"), false, nudo = true, alto = 36) { togli(null) }.apply { textSize = 13.5f } else null) }
            for (x in vecchie) l += "r:$x" to { voce(R.drawable.i_orologio, false, x, null, { vai(x) }) { togli(x) } }
        }
        if (chi.isNotEmpty()) {
            l += "t:contatti" to { titolo(s.tr("Contatti"), null) }
            for (x in chi) l += "c:${x.indirizzo}" to { voce(R.drawable.i_utente, true, x.vista, x.indirizzo.takeIf { x.nome.isNotBlank() }, { vai(Filtro.conPersona(testo(), x.indirizzo)) }, null) }
        }
        if (l.isEmpty() && q.isBlank()) l += "vuoto" to { v.testo(s.tr("Le tue ricerche compariranno qui, su tutti i dispositivi. Puoi anche scrivere i filtri, per esempio {0}", Filtro.OGGETTO.con(Filtro.DA.con("", lingua, "anna@example.com"), lingua, "Verona")), 14, colore = v.col.tenue).apply { setPadding(v.dp(14), v.dp(16), v.dp(14), v.dp(16)) } }
        val nuove = l.map { (k, fai) -> k to (righe[k] ?: fai()) }
        if (nuove.map { it.second } == (0 until corpo.childCount).map(corpo::getChildAt)) return
        if (dolce) TransitionManager.beginDelayedTransition(corpo, TransitionSet().apply { ordering = TransitionSet.ORDERING_TOGETHER; addTransition(Fade(Fade.OUT)); addTransition(ChangeBounds()); addTransition(Fade(Fade.IN)); duration = 200; interpolator = android.view.animation.PathInterpolator(.3f, 0f, .15f, 1f) })
        corpo.removeAllViews(); righe.clear()
        for ((k, x) in nuove) { righe[k] = x; corpo.addView(x) }
    }
    private fun titolo(t: String, azione: View?) = v.fila(v.testo(t, 13, true, v.col.tenue).apply { layoutParams = posto(0, peso = 1f) }).apply { minimumHeight = v.dp(40); setPadding(v.dp(10), 0, 0, 0); if (azione != null) addView(azione); layoutParams = posto() }
    private fun voce(icona: Int, contatto: Boolean, t: String, sotto: String?, fai: () -> Unit, via: (() -> Unit)?) = v.fila(
        FrameLayout(s).apply { background = v.tondo(if (contatto) v.col.attivo else v.col.velo, 99); addView(v.figura(icona, if (contatto) v.col.accento else v.col.tenue, 18), FrameLayout.LayoutParams(v.dp(18), v.dp(18), Gravity.CENTER)); layoutParams = posto(v.dp(36), v.dp(36)) },
        v.colonna(0, v.testo(t, 16, righe = 1)).apply { if (sotto != null) addView(v.testo(sotto, 13, colore = v.col.tenue, righe = 1)); layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(13) } }).apply {
        minimumHeight = v.dp(54); setPadding(v.dp(8), v.dp(5), v.dp(4), v.dp(5)); background = v.tocco(null, 14); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { fai() }; layoutParams = posto()
        if (via != null) addView(v.icona(R.drawable.i_chiudi, s.tr("Togli dalle ricerche recenti"), v.col.tenue, dentro = 16) { via() })
    }
}
