package it.posta.app

import android.content.Intent
import android.os.Bundle
import android.text.*
import android.view.View
import android.widget.*
import org.json.*

/**
 * Where a signature, or a template, is made: its name, the text with the same bar as a message, the ready layouts and
 * the icons of the services. It saves by itself.
 */
class SignatureEditor : Screen() {
    override val widest
        get() = 840

    private lateinit var x: JSONObject
    private lateinit var label: EditText
    private lateinit var text: EditorView
    private lateinit var state: TextView
    private lateinit var footer: View
    /** As the server has it. */
    private var saved = ""
    private var saving = false
    private var design: Any = JSONObject.NULL
    /** The picture chosen is for the panel, not for the text. */
    private var forPanel = false
    private val tick = Runnable { save() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        x = Signatures.all.find { it.optString("id") == intent.getStringExtra("firma") } ?: return finish()
        design = x.opt("design") ?: JSONObject.NULL
        state = v.caption("", 13, hue = v.col.muted, rows = 1)
        label =
            v.inputField(tr("Nome"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply {
                setText(this@SignatureEditor.x.optString("name"))
                isSingleLine = true
                contentDescription = tr("Nome")
                filters = arrayOf(InputFilter.LengthFilter(60))
                whenChanged { later() }
            }
        text = EditorView(this, fills = true)
        val template = Signatures.template(x)
        val tools =
            v.row(
                v.button(tr("Modelli"), false, R.drawable.i_table, tall = 42) { panel("layout") },
                v.button(tr("Icone dei social"), false, R.drawable.i_people, tall = 42) { panel("social") }
                    .apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } },
            )
        if (!template)
            tools.addView(
                v.button(tr("Salva come modello"), false, R.drawable.i_copy, tall = 42, perform = ::asTemplate),
                spot(CORRECT).apply { marginStart = v.dp(8) },
            )
        footer =
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(v.dp(14), v.dp(8), v.dp(14), v.dp(8))
                clipToPadding = false
                addView(tools)
            }
        reveal(
            v.stack(
                0,
                bar(if (template) tr("Modello") else tr("Firma"), state),
                v.stack(0, label, Bar(this, text, ::pickPhoto).view).apply { setPadding(v.dp(16), 0, v.dp(16), 0) },
                text.apply { layoutParams = spot(FULL, 0, 1f) },
                footer,
            )
        )
        text.onEditorMessage = ::onEditorMessage
        text.start(x.optString("html"))
        saved = print()
    }

    private fun onEditorMessage(t: String, y: Any?) {
        when (t) {
            // An empty one starts from the layouts.
            "pronto" -> {
                val still = saved == print(x.optString("html"))
                if (still) saved = print()
                if (Page.placeholder(text.html)) panel("layout")
            }
            "html" -> later()
            "disegno" -> {
                design = y ?: JSONObject.NULL
                later()
            }
            "scegliFoto" -> {
                forPanel = true
                choosePicture()
            }
            "illeggibile" -> notice(tr("Immagine non leggibile"))
            "pannello" -> {
                footer.visibility = if (y == true) View.GONE else View.VISIBLE
                hideKeyboard()
            }
        }
    }

    private fun panel(kind: String) {
        val m = Mail.mailboxes.find { it.id == x.str("accountId") } ?: Mail.mailboxes.firstOrNull()
        val templates = Signatures.all.filter { Signatures.template(it) && it.optString("id") != x.optString("id") }
        text.panel(
            kind,
            if (kind == "layout") tr("Modelli") else tr("Icone dei social"),
            JSONObject()
                .put("design", design as? JSONObject ?: JSONObject())
                .put("name", m?.store?.optString("displayName") ?: "")
                .put("email", m?.email ?: "")
                .put("templates", JSONArray(templates))
                .put("widest", Signatures.using().optInt("photo", 800)),
        )
    }

    // ---- pictures ----

    private fun pickPhoto() {
        forPanel = false
        choosePicture()
    }

    @Suppress("DEPRECATION")
    private fun choosePicture() =
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
            2,
        )

    @Deprecated("")
    override fun onActivityResult(n: Int, outcome: Int, i: Intent?) {
        val u = i?.data?.takeIf { outcome == RESULT_OK && it.scheme == "content" && it.authority != packageName }
        val panel = forPanel
        forPanel = false
        if (u == null) {
            if (panel) text.call("pictureChosen", null)
            return
        }
        perform({ Photo.read(this, u) }) { src ->
            if (src == null) notice(tr("Immagine non leggibile"))
            if (panel) text.call("pictureChosen", src)
            else if (src != null) {
                text.inText()
                text.call("insertImage", src, Signatures.using().optInt("photo", 800), START)
            }
        }
    }

    // ---- saving ----

    private fun print(html: String = text.html) = label.text.toString().trim() + "\u0000" + html + "\u0000" + design

    private fun now() =
        JSONObject(x.toString()).put("html", text.html).put("design", design).apply {
            label.text.toString().trim().let { if (it.isNotEmpty()) put("name", it) }
        }

    private fun later() {
        THREAD.removeCallbacks(tick)
        THREAD.postDelayed(tick, EVERY)
    }

    private fun save(then: () -> Unit = {}) {
        val p = print()
        if (p == saved) return then()
        if (saving) return later()
        saving = true
        val y = now()
        perform(
            { Signatures.save(this, y) },
            { e ->
                saving = false
                if (isFinishing) return@perform
                state.text = tr("Non salvato, riprovo")
                later()
            },
        ) {
            saving = false
            saved = p
            state.text = tr("Salvata")
            if (print() != p) later()
            then()
        }
    }

    private fun asTemplate() = text.read {
        perform({
            Signatures.save(this, now().apply { remove("id") }.put("accountId", JSONObject.NULL).put("template", true))
        }) {
            notice(tr("Modello salvato"))
        }
    }

    override fun back() {
        if (text.panel) {
            text.call("closePanel")
            return
        }
        text.read {
            THREAD.removeCallbacks(tick)
            if (print() == saved) return@read finish()
            val y = now()
            perform({ Signatures.save(this, y) }) {
                saved = print()
                finish()
            }
        }
    }

    /** Behind another app it may be closed at any moment. */
    override fun onStop() {
        super.onStop()
        if (!::text.isInitialized || isFinishing || saving || print() == saved) return
        val y = now()
        val p = print()
        val c = applicationContext
        THREADS.execute {
            try {
                Signatures.save(c, y)
                THREAD.post { saved = p }
            } catch (e: Exception) {
                android.util.Log.i("Posta", "signature: $e")
            }
        }
    }

    override fun onDestroy() {
        THREAD.removeCallbacks(tick)
        if (::text.isInitialized) text.destroy()
        super.onDestroy()
    }

    private companion object {
        const val EVERY = 1500L
        /** How wide a picture is seen at first. */
        const val START = 120
    }
}
