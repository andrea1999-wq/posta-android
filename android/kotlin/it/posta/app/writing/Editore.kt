package it.posta.app

import android.annotation.SuppressLint
import android.graphics.Rect
import android.view.*
import android.webkit.JavascriptInterface
import android.widget.*
import org.json.*

/**
 * The text being written, of a message or of a signature: a page of its own where nothing comes from outside, with our scripts as the
 * only ones (`assets/writing`). `fills`: it takes the room it's given and scrolls by itself; otherwise it grows inside a screen that scrolls.
 */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
internal class Editore(private val s: Screen, private val fills: Boolean = false) : FrameLayout(s) {
    /** The text as the page last said it. */
    var html = ""; private set(x) { past = field; field = x }
    /** What it was before the last change. */
    var past = ""; private set
    /** How the text at the cursor looks: `look()` of formatting.js, with the place and the description of the picture chosen. */
    var look = JSONObject(); private set
    /** The page answers. */
    var ready = false; private set
    /** The cursor moved, or the look changed. */
    var moved: () -> Unit = {}
    /** What else the page says: `pronto`, `html`, `firmata`, `disegno`, `scegliFoto`, `illeggibile`. */
    var heard: (String, Any?) -> Unit = { _, _ -> }
    /** One of the signature's panels is open over the page. */
    var panel = false; private set
    private var page: Page? = null
    private var picture: Rect? = null; private var dragging = false
    private var textHeight = 0
    private val density = resources.displayMetrics.density

    /** Begins again from here. */
    fun start(t: String) {
        html = t; ready = false; panel = false; picture = null; textHeight = 0
        page?.let { removeView(it); it.destroy() }
        // Without a system WebView there is nowhere to write.
        val p = try { Page(s) {} } catch (e: RuntimeException) { return s.notice(s.tr("Su questo telefono manca il componente per mostrare le pagine (Android System WebView).")) }
        page = p
        p.settings.apply { javaScriptEnabled = true; textZoom = 100; loadWithOverviewMode = false; builtInZoomControls = false }
        if (fills) p.sideBar(s.v) else p.isVerticalScrollBarEnabled = false; p.contentDescription = s.tr("Testo del messaggio")
        p.addJavascriptInterface(Voice(p), "ipc")
        p.readyOne = { if (page === p && !ready) p.evaluateJavascript(script(), null) }
        // The system can take the page back when memory is short: it starts again from the last text said.
        p.gone = { if (page === p) { page = null; if (!s.isDestroyed) start(html) } }
        val size = 16 * Store.sizeOf(s) * Store.zoom(s)
        val sheet = if (fills) null else s.v.col.sheet.takeIf { !s.v.col.dark } ?: s.v.col.bottomOf
        p.reveal(t, "body{font-size:${size}px}" + asset("editor.css") + asset("pictures.css"), true, s.v.col, fills, sheet)
        addView(p, LayoutParams(FULL, FULL))
        if (!fills) setOnClickListener { keyboard() }
    }
    private inner class Voice(private val of: Page) {
        @JavascriptInterface fun postMessage(t: String) { Screen.THREAD.post { if (page === of) try { JSONObject(t).let { said(it.getString("t"), it.opt("v")) } } catch (e: JSONException) { android.util.Log.w("Posta", "editor: $e") } } }
    }
    /** The page speaks. */
    internal fun said(t: String, x: Any?) {
        when (t) {
            "pronto" -> { html = x.toString(); ready = true }
            "html", "firmata" -> html = x.toString()
            "aspetto" -> { look = x as JSONObject; return moved() }
            "dove" -> return place(x as JSONObject)
            "pannello" -> panel = x == true
        }
        heard(t, x)
    }
    private fun script() = (if (fills) "document.body.className='fills';" else "window.postaGrows=true;") + "window.postaWords=" + SignatureWords.all(s) + ";\n" + SCRIPTS.joinToString("\n") { asset(it) }
    private fun asset(n: String) = s.assets.open("writing/$n").use { it.reader().readText() }

    // ---- to the page ----

