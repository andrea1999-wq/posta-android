package it.posta.app

import org.json.*

/** Le azioni sui messaggi: si vedono subito, e se il server dice di no si torna com'era. */
internal object Azioni {
    /** Finché il server non ha risposto, un elenco appena letto potrebbe essere vecchio: non si applica. */
    var inCorso = 0; private set
    /** Cresce a ogni azione: una lettura cominciata prima non conta più. */
    var giro = 0; private set

    private fun manda(s: Schermata, rif: List<Rif>, azione: JSONObject, subito: (Messaggio) -> Messaggio?, detto: String?) {
        if (rif.isEmpty()) return
        val prima = Posta.messaggi; val dove = Posta.dove; val quali = rif.toHashSet()
        fun cambia(l: List<Messaggio>) = l.mapNotNull { if (it.rif in quali) subito(it) else it }
        Posta.messaggi = cambia(prima); Posta.altri = cambia(Posta.altri)
        val c = s.applicationContext
        inCorso++; giro++
        Schermata.FILI.execute {
            val r = try { Result.success(Api.ogg(c, "POST", "/api/messages/actions", JSONObject().put("messages", JSONArray(rif.map { it.json() })).put("action", azione), 60_000)) } catch (e: Exception) { Result.failure(e) }
            Schermata.FILO.post {
                inCorso--
                r.onSuccess { j ->
                    val via = prima.filter { it.rif in quali && subito(it) == null }.map { it.rif }; if (via.isNotEmpty()) Schermata.FILI.execute { Scorta.togli(c, via) }
                    if (detto != null) { val u = j.optJSONArray("undo").oggetti(); if (u.isEmpty()) Schermata.dillo(detto) else Schermata.dillo(detto, Testi.di(c, "Annulla")) { annulla(it, u) } }
                }.onFailure { e ->
                    if (e is Api.Uscito) { Schermata.novita(); return@onFailure }
                    Schermata.dillo(Api.spiega(c, e as Exception))
                    if (dove != Posta.dove) return@onFailure
                    // Tornano solo i messaggi di questa azione: nel frattempo l'elenco può essere cambiato.
                    val di = prima.filter { it.rif in quali }.associateBy { it.rif }
                    val resto = Posta.messaggi.map { di[it.rif] ?: it }; val gia = resto.mapTo(HashSet()) { it.rif }
                    Posta.messaggi = (resto + di.values.filter { it.rif !in gia }).sortedByDescending { it.data }
                }
                Schermata.novita()
            }
        }
    }
    private fun annulla(s: Schermata, u: List<JSONObject>) = s.fai({
        for (x in u) {
            val v = x.getString("uidValidity"); val uid = x.getJSONArray("uids")
            val m = (0 until uid.length()).map { Rif(x.getString("accountId"), x.getString("folder"), uid.getLong(it), v).json() }
            Api.testo(s, "POST", "/api/messages/actions", JSONObject().put("messages", JSONArray(m)).put("action", JSONObject().put("type", "move").put("destination", x.getString("restoreTo"))), 60_000)
        }
    }) { giro++; Schermata.novita() }

    /** Qualcosa è stato spostato da un'altra parte dell'app: si dice, e si può annullare. */
    fun dopo(s: Schermata, detto: String, undo: List<JSONObject>) { giro++; Schermata.novita(); if (undo.isEmpty()) s.avviso(detto) else s.avviso(detto, s.tr("Annulla")) { annulla(it, undo) } }

