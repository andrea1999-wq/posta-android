package it.posta.app

import android.view.*
import org.json.JSONObject

/** The messages sent with the reading pixel, and whether they were opened: as in web/src/components/OpeningsDialog.tsx. */
internal class Tracciate(private val s: Schermata, private val vedi: (casella: String, oggetto: String) -> Unit) {
    private val v = s.v; private val f = Foglio(s, s.tr("Pixel di lettura"), intero = true)
    private var tutte: List<JSONObject>? = null; private var errore: String? = null; private var quali = 0
    init { linguette(); disegna(); f.apri(); s.fai({ Api.ogg(s, "GET", "/api/tracked", tempo = 60_000).optJSONArray("messages").oggetti() }, { errore = Api.spiega(s, it); disegna() }) { tutte = it; linguette(); disegna() } }
    private fun linguette() {
        f.testa.removeAllViews()
        f.testa.addView(v.linguette(listOf(s.tr("Tutte"), s.tr("Aperte"), s.tr("Non aperte")).mapIndexed { i, n -> tutte?.let { "$n ${scelte(it, i).size}" } ?: n }, quali) { quali = it; f.inCima(); disegna() }, posto(sotto = v.dp(12)))
    }
    private fun disegna() {
        f.svuota(); val c = f.corpo; val l = tutte
        c.addView(v.spiega(s.tr("Le mail che hai inviato chiedendo di sapere se vengono aperte. È un’indicazione, non una prova: chi blocca le immagini non risulta, e certi programmi le scaricano da soli.")).apply { layoutParams = posto(lato = v.dp(8), sotto = v.dp(12)) })
        errore?.let { c.addView(v.testo(it, 14.5, colore = v.col.pericolo).apply { layoutParams = posto(lato = v.dp(8)) }); return }
        if (l == null) { c.addView(v.gira()); return }
        val si = scelte(l, quali)
        if (si.isEmpty()) c.addView(v.vuota(R.drawable.i_occhio, if (l.isEmpty()) s.tr("Nessuna mail inviata con il pixel. Quando ne mandi una, Posta ti chiede se vuoi sapere quando viene aperta.") else s.tr("Nessuna mail qui.")))
        for (m in si.take(300)) c.addView(una(m))
    }
    private fun una(m: JSONObject): View {
        val r = m.optJSONObject("reads") ?: JSONObject(); val aperta = r.optInt("opens") > 0; val oggetto = m.str("subject"); val quando = istante(m.str("sentAt")); val a = m.persone("to"); val casella = Posta.caselle.find { it.id == m.optString("accountId") }
        val esito = if (aperta) s.tr("Aperta") else if (quando > System.currentTimeMillis()) s.tr("Deve partire") else if (r.optBoolean("auto")) s.tr("Forse aperta") else s.tr("Non aperta")
        val tinta = if (aperta) v.col.successo else v.col.tenue
        val testi = v.colonna(0, v.testo(oggetto?.ifBlank { s.tr("(senza oggetto)") } ?: s.tr("(non è più negli inviati)"), 16, true, righe = 2),
            v.testo(listOfNotNull(if (a.isEmpty()) null else s.tr("A: {0}", a.joinToString(", ") { it.vista }), Quando.elenco(s, quando), if (Posta.caselle.size > 1) casella?.nome else null).joinToString(" · "), 13, colore = v.col.tenue, righe = 2),
            v.testo(esito, 13.5, true, tinta).apply { layoutParams = posto(sopra = v.dp(4)) })
        if (aperta || r.optBoolean("auto")) testi.addView(v.testo(Lettura.aperture(s, r, a.size > 1), 13, colore = v.col.testo2))
        val occhio = v.figura(if (aperta) R.drawable.i_occhio else R.drawable.i_occhio_no, tinta, 40).apply { background = v.tondo(v.col.superficie2, 99); v.dp(11).let { setPadding(it, it, it, it) } }
        val riga = v.fila(occhio, testi.apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } })
        if (Posta.sa225) riga.addView(v.icona(R.drawable.i_elimina, s.tr("Togli dalla lista"), dentro = 18) { togli(m) })
        return v.scheda(riga.apply { gravity = Gravity.TOP }).apply { if (oggetto != null) { accessibilityDelegate = Vista.PULSANTE; tooltipText = s.tr("Apri negli inviati"); setOnClickListener { f.chiudi(); vedi(m.optString("accountId"), oggetto) } } }
    }
    private fun togli(m: JSONObject) = s.chiedi(s.tr("Non seguire più questa mail?"), s.tr("Non saprai più se viene aperta. La mail resta negli inviati."), s.tr("Togli dalla lista"), rosso = true) {
        s.fai({ Api.testo(s, "POST", "/api/tracked/forget", JSONObject().put("accountId", m.optString("accountId")).put("messageId", m.optString("messageId"))) }) { tutte = tutte?.minus(m); linguette(); disegna() }
    }
    companion object {
        /** 0 all, 1 opened, 2 not opened. */
        fun scelte(l: List<JSONObject>, quali: Int) = if (quali == 0) l else l.filter { ((it.optJSONObject("reads")?.optInt("opens") ?: 0) > 0) == (quali == 1) }
    }
}
