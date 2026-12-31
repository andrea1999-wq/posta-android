package it.posta.app

import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import org.json.JSONObject

/**
 * Coming in with a link received from whoever runs the server: a new user, or an old one who needs a new password. As
 * web/src/signin.
 */
internal class Invitation(
    private val s: MainActivity,
    private val again: (said: String) -> Unit,
    private val inner: () -> Unit,
) {
    private val v = s.v
    /** The code, once the server has recognised it, and the name of whoever is coming back (null: a new user). */
    private var known: String? = null
    private var comesBack: String? = null
    private var pasting = false
    val open
        get() = known != null || pasting

    /** A link opened together with the server's address. */
    fun pending() {
        Store.of(s)
            .getString("invito", "")!!
            .takeIf { it.isNotEmpty() }
            ?.let { c ->
                Store.of(s).edit().remove("invito").commit()
                recognise(c) {
                    pasting = true
                    again(it)
                }
            }
    }

    fun paste() {
        pasting = true
        again("")
    }

    private fun recognise(code: String, no: (String) -> Unit) =
        s.perform({ Api.obj(s, "POST", "/auth/invite", JSONObject().put("code", code)) }, { no(Api.explain(s, it)) }) {
            known = code
            comesBack = it.str("username")
            pasting = false
            again("")
        }

    fun draw(down: (View, Number) -> Unit, said: String) {
        val c = known
        if (c != null) chooseHow(down, c) else pasteHere(down, said)
    }

    private fun middle(t: String) = v.caption(t, 15, hue = v.col.muted).apply { gravity = Gravity.CENTER }

    private fun mistake(said: String) =
        v.caption(said, 14, hue = v.col.danger).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }

    /** Where the link received is pasted. */
    private fun pasteHere(down: (View, Number) -> Unit, said: String) {
        down(middle(s.tr("Incolla il collegamento che hai ricevuto da chi gestisce il server.")), 6)
        val field =
            v.inputField(
                    s.tr("Collegamento"),
                    InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_URI or
                        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                )
                .apply {
                    isSingleLine = true
                    contentDescription = s.tr("Collegamento")
                }
        val wrong = mistake(said)
        down(field, 22)
        down(wrong, 4)
        down(
            v.button(s.tr("Continua")) {
                val t = field.text.toString().trim()
                val c = code(t)
                val base = if ('#' in t) Net.address(t) else null
                if (c == null) wrong.text = s.tr("Questo non è un invito di Posta.")
                else if (base != null && base != Store.base(s))
                    wrong.text = s.tr("Questo invito è per un altro server: tocca «Cambia server» e incollalo lì.")
                else {
                    wrong.text = ""
                    s.hideKeyboard()
                    recognise(c) { wrong.text = it }
                }
            },
            8,
        )
        down(
            v.button(s.tr("Indietro"), primary = false, bare = true) {
                pasting = false
                again("")
            },
            6,
        )
    }

    private fun chooseHow(down: (View, Number) -> Unit, code: String) {
        val newer = comesBack == null
        down(
            middle(
                comesBack?.let { s.tr("Ciao {0}, scegli una password nuova.", it) }
                    ?: s.tr("Sei stato invitato: scegli come entrare.")
            ),
            6,
        )
        val secret = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val label =
            v.inputField(
                s.tr("Nome utente"),
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                View.AUTOFILL_HINT_USERNAME,
            )
        val word = v.inputField("Password", secret)
        val twice = v.inputField(s.tr("Ripeti la password"), secret)
        if (newer) down(label, 22)
        down(word, if (newer) 10 else 22)
        down(twice, 10)
        down(
            v.caption(
                s.tr("Almeno {0} caratteri.", 8) +
                    if (newer) ""
                    else
                        " " +
                            s.tr(
                                "Gli altri dispositivi, gli assistenti, le passkey e la verifica in due passaggi saranno scollegati."
                            ),
                13,
                hue = v.col.muted,
            ),
            6,
        )
        val wrong = mistake("")
        down(wrong, 4)
        lateinit var ok: TextView
        val tryOut = tryOut@{
            if (word.text.toString() != twice.text.toString()) {
                wrong.text = s.tr("Le due password non coincidono")
                return@tryOut
            }
            wrong.text = ""
            ok.isEnabled = false
            s.hideKeyboard()
            s.perform(
                {
                    Api.text(
                        s,
                        "POST",
                        "/auth/invite/accept",
                        JSONObject()
                            .put("code", code)
                            .put("username", label.text.toString().trim())
                            .put("password", word.text.toString()),
                    )
                },
                {
                    ok.isEnabled = true
                    wrong.text = Api.explain(s, it)
                },
            ) {
                if (Store.signIn(s) == null) {
                    ok.isEnabled = true
                    wrong.text = s.tr("Il server non ha confermato l'accesso. Riprova.")
                } else {
                    Mail.forgetIt(s)
                    inner()
                }
            }
        }
        ok = v.button(if (newer) s.tr("Crea utente") else s.tr("Entra"), perform = tryOut)
        twice.imeOptions = EditorInfo.IME_ACTION_GO
        twice.setOnEditorActionListener { _, _, _ ->
            tryOut()
            true
        }
        down(ok, 8)
        down(
            v.button(s.tr("Annulla"), primary = false, bare = true) {
                known = null
                comesBack = null
                again("")
            },
            6,
        )
    }

    companion object {
        /** The code in a link, or by itself; null if it isn't one. */
        fun code(t: String) = Regex("^(?:\\S*#invito=)?([\\w-]{43})$").find(t.trim())?.groupValues?.get(1)
    }
}