    /** Something changed on the server: what is being read now would be old. */
    fun cambiato() { giro++; Schermata.novita() }
    private fun tipo(t: String) = JSONObject().put("type", t)
    private fun uso(r: Riga) = Posta.uso(r.testa.rif.casella, r.testa.rif.cartella)
    private fun List<Riga>.tutti() = flatMap { r -> r.membri.map { it.rif } }
    fun letto(s: Schermata, r: Riga, si: Boolean) = letti(s, listOf(r), si)
    fun letti(s: Schermata, l: List<Riga>, si: Boolean) {
        // "Non letto" riguarda solo l'ultimo: gli altri della conversazione li hai già visti.
        val quali = l.flatMap { r -> if (si) r.membri.filter { !it.letto } else listOf(r.membri.maxBy { it.data }) }
        for (r in l) if (si) Posta.tieni += r.testa.rif else Posta.tieni -= r.testa.rif
        manda(s, quali.map { it.rif }, tipo("seen").put("value", si), { it.copy(letto = si) }, null)
    }
    fun stella(s: Schermata, r: Riga, si: Boolean) = stelle(s, listOf(r), si)
    fun stelle(s: Schermata, l: List<Riga>, si: Boolean) = manda(s, l.flatMap { r -> if (si) listOf(r.testa) else r.membri.filter { it.stella } }.map { it.rif }, tipo("flagged").put("value", si), { it.copy(stella = si) }, null)
    fun archivia(s: Schermata, r: Riga) = archivia(s, listOf(r))
    fun archivia(s: Schermata, l: List<Riga>) = manda(s, l.tutti(), tipo("archive"), { null }, s.tr("Archiviato"))
    fun elimina(s: Schermata, r: Riga) = elimina(s, listOf(r))
    fun elimina(s: Schermata, l: List<Riga>) {
        fun via() = manda(s, l.tutti(), tipo("delete"), { null }, s.tr("Eliminato"))
        if (l.any { uso(it) == "trash" }) s.chiedi(s.tr("Eliminare per sempre?"), s.tr("Il messaggio non si potrà più recuperare."), s.tr("Elimina"), true) { via(); (s as? Lettura)?.finish(); s.ridisegna() } else via()
    }
    fun sposta(s: Schermata, l: List<Riga>, dove: Cartella) = manda(s, l.tutti(), tipo("move").put("destination", dove.percorso), { null }, s.tr("Spostato in {0}", s.nomeCartella(dove)))
    fun posticipa(s: Schermata, l: List<Riga>, quando: Long) = manda(s, l.tutti(), tipo("snooze").put("until", java.time.Instant.ofEpochMilli(quando).toString()), { null }, s.tr("Posticipato a {0}", Quando.torna(s, quando)))
    fun riporta(s: Schermata, r: Riga) = manda(s, r.membri.map { it.rif }, tipo("unsnooze"), { null }, s.tr("Riportato nella posta in arrivo"))

    fun scegliCartella(s: Schermata, l: List<Riga>, dopo: () -> Unit) {
        val r = l.first().testa.rif; val casella = Posta.caselle.find { it.id == r.casella } ?: return
        s.scegli(s.tr("Sposta in…"), casella.ordinate().filter { it.apribile && it.percorso != r.cartella && it.uso != "snoozed" }.map { f -> Schermata.Voce(s.nomeCartella(f), icona(f.uso)) { sposta(s, l, f); dopo() } })
    }
    /** Moves to spam, or back to the inbox. False if the mailbox has no such folder. */
    fun spam(s: Schermata, l: List<Riga>, si: Boolean): Boolean {
        val dove = l.map { r -> Posta.caselle.find { it.id == r.testa.rif.casella }?.cartelle?.find { it.uso == if (si) "junk" else "inbox" } ?: return false }
        l.zip(dove).groupBy({ it.second }, { it.first }).forEach { (f, r) -> sposta(s, r, f) }
        return true
    }
    fun icona(uso: String?) = when (uso) { "inbox" -> R.drawable.i_arrivo; "sent" -> R.drawable.i_invia; "drafts" -> R.drawable.i_bozze; "archive" -> R.drawable.i_archivia; "all" -> R.drawable.i_tutte; "junk" -> R.drawable.i_spam; "trash" -> R.drawable.i_elimina; "flagged" -> R.drawable.i_stella; "snoozed" -> R.drawable.i_sveglia; else -> R.drawable.i_cartella }
    /** Il gruppo della posta smart in cui va un mittente. */
    fun scegliGruppo(s: Schermata, chi: Persona, ora: String?) {
        fun metti(k: String?) = s.fai({ Api.testo(s, "POST", "/api/categories", JSONObject().put("address", chi.indirizzo).put("category", k ?: JSONObject.NULL)) }) { giro++; Schermata.novita(); s.avviso(s.tr("Fatto: vale anche per i prossimi messaggi.")) }
        val c = s.v.col
        s.scegli(s.tr("Metti {0} in", chi.vista), listOf(Schermata.Voce(s.tr("Persone"), R.drawable.i_persone, ora == "person", tinta = c.persona) { metti("person") }, Schermata.Voce(s.tr("Notifiche"), R.drawable.i_campana, ora == "notification", tinta = c.notifica) { metti("notification") },
            Schermata.Voce(s.tr("Newsletter"), R.drawable.i_giornale, ora == "newsletter", tinta = c.giornale) { metti("newsletter") }, Schermata.Voce(s.tr("Decidi da solo"), R.drawable.i_gruppo) { metti(null) }))
    }

