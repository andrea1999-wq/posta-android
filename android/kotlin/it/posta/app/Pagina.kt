package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.text.TextUtils
import android.webkit.*
import org.json.JSONObject

/**
 * Il riquadro isolato con l'HTML di un messaggio, già ripulito dal server: niente programmi, niente rete, niente file.
 * Le regole qui sotto (CSP) sono una seconda barriera, le stesse di shared/srcdoc.ts.
 */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
internal class Pagina(c: Context, collegamento: (Uri) -> Unit) : WebView(c) {
    /** Chiamata una volta, quando la pagina è pronta. */
    private var pronta: (() -> Unit)? = null
    init {
        settings.apply {
            javaScriptEnabled = false; blockNetworkLoads = true; allowFileAccess = false; allowContentAccess = false; domStorageEnabled = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; cacheMode = WebSettings.LOAD_NO_CACHE
            textZoom = (textZoom * Dati.dimensione(c) * Dati.scala(c)).toInt()
            useWideViewPort = true; loadWithOverviewMode = true; builtInZoomControls = true; displayZoomControls = false
            // Al buio i colori li adatta Scuro, uguale su ogni telefono: il sistema non deve rimetterci mano.
            if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = false else @Suppress("DEPRECATION") { forceDark = WebSettings.FORCE_DARK_OFF }
        }
        isVerticalScrollBarEnabled = false
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(w: WebView, r: WebResourceRequest): Boolean { if (r.hasGesture()) collegamento(r.url); return true }
            override fun shouldInterceptRequest(w: WebView, r: WebResourceRequest): WebResourceResponse? = if (r.url.scheme == "data" || r.url.scheme == "about") null else WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
            override fun onPageFinished(w: WebView, u: String?) { pronta?.let { pronta = null; it() } }
            override fun onRenderProcessGone(w: WebView, d: RenderProcessGoneDetail): Boolean { (w.parent as? android.view.ViewGroup)?.removeView(w); w.destroy(); return true }
        }
    }
    fun mostra(html: String, css: String, impaginato: Boolean, col: Colori, /** Al buio, com'è: su foglio bianco. */ chiara: Boolean = false) {
        val scura = col.scuro && !chiara
        val foglio = if (col.scuro && chiara) 0xFFFFFFFF.toInt() else col.superficie
        setBackgroundColor(foglio)
        loadDataWithBaseURL(null, documento(html, css, scura, impaginato, foglio, col), "text/html", "utf-8", null)
    }

    /** Il foglio da stampare: sempre su bianco, con sopra la testata. */
    fun stampa(html: String, css: String, titolo: String, testata: String, col: Colori, fatto: () -> Unit) {
        pronta = fatto; setBackgroundColor(0xFFFFFFFF.toInt())
        loadDataWithBaseURL(null, documento(html, css, false, true, 0xFFFFFFFF.toInt(), col, titolo, testata), "text/html", "utf-8", null)
    }

    companion object {
        fun notte(c: Context): Context = android.view.ContextThemeWrapper(c, R.style.Tema).apply {
            applyOverrideConfiguration(android.content.res.Configuration().apply { uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES })
        }
        /** Senza la riga che annuncia il pixel di lettura. */
        fun senzaAvviso(html: String) = html.replace(Regex("<p\\b[^>]*\\bclass=\"posta-avviso\"[^>]*>[^<]*</p>"), "")
        private const val CSP = "default-src 'none'; img-src data:; style-src 'unsafe-inline'; font-src data:; form-action 'none'; base-uri 'none'; frame-src 'none'; script-src 'none'"
        private fun tinta(n: Int) = "#%06x".format(n and 0xFFFFFF)
        fun documento(html: String, css: String, scura: Boolean, impaginato: Boolean, foglio: Int, col: Colori, titolo: String? = null, testata: String = ""): String {
            val semplice = scura && !impaginato; val adatta = if (scura && impaginato) Scuro(foglio, col.testo) else null
            // Non `anywhere`: una tabella stretta metterebbe una lettera per riga. Ciò che può spezzarsi ovunque lo segna il server.
            val base = "html{-webkit-text-size-adjust:100%}body{margin:0;padding:" + (if (impaginato) "0" else "4px 0") + ";font:16px/1.5 system-ui,Roboto,sans-serif;overflow-wrap:break-word}th,td{overflow-wrap:break-word}img{max-width:100%;height:auto}" +
                "img:not([src]){display:inline-block;min-width:1px;min-height:1px;background:rgba(128,128,128,.12)}pre{white-space:pre-wrap}blockquote{margin:.5em 0 .5em .25em;padding-left:.9em;border-left:3px solid ${tinta(col.bordo)}}table{max-width:100%}" +
                // Prima dello stile del messaggio: se porta il suo sfondo e il colore delle sue scritte, valgono tutti e due.
                (if (adatta != null) "html{background:${tinta(foglio)};color:${tinta(col.testo)};color-scheme:dark}a{color:${tinta(col.accento)}}" +
                    // I marchi scuri su fondo trasparente non devono sparire: un filo chiaro ne segue il contorno.
                    listOf("png", "gif", "webp", "svg").joinToString(",") { "img[src^=\"data:image/$it\"]" } + "{filter:drop-shadow(0 0 .6px rgba(255,255,255,.75))}"
                else "html{background:#fff;color:#1d1f23}a{color:#1a5fd0}")
            val fine = if (semplice) "html,body{background:${tinta(foglio)};color:${tinta(col.testo)};color-scheme:dark}body *{color:inherit!important;background-color:transparent!important;border-color:${tinta(col.bordo)}!important}a,a *{color:${tinta(col.accento)}!important}"
                else if (titolo != null) "@page{margin:15mm}html,body{height:auto!important;overflow:visible!important}body{padding:0!important;-webkit-print-color-adjust:exact}" else ""
            return "<!doctype html><html><head><meta charset=\"utf-8\">" + (if (titolo != null) "<title>${TextUtils.htmlEncode(titolo)}</title>" else "") + "<meta http-equiv=\"Content-Security-Policy\" content=\"$CSP\"><meta name=\"referrer\" content=\"no-referrer\"><meta name=\"viewport\" content=\"width=device-width\">" +
                (if (scura) "<meta name=\"color-scheme\" content=\"dark\">" else "") + "<style>$base</style><style>${adatta?.css(css) ?: css}</style><style>$fine</style></head><body>$testata${adatta?.html(html) ?: html}</body></html>"
        }
        private val POSTI = Regex("data-posta-part=\"([0-9.]+)\"")
        private val DISEGNATE = Regex("image/(png|jpe?g|gif|webp|avif|bmp)", RegexOption.IGNORE_CASE)
        /** Which attachments the text of a large message is waiting for: its pictures come apart. */
        fun attese(html: String, d: JSONObject): List<JSONObject> {
            val parti = POSTI.findAll(html).map { it.groupValues[1] }.toSet()
            return d.optJSONArray("attachments").oggetti().filter { it.str("part") in parti && it.optString("mimeType").matches(DISEGNATE) && it.optLong("size") < 25 shl 20 }
        }
        /** Part -> ready picture. Those that don't arrive are missing. Not on the main thread. */
        fun prese(c: Context, q: Rif, d: JSONObject, html: String): Map<String, String> = attese(html, d).mapNotNull { x ->
            try { x.getString("part") to "data:${x.getString("mimeType")};base64," + android.util.Base64.encodeToString(Api.apri(c, "GET", "/api/attachment?${q.chiesta}&part=${Api.q(x.getString("part"))}", tempo = 120_000).inputStream.use { it.readBytes() }, android.util.Base64.NO_WRAP) } catch (e: java.io.IOException) { null }
        }.toMap()
        fun riempita(html: String, m: Map<String, String>) = POSTI.replace(html) { x -> m[x.groupValues[1]]?.let { "src=\"$it\" ${x.value}" } ?: x.value }
        /** For a reply: a picture that didn't arrive would be sent as an empty box. */
        fun daCitare(html: String, m: Map<String, String>) = riempita(html, m).replace(Regex("<img\\b[^>]*>")) { if (POSTI.containsMatchIn(it.value) && !it.value.contains(" src=\"data:")) "" else POSTI.replace(it.value, "") }
        /** Testo semplice come HTML, senza che possa contenere altro. */
        fun daTesto(s: String): String = TextUtils.htmlEncode(s).replace(Regex("\r?\n"), "<br>")
    }
}
