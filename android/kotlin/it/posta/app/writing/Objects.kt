package it.posta.app

import android.content.Context
import android.graphics.*
import android.media.ExifInterface
import android.net.Uri
import android.text.*
import android.text.style.ReplacementSpan
import android.util.Base64

/** What stands in the text without being text: a line, a picture, a table. Each takes the place of a single character. */
internal abstract class Thing(protected val v: Ui, protected val room: () -> Int) : ReplacementSpan() {
    abstract fun html(): String
    protected abstract fun tall(wide: Int): Int
    protected open fun wide(room: Int) = room
    protected abstract fun paint(c: Canvas, w: Int, h: Int)
    override fun getSize(p: Paint, t: CharSequence?, a: Int, b: Int, m: Paint.FontMetricsInt?): Int {
        val w = wide(room().coerceAtLeast(v.dp(40)))
        if (m != null) { m.ascent = -tall(w); m.top = m.ascent; m.descent = 0; m.bottom = 0 }
        return w
    }
    override fun draw(c: Canvas, t: CharSequence?, a: Int, b: Int, x: Float, up: Int, base: Int, down: Int, p: Paint) {
        val w = wide(room().coerceAtLeast(v.dp(40))); val h = tall(w)
        c.save(); c.translate(x, (base - h).toFloat()); paint(c, w, h); c.restore()
    }
    companion object { const val PLACE = '\uFFFC' }
}

internal class RuleLine(v: Ui, room: () -> Int) : Thing(v, room) {
    private val pen = Paint().apply { color = v.col.borderStrong }
    override fun html() = "<hr>"
    override fun tall(wide: Int) = v.dp(17)
    override fun paint(c: Canvas, w: Int, h: Int) = c.drawRect(0f, h / 2f, w.toFloat(), h / 2f + v.dp(1), pen)
}

/** `src` is a `data:` address, sent whole; `width` in the pixels of the page, null for as large as it is. */
internal class Photo(v: Ui, val src: String, val width: Int?, val alt: String, room: () -> Int) : Thing(v, room) {
    private val inner: ByteArray? by lazy { try { Base64.decode(src.substringAfter("base64,", ""), Base64.DEFAULT).takeIf { it.isNotEmpty() } } catch (e: IllegalArgumentException) { null } }
    private val turned: Int by lazy { inner?.takeIf { src.startsWith("data:image/jpeg") }?.let(::turns) ?: 0 }
    private val real: Point by lazy { val o = inner?.let(::sizes); val w = o?.outWidth?.coerceAtLeast(1) ?: 1; val h = o?.outHeight?.coerceAtLeast(1) ?: 1; if (turned % 180 == 0) Point(w, h) else Point(h, w) }
    private val picture: Bitmap? by lazy {
        val b = inner; var n = 1; while (maxOf(real.x, real.y) / (n * 2) >= v.c.resources.displayMetrics.widthPixels) n *= 2
        val m = b?.let { BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = n }) }
        if (m == null || turned == 0) m else Bitmap.createBitmap(m, 0, 0, m.width, m.height, Matrix().apply { postRotate(turned.toFloat()) }, true)
    }
    private val said by lazy { "<img src=\"" + TextUtils.htmlEncode(src) + "\" alt=\"" + TextUtils.htmlEncode(alt) + "\"" + if (width == null) " style=\"max-width: 100%; height: auto;\">" else " width=\"$width\" style=\"max-width: 100%; height: auto; width: ${width}px;\">" }
    /** Whether there is a picture to show in there. */
    val good get() = picture != null
    val wideNow get() = width ?: real.x
    override fun html() = said
    override fun wide(room: Int) = v.dp(wideNow).coerceIn(v.dp(16), room.coerceAtLeast(v.dp(16)))
    override fun tall(wide: Int) = (wide.toLong() * real.y / real.x).toInt().coerceIn(v.dp(8), v.dp(3000))
    override fun paint(c: Canvas, w: Int, h: Int) {
        val r = RectF(0f, 0f, w.toFloat(), h.toFloat())
        picture?.let { c.drawBitmap(it, null, r, Paint(Paint.FILTER_BITMAP_FLAG)) } ?: c.drawRoundRect(r, v.dp(8).toFloat(), v.dp(8).toFloat(), Paint().apply { color = v.col.veil })
    }
    companion object {
        private val WEB = setOf("image/png", "image/gif", "image/webp", "image/jpeg")
        private fun sizes(b: ByteArray) = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(b, 0, b.size, it) }
        /** How the camera was held: a JPEG says it apart from the picture. */
        private fun turns(b: ByteArray) = try { when (ExifInterface(b.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180; 6 -> 90; 8 -> 270; else -> 0 } } catch (e: java.io.IOException) { 0 }
        /** The picture chosen as a `data:` address; the kinds only phones know (HEIC) become JPEG. Null if it can't be read. To call away from the screen. */
        fun read(c: Context, u: Uri): String? {
            var b = c.contentResolver.openInputStream(u)?.use { it.readBytes() } ?: return null; var kind = sizes(b).outMimeType ?: return null
            if (kind !in WEB) { val m = BitmapFactory.decodeByteArray(b, 0, b.size) ?: return null; b = java.io.ByteArrayOutputStream().also { m.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray(); kind = "image/jpeg" }
            return "data:$kind;base64," + Base64.encodeToString(b, Base64.NO_WRAP)
        }
    }
}

