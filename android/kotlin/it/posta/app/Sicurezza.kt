package it.posta.app

import android.graphics.*
import android.text.InputType
import android.text.format.DateFormat
import android.view.*
import android.widget.*
import org.json.*

/** Verifica in due passaggi, passkey, dispositivi, attività e password: come web/src/components/SecuritySettings.tsx. */
internal class Sicurezza(private val s: Schermata, corpo: LinearLayout) {
    private val v = s.v
    private val due = v.scheda(); private val passkey = v.scheda(); private val dispositivi = v.scheda(); private val attivita = v.scheda()
    private var conCodice = false
    init { for (x in listOf(due, passkey, dispositivi, attivita)) corpo.addView(x); corpo.addView(cambiaPassword()); passkey.visibility = View.GONE; leggi() }
    private fun leggi() { duePassaggi(); chiavi(); collegati(); eventi() }

    private fun titolo(c: LinearLayout, t: String, spiega: String? = null) { c.removeAllViews(); c.addView(v.etichetta(t)); if (spiega != null) c.addView(v.spiega(spiega).apply { layoutParams = posto(sotto = v.dp(10)) }) }
    private fun <T> carica(c: LinearLayout, t: String, lavoro: () -> T, fatto: (T) -> Unit) {
        if (c.childCount == 0) { titolo(c, t); c.addView(v.gira()) }
        s.fai(lavoro, { titolo(c, t); c.addView(v.testo(Api.spiega(s, it), 14, colore = v.col.pericolo)) }, fatto)
    }
    private fun voce(titolo: String, sotto: String, rosso: Boolean = false, segno: String? = null, dopo: View? = null) = v.fila(v.colonna(0, v.fila(v.testo(titolo, 15.5, true, if (rosso) v.col.pericolo else v.col.testo, 2)).apply {
        if (segno != null) addView(v.testo(segno, 12, true, v.col.accento).apply { background = v.tondo(v.col.attivo, 99); setPadding(v.dp(8), v.dp(2), v.dp(8), v.dp(2)); layoutParams = posto(GIUSTO).apply { marginStart = v.dp(8) } }) }, v.testo(sotto, 13, colore = v.col.tenue)).apply { layoutParams = posto(0, peso = 1f) }).apply { if (dopo != null) addView(dopo.apply { layoutParams = posto(GIUSTO).apply { marginStart = v.dp(10) } }) }
    private fun parola(nome: String, nuova: Boolean = false) = v.campo(nome, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, if (nuova) null else View.AUTOFILL_HINT_PASSWORD).apply { contentDescription = nome; layoutParams = posto(sotto = v.dp(10)) }
    private fun codice(nome: String, solo: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) = v.campo(nome, solo).apply { contentDescription = nome; layoutParams = posto(sotto = v.dp(10)) }
    private fun data(t: Long) = Quando.forma(s, "dMMMyyyy", t)

    // ---- due passaggi ---------------------------------------------------------------------------------

