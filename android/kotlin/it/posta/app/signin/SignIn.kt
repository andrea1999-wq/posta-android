package it.posta.app

import android.content.Intent
import android.graphics.*
import android.graphics.drawable.Drawable
import android.net.Uri
import android.text.InputType
import android.util.Base64
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONObject

/** Signing in: user name and password here, or fingerprint, face or PIN in the browser. */
internal class SignIn(private val s: MainActivity, private val inner: () -> Unit) {
    private val v = s.v
    private val tab =
        v.stack(28).apply {
            background = v.rounded(v.col.veiled(v.col.surface, .91f), 36, v.col.edging)
            elevation = v.dp(if (v.col.dark) 0 else 10).toFloat()
        }
    private var ways = JSONObject()
    private var newer = false
    private val invitation: Invitation = Invitation(s, ::redraw, inner)

    init {
        redraw()
        val outside =
            v.stack(
                    0,
                    tab.apply {
                        layoutParams = spot(minOf(v.dp(400), s.resources.displayMetrics.widthPixels - v.dp(40)))
                    },
                    v.button(s.tr("Cambia server"), bare = true, primary = false) {
                            s.startActivity(Intent(s, SettingsScreen::class.java))
                        }
                        .apply { layoutParams = spot(CORRECT, above = v.dp(10)) },
                )
                .apply {
                    gravity = Gravity.CENTER
                    v.dp(20).let { setPadding(it, it, it, it) }
                }
        s.reveal(
            ScrollView(s).apply {
                background = Backdrop(v)
                isFillViewport = true
                sideBar(v)
                addView(outside)
            }
        )
        s.perform({ Api.obj(s, "GET", "/auth/methods") }, {}) {
            ways = it
            /* On the very first start there is nobody yet: the registration opens straight away. */ if (
                it.optBoolean("registrationCode")
            )
                newer = true
            if (!invitation.open && (it.optBoolean("passkey") || it.optBoolean("registration"))) redraw()
        }
        invitation.pending()
    }

