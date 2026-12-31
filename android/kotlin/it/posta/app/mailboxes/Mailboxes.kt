package it.posta.app

import android.text.*
import android.view.*
import android.widget.*
import org.json.*

/**
 * The connected mailboxes: adding, changing and removing them. Same flow as
 * web/src/mailboxes/components/AccountsDialog.tsx.
 */
internal class Mailboxes(private val s: Screen, private val onChange: () -> Unit) {
    private val v = s.v
    private val f = Sheet(s, s.tr("Caselle"), whole = true)
    private val providers = Providers.available(s)

    init {
        if (Mail.mailboxes.isEmpty()) addMailbox() else list()
        f.openUp()
    }

    private fun reload(then: () -> Unit) =
        s.perform({ Api.listing(s, "/api/accounts") }) { l ->
            val before = Mail.mailboxes.associateBy { it.id }
            Mail.mailboxes = l.map { Mailbox(it).apply { folders = before[id]?.folders } }
            onChange()
            then()
        }

    private fun list() {
        f.emptyOut()
        f.heading(s.tr("Caselle"))
        f.beforeClosing = { false }
        if (Mail.mailboxes.isEmpty())
            f.body.addView(v.emptyOne(R.drawable.i_mailboxes, s.tr("Ancora nessuna casella.")))
        for (c in Mail.mailboxes) f.body.addView(
            v.tab(
                v.row(
                    View(s).apply {
                        background = v.rounded(c.hue, 99)
                        layoutParams = spot(v.dp(14), v.dp(14)).apply { marginEnd = v.dp(13) }
                    },
                    v.stack(
                            0,
                            v.caption(c.label.ifBlank { c.email }, 17, true, rows = 1),
                            v.caption(
                                c.email + " · " + c.store.optJSONObject("imap")?.optString("host"),
                                13,
                                hue = v.col.muted,
                                rows = 1,
                            ),
                        )
                        .apply { layoutParams = spot(0, bulk = 1f) },
                    v.glyph(R.drawable.i_write, s.tr("Modifica"), inner = 18) { EventForm(c) },
                    v.glyph(R.drawable.i_delete, s.tr("Togli"), inner = 18) {
                        s.ask(
                            s.tr("Togli"),
                            s.tr("Togliere {0}? La posta sul server resta dov'è.", c.label.ifBlank { c.email }),
                            s.tr("Togli"),
                            true,
                        ) {
                            // With mail still outgoing the server refuses and says what to do.
                            s.perform({ Api.text(s, "DELETE", "/api/accounts/" + Api.escape(c.id)) }) {
                                if (Mail.place.mailbox == c.id) Mail.emptyOut(Where())
                                reload(::list)
                            }
                        }
                    },
                )
            )
        )
        f.body.addView(
            v.explain(s.tr("Password e accessi restano cifrati sul server e non tornano mai al browser.")).apply {
                setPadding(v.dp(8), 0, v.dp(8), 0)
            }
        )
        f.push(v.button(s.tr("Aggiungi casella"), glyph = R.drawable.i_plus, perform = ::addMailbox))
    }

    private fun addMailbox() {
        EventForm(null)
    }

