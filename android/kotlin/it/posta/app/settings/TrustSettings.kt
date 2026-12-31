package it.posta.app

import android.content.*
import android.net.Uri
import android.os.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.JSONObject

// Signatures and who is trusted: the permissions given and the domains. Part of SettingsScreen.

/** The signature of all the mailboxes and, for those with more than one, the different ones. */
internal fun SettingsScreen.signatures(): View {
    val c = v.tab(v.labelOf(tr("Firma")))
    val inner = v.stack(0)
    var mailbox: String? = null
    fun its() = Mail.prefs.optJSONObject("signatures") ?: JSONObject()
    fun label(id: String?) =
        if (id == null) tr("Tutte le caselle")
        else (Mail.mailboxes.find { it.id == id }?.label ?: "") + if (its().has(id)) " " + tr("(diversa)") else ""
    fun putIn(s: String?, then: () -> Unit = {}) {
        val id = mailbox
        if (id == null) Preferences.change(this, "signature", s ?: "", then)
        else
            Preferences.change(
                this,
                "signatures",
                JSONObject(its().toString()).apply { if (s == null) remove(id) else put(id, s) },
                then,
            )
    }
    lateinit var which: TextView
    fun reveal() {
        inner.removeAllViews()
        which.text = label(mailbox)
        val id = mailbox
        val itsOwn = id != null && its().has(id)
        if (id != null)
            inner.addView(
                v.chosen(tr("Firma diversa per questa casella"), itsOwn) { yes ->
                    putIn(if (yes) Mail.prefs.optString("signature") else null) { reveal() }
                }
            )
        if (id != null && !itsOwn) return
        val saved = if (id == null) Mail.prefs.optString("signature") else its().optString(id)
        val ok =
            v.button(tr("Salva"), tall = 42) {}
                .apply {
                    visibility = View.GONE
                    layoutParams = spot(CORRECT, above = v.dp(10))
                }
        val t =
            v.inputField(
                    tr("Nessuna firma"),
                    InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                )
                .apply {
                    setText(saved)
                    minLines = 3
                    gravity = Gravity.TOP
                    filters = arrayOf(InputFilter.LengthFilter(2000))
                    whenChanged { ok.visibility = if (it == saved) View.GONE else View.VISIBLE }
                }
        ok.setOnClickListener {
            hideKeyboard()
            putIn(t.text.toString()) {
                notice(tr("Firma salvata"))
                reveal()
            }
        }
        inner.addView(t)
        inner.addView(ok)
    }
    which =
        v.dropdown("", tr("Casella della firma")) {
            choose(
                tr("Casella della firma"),
                (listOf<String?>(null) + Mail.mailboxes.map { it.id }).map { id ->
                    Screen.Entry(label(id), chosen = id == mailbox) {
                        mailbox = id
                        reveal()
                    }
                },
            )
        }
    if (Mail.mailboxes.size > 1) c.addView(which, spot(below = v.dp(9)))
    c.addView(inner)
    reveal()
    return c
}

/**
 * Who has been allowed to know when their messages are opened. They are added from the message; without any, the box
 * isn't there.
 */
internal fun SettingsScreen.grants(): View {
    val c = v.tab().apply { visibility = View.GONE }
    fun reveal(l: List<String>) {
        c.removeAllViews()
        c.visibility = if (l.isEmpty()) View.GONE else View.VISIBLE
        c.addView(v.labelOf(tr("Possono sapere quando apri i loro messaggi")))
        c.addView(
            v.listing(
                l.map { n ->
                    v.row(
                        v.caption(n, 15.5, rows = 1).apply { layoutParams = spot(0, bulk = 1f) },
                        v.glyph(R.drawable.i_close, tr("Togli {0}", n), inner = 17) {
                            perform({
                                org.json
                                    .JSONArray(Api.text(this, "DELETE", "/api/pixel-allowed/" + Uri.encode(n)))
                                    .strings()
                            }) {
                                Mail.forget(this)
                                reveal(it)
                            }
                        },
                    )
                }
            )
        )
    }
    // A server not updated yet doesn't have the list.
    perform({ org.json.JSONArray(Api.text(this, "GET", "/api/pixel-allowed")).strings() }, {}) { reveal(it) }
    return c
}

/** The domains whose images show without asking. */
internal fun SettingsScreen.domains(): View {
    val c = v.tab(v.labelOf(tr("Mostra sempre le immagini di")))
    val list = v.stack(0).apply { addView(v.explain(tr("Carico…"))) }
    val inputField =
        v.inputField(
                "example.com",
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_URI or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            )
            .apply {
                contentDescription = tr("Dominio da ammettere")
                isSingleLine = true
                filters = arrayOf(InputFilter.LengthFilter(300))
            }
    fun reveal(l: List<JSONObject>) {
        list.removeAllViews()
        if (l.isEmpty())
            list.addView(
                v.explain(tr("Nessuno: le immagini restano bloccate finché non le chiedi tu.")).apply {
                    layoutParams = spot(below = v.dp(10))
                }
            )
        else
            list.addView(
                v.listing(
                    l.map { d ->
                        val n = d.optString("display")
                        v.row(
                            v.caption(n, 15.5, rows = 1).apply { layoutParams = spot(0, bulk = 1f) },
                            v.glyph(R.drawable.i_close, tr("Togli {0}", n), inner = 17) {
                                perform({
                                    org.json
                                        .JSONArray(
                                            Api.text(
                                                this,
                                                "DELETE",
                                                "/api/image-domains/" + Uri.encode(d.optString("domain")),
                                            )
                                        )
                                        .subjects()
                                }) {
                                    Mail.forget(this)
                                    reveal(it)
                                }
                            },
                        )
                    }
                )
            )
    }
    c.addView(list)
    c.addView(
        v.row(
            inputField.apply { layoutParams = spot(0, bulk = 1f) },
            v.button(tr("Aggiungi"), false) {
                    val d = inputField.text.toString().trim()
                    if (d.isNotEmpty()) {
                        hideKeyboard()
                        perform({
                            org.json
                                .JSONArray(Api.text(this, "POST", "/api/image-domains", JSONObject().put("domain", d)))
                                .subjects()
                        }) {
                            Mail.forget(this)
                            inputField.setText("")
                            reveal(it)
                        }
                    }
                }
                .apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } },
        )
    )
    c.addView(
        v.explain(
            tr("Vale anche per i sottodomini, mai per i messaggi che falliscono il controllo del mittente (DMARC).")
        )
    )
    perform(
        { Api.listing(this, "/api/image-domains") },
        {
            list.removeAllViews()
            list.addView(v.caption(Api.explain(this, it), 14, hue = v.col.danger))
        },
    ) {
        reveal(it)
    }
    return c
}
