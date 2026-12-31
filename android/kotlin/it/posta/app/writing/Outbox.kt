package it.posta.app

import android.content.Intent
import org.json.*

/** The mail that still has to leave: scheduled, waiting or failed. */
internal class Outbox(private val s: Screen, private val changed: () -> Unit) {
    private val v = s.v
    private val f = Sheet(s, s.tr("Posta in uscita"), whole = true)
    private var stillAll = false

    init {
        redraw()
        f.openUp()
        reload()
        refreshWhileOpen()
    }

    private fun reload() =
        s.perform({ Api.listing(s, "/api/outbox") }) { l ->
            val different = l.toString() != Mail.outbox.toString()
            Mail.outbox = l
            stillAll = false
            if (different || !f.isOpen) changed()
            if (f.isOpen) redraw()
        }

    /** The status changes by itself: while it is being looked at, it is kept under watch. */
    private fun refreshWhileOpen() {
        Screen.THREAD.postDelayed(
            {
                if (f.isOpen && !s.isDestroyed) {
                    if (!stillAll && Screen.front) reload()
                    refreshWhileOpen()
                }
            },
            5000,
        )
    }

    private fun perform(job: () -> Unit, then: () -> Unit = {}) {
        stillAll = true
        redraw()
        s.perform(
            job,
            {
                stillAll = false
                s.showError(it)
                reload()
            },
        ) {
            then()
            reload()
        }
    }

    private fun redraw() {
        f.emptyOut()
        if (Mail.outbox.isEmpty())
            f.body.addView(v.emptyOne(R.drawable.i_done, s.tr("Niente in attesa: tutto è partito.")))
        for (x in Mail.outbox) {
            val id = Api.escape(x.getString("id"))
            val status = x.optString("state")
            val departed = status == "sent" || status == "saving"
            val moment = When.returning(s, instant(x.str("sendAt")))
            val a = x.people("to").joinToString(", ") { it.view }.ifEmpty { s.tr("(solo destinatari nascosti)") }
            val c =
                v.tab(
                    v.caption(x.optString("subject").ifBlank { s.tr("(senza oggetto)") }, 17, true, rows = 2),
                    v.caption(
                            listOfNotNull(
                                    s.tr("A {0}", a),
                                    Mail.mailboxes.find { it.id == x.optString("accountId") }?.label,
                                    x.str("assistant")?.let { s.tr("scritto da “{0}”", it) },
                                )
                                .joinToString(" · "),
                            14,
                            hue = v.col.muted,
                        )
                        .apply { layoutParams = spot(above = v.dp(3)) },
                )
            val mistake = x.str("error")
            val said =
                when (status) {
                    "failed" -> mistake ?: s.tr("Non è partito")
                    "sending" -> s.tr("Sta partendo…")
                    "saving" -> s.tr("Partito. Salvo la copia in Inviati…")
                    "sent" -> s.tr("Partito. Manca la copia in Inviati: riprovo {0}", moment)
                    else -> if (x.optInt("attempts") > 0) s.tr("Riprovo {0}", moment) else s.tr("Parte {0}", moment)
                }
            c.addView(
                v.caption(said, 14, true, if (status == "failed") v.col.danger else v.col.text2).apply {
                    layoutParams = spot(above = v.dp(8))
                }
            )
            if (mistake != null && status != "failed")
                c.addView(v.caption(mistake, 13.5, hue = v.col.danger).apply { layoutParams = spot(above = v.dp(3)) })
            val yes = !stillAll && status != "sending" && status != "saving"
            fun iconButton(label: String, primary: Boolean = false, red: Boolean = false, perform: () -> Unit) {
                c.addView(
                    v.button(label, primary, red = red, tall = 42, perform = perform).apply {
                        isEnabled = yes
                        alpha = if (yes) 1f else .5f
                        layoutParams = spot(above = v.dp(8))
                    }
                )
            }
            iconButton(
                if (departed) s.tr("Riprova la copia")
                else if (status == "failed") s.tr("Riprova") else s.tr("Invia ora"),
                true,
            ) {
                perform({ Api.text(s, "POST", "/api/outbox/$id/send-now", timeout = 60_000) })
            }
            if (!departed)
                iconButton(s.tr("Ferma e modifica")) {
                    var draft: JSONObject? = null
                    perform({
                        draft = Api.obj(s, "POST", "/api/outbox/$id/cancel", timeout = 60_000).optJSONObject("draft")
                    }) {
                        draft?.let {
                            f.shut()
                            s.startActivity(Intent(s, Compose::class.java).putExtra("bozza", it.toString()))
                        } ?: s.notice(s.tr("Invio annullato: il messaggio è in Bozze."))
                    }
                }
            iconButton(if (departed) s.tr("Rinuncia alla copia") else s.tr("Elimina"), red = true) {
                val erase = { perform({ Api.text(s, "DELETE", "/api/outbox/$id") }) }
                val what = x.optString("subject").ifBlank { s.tr("(senza oggetto)") }
                val label = if (departed) s.tr("Rinuncia alla copia") else s.tr("Elimina")
                s.ask(
                    label,
                    if (departed) s.tr("“{0}” è già partito. Rinunciare alla copia in Inviati?", what)
                    else s.tr("Eliminare “{0}” senza inviarlo?", what),
                    label,
                    true,
                ) {
                    erase()
                }
            }
            f.body.addView(c)
        }
    }
}