    /** A mailbox that is new or to be changed. */
    private inner class EventForm(private val old: Mailbox?) {
        private val site0 = old?.store?.str("oauth")
        private val m: JSONObject =
            if (old != null)
                JSONObject(old.store.toString()).apply {
                    for (k in listOf("imap", "smtp")) getJSONObject(k).put("password", "")
                }
            else {
                val d = Mail.me?.optJSONObject("accountDefaults") ?: JSONObject()
                fun server(k: String, port: Int) =
                    (d.optJSONObject(k)?.let { JSONObject(it.toString()) }
                            ?: JSONObject().put("host", "").put("port", port).put("tls", "tls").put("user", ""))
                        .put("password", "")
                JSONObject()
                    .put("name", d.optString("name"))
                    .put("displayName", d.optString("displayName"))
                    .put("email", d.optString("email"))
                    .put("color", Tints.suggest(Mail.mailboxes.map { it.store.optString("color") }))
                    .put("imap", server("imap", 993))
                    .put("smtp", server("smtp", 465))
                    .put("appendSent", true)
            }
        private val email
            get() = m.optString("email").trim()

        private var service: Provider? = old?.let {
            Providers.fromServer(providers, m.getJSONObject("imap").optString("host"))
        }
        private var withPassword = old != null && site0 == null && service?.imap != null
        private var byHand = false
        private var found: JSONObject? = null
        private var confirmed = false
        private var turn = 0
        private var details = old != null
        /** Chosen here and not kept yet; null: left as it was. */
        private var sound: String? = null
        private val site
            get() = site0 ?: if (withPassword) null else service?.site

        init {
            if (old != null) signIn() else address()
        }

        private fun inputField(
            label: String,
            amount: String,
            kind: Int,
            help: String = "",
            fill: String? = null,
            change: (String) -> Unit,
        ) =
            v.stack(
                    0,
                    v.labelOf(label),
                    v.inputField(help, kind, fill).apply {
                        setText(amount)
                        isSingleLine = true
                        contentDescription = label
                        whenChanged(change)
                    },
                )
                .apply { layoutParams = spot(below = v.dp(14)) }

        private fun letGo() {
            f.beforeClosing = {
                turn++
                if (Mail.mailboxes.isEmpty()) false
                else {
                    list()
                    true
                }
            }
        }

        private fun writeEmail(addMailbox: String) {
            turn++
            val before = m.optString("email")
            m.put("email", addMailbox)
            // In a mailbox already connected only the address shown changes, not the name used to sign in.
            if (old != null) return
            if (m.optString("name").let { it.isEmpty() || it == before }) m.put("name", addMailbox)
            for (k in listOf("imap", "smtp")) m.getJSONObject(k).run {
                if (optString("user").let { it.isEmpty() || it == before }) put("user", addMailbox)
            }
            service?.let { if (!byHand) Providers.withProvider(m, it) }
        }

        private fun address() {
            f.emptyOut()
            f.heading(s.tr("Nuova casella"))
            f.inTop()
            letGo()
            val signIns = Mail.signIns
            if (signIns.isNotEmpty())
                f.body.addView(
                    v.tab().apply {
                        signIns.forEachIndexed { i, who ->
                            addView(
                                FromTheSite(
                                        f,
                                        who,
                                        {
                                            JSONObject()
                                                .put("email", "")
                                                .put("displayName", m.optString("displayName"))
                                                .put("color", m.optString("color"))
                                        },
                                        short = true,
                                        done = ::finished,
                                    )
                                    .view
                                    .apply { layoutParams = spot(above = if (i > 0) v.dp(9) else 0) }
                            )
                        }
                    }
                )
            lateinit var ok: TextView
            f.body.addView(
                v.tab(
                    inputField(
                            if (signIns.isEmpty()) s.tr("Scrivi il tuo indirizzo")
                            else s.tr("Oppure scrivi il tuo indirizzo"),
                            m.optString("email"),
                            MAIL,
                            s.tr("nome@example.com"),
                            View.AUTOFILL_HINT_EMAIL_ADDRESS,
                        ) {
                            writeEmail(it)
                            ok.isEnabled = true
                            ok.text = s.tr("Continua")
                        }
                        .apply { layoutParams = spot() },
                    v.explain(
                        s.tr(
                            "Il servizio lo riconosco io. Se il dominio è tuo cerco i server chiedendo solo del dominio, mai dell'indirizzo intero."
                        )
                    ),
                )
            )
            f.body.addView(v.labelOf(s.tr("O scegli il servizio")).apply { setPadding(v.dp(8), v.dp(6), 0, 0) })
            f.body.addView(
                v.grid(
                    providers.filter { it.first }.map { x -> x.label to { useProvider(x) } } +
                        (s.tr("Altri…") to
                            {
                                s.choose(
                                    s.tr("Altri servizi"),
                                    providers
                                        .filter { !it.first }
                                        .map { x ->
                                            Screen.Entry(x.label, logo = Logos.full(x.id)) { useProvider(x) }
                                        } +
                                        Screen.Entry(s.tr("Scrivo i server a mano"), R.drawable.i_write) {
                                            fillByHand()
                                        },
                                )
                            }),
                    providers.filter { it.first }.map { Logos.full(it.id) },
                )
            )
            sounds()
            ok = v.button(s.tr("Continua")) { nextStep(ok) }
            f.push(ok)
        }

        /** The sound of its new mail: kept once the mailbox has its name on the server. */
        private fun sounds() {
            if (Sounds.known)
                f.body.addView(
                    v.tab(
                        v.labelOf(s.tr("Suono della posta nuova")),
                        Sounds.picker(s, s.tr("Suono della posta nuova"), { sound ?: Sounds.of(old?.id) }) {
                            sound = it
                        },
                    )
                )
        }

        private fun useProvider(x: Provider) {
            turn++
            service = x
            withPassword = false
            found = null
            byHand = false
            Providers.withProvider(m, x)
            signIn()
        }

        private fun fillByHand() {
            turn++
            service = null
            found = null
            byHand = true
            signIn()
        }

        /** From the address alone to the servers. The password is not needed and is not sent. */
        private fun nextStep(ok: TextView) {
            if (!Providers.ADDRESS.matches(email)) {
                s.notice(s.tr("Scrivi un indirizzo intero, come nome@example.com."))
                return
            }
            Providers.ofAddress(providers, email)?.let {
                useProvider(it)
                return
            }
            val g = ++turn
            ok.isEnabled = false
            ok.text = s.tr("Cerco…")
            s.hideKeyboard()
            s.perform(
                { Api.obj(s, "POST", "/api/accounts/discover", JSONObject().put("email", email), 60_000) },
                { e ->
                    if (g == turn) {
                        ok.isEnabled = true
                        ok.text = s.tr("Continua")
                        s.showError(e)
                    }
                },
            ) { r ->
                // The address may have changed in the meantime: that result no longer counts.
                if (g != turn || !f.isOpen) return@perform
                val t = r.optJSONObject("found")
                if (t == null) {
                    fillByHand()
                    s.notice(
                        s.tr(
                            "Non ho trovato i server di questo indirizzo: di solito sono nella pagina di aiuto del tuo servizio."
                        )
                    )
                    return@perform
                }
                val x = Providers.fromServer(providers, t.getJSONObject("imap").optString("host"))
                if (x?.site != null || x?.closed != null) {
                    useProvider(x)
                    return@perform
                }
                service = x
                found = t
                confirmed = !t.optBoolean("check")
                byHand = false
                Providers.withServer(m, t.getJSONObject("imap"), t.getJSONObject("smtp"), x?.copyOut ?: true)
                signIn()
            }
        }

        private fun back() {
            turn++
            service = null
            found = null
            byHand = false
            withPassword = false
            // That service's servers and password must not stay for the next one.
            m.put(
                    "imap",
                    JSONObject().put("host", "").put("port", 993).put("tls", "tls").put("user", "").put("password", ""),
                )
                .put(
                    "smtp",
                    JSONObject().put("host", "").put("port", 465).put("tls", "tls").put("user", "").put("password", ""),
                )
            address()
        }

        private fun signIn() {
            f.emptyOut()
            f.inTop()
            val x = service
            val domain = email.substringAfter('@', "")
            val site = site
            f.heading(
                if (old != null) s.tr("Modifica casella")
                else x?.label ?: if (found != null) domain else s.tr("Server a mano")
            )
            if (old != null) letGo()
            else
                f.beforeClosing = {
                    back()
                    true
                }
            if (x?.closed != null) {
                // The server's manager can turn on Google and Microsoft from here.
                val yes =
                    Mail.me?.optBoolean("manager") == true && Providers.all { it }.find { it.id == x.id }?.site != null
                f.body.addView(
                    v.tab(
                            v.caption(
                                if (yes)
                                    s.tr(
                                        "{0} fa entrare solo dal suo sito: prima va configurato su questo server.",
                                        x.label,
                                    )
                                else x.closed,
                                15,
                                hue = v.col.danger,
                            )
                        )
                        .apply {
                            if (yes)
                                addView(
                                    v.button(s.tr("Configura")) {
                                            f.shut()
                                            s.startActivity(
                                                android.content
                                                    .Intent(s, SettingsScreen::class.java)
                                                    .putExtra("scheda", SettingsScreen.SIGN_INS)
                                            )
                                        }
                                        .apply { layoutParams = spot(CORRECT, above = v.dp(12)) }
                                )
                        }
                )
                return
            }
            val c = v.tab()
            f.body.addView(c)
            c.addView(
                inputField(
                    s.tr("Indirizzo email"),
                    m.optString("email"),
                    MAIL,
                    if (site != null && old == null) s.tr("Facoltativo: lo dice {0}", FromTheSite.NAMES.getValue(site))
                    else s.tr("nome@example.com"),
                ) {
                    writeEmail(it)
                }
            )
            if (found?.optBoolean("check") == true && !confirmed)
                c.addView(
                    v.note(
                        R.drawable.i_warning,
                        s.tr(
                            "Il dominio {0} indica il server {1}, che è di qualcun altro: la password andrà lì. Continua solo se riconosci il tuo servizio di posta.",
                            domain,
                            found!!.getJSONObject("imap").optString("host"),
                        ),
                        v.button(s.tr("Lo riconosco"), false, tall = 40) {
                            confirmed = true
                            signIn()
                        },
                        hue = v.col.danger,
                    )
                )
            if (site != null) {
                c.addView(
                    FromTheSite(
                            f,
                            site,
                            {
                                JSONObject()
                                    .put("email", email)
                                    .put("displayName", m.optString("displayName"))
                                    .put("color", m.optString("color"))
                            },
                            relink = site0 != null,
                            done = ::finished,
                        )
                        .view
                )
                if (site0 == null && x?.imap != null)
                    c.addView(
                        v.button(
                            if (old != null) s.tr("Resta con la password per le app")
                            else s.tr("Usa una password per le app"),
                            false,
                            bare = true,
                        ) {
                            withPassword = true
                            signIn()
                        }
                    )
            } else if (!byHand) {
                c.addView(
                    inputField(
                            if (x?.forApp == true) s.tr("Password per le app") else s.tr("Password"),
                            m.getJSONObject("imap").optString("password"),
                            WORD,
                            if (old != null) s.tr("Non cambiata") else "",
                        ) { t ->
                            // Google shows it in groups of four letters: the spaces are not part of it.
                            val p = if (x?.id == "gmail") t.replace(Regex("\\s"), "") else t
                            m.getJSONObject("imap").put("password", p)
                            m.getJSONObject("smtp").put("password", p)
                        }
                        .apply { layoutParams = spot() }
                )
                (x?.note
                        ?: if (found?.optBoolean("oauthOnly") == true)
                            s.tr(
                                "Questo servizio non accetta la password normale: creane una “per le app” sul suo sito."
                            )
                        else null)
                    ?.let { c.addView(v.explain(it)) }
                x?.link?.let { l ->
                    c.addView(v.button(s.tr("Creala qui"), false, bare = true) { s.openInTheBrowser(l) })
                }
                x?.site?.let { k ->
                    c.addView(
                        v.button(
                            s.tr("Continua con {0}, senza password", FromTheSite.NAMES.getValue(k)),
                            false,
                            bare = true,
                        ) {
                            withPassword = false
                            signIn()
                        }
                    )
                }
            }
            if (byHand && site == null) {
                f.body.addView(server("imap"))
                f.body.addView(server("smtp"))
            }
            if (details || byHand) f.body.addView(remainder(site != null))
            else
                f.body.addView(
                    v.button(
                        if (site != null) s.tr("Nome, colore") else s.tr("Nome, colore e server"),
                        false,
                        bare = true,
                    ) {
                        details = true
                        signIn()
                    }
                )
            sounds()
            val tryOut = if (site == null) v.button(s.tr("Prova"), false) {} else null
            val save =
                if (site == null || old != null) v.button(if (old != null) s.tr("Salva") else s.tr("Collega")) {}
                else null
            tryOut?.setOnClickListener { submit(true, tryOut, save) }
            save?.setOnClickListener { submit(false, tryOut, save) }
            f.push(*listOfNotNull(tryOut, save).toTypedArray())
        }

        private fun server(k: String): View {
            val x = m.getJSONObject(k)
            val c =
                v.tab(
                    v.caption(if (k == "imap") s.tr("In arrivo (IMAP)") else s.tr("In uscita (SMTP)"), 16, true).apply {
                        layoutParams = spot(below = v.dp(12))
                    }
                )
            c.addView(
                inputField(s.tr("Server"), x.optString("host"), FREE, "$k.example.com") { x.put("host", it.trim()) }
            )
            val port =
                inputField(s.tr("Porta"), x.optInt("port").toString(), InputType.TYPE_CLASS_NUMBER) {
                    x.put("port", it.toIntOrNull() ?: 0)
                }
            val lightMode =
                v.caption(s.tr("Senza cifratura password e posta viaggiano in chiaro."), 13, hue = v.col.danger).apply {
                    layoutParams = spot(below = v.dp(12))
                    visibility = if (x.optString("tls") == "none") View.VISIBLE else View.GONE
                }
            val names =
                linkedMapOf("tls" to "SSL/TLS", "starttls" to "STARTTLS", "none" to s.tr("Nessuna (non sicura)"))
            c.addView(
                v.row(
                    v.stack(
                            0,
                            v.labelOf(s.tr("Cifratura")),
                            v.dropdown(names[x.optString("tls")] ?: "", s.tr("Cifratura")) { t ->
                                s.choose(
                                    s.tr("Cifratura"),
                                    names.map { (q, n) ->
                                        Screen.Entry(n, chosen = x.optString("tls") == q) {
                                            x.put("tls", q)
                                            t.text = n
                                            (port.getChildAt(1) as EditText).setText(Providers.portOf(k, q).toString())
                                            lightMode.visibility = if (q == "none") View.VISIBLE else View.GONE
                                        }
                                    },
                                )
                            },
                        )
                        .apply { layoutParams = spot(0, bulk = 1.4f, below = v.dp(14)).apply { marginEnd = v.dp(10) } },
                    port.apply { layoutParams = spot(0, bulk = 1f, below = v.dp(14)) },
                )
            )
            c.addView(lightMode)
            c.addView(inputField(s.tr("Nome utente"), x.optString("user"), FREE) { x.put("user", it) })
            c.addView(
                inputField(
                        s.tr("Password"),
                        x.optString("password"),
                        WORD,
                        if (old != null) s.tr("Non cambiata") else if (k == "smtp") s.tr("Come in arrivo") else "",
                    ) {
                        x.put("password", it)
                    }
                    .apply { layoutParams = spot() }
            )
            return c
        }

        private fun remainder(withoutServer: Boolean): View {
            val c =
                v.tab(
                    inputField(s.tr("Il tuo nome (lo vede chi riceve)"), m.optString("displayName"), NAME) {
                        m.put("displayName", it)
                    },
                    inputField(s.tr("Nome della casella"), m.optString("name"), NAME, s.tr("Lavoro")) {
                        m.put("name", it)
                    },
                    v.labelOf(s.tr("Colore")),
                    v.palette(
                        s,
                        m.optString("color"),
                        Mail.mailboxes
                            .filter { it.id != old?.id }
                            .map { it.store.optString("color") to it.label.ifBlank { it.email } },
                    ) {
                        m.put("color", it)
                    },
                )
            if (withoutServer) return c
            c.addView(
                v.chosen(s.tr("Salva una copia in Inviati"), m.optBoolean("appendSent")) { m.put("appendSent", it) }
                    .apply { layoutParams = spot(above = v.dp(12)) }
            )
            c.addView(v.explain(s.tr("(spegnila se lo fa già il servizio)")))
            val i = m.getJSONObject("imap")
            val o = m.getJSONObject("smtp")
            if (!byHand && i.optString("host").isNotEmpty())
                c.addView(
                    v.note(
                            R.drawable.i_info,
                            s.tr("In arrivo") +
                                "  ${i.optString("host")}:${i.optInt("port")}\n" +
                                s.tr("In uscita") +
                                "  ${o.optString("host")}:${o.optInt("port")}",
                            v.button(s.tr("Cambia"), false, tall = 40) {
                                byHand = true
                                signIn()
                            },
                        )
                        .apply { layoutParams = spot(above = v.dp(12)) }
                )
            return c
        }

        private fun submit(tryOut: Boolean, p: TextView?, k: TextView?) {
            if (!Providers.ADDRESS.matches(email)) {
                s.notice(s.tr("Scrivi un indirizzo intero, come nome@example.com."))
                return
            }
            if (found?.optBoolean("check") == true && !confirmed) {
                s.notice(s.tr("Prima conferma che riconosci il server."))
                return
            }
            val j = JSONObject(m.toString()).put("email", email)
            j.getJSONObject("smtp").run {
                if (old == null && optString("password").isEmpty())
                    put("password", j.getJSONObject("imap").optString("password"))
            }
            for (n in listOf("id", "oauth")) j.remove(n)
            val b = if (tryOut) p!! else k!!
            val label = b.text
            b.text = if (tryOut) s.tr("Provo…") else s.tr("Mi collego…")
            fun setEnabled(yes: Boolean) {
                p?.isEnabled = yes
                k?.isEnabled = yes
            }
            setEnabled(false)
            s.hideKeyboard()
            val id = old?.id
            s.perform(
                {
                    when {
                        tryOut ->
                            Api.text(
                                s,
                                "POST",
                                "/api/accounts/test",
                                JSONObject().put("account", j).apply { if (id != null) put("id", id) },
                                90_000,
                            )
                        id != null -> Api.text(s, "PUT", "/api/accounts/" + Api.escape(id), j, 90_000)
                        else -> Api.text(s, "POST", "/api/accounts", j, 90_000)
                    }
                },
                { e ->
                    setEnabled(true)
                    b.text = label
                    s.showError(e)
                },
            ) { r ->
                setEnabled(true)
                b.text = label
                if (tryOut) s.notice(s.tr("Collegamento riuscito, in arrivo e in uscita."))
                else
                    finished(
                        null,
                        id
                            ?: try {
                                JSONObject(r).str("id")
                            } catch (e: JSONException) {
                                null
                            },
                    )
            }
        }

        private fun finished(notice: String?, id: String?) {
            turn++
            sound?.let { k -> if (id != null) Sounds.save(s, id, k) }
            reload {
                list()
                if (notice != null) s.notice(notice)
            }
        }
    }

    private companion object {
        const val FREE =
            InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        const val MAIL = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        const val WORD = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        const val NAME = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
    }
}

/** Tells the new text at every change. */
internal fun EditText.whenChanged(f: (String) -> Unit) =
    addTextChangedListener(
        object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}

            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}

            override fun afterTextChanged(e: Editable) = f(e.toString())
        }
    )
