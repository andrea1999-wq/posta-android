package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.text.TextUtils
import android.webkit.*
import org.json.JSONObject

/**
 * The isolated box with a message's HTML, already cleaned by the server: no programs, no network, no files. The rules
 * below (CSP) are a second barrier, the same as shared/srcdoc.ts.
 */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
internal class Page(c: Context, connection: (Uri) -> Unit) : WebView(c) {
    /** Called once what `reveal` was given is laid out. */
    var onReady: (() -> Unit)? = null
    /** The system took the page back, and it's no longer there. */
    var gone: (() -> Unit)? = null

    init {
        settings.apply {
            javaScriptEnabled = false
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
            textZoom = (textZoom * Store.textScale(c) * Store.zoom(c)).toInt()
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            // In the dark the colours are adapted by Darken, alike on every phone: the system must not touch them
            // again.
            if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = false
        }
        isVerticalScrollBarEnabled = false
        webViewClient =
            object : WebViewClient() {
                override fun onPageFinished(w: WebView, u: String?) {
                    onReady?.invoke()
                }

                override fun shouldOverrideUrlLoading(w: WebView, r: WebResourceRequest): Boolean {
                    if (r.hasGesture()) connection(r.url)
                    return true
                }

                override fun shouldInterceptRequest(w: WebView, r: WebResourceRequest): WebResourceResponse? =
                    if (r.url.scheme == "data" || r.url.scheme == "about") null
                    else WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))

