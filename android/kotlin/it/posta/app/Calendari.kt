package it.posta.app

import android.text.InputType
import android.view.View
import org.json.*

/** I calendari collegati, e come collegarne altri. */
internal class Calendari(private val s: Schermata, private var fonti: List<JSONObject>, private val cambiati: (List<JSONObject>) -> Unit) {
    private val v = s.v; private val f = Foglio(s, s.tr("Calendari"), intero = true)
    init { if (fonti.isEmpty()) scelta() else elenco(); f.apri() }
    private fun metti(l: List<JSONObject>) { fonti = l; cambiati(l) }
    private fun fai(metodo: String, percorso: String, corpo: JSONObject? = null) = s.fai({ JSONArray(Api.testo(s, metodo, percorso, corpo, 90_000)).oggetti() }) { metti(it); if (it.isEmpty()) f.chiudi() else elenco() }

    private fun elenco() {
        f.svuota(); f.titolo(s.tr("Calendari")); f.primaDiChiudere = { false }
        for (x in fonti) {
            val id = Api.q(x.getString("id")); val tipo = x.optString("kind"); val utente = x.optString("user"); val nome = x.optString("name")
            val dove = (if (tipo == "google") utente else x.optString("host") + if (utente.isEmpty()) "" else " · $utente") + if (tipo == "ics") " · " + s.tr("sola lettura") else ""
            val c = v.scheda(v.fila(v.colonna(0, v.testo(nome, 17, true, righe = 1), v.testo(dove, 13, colore = v.col.tenue, righe = 1)).apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_aggiorna, s.tr("Cerca calendari nuovi"), dentro = 18) { fai("POST", "/api/calendar-sources/$id/refresh") },
                v.icona(R.drawable.i_elimina, s.tr("Scollega"), dentro = 18) { s.chiedi(s.tr("Scollega"), s.tr("Scollegare {0}? Gli eventi restano dove sono, qui non si vedranno più.", nome), s.tr("Scollega"), true) { fai("DELETE", "/api/calendar-sources/$id") } }))
            val l = x.optJSONArray("calendars").oggetti().map(::Agenda)
            if (l.isEmpty()) c.addView(v.spiega(s.tr("Nessun calendario.")))
            for (a in l) c.addView(v.fila(View(s).apply { background = v.tondo(a.colore, 99); layoutParams = posto(v.dp(22), v.dp(22)); contentDescription = s.tr("Colore di {0}", a.nome); setOnClickListener { modifica(a) } }, v.testo(a.nome, 16, righe = 1).apply { layoutParams = posto(0, peso = 1f, lato = v.dp(12)); setOnClickListener { modifica(a) } }).apply {
                if (!a.scrive) addView(v.figura(R.drawable.i_lucchetto, v.col.tenue, 14)); addView(v.scelta("", a.siVede) { si -> salva(a, a.nome, a.dati.optString("color"), si) }.apply { contentDescription = s.tr("Mostra {0}", a.nome); layoutParams = posto(v.dp(62)) }); minimumHeight = v.dp(48)
            })
            f.corpo.addView(c)
        }
        f.corpo.addView(v.spiega(s.tr("Gli eventi restano sul loro servizio: Posta li legge al momento.")).apply { setPadding(v.dp(8), 0, v.dp(8), 0) })
        f.pulsanti(v.bottone(s.tr("Collega un calendario"), icona = R.drawable.i_piu) { scelta() })
    }
    private fun salva(a: Agenda, nome: String, colore: String, si: Boolean) = fai("PUT", "/api/calendars/" + Api.q(a.id), JSONObject().put("name", nome).put("color", colore).put("visible", si))
    private fun modifica(a: Agenda) {
        val g = Foglio(s, a.nome); var tinta = a.dati.optString("color"); val nome = v.campo(s.tr("Nome"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply { setText(a.nome); isSingleLine = true }
        g.corpo.addView(v.etichetta(s.tr("Nome"))); g.corpo.addView(nome); g.corpo.addView(v.etichetta(s.tr("Colore")).apply { layoutParams = posto(sopra = v.dp(16), sotto = v.dp(4)) }); g.corpo.addView(v.colori(s, tinta, emptyList()) { tinta = it })
        g.pulsanti(v.bottone(s.tr("Salva")) { val n = nome.text.toString().trim(); if (n.isNotEmpty()) { g.chiudi(); salva(a, n, tinta, a.siVede) } }); g.apri()
    }

    // ---- collegare ------------------------------------------------------------------------------------

    private class Servizio(val nome: String, val tipo: String, val url: String? = null, val domini: List<String> = emptyList(), val nota: String? = null, val sito: String? = null)
    /** Gli stessi di SERVIZI in web/src/calendar.ts. */
    private val servizi = listOf(
        Servizio("iCloud", "caldav", "https://caldav.icloud.com/", listOf("icloud.com", "me.com", "mac.com"), s.tr("Serve una password specifica per le app, da creare su account.apple.com.")),
        Servizio("Google", "ics", null, listOf("gmail.com", "googlemail.com"), s.tr("Sola lettura. In Google Calendar, dal computer: Impostazioni del calendario, «Integra calendario», copia l’«Indirizzo segreto in formato iCal»."), "google"),
        Servizio(s.tr("Outlook e Microsoft 365"), "ics", null, listOf("outlook.com", "outlook.it", "hotmail.com", "hotmail.it", "live.com", "live.it", "msn.com"), s.tr("Sola lettura. In Outlook sul web: Impostazioni, Calendario, «Calendari condivisi», «Pubblica un calendario», copia il collegamento ICS. L’azienda può averlo disattivato.")),
        Servizio("Yahoo", "caldav", "https://caldav.calendar.yahoo.com/", Fornitori.YAHOO, s.tr("Serve una password per le app.")),
        Servizio("Infomaniak", "caldav", "https://sync.infomaniak.com/", listOf("ik.me", "ikmail.com", "etik.com"), s.tr("Il nome utente e la password per le app sono nella pagina «Sincronizza» del calendario Infomaniak.")),
        Servizio("Nextcloud", "caldav", nota = s.tr("Scrivi l’indirizzo del tuo Nextcloud; serve una password per le app, da Impostazioni, Sicurezza.")),
        Servizio("Fastmail", "caldav", "https://caldav.fastmail.com/dav/calendars", listOf("fastmail.com", "fastmail.fm"), s.tr("Serve una password per le app.")),
        Servizio("GMX", "caldav", "https://caldav.gmx.net/begenda/dav/users/", listOf("gmx.de", "gmx.net", "gmx.at", "gmx.ch")), Servizio("WEB.DE", "caldav", "https://caldav.web.de/begenda/dav/users/", listOf("web.de")),
        Servizio("Posteo", "caldav", "https://posteo.de:8443/", listOf("posteo.de", "posteo.net")), Servizio("Aruba", "caldav", "https://syncdav.aruba.it/"), Servizio("AOL", "caldav", "https://caldav.aol.com/", listOf("aol.com")),
        Servizio(s.tr("Altro CalDAV"), "caldav"), Servizio(s.tr("Indirizzo iCal (.ics)"), "ics", nota = s.tr("Sola lettura: festività, turni, calendari pubblicati.")))

    private fun indietro() { f.primaDiChiudere = { if (fonti.isEmpty()) false else { elenco(); true } } }
    private fun scelta() {
        f.svuota(); f.titolo(s.tr("Collega un calendario")); indietro()
        f.corpo.addView(v.griglia(servizi.map { x -> x.nome to { modulo(x, false) } }, servizi.map { x -> Loghi.pieno(if (x.nome.startsWith("Outlook")) "outlook" else x.nome.lowercase().filter { it.isLetter() }) }))
    }
    private fun modulo(x: Servizio, conIndirizzo: Boolean) {
        f.svuota(); f.titolo(x.nome); f.inCima(); f.primaDiChiudere = { scelta(); true }
        fun suo(a: Casella) = a.email.substringAfter('@').lowercase() in x.domini
        val c = v.scheda(); f.corpo.addView(c)
        if (x.sito != null && x.sito in Posta.accessi && !conIndirizzo) {
            // Si propone un indirizzo solo se non ci sono dubbi su quale.
            val email = Posta.caselle.filter { it.dati.str("oauth") == x.sito || suo(it) }.singleOrNull()?.email ?: ""
            c.addView(DalSito(f, x.sito, { JSONObject().put("email", email).put("displayName", "").put("color", "") }, calendari = true) { a -> if (a != null) s.avviso(a); fai("GET", "/api/calendars") }.vista)
            c.addView(v.bottone(s.tr("Usa l’indirizzo segreto iCal, in sola lettura"), false, nudo = true) { modulo(x, true) }.apply { layoutParams = posto(sopra = v.dp(8)) }); return
        }
        x.nota?.let { c.addView(v.spiega(it).apply { layoutParams = posto(sotto = v.dp(12)) }) }
        if (x.sito != null && x.sito !in Posta.accessi) c.addView(v.spiega(s.tr("Così vedi soltanto gli appuntamenti. Per modificarli serve l’accesso con Google: lo accende chi gestisce questo server, da Impostazioni, Accessi.")).apply { layoutParams = posto(sotto = v.dp(12)) })
        val testo = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val url = v.campo(if (x.tipo == "ics") "https://…/basic.ics" else "https://cloud.example.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); val utente = v.campo(s.tr("Nome utente"), testo).apply { if (x.tipo == "caldav") setText(Posta.caselle.find(::suo)?.email) }
        val parola = v.campo("Password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); val nome = v.campo(x.nome, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        fun giu(n: String, w: View) { c.addView(v.etichetta(n).apply { layoutParams = posto(sopra = v.dp(if (c.childCount == 0) 0 else 12), sotto = v.dp(7)) }); c.addView(w) }
        if (x.url == null) { giu(if (x.tipo == "ics") s.tr("Indirizzo del calendario") else s.tr("Indirizzo del server"), url); if (x.tipo == "ics") c.addView(v.spiega(s.tr("Chi ha questo indirizzo legge il calendario: Posta lo tiene cifrato e non lo mostra più."))) }
        if (x.tipo == "caldav") { giu(s.tr("Nome utente"), utente); giu("Password", parola) }
        giu(s.tr("Nome (facoltativo)"), nome)
        lateinit var ok: android.widget.TextView
        ok = v.bottone(s.tr("Collega")) {
            val ics = x.tipo == "ics"; val j = JSONObject().put("kind", x.tipo).put("name", nome.text.toString().trim().ifEmpty { x.nome }).put("url", x.url ?: url.text.toString().trim()).put("user", if (ics) "" else utente.text.toString().trim()).put("password", if (ics) "" else parola.text.toString())
            ok.isEnabled = false; ok.text = s.tr("Mi collego…"); s.nascondiTastiera()
            s.fai({ JSONArray(Api.testo(s, "POST", "/api/calendar-sources", j, 90_000)).oggetti() }, { ok.isEnabled = true; ok.text = s.tr("Collega"); s.sbaglio(it) }) { metti(it); elenco() }
        }
        f.pulsanti(ok)
    }
}
