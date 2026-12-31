package it.posta.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.*

/**
 * What the tests of the real screens share: they talk to the test server (android/tests/server.mjs). POSTA_PHOTOS: where
 * to leave the pictures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal abstract class OnScreen {
    protected val base = System.getenv("POSTA_SERVER")!!
    protected val c: Context
        get() = RuntimeEnvironment.getApplication()

    protected val thread
        get() = Shadows.shadowOf(Looper.getMainLooper())

    protected fun waitFor(content: String, s: Int = 20, f: () -> Boolean) {
        val ending = System.currentTimeMillis() + s * 1000
        while (System.currentTimeMillis() < ending) {
            thread.idle()
            if (f()) return
            Thread.sleep(30)
        }
        fail(
            "non succede: $content. A schermo: " +
                opened
                    .filter { !it.isDestroyed }
                    .joinToString(" / ") { a ->
                        a.javaClass.simpleName +
                            ": " +
                            views(a.window.decorView)
                                .filter { it is TextView && it.isSeen() }
                                .joinToString("|") { (it as TextView).text }
                    }
        )
    }

    protected fun views(v: View): Sequence<View> =
        sequenceOf(v) +
            if (v is ViewGroup) (0 until v.childCount).asSequence().flatMap { views(v.getChildAt(it)) }
            else emptySequence()

    protected fun View.isSeen(): Boolean {
        var x: View? = this
        while (x != null) {
            if (x.visibility != View.VISIBLE) return false
            x = x.parent as? View
        }
        return true
    }

    protected fun lookFor(a: Activity, t: String) =
        views(a.window.decorView)
            .filter {
                it.isSeen() && (it is TextView && t in it.text.toString() || it.contentDescription?.toString() == t)
            }
            .toList()

    protected fun c(a: Activity, t: String) = lookFor(a, t).isNotEmpty()

    protected fun touch(a: Activity, t: String) {
        lookFor(a, t)
            .firstNotNullOf { v -> generateSequence(v) { it.parent as? View }.firstOrNull { it.hasOnClickListeners() } }
            .performClick()
        thread.idle()
    }

    /** Another section of the settings, once it has finished sliding in. */
    protected fun section(a: Activity, t: String) {
        touch(a, t)
        thread.idleFor(java.time.Duration.ofMillis(600))
        assertTrue(
            "$t non è la sezione aperta",
            views(a.window.decorView).any { x ->
                x.isSelected && x.contentDescription.let { it == t || it?.startsWith("$t. ") == true }
            },
        )
    }

    /** The box is not clipped by what contains it. */
    protected fun whole(a: Activity, label: String) {
        if (System.getenv("POSTA_PHOTOS") == null) return
        val x = views(a.window.decorView).first { it.contentDescription == label }
        assertTrue("$label rifilato", x.top >= 0 && x.bottom <= (x.parent as View).height)
    }

    protected fun capture(a: Activity, label: String) {
        val d = System.getenv("POSTA_PHOTOS") ?: return
        val v = a.window.decorView
        val w = a.resources.displayMetrics.widthPixels
        val h = a.resources.displayMetrics.heightPixels
        v.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        v.layout(0, 0, w, h)
        thread.idle()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(d, "$label.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    /** Among several equal texts, the one of the sheet on top. */
    protected fun written(a: Activity, t: String) {
        views(a.window.decorView)
            .filter { it.isSeen() && it is TextView && it.text.toString() == t }
            .last()
            .let { v -> generateSequence<View>(v) { it.parent as? View }.first { it.hasOnClickListeners() } }
            .performClick()
        thread.idle()
    }

    protected fun fields(a: Activity) =
        views(a.window.decorView).filter { it is EditText && it.isSeen() }.map { it as EditText }.toList()

    protected fun still(a: Activity) = views(a.window.decorView).none { it is ProgressBar && it.isSeen() }

    protected fun inRunning(n: Int) =
        Actions::class.java.getDeclaredField("inRunning").run {
            isAccessible = true
            set(null, n)
        }

    protected fun linkUp() {
        val e = Net.tryOut(base, null)
        Store.of(c)
            .edit()
            .putString("indirizzo", base)
            .putString("chiave", e.keyName)
            .putBoolean("avvisi", false)
            .commit()
    }

    protected fun enter() {
        linkUp()
        Store.signIn(c, "")
        Api.text(
            c,
            "POST",
            "/auth/password/login",
            JSONObject().put("username", "anna").put("password", "una-password-lunga").put("code", ""),
        )
        assertNotNull(Store.signIn(c))
    }

    /** A signature for all the mailboxes, used in every message. */
    protected fun signature(t: String): String {
        val id =
            Signatures.save(
                    c,
                    JSONObject()
                        .put("name", t)
                        .put("html", "<div>$t</div>")
                        .put("accountId", JSONObject.NULL)
                        .put("template", false)
                        .put("design", JSONObject.NULL),
                )
                .getString("id")
        preference(
            "signatureUse",
            JSONObject()
                .put("line", true)
                .put("photo", 800)
                .put("boxes", JSONObject().put("", JSONObject().put("fresh", id).put("reply", JSONObject.NULL))),
        )
        Mail.me = Api.obj(c, "GET", "/api/me")
        Signatures.load(c)
        return id
    }

    protected fun preference(k: String, v: Any) {
        val p = Api.obj(c, "GET", "/api/me").getJSONObject("preferences").put(k, v)
        Api.text(c, "PUT", "/api/preferences", p)
    }

    protected val opened = mutableListOf<Activity>()

    @Before
    fun before() {
        RuntimeEnvironment.getApplication()
            .registerActivityLifecycleCallbacks(
                object : android.app.Application.ActivityLifecycleCallbacks {
                    override fun onActivityCreated(a: Activity, b: android.os.Bundle?) {
                        opened += a
                    }

                    override fun onActivityStarted(a: Activity) {}

                    override fun onActivityResumed(a: Activity) {}

                    override fun onActivityPaused(a: Activity) {}

                    override fun onActivityStopped(a: Activity) {}

                    override fun onActivitySaveInstanceState(a: Activity, b: android.os.Bundle) {}

                    override fun onActivityDestroyed(a: Activity) {}
                }
            )
        // What the test before left halfway would otherwise be counted in this one, and take it below zero.
        val limit = System.currentTimeMillis() + 3000
        while (Actions.inRunning > 0 && System.currentTimeMillis() < limit) {
            thread.idle()
            Thread.sleep(30)
        }
        inRunning(0)
        Mail.forgetIt(c)
        Screen.toTell = null
        Screen.toCompose = false
    }

    protected fun list(): org.robolectric.android.controller.ActivityController<MainActivity> {
        val x = Robolectric.buildActivity(MainActivity::class.java).setup()
        waitFor("elenco") { c(x.get(), "Fattura di dicembre") && Mail.me != null && Mail.mailboxes.isNotEmpty() }
        return x
    }

    protected fun mailRow(x: MainActivity, subjectLine: String): Int {
        val l = views(x.window.decorView).first { it is ListView } as ListView
        return (0 until l.adapter.count).first {
            (l.getItemAtPosition(it) as? Row)?.head?.subjectLine?.contains(subjectLine) == true
        }
    }

    protected fun openUp(x: MainActivity, subjectLine: String): Reading {
        val l = views(x.window.decorView).first { it is ListView } as ListView
        val n = mailRow(x, subjectLine)
        l.performItemClick(null, n, n.toLong())
        val i = Shadows.shadowOf(x).nextStartedActivity
        val y = Robolectric.buildActivity(Reading::class.java, i).setup().get()
        waitFor("messaggio") { views(y.window.decorView).none { it is ProgressBar } && Actions.inRunning == 0 }
        return y
    }
}
