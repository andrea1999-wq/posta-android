package it.posta.app

import android.content.*
import android.graphics.Typeface
import android.os.*
import android.provider.Settings
import android.text.*
import android.view.*
import android.widget.*

// The app and the server: version, updates, protection, outbox, server. Part of SettingsScreen.

internal fun SettingsScreen.info() {
    val news =
        v.explain("").apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
    var version = ""
    lateinit var install: View
    install =
        v.button(tr("Scarica e installa"), tall = 42) {
                install.visibility = View.GONE
                news.text = tr("Scarico la versione {0}…", version)
                Update.search(this) { t -> runOnUiThread { news.text = t } }
            }
            .apply {
                visibility = View.GONE
                layoutParams = spot(CORRECT, above = v.dp(10))
            }
    // Found, not touched: it installs only when told to.
    val found: (String) -> Unit = { n ->
        runOnUiThread {
            version = n
            install.visibility = View.VISIBLE
        }
    }
    boxOf(
        v.caption("Posta " + Store.version(this), 16, true).apply { layoutParams = spot(below = v.dp(10)) },
        v.button(tr("Cerca aggiornamenti"), false, tall = 42) {
                news.visibility = View.VISIBLE
                install.visibility = View.GONE
                news.text = tr("Cerco…")
                Update.search(this, if (Update.installsFound(this)) null else found) { t -> runOnUiThread { news.text = t } }
            }
            .apply {
                layoutParams = spot(CORRECT)
                setOnLongClickListener {
                    fromWhere()
                    true
                }
            },
        news,
        install,
        *(if (!Update.canAlone) emptyArray<View>()
        else
            arrayOf<View>(
                v.chosen(tr("Aggiorna da sola"), Store.updatesAlone(this)) { yes ->
                        Store.of(this).edit().putBoolean("aggiornaSola", yes).commit()
                    }
                    .apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = v.dp(10) },
                v.explain(
                    tr("Con il Wi-Fi, quando non stai usando Posta. La prima volta Android può chiedere conferma.")
                ),
            )),
    )
}

/** Holding "Check for updates": another repo, and the token if it is private. */
internal fun SettingsScreen.fromWhere() {
    val f = Sheet(this, tr("Da dove si aggiorna"))
    val plain = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    val repo =
        v.inputField("", plain or android.text.InputType.TYPE_TEXT_VARIATION_URI).apply {
            setText(Update.place(this@fromWhere))
            isSingleLine = true
            contentDescription = tr("Repo su GitHub")
        }
    val ticket =
        v.inputField(tr("Solo se la repo è privata"), plain or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
            .apply {
                setText(Store.tokenGitHub(this@fromWhere) ?: "")
                isSingleLine = true
                contentDescription = tr("Token di GitHub")
            }
    f.body.addView(
        v.tab(
            v.labelOf(tr("Repo su GitHub")),
            repo,
            v.labelOf(tr("Token di GitHub")).apply {
                (layoutParams as LinearLayout.LayoutParams).topMargin = v.dp(16)
            },
            ticket,
            v.explain(
                    tr(
                        "Creane uno che legge soltanto quella repo (Contents: Read-only). Resta su questo telefono e va solo a GitHub."
                    )
                )
                .apply { layoutParams = spot(above = v.dp(8)) },
        )
    )
    f.body.addView(
        v.explain(tr("Da qualunque parte arrivino, si installano solo versioni firmate con la chiave di questa app."))
            .apply { layoutParams = spot(above = v.dp(12)) }
    )
    val outcome =
        v.caption("", 14.5, true).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
            layoutParams = spot(above = v.dp(12))
        }
    f.body.addView(outcome)
    fun iSay(t: String) {
        outcome.text = t
        outcome.visibility = View.VISIBLE
    }
    /** What is typed, if it makes sense: the repo (null: ours) and the token. */
    fun typed(): Pair<String?, String?>? {
        val t = repo.text.toString().trim()
        val r = UpdatePackage.repo(t)
        val g = ticket.text.toString().trim()
        if (t.isNotEmpty() && r == null) {
            iSay(tr("Questa non è una repo di GitHub."))
            return null
        }
        if (!g.matches(Regex("[A-Za-z0-9_]*"))) {
            iSay(tr("Questo non sembra un token di GitHub."))
            return null
        }
        hideKeyboard()
        return r.takeIf { it != UpdatePackage.repo(Channel.BASE) } to g.ifEmpty { null }
    }
    // Only the answer to the last try is shown.
    var turn = 0
    f.push(
        v.button(tr("Prova"), false) {
            typed()?.let { (r, g) ->
                val n = ++turn
                iSay(tr("Provo…"))
                Update.sample(this, r, g) { t -> runOnUiThread { if (n == turn) iSay(t) } }
            }
        },
        v.button(tr("Salva")) {
            typed()?.let { (r, g) ->
                Store.fromWhere(this, r, g)
                f.shut()
                notice(tr("Salvato"))
            }
        },
    )
    f.openUp()
}

