package it.posta.app

import android.graphics.Color
import android.text.*
import android.view.*
import android.widget.*
import org.json.*

/** Le caselle collegate: aggiungerle, cambiarle, toglierle. Stesso giro di web/src/components/AccountsDialog.tsx. */
internal class Caselle(private val s: Schermata, private val cambiate: () -> Unit) {
    private val v = s.v; private val f = Foglio(s, s.tr("Caselle"), intero = true)
    private val fornitori = Fornitori.qui(s)
    init { if (Posta.caselle.isEmpty()) nuova() else elenco(); f.apri() }

    private fun rileggi(poi: () -> Unit) = s.fai({ Api.lista(s, "/api/accounts") }) { l ->
        val prima = Posta.caselle.associateBy { it.id }
        Posta.caselle = l.map { Casella(it).apply { cartelle = prima[id]?.cartelle } }; cambiate(); poi()
    }
    private fun elenco() {
        f.svuota(); f.titolo(s.tr("Caselle")); f.primaDiChiudere = { false }
        if (Posta.caselle.isEmpty()) f.corpo.addView(v.vuota(R.drawable.i_caselle, s.tr("Ancora nessuna casella.")))
        for (c in Posta.caselle) f.corpo.addView(v.scheda(v.fila(View(s).apply { background = v.tondo(c.colore, 99); layoutParams = posto(v.dp(14), v.dp(14)).apply { marginEnd = v.dp(13) } },
            v.colonna(0, v.testo(c.nome.ifBlank { c.email }, 17, true, righe = 1), v.testo(c.email + " · " + c.dati.optJSONObject("imap")?.optString("host"), 13, colore = v.col.tenue, righe = 1)).apply { layoutParams = posto(0, peso = 1f) },
            v.icona(R.drawable.i_scrivi, s.tr("Modifica"), dentro = 18) { Modulo(c) }, v.icona(R.drawable.i_elimina, s.tr("Togli"), dentro = 18) {
                s.chiedi(s.tr("Togli"), s.tr("Togliere {0}? La posta sul server resta dov'è.", c.nome.ifBlank { c.email }), s.tr("Togli"), true) {
                    // Con posta ancora in uscita il server rifiuta e dice che cosa fare.
                    s.fai({ Api.testo(s, "DELETE", "/api/accounts/" + Api.q(c.id)) }) { if (Posta.dove.casella == c.id) Posta.svuota(Dove()); rileggi(::elenco) }
                }
            })))
        f.corpo.addView(v.spiega(s.tr("Password e accessi restano cifrati sul server e non tornano mai al browser.")).apply { setPadding(v.dp(8), 0, v.dp(8), 0) })
        f.pulsanti(v.bottone(s.tr("Aggiungi casella"), icona = R.drawable.i_piu, fai = ::nuova))
    }
    private fun nuova() { Modulo(null) }

