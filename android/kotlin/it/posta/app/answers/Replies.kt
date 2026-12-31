package it.posta.app

import android.text.InputFilter
import android.text.InputType
import android.view.*
import android.widget.LinearLayout
import org.json.*

/**
 * The section "Risposte" of the settings, as ReplySettings.tsx on the site: ready-made replies, and the automatic one.
 * Those with a look of their own, and those for everybody, are changed on the site.
 */
internal class Replies(private val s: SettingsScreen, place: LinearLayout) {
    private val v = s.v
    private val view = v.stack(0).also(place::addView)

    init {
        redraw(null)
        reload()
        Away(s, place)
        if (Mail.me?.optBoolean("manager") == true)
            place.addView(
                v.tab(
                    heading(s.tr("Per tutti")),
                    v.explain(
                            s.tr(
                                "Le risposte pronte condivise, e la risposta automatica di chi è via e non l’ha accesa."
                            )
                        )
                        .apply { layoutParams = spot() },
                    v.button(s.tr("Apri nel browser"), false, R.drawable.i_people, tall = 42) { onTheSite() }
                        .apply { layoutParams = spot(CORRECT, above = v.dp(10)) },
                )
            )
    }

    private fun heading(t: String) = v.caption(t, 17, true).apply { layoutParams = spot(below = v.dp(10)) }

    private fun onTheSite() = s.openInTheBrowser(Store.base(s) + "/?settings=risposte")

    private fun reload() = s.perform({ Api.obj(s, "GET", "/api/replies") }) { redraw(it) }

    private fun redraw(d: JSONObject?) {
        view.removeAllViews()
        val c =
            v.tab(
                heading(s.tr("Risposte pronte")),
                v.explain(
                        s.tr(
                            "Testi che scrivi spesso: si mettono nel messaggio con un tocco, con il nome del destinatario e i tuoi dati già al loro posto."
                        )
                    )
                    .apply { layoutParams = spot(below = v.dp(12)) },
            )
        val rows =
            d?.optJSONArray("own").subjects().map(::row) +
                d?.optJSONArray("shared").subjects().map { x ->
                    v.row(texts(x), v.caption(s.tr("condivisa§risposta"), 13, hue = v.col.muted))
                }
        if (d == null) c.addView(v.spin()) else if (rows.isNotEmpty()) c.addView(v.listing(rows))
        c.addView(
            v.button(s.tr("Nuova risposta pronta"), glyph = R.drawable.i_plus, tall = 42) { write(null) }
                .apply { layoutParams = spot(CORRECT) }
        )
        view.addView(c)
    }

    private fun texts(x: JSONObject) =
        v.stack(
                0,
                v.caption(x.optString("name"), 15.5, true, rows = 1),
                v.caption(Signatures.plainText(x), 13, hue = v.col.muted, rows = 1),
            )
            .apply { layoutParams = spot(0, bulk = 1f) }

    private fun row(x: JSONObject): View {
        val n = x.optString("name")
        val edit = { if (PlainText.of(x.optString("html")) == null) onTheSite() else write(x) }
        return v.row(
                texts(x),
                v.glyph(R.drawable.i_delete, s.tr("Elimina {0}", n), inner = 18) {
                    s.ask(s.tr("Eliminare “{0}”?", n), "", s.tr("Elimina"), true) {
                        s.perform({ Api.text(s, "DELETE", "/api/replies/" + Api.escape(x.optString("id"))) }) {
                            reload()
                        }
                    }
                },
            )
            .apply {
                accessibilityDelegate = Ui.PUSH
                setOnClickListener { edit() }
            }
    }

    /** `x` null: a new one. */
    private fun write(x: JSONObject?) {
        val f = Sheet(s, s.tr(if (x == null) "Nuova risposta pronta" else "Risposta pronta"))
        val before = x?.optString("name").orEmpty() to PlainText.of(x?.optString("html").orEmpty()).orEmpty()
        val name =
            v.inputField(
                    s.tr("Nome, per esempio “Invio del preventivo”"),
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                )
                .apply {
                    isSingleLine = true
                    setText(before.first)
                    filters = arrayOf(InputFilter.LengthFilter(100))
                }
        val text =
            v.inputField(
                    s.tr("Testo della risposta"),
                    InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                )
                .apply {
                    setText(before.second)
                    minLines = 6
                    gravity = Gravity.TOP
                    filters = arrayOf(InputFilter.LengthFilter(20_000))
                }
        f.body.addView(name)
        f.body.addView(text, spot(above = v.dp(10)))
        val fields =
            listOf(s.tr("destinatario§campo"), s.tr("oggetto§campo"), s.tr("oggi§campo"), s.tr("nome")).joinToString(
                "  "
            ) {
                "{{$it}}"
            }
        f.body.addView(v.explain(s.tr("Si compilano da soli: {0}", fields)).apply { setTextIsSelectable(true) })
        f.beforeClosing = {
            val touched = before != name.text.toString() to text.text.toString()
            if (touched) s.ask(s.tr("Butta via"), s.tr("Buttare le modifiche?"), s.tr("Butta via"), true) { f.shut() }
            touched
        }
        lateinit var ok: View
        ok =
            v.button(s.tr("Salva")) {
                val body =
                    JSONObject()
                        .put("name", name.text.toString().trim())
                        .put("html", PlainText.html(text.text.toString()))
                ok.isEnabled = false
                s.hideKeyboard()
                s.perform(
                    {
                        if (x == null) Api.text(s, "POST", "/api/replies", body)
                        else Api.text(s, "PUT", "/api/replies/" + Api.escape(x.optString("id")), body)
                    },
                    {
                        ok.isEnabled = true
                        s.showError(it)
                    },
                ) {
                    f.shut()
                    reload()
                }
            }
        f.push(ok)
        f.openUp()
    }
}
