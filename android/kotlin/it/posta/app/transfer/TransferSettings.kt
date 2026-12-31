package it.posta.app

import android.content.Intent
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import org.json.*

/**
 * The section "Esporta e importa" of the settings: takes the mail of a mailbox away in a file, and puts it back. As
 * TransferSettings.tsx.
 */
internal class TransferSettings(private val s: SettingsScreen, private val place: LinearLayout) {
    private val v = s.v
    private var list = emptyList<JSONObject>()
    private var mailbox = Mail.mailboxes.firstOrNull()
    private var from = ""
    private var into = ""
    private var lock = false
    /** What is being typed stays, while the numbers move. */
    private val one = secret(s.tr("Password del file"))
    private val two = secret(s.tr("Ripeti la password"))
    private val opening = secret(s.tr("Password del file"))
    private val view = v.stack(0).also(place::addView)
    private val here
        get() = view.parent === place && view.isAttachedToWindow

    init {
        redraw()
        Transfers.changed = {
            if (here) {
                redraw()
                refreshWhileRunning()
            }
        }
        view.post { refreshWhileRunning() }
        if (Mail.mailboxes.any { it.folders == null } || Mail.mailboxes.isEmpty())
            s.perform(
                {
                    Api.listing(s, "/api/accounts").map(::Mailbox) to
                        Api.listing(s, "/api/folders").associateBy { it.getString("accountId") }
                },
                {},
            ) { (l, f) ->
                Mail.mailboxes = l.onEach { c -> c.folders = f[c.id]?.optJSONArray("folders").subjects().map(::Folder) }
                mailbox = l.find { it.id == mailbox?.id } ?: l.firstOrNull()
                redraw()
            }
    }

    private fun secret(label: String) =
        v.inputField(label, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, null).apply {
            contentDescription = label
        }

    private var asking = false

    private fun refreshWhileRunning() {
        if (asking) return
        asking = true
        s.perform({ Api.listing(s, "/api/transfers") }, { asking = false }) {
            asking = false
            list = it
            if (here) {
                redraw()
                if (Transfers.saving || it.any(::running)) view.postDelayed(::refreshWhileRunning, 1000)
            }
        }
    }

    private fun running(t: JSONObject) = t.optString("state") == "running"

    private fun runs(kind: String) = list.any { it.optString("kind") == kind && running(it) }

    private fun gap(x: View) = x.apply { layoutParams = spot(above = v.dp(10)) }

    private fun status(c: LinearLayout, kind: String) {
        val t = list.find { it.optString("kind") == kind } ?: return
        val id = t.optString("accountId")
        val other =
            if (id == mailbox?.id) "" else Mail.mailboxes.find { it.id == id }?.let { " (${it.email})" }.orEmpty()
        c.addView(
            gap(
                v.row(
                    v.caption(
                            describe(t) { k, x -> s.tr(k, *x) } + other,
                            14.5,
                            hue = if (t.optString("state") == "failed") v.col.danger else v.col.text2,
                        )
                        .apply { layoutParams = spot(0, bulk = 1f) },
                    v.button(if (running(t)) s.tr("Ferma") else s.tr("Chiudi"), false, tall = 40) {
                            s.perform({ Api.text(s, "DELETE", "/api/transfers/" + Api.escape(t.optString("id"))) }) {
                                refreshWhileRunning()
                            }
                        }
                        .apply { layoutParams = spot(CORRECT) },
                )
            )
        )
    }

    private fun folders(label: String, first: String, now: String, change: (String) -> Unit): Array<View> {
        val l =
            listOf("" to first) +
                mailbox?.inOrder().orEmpty().filter { it.openable }.map { it.route to s.folderName(it) }
        return arrayOf(
            v.labelOf(label),
            v.dropdown(l.find { it.first == now }?.second ?: first, label) {
                s.choose(
                    label,
                    l.map { (k, n) ->
                        Screen.Entry(n, chosen = k == now) {
                            change(k)
                            redraw()
                        }
                    },
                )
            },
        )
    }

