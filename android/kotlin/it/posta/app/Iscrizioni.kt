package it.posta.app

import android.content.Intent
import android.text.format.DateUtils
import android.view.*
import android.widget.*
import org.json.*

/** Tutti i mittenti di newsletter e liste: da qui ci si disiscrive e si butta ciò che hanno mandato. */
internal class Iscrizioni(private val s: Schermata, private val vedi: (casella: String, chi: String) -> Unit) {
    private val v = s.v; private val f = Foglio(s, s.tr("Iscrizioni"), intero = true)
    private var dati: JSONObject? = null; private var errore: String? = null; private var recenti = false; private var occupato: String? = null; private var filtro = ""
    private val cambia = Runnable { disegna() }
    init {
        f.testa.addView(v.cerca(s.tr("Cerca un mittente"), v.col.superficie).apply { quandoCambia { filtro = it.trim().lowercase(); removeCallbacks(cambia); postDelayed(cambia, 150) } }, posto(sotto = v.dp(9)))
        f.testa.addView(v.linguette(listOf(s.tr("Scrivono di più"), s.tr("Più recenti")), 0) { recenti = it == 1; f.inCima(); disegna() }, posto(sotto = v.dp(12)))
        disegna(); f.apri(); leggi()
    }
    private fun leggi(): Unit = s.fai({ Api.ogg(s, "GET", "/api/subscriptions", tempo = 60_000) }, { errore = Api.spiega(s, it); disegna() }) { j ->
        dati = j; errore = null; if (f.aperto) disegna()
        if (j.optJSONArray("mailboxes").oggetti().any { it.optBoolean("scanning") }) Schermata.FILO.postDelayed({ if (f.aperto && !s.isDestroyed) leggi() }, 1000)
    }
    private fun nome(casella: String) = Posta.caselle.find { it.id == casella }?.nome ?: s.tr("Casella")
    private fun num(n: Int) = java.text.NumberFormat.getIntegerInstance(Quando.lingua(s)).format(n)