                override fun onRenderProcessGone(w: WebView, d: RenderProcessGoneDetail): Boolean {
                    (w.parent as? android.view.ViewGroup)?.removeView(w)
                    w.destroy()
                    gone?.invoke()
                    return true
                }
            }
    }

    /** Two fingers enlarge the message: the page around it, which scrolls, must not take the gesture away. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (e.pointerCount > 1) parent?.requestDisallowInterceptTouchEvent(true)
        return super.onTouchEvent(e)
    }

    fun reveal(
        html: String,
        css: String,
        laidOut: Boolean,
        col: Colors,
        /** In the dark, as it is: on a white sheet. */
        light: Boolean = false,
    ) {
        // A plain message takes the app's colours; a laid-out one is adapted to the dark by Darken.
        val plain = col.dark && !laidOut && !light
        val sheet = if (col.dark && light) 0xFFFFFFFF.toInt() else col.surface
        setBackgroundColor(sheet)
        // The message must never notice that the phone is dark: on a white sheet it would write in white on white.
        val adapt = if (col.dark && laidOut && !light) Darken(sheet, col.caption) else null
        loadDataWithBaseURL(
            null,
            document(
                adapt?.html(html) ?: html,
                withoutDark(css).let { adapt?.css(it) ?: it },
                plain,
                laidOut,
                sheet,
                col,
                adapt != null,
            ),
            "text/html",
            "utf-8",
            null,
        )
    }

    /** Colors of the compose screen, not the colors of the paper used to read a message. */
    fun revealEditor(html: String, css: String, col: Colors, background: Int) {
        setBackgroundColor(background)
        val theme =
            "html,body{background:${shade(background)};color:${shade(col.caption)};color-scheme:${if (col.dark) "dark" else "light"}}a{color:${shade(col.accent)}}"
        loadDataWithBaseURL(
            null,
            document(html, css + theme, false, true, background, col, editor = true),
            "text/html",
            "utf-8",
            null,
        )
    }

    companion object {
        /** The same screen, as if the phone were dark. */
        fun night(c: Context): Context =
            android.view.ContextThemeWrapper(c, R.style.Theme).apply {
                applyOverrideConfiguration(
                    android.content.res.Configuration().apply {
                        uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES
                    }
                )
            }

        /** Without the line that announces the read pixel. */
        fun withoutNotice(html: String) = html.replace(Regex("<p\\b[^>]*\\bclass=\"posta-avviso\"[^>]*>[^<]*</p>"), "")

        private const val CSP =
            "default-src 'none'; img-src data:; style-src 'unsafe-inline'; font-src data:; form-action 'none'; base-uri 'none'; frame-src 'none'; script-src 'none'"
        private val THEME = Regex("\\(\\s*prefers-color-scheme\\s*:\\s*(dark|light)\\s*\\)", RegexOption.IGNORE_CASE)
        private val DECLARE = Regex("(?<![\\w-])color-scheme\\s*:[^;}]*;?", RegexOption.IGNORE_CASE)

        fun withoutDark(css: String) =
            THEME.replace(DECLARE.replace(css, "")) {
                if (it.groupValues[1].equals("dark", true)) "(max-width: 0px)" else "(min-width: 0px)"
            }

        private fun shade(n: Int) = "#%06x".format(n and 0xFFFFFF)

        fun document(
            html: String,
            css: String,
            plain: Boolean,
            laidOut: Boolean,
            sheet: Int,
            col: Colors,
            adapted: Boolean = false,
            editor: Boolean = false,
        ): String {
            val base =
                "html{-webkit-text-size-adjust:100%}body{margin:0;padding:" +
                    (if (laidOut) "0" else "4px 0") +
                    ";font:16px/1.5 system-ui,Roboto,sans-serif;overflow-wrap:anywhere}th,td{overflow-wrap:break-word}img{max-width:100%;height:auto}" +
                    "img:not([src]){display:inline-block;min-width:1px;min-height:1px;background:rgba(128,128,128,.12)}pre{white-space:pre-wrap}blockquote{margin:.5em 0 .5em .25em;padding-left:.9em;border-left:3px solid ${shade(col.border)}}table{max-width:100%}"
            val ending =
                if (plain)
                    "html,body{background:${shade(sheet)};color:${shade(col.caption)};color-scheme:dark}body *{color:inherit!important;background-color:transparent!important;border-color:${shade(col.border)}!important}a,a *{color:${shade(col.accent)}!important}"
                else if (adapted)
                    "html,body{background:${shade(sheet)};color:${shade(col.caption)};color-scheme:dark}a{color:${shade(col.accent)}}"
                else "html,body{background:${if (laidOut) "#fff" else shade(sheet)};color:#1d1f23}a{color:#1a5fd0}"
            // On a light sheet ours come before the message's: its own background stays, or its white text would
            // vanish.
            return "<!doctype html><html><head><meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\" content=\"$CSP\"><meta name=\"referrer\" content=\"no-referrer\"><meta name=\"viewport\" content=\"width=device-width" +
                (if (editor) ",initial-scale=1" else "") +
                "\">" +
                (if (plain || adapted) "<meta name=\"color-scheme\" content=\"dark\">" else "") +
                (if (plain) "<style>$base</style><style>$css</style><style>$ending</style>"
                else "<style>$base$ending</style><style>$css</style>") +
                "</head><body>$html</body></html>"
        }

        private val SPOTS = Regex("data-posta-part=\"([0-9.]+)\"")
        /** The pictures of large messages just seen: a reply doesn't fetch them again. */
        private val DRAWINGS by lazy {
            object : android.util.LruCache<String, String>(16 shl 20) {
                override fun sizeOf(k: String, v: String) = v.length
            }
        }

        fun forgetPictures() = DRAWINGS.evictAll()

        private val DRAWN = Regex("image/(png|jpe?g|gif|webp|avif|bmp)", RegexOption.IGNORE_CASE)

        /** Which attachments the text of a large message is waiting for: its pictures come apart. */
        fun awaited(html: String, d: JSONObject): List<JSONObject> {
            val parts = SPOTS.findAll(html).map { it.groupValues[1] }.toSet()
            return d.optJSONArray("attachments").subjects().filter {
                it.str("part") in parts && it.optString("mimeType").matches(DRAWN) && it.optLong("size") < 10 shl 20
            }
        }

        /** Part -> ready picture. Those that don't arrive are missing. Not on the main thread. */
        fun fetched(c: Context, q: MailRef, d: JSONObject, html: String): Map<String, String> =
            awaited(html, d)
                .mapNotNull { x ->
                    val k = "${q.asked} ${x.getString("part")}"
                    DRAWINGS.get(k)?.let {
                        return@mapNotNull x.getString("part") to it
                    }
                    try {
                        x.getString("part") to
                            ("data:${x.getString("mimeType")};base64," +
                                    android.util.Base64.encodeToString(
                                        Api.openUp(
                                                c,
                                                "GET",
                                                "/api/attachment?${q.asked}&part=${Api.escape(x.getString("part"))}",
                                                timeout = 120_000,
                                            )
                                            .inputStream
                                            .use { it.readBytes() },
                                        android.util.Base64.NO_WRAP,
                                    ))
                                .also { DRAWINGS.put(k, it) }
                    } catch (e: java.io.IOException) {
                        null
                    }
                }
                .toMap()

        fun filled(html: String, m: Map<String, String>) =
            SPOTS.replace(html) { x -> m[x.groupValues[1]]?.let { "src=\"$it\" ${x.value}" } ?: x.value }

        /** For a reply: a picture that didn't arrive would be sent as an empty box. */
        fun toQuote(html: String, m: Map<String, String>) =
            filled(html, m).replace(Regex("<img\\b[^>]*>")) {
                if (SPOTS.containsMatchIn(it.value) && !it.value.contains(" src=\"data:")) ""
                else SPOTS.replace(it.value, "")
            }

        /** Where the original starts: a quote, or the heading of a forwarded message. -1: there is none. */
        fun whereQuote(html: String) =
            Regex("<blockquote type=|(?<=</p>)<blockquote|<p>-{10} ").find(html)?.range?.first ?: -1

        /** Neither words nor pictures are left. */
        fun placeholder(html: String) =
            !html.contains("<img", true) && html.replace(Regex("<[^>]*>|&nbsp;|\\s"), "").isEmpty()

        /** Plain text as HTML, without it being able to contain anything else. */
        fun fromText(s: String): String = TextUtils.htmlEncode(s).replace(Regex("\r?\n"), "<br>")
    }
}
