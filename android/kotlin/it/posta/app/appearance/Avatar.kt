package it.posta.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.drawable.*
import android.text.*
import android.view.*
import android.widget.*

/** The writer's circle: initials on a colour of their own, or the photo if photos are on. */
@SuppressLint("ViewConstructor")
internal class Avatar(private val v: Ui, private val measured: Number = 44) : View(v.c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            textSize = v.dp(measured.toFloat() * .36f).toFloat()
        }
    private var letters = "?"
    private var hue = 0
    private var photo: Bitmap? = null
    private var of = ""
    var chosen = false
        set(x) {
            field = x
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(v.dp(measured), v.dp(measured))
    }

    override fun onMeasure(w: Int, h: Int) = v.dp(measured).let { setMeasuredDimension(it, it) }

    fun putIn(x: Person?) {
        of = x?.address?.trim()?.lowercase() ?: ""
        letters = initials(x)
        hue = hue(of)
        photo = null
        if (of.isNotEmpty() && Mail.prefs.optBoolean("contactPhotos")) {
            val forWhom = of
            SenderPhotos.ask(v.c, forWhom, x?.photo) {
                if (of == forWhom) {
                    photo = it
                    invalidate()
                }
            }
        }
        invalidate()
    }

    /** A user of the server: only a name, no address to look a picture up for. */
    fun showUser(name: String) {
        of = ""
        letters = initials(Person(name, name))
        hue = hue(name)
        photo = null
        invalidate()
    }

    override fun onDraw(k: Canvas) {
        val r = width / 2f
        val b = photo
        p.shader = null
        if (chosen) {
            p.color = v.col.full
            k.drawCircle(r, r, r, p)
            val d = v.c.getDrawable(R.drawable.i_done)!!.mutate()
            d.setTint(Color.WHITE)
            val m = (width * .28f).toInt()
            d.setBounds(m, m, width - m, width - m)
            d.draw(k)
            return
        }
        // White behind: a transparent logo would vanish on a dark sheet.
        if (b != null) {
            p.color = Color.WHITE
            k.drawCircle(r, r, r, p)
            p.shader =
                BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(
                        Matrix().apply {
                            val z = width.toFloat() / minOf(b.width, b.height)
                            setScale(z, z)
                            postTranslate((width - b.width * z) / 2, (width - b.height * z) / 2)
                        }
                    )
                }
            k.drawCircle(r, r, r, p)
            return
        }
        p.color = hue
        k.drawCircle(r, r, r, p)
        p.color = Color.WHITE
        p.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0x47FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        k.drawCircle(r, r, r, p)
        k.drawText(letters, r, r - (t.ascent() + t.descent()) / 2, t)
    }

    companion object {
        /** Like avatarColor and initials in web/src/core/util.ts: the same person has the same circle everywhere. */
        fun hue(seed: String): Int {
            var h = 0
            for (x in seed) h = (h * 31 + x.code) % 360
            return Color.HSVToColor(floatArrayOf(h.toFloat(), .7097f, .744f))
        }

        fun initials(x: Person?): String {
            val l =
                (x?.view ?: "?").replace(Regex("[\"']"), "").trim().split(Regex("[\\s.@_-]+")).filter {
                    it.isNotEmpty()
                }
            return ((l.getOrNull(0)?.take(1) ?: "?") + (l.getOrNull(1)?.take(1) ?: "")).uppercase()
        }
    }
}

/**
 * Senders' pictures: one's own server gives them. They stay in memory and, for a month, in the app's own folder, under
 * names that don't tell whose they are.
 */
internal object SenderPhotos {
    private const val MONTH = 30 * 86_400_000L
    private const val FILE = 2000
    private val photoCache =
        object : LinkedHashMap<String, Bitmap?>(32, .75f, true) {
            override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap?>) = size > 120
        }
    private val waits = HashMap<String, ArrayList<(Bitmap?) -> Unit>>()
    /** What the lists say of each one's picture, for the places where it isn't written. */
    private val versions = HashMap<String, String>()

    fun label(of: String, version: String) =
        java.security.MessageDigest.getInstance("SHA-256").digest("$of $version".toByteArray()).take(16).joinToString(
            ""
        ) {
            "%02x".format(it)
        }

    private fun folder(c: Context) = java.io.File(c.cacheDir, "foto")

    /** How long a saved picture is good. Without a version we wouldn't notice that it changed: a day. */
    fun lifetime(version: String?) = if (version == null) MONTH / 30 else MONTH

    /**
     * `version`: from the server; empty if there is no picture, null if it doesn't say (never looked up, or an older
     * server).
     */
    fun ask(c: Context, of: String, version: String?, done: (Bitmap?) -> Unit) {
        if (version != null) versions[of] = version
        val which = version ?: versions[of]
        if (which == "") {
            done(null)
            return
        }
        val k = "$of ${which.orEmpty()}"
        if (k in photoCache) {
            done(photoCache[k])
            return
        }
        if (!Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+").matches(of)) return
        waits[k]?.let {
            it += done
            return
        }
        waits[k] = arrayListOf(done)
        val app = c.applicationContext
        Screen.THREADS.execute {
            var wrong = false
            val f = java.io.File(folder(app), label(of, which ?: "?"))
            val b =
                try {
                    val cached =
                        f.takeIf { System.currentTimeMillis() - it.lastModified() < lifetime(which) }
                            ?.let { BitmapFactory.decodeFile(it.path) }
                    cached
                        ?: Api.openUp(
                                app,
                                "GET",
                                "/api/avatar?email=" +
                                    Api.escape(of) +
                                    if (which != null) "&v=" + Api.escape(which) else "",
                            )
                            .inputStream
                            .use { it.readBytes() }
                            .let { d -> BitmapFactory.decodeByteArray(d, 0, d.size)?.also { save(f, d) } }
                } catch (e: Api.Failure) {
                    null
                } catch (e: Exception) {
                    wrong = true
                    null
                }
            Screen.THREAD.post {
                if (!wrong) photoCache[k] = b
                waits.remove(k)?.forEach { it(b) }
            }
        }
    }

    /** Written aside and then renamed, so a half picture is never read. */
    private fun save(f: java.io.File, d: ByteArray) {
        try {
            val place = f.parentFile!!
            place.mkdirs()
            val t = java.io.File.createTempFile("nuova", null, place)
            t.writeBytes(d)
            t.renameTo(f)
            place
                .listFiles()
                ?.takeIf { it.size > FILE }
                ?.sortedBy { it.lastModified() }
                ?.take(FILE / 8)
                ?.forEach { it.delete() }
        } catch (e: java.io.IOException) {}
    }

    /** The pictures only: who has none is remembered, so nobody is asked twice. */
    fun lighter() {
        photoCache.values.removeAll { it != null }
    }

    fun forgetIt(c: Context) {
        photoCache.clear()
        versions.clear()
        Screen.THREADS.execute { folder(c).deleteRecursively() }
    }
}
