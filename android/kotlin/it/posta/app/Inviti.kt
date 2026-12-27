package it.posta.app

import android.text.*
import android.text.style.*
import android.widget.LinearLayout
import java.time.*
import org.json.*

/** Gli appuntamenti (.ics) allegati a un messaggio, come web/src/components/Invite.tsx: si aggiungono a un calendario di Posta o si aprono con un'altra app. */
internal class Inviti(private val s: Lettura, private val q: Rif) {
    private val v = s.v
    /** Lo stesso allegato due volte, come fa Google, si mostra una volta sola. */
    private val visti = HashSet<String>()
    private var calendari: List<Agenda> = emptyList()
    private class Dove(val nome: String, val inizio: String, val fine: String, val uguale: Boolean)
    private class Voce(j: JSONObject) {
        val evento = Evento(j.put("calendarId", "")); val annullato = j.optBoolean("cancelled"); val uid: String = j.optString("uid")
        val gia = j.optJSONObject("saved")?.let { Dove(it.optString("calendar"), it.getString("start"), it.getString("end"), it.optBoolean("same")) }
    }
    private enum class Fare { AGGIUNGI, AGGIORNA, TOGLI }

    /** `x`: l'allegato; `strada`: come arrivarci, per il server. */
    fun mostra(x: JSONObject, strada: String, dove: LinearLayout) {
        val posto = v.colonna(0); dove.addView(posto)
        val via = "/api/invite?${q.chiesta}&$strada&tz=" + Api.q(ZoneId.systemDefault().id)
        // Un server più vecchio, o un allegato rovinato: resta l'allegato da scaricare.
        s.fai({ leggi(via) }, {}) { l ->
            if (l.isEmpty() || !visti.add(l.joinToString { it.uid + it.evento.inizio })) return@fai
            disegna(posto, l, x, strada, via)
            s.fai({ Api.lista(s, "/api/calendars").flatMap { it.optJSONArray("calendars").oggetti() }.map(::Agenda).filter { it.scrive } }, {}) { c -> calendari = c; disegna(posto, l, x, strada, via); if (c.isNotEmpty()) cerca(posto, x, strada, via) }
        }
    }
    private fun leggi(via: String) = Api.ogg(s, "GET", via, tempo = 75_000).optJSONArray("events").oggetti().map(::Voce)
    private fun cerca(posto: LinearLayout, x: JSONObject, strada: String, via: String, detto: String? = null) = s.fai({ leggi("$via&saved=1") }, {}) { disegna(posto, it, x, strada, via, detto) }