    /** Una casella nuova o da cambiare. */
    private inner class Modulo(private val vecchia: Casella?) {
        private val sito0 = vecchia?.dati?.str("oauth")
        private val m: JSONObject = if (vecchia != null) JSONObject(vecchia.dati.toString()).apply { for (k in listOf("imap", "smtp")) getJSONObject(k).put("password", "") } else {
            val d = Posta.io?.optJSONObject("accountDefaults") ?: JSONObject()
            fun server(k: String, porta: Int) = (d.optJSONObject(k)?.let { JSONObject(it.toString()) } ?: JSONObject().put("host", "").put("port", porta).put("tls", "tls").put("user", "")).put("password", "")
            JSONObject().put("name", d.optString("name")).put("displayName", d.optString("displayName")).put("email", d.optString("email")).put("color", Tinte.suggerisci(Posta.caselle.map { it.dati.optString("color") })).put("imap", server("imap", 993)).put("smtp", server("smtp", 465)).put("appendSent", true)
        }
        private val email get() = m.optString("email").trim()
        private var servizio: Fornitore? = vecchia?.let { Fornitori.delServer(fornitori, m.getJSONObject("imap").optString("host")) }
        private var conPassword = vecchia != null && sito0 == null && servizio?.imap != null
        private var aMano = false; private var trovati: JSONObject? = null; private var confermati = false
        private var giro = 0; private var dettagli = vecchia != null
        private val sito get() = sito0 ?: if (conPassword) null else servizio?.sito
        init { if (vecchia != null) accesso() else indirizzo() }

        private fun campo(nome: String, valore: String, tipo: Int, aiuto: String = "", riempi: String? = null, cambia: (String) -> Unit) = v.colonna(0, v.etichetta(nome), v.campo(aiuto, tipo, riempi).apply { setText(valore); isSingleLine = true; contentDescription = nome; quandoCambia(cambia) }).apply { layoutParams = posto(sotto = v.dp(14)) }
        private fun lascia() { f.primaDiChiudere = { giro++; if (Posta.caselle.isEmpty()) false else { elenco(); true } } }
        private fun scriviEmail(nuova: String) {
            giro++; val prima = m.optString("email"); m.put("email", nuova)
            // In una casella già collegata cambia solo l'indirizzo mostrato, non con che nome si entra.
            if (vecchia != null) return
            if (m.optString("name").let { it.isEmpty() || it == prima }) m.put("name", nuova)
            for (k in listOf("imap", "smtp")) m.getJSONObject(k).run { if (optString("user").let { it.isEmpty() || it == prima }) put("user", nuova) }
            servizio?.let { if (!aMano) Fornitori.conFornitore(m, it) }
        }

        private fun indirizzo() {
            f.svuota(); f.titolo(s.tr("Nuova casella")); f.inCima(); lascia()
            val accessi = Posta.accessi
            if (accessi.isNotEmpty()) f.corpo.addView(v.scheda().apply { accessi.forEachIndexed { i, chi -> addView(DalSito(f, chi, { JSONObject().put("email", "").put("displayName", m.optString("displayName")).put("color", m.optString("color")) }, breve = true, fatto = ::finito).vista.apply { layoutParams = posto(sopra = if (i > 0) v.dp(9) else 0) }) } })
            lateinit var ok: TextView
            f.corpo.addView(v.scheda(campo(if (accessi.isEmpty()) s.tr("Scrivi il tuo indirizzo") else s.tr("Oppure scrivi il tuo indirizzo"), m.optString("email"), POSTA, s.tr("nome@example.com"), View.AUTOFILL_HINT_EMAIL_ADDRESS) { scriviEmail(it); ok.isEnabled = true; ok.text = s.tr("Continua") }.apply { layoutParams = posto() },
                v.spiega(s.tr("Il servizio lo riconosco io. Se il dominio è tuo cerco i server chiedendo solo del dominio, mai dell'indirizzo intero."))))
            f.corpo.addView(v.etichetta(s.tr("O scegli il servizio")).apply { setPadding(v.dp(8), v.dp(6), 0, 0) })
            f.corpo.addView(v.griglia(fornitori.filter { it.primo }.map { x -> x.nome to { usa(x) } } + (s.tr("Altri…") to { s.scegli(s.tr("Altri servizi"), fornitori.filter { !it.primo }.map { x -> Schermata.Voce(x.nome, logo = Loghi.pieno(x.id)) { usa(x) } } + Schermata.Voce(s.tr("Scrivo i server a mano"), R.drawable.i_scrivi) { mano() }) }), fornitori.filter { it.primo }.map { Loghi.pieno(it.id) }))
            ok = v.bottone(s.tr("Continua")) { continua(ok) }; f.pulsanti(ok)
        }
        private fun usa(x: Fornitore) { giro++; servizio = x; conPassword = false; trovati = null; aMano = false; Fornitori.conFornitore(m, x); accesso() }
        private fun mano() { giro++; servizio = null; trovati = null; aMano = true; accesso() }
        /** Dal solo indirizzo ai server. La password non serve e non viene mandata. */
        private fun continua(ok: TextView) {
            if (!Fornitori.INDIRIZZO.matches(email)) { s.avviso(s.tr("Scrivi un indirizzo intero, come nome@example.com.")); return }
            Fornitori.di(fornitori, email)?.let { usa(it); return }
            val g = ++giro; ok.isEnabled = false; ok.text = s.tr("Cerco…"); s.nascondiTastiera()
            s.fai({ Api.ogg(s, "POST", "/api/accounts/discover", JSONObject().put("email", email), 60_000) }, { e -> if (g == giro) { ok.isEnabled = true; ok.text = s.tr("Continua"); s.sbaglio(e) } }) { r ->
                // Nel frattempo l'indirizzo può essere cambiato: quel risultato non vale più.
                if (g != giro || !f.aperto) return@fai
                val t = r.optJSONObject("found")
                if (t == null) { mano(); s.avviso(s.tr("Non ho trovato i server di questo indirizzo: di solito sono nella pagina di aiuto del tuo servizio.")); return@fai }
                val x = Fornitori.delServer(fornitori, t.getJSONObject("imap").optString("host"))
                if (x?.sito != null || x?.chiuso != null) { usa(x); return@fai }
                servizio = x; trovati = t; confermati = !t.optBoolean("check"); aMano = false
                Fornitori.conServer(m, t.getJSONObject("imap"), t.getJSONObject("smtp"), x?.copia ?: true); accesso()
            }
        }
        private fun indietro() {
            giro++; servizio = null; trovati = null; aMano = false; conPassword = false
            // Server e password di quel servizio non devono restare per il prossimo.
            m.put("imap", JSONObject().put("host", "").put("port", 993).put("tls", "tls").put("user", "").put("password", "")).put("smtp", JSONObject().put("host", "").put("port", 465).put("tls", "tls").put("user", "").put("password", ""))
            indirizzo()
        }

        private fun accesso() {
            f.svuota(); f.inCima(); val x = servizio; val dominio = email.substringAfter('@', ""); val sito = sito
            f.titolo(if (vecchia != null) s.tr("Modifica casella") else x?.nome ?: if (trovati != null) dominio else s.tr("Server a mano"))
            if (vecchia != null) lascia() else f.primaDiChiudere = { indietro(); true }
            if (x?.chiuso != null) {
                // The server's manager can turn on Google and Microsoft from here.
                val si = Posta.io?.optBoolean("manager") == true && Fornitori.tutti { it }.find { it.id == x.id }?.sito != null
                f.corpo.addView(v.scheda(v.testo(if (si) s.tr("{0} fa entrare solo dal suo sito: prima va configurato su questo server.", x.nome) else x.chiuso, 15, colore = v.col.pericolo)).apply { if (si) addView(v.bottone(s.tr("Configura")) { f.chiudi(); s.startActivity(android.content.Intent(s, Impostazioni::class.java).putExtra("scheda", Impostazioni.ACCESSI)) }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(12)) }) })
                return
            }
            val c = v.scheda(); f.corpo.addView(c)
            c.addView(campo(s.tr("Indirizzo email"), m.optString("email"), POSTA, if (sito != null && vecchia == null) s.tr("Facoltativo: lo dice {0}", DalSito.NOMI.getValue(sito)) else s.tr("nome@example.com")) { scriviEmail(it) })
            if (trovati?.optBoolean("check") == true && !confermati) c.addView(v.nota(R.drawable.i_attento, s.tr("Il dominio {0} indica il server {1}, che è di qualcun altro: la password andrà lì. Continua solo se riconosci il tuo servizio di posta.", dominio, trovati!!.getJSONObject("imap").optString("host")), v.bottone(s.tr("Lo riconosco"), false, alto = 40) { confermati = true; accesso() }, colore = v.col.pericolo))
            if (sito != null) {
                c.addView(DalSito(f, sito, { JSONObject().put("email", email).put("displayName", m.optString("displayName")).put("color", m.optString("color")) }, ricollega = sito0 != null, fatto = ::finito).vista)
                if (sito0 == null && x?.imap != null) c.addView(v.bottone(if (vecchia != null) s.tr("Resta con la password per le app") else s.tr("Usa una password per le app"), false, nudo = true) { conPassword = true; accesso() })
            } else if (!aMano) {
                c.addView(campo(if (x?.perApp == true) s.tr("Password per le app") else s.tr("Password"), m.getJSONObject("imap").optString("password"), PAROLA, if (vecchia != null) s.tr("Non cambiata") else "") { t ->
                    // Google la mostra a gruppi di quattro lettere: gli spazi non ne fanno parte.
                    val p = if (x?.id == "gmail") t.replace(Regex("\\s"), "") else t
                    m.getJSONObject("imap").put("password", p); m.getJSONObject("smtp").put("password", p)
                }.apply { layoutParams = posto() })
                (x?.nota ?: if (trovati?.optBoolean("oauthOnly") == true) s.tr("Questo servizio non accetta la password normale: creane una “per le app” sul suo sito.") else null)?.let { c.addView(v.spiega(it)) }
                x?.link?.let { l -> c.addView(v.bottone(s.tr("Creala qui"), false, nudo = true) { s.apriNelBrowser(l) }) }
                x?.sito?.let { k -> c.addView(v.bottone(s.tr("Continua con {0}, senza password", DalSito.NOMI.getValue(k)), false, nudo = true) { conPassword = false; accesso() }) }
            }
            if (aMano && sito == null) { f.corpo.addView(server("imap")); f.corpo.addView(server("smtp")) }
            if (dettagli || aMano) f.corpo.addView(resto(sito != null)) else f.corpo.addView(v.bottone(if (sito != null) s.tr("Nome, colore") else s.tr("Nome, colore e server"), false, nudo = true) { dettagli = true; accesso() })
            val prova = if (sito == null) v.bottone(s.tr("Prova"), false) {} else null
            val salva = if (sito == null || vecchia != null) v.bottone(if (vecchia != null) s.tr("Salva") else s.tr("Collega")) {} else null
            prova?.setOnClickListener { manda(true, prova, salva) }; salva?.setOnClickListener { manda(false, prova, salva) }
            f.pulsanti(*listOfNotNull(prova, salva).toTypedArray())
        }
        private fun server(k: String): View {
            val x = m.getJSONObject(k); val c = v.scheda(v.testo(if (k == "imap") s.tr("In arrivo (IMAP)") else s.tr("In uscita (SMTP)"), 16, true).apply { layoutParams = posto(sotto = v.dp(12)) })
            c.addView(campo(s.tr("Server"), x.optString("host"), LIBERO, "$k.example.com") { x.put("host", it.trim()) })
            val porta = campo(s.tr("Porta"), x.optInt("port").toString(), InputType.TYPE_CLASS_NUMBER) { x.put("port", it.toIntOrNull() ?: 0) }
            val chiaro = v.testo(s.tr("Senza cifratura password e posta viaggiano in chiaro."), 13, colore = v.col.pericolo).apply { layoutParams = posto(sotto = v.dp(12)); visibility = if (x.optString("tls") == "none") View.VISIBLE else View.GONE }
            val nomi = linkedMapOf("tls" to "SSL/TLS", "starttls" to "STARTTLS", "none" to s.tr("Nessuna (non sicura)"))
            c.addView(v.fila(v.colonna(0, v.etichetta(s.tr("Cifratura")), v.tendina(nomi[x.optString("tls")] ?: "", s.tr("Cifratura")) { t -> s.scegli(s.tr("Cifratura"), nomi.map { (q, n) -> Schermata.Voce(n, scelta = x.optString("tls") == q) {
                x.put("tls", q); t.text = n; (porta.getChildAt(1) as EditText).setText(Fornitori.porta(k, q).toString()); chiaro.visibility = if (q == "none") View.VISIBLE else View.GONE } }) }).apply { layoutParams = posto(0, peso = 1.4f, sotto = v.dp(14)).apply { marginEnd = v.dp(10) } }, porta.apply { layoutParams = posto(0, peso = 1f, sotto = v.dp(14)) }))
            c.addView(chiaro)
            c.addView(campo(s.tr("Nome utente"), x.optString("user"), LIBERO) { x.put("user", it) })
            c.addView(campo(s.tr("Password"), x.optString("password"), PAROLA, if (vecchia != null) s.tr("Non cambiata") else if (k == "smtp") s.tr("Come in arrivo") else "") { x.put("password", it) }.apply { layoutParams = posto() })
            return c
        }
        private fun resto(senzaServer: Boolean): View {
            val c = v.scheda(campo(s.tr("Il tuo nome (lo vede chi riceve)"), m.optString("displayName"), NOME) { m.put("displayName", it) }, campo(s.tr("Nome della casella"), m.optString("name"), NOME, s.tr("Lavoro")) { m.put("name", it) }, v.etichetta(s.tr("Colore")), v.colori(s, m.optString("color"), Posta.caselle.filter { it.id != vecchia?.id }.map { it.dati.optString("color") to it.nome.ifBlank { it.email } }) { m.put("color", it) })
            if (senzaServer) return c
            c.addView(v.scelta(s.tr("Salva una copia in Inviati"), m.optBoolean("appendSent")) { m.put("appendSent", it) }.apply { layoutParams = posto(sopra = v.dp(12)) }); c.addView(v.spiega(s.tr("(spegnila se lo fa già il servizio)")))
            val i = m.getJSONObject("imap"); val o = m.getJSONObject("smtp")
            if (!aMano && i.optString("host").isNotEmpty()) c.addView(v.nota(R.drawable.i_info, s.tr("In arrivo") + "  ${i.optString("host")}:${i.optInt("port")}\n" + s.tr("In uscita") + "  ${o.optString("host")}:${o.optInt("port")}", v.bottone(s.tr("Cambia"), false, alto = 40) { aMano = true; accesso() }).apply { layoutParams = posto(sopra = v.dp(12)) })
            return c
        }
        private fun manda(prova: Boolean, p: TextView?, k: TextView?) {
            if (!Fornitori.INDIRIZZO.matches(email)) { s.avviso(s.tr("Scrivi un indirizzo intero, come nome@example.com.")); return }
            if (trovati?.optBoolean("check") == true && !confermati) { s.avviso(s.tr("Prima conferma che riconosci il server.")); return }
            val j = JSONObject(m.toString()).put("email", email); j.getJSONObject("smtp").run { if (vecchia == null && optString("password").isEmpty()) put("password", j.getJSONObject("imap").optString("password")) }
            for (n in listOf("id", "oauth")) j.remove(n)
            val b = if (prova) p!! else k!!; val nome = b.text; b.text = if (prova) s.tr("Provo…") else s.tr("Mi collego…")
            fun accesi(si: Boolean) { p?.isEnabled = si; k?.isEnabled = si }
            accesi(false); s.nascondiTastiera(); val id = vecchia?.id
            s.fai({ when { prova -> Api.testo(s, "POST", "/api/accounts/test", JSONObject().put("account", j).apply { if (id != null) put("id", id) }, 90_000); id != null -> Api.testo(s, "PUT", "/api/accounts/" + Api.q(id), j, 90_000); else -> Api.testo(s, "POST", "/api/accounts", j, 90_000) } }, { e -> accesi(true); b.text = nome; s.sbaglio(e) }) {
                accesi(true); b.text = nome
                if (prova) s.avviso(s.tr("Collegamento riuscito, in arrivo e in uscita.")) else finito(null)
            }
        }
        private fun finito(avviso: String?) { giro++; rileggi { elenco(); if (avviso != null) s.avviso(avviso) } }
    }
    private companion object {
        const val LIBERO = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        const val POSTA = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        const val PAROLA = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        const val NOME = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
    }
}
/** Dice il testo nuovo a ogni modifica. */
internal fun EditText.quandoCambia(f: (String) -> Unit) = addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun afterTextChanged(e: Editable) = f(e.toString())
})
