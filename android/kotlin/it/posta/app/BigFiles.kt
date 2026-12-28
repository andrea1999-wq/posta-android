package it.posta.app

import android.net.Uri
import android.widget.LinearLayout
import org.json.JSONObject

/** Uploading in pieces, as web/src/bigFiles.ts: no Android here, so it can be tested. */
internal object Caricamento {
    class Fermato : Exception()
    /** What the server answers: where to go on from, and the link when it's all there. */
    class Punto(val dopo: Long, val collegamento: String?)
    /** The connection or the service is momentarily missing: worth another try. */
    fun passeggero(e: Exception) = when (e) { is Api.Uscito -> false; is Api.Errore -> e.stato in listOf(408, 503, 504); else -> e is java.io.IOException }
    fun manda(misura: Long, pezzo: Int, ferma: () -> Boolean, avanti: (Long) -> Unit, attendi: (Long) -> Unit, blocco: Exception, uno: (Long, Int) -> Punto): String {
        var from = 0L; var cadute = 0
        while (true) {
            if (ferma()) throw Fermato()
            val p = try { uno(from, minOf(pezzo.toLong(), misura - from).toInt()) } catch (e: Exception) {
                if (ferma()) throw Fermato()
                if (!passeggero(e) || ++cadute > 5) throw e
                attendi(1000L * cadute); continue
            }
            if (p.collegamento != null) return p.collegamento
            if (p.dopo > from) cadute = 0 else if (++cadute > 5) throw blocco
            from = p.dopo.coerceIn(0, misura); avanti(from)
        }
    }
}

/** Files that don't fit in a message go to the user's own Google Drive or OneDrive, and the message carries a link. */
internal class FileGrandi(private val s: Schermata) {
    class File(val uri: Uri, val nome: String, val tipo: String, val misura: Long)
    class Link(val id: String, val url: String, val nome: String, val misura: Long, val spazio: String)
    private val v = s.v

    /** An older server doesn't have the page: then only the reason is said, as before. */
    fun proponi(file: List<File>, motivo: String, email: String, fatto: (List<Link>) -> Unit) =
        s.fai({ Api.ogg(s, "GET", "/api/drives") }, { s.avviso(motivo) }) { mostra(it, file, motivo, email, fatto) }

