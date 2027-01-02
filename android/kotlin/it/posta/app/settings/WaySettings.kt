package it.posta.app

import android.text.InputType
import android.view.View
import android.widget.*

// How one gets to the server: straight or through a proxy. Part of SettingsScreen, next to the server's address.

internal fun SettingsScreen.way() {
    val now = Store.way(this)
    val kinds = Way.Kind.entries
    var kind = now.kind
    val plain = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    fun field(label: String, kindOf: Int, value: String) =
        v.inputField("", kindOf).apply {
            isSingleLine = true
            contentDescription = label
            setText(value)
        }
    val host = field(tr("Indirizzo del proxy"), plain or InputType.TYPE_TEXT_VARIATION_URI, now.host)
    val port = field(tr("Porta"), InputType.TYPE_CLASS_NUMBER, if (now.port > 0) "${now.port}" else "")
    val user = field(tr("Nome utente del proxy"), plain, now.user)
    val word = field(tr("Password del proxy"), plain or InputType.TYPE_TEXT_VARIATION_PASSWORD, now.word)
    val orStraight = v.chosen(tr("Se il proxy non va, prova senza"), now.orStraight) {}
    val outcome =
        v.caption("", 14.5, true).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
            layoutParams = spot(above = v.dp(10))
        }
    fun says(t: String) {
        outcome.text = t
        outcome.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE
    }
    fun typed(): Way? {
        val w =
            Way.typed(kind, "${host.text}", "${port.text}", "${user.text}", "${word.text}", orStraight.isChecked)
        if (w == null) says(tr("Scrivi l'indirizzo del proxy e una porta da 1 a 65535."))
        return w
    }
    fun keep(w: Way) {
        Store.way(this, w)
        // The connection of the notices is still on the old way.
        stopService(android.content.Intent(this, Notices::class.java))
        Notices.wake(this)
    }
    // Only the answer to the last try is shown.
    var turn = 0
    val push =
        v.row(
                v.button(tr("Prova"), false, tall = 42) {
                        val base = Store.base(this)
                        val w = typed()
                        if (w != null && base != null) {
                            val n = ++turn
                            hideKeyboard()
                            says(tr("Provo…"))
                            perform({ w.mistake(base) }) {
                                if (n == turn) says(tr(it ?: "Funziona: il proxy arriva al server di Posta."))
                            }
                        }
                    }
                    .apply {
                        // Before there is a server, "Connect" tries them both.
                        visibility = if (Store.base(this@way) == null) View.GONE else View.VISIBLE
                        layoutParams = spot(CORRECT).apply { marginEnd = v.dp(10) }
                    },
                v.button(tr("Salva"), tall = 42) {
                        typed()?.let {
                            hideKeyboard()
                            says("")
                            keep(it)
                            notice(tr("Salvato"))
                        }
                    }
                    .apply { layoutParams = spot(CORRECT) },
            )
            .apply { layoutParams = spot(above = v.dp(12)) }
    fun under(s: String) = v.labelOf(s).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = v.dp(14) }
    val details =
        v.stack(
            0,
            under(tr("Indirizzo del proxy")),
            host,
            under(tr("Porta")),
            port,
            under(tr("Nome utente del proxy")),
            user,
            under(tr("Password del proxy")),
            word,
            v.explain(tr("Nome e password solo se il proxy li chiede.")),
            orStraight.apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = v.dp(10) },
            v.explain(tr("Spento, se il proxy non va Posta si ferma e lo dice. Le mail già scaricate restano leggibili.")),
            outcome,
            push,
        )
    fun reveal() {
        details.visibility = if (kind == Way.Kind.STRAIGHT) View.GONE else View.VISIBLE
        port.hint = "${kind.port}"
    }
    reveal()
    typedWay = { if (kind == Way.Kind.STRAIGHT) Way() else typed() }
    boxOf(
        v.labelOf(tr("Come si arriva al server")),
        v.segments(listOf(tr("Diretto"), "HTTP", "SOCKS5"), kinds.indexOf(kind)) {
            kind = kinds[it]
            says("")
            reveal()
            if (kind == Way.Kind.STRAIGHT && Store.way(this).isOn) {
                keep(Way())
                notice(tr("Salvato"))
            }
        },
        v.explain(
            tr(
                "Con un proxy della tua rete il server può restare chiuso a internet. Ci passa solo il collegamento di Posta con il server, sempre cifrato; gli aggiornamenti dell'app no."
            )
        ),
        details,
    )
}
