package it.posta.app

import android.content.Intent
import android.graphics.Typeface
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import org.json.JSONObject

/** The people on this server, for its manager: who is there, never their mail. As in web/src/components/UserSettings.tsx. */
internal class Utenti(private val s: Impostazioni, private val dove: LinearLayout) {
    private val v = s.v; private val corpo = v.colonna(0)
    init {
        dove.addView(v.spiega(s.tr("Ognuno ha le sue caselle, i suoi calendari e le sue impostazioni. Tu vedi solo chi c'è, mai la loro posta.")).apply { layoutParams = posto(lato = v.dp(8), sotto = v.dp(12)) })
        dove.addView(corpo); corpo.addView(v.gira()); leggi()
    }
    private fun leggi() = s.fai({ Api.ogg(s, "GET", "/api/users") }, { corpo.removeAllViews(); corpo.addView(v.testo(Api.spiega(s, it), 15, colore = v.col.pericolo)) }, ::disegna)
    private fun quando(iso: String?) = Quando.forma(s, "dMMM" + if (android.text.format.DateFormat.is24HourFormat(s)) "HHmm" else "hma", istante(iso))
    private fun riga(titolo: String, sotto: String, pulsante: View?) = v.fila(v.colonna(0, v.testo(titolo, 16, true), v.testo(sotto, 13, colore = v.col.tenue)).apply { layoutParams = posto(0, peso = 1f) }).apply { if (pulsante != null) addView(pulsante, posto(GIUSTO).apply { marginStart = v.dp(8) }) }
    private fun disegna(j: JSONObject) {
        corpo.removeAllViews()
        val c = v.scheda(v.lista(j.optJSONArray("users").oggetti().map { u ->
            val nome = u.optString("name"); val io = u.optBoolean("me"); val capo = u.optBoolean("manager"); val n = u.optInt("accounts")
            riga(if (io) nome + " · " + s.tr("tu") else nome, listOfNotNull(if (capo) s.tr("Gestisce il server") else null, if (n == 1) s.tr("1 casella") else s.tr("{0} caselle", n), if (u.optBoolean("twoFactor")) s.tr("due passaggi") else null, u.str("lastSeen")?.let { s.tr("visto {0}", quando(it)) } ?: s.tr("nessun dispositivo collegato")).joinToString(" · "),
                if (io || capo) null else v.icona(R.drawable.i_altro, s.tr("Gestisci {0}", nome)) { gestisci(u.optString("id"), nome) })
        }))
        c.addView(v.bottone(s.tr("Invita qualcuno"), icona = R.drawable.i_utente) { invita() }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(6)) }); corpo.addView(c)
        val inviti = j.optJSONArray("invites").oggetti(); if (inviti.isEmpty()) return
        corpo.addView(v.scheda(v.etichetta(s.tr("Inviti in attesa")), v.lista(inviti.map { i -> riga(i.optString("note").ifEmpty { s.tr("Invito") }, s.tr("scade il {0}", quando(i.str("expiresAt"))), v.bottone(s.tr("Togli"), false, rosso = true, alto = 40) { s.fai({ Api.ogg(s, "DELETE", "/api/users/invites/" + Api.q(i.optString("id"))) }) { disegna(it) } }) })))
    }
    private fun gestisci(id: String, nome: String) = s.scegli(nome, listOf(
        Schermata.Voce(s.tr("Ha perso la password"), R.drawable.i_chiave, nota = s.tr("Crea un collegamento per sceglierne una nuova.")) { conferma(s.tr("Nuovo accesso per {0}", nome), s.tr("Finché non usa il collegamento non cambia nulla. {0} riceverà un avviso sui dispositivi ancora collegati.", nome), s.tr("Crea il collegamento"), false, "/api/users/${Api.q(id)}/reset") { f, r -> collegamento(f, r, s.tr("Manda questo collegamento a {0}", nome)) } },
        Schermata.Voce(s.tr("Elimina utente"), R.drawable.i_elimina, rosso = true, nota = s.tr("Toglie da questo server l'utente e i suoi dati.")) { conferma(s.tr("Eliminare {0}?", nome), s.tr("Spariscono da questo server le sue caselle collegate, i contatti, le regole e i messaggi non ancora spediti. La posta resta nelle sue caselle. Non si può annullare."), s.tr("Elimina utente"), true, "/api/users/${Api.q(id)}/delete") { f, r -> f.chiudi(); disegna(r) } }))
    /** Both ask for the manager's password: a phone left unlocked isn't enough. */
    private fun conferma(titolo: String, spiega: String, si: String, rosso: Boolean, dove: String, fatto: (Foglio, JSONObject) -> Unit) {
        val f = Foglio(s, titolo); val p = v.campo(s.tr("La tua password di Posta"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, View.AUTOFILL_HINT_PASSWORD).apply { contentDescription = s.tr("La tua password di Posta") }
        f.corpo.addView(v.spiega(spiega)); f.corpo.addView(p, posto(sopra = v.dp(12)))
        lateinit var ok: View
        ok = v.bottone(si, !rosso, rosso = rosso) { ok.isEnabled = false; s.nascondiTastiera(); s.fai({ Api.ogg(s, "POST", dove, JSONObject().put("password", p.text.toString())) }, { ok.isEnabled = true; s.sbaglio(it) }) { fatto(f, it) } }
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, ok); f.apri()
    }
    private fun invita() {
        val f = Foglio(s, s.tr("Invita qualcuno")); val nota = v.campo("", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS).apply { isSingleLine = true; contentDescription = s.tr("Per chi è (solo per ricordartelo)") }
        f.corpo.addView(v.etichetta(s.tr("Per chi è (solo per ricordartelo)"))); f.corpo.addView(nota)
        lateinit var ok: View
        ok = v.bottone(s.tr("Crea l'invito")) { ok.isEnabled = false; s.nascondiTastiera(); s.fai({ Api.ogg(s, "POST", "/api/users/invites", JSONObject().put("note", nota.text.toString().trim())) }, { ok.isEnabled = true; s.sbaglio(it) }) { leggi(); collegamento(f, it, s.tr("Manda questo collegamento a chi vuoi invitare")) } }
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, ok); f.apri()
    }
    /** Seen once: the server only keeps its fingerprint. */
    private fun collegamento(f: Foglio, r: JSONObject, titolo: String) {
        val url = r.optString("url"); f.svuota(); f.inCima()
        f.corpo.addView(v.testo(titolo, 16, true))
        f.corpo.addView(v.fila(v.testo(url, 13.5).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_copia, s.tr("Copia")) { s.copia(url) }).apply { background = v.tondo(v.col.superficie2, 14); setPadding(v.dp(14), v.dp(8), v.dp(4), v.dp(8)); layoutParams = posto(sopra = v.dp(12)) })
        f.corpo.addView(v.spiega(s.tr("Vale una volta sola, fino al {0}. Chi lo apre entra: mandalo solo alla persona giusta. Non lo rivedrai più.", quando(r.str("expiresAt")))).apply { layoutParams = posto(sopra = v.dp(10)) })
        f.pulsanti(v.bottone(s.tr("Fatto"), false) { f.chiudi() }, v.bottone(s.tr("Condividi")) { s.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null)) })
    }

    companion object {
        /** The secret in an invitation link, or written alone: null if there isn't one. */
        fun codice(testo: String) = Regex("^(?:\\S*#invito=)?([\\w-]{43})$").find(testo.trim())?.groupValues?.get(1)
    }
}
