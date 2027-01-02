package it.posta.app

import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.View
import android.widget.*

// How one gets to the server: straight, through a proxy or through a private network. Part of SettingsScreen, next to
// the server's address.

/** The question, what is in use now, and the button to the page with the fields. */
internal fun SettingsScreen.way() {
    val now = v.explain("")
    fun reveal() {
        val w = Store.way(this)
        val place = if (w.isPrivate) w.host else "${w.host}:${w.port}"
        now.text =
            if (w.isOn) tr("In uso: {0}", "${w.kind.label} · $place")
            else tr("Posta può raggiungerlo con un proxy, WireGuard, OpenVPN o ZeroTier.")
        Tunnel.status(w)?.let { (how, node) -> now.append("\n" + tr(how, node)) }
    }
    reveal()
    boxOf(
        v.caption(tr("Non vuoi esporre il server su internet?"), 16, true),
        now,
        v.button(tr("Impostazioni proxy / VPN"), false, tall = 42) { WaySheet(this, ::reveal) }
            .apply { layoutParams = spot(CORRECT, above = v.dp(10)) },
    )
}

/** `kept`: something was saved. */
private class WaySheet(val s: SettingsScreen, val kept: () -> Unit) {
    private val v = s.v
    private val f = Sheet(s, s.tr("Impostazioni proxy / VPN"))
    private val now = Store.way(s)
    private var kind = now.kind
    private var file = if (now.isPrivate && kind != Way.Kind.ZEROTIER) now.file else ""
    private var fileName = if (file.isEmpty()) "" else now.host
    private var every = Store.of(s).getInt("avvisiOgni", 0)
    private val plain = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    private val hidden = plain or InputType.TYPE_TEXT_VARIATION_PASSWORD
    private val proxied = !now.isPrivate
    private val host = field("Indirizzo del proxy", plain or InputType.TYPE_TEXT_VARIATION_URI, if (proxied) now.host else "")
    private val port = field("Porta", InputType.TYPE_CLASS_NUMBER, if (now.port > 0) "${now.port}" else "")
    private val user = field("Nome utente del proxy", plain, if (proxied) now.user else "")
    private val word = field("Password del proxy", hidden, if (proxied) now.word else "")
    private val network =
        field("Codice della rete ZeroTier", plain, if (kind == Way.Kind.ZEROTIER) now.host else "").apply {
            hint = "8056c2e21c000001"
        }
    private val vpnUser = field("Nome utente di OpenVPN", plain, if (proxied) "" else now.user)
    private val vpnWord = field("Password di OpenVPN", hidden, if (proxied) "" else now.word)
    private val orStraight = v.chosen(s.tr("Se non va, prova senza"), now.orStraight) {}
    private val outcome =
        v.caption("", 14.5, true).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
            layoutParams = spot(above = v.dp(10))
        }
    private val kinds = v.stack(0)
    private val details = v.stack(0)
    /** Only the answer to the last try is shown. */
    private var turn = 0
    private val tries = v.button(s.tr("Prova"), false) { tryOut() }

    init {
        Store.readyForTunnels(s)
        f.body.addView(
            v.tab(
                kinds,
                v.explain(
                    s.tr(
                        "Con un proxy o una rete privata il server può restare chiuso a internet. Ci passa solo il collegamento di Posta con il server, sempre cifrato; gli aggiornamenti dell'app no."
                    )
                ),
                details,
            )
        )
        f.push(
            tries,
            v.button(s.tr("Salva")) {
                (if (kind == Way.Kind.STRAIGHT) Way() else typed())?.let {
                    s.hideKeyboard()
                    keep(it)
                }
            },
        )
        reveal()
        f.openUp()
    }

    private fun field(label: String, kindOf: Int, value: String) =
        v.inputField("", kindOf).apply {
            isSingleLine = true
            contentDescription = s.tr(label)
            setText(value)
        }

    private fun says(t: String) {
        outcome.text = t
        outcome.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun typed(): Way? {
        if (kind < Way.Kind.WIREGUARD) {
            val w = Way.typed(kind, "${host.text}", "${port.text}", "${user.text}", "${word.text}", orStraight.isChecked)
            if (w == null) says(s.tr("Scrivi l'indirizzo del proxy e una porta da 1 a 65535."))
            return w
        }
        val label = if (kind == Way.Kind.ZEROTIER) "${network.text}" else fileName
        val w = Way.network(kind, label, file, "${vpnUser.text}", "${vpnWord.text}", orStraight.isChecked)
        val wrong = Way.unfit(w) ?: return w
        says(s.tr(wrong))
        return null
    }

    private fun keep(w: Way) {
        Store.way(s, w)
        Store.noticesEvery(s, every)
        // The one in use before, if it isn't this.
        Thread { Tunnel.letGo(w) }.start()
        // The connection of the notices is still on the old way.
        s.stopService(Intent(s, Notices::class.java))
        Notices.wake(s)
        kept()
        f.shut()
        s.notice(s.tr("Salvato"))
    }

    private fun tryOut() {
        val base = Store.base(s)
        val w = typed()
        if (w == null || base == null) return
        val n = ++turn
        s.hideKeyboard()
        says(s.tr("Provo…"))
        s.perform({
            // From the start, also after a refusal: something may have been put right on the other side.
            if (w.isPrivate && Tunnel.status(w)?.first != Tunnel.UP) Tunnel.letGo()
            w.mistake(base)
        }) {
            if (n == turn) {
                if (kind == Way.Kind.ZEROTIER) reveal()
                says(s.tr(it ?: "Funziona: da qui si arriva al server di Posta.", Tunnel.node))
            }
        }
    }

    private fun under(t: String) =
        v.labelOf(s.tr(t)).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = v.dp(14) }

    private fun choose(k: Way.Kind) {
        if (k.isFile && k != kind) {
            file = ""
            fileName = ""
        }
        kind = k
        turn++
        says("")
        reveal()
    }

    private val Way.Kind.isFile
        get() = this == Way.Kind.WIREGUARD || this == Way.Kind.OPENVPN

    private fun reveal() {
        kinds.removeAllViews()
        for (row in Way.Kind.entries.chunked(3)) kinds.addView(
            v.segments(row.map { s.tr(it.label) }, row.indexOf(kind)) { choose(row[it]) },
            spot(above = if (row[0] == Way.Kind.STRAIGHT) 0 else v.dp(8)),
        )
        details.removeAllViews()
        port.hint = "${kind.port}"
        when {
            kind == Way.Kind.STRAIGHT -> {}
            kind < Way.Kind.WIREGUARD -> proxy()
            else -> privateNetwork()
        }
        if (kind != Way.Kind.STRAIGHT) {
            orStraight.layoutParams = spot(above = v.dp(10))
            details.addView(orStraight)
            details.addView(
                v.explain(
                    s.tr(
                        "Spento, se il proxy o la rete privata non va Posta si ferma e lo dice. Le mail già scaricate restano leggibili."
                    )
                )
            )
        }
        details.addView(outcome)
        // Before there is a server, "Connect" tries them both.
        tries.visibility = if (kind == Way.Kind.STRAIGHT || Store.base(s) == null) View.GONE else View.VISIBLE
    }

    private fun proxy() =
        listOf(
                under("Indirizzo del proxy"),
                host,
                under("Porta"),
                port,
                under("Nome utente del proxy"),
                user,
                under("Password del proxy"),
                word,
                v.explain(s.tr("Nome e password solo se il proxy li chiede.")),
            )
            .forEach(details::addView)

    private fun privateNetwork() {
        fun add(vararg l: View) = l.forEach(details::addView)
        add(
            v.explain(
                s.tr("La rete privata sta dentro Posta: non c'è altro da installare, e il resto del telefono non ci passa.")
            )
        )
        if (kind == Way.Kind.ZEROTIER) {
            add(under("Codice della rete ZeroTier"), network)
            val node = Tunnel.node
            if (node.isEmpty())
                add(
                    v.explain(
                        s.tr(
                            "La prima volta Posta ti dà il codice di questo dispositivo, da autorizzare nel pannello di ZeroTier."
                        )
                    )
                )
            else
                add(
                    v.explain(
                            s.tr("Codice di questo dispositivo, da autorizzare nel pannello di ZeroTier: {0}", node)
                        )
                        .apply { setTextIsSelectable(true) }
                )
        } else {
            val ending = if (kind == Way.Kind.WIREGUARD) "Scegli il file .conf" else "Scegli il file .ovpn"
            if (fileName.isNotEmpty()) add(v.explain(s.tr("File scelto: {0}", fileName)))
            add(
                v.button(s.tr(ending), false, tall = 42) {
                        s.pick(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), ::read)
                    }
                    .apply { layoutParams = spot(CORRECT, above = v.dp(10)) }
            )
        }
        if (kind == Way.Kind.OPENVPN)
            add(
                under("Nome utente di OpenVPN"),
                vpnUser,
                under("Password di OpenVPN"),
                vpnWord,
                v.explain(s.tr("Nome e password solo se il server li chiede.")),
            )
        notices(::add)
    }

    /** With the app closed: always on, or a look now and then that spares the battery. */
    private fun notices(add: (Array<View>) -> Unit) {
        val minutes = v.inputField("", InputType.TYPE_CLASS_NUMBER).apply {
            isSingleLine = true
            contentDescription = s.tr("Ogni quanti minuti")
            setText("${if (every > 0) every else USUAL}")
            whenChanged { if (every > 0) every = "$text".toIntOrNull()?.coerceIn(1, 1440) ?: USUAL }
        }
        val under = v.stack(0, under("Ogni quanti minuti"), minutes)
        fun show() {
            under.visibility = if (every > 0) View.VISIBLE else View.GONE
        }
        show()
        add(
            arrayOf(
                under("Notifiche con l'app chiusa"),
                v.segments(listOf(s.tr("Sempre collegata"), s.tr("Ogni tanto")), if (every > 0) 1 else 0) {
                    every = if (it == 0) 0 else "${minutes.text}".toIntOrNull()?.coerceIn(1, 1440) ?: USUAL
                    show()
                },
                under,
                v.explain(
                    s.tr(
                        "Sempre collegata avvisa subito ma usa più batteria. Ogni tanto apre la rete privata, guarda se c'è posta e la chiude."
                    )
                ),
            )
        )
    }

    private fun read(u: Uri) =
        s.perform({
            val (name, size) = Transfers.nameAndSize(s, u)
            // A profile is a few KB: a film chosen by mistake isn't read.
            name to if (size > MOST) "" else s.contentResolver.openInputStream(u)!!.use { Net.readFrom(it, MOST) }
        }) { (name, text) ->
            fileName = name
            file = text
            reveal()
            says(Way.unfit(Way.network(kind, name, text.ifEmpty { "?" }, "", "", false))?.let { s.tr(it) } ?: "")
        }

    private companion object {
        const val USUAL = 15
        const val MOST = 1 shl 20
    }
}