    private fun mostra(d: JSONObject, file: List<File>, motivo: String, email: String, fatto: (List<Link>) -> Unit) {
        val mio = d.optJSONArray("drives").oggetti(); val altri = d.optJSONArray("available").stringhe().filter { it in SPAZI }
        if (mio.isEmpty() && altri.isEmpty()) return s.avviso(motivo)
        val f = Foglio(s, s.tr(if (file.size == 1) "Il file è troppo grande per la mail" else "I file sono troppo grandi per la mail"))
        f.corpo.addView(v.testo(motivo, 15, colore = v.col.testo2))
        if (mio.isEmpty()) {
            f.corpo.addView(v.testo(s.tr("Puoi caricarlo nel tuo spazio e mandare un link. Prima collega il servizio che usi:"), 15).apply { layoutParams = posto(sopra = v.dp(12), sotto = v.dp(8)) })
            f.corpo.addView(collega(f, altri, email) { f.chiudi(); proponi(file, motivo, email, fatto) })
            f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }); f.apri(); return
        }
        var scelto = mio[0]
        val spiega = v.testo("", 15)
        val posizione = v.testo("", 14, colore = v.col.tenue).apply { layoutParams = posto(sopra = v.dp(12)) }
        fun scrivi() {
            val n = nome(scelto)
            spiega.text = listOf(s.tr("Chi riceve troverà nella mail un link per scaricare da {0}, non un allegato.", n), s.tr("Chiunque abbia il link può aprire il file, ma non cambiarlo."), s.tr("Il file occupa il tuo spazio e resta lì finché non lo elimini.")).joinToString("\n") { "• $it" }
            posizione.text = n + " · " + scelto.optString("email")
        }
        scrivi()
        f.corpo.addView(spiega.apply { setLineSpacing(0f, 1.15f); layoutParams = posto(sopra = v.dp(12)) }); f.corpo.addView(posizione)
        if (mio.size > 1) f.corpo.addView(v.bottone(s.tr("Cambia"), false, alto = 40) { s.scegli(s.tr("Dove caricarli"), mio.map { x -> Schermata.Voce(nome(x) + " · " + x.optString("email"), if (x.optString("kind") == "google") R.drawable.i_google else R.drawable.i_microsoft, x === scelto) { scelto = x; scrivi() } }) }.apply { layoutParams = posto(sopra = v.dp(8)) })
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, v.bottone(s.tr("Carica e metti il link")) { f.chiudi(); carica(scelto, file, fatto) })
        f.apri()
    }

    private fun carica(spazio: JSONObject, file: List<File>, fatto: (List<Link>) -> Unit) {
        val totale = file.sumOf { it.misura }.coerceAtLeast(1); val n = nome(spazio)
        val ferma = java.util.concurrent.atomic.AtomicBoolean()
        val f = Foglio(s, s.tr("Caricamento"))
        val barra = android.widget.ProgressBar(s, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(v.col.accento) }
        val scritta = v.testo("", 14, colore = v.col.testo2)
        fun segna(x: Long) { barra.progress = (x * 1000 / totale).toInt(); scritta.text = s.tr("Carico su {0}: {1}% di {2}", n, x * 100 / totale, Peso.mega(totale)) }
        segna(0); f.corpo.addView(barra); f.corpo.addView(scritta)
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() })
        // Closing it, in any way, stops the upload.
        var finito = false
        f.chiuso = { if (!finito) ferma.set(true) }
        f.apri()
        val blocco = java.io.IOException(s.tr("Il caricamento non va avanti: riprova più tardi."))
        val c = s.applicationContext
        s.fai({
            val pronti = ArrayList<Link>(); var prima = 0L
            try {
                for (x in file) {
                    val r = Api.ogg(c, "POST", "/api/uploads", JSONObject().put("driveId", spazio.optString("id")).put("name", x.nome).put("type", x.tipo).put("size", x.misura), 60_000)
                    val id = r.getString("id"); val gia = prima
                    try { Lettore(c, x.uri).use { l ->
                        val url = Caricamento.manda(x.misura, r.getInt("chunk"), { ferma.get() || s.isDestroyed }, { k -> Schermata.FILO.post { segna(gia + k) } }, Thread::sleep, blocco) { from, quanti ->
                            val b = l.pezzo(from, quanti)
                            val p = Api.apri(c, "PUT", "/api/uploads/" + Api.q(id) + "?from=$from", "application/octet-stream", 600_000) { o -> o.write(b) }.inputStream.use { JSONObject(Rete.leggi(it, 65536)) }
                            Caricamento.Punto(p.getLong("next"), p.str("url"))
                        }
                        pronti += Link(id, url, x.nome, x.misura, n)
                    } } catch (e: Exception) { butta(c, id); throw e }
                    prima += x.misura; val adesso = prima; Schermata.FILO.post { segna(adesso) }
                }
                if (ferma.get()) throw Caricamento.Fermato()
                pronti
            } catch (e: Exception) { pronti.forEach { butta(c, it.id) }; throw e }
        }, { e -> finito = true; f.chiudi(); if (e !is Caricamento.Fermato) s.sbaglio(e) }) { finito = true; f.chiudi(); if (ferma.get()) it.forEach { x -> togli(c, x.id) } else fatto(it) }
    }

    /** In the settings: the connected spaces, and connecting others. */
    fun impostazioni(): LinearLayout {
        val c = v.scheda().apply { visibility = android.view.View.GONE }
        fun ridisegna(d: JSONObject) {
            val mio = d.optJSONArray("drives").oggetti(); val altri = d.optJSONArray("available").stringhe().filter { it in SPAZI }
            c.removeAllViews(); c.visibility = if (mio.isEmpty() && altri.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
            c.addView(v.etichetta(s.tr("File troppo grandi per una mail")))
            if (mio.isNotEmpty()) c.addView(v.lista(mio.map { x -> v.fila(v.testo(nome(x) + " · " + x.optString("email"), 15.5, righe = 1).apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_chiudi, s.tr("Scollega"), dentro = 17) {
                s.chiedi(s.tr("Scollegare {0}?", nome(x)), s.tr("I file già caricati e i loro link restano."), s.tr("Scollega"), true) { s.fai({ Api.ogg(s, "DELETE", "/api/drives/" + Api.q(x.optString("id"))) }) { ridisegna(it) } }
            }) }))
            for (chi in altri) c.addView(v.bottone(s.tr("Collega {0}", SPAZI.getValue(chi)), false, if (chi == "google") R.drawable.i_google else R.drawable.i_microsoft) { val f = Foglio(s, s.tr("Collega {0}", SPAZI.getValue(chi))); f.corpo.addView(collega(f, listOf(chi), "") { f.chiudi(); s.fai({ Api.ogg(s, "GET", "/api/drives") }) { ridisegna(it) } }); f.apri() }.apply { layoutParams = posto(sopra = v.dp(8)) })
            c.addView(v.spiega(s.tr("Vanno nel tuo spazio e nella mail resta un link di sola lettura. Posta te lo chiede ogni volta, prima di caricare.")))
        }
        // An older server doesn't have them.
        s.fai({ Api.ogg(s, "GET", "/api/drives") }, {}) { ridisegna(it) }
        return c
    }
    private fun collega(f: Foglio, chi: List<String>, email: String, fatto: () -> Unit) = v.colonna(8).apply {
        fun entra(x: String) { removeAllViews(); addView(DalSito(f, x, { JSONObject().put("email", email).put("displayName", "").put("color", "") }, file = true) { fatto() }.vista) }
        if (chi.size == 1) entra(chi[0]) else for (x in chi) addView(v.bottone(s.tr("Collega {0}", SPAZI.getValue(x)), false, if (x == "google") R.drawable.i_google else R.drawable.i_microsoft) { entra(x) })
    }
    private fun nome(d: JSONObject) = SPAZI[d.optString("kind")] ?: d.optString("kind")

    /** The chosen file from any point: it's read again from the start only when going back. */
    private class Lettore(private val c: android.content.Context, private val u: Uri) : java.io.Closeable {
        private var i: java.io.InputStream? = null; private var qua = 0L
        fun pezzo(from: Long, quanti: Int): ByteArray {
            if (i == null || from < qua) { i?.close(); i = c.contentResolver.openInputStream(u) ?: throw Mancante(); qua = 0 }
            val x = i!!
            while (qua < from) { val n = x.skip(from - qua); if (n > 0) qua += n else if (x.read() < 0) throw Mancante() else qua++ }
            val b = ByteArray(quanti); var n = 0
            while (n < quanti) { val k = x.read(b, n, quanti - n); if (k < 0) throw Mancante(); n += k }
            qua += quanti; return b
        }
        override fun close() { i?.close() }
    }
    /** The file has gone or got shorter meanwhile: trying again is useless. */
    private class Mancante : IllegalStateException("file")
    companion object {
        val SPAZI = mapOf("google" to "Google Drive", "microsoft" to "OneDrive")
        private fun butta(c: android.content.Context, id: String) { try { Api.testo(c, "DELETE", "/api/uploads/" + Api.q(id)) } catch (e: Exception) { } }
        /** Stops an upload, or deletes the file just uploaded. */
        fun togli(c: android.content.Context, id: String) = Schermata.FILI.execute { butta(c, id) }
    }
}

/** How much attachments can weigh, as web/src/attachmentLimit.ts. */
internal object Peso {
    /** Which of the chosen files fit, in order, with `usati` bytes already taken. Unknown sizes (-1) pass: the server has the last word. */
    fun entra(scelte: List<Long>, usati: Long, limite: Long): List<Boolean> {
        var n = usati
        return scelte.map { p -> (limite < 0 || p < 0 || n + p <= limite).also { if (it && p > 0) n += p } }
    }
    fun mega(n: Long) = String.format(java.util.Locale.getDefault(), "%.1f MB", n / 1048576.0)
}
