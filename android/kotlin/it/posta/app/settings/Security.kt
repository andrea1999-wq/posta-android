package it.posta.app

import android.graphics.*
import android.text.InputType
import android.view.*
import android.widget.*
import org.json.*

/**
 * Two-step verification, passkeys, devices, activity and password: like
 * web/src/settings/components/SecuritySettings.tsx.
 */
/** `unused`: the choice of how long a device may stay unused, shown under the devices. */
internal class Security(private val s: Screen, body: LinearLayout, unused: View? = null) {
    private val v = s.v
    private val two = v.tab()
    private val passkey = v.tab()
    private val devices = v.tab()
    private val activity = v.tab()
    private var withCode = false

    init {
        for (x in listOfNotNull(two, passkey, devices, unused, activity)) body.addView(x)
        body.addView(changePassword())
        passkey.visibility = View.GONE
        readFrom()
    }

    private fun readFrom() {
        twoSteps()
        keyNames()
        linked()
        events()
    }

    private fun heading(c: LinearLayout, t: String, explain: String? = null) {
        c.removeAllViews()
        c.addView(v.labelOf(t))
        if (explain != null) c.addView(v.explain(explain).apply { layoutParams = spot(below = v.dp(10)) })
    }

    private fun <T> upload(c: LinearLayout, t: String, job: () -> T, done: (T) -> Unit) {
        if (c.childCount == 0) {
            heading(c, t)
            c.addView(v.spin())
        }
        s.perform(
            job,
            {
                heading(c, t)
                c.addView(v.caption(Api.explain(s, it), 14, hue = v.col.danger))
            },
            done,
        )
    }

