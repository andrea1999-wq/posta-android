package it.posta.app

import android.content.Context
import android.text.InputType
import android.view.*
import android.widget.*
import java.time.*
import org.json.*

/** An event's form, to create or change it, or just to read it: as web/src/components/EventDialog.tsx. `fonti`: the calendar services, as the server gives them. */
internal class EventForm(private val s: Schermata, private val fonti: List<JSONObject>, private val fatto: (String, LocalDate?) -> Unit) {
    private val v = s.v; private val col = v.col
    private fun senza(t: String) = t.ifBlank { s.tr("(senza titolo)") }
    private fun nome(g: LocalDate, forma: String) = Quando.forma(s, forma, g)
    private fun quando(e: Evento): String {
        val (p, u) = e.giorni; fun h(t: ZonedDateTime) = Quando.ora(s, t.toInstant().toEpochMilli())
        return if (e.intero) (if (p == u) s.tr("Tutto il giorno") else nome(p, "dMMM") + " – " + nome(u, "dMMM")) else if (p == u) h(e.da) + " – " + h(e.a) else nome(p, "dMMM") + " " + h(e.da) + " – " + nome(u, "dMMM") + " " + h(e.a)
    }
    private fun Foglio.pezzo(nome: String, x: View) { corpo.addView(v.etichetta(nome).apply { layoutParams = posto(sopra = v.dp(14), sotto = v.dp(7)) }); corpo.addView(x) }

