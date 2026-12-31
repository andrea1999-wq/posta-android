package it.posta.app

import android.content.Intent
import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONObject

// Starting: without a server, the permissions to ask, a new version to propose. Part of MainActivity.

internal fun MainActivity.waitForServer() {
    Screen.THREAD.removeCallbacks(retryLater)
    Screen.THREAD.postDelayed(retryLater, 5_000)
}

internal fun MainActivity.retryServer() {
    Screen.THREAD.removeCallbacks(retryLater)
    perform(
        { Api.obj(this, "GET", "/api/me") },
        { e ->
            if (Api.unreachable(e)) waitForServer()
            else {
                serverIsBack()
                showError(e)
            }
        },
    ) {
        serverIsBack()
        launch()
    }
}

internal fun MainActivity.serverIsBack() {
    Screen.THREAD.removeCallbacks(retryLater)
    still?.let { (it.parent as? ViewGroup)?.removeView(it) }
    still = null
}

internal fun MainActivity.withoutServer() {
    if (still != null) return
    val f =
        v.stack(
                28,
                v.figure(R.drawable.i_refresh, v.col.muted, 44),
                v.caption(tr("Il server non risponde"), 21, true).apply {
                    gravity = Gravity.CENTER
                    layoutParams = spot(above = v.dp(16))
                },
                v.caption(
                        tr(
                            "Forse si sta riavviando, oppure manca la rete o la VPN. Riprovo da sola ogni pochi secondi."
                        ),
                        15.5,
                        hue = v.col.text2,
                    )
                    .apply {
                        gravity = Gravity.CENTER
                        layoutParams = spot(above = v.dp(8), below = v.dp(20))
                    },
                v.button(tr("Riprova")) { retryServer() },
            )
            .apply {
                gravity = Gravity.CENTER
                setBackgroundColor(v.col.bottom)
                isClickable = true
            }
    still = f
    inner.addView(f, FrameLayout.LayoutParams(FULL, FULL))
    waitForServer()
}

internal fun MainActivity.begin() {
    readFrom(true)
    perform(
        { JSONObject(Kept.text(this, "/api/me")) },
        { e -> if (Mail.me == null && Api.unreachable(e)) withoutServer() else showError(e) },
    ) { me ->
        Mail.me = me
        val change = MainActivity.follow(this)
        if (change) {
            recreate()
            return@perform
        }
        redraw()
        drawFolders()
        askAnswers()
        askContent()
        askBattery()
        Notices.wake(this)
    }
    folders()
    perform({ Api.listing(this, "/api/autosaves") }, {}) { l ->
        l.firstOrNull()?.let { a ->
            notice(tr("Hai un messaggio lasciato a metà"), tr("Riprendi")) { s ->
                s.startActivity(Intent(s, Compose::class.java).putExtra("ripresa", a.getString("id")))
            }
        }
    }
}

/** Once per phone: notifications start out without saying who wrote, and few would look for where to change it. */
internal fun MainActivity.askContent() {
    val d = Store.of(this)
    if (
        Mail.prefs.optString("notificationContent") != "minimal" ||
            !Store.notices(this) ||
            d.getBoolean("contenutoChiesto", false)
    )
        return
    d.edit().putBoolean("contenutoChiesto", true).apply()
    fun option(k: String, label: String, glyph: Int) =
        Screen.Entry(label, glyph, k == "minimal") {
            if (k != "minimal")
                Preferences.change(this, "notificationContent", k) {
                    notice(tr("Fatto. Si cambia nelle impostazioni."))
                }
        }
    choose(
        tr("Cosa mostrano gli avvisi"),
        listOf(
            option("preview", tr("Mittente, oggetto e inizio del messaggio"), R.drawable.i_read),
            option("full", tr("Mittente e oggetto"), R.drawable.i_people),
            option("minimal", tr("Con privacy: solo “Nuovo messaggio” e la casella"), R.drawable.i_bell),
        ),
    )
}

/**
 * Once per phone. Without it Android cuts the network of a resting phone, and mail is announced only when the app
 * opens.
 */
internal fun MainActivity.askBattery() {
    val d = Store.of(this)
    if (sheetIsOpen || !Store.notices(this) || d.getBoolean("batteriaChiesta", false) || Notices.freeUp(this)) return
    d.edit().putBoolean("batteriaChiesta", true).apply()
    ask(
        tr("Ricevere le mail anche ad app chiusa?"),
        tr(
            "Per risparmiare batteria Android ferma il collegamento quando il telefono riposa, e gli avvisi arrivano solo riaprendo Posta. Se raggiungi il server con una VPN, togli il risparmio batteria anche alla sua app."
        ),
        tr("Lascia attiva"),
    ) {
        Notices.askBattery(this)
    }
}

/** A new version, once the app is in front, unlocked and with nothing else open. */
internal fun MainActivity.propose(version: String) {
    if (isFinishing || isDestroyed || !Screen.front) {
        Update.recurrence()
        return
    }
    if (sheetIsOpen || Lock.closed(this)) {
        Screen.THREAD.postDelayed({ propose(version) }, 3000)
        return
    }
    val f = Sheet(this, tr("Aggiornamento di Posta"))
    val t =
        v.caption(
                tr(
                    "È uscita la versione {0}. Vuoi scaricarla e installarla adesso? L'app si chiude per aggiornarsi, poi la riapri.",
                    version,
                ),
                15.5,
                hue = v.col.text2,
            )
            .apply {
                setLineSpacing(0f, 1.1f)
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
    f.body.addView(t)
    var yes = false
    f.closed = { if (!yes) Update.postpone(this, version) }
    f.push(
        v.button(tr("Non ora"), false) { f.shut() },
        v.button(tr("Scarica e installa")) {
            yes = true
            f.push()
            t.text = tr("Scarico la versione {0}…", version)
            Update.search(this) { r -> runOnUiThread { t.text = r } }
        },
    )
    f.openUp()
}
