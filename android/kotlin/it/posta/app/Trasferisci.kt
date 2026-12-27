package it.posta.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.*
import android.widget.*
import java.io.IOException
import java.io.InputStream
import org.json.JSONObject

/** Ciò che questo telefono sta mandando o ricevendo. Fuori dalla schermata, che intanto si può chiudere. */
internal object Trasporto {
    @Volatile var carico: Triple<String, Long, Long>? = null
    @Volatile var scarico = false
    /** Com'è finita, se il server non lo sa. */
    @Volatile var errore: String? = null
    @Volatile private var basta = false
    fun ferma() { basta = true }

    /** Manda il file a pezzi e fa partire l'importazione. Se cade la rete riprende da ciò che è arrivato. */
    fun importa(c: Context, nome: String, misura: Long, apri: () -> InputStream, casella: String, cartella: String?, attesa: Long = 1000) {
        carico = Triple(nome, 0, misura); errore = null; basta = false
        var id: String? = null
        try {
            val r = Api.ogg(c, "POST", "/api/import", JSONObject().put("name", nome).put("size", misura)); id = r.getString("id")
            val pezzo = ByteArray(r.getInt("chunk")); var a = 0L
            apri().use { f ->
                while (a < misura) {
                    var n = 0; while (n < pezzo.size) { val k = f.read(pezzo, n, pezzo.size - n); if (k < 0) break; n += k }
                    if (n == 0) throw IOException("file più corto")
                    var male = 0
                    while (true) {
                        if (basta) throw Fermato()
                        try {
                            val arrivati = Api.apri(c, "PUT", "/api/import/$id?at=$a", "application/octet-stream", 120_000) { it.write(pezzo, 0, n) }.inputStream.use { JSONObject(Rete.leggi(it, 65536)).getLong("received") }
                            if (arrivati != a + n) throw IOException("pezzo non arrivato")
                            break
                        } catch (e: IOException) {
                            // Rifiutato per un motivo: riprovare non serve.
                            if (e is Api.Errore && e.stato < 500 || ++male > 6) throw e
                            Thread.sleep(attesa shl male)
                        }
                    }
                    a += n; carico = Triple(nome, a, misura)
                }
            }
            Api.testo(c, "POST", "/api/import/$id", JSONObject().put("accountId", casella).put("folder", cartella ?: JSONObject.NULL)); id = null
        } catch (e: Fermato) {} catch (e: Exception) { errore = Api.spiega(c, e) }
        finally { carico = null; id?.let { try { Api.testo(c, "DELETE", "/api/import/$it") } catch (_: Exception) {} } }
    }
    private class Fermato : IOException()
    /** Direttamente in Download: il file compare solo se è arrivato intero. */
    fun esporta(c: Context, id: String, nome: String, casella: String, cartella: String?): Uri? {
        scarico = true; errore = null
        try {
            return Scaricati.metti(c.contentResolver, nome, "application/zip") { o ->
                // Se perde il collegamento con la casella il server riprova anche per qualche minuto.
                Api.apri(c, "GET", "/api/export?id=$id&accountId=${Api.q(casella)}" + (cartella?.let { "&folder=" + Api.q(it) } ?: ""), tempo = 300_000).inputStream.use { it.copyTo(o, 65536) }
                stato(c, "export")?.let { if (it.optString("state") !in setOf("done", "running")) throw IOException("non finita") }
            }
        } catch (e: Exception) {
            // Se il server sa perché lo dice lui, compreso quando l'ha fermata l'utente.
            val lui = try { stato(c, "export") } catch (_: Exception) { null }
            if (lui == null || lui.optString("state") in setOf("done", "running")) errore = Api.spiega(c, e)
            return null
        } finally { scarico = false }
    }
    private fun stato(c: Context, tipo: String) = Api.lista(c, "/api/transfers").find { it.optString("kind") == tipo }
}

/** Il riquadro delle impostazioni, come web/src/components/TransferSettings.tsx. */
internal class Trasferisci(private val s: Impostazioni) {
    private val v = s.v
    val vista = v.scheda().apply { visibility = View.GONE }
    private var casella = Posta.caselle.firstOrNull()
    private var da: Cartella? = null
    private var verso: Cartella? = null
    private var stati = emptyList<JSONObject>()
    private var disegnato: Any? = null
    private val giro = Runnable { chiedi() }

