package it.posta.app

import android.net.Uri
import android.widget.LinearLayout
import org.json.JSONObject

/** Uploading in pieces, as web/src/bigFiles.ts: no Android here, so it can be tested. */
internal object Carico {
    class Fermato : Exception()
    /** What the server answers: where to go on from, and the link when it's all there. */
    class Punto(val dopo: Long, val link: String?)
    /** The connection or the service is momentarily missing: worth another try. */
    fun passeggero(e: Exception) = when (e) { is Api.Uscito -> false; is Api.Errore -> e.stato in listOf(408, 503, 504); else -> e is java.io.IOException }
    fun manda(misura: Long, pezzo: Int, fermo: () -> Boolean, fatti: (Long) -> Unit, aspetta: (Long) -> Unit, blocco: Exception, uno: (Long, Int) -> Punto): String {
        var da = 0L; var cadute = 0
        while (true) {
            if (fermo()) throw Fermato()
            val p = try { uno(da, minOf(pezzo.toLong(), misura - da).toInt()) } catch (e: Exception) {
                if (fermo()) throw Fermato()
                if (!passeggero(e) || ++cadute > 5) throw e
                aspetta(1000L * cadute); continue
            }
            if (p.link != null) return p.link
            if (p.dopo > da) cadute = 0 else if (++cadute > 5) throw blocco
            da = p.dopo.coerceIn(0, misura); fatti(da)
        }
    }
}

/** Files that don't fit in a message go to the user's own Google Drive or OneDrive, and the message carries a link. */
internal class Grandi(private val s: Schermata) {
    class File(val uri: Uri, val nome: String, val tipo: String, val misura: Long)
    class Link(val id: String, val url: String, val nome: String, val misura: Long, val disco: String)
    private val v = s.v

    /** An older server doesn't have the page: then only the reason is said, as before. */
    fun proponi(files: List<File>, motivo: String, email: String, fatto: (List<Link>) -> Unit) =
        s.fai({ Api.ogg(s, "GET", "/api/drives") }, { s.avviso(motivo) }) { mostra(it, files, motivo, email, fatto) }

