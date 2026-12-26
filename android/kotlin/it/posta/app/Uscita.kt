package it.posta.app

import android.content.Intent
import org.json.*

/** La posta che deve ancora partire: programmata, in attesa o non partita. */
internal class Uscita(private val s: Schermata, private val cambiata: () -> Unit) {
    private val v = s.v; private val f = Foglio(s, s.tr("Posta in uscita"), intero = true)
    private var fermi = false
    init { disegna(); f.apri(); rileggi(); batti() }
    private fun rileggi() = s.fai({ Api.lista(s, "/api/outbox") }) { l -> val diversa = l.toString() != Posta.uscita.toString(); Posta.uscita = l; fermi = false; if (diversa || !f.aperto) cambiata(); if (f.aperto) disegna() }
    /** Lo stato cambia da solo: finché si guarda, si tiene d'occhio. */
    private fun batti() { Schermata.FILO.postDelayed({ if (f.aperto && !s.isDestroyed) { if (!fermi && Schermata.davanti) rileggi(); batti() } }, 5000) }
    private fun fai(lavoro: () -> Unit, poi: () -> Unit = {}) { fermi = true; disegna(); s.fai(lavoro, { fermi = false; s.sbaglio(it); rileggi() }) { poi(); rileggi() } }

    private fun disegna() {
        f.svuota()
        if (Posta.uscita.isEmpty()) f.corpo.addView(v.vuota(R.drawable.i_fatto, s.tr("Niente in attesa: tutto è partito.")))
        for (x in Posta.uscita) {
            val id = Api.q(x.getString("id")); val stato = x.optString("state"); val partito = stato == "sent" || stato == "saving"; val quando = Quando.torna(s, istante(x.str("sendAt")))
            val a = x.persone("to").joinToString(", ") { it.vista }.ifEmpty { s.tr("(solo destinatari nascosti)") }
            val c = v.scheda(v.testo(x.optString("subject").ifBlank { s.tr("(senza oggetto)") }, 17, true, righe = 2),
                v.testo(listOfNotNull(s.tr("A {0}", a), Posta.caselle.find { it.id == x.optString("accountId") }?.nome, x.str("assistant")?.let { s.tr("scritto da “{0}”", it) }).joinToString(" · "), 14, colore = v.col.tenue).apply { layoutParams = posto(sopra = v.dp(3)) })
            val errore = x.str("error")
            val detto = when (stato) {
                "failed" -> errore ?: s.tr("Non è partito"); "sending" -> s.tr("Sta partendo…"); "saving" -> s.tr("Partito. Salvo la copia in Inviati…"); "sent" -> s.tr("Partito. Manca la copia in Inviati: riprovo {0}", quando)
                else -> if (x.optInt("attempts") > 0) s.tr("Riprovo {0}", quando) else s.tr("Parte {0}", quando)
            }
            c.addView(v.testo(detto, 14, true, if (stato == "failed") v.col.pericolo else v.col.testo2).apply { layoutParams = posto(sopra = v.dp(8)) })
            if (errore != null && stato != "failed") c.addView(v.testo(errore, 13.5, colore = v.col.pericolo).apply { layoutParams = posto(sopra = v.dp(3)) })
            val si = !fermi && stato != "sending" && stato != "saving"
            fun tasto(nome: String, principale: Boolean = false, rosso: Boolean = false, fai: () -> Unit) { c.addView(v.bottone(nome, principale, rosso = rosso, alto = 42, fai = fai).apply { isEnabled = si; alpha = if (si) 1f else .5f; layoutParams = posto(sopra = v.dp(8)) }) }
            tasto(if (partito) s.tr("Riprova la copia") else if (stato == "failed") s.tr("Riprova") else s.tr("Invia ora"), true) { fai({ Api.testo(s, "POST", "/api/outbox/$id/send-now", tempo = 60_000) }) }
            if (!partito) tasto(s.tr("Ferma e modifica")) {
                var bozza: JSONObject? = null
                fai({ bozza = Api.ogg(s, "POST", "/api/outbox/$id/cancel", tempo = 60_000).optJSONObject("draft") }) { bozza?.let { f.chiudi(); s.startActivity(Intent(s, Scrivi::class.java).putExtra("bozza", it.toString())) } ?: s.avviso(s.tr("Invio annullato: il messaggio è in Bozze.")) }
            }
            tasto(if (partito) s.tr("Rinuncia alla copia") else s.tr("Elimina"), rosso = true) {
                val via = { fai({ Api.testo(s, "DELETE", "/api/outbox/$id") }) }
                val che = x.optString("subject").ifBlank { s.tr("(senza oggetto)") }; val nome = if (partito) s.tr("Rinuncia alla copia") else s.tr("Elimina")
                s.chiedi(nome, if (partito) s.tr("“{0}” è già partito. Rinunciare alla copia in Inviati?", che) else s.tr("Eliminare “{0}” senza inviarlo?", che), nome, true) { via() }
            }
            f.corpo.addView(c)
        }
    }
}