    init { chiedi() }
    private fun chiedi() {
        Schermata.FILO.removeCallbacks(giro)
        // Un server non ancora aggiornato non ce l'ha.
        s.fai({ Api.lista(s, "/api/transfers") }, { e -> if (e !is Api.Errore && vista.childCount > 0) ancora() }) { l -> stati = l; mostra(); if (Trasporto.carico != null || Trasporto.scarico || l.any(::inCorso)) ancora() }
    }
    private fun ancora() { if (vista.isAttachedToWindow || disegnato == null) { Schermata.FILO.removeCallbacks(giro); Schermata.FILO.postDelayed(giro, 1000) } }
    private fun inCorso(x: JSONObject) = x.optString("state") == "running"
    private fun esito(tipo: String) = stati.find { it.optString("kind") == tipo }
    private fun nome(f: Cartella?, tutte: String) = if (f == null) tutte else if (f.uso != null) s.nomeCartella(f) else f.percorso

    private fun mostra() {
        val c = casella ?: return
        val ora = listOf(stati.map { it.toString() }, Trasporto.carico, Trasporto.scarico, Trasporto.errore, c.id, da?.percorso, verso?.percorso)
        if (ora == disegnato) return
        disegnato = ora; vista.removeAllViews(); vista.visibility = View.VISIBLE
        vista.addView(v.etichetta(s.tr("Importa ed esporta la posta")))
        if (Posta.caselle.size > 1) scelta(c.nome, s.tr("Casella da esportare o in cui importare"), Posta.caselle.map { x -> Schermata.Voce(x.nome, scelta = x.id == c.id, nota = x.email) { casella = x; da = null; verso = null; mostra() } })
        val tutte = s.tr("Tutte le cartelle"); val sue = s.tr("Nelle cartelle indicate dal file"); val cartelle = c.ordinate().filter { it.apribile }
        fun voci(prima: String, scelta: Cartella?, metti: (Cartella?) -> Unit) = listOf(Schermata.Voce(prima, scelta = scelta == null) { metti(null); mostra() }) + cartelle.map { f -> Schermata.Voce(nome(f, ""), scelta = f.percorso == scelta?.percorso) { metti(f); mostra() } }
        scelta(nome(da, tutte), s.tr("Cosa esportare"), voci(tutte, da) { da = it })
        val fuori = esito("export"); val dentro = esito("import")
        if (fuori?.let(::inCorso) != true && !Trasporto.scarico) vista.addView(v.bottone(s.tr("Esporta"), false, R.drawable.i_scarica, alto = 42) { esporta(c) }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(8)) })
        fuori?.let(::riga)
        vista.addView(v.spiega(s.tr("Scarica uno ZIP con un file MBOX per cartella: lo leggono Posta, Thunderbird, Apple Mail e molti altri. Il file non è cifrato: tienilo in un posto sicuro.") + if (Trasporto.scarico) " " + s.tr("Tieni aperta Posta finché non ha finito.") else ""))
        vista.addView(v.linea().apply { layoutParams = posto(PIENO, 1, sopra = v.dp(14), sotto = v.dp(14)) })
        scelta(nome(verso, sue), s.tr("Dove importare"), voci(sue, verso) { verso = it })
        val carico = Trasporto.carico
        if (carico != null) {
            val p = (carico.second * 100 / carico.third.coerceAtLeast(1)).toInt()
            avanza(p, s.tr("Carico {0}: {1}%. Tieni aperta Posta finché non è caricato.", carico.first, p), s.tr("Ferma")) { Trasporto.ferma() }
        } else {
            if (dentro?.let(::inCorso) != true) vista.addView(v.bottone(s.tr("Importa"), false, R.drawable.i_carica, alto = 42) { s.scegliDocumento { importa(c, it) } }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(8)) })
            dentro?.let(::riga)
        }
        Trasporto.errore?.let { vista.addView(v.testo(it, 14, colore = v.col.pericolo).apply { layoutParams = posto(sopra = v.dp(8)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }) }
        vista.addView(v.spiega(s.tr("Va bene uno ZIP, un MBOX o un EML, anche da Thunderbird o Google Takeout. Le cartelle che mancano vengono create e i messaggi che ci sono già non si ripetono. Una volta caricato il file, puoi chiudere Posta.")))
    }
    private fun scelta(ora: String, nome: String, voci: List<Schermata.Voce>) = vista.addView(v.tendina(ora, nome) { s.scegli(nome, voci) }.apply { layoutParams = posto(sopra = v.dp(4)) })
    private fun avanza(p: Int, testo: String, pulsante: String, fai: () -> Unit) {
        vista.addView(ProgressBar(s, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = p; progressTintList = android.content.res.ColorStateList.valueOf(v.col.accento); layoutParams = posto(sopra = v.dp(8)) })
        conPulsante(testo, false, pulsante, fai)
    }
    private fun conPulsante(testo: String, rosso: Boolean, pulsante: String, fai: () -> Unit) = vista.addView(v.fila(v.testo(testo, 14.5, colore = if (rosso) v.col.pericolo else v.col.testo).apply { layoutParams = posto(0, peso = 1f) }, v.bottone(pulsante, false, nudo = true, alto = 40, fai = fai)).apply { layoutParams = posto(sopra = v.dp(4)) })
    private fun riga(x: JSONObject) {
        val dove = Posta.caselle.find { it.id == x.optString("accountId") }?.takeIf { it.id != casella?.id }?.let { " (${it.nome})" } ?: ""
        val togli = { s.fai({ Api.testo(s, "DELETE", "/api/transfers/" + Api.q(x.getString("id"))) }) { chiedi() } }
        if (inCorso(x)) avanza(x.optInt("percent"), "${x.optInt("percent")}% · " + racconta(s, x) + dove, s.tr("Ferma"), togli) else conPulsante(racconta(s, x) + dove, x.optString("state") == "failed", s.tr("Chiudi"), togli)
    }
    private fun esporta(c: Casella) {
        val id = java.util.UUID.randomUUID().toString(); val nome = Scaricati.nome("Posta-${c.email}-${java.time.LocalDate.now()}.zip"); val x = s.applicationContext; val cartella = da?.percorso
        Trasporto.scarico = true; mostra(); ancora()
        Schermata.FILI.execute { val u = Trasporto.esporta(x, id, nome, c.id, cartella); if (u != null) Schermata.FILO.post { Schermata.dillo(Testi.di(x, "{0} è in Download", nome)) } }
    }
    private fun importa(c: Casella, u: Uri) {
        val x = s.applicationContext; val cartella = verso?.percorso
        s.fai({
            var nome = "posta"; var misura = -1L
            x.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) { nome = it.getString(0) ?: nome; misura = if (it.isNull(1)) -1 else it.getLong(1) } }
            if (misura < 0) misura = x.contentResolver.openFileDescriptor(u, "r")?.use { it.statSize } ?: -1
            nome to misura
        }) { (nome, misura) ->
            if (misura < 0) return@fai s.avviso(s.tr("Non so quanto è grande questo file: scaricalo prima sul telefono."))
            Trasporto.carico = Triple(nome, 0, misura); mostra(); ancora()
            Schermata.FILI.execute { Trasporto.importa(x, nome, misura, { x.contentResolver.openInputStream(u) ?: throw IOException("file") }, c.id, cartella) }
        }
    }
    internal companion object {
        /** Com'è andata, o come sta andando, in una frase. */
        fun racconta(s: Schermata, x: JSONObject): String {
            fun n(k: String) = java.text.NumberFormat.getIntegerInstance(s.resources.configuration.locales[0]).format(x.optLong(k))
            val esporta = x.optString("kind") == "export"
            val conto = listOfNotNull(if (esporta) s.tr("Esportati: {0}", n("done")) else s.tr("Importati: {0}", n("done")), if (!esporta && x.optLong("skipped") > 0) s.tr("già presenti: {0}", n("skipped")) else null, if (x.optLong("failed") > 0) s.tr("non riusciti: {0}", n("failed")) else null).joinToString(", ")
            return when (x.optString("state")) {
                "failed" -> listOfNotNull(x.str("error") ?: s.tr("Non riuscito"), conto.takeIf { x.optLong("done") + x.optLong("skipped") > 0 }).joinToString(" ")
                "cancelled" -> (if (esporta) s.tr("Esportazione fermata.") else s.tr("Importazione fermata.")) + " " + conto
                else -> conto
            }
        }
    }
}
