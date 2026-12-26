package it.posta.app

import android.text.*
import android.view.*
import android.widget.*
import org.json.*

/** Words that star a message by themselves when it arrives, as in web/src/components/StarRules.tsx. */
internal class Contrassegni(private val s: Schermata, private val dove: LinearLayout) {
    class Parola(var posto: String = "any", var testo: String = "")
    private val v = s.v; private val c = v.scheda().apply { visibility = View.GONE }
    private var regole: List<JSONObject> = emptyList(); private var righe = arrayListOf(Parola()); private var tutte = true; private var gia = false
    private var occupato = false; private var esito: Pair<String, Boolean>? = null
    private val nomi = linkedMapOf("any" to s.tr("Oggetto o testo"), "subject" to s.tr("Oggetto"), "text" to s.tr("Testo"), "from" to s.tr("Mittente"))
    init {
        dove.addView(c)
        // An older server has no rules: the card stays hidden.
        s.fai({ Api.lista(s, "/api/star-rules") }, { e -> if ((e as? Api.Errore)?.stato != 404) { c.visibility = View.VISIBLE; esito = Api.spiega(s, e) to true; disegna() } }) { regole = it; c.visibility = View.VISIBLE; disegna() }
    }
    private fun fai(lavoro: () -> JSONObject?, fatto: (JSONObject?) -> Unit) { if (occupato) return; occupato = true; esito = null; s.nascondiTastiera(); disegna(); s.fai(lavoro, { occupato = false; esito = Api.spiega(s, it) to true; disegna() }) { occupato = false; fatto(it); disegna() } }
    private fun disegna() {
        c.removeAllViews(); c.addView(v.etichetta(s.tr("Contrassegna da sola le mail con queste parole")))
        if (regole.isNotEmpty()) c.addView(v.lista(regole.map { r -> v.fila(v.testo(descrivi(r, nomi, s.tr(" e "), s.tr(" oppure ")), 15).apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_chiudi, s.tr("Togli questa regola"), dentro = 17) {
            fai({ JSONObject().put("rules", JSONArray(Api.testo(s, "DELETE", "/api/star-rules/" + Api.q(r.getString("id"))))) }) { regole = it!!.getJSONArray("rules").oggetti() } }) }))
        lateinit var salva: TextView
        fun pronta() { val piene = righe.filter { it.testo.isNotBlank() }; val si = !occupato && piene.isNotEmpty() && piene.all { it.testo.trim().length >= 2 }; salva.isEnabled = si; salva.alpha = if (si) 1f else .45f }
        for (p in righe) {
            val campo = v.campo(if (p.posto == "from") "@example.com" else s.tr("Parola o frase"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { setText(p.testo); isSingleLine = true; contentDescription = s.tr("Parola o frase"); filters = arrayOf(InputFilter.LengthFilter(100)); quandoCambia { p.testo = it; pronta() } }
            val quale = v.tendina(nomi.getValue(p.posto), s.tr("Dove cercare")) { t -> s.scegli(s.tr("Dove cercare"), nomi.map { (k, n) -> Schermata.Voce(n, scelta = k == p.posto) { p.posto = k; t.text = n; campo.hint = if (k == "from") "@example.com" else s.tr("Parola o frase") } }) }
            val f = v.fila(campo.apply { layoutParams = posto(0, peso = 1f) })
            if (righe.size > 1) f.addView(v.icona(R.drawable.i_chiudi, s.tr("Togli questa parola"), dentro = 17) { righe.remove(p); disegna() })
            c.addView(v.colonna(0, quale.apply { layoutParams = posto(sotto = v.dp(6)) }, f).apply { layoutParams = posto(sotto = v.dp(12)) })
        }
        if (righe.size > 1) c.addView(v.segmenti(listOf(s.tr("Ci sono tutte"), s.tr("Ne basta una")), if (tutte) 0 else 1) { tutte = it == 0 }.apply { layoutParams = posto(sotto = v.dp(8)) })
        c.addView(v.scelta(s.tr("Vale anche per le ultime 500 mail di ogni casella"), gia) { gia = it }.apply { textSize = 15f })
        salva = v.bottone(if (occupato) s.tr("Un momento…") else s.tr("Salva la regola"), alto = 42) { salva() }
        c.addView(v.fila(v.bottone(s.tr("Un’altra parola"), false, R.drawable.i_piu, nudo = true, alto = 42) { if (righe.size < 10) { righe.add(Parola()); disegna() } }.apply { layoutParams = posto(GIUSTO); setPadding(0, 0, v.dp(8), 0) }, View(s).apply { layoutParams = posto(0, 1, 1f) }, salva.apply { layoutParams = posto(GIUSTO) }).apply { layoutParams = posto(sopra = v.dp(8)) })
        pronta()
        c.addView(v.spiega(s.tr("Basta l’inizio della parola: “fattur” trova fattura e fatture. Maiuscole e accenti non contano. Se togli la stella a mano, la regola non la rimette.")).apply { layoutParams = posto(sopra = v.dp(10)) })
        esito?.let { (t, rosso) -> c.addView(v.testo(t, 14, colore = if (rosso) v.col.pericolo else v.col.testo2).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; layoutParams = posto(sopra = v.dp(8)) }) }
    }
    private fun salva() {
        val j = JSONObject().put("all", tutte).put("existing", gia).put("conditions", JSONArray(righe.filter { it.testo.isNotBlank() }.map { JSONObject().put("in", it.posto).put("words", it.testo.trim()) }))
        fai({ Api.ogg(s, "POST", "/api/star-rules", j, 95_000) }) { r ->
            regole = r!!.optJSONArray("rules").oggetti(); righe = arrayListOf(Parola()); val n = r.optInt("starred"); val mute = r.optJSONArray("unreachable").stringhe()
            esito = (if (n > 0) s.tr("Regola salvata. Mail contrassegnate adesso: {0}.", n) else s.tr("Regola salvata: vale per le mail che arrivano da ora.")) + (if (mute.isEmpty()) "" else " " + s.tr("Queste caselle non hanno risposto: {0}.", mute.joinToString(", "))) to false
            Azioni.cambiato()
        }
    }
    companion object {
        /** A rule in one line: "Subject: “invoice” and Sender: “@example.com”". */
        fun descrivi(r: JSONObject, nomi: Map<String, String>, e: String, oppure: String) = r.optJSONArray("conditions").oggetti().joinToString(if (r.optBoolean("all")) e else oppure) { "${nomi[it.optString("in")]}: “${it.optString("words")}”" }
    }
}