    private fun duePassaggi(): Unit = carica(due, s.tr("Verifica in due passaggi"), { Api.ogg(s, "GET", "/api/2fa") }) { j ->
        titolo(due, s.tr("Verifica in due passaggi")); val si = j.optBoolean("enabled"); val restano = j.optInt("recoveryCodes"); conCodice = si
        val tinta = if (si) v.col.successo else v.col.pericolo
        due.addView(v.fila(v.figura(if (si) R.drawable.i_scudo else R.drawable.i_scudo_attento, tinta, 21), v.testo((if (si) s.tr("Attiva. Codici di recupero rimasti: {0}.", restano) else s.tr("Non attiva: chi scopre la password entra nella tua posta.")) + if (si && restano <= 2) " " + s.tr("Per averne di nuovi disattivala e riattivala.") else "", 14.5).apply { layoutParams = posto(0, peso = 1f, lato = v.dp(12)) },
            v.bottone(if (si) s.tr("Disattiva") else s.tr("Attiva"), !si, alto = 42) { if (si) spegni() else accendi() }).apply { background = v.tondo(v.col.velata(tinta, .1f), 18); setPadding(v.dp(14), v.dp(12), v.dp(12), v.dp(12)) })
    }
    private fun cambiata() { duePassaggi(); collegati(); eventi(); Posta.io?.put("twoFactor", !conCodice) }
    private fun accendi() {
        val f = Foglio(s, s.tr("Verifica in due passaggi")); val p = parola(s.tr("La tua password")); f.corpo.addView(p)
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, v.bottone(s.tr("Continua")) { s.nascondiTastiera(); s.fai({ Api.ogg(s, "POST", "/api/2fa/setup", JSONObject().put("password", p.text.toString())) }) { if (f.aperto) inquadra(f, it) } }); f.apri(); p.requestFocus()
    }
    private fun inquadra(f: Foglio, j: JSONObject) {
        f.svuota(); val segreto = j.optString("secret")
        f.corpo.addView(v.spiega(s.tr("Aggiungi Posta alla tua app di verifica (per esempio Aegis), poi scrivi le sei cifre.")).apply { layoutParams = posto(sotto = v.dp(12)) })
        // Niente QR: su questo stesso telefono non si può inquadrare lo schermo. Si apre l'app, o si copia il codice.
        val u = j.optString("uri"); if (u.startsWith("otpauth://")) f.corpo.addView(v.bottone(s.tr("Apri l'app di verifica"), false, R.drawable.i_telefono) { try { s.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) } catch (e: android.content.ActivityNotFoundException) { s.avviso(s.tr("Nessuna app di verifica su questo telefono: copia il codice.")) } }.apply { layoutParams = posto(sotto = v.dp(10)) })
        f.corpo.addView(v.spiega(s.tr("Oppure copia lì questo codice:")))
        f.corpo.addView(v.fila(v.testo(segreto.chunked(4).joinToString(" "), 14.5).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); layoutParams = posto(0, peso = 1f) }, v.bottone(s.tr("Copia"), false, alto = 40) { s.copia(segreto) }).apply { layoutParams = posto(sopra = v.dp(6), sotto = v.dp(14)) })
        val c = codice(s.tr("Codice a sei cifre"), InputType.TYPE_CLASS_NUMBER); f.corpo.addView(c)
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, v.bottone(s.tr("Attiva")) { s.nascondiTastiera(); s.fai({ Api.ogg(s, "POST", "/api/2fa/enable", JSONObject().put("code", c.text.toString().trim())) }) { r -> conCodice = false; cambiata(); recupero(f, r.optJSONArray("recoveryCodes").stringhe()) } })
    }
    private fun recupero(f: Foglio, l: List<String>) {
        f.svuota(); f.primaDiChiudere = { s.avviso(s.tr("Prima salva i codici, poi tocca “Li ho salvati”.")); true }
        f.corpo.addView(v.testo(s.tr("Verifica attiva."), 16, true)); f.corpo.addView(v.spiega(s.tr("Salva questi codici di recupero fuori da qui: ognuno vale una volta sola, se perdi il telefono. Non li rivedrai più.")).apply { layoutParams = posto(sotto = v.dp(12)) })
        f.corpo.addView(v.testo(l.joinToString("\n"), 16).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); setLineSpacing(0f, 1.25f); background = v.tondo(v.col.superficie2, 18); v.dp(16).let { setPadding(it, it, it, it) } })
        f.pulsanti(v.bottone(s.tr("Copia"), false) { s.copia(l.joinToString("\n")) }, v.bottone(s.tr("Li ho salvati")) { f.chiudi() }); f.inCima()
    }
    private fun spegni() {
        val f = Foglio(s, s.tr("Verifica in due passaggi")); val p = parola(s.tr("La tua password")); val c = codice(s.tr("Codice di verifica o di recupero")); f.corpo.addView(p); f.corpo.addView(c)
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, v.bottone(s.tr("Disattiva"), rosso = true) { s.nascondiTastiera(); s.fai({ Api.testo(s, "POST", "/api/2fa/disable", JSONObject().put("password", p.text.toString()).put("code", c.text.toString().trim())) }) { f.chiudi(); conCodice = true; cambiata() } }); f.apri(); p.requestFocus()
    }

    // ---- passkey --------------------------------------------------------------------------------------

    private fun chiavi(): Unit = s.fai({ Api.ogg(s, "GET", "/api/passkeys") }, {}) { j ->
        if (!j.optBoolean("available")) return@fai
        passkey.visibility = View.VISIBLE
        titolo(passkey, s.tr("Impronta, volto o PIN (passkey)"), s.tr("Entri dal browser senza scrivere la password: con Face ID su iPhone, l'impronta sul telefono, Windows Hello sul PC. Vale anche al posto del codice di verifica."))
        val l = j.optJSONArray("passkeys").oggetti()
        if (l.isNotEmpty()) passkey.addView(v.lista(l.map { p -> voce(p.optString("name"), s.tr("creata il {0}", data(istante(p.str("createdAt")))) + " · " + (p.str("lastUsed")?.let { s.tr("usata il {0}", data(istante(it))) } ?: s.tr("mai usata")), dopo = v.bottone(s.tr("Togli"), false, alto = 40) {
            s.chiedi(s.tr("Togli"), s.tr("Togliere la passkey “{0}”?", p.optString("name")), s.tr("Togli"), true) { s.fai({ Api.testo(s, "DELETE", "/api/passkeys/" + android.net.Uri.encode(p.optString("id"))) }) { chiavi(); eventi() } } }) }))
        // La passkey nasce nel browser, dove funziona con qualsiasi server; da lì vale anche per entrare in questa app.
        passkey.addView(v.bottone(s.tr("Aggiungi questo dispositivo"), false, R.drawable.i_impronta, alto = 42) { s.apriNelBrowser(Dati.base(s) + "/?settings=sicurezza") }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(4)) })
        passkey.addView(v.spiega(s.tr("Si apre Posta nel browser: entra e tocca lo stesso pulsante. Poi da questa app potrai entrare senza password.")))
    }

    // ---- dispositivi e attività -----------------------------------------------------------------------

    private fun collegati(): Unit = carica(dispositivi, s.tr("Dispositivi collegati"), { Api.lista(s, "/api/sessions") }) { l ->
        titolo(dispositivi, s.tr("Dispositivi collegati"))
        dispositivi.addView(v.lista(l.map { x -> val qui = x.optBoolean("current"); voce(nome(x.optString("userAgent")), x.optString("ip") + " · " + s.tr("usato {0}", Quando.corta(s, istante(x.str("lastUsed")))), segno = if (qui) s.tr("questo") else null, dopo = if (qui) null else v.bottone(s.tr("Scollega"), false, alto = 40) { s.fai({ Api.testo(s, "DELETE", "/api/sessions/" + Api.q(x.optString("id"))) }) { collegati(); eventi() } }) }))
        if (l.count { !it.optBoolean("current") } > 1) dispositivi.addView(v.bottone(s.tr("Scollega tutti gli altri"), false, rosso = true, alto = 42) { s.fai({ Api.testo(s, "POST", "/api/sessions/revoke-others") }) { collegati(); eventi() } }.apply { layoutParams = posto(GIUSTO) })
    }
    private fun nome(ua: String): String {
        fun c(r: String) = Regex(r).containsMatchIn(ua)
        val b = if (c("\\bPostaApp/")) "App" else if (c("Edg/")) "Edge" else if (c("OPR/")) "Opera" else if (c("Firefox/|FxiOS")) "Firefox" else if (c("Chrome/|CriOS")) "Chrome" else if (c("Safari/")) "Safari" else null
        val o = if (c("Android")) "Android" else if (c("iPhone|iPad")) s.tr("iPhone o iPad") else if (c("Windows")) "Windows" else if (c("Mac OS X")) "Mac" else if (c("Linux")) "Linux" else null
        return if (b != null && o != null) s.tr("{0} su {1}", b, o) else b ?: o ?: s.tr("Dispositivo sconosciuto")
    }
    private fun evento(k: String) = when (k) {
        "login" -> s.tr("Accesso con la password"); "passkey-login" -> s.tr("Accesso con passkey"); "app-login" -> s.tr("Accesso dell'app dal browser"); "recovery-login" -> s.tr("Accesso con un codice di recupero"); "registered" -> s.tr("Utente creato"); "wrong-password" -> s.tr("Password sbagliata")
        "wrong-code-once" -> s.tr("Password giusta, codice sbagliato"); "wrong-code" -> s.tr("Password giusta, codice sbagliato più volte"); "login-blocked" -> s.tr("Troppi tentativi: accesso bloccato per un po'"); "password-changed" -> s.tr("Password cambiata"); "sessions-closed" -> s.tr("Altri dispositivi scollegati"); "2fa-on" -> s.tr("Verifica in due passaggi attivata"); "2fa-off" -> s.tr("Verifica in due passaggi disattivata")
        "passkey-added" -> s.tr("Passkey aggiunta"); "passkey-removed" -> s.tr("Passkey tolta"); "assistant-added" -> s.tr("Assistente collegato"); "assistant-removed" -> s.tr("Assistente scollegato"); "user-invited" -> s.tr("Invito creato"); "user-joined" -> s.tr("Un invitato si è iscritto"); "user-deleted" -> s.tr("Utente eliminato"); "access-link-made" -> s.tr("Collegamento di rientro creato"); "access-link" -> s.tr("Chi gestisce il server ha creato un collegamento per farti rientrare")
        "reset" -> s.tr("Accesso reimpostato dal server"); else -> k
    }
    private fun eventi(tutti: Boolean = false): Unit = carica(attivita, s.tr("Attività recente"), { Api.lista(s, "/api/security-events") }) { l ->
        titolo(attivita, s.tr("Attività recente"), s.tr("Accessi e modifiche alla sicurezza. Se una riga non ti torna, cambia la password: scollega tutti gli altri."))
        if (l.isEmpty()) attivita.addView(v.spiega(s.tr("Ancora niente.")))
        else attivita.addView(v.lista((if (tutti) l else l.take(6)).map { e -> voce(evento(e.optString("kind")) + (e.str("detail")?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""), listOfNotNull(Quando.corta(s, istante(e.str("at"))), e.str("userAgent")?.takeIf { it.isNotEmpty() }?.let(::nome), e.str("ip")?.takeIf { it.isNotEmpty() }).joinToString(" · "), e.optBoolean("failed")) }))
        if (!tutti && l.size > 6) attivita.addView(v.bottone(s.tr("Mostra tutto"), false, alto = 42) { eventi(true) }.apply { layoutParams = posto(GIUSTO) })
    }

    private fun cambiaPassword(): View {
        val ora = parola(s.tr("Password attuale")); val nuova = parola(s.tr("Password nuova (almeno {0} caratteri)", 8), true); val ancora = parola(s.tr("Ripeti la password nuova"), true)
        return v.scheda(v.etichetta(s.tr("Cambia password")), ora, nuova, ancora, v.bottone(s.tr("Cambia password"), false) {
            if (nuova.text.toString() != ancora.text.toString()) s.avviso(s.tr("Le due password nuove non coincidono"))
            else { s.nascondiTastiera(); s.fai({ Api.testo(s, "PUT", "/api/password", JSONObject().put("current", ora.text.toString()).put("next", nuova.text.toString())) }) { for (x in listOf(ora, nuova, ancora)) x.setText(""); leggi(); s.avviso(s.tr("Password cambiata. Gli altri dispositivi, gli assistenti e le passkey sono stati scollegati.")) } }
        }.apply { layoutParams = posto(GIUSTO) })
    }
}

