package it.posta.app

import android.graphics.*
import android.view.*
import android.widget.OverScroller

/** Where the pages are, at zoom 1: as wide as the screen, one below the other. */
internal class PdfLayout(measures: List<Pair<Int, Int>>, wide: Int, val gap: Int) {
    val sheets: List<RectF>
    val tall: Float

    init {
        val useful = maxOf(1, wide - 2 * gap)
        val before = measures[0].first.coerceAtLeast(1)
        var y = gap.toFloat()
        sheets = measures.map { (w, h) ->
            val k = minOf(useful / before.toFloat(), useful / w.coerceAtLeast(1).toFloat())
            val s = (wide - w * k) / 2
            RectF(s, y, s + w * k, y + h * k).also { y = it.bottom + gap }
        }
        tall = y
    }

    /** The pages between two heights. */
    fun between(onto: Float, down: Float) = sheets.indices.filter { sheets[it].bottom > onto && sheets[it].top < down }

    fun onScreen(y: Float) = sheets.indexOfLast { it.top <= y }.coerceAtLeast(0)
}

/** The pages: they scroll, and zoom with two fingers or with two taps. */
@android.annotation.SuppressLint("ViewConstructor")
internal class PdfSheets(
    private val s: PdfReader,
    private val source: PdfSource,
    private val measures: List<Pair<Int, Int>>,
    private val thread: java.util.concurrent.ExecutorService,
    private val onPage: (Int) -> Unit,
) : View(s) {
    private var sheets = PdfLayout(measures, 1, 0)
    internal var zoom = 1f
        private set

    /** The top left corner of what is visible, already zoomed. */
    internal var x = 0f
        private set

    internal var y = 0f
        private set

    private val pictures = HashMap<Int, Bitmap>()
    private val asked = HashSet<Int>()
    /** What is visible, drawn again when it is zoomed and still: where it was, at zoom 1. */
    private var sharp: Pair<Bitmap, RectF>? = null
    private var turn = 0
    private var latest = -1
    private val white = Paint().apply { color = Color.WHITE }
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val run = OverScroller(s)
    private val refine = Runnable { refine() }

    private val fingers =
        ScaleGestureDetector(
            s,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(d: ScaleGestureDetector): Boolean {
                    enlarge(zoom * d.scaleFactor, d.focusX, d.focusY)
                    return true
                }
            },
        )
    private val gestures =
        GestureDetector(
            s,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean {
                    run.forceFinished(true)
                    return true
                }

                override fun onScroll(from: MotionEvent?, e: MotionEvent, dx: Float, dy: Float): Boolean {
                    go(x + dx, y + dy)
                    return true
                }

                override fun onFling(from: MotionEvent?, e: MotionEvent, vx: Float, vy: Float): Boolean {
                    run.fling(x.toInt(), y.toInt(), -vx.toInt(), -vy.toInt(), 0, maxX().toInt(), 0, maxY().toInt())
                    postInvalidateOnAnimation()
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    enlarge(if (zoom > 1.05f) 1f else 2.5f, e.x, e.y)
                    return true
                }

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    tapAt(e.x, e.y)
                    return true
                }
            },
        )

    init {
        isFocusable = true
    }

    private fun maxX() = maxOf(0f, width * zoom - width)

    private fun maxY() = maxOf(0f, sheets.tall * zoom - height)

    private fun go(nx: Float, ny: Float) {
        x = nx.coerceIn(0f, maxX())
        y = ny.coerceIn(0f, maxY())
        val n = if (y >= maxY() && y > 0) measures.size - 1 else sheets.onScreen((y + height / 3f) / zoom)
        if (n != latest) {
            latest = n
            /* Not while the screen is being laid out: the text would stay zero wide. */ post {
                if (n == latest) onPage(n)
            }
            contentDescription = s.tr("Pagina {0} di {1}", n + 1, measures.size)
        }
        removeCallbacks(refine)
        postDelayed(refine, 160)
        invalidate()
    }

    /** What is under the fingers stays under the fingers. */
    internal fun enlarge(howMuch: Float, fx: Float, fy: Float) {
        val z = howMuch.coerceIn(1f, 6f)
        val k = z / zoom
        zoom = z
        go((x + fx) * k - fx, (y + fy) * k - fy)
    }

    override fun onSizeChanged(w: Int, h: Int, pw: Int, ph: Int) {
        if (w == 0 || h == 0) return
        // Turning the phone, one stays at the same point.
        if (w != pw) {
            val before = sheets.tall
            sheets = PdfLayout(measures, w, s.v.dp(10))
            forgetAll()
            if (pw > 0) y *= sheets.tall / before
        }
        go(x, y)
    }

    private fun forgetAll() {
        turn++
        pictures.clear()
        asked.clear()
        sharp = null
    }

    override fun computeScroll() {
        if (run.computeScrollOffset()) {
            go(run.currX.toFloat(), run.currY.toFloat())
            postInvalidateOnAnimation()
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        fingers.onTouchEvent(e)
        if (!fingers.isInProgress) gestures.onTouchEvent(e)
        return true
    }

    override fun canScrollVertically(way: Int) = if (way < 0) y > 0 else y < maxY()

    override fun onDraw(k: Canvas) {
        k.save()
        k.translate(-x, -y)
        k.scale(zoom, zoom)
        val onto = y / zoom
        val h = height / zoom
        for (i in sheets.between(onto, onto + h)) {
            val r = sheets.sheets[i]
            k.drawRect(r, white)
            pictures[i]?.let { k.drawBitmap(it, null, r, smooth) }
        }
        sharp?.let { (b, r) -> if (zoom > 1.05f) k.drawBitmap(b, null, r, smooth) }
        k.restore()
        // Those visible, then one before and one after; the others leave the memory.
        val near = sheets.between(onto - h, onto + 2 * h)
        pictures.keys.retainAll(near.toSet())
        for (i in
            near.sortedBy { r -> sheets.sheets[r].let { if (it.bottom > onto && it.top < onto + h) 0 else 1 } }) if (
            i !in pictures && asked.add(i)
        )
            prepare(i)
    }

    private fun prepare(i: Int) {
        val r = sheets.sheets[i]
        val g = turn
        val (pw, ph) = measures[i]
        // A very long page must not fill the memory.
        val k = minOf(1f, 1440 / r.width(), kotlin.math.sqrt(8_000_000 / (r.width() * r.height())))
        val w = maxOf(1, (r.width() * k).toInt())
        val h = maxOf(1, (r.height() * k).toInt())
        work({
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                b.eraseColor(Color.WHITE)
                source.draw(i, b, Rect(0, 0, w, h), Matrix().apply { setScale(w / pw.toFloat(), h / ph.toFloat()) })
            }
        }) { b ->
            if (g != turn) return@work
            // If it failed it stays requested: trying again at every drawing would be useless.
            if (b != null) {
                asked.remove(i)
                pictures[i] = b
                invalidate()
            }
        }
    }

    private fun refine() {
        if (zoom <= 1.05f || width == 0) {
            sharp = null
            return
        }
        val g = turn
        val z = zoom
        val ox = x
        val oy = y
        val w = width
        val h = height
        val pieces = sheets.between(oy / z, (oy + h) / z).map { it to RectF(sheets.sheets[it]) }
        fun holds() = g == turn && z == zoom && ox == x && oy == y
        work({
            if (!holds()) null
            else
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                    for ((i, r) in pieces) {
                        val onScreen = RectF(r.left * z - ox, r.top * z - oy, r.right * z - ox, r.bottom * z - oy)
                        val place =
                            Rect(
                                maxOf(0, onScreen.left.toInt()),
                                maxOf(0, onScreen.top.toInt()),
                                minOf(w, onScreen.right.toInt()),
                                minOf(h, onScreen.bottom.toInt()),
                            )
                        if (place.isEmpty) continue
                        Canvas(b).drawRect(place, white)
                        source.draw(
                            i,
                            b,
                            place,
                            Matrix().apply {
                                setScale(onScreen.width() / measures[i].first, onScreen.height() / measures[i].second)
                                postTranslate(onScreen.left, onScreen.top)
                            },
                        )
                    }
                }
        }) { b ->
            if (b != null && holds()) {
                sharp = b to RectF(ox / z, oy / z, (ox + w) / z, (oy + h) / z)
                invalidate()
            }
        }
    }

    private fun tapAt(tx: Float, ty: Float) {
        val px = (x + tx) / zoom
        val py = (y + ty) / zoom
        val i = sheets.sheets.indexOfFirst { it.contains(px, py) }
        if (i < 0) return
        val r = sheets.sheets[i]
        val qx = (px - r.left) * measures[i].first / r.width()
        val qy = (py - r.top) * measures[i].second / r.height()
        work({
            source.links(i).firstOrNull { (b, _) -> RectF(b).apply { inset(-3f, -3f) }.contains(qx, qy) }?.second
        }) { u ->
            if (u != null) s.link(u)
        }
    }

    /** In the PDF's thread; `done` receives null if it failed. */
    private fun <T> work(job: () -> T?, done: (T?) -> Unit) {
        if (thread.isShutdown) return
        thread.execute {
            val r =
                try {
                    job()
                } catch (e: Exception) {
                    null
                } catch (e: OutOfMemoryError) {
                    null
                }
            post { if (!s.isDestroyed) done(r) }
        }
    }
}
