package it.posta.app

import android.graphics.Typeface
import android.text.InputType
import android.view.View
import android.widget.*
import org.json.*

/**
 * Mask addresses: new addresses that forward to one's own mailbox, made by DuckDuckGo and Firefox Relay with the
 * account one has there. Like web/src/settings/components/MaskSettings.tsx.
 */
internal class Masks(private val s: Screen, body: LinearLayout) {
    private val v = s.v
    private val services = listOf("duck" to "DuckDuckGo", "relay" to "Firefox Relay")
    private val note =
        v.inputField(
                s.tr("Per esempio il nome del negozio"),
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            )
            .apply {
                isSingleLine = true
                contentDescription = s.tr("A chi lo dai (facoltativo)")
            }
    private val accounts = v.tab()
    private val made = v.tab().apply { visibility = View.GONE }

    init {
        body.addView(
            v.explain(
                    s.tr(
                        "Un indirizzo maschera è un indirizzo nuovo che inoltra alla tua casella: lo dai a negozi e siti al posto del tuo, e se arriva troppa pubblicità lo spegni. Li fanno DuckDuckGo e Firefox Relay, con l'account che hai lì."
                    )
                )
                .apply { layoutParams = spot(side = v.dp(8), below = v.dp(12)) }
        )
        body.addView(v.tab(v.labelOf(s.tr("A chi lo dai (facoltativo)")), note))
        body.addView(accounts)
        body.addView(made)
        accounts.addView(v.spin())
        s.perform(
            { Api.obj(s, "GET", "/api/masks") },
            {
                accounts.removeAllViews()
                accounts.addView(v.caption(Api.explain(s, it), 14, hue = v.col.danger))
            },
            ::show,
        )
    }

    private fun name(service: String) = services.find { it.first == service }?.second ?: service