    private fun redraw(said: String = "") {
        val texts = tab.writtenAll()
        tab.removeAllViews()
        fun down(x: View, n: Number = 10) = tab.addView(x, spot(above = v.dp(n)))
        tab.addView(
            ImageView(s).apply {
                setImageResource(R.mipmap.icon)
                clipToOutline = true
                outlineProvider =
                    object : ViewOutlineProvider() {
                        override fun getOutline(x: View, o: Outline) =
                            o.setRoundRect(0, 0, x.width, x.height, v.dp(16).toFloat())
                    }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            spot(v.dp(68), v.dp(68), above = v.dp(8)).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        down(v.caption("Posta", 28, true).apply { gravity = Gravity.CENTER }, 12)
        if (invitation.open) {
            invitation.draw(::down, said)
            return
        }
        down(
            v.caption(
                    if (newer) s.tr("Crea il tuo accesso.") else s.tr("La tua posta, sul tuo server."),
                    15,
                    hue = v.col.muted,
                )
                .apply { gravity = Gravity.CENTER },
            6,
        )
        val secret = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val plain = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val label = v.inputField(s.tr("Nome utente"), plain, View.AUTOFILL_HINT_USERNAME)
        val word = v.inputField("Password", secret, View.AUTOFILL_HINT_PASSWORD)
        val again = v.inputField(s.tr("Ripeti la password"), secret)
        val withStartup = newer && ways.optBoolean("registrationCode")
        val signInCode =
            v.inputField(if (newer) s.tr("Codice di avvio") else s.tr("Codice di verifica o di recupero"), plain)
                .apply { visibility = if (withStartup) View.VISIBLE else View.GONE }
        val mistake =
            v.caption("", 14, hue = v.col.danger).apply {
                gravity = Gravity.CENTER
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        texts.getOrNull(0)?.let(label::setText)
        texts.getOrNull(1)?.let(word::setText)
        down(label, 22)
        down(word)
        if (newer) {
            down(again)
            down(v.caption(s.tr("Almeno {0} caratteri.", 8), 13, hue = v.col.muted), 6)
        }
        down(signInCode)
        if (withStartup)
            down(
                v.caption(
                    s.tr("È scritto nel registro del server: così solo chi lo gestisce può creare il primo utente."),
                    13,
                    hue = v.col.muted,
                ),
                6,
            )
        lateinit var enter: TextView
        val tryOut = tryOut@{
            if (newer && word.text.toString() != again.text.toString()) {
                mistake.text = s.tr("Le due password non coincidono")
                return@tryOut
            }
            mistake.text = ""
            enter.isEnabled = false
            s.hideKeyboard()
            val j =
                JSONObject()
                    .put("username", label.text.toString().trim())
                    .put("password", word.text.toString())
                    .put("code", signInCode.text.toString().trim())
            s.perform(
                { Api.text(s, "POST", if (newer) "/auth/password/register" else "/auth/password/login", j) },
                { e ->
                    enter.isEnabled = true
                    if (e is Api.Failure && e.needsCode) {
                        if (signInCode.visibility == View.VISIBLE) mistake.text = e.message
                        signInCode.visibility = View.VISIBLE
                        signInCode.setText("")
                        signInCode.requestFocus()
                    } else mistake.text = Api.explain(s, e)
                },
            ) {
                if (Store.signIn(s) == null) {
                    enter.isEnabled = true
                    mistake.text = s.tr("Il server non ha confermato l'accesso. Riprova.")
                } else {
                    Mail.forgetIt(s)
                    inner()
                }
            }
        }
        down(mistake, 4)
        enter = v.button(if (newer) s.tr("Crea utente") else s.tr("Entra"), perform = tryOut)
        for (c in listOf(if (newer) again else word, signInCode)) {
            c.imeOptions = EditorInfo.IME_ACTION_GO
            c.setOnEditorActionListener { _, _, _ ->
                tryOut()
                true
            }
        }
        down(enter, 8)
        if (ways.optBoolean("passkey") && !newer)
            down(
                v.button(s.tr("Entra con impronta, volto o PIN"), false, R.drawable.i_fingerprint) {
                    FromTheBrowser.go(s)
                }
            )
        if (ways.optBoolean("registration") && !ways.optBoolean("registrationCode"))
            down(
                v.button(
                    if (newer) s.tr("Ho già un utente") else s.tr("Crea un utente"),
                    primary = false,
                    bare = true,
                ) {
                    newer = !newer
                    redraw()
                },
                6,
            )
        if (!withStartup) down(v.button(s.tr("Ho un invito"), primary = false, bare = true) { invitation.paste() }, 0)
    }

    private fun LinearLayout.writtenAll() =
        (0 until childCount).map { getChildAt(it) }.filterIsInstance<EditText>().map { it.text.toString() }

    /** The two patches of colour behind the card. */
    private class Backdrop(private val v: Ui) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun draw(k: Canvas) {
            val b = bounds
            k.drawColor(v.col.bottom)
            fun stain(x: Float, y: Float, r: Float, c: Int, a: Float) {
                p.shader = RadialGradient(x, y, r, v.col.veiled(c, a), v.col.veiled(c, 0f), Shader.TileMode.CLAMP)
                k.drawRect(b, p)
            }
            stain(b.width() * .12f, 0f, b.width() * .95f, 0xFF0A64F0.toInt(), .28f)
            stain(b.width().toFloat(), b.height().toFloat(), b.width() * .95f, 0xFF7C4BD0.toInt(), .26f)
        }

        override fun setAlpha(a: Int) {}

        override fun setColorFilter(c: ColorFilter?) {}

        @Deprecated("") override fun getOpacity() = PixelFormat.OPAQUE
    }
}

/**
 * Sign-in done in the phone's browser, where passkeys work with any server. What comes back is a code valid for two
 * minutes and only once, and only together with the secret that stayed here (like PKCE).
 */
internal object FromTheBrowser {
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun fingerprint(secret: String) = b64(MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()))

    fun go(s: Screen) {
        val secret = b64(ByteArray(32).also { SecureRandom().nextBytes(it) })
        Store.of(s).edit().putString("segreto", secret).putLong("segretoDa", System.currentTimeMillis()).commit()
        s.openInTheBrowser(Store.base(s) + "/?app=" + fingerprint(secret))
    }

    fun comeBack(s: Screen, u: Uri, done: () -> Unit) {
        val d = Store.of(s)
        val secret = d.getString("segreto", null)
        val from = d.getLong("segretoDa", 0)
        d.edit().remove("segreto").remove("segretoDa").commit()
        val signInCode = u.getQueryParameter("code") ?: return
        // Only if the sign-in started from here, and recently.
        if (secret == null || System.currentTimeMillis() - from !in 0..900_000 || Store.signIn(s) != null) return
        s.perform({
            Api.text(s, "POST", "/auth/app/token", JSONObject().put("code", signInCode).put("verifier", secret))
        }) {
            if (Store.signIn(s) != null) {
                Mail.forgetIt(s)
                done()
            } else s.notice(s.tr("Il server non ha confermato l'accesso. Riprova."))
        }
    }
}