/** Gli assistenti (Claude e altri) che possono usare Posta, ognuno con i suoi permessi: come web/src/components/AssistantSettings.tsx. */
internal class Assistenti(private val s: Schermata, private val corpo: LinearLayout) {
    private val v = s.v
    private val permessi = listOf(Triple("mail:read", s.tr("Leggere la posta"), null), Triple("mail:organize", s.tr("Riordinarla"), s.tr("segna, archivia, sposta, cestina; mai elimina per sempre")), Triple("mail:draft", s.tr("Preparare bozze"), s.tr("le rileggi e le spedisci tu")),
        Triple("mail:send", s.tr("Spedire da solo"), s.tr("ricevi un avviso e hai un minuto per fermarlo")), Triple("calendar:read", s.tr("Leggere i calendari"), null), Triple("calendar:write", s.tr("Creare e cambiare eventi"), null))
    private val chi = v.scheda(); private val fatti = v.scheda().apply { visibility = View.GONE }
    init {
        corpo.addView(v.spiega(s.tr("Un assistente come Claude può leggere la tua posta e i calendari, solo con i permessi che scegli tu. Quello che legge arriva a chi lo gestisce: per Claude, ad Anthropic.")).apply { layoutParams = posto(lato = v.dp(8), sotto = v.dp(12)) })
        corpo.addView(chi); corpo.addView(fatti); chi.addView(v.gira()); leggi()
    }
    private fun nome(id: String) = Posta.caselle.find { it.id == id }?.nome ?: s.tr("casella tolta")
    private fun leggi() {
        s.fai({ Api.ogg(s, "GET", "/api/assistants") }, { chi.removeAllViews(); chi.addView(v.testo(Api.spiega(s, it), 14, colore = v.col.pericolo)) }) { j ->
            chi.removeAllViews(); val url = j.optString("url")
            for ((i, t) in j.optJSONArray("tokens").oggetti().withIndex()) {
                if (i > 0) chi.addView(v.linea().apply { layoutParams = posto(PIENO, 1, sopra = v.dp(12), sotto = v.dp(12)) })
                val scade = t.str("expiresAt")?.let(::istante); val caselle = t.optJSONArray("accounts")
                chi.addView(v.testo(t.optString("name"), 16.5, true)); chi.addView(v.spiega(t.optJSONArray("scopes").stringhe().mapNotNull { k -> permessi.find { it.first == k }?.second }.joinToString(" · ")))
                chi.addView(v.spiega(listOf(caselle?.stringhe()?.joinToString(", ", transform = ::nome) ?: s.tr("Tutte le caselle"), if (scade == null) s.tr("senza scadenza") else if (scade < System.currentTimeMillis()) s.tr("scaduta") else s.tr("scade il {0}", Quando.forma(s, "dMMMyyyy", scade)),
                    t.str("lastUsed")?.let { s.tr("usata {0} da {1}", Quando.corta(s, istante(it)), t.optString("lastIp")) } ?: s.tr("mai usata")).joinToString(" · ")))
                chi.addView(v.bottone(s.tr("Scollega"), false, rosso = true, alto = 40) { s.chiedi(s.tr("Scollega"), s.tr("Scollegare {0}?", t.optString("name")), s.tr("Scollega"), true) { s.fai({ Api.testo(s, "DELETE", "/api/assistants/" + Api.q(t.optString("id"))) }) { leggi() } } }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(10)) })
            }
            chi.addView(v.bottone(s.tr("Collega un assistente"), icona = R.drawable.i_assistente) { nuovo(url) }.apply { layoutParams = posto(GIUSTO, sopra = if (chi.childCount > 0) v.dp(16) else 0) })
        }
        s.fai({ Api.lista(s, "/api/assistants/activity") }, {}) { registro(it, false) }
    }
    private fun nuovo(url: String) {
        val f = Foglio(s, s.tr("Collega un assistente"), intero = true); val scelti = linkedSetOf("mail:read", "mail:draft", "calendar:read"); val caselle = Posta.caselle.mapTo(LinkedHashSet()) { it.id }; var tutte = true; var giorni: Int? = 90
        val nome = v.campo("", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS).apply { setText("Claude"); isSingleLine = true; contentDescription = s.tr("Nome") }
        val attento = v.testo(s.tr("Attenzione: una mail scritta apposta può provare a dare ordini all'assistente. Con questo permesso potrebbe spedire a tuo nome. Le bozze sono più sicure."), 14, colore = v.col.pericolo).apply { visibility = View.GONE }
        f.corpo.addView(v.scheda(v.etichetta(s.tr("Nome")), nome))
        f.corpo.addView(v.scheda(v.etichetta(s.tr("Può"))).apply { for ((k, n, nota) in permessi) { addView(v.scelta(n, k in scelti) { si -> if (si) scelti += k else scelti -= k; if (k == "mail:send") attento.visibility = if (si) View.VISIBLE else View.GONE }); if (nota != null) addView(v.spiega(nota).apply { layoutParams = posto(sotto = v.dp(6)) }) }; addView(attento) })
        if (Posta.caselle.size > 1) f.corpo.addView(v.scheda(v.etichetta(s.tr("Caselle"))).apply {
            val una = v.colonna(0).apply { visibility = View.GONE }; for (c in Posta.caselle) una.addView(v.scelta(c.nome, true) { si -> if (si) caselle += c.id else caselle -= c.id })
            addView(v.scelta(s.tr("Tutte, anche quelle che aggiungerai"), true) { tutte = it; una.visibility = if (it) View.GONE else View.VISIBLE }); addView(una) })
        val durate = listOf(30 to s.tr("30 giorni"), 90 to s.tr("3 mesi"), 365 to s.tr("Un anno"), null to s.tr("Senza scadenza"))
        f.corpo.addView(v.scheda(v.etichetta(s.tr("Vale per")), v.tendina(durate[1].second, s.tr("Vale per")) { t -> s.scegli(s.tr("Vale per"), durate.map { (g, n) -> Schermata.Voce(n, scelta = g == giorni) { giorni = g; t.text = n } }) }))
        val p = v.campo(s.tr("La tua password di Posta"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, View.AUTOFILL_HINT_PASSWORD).apply { contentDescription = s.tr("La tua password di Posta") }; f.corpo.addView(v.scheda(p))
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, v.bottone(s.tr("Crea la chiave")) {
            if (scelti.isEmpty() || !tutte && caselle.isEmpty()) { s.avviso(s.tr("Scegli almeno un permesso e una casella.")); return@bottone }
            s.nascondiTastiera()
            val j = JSONObject().put("name", nome.text.toString().trim()).put("scopes", JSONArray(scelti.toList())).put("accounts", if (tutte) JSONObject.NULL else JSONArray(caselle.toList())).put("days", giorni ?: JSONObject.NULL).put("password", p.text.toString())
            s.fai({ Api.ogg(s, "POST", "/api/assistants", j) }) { r -> leggi(); chiave(f, r.optString("token"), url) }
        }); f.apri()
    }
    private fun chiave(f: Foglio, gettone: String, url: String) {
        f.svuota(); f.inCima(); f.primaDiChiudere = { s.avviso(s.tr("Prima copia la chiave, poi tocca “L'ho copiata”.")); true }
        fun copia(t: String) = v.fila(v.testo(t, 14.5).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); layoutParams = posto(0, peso = 1f) }, v.bottone(s.tr("Copia"), false, alto = 40) { s.copia(t) }.apply { layoutParams = posto(GIUSTO).apply { marginStart = v.dp(8) } }).apply { layoutParams = posto(sotto = v.dp(12)) }
        f.corpo.addView(v.scheda(v.testo(s.tr("Fatto. Copia la chiave adesso: non la rivedrai più."), 16, true).apply { layoutParams = posto(sotto = v.dp(10)) }, copia(gettone), v.etichetta(s.tr("Indirizzo")), copia(url),
            v.spiega(s.tr("Su claude.ai: Connettori, «Aggiungi connettore personalizzato», incolla l'indirizzo e scegli «API key» con la chiave. Se non c'è, scegli «No sign-in» e fra le «Request headers» metti {0} con valore {1}, uno spazio e la chiave.", "Authorization", "Bearer"))))
        f.pulsanti(v.bottone(s.tr("L'ho copiata")) { f.chiudi() })
    }
    private fun registro(l: List<JSONObject>, tutti: Boolean) {
        fatti.removeAllViews(); fatti.visibility = if (l.isEmpty()) View.GONE else View.VISIBLE; if (l.isEmpty()) return
        fatti.addView(v.etichetta(s.tr("Che cosa hanno fatto")))
        fatti.addView(v.lista((if (tutti) l else l.take(8)).map { e -> v.colonna(0, v.testo(descrivi(e) + if (e.optInt("times") > 1) " " + s.tr("({0} volte)", e.optInt("times")) else "", 15, colore = if (e.optBoolean("failed")) v.col.pericolo else v.col.testo), v.testo(listOfNotNull(e.str("assistant"), e.str("mailbox")?.takeIf { it.isNotEmpty() }, Quando.corta(s, istante(e.str("at")))).joinToString(" · "), 13, colore = v.col.tenue)) }))
        if (!tutti && l.size > 8) fatti.addView(v.bottone(s.tr("Mostra tutto"), false, alto = 42) { registro(l, true) }.apply { layoutParams = posto(GIUSTO) })
    }
    /** Una riga del registro in parole: "Ha archiviato 3 messaggi". */
    private fun descrivi(e: JSONObject): String {
        val no = e.optBoolean("failed"); val che = e.optString("detail"); val azione = che.substringBefore(':'); val n = che.substringAfter(':', "")
        fun d(si: String, provato: String) = if (no) provato else si
        return when (val k = e.optString("tool")) {
            "list_mailboxes" -> d(s.tr("Ha guardato l'elenco delle caselle"), s.tr("Ha provato a guardare l'elenco delle caselle, senza riuscirci")); "search_messages" -> d(s.tr("Ha cercato messaggi"), s.tr("Ha provato a cercare messaggi, senza riuscirci"))
            "read_message" -> d(s.tr("Ha letto un messaggio"), s.tr("Ha provato a leggere un messaggio, senza riuscirci")); "check_message" -> d(s.tr("Ha controllato un messaggio"), s.tr("Ha provato a controllare un messaggio, senza riuscirci"))
            "update_messages" -> if (no) s.tr("Ha provato a riordinare messaggi, senza riuscirci") else riordino(azione, n)
            "create_draft" -> d(s.tr("Ha preparato una bozza"), s.tr("Ha provato a preparare una bozza, senza riuscirci"))
            "send_message" -> d(if (che.isEmpty()) s.tr("Ha messo in uscita un messaggio") else s.tr("Ha messo in uscita un messaggio per {0}", che), s.tr("Ha provato a spedire un messaggio, senza riuscirci"))
            "list_calendars" -> d(s.tr("Ha guardato l'elenco dei calendari"), s.tr("Ha provato a guardare l'elenco dei calendari, senza riuscirci")); "list_events" -> d(s.tr("Ha letto gli eventi"), s.tr("Ha provato a leggere gli eventi, senza riuscirci"))
            "create_event" -> d(s.tr("Ha creato un evento"), s.tr("Ha provato a creare un evento, senza riuscirci")); "update_event" -> d(s.tr("Ha cambiato un evento"), s.tr("Ha provato a cambiare un evento, senza riuscirci")); "delete_event" -> d(s.tr("Ha eliminato un evento"), s.tr("Ha provato a eliminare un evento, senza riuscirci"))
            else -> d(k, s.tr("Ha provato a usare {0}, senza riuscirci", k))
        }
    }
    private fun riordino(azione: String, n: String) = when (azione) {
        "mark_read" -> if (n == "1") s.tr("Ha segnato letto un messaggio") else s.tr("Ha segnato letti {0} messaggi", n); "mark_unread" -> if (n == "1") s.tr("Ha segnato da leggere un messaggio") else s.tr("Ha segnato da leggere {0} messaggi", n)
        "star" -> if (n == "1") s.tr("Ha contrassegnato un messaggio") else s.tr("Ha contrassegnato {0} messaggi", n); "unstar" -> if (n == "1") s.tr("Ha tolto il contrassegno a un messaggio") else s.tr("Ha tolto il contrassegno a {0} messaggi", n)
        "archive" -> if (n == "1") s.tr("Ha archiviato un messaggio") else s.tr("Ha archiviato {0} messaggi", n); "trash" -> if (n == "1") s.tr("Ha messo nel cestino un messaggio") else s.tr("Ha messo nel cestino {0} messaggi", n)
        "move" -> if (n == "1") s.tr("Ha spostato un messaggio") else s.tr("Ha spostato {0} messaggi", n); else -> s.tr("Ha riordinato messaggi")
    }
}
