package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.text.TextUtils
import android.webkit.*

/**
 * Il riquadro isolato con l'HTML di un messaggio, già ripulito dal server: niente programmi, niente rete, niente file.
 * Le regole qui sotto (CSP) sono una seconda barriera, le stesse di shared/srcdoc.ts.
 */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
internal class Pagina(c: Context, collegamento: (Uri) -> Unit) : WebView(c) {
    /** Called once what `mostra` was given is laid out. */
    var pronta: (() -> Unit)? = null
    init {
        settings.apply {
            javaScriptEnabled = false; blockNetworkLoads = true; allowFileAccess = false; allowContentAccess = false; domStorageEnabled = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; cacheMode = WebSettings.LOAD_NO_CACHE
            textZoom = (textZoom * Dati.dimensione(c) * Dati.scala(c)).toInt()
            useWideViewPort = true; loadWithOverviewMode = true; builtInZoomControls = true; displayZoomControls = false
            if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = true
        }
        isVerticalScrollBarEnabled = false
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(w: WebView, u: String?) { pronta?.invoke() }
            override fun shouldOverrideUrlLoading(w: WebView, r: WebResourceRequest): Boolean { if (r.hasGesture()) collegamento(r.url); return true }
            override fun shouldInterceptRequest(w: WebView, r: WebResourceRequest): WebResourceResponse? = if (r.url.scheme == "data" || r.url.scheme == "about") null else WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
            override fun onRenderProcessGone(w: WebView, d: RenderProcessGoneDetail): Boolean { (w.parent as? android.view.ViewGroup)?.removeView(w); w.destroy(); return true }
        }
    }
    /** Two fingers enlarge the message: the page around it, which scrolls, must not take the gesture away. */
    @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (e.pointerCount > 1) parent?.requestDisallowInterceptTouchEvent(true)
        return super.onTouchEvent(e)
    }
    fun mostra(html: String, css: String, impaginato: Boolean, col: Colori, /** Al buio, com'è: su foglio bianco. */ chiara: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 33) settings.isAlgorithmicDarkeningAllowed = !chiara
        // Un messaggio semplice prende i colori dell'app; uno impaginato al buio lo scurisce il sistema (da Android 13) o resta su foglio bianco.
        val semplice = col.scuro && !impaginato && !chiara
        val foglio = if (col.scuro && (chiara || impaginato && Build.VERSION.SDK_INT < 33)) 0xFFFFFFFF.toInt() else col.superficie
        setBackgroundColor(foglio)
        // The message must never notice that the phone is dark. On a white sheet it would write in white on white; in the dark
        // Android darkens it whole, but not if it says it can do it by itself: then the sheet stays white, and so does the text.
        loadDataWithBaseURL(null, documento(html, senzaBuio(css), semplice, impaginato, foglio, col), "text/html", "utf-8", null)
    }

    companion object {
        /** Senza la riga che annuncia il pixel di lettura. */
        fun senzaAvviso(html: String) = html.replace(Regex("<p\\b[^>]*\\bclass=\"posta-avviso\"[^>]*>[^<]*</p>"), "")
        private const val CSP = "default-src 'none'; img-src data:; style-src 'unsafe-inline'; font-src data:; form-action 'none'; base-uri 'none'; frame-src 'none'; script-src 'none'"
        private val TEMA = Regex("\\(\\s*prefers-color-scheme\\s*:\\s*(dark|light)\\s*\\)", RegexOption.IGNORE_CASE)
        private val DICHIARA = Regex("(?<![\\w-])color-scheme\\s*:[^;}]*;?", RegexOption.IGNORE_CASE)
        fun senzaBuio(css: String) = TEMA.replace(DICHIARA.replace(css, "")) { if (it.groupValues[1].equals("dark", true)) "(max-width: 0px)" else "(min-width: 0px)" }
        private fun tinta(n: Int) = "#%06x".format(n and 0xFFFFFF)
        fun documento(html: String, css: String, semplice: Boolean, impaginato: Boolean, foglio: Int, col: Colori): String {
            val base = "html{-webkit-text-size-adjust:100%}body{margin:0;padding:" + (if (impaginato) "0" else "4px 0") + ";font:16px/1.5 system-ui,Roboto,sans-serif;overflow-wrap:anywhere}img{max-width:100%;height:auto}" +
                "img:not([src]){display:inline-block;min-width:1px;min-height:1px;background:rgba(128,128,128,.12)}pre{white-space:pre-wrap}blockquote{margin:.5em 0 .5em .25em;padding-left:.9em;border-left:3px solid ${tinta(col.bordo)}}table{max-width:100%}"
            val fine = if (semplice) "html,body{background:${tinta(foglio)};color:${tinta(col.testo)};color-scheme:dark}body *{color:inherit!important;background-color:transparent!important;border-color:${tinta(col.bordo)}!important}a,a *{color:${tinta(col.accento)}!important}"
                else "html,body{background:${if (impaginato) "#fff" else tinta(foglio)};color:#1d1f23}a{color:#1a5fd0}"
            // On a light sheet ours come before the message's: its own background stays, or its white text would vanish.
            return "<!doctype html><html><head><meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\" content=\"$CSP\"><meta name=\"referrer\" content=\"no-referrer\"><meta name=\"viewport\" content=\"width=device-width\">" +
                (if (semplice) "<meta name=\"color-scheme\" content=\"dark\">" else "") + (if (semplice) "<style>$base</style><style>$css</style><style>$fine</style>" else "<style>$base$fine</style><style>$css</style>") + "</head><body>$html</body></html>"
        }
        /** Where the original starts: a quote, or the heading of a forwarded message. -1: there is none. */
        fun doveCita(html: String) = Regex("<blockquote type=|(?<=</p>)<blockquote|<p>-{10} ").find(html)?.range?.first ?: -1
        /** Neither words nor pictures are left. */
        fun vuoto(html: String) = !html.contains("<img", true) && html.replace(Regex("<[^>]*>|&nbsp;|\\s"), "").isEmpty()
        /** Testo semplice come HTML, senza che possa contenere altro. */
        fun daTesto(s: String): String = TextUtils.htmlEncode(s).replace(Regex("\r?\n"), "<br>")
    }
}