    /** Whoever was invited by others can't invite in their place. */
    private fun organizza(e: Evento?, fonte: JSONObject?) = e?.organizza == null || (Posta.caselle.map { it.email } + listOfNotNull(fonte?.takeIf { it.optString("kind") == "google" }?.str("user"))).any { it.equals(e.organizza, true) }
    private fun Foglio.risposte(e: Evento, mio: Boolean) {
        if (e.invitati.isEmpty()) return
        pezzo(s.tr("Risposte"), v.lista(e.invitati.map { g ->
            val (icona, detto, tinta) = when (g.stato) { "accepted" -> Triple(R.drawable.i_fatto, s.tr("Ci sarà"), col.successo); "declined" -> Triple(R.drawable.i_chiudi, s.tr("Non ci sarà"), col.pericolo); "tentative" -> Triple(R.drawable.i_forse, s.tr("Forse"), col.notifica); else -> Triple(R.drawable.i_orologio, s.tr("Non ha ancora risposto"), col.tenue) }
            v.fila(v.figura(icona, tinta, 17), v.colonna(0, v.testo(g.vista, 15, righe = 1), v.testo(detto, 13, colore = col.tenue, righe = 1)).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } }).apply { tooltipText = g.indirizzo }
        }))
        if (!mio) corpo.addView(v.spiega(s.tr("Organizza {0}", e.organizza ?: "")))
    }

    fun apri(e: Evento) { val suo = agende(fonti).filter { it.id == e.calendario }; if (e.cambia) modulo(e, Modulo.di(e), suo) else leggere(e, suo.firstOrNull()) }
    fun nuovo(iniziale: Modulo, l: List<Agenda>) = modulo(null, iniziale, l)

    private fun leggere(e: Evento, a: Agenda?) = Foglio(s, senza(e.titolo)).run {
        corpo.addView(v.testo(nome(e.giorni.first, "EEEEdMMMMyyyy").replaceFirstChar { it.uppercase() } + "\n" + quando(e), 16))
        collegamenti(s, e)?.let(corpo::addView)
        if (e.luogo.isNotBlank()) pezzo(s.tr("Luogo"), v.testo(e.luogo, 15.5).apply { setTextIsSelectable(true) })
        if (e.note.isNotBlank()) pezzo(s.tr("Note"), v.testo(e.note, 15.5).apply { setTextIsSelectable(true) })
        risposte(e, organizza(e, null)); corpo.addView(v.spiega(s.tr("{0}: questo calendario si può solo leggere.", a?.nome ?: "")).apply { layoutParams = posto(sopra = v.dp(14)) }); apri()
    }
    private fun modulo(e: Evento?, iniziale: Modulo, l: List<Agenda>) {
        val f = Foglio(s, if (e == null) s.tr("Nuovo evento") else s.tr("Modifica evento"), intero = true, grigio = false)
        var m = iniziale; val serie = e != null && e.siRipete && e.volta == null
        fun fonte() = fonti.find { x -> x.optJSONArray("calendars").oggetti().any { it.optString("id") == m.calendario } }
        val mio = organizza(e, fonte())
        fun nota(t: String) = f.corpo.addView(v.nota(R.drawable.i_info, t, fondo = col.attivo))
        if (serie) nota(s.tr("Fa parte di una serie: le modifiche valgono per tutte le volte."))
        if (e?.volta != null) nota(s.tr("È una volta cambiata a mano: le modifiche valgono solo per questa."))
        if (e != null) collegamenti(s, e)?.let { f.corpo.addView(it.apply { layoutParams = posto(sotto = v.dp(12)) }) }
        if (e != null && mio && e.invitati.isNotEmpty()) nota(s.tr("Se cambi giorno, ora o luogo, gli invitati ricevono un avviso."))
        val frasi = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val nome = v.campo(s.tr("Titolo"), frasi).apply { textSize = 18f; setText(m.titolo); isSingleLine = true }
        f.corpo.addView(nome)
        lateinit var rifai: () -> Unit
        f.corpo.addView(v.scelta(s.tr("Tutto il giorno"), m.intero) { m = m.copy(intero = it, promemoria = if (m.promemoria.isEmpty()) emptyList() else if (it) listOf(900) else promemoria(s)); rifai() }.apply { layoutParams = posto(sopra = v.dp(12)) })
        val date = v.colonna(0); f.corpo.addView(date)
        val luogo = v.campo(s.tr("Luogo"), frasi).apply { setText(m.luogo); isSingleLine = true }; val note = v.campo(s.tr("Note"), frasi or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply { setText(m.note); minLines = 3; gravity = Gravity.TOP }
        fun tasto(t: String, n: String, fai: () -> Unit) = v.testo(t, 15.5, righe = 1).apply { background = v.tocco(v.tondo(col.velo, 14)); gravity = Gravity.CENTER; minHeight = v.dp(46); contentDescription = "$n: $t"; accessibilityDelegate = Vista.PULSANTE; setOnClickListener { s.nascondiTastiera(); fai() } }
        fun oraDi(h: LocalTime) = Quando.ora(s, LocalDate.now().atTime(h).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val ripetizioni = listOfNotNull("" to s.tr("Mai"), if (iniziale.ripeti == "custom") "custom" to s.tr("Come ora (regola particolare)") else null, "daily" to s.tr("Ogni giorno"), "weekly" to s.tr("Ogni settimana"), "monthly" to s.tr("Ogni mese"), "yearly" to s.tr("Ogni anno"))
        fun detto(n: Int) = Modulo.nomePromemoria(n, m.intero) { k, x -> s.tr(k, *x) }
        rifai = {
            date.removeAllViews()
            fun riga(n: String, g: LocalDate, h: LocalTime, conGiorno: (LocalDate) -> Unit, conOra: (LocalTime) -> Unit) {
                date.addView(v.etichetta(n).apply { layoutParams = posto(sopra = v.dp(12), sotto = v.dp(7)) })
                date.addView(v.fila(tasto(nome(g, "EEEdMMMyyyy"), n) { s.scegliGiorno(g) { conGiorno(it); rifai() } }.apply { layoutParams = posto(0, peso = 1.8f) }).apply { if (!m.intero) addView(tasto(oraDi(h), n) { s.scegliOra(h) { conOra(it); rifai() } }, posto(0, peso = 1f).apply { marginStart = v.dp(8) }) })
            }
            riga(s.tr("Inizio"), m.dal, m.alleDa, { m = m.conInizio(it, m.alleDa) }, { m = m.conInizio(m.dal, it) })
            riga(s.tr("Fine"), m.al, m.alleA, { m = m.copy(al = it) }, { m = m.copy(alleA = it) })
            if (e?.volta == null) {
                date.addView(v.etichetta(s.tr("Si ripete")).apply { layoutParams = posto(sopra = v.dp(14), sotto = v.dp(7)) })
                date.addView(v.tendina(ripetizioni.first { it.first == m.ripeti }.second, s.tr("Si ripete")) { s.scegli(s.tr("Si ripete"), ripetizioni.map { (k, n) -> Schermata.Voce(n, scelta = k == m.ripeti) { m = m.copy(ripeti = k, finoAl = if (k.isEmpty()) null else m.finoAl); rifai() } }) })
                if (m.ripeti.isNotEmpty() && m.ripeti != "custom") {
                    date.addView(v.etichetta(s.tr("Fino al (facoltativo)")).apply { layoutParams = posto(sopra = v.dp(14), sotto = v.dp(7)) })
                    date.addView(v.fila(tasto(m.finoAl?.let { nome(it, "dMMMyyyy") } ?: s.tr("Per sempre"), s.tr("Fino al")) { s.scegliGiorno(m.finoAl ?: m.dal.plusMonths(1)) { m = m.copy(finoAl = it); rifai() } }.apply { layoutParams = posto(0, peso = 1f) }).apply { if (m.finoAl != null) addView(v.icona(R.drawable.i_chiudi, s.tr("Togli")) { m = m.copy(finoAl = null); rifai() }) })
                }
                if (serie && m.ripeti.isEmpty()) date.addView(v.testo(s.tr("Resta solo questo appuntamento: le altre volte, anche quelle passate, spariscono."), 13.5, colore = col.pericolo).apply { layoutParams = posto(sopra = v.dp(8)) })
            }
            date.addView(v.etichetta(s.tr("Promemoria")).apply { layoutParams = posto(sopra = v.dp(14), sotto = v.dp(7)) })
            if (m.promemoria.isNotEmpty()) date.addView(v.lista(m.promemoria.map { n -> v.fila(v.figura(R.drawable.i_campana, col.accento, 17), v.testo(detto(n), 15.5, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } }, v.icona(R.drawable.i_chiudi, s.tr("Togli: {0}", detto(n)), dentro = 17) { m = m.copy(promemoria = m.promemoria - n); rifai() }) }))
            if (m.promemoria.size < Modulo.MASSIMO) date.addView(v.tendina(if (m.promemoria.isEmpty()) s.tr("Nessuno: aggiungine uno…") else s.tr("Aggiungine un altro…"), s.tr("Aggiungi un promemoria")) {
                s.nascondiTastiera(); s.scegli(s.tr("Aggiungi un promemoria"), Modulo.offerti(m.intero).filter { it !in m.promemoria }.map { n -> Schermata.Voce(detto(n), R.drawable.i_campana) { m = m.copy(promemoria = (m.promemoria + n).sorted()); rifai() } }) })
        }
        rifai()
        val invita = v.colonna(0); val chi = s.campoIndirizzi().apply { setText(if (iniziale.invitati.isEmpty()) "" else iniziale.invitati + ", "); hint = "anna@example.com"; contentDescription = s.tr("Invita"); background = v.tondo(col.velo, 14); setPadding(v.dp(14), v.dp(12), v.dp(14), v.dp(12)); minimumHeight = v.dp(48) }
        val sotto = v.colonna(0)
        fun invitabile(): Boolean { val google = fonte()?.optString("kind") == "google"; return mio && e?.volta == null && (google || Posta.caselle.isNotEmpty()) }
        fun partono() {
            invita.visibility = if (invitabile()) View.VISIBLE else View.GONE; sotto.removeAllViews()
            if (chi.text.isBlank()) return
            if (fonte()?.optString("kind") == "google") sotto.addView(v.spiega(s.tr("Gli inviti li manda Google, dal tuo indirizzo.")))
            else if (e?.invitati.isNullOrEmpty() && Posta.caselle.size > 1) {
                fun ora() = Posta.caselle.find { it.id == m.da } ?: Posta.caselle[0]
                sotto.addView(v.tendina(s.tr("Da {0}", ora().email), s.tr("Gli inviti partono da")) { t -> s.nascondiTastiera(); s.scegli(s.tr("Gli inviti partono da"), Posta.caselle.map { c -> Schermata.Voce(c.email, R.drawable.i_non_letto, c === ora(), tinta = c.colore) { m = m.copy(da = c.id); t.text = s.tr("Da {0}", c.email) } }) }.apply { layoutParams = posto(sopra = v.dp(8)) })
            }
        }
        if (e == null && l.size > 1) f.pezzo(s.tr("Calendario"), v.tendina(l.first { it.id == m.calendario }.nome, s.tr("Calendario")) { t -> s.scegli(s.tr("Calendario"), l.map { a -> Schermata.Voce(a.nome, R.drawable.i_calendario, a.id == m.calendario, tinta = a.colore) { m = m.copy(calendario = a.id); t.text = a.nome; partono() } }) })
        else f.pezzo(s.tr("Calendario"), v.testo(l.firstOrNull()?.nome ?: "", 16))
        f.pezzo(s.tr("Luogo"), luogo)
        invita.addView(v.etichetta(s.tr("Invita")).apply { layoutParams = posto(sopra = v.dp(14), sotto = v.dp(7)) }); invita.addView(chi, posto()); invita.addView(sotto); f.corpo.addView(invita)
        var vuoto = chi.text.isBlank(); chi.quandoCambia { if (it.isBlank() != vuoto) { vuoto = it.isBlank(); partono() } }; partono()
        f.pezzo(s.tr("Note"), note); if (e != null) f.risposte(e, mio)
        fun adesso() = m.copy(titolo = nome.text.toString(), luogo = luogo.text.toString(), note = note.text.toString(), invitati = if (invitabile()) chi.text.toString().trim().trimEnd(',').trim() else iniziale.invitati)
        fun finito(t: String, g: LocalDate? = null) { f.chiudi(); fatto(t, g) }
        lateinit var ok: TextView
        ok = v.bottone(s.tr("Salva")) {
            val x = adesso(); val no = x.errore(if (e == null) null else iniziale)
            if (no != null) s.avviso(s.tr(no)) else {
                ok.isEnabled = false; ok.alpha = .5f; s.nascondiTastiera(); val j = x.json(if (e == null) null else iniziale)
                s.fai({ if (e == null) Api.testo(s, "POST", "/api/events", JSONObject().put("calendarId", x.calendario).put("event", j), 60_000) else Api.testo(s, "PUT", "/api/events", JSONObject().put("target", e.bersaglio()).put("event", j), 60_000) }, { ok.isEnabled = true; ok.alpha = 1f; s.sbaglio(it) }) {
                    if (e == null) ricorda(s, x); finito(if (e == null) s.tr("Evento creato") else s.tr("Evento aggiornato"), x.dal)
                }
            }
        }
        fun via(una: Boolean) = s.fai({ Api.testo(s, "POST", "/api/events/delete", JSONObject().put("target", e!!.bersaglio()).put("single", una).put("tz", ZoneId.systemDefault().id), 60_000) }) { finito(s.tr("Evento eliminato")) }
        if (e == null) f.pulsanti(ok) else f.pulsanti(v.bottone(s.tr("Elimina"), false, rosso = true) {
            if (e.siRipete) s.scegli(s.tr("Eliminare…"), listOf(Schermata.Voce(s.tr("Solo questa volta"), R.drawable.i_elimina, rosso = true) { via(true) }, Schermata.Voce(s.tr("Tutta la serie"), R.drawable.i_ripeti, rosso = true) { via(false) }))
            else s.chiedi(s.tr("Eliminare questo evento?"), senza(e.titolo), s.tr("Elimina"), true) { via(false) }
        }, ok)
        f.primaDiChiudere = { if (adesso() == iniziale) false else { s.chiedi(s.tr("Buttare le modifiche?"), s.tr("Quello che hai cambiato non è salvato."), s.tr("Butta"), true) { f.chiudi() }; true } }
        f.apri()
        if (e == null && iniziale.titolo.isEmpty()) nome.requestFocus()
    }

    companion object {
        fun agende(fonti: List<JSONObject>) = fonti.flatMap { it.optJSONArray("calendars").oggetti().map(::Agenda) }
        /** Where the last event went, or the first one in sight. */
        fun solito(c: Context, l: List<Agenda>): Agenda { val ultimo = Dati.di(c).getString("ultimoCalendario", null); return l.find { it.id == ultimo } ?: l.find { it.siVede } ?: l[0] }
        /** Half an hour before, or as chosen last time. */
        fun promemoria(c: Context): List<Int> = Dati.di(c).getString("promemoria", null)?.split(",")?.mapNotNull { it.toIntOrNull() }?.filter { it in 0..40_320 }?.take(Modulo.MASSIMO) ?: listOf(30)
        private fun ricorda(c: Context, m: Modulo) = Dati.di(c).edit().putString("ultimoCalendario", m.calendario).apply { if (!m.intero) putString("promemoria", m.promemoria.joinToString(",")) }.apply()

        /** Into the online meeting, or to the place on a map: null if there is neither. */
        fun collegamenti(s: Schermata, e: Evento): View? {
            val v = s.v; val luogo = Giorni.luogo(e.luogo); if (e.riunione == null && luogo == null) return null
            return v.fila().apply {
                layoutParams = posto(sopra = v.dp(10))
                e.riunione?.let { u -> addView(v.bottone(s.tr("Partecipa"), icona = R.drawable.i_video, alto = 42) { s.apriNelBrowser(u) }, posto(GIUSTO).apply { marginEnd = v.dp(8) }) }
                if (luogo != null) addView(v.bottone(s.tr("Apri mappa"), false, R.drawable.i_luogo, alto = 42) {
                    // The maps app the user has, whichever it is; without one, the browser.
                    try { s.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(luogo)))) }
                    catch (x: android.content.ActivityNotFoundException) { s.apriNelBrowser("https://www.google.com/maps/search/?api=1&query=" + android.net.Uri.encode(luogo)) }
                }, posto(GIUSTO))
            }
        }
        /** The form filled in with what a message says. */
        fun daMessaggio(s: Schermata, q: Rif) {
            s.avviso(s.tr("Cerco giorno e ora nel messaggio…"))
            s.fai({ Api.lista(s, "/api/calendars") to Api.ogg(s, "GET", "/api/message/event?${q.chiesta}&tz=" + Api.q(ZoneId.systemDefault().id), tempo = 75_000) }) { (fonti, p) ->
                val l = agende(fonti).filter { it.scrive }
                if (l.isEmpty()) s.avviso(s.tr("Per creare un appuntamento collega prima un calendario in cui si può scrivere.")) else EventForm(s, fonti) { t, _ -> s.avviso(t) }.nuovo(Modulo.proposto(p, solito(s, l).id, LocalDateTime.now(), promemoria(s)), l)
            }
        }
    }
}