    private fun entry(
        heading: String,
        below: String,
        red: Boolean = false,
        tick: String? = null,
        after: View? = null,
    ) =
        v.row(
                v.stack(
                        0,
                        v.row(v.caption(heading, 15.5, true, if (red) v.col.danger else v.col.caption, 2)).apply {
                            if (tick != null)
                                addView(
                                    v.caption(tick, 12, true, v.col.accent).apply {
                                        background = v.rounded(v.col.active, 99)
                                        setPadding(v.dp(8), v.dp(2), v.dp(8), v.dp(2))
                                        layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) }
                                    }
                                )
                        },
                        v.caption(below, 13, hue = v.col.muted),
                    )
                    .apply { layoutParams = spot(0, bulk = 1f) }
            )
            .apply {
                if (after != null)
                    addView(after.apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(10) } })
            }

    private fun word(label: String, isNew: Boolean = false) =
        v.inputField(
                label,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                if (isNew) null else View.AUTOFILL_HINT_PASSWORD,
            )
            .apply {
                contentDescription = label
                layoutParams = spot(below = v.dp(10))
            }

    private fun codeOf(
        label: String,
        only: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
    ) =
        v.inputField(label, only).apply {
            contentDescription = label
            layoutParams = spot(below = v.dp(10))
        }

    private fun dateText(t: Long) = When.formatted(s, "dMMMyyyy", t)

    // ---- two steps ------------------------------------------------------------------------------------

    private fun twoSteps(): Unit =
        upload(two, s.tr("Verifica in due passaggi"), { Api.obj(s, "GET", "/api/2fa") }) { j ->
            heading(two, s.tr("Verifica in due passaggi"))
            val yes = j.optBoolean("enabled")
            val stay = j.optInt("recoveryCodes")
            withCode = yes
            val shade = if (yes) v.col.success else v.col.danger
            two.addView(
                v.row(
                        v.figure(if (yes) R.drawable.i_shield else R.drawable.i_shield_warning, shade, 21),
                        v.caption(
                                (if (yes) s.tr("Attiva. Codici di recupero rimasti: {0}.", stay)
                                else s.tr("Non attiva: chi scopre la password entra nella tua posta.")) +
                                    if (yes && stay <= 2) " " + s.tr("Per averne di nuovi disattivala e riattivala.")
                                    else "",
                                14.5,
                            )
                            .apply { layoutParams = spot(0, bulk = 1f, side = v.dp(12)) },
                        v.button(if (yes) s.tr("Disattiva") else s.tr("Attiva"), !yes, tall = 42) {
                            if (yes) turnOff() else turnOn()
                        },
                    )
                    .apply {
                        background = v.rounded(v.col.veiled(shade, .1f), 18)
                        setPadding(v.dp(14), v.dp(12), v.dp(12), v.dp(12))
                    }
            )
        }

    private fun changed() {
        twoSteps()
        linked()
        events()
        Mail.me?.put("twoFactor", !withCode)
    }

    private fun turnOn() {
        val f = Sheet(s, s.tr("Verifica in due passaggi"))
        val p = word(s.tr("La tua password"))
        f.body.addView(p)
        f.push(
            v.button(s.tr("Annulla"), false) { f.shut() },
            v.button(s.tr("Continua")) {
                s.hideKeyboard()
                s.perform({ Api.obj(s, "POST", "/api/2fa/setup", JSONObject().put("password", p.text.toString())) }) {
                    if (f.isOpen) showQr(f, it)
                }
            },
        )
        f.openUp()
        p.requestFocus()
    }

    private fun showQr(f: Sheet, j: JSONObject) {
        f.emptyOut()
        val secret = j.optString("secret")
        f.body.addView(
            v.explain(s.tr("Aggiungi Posta alla tua app di verifica (per esempio Aegis), poi scrivi le sei cifre."))
                .apply { layoutParams = spot(below = v.dp(12)) }
        )
        // No QR code: this same phone can't point its camera at its own screen. The app is opened, or the code is
        // copied.
        val u = j.optString("uri")
        if (u.startsWith("otpauth://"))
            f.body.addView(
                v.button(s.tr("Apri l'app di verifica"), false, R.drawable.i_phone) {
                        try {
                            s.startActivity(
                                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))
                            )
                        } catch (e: android.content.ActivityNotFoundException) {
                            s.notice(s.tr("Nessuna app di verifica su questo telefono: copia il codice."))
                        }
                    }
                    .apply { layoutParams = spot(below = v.dp(10)) }
            )
        f.body.addView(v.explain(s.tr("Oppure copia lì questo codice:")))
        f.body.addView(
            v.row(
                    v.caption(secret.chunked(4).joinToString(" "), 14.5).apply {
                        typeface = Typeface.MONOSPACE
                        setTextIsSelectable(true)
                        layoutParams = spot(0, bulk = 1f)
                    },
                    v.button(s.tr("Copia"), false, tall = 40) { s.copyOut(secret) },
                )
                .apply { layoutParams = spot(above = v.dp(6), below = v.dp(14)) }
        )
        val c = codeOf(s.tr("Codice a sei cifre"), InputType.TYPE_CLASS_NUMBER)
        f.body.addView(c)
        f.push(
            v.button(s.tr("Annulla"), false) { f.shut() },
            v.button(s.tr("Attiva")) {
                s.hideKeyboard()
                s.perform({
                    Api.obj(s, "POST", "/api/2fa/enable", JSONObject().put("code", c.text.toString().trim()))
                }) { r ->
                    withCode = false
                    changed()
                    recovery(f, r.optJSONArray("recoveryCodes").strings())
                }
            },
        )
    }

    private fun recovery(f: Sheet, l: List<String>) {
        f.emptyOut()
        f.beforeClosing = {
            s.notice(s.tr("Prima salva i codici, poi tocca “Li ho salvati”."))
            true
        }
        f.body.addView(v.caption(s.tr("Verifica attiva."), 16, true))
        f.body.addView(
            v.explain(
                    s.tr(
                        "Salva questi codici di recupero fuori da qui: ognuno vale una volta sola, se perdi il telefono. Non li rivedrai più."
                    )
                )
                .apply { layoutParams = spot(below = v.dp(12)) }
        )
        f.body.addView(
            v.caption(l.joinToString("\n"), 16).apply {
                typeface = Typeface.MONOSPACE
                setTextIsSelectable(true)
                setLineSpacing(0f, 1.25f)
                background = v.rounded(v.col.surface2, 18)
                v.dp(16).let { setPadding(it, it, it, it) }
            }
        )
        f.push(
            v.button(s.tr("Copia"), false) { s.copyOut(l.joinToString("\n")) },
            v.button(s.tr("Li ho salvati")) { f.shut() },
        )
        f.inTop()
    }

    private fun turnOff() {
        val f = Sheet(s, s.tr("Verifica in due passaggi"))
        val p = word(s.tr("La tua password"))
        val c = codeOf(s.tr("Codice di verifica o di recupero"))
        f.body.addView(p)
        f.body.addView(c)
        f.push(
            v.button(s.tr("Annulla"), false) { f.shut() },
            v.button(s.tr("Disattiva"), red = true) {
                s.hideKeyboard()
                s.perform({
                    Api.text(
                        s,
                        "POST",
                        "/api/2fa/disable",
                        JSONObject().put("password", p.text.toString()).put("code", c.text.toString().trim()),
                    )
                }) {
                    f.shut()
                    withCode = true
                    changed()
                }
            },
        )
        f.openUp()
        p.requestFocus()
    }

    // ---- passkeys -------------------------------------------------------------------------------------

    private fun keyNames(): Unit =
        s.perform({ Api.obj(s, "GET", "/api/passkeys") }, {}) { j ->
            if (!j.optBoolean("available")) return@perform
            passkey.visibility = View.VISIBLE
            heading(
                passkey,
                s.tr("Impronta, volto o PIN (passkey)"),
                s.tr(
                    "Entri dal browser senza scrivere la password: con Face ID su iPhone, l'impronta sul telefono, Windows Hello sul PC. Vale anche al posto del codice di verifica."
                ),
            )
            val l = j.optJSONArray("passkeys").subjects()
            if (l.isNotEmpty())
                passkey.addView(
                    v.listing(
                        l.map { p ->
                            entry(
                                p.optString("name"),
                                s.tr("creata il {0}", dateText(instant(p.str("createdAt")))) +
                                    " · " +
                                    (p.str("lastUsed")?.let { s.tr("usata il {0}", dateText(instant(it))) }
                                        ?: s.tr("mai usata")),
                                after =
                                    v.button(s.tr("Togli"), false, tall = 40) {
                                        s.ask(
                                            s.tr("Togli"),
                                            s.tr("Togliere la passkey “{0}”?", p.optString("name")),
                                            s.tr("Togli"),
                                            true,
                                        ) {
                                            s.perform({
                                                Api.text(
                                                    s,
                                                    "DELETE",
                                                    "/api/passkeys/" + android.net.Uri.encode(p.optString("id")),
                                                )
                                            }) {
                                                keyNames()
                                                events()
                                            }
                                        }
                                    },
                            )
                        }
                    )
                )
            // The passkey is created in the browser, where it works with any server; from there it is valid for signing
            // in to this app too.
            passkey.addView(
                v.button(s.tr("Aggiungi questo dispositivo"), false, R.drawable.i_fingerprint, tall = 42) {
                        s.openInTheBrowser(Store.base(s) + "/?settings=sicurezza")
                    }
                    .apply { layoutParams = spot(CORRECT, above = v.dp(4)) }
            )
            passkey.addView(
                v.explain(
                    s.tr(
                        "Si apre Posta nel browser: entra e tocca lo stesso pulsante. Poi da questa app potrai entrare senza password."
                    )
                )
            )
        }

    // ---- devices and activity -------------------------------------------------------------------------

    private fun linked(): Unit =
        upload(devices, s.tr("Dispositivi collegati"), { Api.listing(s, "/api/sessions") }) { l ->
            heading(devices, s.tr("Dispositivi collegati"))
            devices.addView(
                v.listing(
                    l.map { x ->
                        val here = x.optBoolean("current")
                        entry(
                            label(x.optString("userAgent")),
                            x.optString("ip") + " · " + s.tr("usato {0}", When.short(s, instant(x.str("lastUsed")))),
                            tick = if (here) s.tr("questo") else null,
                            after =
                                if (here) null
                                else
                                    v.button(s.tr("Scollega"), false, tall = 40) {
                                        s.perform({
                                            Api.text(s, "DELETE", "/api/sessions/" + Api.escape(x.optString("id")))
                                        }) {
                                            linked()
                                            events()
                                        }
                                    },
                        )
                    }
                )
            )
            if (l.count { !it.optBoolean("current") } > 1)
                devices.addView(
                    v.button(s.tr("Scollega tutti gli altri"), false, red = true, tall = 42) {
                            s.perform({ Api.text(s, "POST", "/api/sessions/revoke-others") }) {
                                linked()
                                events()
                            }
                        }
                        .apply { layoutParams = spot(CORRECT) }
                )
        }

    private fun label(ua: String): String {
        fun c(r: String) = Regex(r).containsMatchIn(ua)
        val b =
            if (c("\\bPostaApp/")) "App"
            else if (c("Edg/")) "Edge"
            else if (c("OPR/")) "Opera"
            else if (c("Firefox/|FxiOS")) "Firefox"
            else if (c("Chrome/|CriOS")) "Chrome" else if (c("Safari/")) "Safari" else null
        val o =
            if (c("Android")) "Android"
            else if (c("iPhone|iPad")) s.tr("iPhone o iPad")
            else if (c("Windows")) "Windows" else if (c("Mac OS X")) "Mac" else if (c("Linux")) "Linux" else null
        return if (b != null && o != null) s.tr("{0} su {1}", b, o) else b ?: o ?: s.tr("Dispositivo sconosciuto")
    }

    private fun event(k: String) =
        when (k) {
            "login" -> s.tr("Accesso con la password")
            "passkey-login" -> s.tr("Accesso con passkey")
            "app-login" -> s.tr("Accesso dell'app dal browser")
            "recovery-login" -> s.tr("Accesso con un codice di recupero")
            "registered" -> s.tr("Utente creato")
            "wrong-password" -> s.tr("Password sbagliata")
            "wrong-code-once" -> s.tr("Password giusta, codice sbagliato")
            "wrong-code" -> s.tr("Password giusta, codice sbagliato più volte")
            "login-blocked" -> s.tr("Troppi tentativi: accesso bloccato per un po'")
            "password-changed" -> s.tr("Password cambiata")
            "sessions-closed" -> s.tr("Altri dispositivi scollegati")
            "2fa-on" -> s.tr("Verifica in due passaggi attivata")
            "2fa-off" -> s.tr("Verifica in due passaggi disattivata")
            "passkey-added" -> s.tr("Passkey aggiunta")
            "passkey-removed" -> s.tr("Passkey tolta")
            "assistant-added" -> s.tr("Assistente collegato")
            "assistant-removed" -> s.tr("Assistente scollegato")
            "reset" -> s.tr("Accesso reimpostato dal server")
            "user-invited" -> s.tr("Invito creato")
            "user-joined" -> s.tr("Un invitato si è iscritto")
            "user-deleted" -> s.tr("Utente eliminato")
            "access-link-made" -> s.tr("Collegamento di rientro creato")
            "access-link" -> s.tr("Chi gestisce il server ha creato un collegamento per farti rientrare")
            "manager-made" -> s.tr("Gestore nominato")
            "manager-removed" -> s.tr("Gestione tolta")
            "manager-on" -> s.tr("Ora gestisci anche tu il server")
            "manager-off" -> s.tr("Non gestisci più il server")
            "owner-given" -> s.tr("Server ceduto")
            "owner-received" -> s.tr("Il server ora è tuo")
            else -> k
        }

    private fun events(showAll: Boolean = false): Unit =
        upload(activity, s.tr("Attività recente"), { Api.listing(s, "/api/security-events") }) { l ->
            heading(
                activity,
                s.tr("Attività recente"),
                s.tr(
                    "Accessi e modifiche alla sicurezza. Se una riga non ti torna, cambia la password: scollega tutti gli altri."
                ),
            )
            if (l.isEmpty()) activity.addView(v.explain(s.tr("Ancora niente.")))
            else
                activity.addView(
                    v.listing(
                        (if (showAll) l else l.take(6)).map { e ->
                            entry(
                                event(e.optString("kind")) +
                                    (e.str("detail")?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
                                listOfNotNull(
                                        When.short(s, instant(e.str("at"))),
                                        e.str("userAgent")?.takeIf { it.isNotEmpty() }?.let(::label),
                                        e.str("ip")?.takeIf { it.isNotEmpty() },
                                    )
                                    .joinToString(" · "),
                                e.optBoolean("failed"),
                            )
                        }
                    )
                )
            if (!showAll && l.size > 6)
                activity.addView(
                    v.button(s.tr("Mostra tutto"), false, tall = 42) { events(true) }
                        .apply { layoutParams = spot(CORRECT) }
                )
        }

    private fun changePassword(): View {
        val oldPassword = word(s.tr("Password attuale"))
        val newPassword = word(s.tr("Password nuova (almeno {0} caratteri)", 8), true)
        val again = word(s.tr("Ripeti la password nuova"), true)
        return v.tab(
            v.labelOf(s.tr("Cambia password")),
            oldPassword,
            newPassword,
            again,
            v.button(s.tr("Cambia password"), false) {
                    if (newPassword.text.toString() != again.text.toString())
                        s.notice(s.tr("Le due password nuove non coincidono"))
                    else {
                        s.hideKeyboard()
                        s.perform({
                            Api.text(
                                s,
                                "PUT",
                                "/api/password",
                                JSONObject()
                                    .put("current", oldPassword.text.toString())
                                    .put("next", newPassword.text.toString()),
                            )
                        }) {
                            for (x in listOf(oldPassword, newPassword, again)) x.setText("")
                            readFrom()
                            s.notice(
                                s.tr(
                                    "Password cambiata. Gli altri dispositivi, gli assistenti e le passkey sono stati scollegati."
                                )
                            )
                        }
                    }
                }
                .apply { layoutParams = spot(CORRECT) },
        )
    }
}

/** After how many months without use a device is signed out. An older server doesn't say, and decides by itself. */
internal fun SettingsScreen.unused(): View? =
    if (!Mail.prefs.has("sessionMonths")) null
    else
        v.tab(
            *choice(
                tr("Scollega un dispositivo che non usi da"),
                "sessionMonths",
                listOf(1, 3, 6, 9, 12).map {
                    it to
                        when (it) {
                            1 -> tr("Un mese")
                            12 -> tr("Un anno")
                            else -> tr("{0} mesi", it)
                        }
                },
            ),
            v.explain(tr("Un dispositivo che usi resta collegato. Vale per tutti i tuoi: browser, telefono e computer.")),
        )