    private fun nome(g: LocalDate, forma: String) = Quando.forma(s, forma, g)
    private fun quando(e: Evento): String {
        val (p, u) = e.giorni; fun h(t: ZonedDateTime) = Quando.ora(s, t.toInstant().toEpochMilli())
        if (p != u) return if (e.intero) nome(p, "dMMM") + " – " + nome(u, "dMMM") else nome(p, "dMMM") + " " + h(e.da) + " – " + nome(u, "dMMM") + " " + h(e.a)
        return nome(p, "EEEEdMMMMyyyy") + " · " + if (e.intero) s.tr("Tutto il giorno") else if (e.inizio == e.fine) h(e.da) else h(e.da) + " – " + h(e.a)
    }
    private fun disegna(posto: LinearLayout, l: List<Voce>, x: JSONObject, strada: String, via: String, detto: String? = null) {
        val fare = if (l.any { !it.annullato && it.gia == null }) Fare.AGGIUNGI else if (l.any { !it.annullato && it.gia?.uguale == false }) Fare.AGGIORNA else if (l.any { it.annullato && it.gia != null }) Fare.TOGLI else null
        val t = SpannableStringBuilder()
        fun metti(testo: String, vararg stili: Any) { val da = t.length; t.append(testo); stili.forEach { t.setSpan(it, da, t.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } }
        for ((i, e) in l.take(3).withIndex()) {
            if (i > 0) t.append("\n\n")
            metti(e.evento.titolo.ifBlank { s.tr("(senza titolo)") }, *listOfNotNull<Any>(StyleSpan(android.graphics.Typeface.BOLD), RelativeSizeSpan(1.1f), ForegroundColorSpan(v.col.testo), if (e.annullato) StrikethroughSpan() else null).toTypedArray())
            t.append("\n" + quando(e.evento)); if (e.evento.siRipete) t.append(" · " + s.tr("si ripete"))
            if (e.evento.luogo.isNotBlank()) t.append("\n" + e.evento.luogo)
            if (e.annullato) metti("\n" + s.tr("Annullato da chi l'ha mandato."), StyleSpan(android.graphics.Typeface.BOLD))
            else e.gia?.takeIf { !it.uguale }?.let { g -> metti("\n" + s.tr("In {0} è segnato così: {1}", g.nome, quando(Evento(JSONObject().put("calendarId", "").put("start", g.inizio).put("end", g.fine).put("allDay", g.inizio.length == 10)))), StyleSpan(android.graphics.Typeface.BOLD)) }
        }
        if (l.size > 3) t.append("\n\n" + s.tr("e altri {0}", l.size - 3))
        val nomi = l.filter { !it.annullato }.mapNotNull { it.gia?.nome }.distinct()
        (detto ?: if (fare == null && nomi.isNotEmpty()) s.tr("È già in {0}", nomi.joinToString(", ")) else null)?.let { metti("\n✓ $it", StyleSpan(android.graphics.Typeface.BOLD), ForegroundColorSpan(v.col.accento)) }

        val scelto = Posta.preferenze.optString("inviteTarget").takeIf { d -> d == "app" || calendari.any { it.id == d } }
        val pulsanti = ArrayList<android.view.View>()
        fun salva(dove: String, chiesto: Boolean) {
            fun ricorda(): Pair<String, () -> Unit>? = if (chiesto && Posta.preferenze.has("inviteTarget")) s.tr("Fai sempre così") to { Preferenze.cambia(s, "inviteTarget", dove) { s.avviso(s.tr("Fatto. Si cambia nelle impostazioni.")) } } else null
            if (dove == "app") { s.scarica(q, x, strada, true); ricorda()?.let { (n, f) -> s.avviso(s.tr("Aperto con un'altra app"), n) { f() } }; return }
            pulsanti.forEach { it.isEnabled = false; it.alpha = .5f }
            val corpo = JSONObject().put("calendarId", dove).put("message", q.json().put("tz", ZoneId.systemDefault().id).also { m -> strada.split("&").forEach { p -> val (k, valore) = p.split("=", limit = 2); m.put(k, if (k == "index") valore.toInt() else java.net.URLDecoder.decode(valore, "UTF-8")) } })
            s.fai({ Api.ogg(s, "POST", "/api/invite", corpo, tempo = 75_000) }, { e -> pulsanti.forEach { it.isEnabled = true; it.alpha = 1f }; s.sbaglio(e) }) { r ->
                val fatto = s.tr(if (r.optInt("added") > 0) "Aggiunto al calendario" else if (r.optInt("updated") > 0) "Aggiornato nel calendario" else if (r.optInt("removed") > 0) "Tolto dal calendario" else "Nel calendario non c'era: niente da fare")
                val r1 = ricorda(); if (r1 == null) s.avviso(fatto) else s.avviso(fatto, r1.first) { r1.second() }
                cerca(posto, x, strada, via, fatto)
            }
        }
        fun chiedi() = s.scegli(s.tr("Dove lo metto?"), calendari.map { a -> Schermata.Voce(a.nome, R.drawable.i_calendario, tinta = a.colore) { salva(a.id, true) } } + Schermata.Voce(s.tr("Un'altra app"), R.drawable.i_collega) { salva("app", true) })
        when (fare) {
            Fare.AGGIUNGI -> {
                val app = scelto == "app" || calendari.isEmpty()
                pulsanti += v.bottone(if (app) s.tr("Apri con un'altra app") else s.tr("Aggiungi al calendario"), icona = if (app) R.drawable.i_collega else R.drawable.i_calendario_piu, alto = 42) { if (app) salva("app", false) else if (scelto != null) salva(scelto, false) else chiedi() }
                if (scelto != null && calendari.isNotEmpty()) pulsanti += v.bottone(s.tr("Scegli dove"), false, nudo = true, alto = 40) { chiedi() }
            }
            Fare.AGGIORNA -> pulsanti += v.bottone(s.tr("Aggiorna nel calendario"), icona = R.drawable.i_calendario_piu, alto = 42) { salva("", false) }
            Fare.TOGLI -> pulsanti += v.bottone(s.tr("Togli dal calendario"), icona = R.drawable.i_calendario, alto = 42) { salva("", false) }
            null -> {}
        }
        posto.removeAllViews(); posto.addView(v.nota(R.drawable.i_calendario, t, *pulsanti.toTypedArray()))
    }
    companion object {
        /** Come sul server (calendar.rs). */
        fun eIcs(x: JSONObject) = x.optString("mimeType") in listOf("text/calendar", "application/ics") || x.optString("filename").endsWith(".ics", true)
        const val MASSIMO = 5
    }
}
