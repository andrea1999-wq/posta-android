package it.posta.app

import android.content.*
import android.graphics.*
import android.graphics.pdf.*
import android.net.Uri
import android.os.*
import android.text.InputType
import android.view.*
import android.widget.*
import java.io.*
import java.util.concurrent.Executors

/** Un PDF aperto. Si usa da un filo solo. */
internal interface FontePdf {
    val pagine: Int
    /** Larghezza e altezza, in punti. */
    fun misura(i: Int): Pair<Int, Int>
    /** `dove`: la parte della bitmap da riempire. `come`: dai punti della pagina alla bitmap. */
    fun disegna(i: Int, su: Bitmap, dove: Rect, come: Matrix)
    fun collegamenti(i: Int): List<Pair<RectF, Uri>> = emptyList()
    fun chiudi()
}

/** Il motore dei PDF del telefono: gira nel sistema, non esegue ciò che un PDF può contenere. */
private class PdfDelTelefono(f: File, chiave: String?) : FontePdf {
    private val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    private val r = try { if (Build.VERSION.SDK_INT >= 35 && chiave != null) PdfRenderer(fd, LoadParams.Builder().setPassword(chiave).build()) else PdfRenderer(fd) } catch (e: Throwable) { try { fd.close() } catch (_: IOException) {}; throw e }
    override val pagine get() = r.pageCount
    override fun misura(i: Int) = r.openPage(i).use { it.width to it.height }
    override fun disegna(i: Int, su: Bitmap, dove: Rect, come: Matrix) = r.openPage(i).use { it.render(su, dove, come, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
    override fun collegamenti(i: Int) = if (Build.VERSION.SDK_INT < 35) emptyList() else r.openPage(i).use { p -> p.linkContents.flatMap { l -> l.bounds.map { it to l.uri } } }
    override fun chiudi() = r.close()
}

/** Un PDF allegato, letto dentro Posta, come web/src/components/PdfReader.tsx. */
class LettorePdf : Schermata() {
    private var file: File? = null
    private var fonte: FontePdf? = null
    private lateinit var nome: String
    private lateinit var centro: FrameLayout
    private lateinit var giu: ImageButton
    /** Il motore non sopporta due lavori insieme. */
    private val filoPdf = Executors.newSingleThreadExecutor()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        nome = Scaricati.nome(intent.getStringExtra("nome") ?: "")
        centro = FrameLayout(this)
        giu = v.icona(R.drawable.i_scarica, tr("Scarica {0}", nome), v.col.testo, v.col.superficie) { salva() }.apply { visibility = View.INVISIBLE }
        mostra(v.colonna(0, barra(nome, giu)).apply { addView(centro, posto(PIENO, 0, 1f)) })
        prendi()
    }
    private fun al(x: View) { centro.removeAllViews(); centro.addView(x, FrameLayout.LayoutParams(PIENO, GIUSTO, Gravity.CENTER)) }
    private fun prendi() {
        val dove = intent.getStringExtra("dove") ?: return finish()
        al(v.gira()); val c = applicationContext
        fai({
            val d = File(c.cacheDir, "lettore").apply { mkdirs() }
            // Ciò che è rimasto se l'app è stata chiusa di colpo.
            d.listFiles()?.forEach { it.delete() }
            val f = File.createTempFile("pdf", null, d)
            try { Api.apri(c, "GET", "/api/attachment?$dove", tempo = 120_000).inputStream.use { i -> f.outputStream().use { i.copyTo(it) } } } catch (e: Exception) { f.delete(); throw e }
            f
        }, { e -> al(v.vuota(R.drawable.i_attento, Api.spiega(this, e), v.bottone(tr("Riprova"), false) { prendi() })) }) { f -> file = f; giu.visibility = View.VISIBLE; leggi(f, null) }
    }
    private fun leggi(f: File, chiave: String?) {
        al(v.gira())
        filoPdf.execute {
            val r = try { val x = apri(f, chiave); try { Result.success(x to List(x.pagine) { x.misura(it) }) } catch (e: Exception) { x.chiudi(); throw e } } catch (e: Exception) { Result.failure(e) }
            FILO.post {
                val x = r.getOrNull()?.first
                if (isDestroyed) { if (x != null) Thread { x.chiudi() }.start() }
                else if (x != null && x.pagine > 0) { fonte = x; vedi(x, r.getOrThrow().second) }
                else if (r.exceptionOrNull() is SecurityException) protetto(f, chiave != null)
                else { x?.chiudi(); al(v.vuota(R.drawable.i_attento, tr("Questo PDF non si può mostrare: il file è rovinato o non è un PDF. Puoi comunque scaricarlo."), v.bottone(tr("Scarica"), false, R.drawable.i_scarica) { salva() })) }
            }
        }
    }
    private fun protetto(f: File, sbagliata: Boolean) {
        if (Build.VERSION.SDK_INT < 35) return al(v.vuota(R.drawable.i_lucchetto, tr("Questo PDF è protetto da password e questo telefono non può aprirlo qui. Scaricalo e aprilo con un'altra app."), v.bottone(tr("Scarica"), false, R.drawable.i_scarica) { salva() }))
        val campo = v.campo(tr("Password"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD).apply { layoutParams = posto(sotto = v.dp(12)); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE }
        fun prova() { if (campo.text.isNotEmpty()) { nascondiTastiera(); leggi(f, campo.text.toString()) } }
        campo.setOnEditorActionListener { _, _, _ -> prova(); true }
        al(v.vuota(R.drawable.i_lucchetto, if (sbagliata) tr("Password sbagliata. Riprova.") else tr("Questo PDF è protetto da password."), campo, v.bottone(tr("Apri")) { prova() }))
        campo.requestFocus()
    }
    private fun vedi(x: FontePdf, misure: List<Pair<Int, Int>>) {
        val dove = v.testo("", 13.5, true, Color.WHITE).apply { background = v.tondo(0xCC22252D.toInt(), 99); setPadding(v.dp(13), v.dp(6), v.dp(13), v.dp(6)) }
        centro.removeAllViews()
        centro.addView(FogliPdf(this, x, misure, filoPdf) { n -> dove.text = "${n + 1} / ${misure.size}"; dove.contentDescription = tr("Pagina {0} di {1}", n + 1, misure.size) }, FrameLayout.LayoutParams(PIENO, PIENO))
        centro.addView(dove, FrameLayout.LayoutParams(GIUSTO, GIUSTO, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = v.dp(14) })
    }
    internal fun collegamento(u: Uri) {
        if (u.scheme?.lowercase() !in setOf("http", "https", "mailto", "tel")) return
        val f = Foglio(this, u.host ?: tr("Apri"))
        f.corpo.addView(v.testo(u.toString().take(600), 14.5, colore = v.col.testo2).apply { setTextIsSelectable(true) })
        f.pulsanti(v.bottone(tr("Copia"), false) { f.chiudi(); copia(u.toString()) }, v.bottone(tr("Apri")) { f.chiudi(); apriNelBrowser(u.toString()) }); f.apri()
    }
    private fun salva() {
        val f = file ?: return; val r = applicationContext.contentResolver
        fai({ Scaricati.metti(r, nome, "application/pdf") { o -> f.inputStream().use { it.copyTo(o) } } }, { e -> avviso(tr("{0} non scaricato: {1}", nome, Api.spiega(this, e))) }) { u -> avviso(tr("{0} è in Download", nome), tr("Apri")) { Scaricati.vedi(it, u, "application/pdf") } }
    }
    override fun onDestroy() {
        // Dopo l'ultimo disegno in corso, non durante.
        val x = fonte; val f = file
        filoPdf.execute { try { x?.chiudi() } catch (_: Exception) {}; f?.delete() }; filoPdf.shutdown()
        super.onDestroy()
    }
    internal companion object {
        fun ePdf(x: org.json.JSONObject) = x.optString("mimeType") == "application/pdf" || x.optString("filename").endsWith(".pdf", true)
        /** Le prove ne mettono uno finto. */
        var apri: (File, String?) -> FontePdf = { f, k -> PdfDelTelefono(f, k) }
    }
}

/** Dove stanno le pagine, a ingrandimento 1: larghe quanto lo schermo, una sotto l'altra. */
internal class Impaginato(misure: List<Pair<Int, Int>>, largo: Int, val spazio: Int) {
    val fogli: List<RectF>
    val alto: Float
    init {
        val utile = maxOf(1, largo - 2 * spazio); val prima = misure[0].first.coerceAtLeast(1); var y = spazio.toFloat()
        fogli = misure.map { (w, h) -> val k = minOf(utile / prima.toFloat(), utile / w.coerceAtLeast(1).toFloat()); val s = (largo - w * k) / 2; RectF(s, y, s + w * k, y + h * k).also { y = it.bottom + spazio } }
        alto = y
    }
    /** Le pagine fra due altezze. */
    fun fra(su: Float, giu: Float) = fogli.indices.filter { fogli[it].bottom > su && fogli[it].top < giu }
    fun a(y: Float) = fogli.indexOfLast { it.top <= y }.coerceAtLeast(0)
}

/** Le pagine: si scorre, si ingrandisce con due dita o con due tocchi. */
@android.annotation.SuppressLint("ViewConstructor")
internal class FogliPdf(private val s: LettorePdf, private val fonte: FontePdf, private val misure: List<Pair<Int, Int>>, private val filo: java.util.concurrent.ExecutorService, private val pagina: (Int) -> Unit) : View(s) {
    private var fogli = Impaginato(misure, 1, 0)
    internal var zoom = 1f; private set
    /** L'angolo in alto a sinistra di ciò che si vede, già ingrandito. */
    internal var x = 0f; private set
    internal var y = 0f; private set
    private val immagini = HashMap<Int, Bitmap>()
    private val chieste = HashSet<Int>()
    /** Ciò che si vede, disegnato di nuovo quando è ingrandito e fermo: dove stava, a ingrandimento 1. */
    private var nitida: Pair<Bitmap, RectF>? = null
    private var giro = 0
    private var ultima = -1
    private val bianco = Paint().apply { color = Color.WHITE }
    private val liscio = Paint(Paint.FILTER_BITMAP_FLAG)
    private val corsa = OverScroller(s)
    private val rifinisci = Runnable { rifinisci() }

    private val dita = ScaleGestureDetector(s, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { ingrandisci(zoom * d.scaleFactor, d.focusX, d.focusY); return true }
    })
    private val gesti = GestureDetector(s, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { corsa.forceFinished(true); return true }
        override fun onScroll(da: MotionEvent?, e: MotionEvent, dx: Float, dy: Float): Boolean { vai(x + dx, y + dy); return true }
        override fun onFling(da: MotionEvent?, e: MotionEvent, vx: Float, vy: Float): Boolean {
            corsa.fling(x.toInt(), y.toInt(), -vx.toInt(), -vy.toInt(), 0, massimoX().toInt(), 0, massimoY().toInt()); postInvalidateOnAnimation(); return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean { ingrandisci(if (zoom > 1.05f) 1f else 2.5f, e.x, e.y); return true }
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { tocco(e.x, e.y); return true }
    })

    init { isFocusable = true }
    private fun massimoX() = maxOf(0f, width * zoom - width)
    private fun massimoY() = maxOf(0f, fogli.alto * zoom - height)
    private fun vai(nx: Float, ny: Float) {
        x = nx.coerceIn(0f, massimoX()); y = ny.coerceIn(0f, massimoY())
        val n = if (y >= massimoY() && y > 0) misure.size - 1 else fogli.a((y + height / 3f) / zoom)
        if (n != ultima) { ultima = n; /* Non mentre la schermata si dispone: la scritta resterebbe larga zero. */ post { if (n == ultima) pagina(n) }; contentDescription = s.tr("Pagina {0} di {1}", n + 1, misure.size) }
        removeCallbacks(rifinisci); postDelayed(rifinisci, 160); invalidate()
    }
    /** Ciò che sta sotto le dita resta sotto le dita. */
    internal fun ingrandisci(quanto: Float, fx: Float, fy: Float) { val z = quanto.coerceIn(1f, 6f); val k = z / zoom; zoom = z; vai((x + fx) * k - fx, (y + fy) * k - fy) }
    override fun onSizeChanged(w: Int, h: Int, pw: Int, ph: Int) {
        if (w == 0 || h == 0) return
        // Girando il telefono si resta allo stesso punto.
        if (w != pw) { val prima = fogli.alto; fogli = Impaginato(misure, w, s.v.dp(10)); dimentica(); if (pw > 0) y *= fogli.alto / prima }
        vai(x, y)
    }
    private fun dimentica() { giro++; immagini.clear(); chieste.clear(); nitida = null }
    override fun computeScroll() { if (corsa.computeScrollOffset()) { vai(corsa.currX.toFloat(), corsa.currY.toFloat()); postInvalidateOnAnimation() } }
    override fun onTouchEvent(e: MotionEvent): Boolean { dita.onTouchEvent(e); if (!dita.isInProgress) gesti.onTouchEvent(e); return true }
    override fun canScrollVertically(verso: Int) = if (verso < 0) y > 0 else y < massimoY()

    override fun onDraw(k: Canvas) {
        k.save(); k.translate(-x, -y); k.scale(zoom, zoom)
        val su = y / zoom; val h = height / zoom
        for (i in fogli.fra(su, su + h)) { val r = fogli.fogli[i]; k.drawRect(r, bianco); immagini[i]?.let { k.drawBitmap(it, null, r, liscio) } }
        nitida?.let { (b, r) -> if (zoom > 1.05f) k.drawBitmap(b, null, r, liscio) }
        k.restore()
        // Quelle che si vedono, poi una prima e una dopo; le altre lasciano la memoria.
        val vicine = fogli.fra(su - h, su + 2 * h); immagini.keys.retainAll(vicine.toSet())
        for (i in vicine.sortedBy { r -> fogli.fogli[r].let { if (it.bottom > su && it.top < su + h) 0 else 1 } }) if (i !in immagini && chieste.add(i)) prepara(i)
    }
    private fun prepara(i: Int) {
        val r = fogli.fogli[i]; val g = giro; val (pw, ph) = misure[i]
        // Una pagina lunghissima non deve riempire la memoria.
        val k = minOf(1f, 1440 / r.width(), kotlin.math.sqrt(8_000_000 / (r.width() * r.height())))
        val w = maxOf(1, (r.width() * k).toInt()); val h = maxOf(1, (r.height() * k).toInt())
        lavora({ Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(Color.WHITE); fonte.disegna(i, b, Rect(0, 0, w, h), Matrix().apply { setScale(w / pw.toFloat(), h / ph.toFloat()) }) } }) { b ->
            if (g != giro) return@lavora
            // Se non si è riusciti resta chiesta: riprovare a ogni disegno non servirebbe.
            if (b != null) { chieste.remove(i); immagini[i] = b; invalidate() }
        }
    }
    private fun rifinisci() {
        if (zoom <= 1.05f || width == 0) { nitida = null; return }
        val g = giro; val z = zoom; val ox = x; val oy = y; val w = width; val h = height
        val pezzi = fogli.fra(oy / z, (oy + h) / z).map { it to RectF(fogli.fogli[it]) }
        fun vale() = g == giro && z == zoom && ox == x && oy == y
        lavora({
            if (!vale()) null else Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                for ((i, r) in pezzi) {
                    val a = RectF(r.left * z - ox, r.top * z - oy, r.right * z - ox, r.bottom * z - oy)
                    val dove = Rect(maxOf(0, a.left.toInt()), maxOf(0, a.top.toInt()), minOf(w, a.right.toInt()), minOf(h, a.bottom.toInt())); if (dove.isEmpty) continue
                    Canvas(b).drawRect(dove, bianco)
                    fonte.disegna(i, b, dove, Matrix().apply { setScale(a.width() / misure[i].first, a.height() / misure[i].second); postTranslate(a.left, a.top) })
                }
            }
        }) { b -> if (b != null && vale()) { nitida = b to RectF(ox / z, oy / z, (ox + w) / z, (oy + h) / z); invalidate() } }
    }
    private fun tocco(tx: Float, ty: Float) {
        val px = (x + tx) / zoom; val py = (y + ty) / zoom; val i = fogli.fogli.indexOfFirst { it.contains(px, py) }; if (i < 0) return
        val r = fogli.fogli[i]; val qx = (px - r.left) * misure[i].first / r.width(); val qy = (py - r.top) * misure[i].second / r.height()
        lavora({ fonte.collegamenti(i).firstOrNull { (b, _) -> RectF(b).apply { inset(-3f, -3f) }.contains(qx, qy) }?.second }) { u -> if (u != null) s.collegamento(u) }
    }
    /** Nel filo del PDF; `fatto` riceve null se non è riuscito. */
    private fun <T> lavora(cosa: () -> T?, fatto: (T?) -> Unit) {
        if (filo.isShutdown) return
        filo.execute { val r = try { cosa() } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }; post { if (!s.isDestroyed) fatto(r) } }
    }
}

/** La cartella Download. */
internal object Scaricati {
    fun nome(x: String) = x.replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|]"), "_").take(150).ifBlank { "allegato" }
    /** Il file si vede solo quando è intero. */
    fun metti(r: ContentResolver, nome: String, tipo: String, scrivi: (OutputStream) -> Unit): Uri {
        val d = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI; val pende = android.provider.MediaStore.Downloads.IS_PENDING
        val u = r.insert(d, ContentValues().apply { put(android.provider.MediaStore.Downloads.DISPLAY_NAME, nome); put(android.provider.MediaStore.Downloads.MIME_TYPE, tipo); put(pende, 1) }) ?: throw IOException("Download")
        try { r.openOutputStream(u)!!.use(scrivi) } catch (e: Exception) { r.delete(u, null, null); throw e }
        r.update(u, ContentValues().apply { put(pende, 0) }, null, null)
        return u
    }
    fun vedi(s: Schermata, u: Uri, tipo: String) = try { s.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (e: ActivityNotFoundException) { s.avviso(s.tr("Nessuna app per aprire questo file")) }
}