    private fun mostra(d: JSONObject, files: List<File>, motivo: String, email: String, fatto: (List<Link>) -> Unit) {
        val miei = d.optJSONArray("drives").oggetti(); val altri = d.optJSONArray("available").stringhe().filter { it in DISCHI }
        if (miei.isEmpty() && altri.isEmpty()) return s.avviso(motivo)
        val f = Foglio(s, s.tr(if (files.size == 1) "Il file è troppo grande per la mail" else "I file sono troppo grandi per la mail"))
        f.corpo.addView(v.testo(motivo, 15, colore = v.col.testo2))
        if (miei.isEmpty()) {
            f.corpo.addView(v.testo(s.tr("Puoi caricarlo nel tuo spazio e mandare un link. Prima collega il servizio che usi:"), 15).apply { layoutParams = posto(sopra = v.dp(12), sotto = v.dp(8)) })
            f.corpo.addView(collega(f, altri, email) { f.chiudi(); proponi(files, motivo, email, fatto) })
            f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }); f.apri(); return
        }
        var scelto = miei[0]
        val spiega = v.testo("", 15)
        val dove = v.testo("", 14, colore = v.col.tenue).apply { layoutParams = posto(sopra = v.dp(12)) }
        fun scrivi() {
            val n = nome(scelto)
            spiega.text = listOf(s.tr("Chi riceve troverà nella mail un link per scaricare da {0}, non un allegato.", n), s.tr("Chiunque abbia il link può aprire il file, ma non cambiarlo."), s.tr("Il file occupa il tuo spazio e resta lì finché non lo elimini.")).joinToString("\n") { "• $it" }
            dove.text = n + " · " + scelto.optString("email")
        }
        scrivi()
        f.corpo.addView(spiega.apply { setLineSpacing(0f, 1.15f); layoutParams = posto(sopra = v.dp(12)) }); f.corpo.addView(dove)
        if (miei.size > 1) f.corpo.addView(v.bottone(s.tr("Cambia"), false, alto = 40) { s.scegli(s.tr("Dove caricarli"), miei.map { x -> Schermata.Voce(nome(x) + " · " + x.optString("email"), if (x.optString("kind") == "google") R.drawable.i_google else R.drawable.i_microsoft, x === scelto) { scelto = x; scrivi() } }) }.apply { layoutParams = posto(sopra = v.dp(8)) })
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, v.bottone(s.tr("Carica e metti il link")) { f.chiudi(); carica(scelto, files, fatto) })
        f.apri()
    }

    private fun carica(disco: JSONObject, files: List<File>, fatto: (List<Link>) -> Unit) {
        val totale = files.sumOf { it.misura }.coerceAtLeast(1); val n = nome(disco)
        val fermo = java.util.concurrent.atomic.AtomicBoolean()
        val f = Foglio(s, s.tr("Caricamento"))
        val barra = android.widget.ProgressBar(s, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(v.col.accento) }
        val scritta = v.testo("", 14, colore = v.col.testo2)
        fun segna(x: Long) { barra.progress = (x * 1000 / totale).toInt(); scritta.text = s.tr("Carico su {0}: {1}% di {2}", n, x * 100 / totale, Peso.mega(totale)) }
        segna(0); f.corpo.addView(barra); f.corpo.addView(scritta)
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() })
        // Closing it, in any way, stops the upload.
        var finito = false
        f.chiuso = { if (!finito) fermo.set(true) }
        f.apri()
        val blocco = java.io.IOException(s.tr("Il caricamento non va avanti: riprova più tardi."))
        val c = s.applicationContext
        s.fai({
            val pronti = ArrayList<Link>(); var prima = 0L
            try {
                for (x in files) {
                    val r = Api.ogg(c, "POST", "/api/uploads", JSONObject().put("driveId", disco.optString("id")).put("name", x.nome).put("type", x.tipo).put("size", x.misura), 60_000)
                    val id = r.getString("id"); val gia = prima
                    try { Lettore(c, x.uri).use { l ->
                        val url = Carico.manda(x.misura, r.getInt("chunk"), { fermo.get() || s.isDestroyed }, { k -> Schermata.FILO.post { segna(gia + k) } }, Thread::sleep, blocco) { da, quanti ->
                            val b = l.pezzo(da, quanti)
                            val p = Api.apri(c, "PUT", "/api/uploads/" + Api.q(id) + "?from=$da", "application/octet-stream", 600_000) { o -> o.write(b) }.inputStream.use { JSONObject(Rete.leggi(it, 65536)) }
                            Carico.Punto(p.getLong("next"), p.str("url"))
                        }
                        pronti += Link(id, url, x.nome, x.misura, n)
                    } } catch (e: Exception) { butta(c, id); throw e }
                    prima += x.misura; val ora = prima; Schermata.FILO.post { segna(ora) }
                }
                if (fermo.get()) throw Carico.Fermato()
                pronti
            } catch (e: Exception) { pronti.forEach { butta(c, it.id) }; throw e }
        }, { e -> finito = true; f.chiudi(); if (e !is Carico.Fermato) s.sbaglio(e) }) { finito = true; f.chiudi(); if (fermo.get()) it.forEach { x -> togli(c, x.id) } else fatto(it) }
    }

    /** In the settings: the connected spaces, and connecting others. */
    fun impostazioni(): LinearLayout {
        val c = v.scheda().apply { visibility = android.view.View.GONE }
        fun disegna(d: JSONObject) {
            val miei = d.optJSONArray("drives").oggetti(); val altri = d.optJSONArray("available").stringhe().filter { it in DISCHI }
            c.removeAllViews(); c.visibility = if (miei.isEmpty() && altri.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
            c.addView(v.etichetta(s.tr("File troppo grandi per una mail")))
            if (miei.isNotEmpty()) c.addView(v.lista(miei.map { x -> v.fila(v.testo(nome(x) + " · " + x.optString("email"), 15.5, righe = 1).apply { layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_chiudi, s.tr("Scollega"), dentro = 17) {
                s.chiedi(s.tr("Scollegare {0}?", nome(x)), s.tr("I file già caricati e i loro link restano."), s.tr("Scollega"), true) { s.fai({ Api.ogg(s, "DELETE", "/api/drives/" + Api.q(x.optString("id"))) }) { disegna(it) } }
            }) }))
            for (chi in altri) c.addView(v.bottone(s.tr("Collega {0}", DISCHI.getValue(chi)), false, if (chi == "google") R.drawable.i_google else R.drawable.i_microsoft) { val f = Foglio(s, s.tr("Collega {0}", DISCHI.getValue(chi))); f.corpo.addView(collega(f, listOf(chi), "") { f.chiudi(); s.fai({ Api.ogg(s, "GET", "/api/drives") }) { disegna(it) } }); f.apri() }.apply { layoutParams = posto(sopra = v.dp(8)) })
            c.addView(v.spiega(s.tr("Vanno nel tuo spazio e nella mail resta un link di sola lettura. Posta te lo chiede ogni volta, prima di caricare.")))
        }
        // An older server doesn't have them.
        s.fai({ Api.ogg(s, "GET", "/api/drives") }, {}) { disegna(it) }
        return c
    }
    /** Connecting Google Drive alone, from the sign-ins. */
    fun collegaGoogle(fatto: () -> Unit) { val f = Foglio(s, s.tr("Collega {0}", "Google Drive")); f.corpo.addView(collega(f, listOf("google"), "") { f.chiudi(); fatto() }); f.apri() }
    private fun collega(f: Foglio, chi: List<String>, email: String, fatto: () -> Unit) = v.colonna(8).apply {
        fun entra(x: String) { removeAllViews(); addView(DalSito(f, x, { JSONObject().put("email", email).put("displayName", "").put("color", "") }, file = true) { fatto() }.vista) }
        if (chi.size == 1) entra(chi[0]) else for (x in chi) addView(v.bottone(s.tr("Collega {0}", DISCHI.getValue(x)), false, if (x == "google") R.drawable.i_google else R.drawable.i_microsoft) { entra(x) })
    }
    private fun nome(d: JSONObject) = DISCHI[d.optString("kind")] ?: d.optString("kind")

    /** The chosen file from any point: it's read again from the start only when going back. */
    private class Lettore(private val c: android.content.Context, private val u: Uri) : java.io.Closeable {
        private var i: java.io.InputStream? = null; private var qui = 0L
        fun pezzo(da: Long, quanti: Int): ByteArray {
            if (i == null || da < qui) { i?.close(); i = c.contentResolver.openInputStream(u) ?: throw Mancante(); qui = 0 }
            val x = i!!
            while (qui < da) { val n = x.skip(da - qui); if (n > 0) qui += n else if (x.read() < 0) throw Mancante() else qui++ }
            val b = ByteArray(quanti); var n = 0
            while (n < quanti) { val k = x.read(b, n, quanti - n); if (k < 0) throw Mancante(); n += k }
            qui += quanti; return b
        }
        override fun close() { i?.close() }
    }
    /** The file has gone or got shorter meanwhile: trying again is useless. */
    private class Mancante : IllegalStateException("file")
    companion object {
        val DISCHI = mapOf("google" to "Google Drive", "microsoft" to "OneDrive")
        private fun butta(c: android.content.Context, id: String) { try { Api.testo(c, "DELETE", "/api/uploads/" + Api.q(id)) } catch (e: Exception) { } }
        /** Stops an upload, or deletes the file just uploaded. */
        fun togli(c: android.content.Context, id: String) = Schermata.FILI.execute { butta(c, id) }
    }
}