    private fun redraw() {
        for (x in listOf(one, two, opening)) (x.parent as? android.view.ViewGroup)?.removeView(x)
        view.removeAllViews()
        v.labels = null
        val m = mailbox ?: return view.addView(v.tab(v.explain(s.tr("Collega prima una casella."))))
        if (Mail.mailboxes.size > 1)
            view.addView(
                v.tab(
                    v.labelOf(s.tr("Casella")),
                    v.dropdown(m.email, s.tr("Casella")) {
                        s.choose(
                            s.tr("Casella"),
                            Mail.mailboxes.map { x ->
                                Screen.Entry(x.email, chosen = x.id == m.id) {
                                    mailbox = x
                                    from = ""
                                    into = ""
                                    redraw()
                                }
                            },
                        )
                    },
                )
            )

        val a =
            v.tab(
                v.caption(s.tr("Esporta"), 17, true).apply { layoutParams = spot(below = v.dp(10)) },
                *folders(s.tr("Cartella"), s.tr("Tutte le cartelle"), from) { from = it },
                v.chosen(s.tr("Proteggi il file con una password"), lock) {
                    lock = it
                    redraw()
                },
            )
        if (lock) {
            a.addView(gap(one))
            a.addView(gap(two))
        }
        if (!runs("export") && !Transfers.saving)
            a.addView(gap(v.button(s.tr("Esporta"), glyph = R.drawable.i_download) { export(m) }))
        status(a, "export")
        a.addView(
            v.explain(
                s.tr(
                    "Scarica uno ZIP con un file MBOX per cartella: lo leggono Posta, Thunderbird, Apple Mail e molti altri. Nella casella non cambia niente."
                ) +
                    " " +
                    (if (lock)
                        s.tr(
                            "Senza la password non si apre, e se la perdi nessuno può recuperarla. Fuori da Posta serve un programma come 7-Zip: Windows da solo non ci riesce. I nomi delle cartelle restano leggibili."
                        )
                    else s.tr("Il file non è cifrato: chi lo ha può leggere tutto.")) +
                    " " +
                    s.tr("Tieni aperta Posta finché non è scaricato.")
            )
        )
        view.addView(a)

        val b =
            v.tab(
                v.caption(s.tr("Importa"), 17, true).apply { layoutParams = spot(below = v.dp(10)) },
                *folders(s.tr("Cartella"), s.tr("Nelle cartelle indicate dal file"), into) { into = it },
            )
        val g = Transfers.going
        val wait = Transfers.locked
        if (g != null) {
            b.addView(
                gap(
                    v.caption(
                        s.tr("Carico {0}: {1}%. Tieni aperta Posta finché non è caricato.", g.label, g.percent),
                        14.5,
                        hue = v.col.text2,
                    )
                )
            )
            b.addView(gap(v.button(s.tr("Ferma"), false) { g.stop = true }))
        } else if (wait != null) {
            b.addView(
                gap(
                    if (wait.second) v.caption(s.tr("Password sbagliata. Riprova."), 14.5, hue = v.col.danger)
                    else
                        v.caption(
                            s.tr("{0} è protetto: scrivi la password del file.", wait.first.label),
                            14.5,
                            hue = v.col.text2,
                        )
                )
            )
            b.addView(gap(opening))
            b.addView(
                gap(
                    SideBySide(
                        v,
                        listOf(
                            v.button(s.tr("Annulla"), false) { Transfers.giveUp(s) },
                            v.button(s.tr("Importa")) {
                                val p = opening.text.toString()
                                if (p.isNotEmpty()) {
                                    opening.setText("")
                                    s.hideKeyboard()
                                    Transfers.begin(s, wait.first, p)
                                }
                            },
                        ),
                    )
                )
            )
        } else {
            if (!runs("import"))
                b.addView(
                    gap(
                        v.button(s.tr("Scegli il file"), glyph = R.drawable.i_attachment) {
                            s.pick(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")) {
                                Transfers.import(s, m.id, into.ifEmpty { null }, it)
                            }
                        }
                    )
                )
            status(b, "import")
        }
        b.addView(
            v.explain(
                s.tr(
                    "Va bene uno ZIP, un MBOX o un EML, anche da Thunderbird o Google Takeout. Le cartelle che mancano vengono create e i messaggi che ci sono già non si ripetono. Una volta caricato il file, puoi chiudere Posta."
                ) + " " + s.tr("Finché importa, il file resta sul server: si cancella appena ha finito.")
            )
        )
        view.addView(b)
    }

    private fun export(m: Mailbox) {
        val p = if (lock) one.text.toString() else ""
        if (lock)
            fault(p, two.text.toString())?.let {
                return s.notice(s.tr(it, SHORTEST))
            }
        val folder = from
        s.hideKeyboard()
        s.pick(
            Intent(Intent.ACTION_CREATE_DOCUMENT)
                .setType("application/zip")
                .putExtra(Intent.EXTRA_TITLE, Downloads.fileName(m.email + ".zip"))
        ) { to ->
            one.setText("")
            two.setText("")
            lock = false
            Transfers.export(s, m.id, folder, p, to)
            refreshWhileRunning()
        }
    }

    companion object {
        /** What the server asks for too. */
        const val SHORTEST = 8

        /** What is wrong with the password chosen, if anything. */
        fun fault(one: String, two: String) =
            if (one.length < SHORTEST) "Almeno {0} caratteri."
            else if (one != two) "Le due password non coincidono" else null

        /** How it went, or how it is going, in one sentence. */
        fun describe(t: JSONObject, tr: (String, Array<out Any?>) -> String): String {
            fun t(k: String, vararg x: Any?) = tr(k, x)
            val export = t.optString("kind") == "export"
            val done = t.optInt("done")
            val skipped = t.optInt("skipped")
            val failed = t.optInt("failed")
            val count =
                listOfNotNull(
                        if (export) t("Esportati: {0}", done) else t("Importati: {0}", done),
                        if (!export && skipped > 0) t("già presenti: {0}", skipped) else null,
                        if (failed > 0) t("non riusciti: {0}", failed) else null,
                    )
                    .joinToString(", ")
            return when (t.optString("state")) {
                "failed" -> (t.str("error") ?: t("Non riuscito")) + if (done + skipped > 0) " $count" else ""
                "cancelled" -> (if (export) t("Esportazione fermata.") else t("Importazione fermata.")) + " " + count
                "running" -> "${t.optInt("percent")}% · $count"
                else -> count
            }
        }
    }
}