    private fun disegna() {
        f.svuota(); val c = f.corpo; val caselle = dati?.optJSONArray("mailboxes").oggetti()
        c.addView(v.spiega(s.tr("Newsletter e liste nella posta in arrivo di chi ti ha scritto negli ultimi 3 mesi. Il cestino prende solo quelle: ordini, ricevute e altre mail dello stesso mittente restano, se non sono state mandate come lista.")).apply { layoutParams = posto(lato = v.dp(8), sotto = v.dp(12)) })
        val lette = caselle.filter { it.optBoolean("scanning") && !it.optBoolean("complete") }; val totale = lette.sumOf { it.optInt("total") }
        val leggo = lette.isNotEmpty() || dati == null && errore == null
        if (leggo) c.addView(v.fila(v.aspetta().apply { layoutParams = posto(v.dp(20), v.dp(20)) }, v.testo(if (totale > 0) s.tr("Leggo la posta in arrivo: {0} di {1}…", num(lette.sumOf { it.optInt("scanned") }), num(totale)) else s.tr("Leggo la posta in arrivo…"), 14, colore = v.col.testo2).apply { setPadding(v.dp(11), 0, 0, 0) }).apply { layoutParams = posto(lato = v.dp(8), sotto = v.dp(12)) })
        fun riga(t: String, rosso: Boolean) = c.addView(v.testo(t, 14, colore = if (rosso) v.col.pericolo else v.col.tenue).apply { layoutParams = posto(lato = v.dp(8), sotto = v.dp(10)) })
        errore?.let { riga(it, true) }
        for (m in caselle) { val e = m.str("error"); if (e != null) riga(nome(m.optString("accountId")) + ": " + e, true) else if (m.optBoolean("limited")) riga(s.tr("{0}: guardati solo i {1} messaggi più recenti.", nome(m.optString("accountId")), num(m.optInt("total"))), false) }
        var l = dati?.optJSONArray("senders").oggetti().filter { filtro.isEmpty() || it.optString("address").contains(filtro) || it.optString("name").lowercase().contains(filtro) }
        if (recenti) l = l.sortedByDescending { istante(it.str("last")) }
        if (l.isEmpty() && !leggo && errore == null) c.addView(v.vuota(R.drawable.i_iscrizioni, if (filtro.isNotEmpty()) s.tr("Nessun mittente con questo nome.") else s.tr("Nessuna newsletter in arrivo.")))
        for (x in l.take(MASSIMO)) c.addView(uno(x, caselle.find { it.optString("accountId") == x.optString("accountId") }?.optBoolean("complete") == true))
    }
    private fun uno(x: JSONObject, intera: Boolean): View {
        val casella = x.optString("accountId"); val indirizzo = x.optString("address"); val chi = Persona(x); val k = "$casella $indirizzo"; val n = x.optInt("count"); val u = x.optJSONObject("unsubscribe"); val chiesto = x.str("unsubscribedAt")
        // Chi manda ha qualche giorno per smettere; se scrive ancora dopo, si può richiedere.
        val ancora = chiesto != null && istante(x.str("last")) - istante(chiesto) > 3 * DateUtils.DAY_IN_MILLIS
        val testi = v.colonna(0, v.testo(chi.vista, 16, true, righe = 1))
        if (chi.nome.isNotBlank()) testi.addView(v.testo(indirizzo, 13, colore = v.col.tenue, righe = 1))
        val ultima = Quando.elenco(s, istante(x.str("last")))
        testi.addView(v.testo((if (n == 1) s.tr("Una mail · {0}", ultima) else s.tr("{0} mail · ultima {1}", num(n), ultima)) + if (Posta.caselle.size > 1) " · " + nome(casella) else "", 13, colore = v.col.tenue, righe = 1))
        if (ancora) testi.addView(v.testo(s.tr("Scrive ancora, dopo la richiesta del {0}", Quando.elenco(s, istante(chiesto))), 13, colore = v.col.pericolo))
        val libero = occupato == null
        val azione: View = when {
            chiesto != null && !ancora -> v.fila(v.figura(R.drawable.i_fatto, v.col.successo, 17), v.testo(s.tr("Disiscritto"), 14.5, true, v.col.successo).apply { setPadding(v.dp(7), 0, 0, 0) })
            u == null -> v.testo(s.tr("Non lo permette"), 14, colore = v.col.tenue)
            u.optString("kind") == "pagina" -> v.bottone(s.tr("Sul sito"), false, alto = 40) { s.apriNelBrowser(u.optString("url")) }
            else -> v.bottone(s.tr("Disiscriviti"), false, alto = 40) { if (u.optString("kind") == "mail") s.startActivity(Intent(s, Scrivi::class.java).putExtra("mailto", u.optString("mailto")).putExtra("casella", casella)) else disiscrivi(x, u, chi, k) }.apply { isEnabled = libero }
        }
        return v.scheda(v.fila(Avatar(v).apply { metti(chi) }, testi.apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } }).apply { accessibilityDelegate = Vista.PULSANTE; setOnClickListener { f.chiudi(); vedi(casella, indirizzo) } },
            v.fila(azione.apply { layoutParams = posto(GIUSTO) }, View(s).apply { layoutParams = posto(0, 1, 1f) }, if (occupato == k) v.aspetta().apply { layoutParams = posto(v.dp(24), v.dp(24)) } else v.icona(R.drawable.i_gruppo, s.tr("Non è una newsletter"), dentro = 19) { nonLista(chi, k) }.apply { isEnabled = libero; alpha = if (libero) 1f else .4f }, v.icona(R.drawable.i_elimina, s.tr("Tutte le sue mail nel cestino"), dentro = 19) { cestina(x, chi, k) }.apply { isEnabled = libero && intera; alpha = if (isEnabled) 1f else .4f }).apply { minimumHeight = v.dp(42); layoutParams = posto(sopra = v.dp(8)) })
    }
    private fun <T> fai(k: String, lavoro: () -> T, fatto: (T) -> Unit) { occupato = k; disegna(); s.fai(lavoro, { occupato = null; s.sbaglio(it); leggi() }) { occupato = null; fatto(it); leggi() } }
    private fun nonLista(chi: Persona, k: String) = s.chiedi(s.tr("Non è una newsletter"), chi.vista + "\n" + s.tr("Vale per tutte le mail di questo mittente"), s.tr("Non è una newsletter")) {
        fai(k, { Api.testo(s, "POST", "/api/categories", JSONObject().put("address", chi.indirizzo).put("category", "notification")) }) { Schermata.novita(); s.avviso(s.tr("Fatto: vale anche per i prossimi messaggi.")) }
    }
    private fun disiscrivi(x: JSONObject, u: JSONObject, chi: Persona, k: String) {
        val m = x.optJSONObject("message") ?: return
        s.chiedi(s.tr("Disiscriviti"), s.tr("Chiedere a {0} di non mandarti più i messaggi di {1}? Chi li manda saprà che l’indirizzo è in uso. Se è spam, meglio di no.", u.optString("host"), chi.vista), s.tr("Disiscriviti")) {
            fai(k, { Api.testo(s, "POST", "/api/message/unsubscribe", m, 60_000) }) { s.avviso(s.tr("Richiesta accettata. Può servire qualche giorno perché smettano.")) }
        }
    }
    private fun cestina(x: JSONObject, chi: Persona, k: String) {
        val n = x.optInt("count")
        val domanda = (if (n == 1) s.tr("Spostare nel cestino l’unica mail di {0}?", chi.vista) else s.tr("Spostare nel cestino tutte le {0} mail di {1}?", num(n), chi.vista)) + if (!x.isNull("unsubscribe") && x.isNull("unsubscribedAt")) " " + s.tr("Non ti disiscrive: se vuoi anche quello, fallo prima.") else ""
        s.chiedi(s.tr("Tutte le sue mail nel cestino"), domanda, s.tr("Sposta nel cestino"), true) {
            fai(k, { val undo = ArrayList<JSONObject>(); var mosse = 0
                while (true) { val r = Api.ogg(s, "POST", "/api/subscriptions/trash", JSONObject().put("accountId", x.optString("accountId")).put("address", x.optString("address")), 120_000); undo += r.optJSONArray("undo").oggetti(); mosse += r.optInt("moved"); if (r.optInt("moved") == 0 || r.optInt("remaining") == 0) break }
                undo to mosse }) { (undo, mosse) -> if (mosse > 0) Azioni.dopo(s, if (mosse == 1) s.tr("Una mail nel cestino") else s.tr("{0} mail nel cestino", num(mosse)), undo) }
        }
    }
    private companion object { const val MASSIMO = 300 }
}