    private fun copyOut(t: String) =
        v.row(
                v.caption(t, 14.5).apply {
                    typeface = Typeface.MONOSPACE
                    setTextIsSelectable(true)
                    layoutParams = spot(0, bulk = 1f)
                },
                v.button(s.tr("Copia"), false, tall = 40) { s.copyOut(t) }
                    .apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } },
            )
            .apply { layoutParams = spot(below = v.dp(4)) }

    /** What the server answered: the accounts linked and the addresses made, the newest first. */
    private fun show(j: JSONObject) {
        accounts.removeAllViews()
        val linked = j.optJSONArray("linked").subjects()
        for ((i, x) in services.withIndex()) {
            val (service, label) = x
            val l = linked.find { it.optString("service") == service }
            if (i > 0)
                accounts.addView(v.line().apply { layoutParams = spot(FULL, 1, above = v.dp(12), below = v.dp(12)) })
            accounts.addView(v.caption(label, 16.5, true))
            accounts.addView(
                v.explain(
                    if (l == null) s.tr("non collegato") else l.optString("label").ifEmpty { s.tr("collegato") }
                )
            )
            accounts.addView(
                (if (l == null) v.row(v.button(s.tr("Collega"), false, tall = 40) { link(service) })
                    else
                        v.row(
                            v.button(s.tr("Nuovo indirizzo"), tall = 40) { fresh(service) },
                            v.button(s.tr("Scollega"), false, red = true, tall = 40) {
                                    s.ask(
                                        s.tr("Scollega"),
                                        s.tr("Scollegare {0}?", label) +
                                            "\n\n" +
                                            s.tr("Gli indirizzi già fatti restano nell'elenco e continuano a funzionare."),
                                        s.tr("Scollega"),
                                        true,
                                    ) {
                                        s.perform({ Api.obj(s, "DELETE", "/api/masks/services/$service") }, done = ::show)
                                    }
                                }
                                .apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } },
                        ))
                    .apply { layoutParams = spot(above = v.dp(10)) }
            )
        }
        made.removeAllViews()
        val l = j.optJSONArray("addresses").subjects()
        made.visibility = if (l.isEmpty()) View.GONE else View.VISIBLE
        if (l.isEmpty()) return
        made.addView(v.labelOf(s.tr("Indirizzi già fatti")))
        for ((i, x) in l.withIndex()) {
            if (i > 0) made.addView(v.line().apply { layoutParams = spot(FULL, 1, above = v.dp(10), below = v.dp(10)) })
            val address = x.optString("address")
            val id = Api.escape(x.optString("id"))
            made.addView(copyOut(address))
            made.addView(
                v.explain(
                    listOf(
                            x.optString("note"),
                            name(x.optString("service")),
                            x.str("createdAt")?.let { When.formatted(s, "dMMMyyyy", instant(it)) }.orEmpty(),
                        )
                        .filter { it.isNotEmpty() }
                        .joinToString(" · ")
                )
            )
            made.addView(
                v.row(
                        v.button(s.tr("Nota"), false, tall = 40) { describe(id, x.optString("note")) },
                        v.button(s.tr("Togli"), false, red = true, tall = 40) {
                                s.ask(
                                    s.tr("Togli"),
                                    s.tr("Togliere {0} dall'elenco?", address) +
                                        "\n\n" +
                                        s.tr(
                                            "Sparisce solo da questo elenco: l'indirizzo continua a inoltrare finché non lo spegni su {0}.",
                                            name(x.optString("service")),
                                        ),
                                    s.tr("Togli"),
                                    true,
                                ) {
                                    s.perform({ Api.obj(s, "DELETE", "/api/masks/addresses/$id") }, done = ::show)
                                }
                            }
                            .apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } },
                    )
                    .apply { layoutParams = spot(above = v.dp(8)) }
            )
        }
    }

    /** A new address: made, copied and put on top of the list. */
    private fun fresh(service: String) {
        s.hideKeyboard()
        val j = JSONObject().put("service", service).put("note", note.text.toString())
        s.perform({ Api.obj(s, "POST", "/api/masks/addresses", j) }) { r ->
            note.setText("")
            show(r)
            r.optJSONObject("made")?.optString("address")?.let(s::copyOut)
        }
    }

    private fun describe(id: String, old: String) {
        val f = Sheet(s, s.tr("A chi l'hai dato?"))
        val t =
            v.inputField(
                    s.tr("Per esempio il nome del negozio"),
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                )
                .apply {
                    isSingleLine = true
                    setText(old)
                    contentDescription = s.tr("A chi l'hai dato?")
                }
        f.body.addView(t)
        f.push(
            v.button(s.tr("Annulla"), false) { f.shut() },
            v.button(s.tr("Salva")) {
                s.hideKeyboard()
                val j = JSONObject().put("note", t.text.toString())
                s.perform({ Api.obj(s, "PUT", "/api/masks/addresses/$id", j) }) {
                    f.shut()
                    show(it)
                }
            },
        )
        f.openUp()
    }

    /** DuckDuckGo: the name, then the phrase it sends by mail. Firefox Relay: its token. */
    private fun link(service: String) {
        val f = Sheet(s, s.tr("Collega {0}", name(service)))
        val plain = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        fun done(j: JSONObject) {
            f.shut()
            show(j)
        }
        if (service == "relay") {
            val token =
                v.inputField("", plain).apply {
                    isSingleLine = true
                    contentDescription = s.tr("Il token di Firefox Relay")
                }
            f.body.addView(
                v.tab(
                    v.labelOf(s.tr("Il token di Firefox Relay")),
                    token,
                    v.explain(
                        s.tr(
                            "Lo trovi su relay.firefox.com, nelle impostazioni del tuo account, alla voce «API Key»: copialo e incollalo qui."
                        )
                    ),
                )
            )
            f.push(
                v.button(s.tr("Annulla"), false) { f.shut() },
                v.button(s.tr("Collega")) {
                    s.hideKeyboard()
                    val j = JSONObject().put("token", token.text.toString())
                    s.perform({ Api.obj(s, "POST", "/api/masks/services/relay", j) }, done = ::done)
                },
            )
            f.openUp()
            return
        }
        val user =
            v.inputField("nome@duck.com", plain).apply {
                isSingleLine = true
                contentDescription = s.tr("Il tuo indirizzo Duck")
            }
        val phrase =
            v.inputField("", plain).apply {
                isSingleLine = true
                contentDescription = s.tr("La frase che ti è arrivata per mail")
            }
        val second =
            v.tab(
                    v.labelOf(s.tr("La frase che ti è arrivata per mail")),
                    phrase,
                    v.explain(
                        s.tr(
                            "DuckDuckGo l'ha mandata al tuo indirizzo Duck, che la inoltra alla tua casella: la trovi fra la posta appena arrivata."
                        )
                    ),
                )
                .apply { visibility = View.GONE }
        f.body.addView(v.tab(v.labelOf(s.tr("Il tuo indirizzo Duck")), user))
        f.body.addView(second)
        lateinit var go: TextView
        go =
            v.button(s.tr("Mandami il codice")) {
                s.hideKeyboard()
                val j = JSONObject().put("username", user.text.toString())
                if (second.visibility != View.VISIBLE)
                    s.perform({ Api.obj(s, "POST", "/api/masks/services/duck/code", j) }) {
                        user.isEnabled = false
                        second.visibility = View.VISIBLE
                        go.text = s.tr("Collega")
                    }
                else
                    s.perform(
                        { Api.obj(s, "POST", "/api/masks/services/duck", j.put("code", phrase.text.toString())) },
                        done = ::done,
                    )
            }
        f.push(v.button(s.tr("Annulla"), false) { f.shut() }, go)
        f.openUp()
    }
}