/** A table: shown here, changed in a sheet of its own (`TableSheet`). What wasn't changed leaves as it came. */
internal class Grid(v: Ui, val rows: List<List<Cell>>, private val head: String, /** As it came, until it's changed. */ private val whole: String?, room: () -> Int) : Thing(v, room) {
    class Cell(val tag: String, val inner: String) { val text by lazy { Html.fromHtml(inner, Html.FROM_HTML_MODE_COMPACT).toString().replace(Thing.PLACE.toString(), "").trim() } }
    private val columns = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    private val pen = Paint().apply { color = v.col.borderStrong; style = Paint.Style.STROKE; strokeWidth = v.dp(1).toFloat() }
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = v.col.caption; textSize = v.dp(15).toFloat() }
    private var forWidth = 0; private var laid: List<List<StaticLayout>> = emptyList(); private var talls: List<Int> = emptyList()
    private fun lay(w: Int) {
        if (w == forWidth) return
        forWidth = w; val inner = (w / columns - v.dp(16)).coerceAtLeast(1)
        laid = rows.map { r -> r.map { StaticLayout.Builder.obtain(it.text, 0, it.text.length, ink, inner).build() } }
        talls = laid.map { r -> (r.maxOfOrNull { it.height } ?: 0).coerceAtLeast(v.dp(18)) + v.dp(12) }
    }
    override fun tall(wide: Int): Int { lay(wide); return talls.sum() + v.dp(2) }
    override fun paint(c: Canvas, w: Int, h: Int) {
        lay(w); var y = 1f; val each = w.toFloat() / columns
        laid.forEachIndexed { n, r -> r.forEachIndexed { m, l -> c.drawRect(m * each + 1, y, (m + 1) * each - 1, y + talls[n], pen); c.save(); c.translate(m * each + v.dp(8), y + v.dp(6)); l.draw(c); c.restore() }; y += talls[n] }
    }
    fun changed(to: List<List<Cell>>) = Grid(v, to, head, null, room)
    override fun html() = whole ?: "$head<tbody>" + rows.joinToString("") { r -> "<tr>" + r.joinToString("") { it.tag + it.inner + if (it.tag.startsWith("<th")) "</th>" else "</td>" } + "</tr>" } + "</tbody></table>"
    companion object {
        const val HEAD = "<table style=\"border-collapse:collapse;width:100%\">"
        const val CELL = "<td style=\"border:1px solid #adb5bd;padding:6px 9px;min-width:40px;vertical-align:top\">"
        fun empty() = Cell(CELL, "<br>")
        /** Reads `<table …>…</table>`; the tables inside a cell stay in it as they are. */
        fun of(v: Ui, html: String, room: () -> Int): Grid? {
            val rows = ArrayList<List<Cell>>(); var row: ArrayList<Cell>? = null; var tag = ""; var from = -1; var deep = 0; var head = HEAD
            fun shut(at: Int) { if (from >= 0) (row ?: ArrayList<Cell>().also { row = it }) += Cell(tag, html.substring(from, at)); from = -1 }
            fun end(at: Int) { shut(at); row?.let { if (it.isNotEmpty()) rows.add(it) }; row = null }
            for (t in Tag.all(html)) {
                if (t.name == "table") { if (!t.closes) { if (deep == 0) head = html.substring(t.from, t.to); deep++ } else { if (deep == 1) end(t.from); deep-- }; continue }
                if (deep != 1) continue
                when (t.name) { "tr" -> { end(t.from); if (!t.closes) row = ArrayList() }; "td", "th" -> { shut(t.from); if (!t.closes) { tag = html.substring(t.from, t.to); from = t.to } } }
            }
            return if (rows.isEmpty()) null else Grid(v, rows, head, html, room)
        }
    }
}