    /** Le scelte su una conversazione, col tocco lungo nell'elenco. `dopo` se il messaggio se ne va. */
    fun menu(s: Schermata, r: Riga, scegli: (() -> Unit)?, dopo: () -> Unit) {
        val casella = Posta.caselle.find { it.id == r.testa.rif.casella }; val uso = uso(r); val l = listOf(r)
        val spam = casella?.cartelle?.find { it.uso == "junk" }; val arrivo = casella?.cartelle?.find { it.uso == "inbox" }
        val voci = ArrayList<Schermata.Voce>()
        voci += if (r.letta) Schermata.Voce(s.tr("Segna da leggere"), R.drawable.i_non_letto) { letto(s, r, false); s.ridisegna() } else Schermata.Voce(s.tr("Segna letto"), R.drawable.i_letto) { letto(s, r, true); s.ridisegna() }
        voci += Schermata.Voce(if (r.stella) s.tr("Togli il contrassegno") else s.tr("Contrassegna"), if (r.stella) R.drawable.i_stella_piena else R.drawable.i_stella, tinta = if (r.stella) s.v.col.stella else 0) { stella(s, r, !r.stella); s.ridisegna() }
        if (uso != "archive") voci += Schermata.Voce(s.tr("Archivia"), R.drawable.i_archivia) { archivia(s, r); dopo() }
        voci += if (uso == "snoozed") Schermata.Voce(s.tr("Riporta ora"), R.drawable.i_arrivo) { riporta(s, r); dopo() } else Schermata.Voce(s.tr("Posticipa"), R.drawable.i_sveglia) { quando(s, s.tr("Posticipa")) { posticipa(s, l, it); dopo() } }
        if (casella != null) voci += Schermata.Voce(s.tr("Sposta in…"), R.drawable.i_sposta) { scegliCartella(s, l, dopo) }
        if (uso != "sent" && uso != "drafts" && Posta.argomenti.isNotEmpty()) voci += Schermata.Voce(s.tr("Categoria"), R.drawable.i_categorie) { Argomento.scegli(s, r) }
        r.filo.last().da.firstOrNull()?.takeIf { !Posta.mio(it.indirizzo) }?.let { chi -> voci += Schermata.Voce(s.tr("Gruppo del mittente"), R.drawable.i_gruppo) { scegliGruppo(s, chi, r.gruppo) } }
        if (spam != null && uso != "junk") voci += Schermata.Voce(s.tr("È spam"), R.drawable.i_spam) { sposta(s, l, spam); dopo() }
        if (arrivo != null && uso == "junk") voci += Schermata.Voce(s.tr("Non è spam"), R.drawable.i_arrivo) { sposta(s, l, arrivo); dopo() }
        if (scegli != null) voci += Schermata.Voce(s.tr("Scegli più messaggi"), R.drawable.i_tutti_letti, fai = scegli)
        voci += Schermata.Voce(s.tr("Elimina"), R.drawable.i_elimina, rosso = true) { elimina(s, r); if (uso != "trash") dopo() }
        s.scegli(null, voci)
    }
    /** Le stesse scelte di web/src/snooze.ts, più data e ora libere. */
    fun quando(s: Schermata, titolo: String, fatto: (Long) -> Unit) {
        val z = java.time.ZoneId.systemDefault(); val ora = java.time.ZonedDateTime.now(z)
        fun alle(giorni: Int) = ora.plusDays(giorni.toLong()).withHour(8).withMinute(0).withSecond(0).withNano(0)
        val g = ora.dayOfWeek.value; val voci = ArrayList<Schermata.Voce>()
        fun una(nome: String, t: java.time.ZonedDateTime) { val m = t.toInstant().toEpochMilli(); voci += Schermata.Voce(nome + " · " + Quando.torna(s, m), R.drawable.i_sveglia) { fatto(m) } }
        val tardi = ora.plusHours(3).let { if (it.minute == 0) it else it.plusHours(1).withMinute(0) }.withSecond(0).withNano(0)
        if (tardi.toLocalDate() == ora.toLocalDate() && tardi.hour < 21) una(s.tr("Più tardi oggi"), tardi)
        una(s.tr("Domani mattina"), alle(1))
        if (g in 1..4) una(s.tr("Questo fine settimana"), alle(6 - g))
        if (g != 7) una(s.tr("Lunedì prossimo"), alle(8 - g))
        voci += Schermata.Voce(s.tr("Scegli data e ora"), R.drawable.i_calendario_ora) {
            s.scegliGiorno(ora.toLocalDate().plusDays(1)) { d -> s.scegliOra(java.time.LocalTime.of(8, 0)) { h -> val m = d.atTime(h).atZone(z).toInstant().toEpochMilli(); if (m > System.currentTimeMillis()) fatto(m) else s.avviso(s.tr("Scegli un momento nel futuro")) } }
        }
        s.scegli(titolo, voci)
    }
}