internal fun SettingsScreen.protection() {
    val b = boxOf(v.labelOf(tr("Blocco dell'app")))
    if (!Lock.possible(this)) {
        b.addView(
            v.explain(
                tr("Per chiedere l'impronta o il volto quando si apre Posta, il telefono deve avere un blocco schermo.")
            )
        )
        b.addView(
            v.button(tr("Imposta il blocco schermo"), false, tall = 42) {
                    try {
                        startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                    } catch (e: ActivityNotFoundException) {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                }
                .apply { layoutParams = spot(CORRECT, above = v.dp(10)) }
        )
    } else {
        // It changes only after the check, both to turn it on and to turn it off.
        b.addView(
            v.chosen(tr("Chiedi impronta o volto per aprire Posta"), Store.lock(this)) { yes ->
                Lock.ask(
                    this,
                    if (yes) tr("Attiva il blocco di Posta") else tr("Togli il blocco di Posta"),
                    {
                        Store.of(this).edit().putBoolean("blocco", yes).commit()
                        Lock.hideAway(this)
                        redraw()
                    },
                    ::redraw,
                )
            }
        )
        b.addView(
            v.explain(
                tr(
                    "All'apertura e dopo un minuto che non la usi. Va bene anche il PIN del telefono. Le notifiche mostrano comunque chi scrive: cosa si vede lo scegli nelle impostazioni di Posta."
                )
            )
        )
    }
}

internal fun SettingsScreen.outbox() {
    body.addView(
        v.button(tr("Esci da questo telefono"), false, R.drawable.i_leave, red = true) { SettingsScreen.leave(this) }
            .apply { layoutParams = spot(below = v.dp(12)) }
    )
}

internal fun SettingsScreen.server() {
    val address =
        v.inputField(
                "https://posta.example.com",
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_URI or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            )
            .apply {
                isSingleLine = true
                contentDescription = tr("Indirizzo di Posta")
            }
    val outcome =
        v.caption("", 14.5, hue = v.col.danger).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
            layoutParams = spot(above = v.dp(8))
        }
    val fingerprint =
        v.caption("", 13).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(0, v.dp(8), 0, v.dp(8))
        }
    val certificateInfo =
        v.stack(
                0,
                v.caption(tr("Riconosci questo server?"), 16, true),
                v.explain(
                    tr(
                        "Il suo certificato è fatto in casa, quindi non lo garantisce nessuno. Confronta l'impronta con quella del server: se è diversa, qualcuno potrebbe essere in mezzo."
                    )
                ),
                fingerprint,
                v.explain(tr("Se lo accetti, Posta si collegherà solo a chi ha questo certificato.")),
            )
            .apply {
                background = v.rounded(v.col.surface2, 18)
                v.dp(14).let { setPadding(it, it, it, it) }
                layoutParams = spot(above = v.dp(10))
            }
    lateinit var linkUp: TextView
    fun says(s: String) {
        outcome.text = s
        outcome.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE
    }
    fun cleanUp() {
        seenFor = null
        viewKey = null
        certificateInfo.visibility = View.GONE
        says("")
        linkUp.text = tr("Collega")
    }
    fun finished(base: String, keyName: String?, e: Net.Outcome) {
        linkUp.isEnabled = true
        if (e.mistake != null) {
            cleanUp()
            says(tr(e.mistake))
            return
        }
        if (!e.ok) {
            seenFor = base
            viewKey = e.keyName
            fingerprint.text = e.fingerprint
            certificateInfo.visibility = View.VISIBLE
            linkUp.text = tr("È il mio server, collega")
            return
        }
        typedWay()?.let { Store.way(this, it) }
        val m = Store.of(this).edit().putString("indirizzo", base).putString("chiave", keyName)
        // On another server the earlier sign-in and data must not stay.
        if (base != Store.base(this)) {
            m.putLong("ultimo", 0).putString("accesso", "")
            Mail.forgetIt(this)
        }
        // An invitation link carries both the server and the code to get in.
        if (Store.signIn(this) == null || base != Store.base(this))
            m.putString("invito", Invitation.code(address.text.toString()) ?: "")
        m.commit()
        startActivity(
            Intent(this, MainActivity::class.java)
                .setAction("it.posta.app.NUOVO")
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        finish()
    }
    linkUp =
        v.button(tr("Collega")) {
            val base = Net.address(address.text.toString())
            if (base == null) {
                cleanUp()
                says(tr("Indirizzo non valido: deve iniziare con https://"))
                return@button
            }
            // On the first start the way typed here is the one to use, even without touching "Save".
            val way = typedWay() ?: return@button
            run {
                val keyName = if (base == seenFor) viewKey else null
                linkUp.isEnabled = false
                says("")
                hideKeyboard()
                perform({ Net.tryOut(base, keyName, way) }) { finished(base, keyName, it) }
            }
        }
    address.whenChanged { cleanUp() }
    boxOf(
        v.labelOf(tr("Indirizzo di Posta")),
        address,
        v.explain(tr("È lo stesso indirizzo che apriresti nel browser.")),
        outcome,
        certificateInfo,
        linkUp.apply { layoutParams = spot(above = v.dp(12)) },
    )
    cleanUp()
}
