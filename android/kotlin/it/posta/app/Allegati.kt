package it.posta.app

import android.content.*
import android.net.Uri
import android.provider.MediaStore
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.View
import java.io.IOException
import org.json.JSONObject

/** The attachments of a message: the rest is downloaded, attached messages (.eml) are read here, also one inside another. */
internal class Allegati(private val s: Schermata, private val q: Rif, private val collegamento: (Uri) -> Unit) {
    private val v = s.v
    /** `radice` hangs from the message itself, `dentro` is the way down from there, as in web/src/api.ts. */
    private fun chiesta(radice: JSONObject, dentro: List<Int>) = q.chiesta + "&" + (radice.str("part")?.let { "part=" + Api.q(it) } ?: "index=${radice.getInt("index")}") + if (dentro.isEmpty()) "" else "&inside=" + dentro.joinToString(".")

    fun riga(x: JSONObject, dentro: List<Int> = emptyList(), radice: JSONObject = x): View {
        val apre = eMessaggio(x.optString("filename"), x.optString("mimeType"))
        val giu = v.icona(R.drawable.i_scarica, s.tr("Scarica"), v.col.tenue, 0, 40, 17) { scarica(x, dentro, radice) }
        return v.fila(v.figura(R.drawable.i_allegato, v.col.accento, 18), v.testo(x.optString("filename"), 14.5, true, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(11) }; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }, v.testo(android.text.format.Formatter.formatShortFileSize(s, x.optLong("size")), 13, colore = v.col.tenue).apply { setPadding(v.dp(10), 0, v.dp(10), 0) }, if (apre) giu else v.figura(R.drawable.i_scarica, v.col.tenue, 17))
            .apply { background = v.tocco(v.tondo(v.col.superficie2, 16)); setPadding(v.dp(14), 0, v.dp(if (apre) 4 else 14), 0); minimumHeight = v.dp(50); accessibilityDelegate = Vista.PULSANTE; layoutParams = posto(sotto = v.dp(8)); setOnClickListener { if (apre) leggi(x, dentro, radice) else scarica(x, dentro, radice) } }
    }

    /** An attached message, on its own sheet. A server older than 0.22.3 can't open it: it is offered to download. */
    private fun leggi(x: JSONObject, dentro: List<Int>, radice: JSONObject) {
        val f = Foglio(s, x.optString("filename"), intero = true)
        f.pulsanti(v.bottone(s.tr("Scarica"), false, R.drawable.i_scarica) { scarica(x, dentro, radice) })
        fun carica(immagini: Boolean) {
            f.corpo.removeAllViews(); f.corpo.addView(v.gira())
            s.fai({ Api.ogg(s, "GET", "/api/attachment/message?" + chiesta(radice, dentro) + if (immagini) "&remote=1" else "", tempo = 75_000) }, { e ->
                f.corpo.removeAllViews(); f.corpo.addView(v.testo(if (e is Api.Errore && e.stato == 404 && dentro.isEmpty()) s.tr("Non posso aprirlo qui: scaricalo.") else Api.spiega(s, e), 15, colore = v.col.testo2))
            }) { d -> if (f.aperto) { f.corpo.removeAllViews(); mostra(f, d, dentro, radice) { carica(true) } } }
        }
        f.apri(); carica(false)
    }
    private fun mostra(f: Foglio, d: JSONObject, dentro: List<Int>, radice: JSONObject, conImmagini: () -> Unit) {
        val html = d.str("html"); val allegati = d.optJSONArray("attachments").oggetti().filter { html == null || !it.optBoolean("inline") }
        f.corpo.addView(v.testo(d.str("subject") ?: s.tr("(senza oggetto)"), 19, true).apply { setTextIsSelectable(true) })
        f.corpo.addView(v.testo("", 13.5, colore = v.col.testo2).apply { text = android.text.TextUtils.concat(Indirizzi.disegnate(v, Indirizzi.righe(d.persone("from"), d.persone("to"), d.persone("cc"), emptyList(), s::tr)), d.str("date")?.let { "\n\n" + Quando.intera(s, istante(it)) } ?: ""); setTextIsSelectable(true); setPadding(0, v.dp(6), 0, v.dp(12)) })
        val bloccate = d.optInt("remoteContentBlocked")
        if (html != null && bloccate > 0 && !d.optBoolean("remoteContentLoaded")) f.corpo.addView(v.nota(R.drawable.i_senza_immagini, s.tr("Contenuti esterni bloccati ({0}) per proteggere la tua privacy.", bloccate), v.bottone(s.tr("Mostra immagini"), false, alto = 40) { conImmagini() }))
        for (a in allegati) f.corpo.addView(riga(a, dentro + a.getInt("index"), radice))
        fun testo(t: String) = v.testo("", 16).apply { autoLinkMask = Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES; text = t; setLinkTextColor(v.col.accento); setTextIsSelectable(true); movementMethod = LinkMovementMethod.getInstance() }
        if (html == null) { f.corpo.addView(testo(d.str("text") ?: "")); return }
        val p = try { Pagina(s, collegamento) } catch (e: RuntimeException) { f.corpo.addView(testo(d.str("text") ?: s.tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio."))); return }
        p.mostra(html, d.optString("css"), d.str("htmlStyle") == "designed", v.col); f.corpo.addView(p, posto())
    }

    /** Attachments end up in Download. */
    fun scarica(x: JSONObject, dentro: List<Int> = emptyList(), radice: JSONObject = x) {
        val nome = x.optString("filename").replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|]"), "_").take(150).ifBlank { "allegato" }; val tipo = x.optString("mimeType").ifEmpty { "application/octet-stream" }
        s.avviso(s.tr("Scarico {0}…", nome))
        val c = s.applicationContext; val r = s.contentResolver
        s.fai({
            val h = Api.apri(c, "GET", "/api/attachment?" + chiesta(radice, dentro), tempo = 120_000)
            val k = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, nome); put(MediaStore.Downloads.MIME_TYPE, tipo); put(MediaStore.Downloads.IS_PENDING, 1) }
            val u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, k) ?: throw IOException("Download")
            try { h.inputStream.use { i -> r.openOutputStream(u)!!.use { i.copyTo(it) } } } catch (e: Exception) { r.delete(u, null, null); throw e }
            k.clear(); k.put(MediaStore.Downloads.IS_PENDING, 0); r.update(u, k, null, null)
            u
        }, { e -> s.avviso(s.tr("{0} non scaricato: {1}", nome, Api.spiega(s, e))) }) { u ->
            s.avviso(s.tr("{0} è in Download", nome), s.tr("Apri")) { s -> try { s.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (e: ActivityNotFoundException) { s.avviso(s.tr("Nessuna app per aprire questo file")) } }
        }
    }

    companion object {
        /** As web/src/components/AttachmentViewer.tsx. */
        fun eMessaggio(nome: String, tipo: String) = tipo == "message/rfc822" || nome.endsWith(".eml", ignoreCase = true)
    }
}