    /** `posta.WHAT(…)` of editor.js. */
    fun call(what: String, vararg x: Any?) { page?.evaluateJavascript("posta.$what(" + x.joinToString(",") { said(it) } + ")", null) }
    /** One of the things of formatting.js, by name. */
    fun shape(what: String, vararg x: Any?) { inText(); call("forma", what, JSONArray(x.map { it ?: JSONObject.NULL })) }
    private fun said(x: Any?): String = when (x) { null -> "null"; is String -> JSONObject.quote(x); else -> x.toString() }
    fun inText() { page?.requestFocus(); call("fuoco") }
    fun keyboard() { inText(); page?.let { p -> p.post { s.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(p, 0) } } }
    /** The text as it is now, down to the last letter. A page that no longer answers has already said what it had. */
    fun read(then: (String) -> Unit) {
        val p = page; if (!ready || p == null) return then(html)
        var waiting = true
        fun go() { if (waiting) { waiting = false; then(html) } }
        p.evaluateJavascript("posta.leggi()") { r -> try { (JSONTokener(r ?: "null").nextValue() as? String)?.let { if (waiting) html = it } } catch (e: JSONException) { }; go() }
        postDelayed(::go, 3000)
    }
    fun destroy() { page?.let { page = null; removeView(it); it.destroy() } }

    // ---- inside a screen that scrolls ----

    override fun onMeasure(w: Int, h: Int) {
        if (fills) return super.onMeasure(w, h)
        val min = maxOf(textHeight, s.v.dp(200))
        val specH = when (MeasureSpec.getMode(h)) {
            MeasureSpec.EXACTLY -> MeasureSpec.makeMeasureSpec(maxOf(MeasureSpec.getSize(h), min), MeasureSpec.EXACTLY)
            MeasureSpec.AT_MOST -> MeasureSpec.makeMeasureSpec(minOf(MeasureSpec.getSize(h), min), MeasureSpec.EXACTLY)
            else -> MeasureSpec.makeMeasureSpec(min, MeasureSpec.EXACTLY)
        }
        super.onMeasure(w, specH)
    }
    private fun place(x: JSONObject) {
        fun box(k: String) = x.optJSONArray(k)?.let { l -> Rect(px(l.getInt(0)), px(l.getInt(1)), px(l.getInt(2)), px(l.getInt(3))) }
        picture = box("picture"); val p = page ?: return
        val tall = px(x.getInt("tall")); if (tall > 0 && tall != textHeight) { textHeight = tall; requestLayout() }
        // The line being written stays in sight, above the keyboard.
        val line = box("line") ?: return
        if (p.hasFocus() && !dragging) post { val m = s.v.dp(18); requestRectangleOnScreen(Rect(0, line.top - m, 1, line.bottom + m), false) }
    }
    private fun px(n: Int) = Math.round(n * density)
    /** A finger on the frame of the picture is for the picture: the screen must not take it to scroll. Near an edge the screen follows. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (fills) return super.dispatchTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { val m = s.v.dp(16); dragging = picture?.let { Rect(it).apply { inset(-m, -m) }.contains(e.x.toInt(), e.y.toInt()) } == true }
            MotionEvent.ACTION_MOVE -> if (dragging) follow(e.rawY)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        if (dragging) parent?.requestDisallowInterceptTouchEvent(true)
        return super.dispatchTouchEvent(e)
    }
    private fun follow(y: Float) {
        val outside = generateSequence(parent) { it.parent }.filterIsInstance<ScrollView>().firstOrNull() ?: return
        val r = Rect(); if (!outside.getGlobalVisibleRect(r)) return
        val near = s.v.dp(48); if (y < r.top + near) outside.scrollBy(0, -s.v.dp(9)) else if (y > r.bottom - near) outside.scrollBy(0, s.v.dp(9))
    }

    // ---- the panels of a signature ----

    /** `kind`: layout or social. `d`: what `SignaturePanels` wants. */
    fun panel(kind: String, heading: String, d: JSONObject) {
        val c = s.v.col; fun css(n: Int) = "rgba(${n shr 16 and 255},${n shr 8 and 255},${n and 255},${(n ushr 24) / 255f})"
        val tints = mapOf("bottom" to c.bottomOf, "caption" to c.caption, "muted" to c.muted, "border" to c.border, "accent" to c.accent, "full" to c.full, "danger" to c.danger, "veil" to c.veil).entries.joinToString(";") { "--${it.key}:${css(it.value)}" }
        call("disegno", kind, "<style>" + asset("panel.css") + "</style><div class=\"z\" style=\"$tints;color-scheme:${if (c.dark) "dark" else "light"}\"><div class=\"x\" role=\"dialog\"><div class=\"top\"><h2>" + android.text.TextUtils.htmlEncode(heading) +
            "</h2><button type=\"button\" class=\"b\" data-id=\"\">" + android.text.TextUtils.htmlEncode(s.tr("Chiudi")) + "</button></div><div class=\"in\"></div></div></div>", d)
        page?.requestFocus()
    }
    companion object { private val SCRIPTS = listOf("formatting.js", "pictures.js", "signatures.js", "signature_panels.js", "editor.js") }
}
