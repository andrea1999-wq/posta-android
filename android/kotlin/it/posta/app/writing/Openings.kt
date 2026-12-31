package it.posta.app

import android.view.*
import org.json.JSONObject

/**
 * The messages sent with the reading pixel, and whether they were opened: as in
 * web/src/writing/components/OpeningsDialog.tsx.
 */
internal class Openings(private val s: Screen, private val see: (JSONObject) -> Unit) {
    private val v = s.v
    private val f = Sheet(s, s.tr("Pixel di lettura"), whole = true)
    private var all: List<JSONObject>? = null
    private var mistake: String? = null
    private var wanted = 0

    init {
        tabs()
        redraw()
        f.openUp()
        s.perform(
            { Api.obj(s, "GET", "/api/tracked", timeout = 60_000).optJSONArray("messages").subjects() },
            {
                mistake = Api.explain(s, it)
                redraw()
            },
        ) {
            all = it
            tabs()
            redraw()
        }
    }

    private fun tabs() {
        f.head.removeAllViews()
        f.head.addView(
            v.tabs(
                listOf(s.tr("Tutte"), s.tr("Aperte"), s.tr("Non aperte")).mapIndexed { i, n ->
                    all?.let { "$n ${picks(it, i).size}" } ?: n
                },
                wanted,
            ) {
                wanted = it
                f.inTop()
                redraw()
            },
            spot(below = v.dp(12)),
        )
    }

    private fun redraw() {
        f.emptyOut()
        val c = f.body
        val l = all
        c.addView(
            v.explain(
                    s.tr(
                        "Le mail che hai inviato chiedendo di sapere se vengono aperte. È un’indicazione, non una prova: chi blocca le immagini non risulta, e certi programmi le scaricano da soli."
                    )
                )
                .apply { layoutParams = spot(side = v.dp(8), below = v.dp(12)) }
        )
        mistake?.let {
            c.addView(v.caption(it, 14.5, hue = v.col.danger).apply { layoutParams = spot(side = v.dp(8)) })
            return
        }
        if (l == null) {
            c.addView(v.spin())
            return
        }
        val yes = picks(l, wanted)
        if (yes.isEmpty())
            c.addView(
                v.emptyOne(
                    R.drawable.i_eye,
                    if (l.isEmpty())
                        s.tr(
                            "Nessuna mail inviata con il pixel. Quando ne mandi una, Posta ti chiede se vuoi sapere quando viene aperta."
                        )
                    else s.tr("Nessuna mail qui."),
                )
            )
        for (m in yes.take(300)) c.addView(option(m))
    }

    private fun option(m: JSONObject): View {
        val r = m.optJSONObject("reads") ?: JSONObject()
        val opened = r.optInt("opens") > 0
        val subjectLine = m.str("subject")
        val moment = instant(m.str("sentAt"))
        val a = m.people("to")
        val mailbox = Mail.mailboxes.find { it.id == m.optString("accountId") }
        val outcome =
            if (opened) s.tr("Probabilmente letta")
            else if (moment > System.currentTimeMillis()) s.tr("Deve partire")
            else if (r.optBoolean("auto")) s.tr("Scaricata in automatico, forse non letta")
            else s.tr("Non risulta aperta")
        val shade = if (opened) v.col.success else v.col.muted
        val texts =
            v.stack(
                0,
                v.caption(
                    subjectLine?.ifBlank { s.tr("(senza oggetto)") } ?: s.tr("(non è più negli inviati)"),
                    16,
                    true,
                    rows = 2,
                ),
                v.caption(
                    listOfNotNull(
                            if (a.isEmpty()) null else s.tr("A: {0}", a.joinToString(", ") { it.view }),
                            When.list(s, moment),
                            if (Mail.mailboxes.size > 1) mailbox?.label else null,
                        )
                        .joinToString(" · "),
                    13,
                    hue = v.col.muted,
                    rows = 2,
                ),
                v.caption(outcome, 13.5, true, shade).apply { layoutParams = spot(above = v.dp(4)) },
            )
        if (opened || r.optBoolean("auto"))
            texts.addView(v.caption(Reading.openings(s, r, a.size > 1), 13, hue = v.col.text2))
        val eye =
            v.figure(if (opened) R.drawable.i_eye else R.drawable.i_eye_off, shade, 40).apply {
                background = v.rounded(v.col.surface2, 99)
                v.dp(11).let { setPadding(it, it, it, it) }
            }
        val mailRow = v.row(eye, texts.apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) } })
        if (Mail.sa225)
            mailRow.addView(v.glyph(R.drawable.i_delete, s.tr("Togli dalla lista"), inner = 18) { takeAway(m) })
        return v.tab(mailRow.apply { gravity = Gravity.TOP }).apply {
            if (subjectLine != null) {
                accessibilityDelegate = Ui.PUSH
                tooltipText = s.tr("Apri negli inviati")
                setOnClickListener {
                    f.shut()
                    see(m)
                }
            }
        }
    }

    private fun takeAway(m: JSONObject) =
        s.ask(
            s.tr("Non seguire più questa mail?"),
            s.tr("Non saprai più se viene aperta. La mail resta negli inviati."),
            s.tr("Togli dalla lista"),
            red = true,
        ) {
            s.perform({
                Api.text(
                    s,
                    "POST",
                    "/api/tracked/forget",
                    JSONObject().put("accountId", m.optString("accountId")).put("messageId", m.optString("messageId")),
                )
            }) {
                all = all?.minus(m)
                tabs()
                redraw()
            }
        }

    companion object {
        /** 0 all, 1 opened, 2 not opened. */
        fun picks(l: List<JSONObject>, wanted: Int) =
            if (wanted == 0) l
            else l.filter { ((it.optJSONObject("reads")?.optInt("opens") ?: 0) > 0) == (wanted == 1) }
    }
}
