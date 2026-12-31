package it.posta.app

import org.json.*

/**
 * What a long conversation says, in short, by one's own assistant and only through the connector (MCP), as Summary.tsx
 * on the site.
 */
internal class Summary(
    private val s: Screen,
    /** From the oldest. */
    thread: List<MailRef>,
) {
    private val v = s.v
    private val f = Sheet(s, s.tr("Riassunto"))
    /** Its number on the server: null when there's nothing left to forget there. */
    private var id: String? = null
    private var read = false

    init {
        val body =
            JSONObject()
                .put("accountId", thread[0].mailbox)
                .put("task", "summary")
                .put("written", "")
                .put("wish", "")
                .put("about", JSONObject.NULL)
                .put("thread", JSONArray(thread.map { it.json() }))
        s.perform({ Api.obj(s, "POST", "/api/writing-help", body) }) { r ->
            id = r.getString("id")
            f.closed = ::forget
            waiting(r)
            f.openUp()
            s.openInTheBrowser(r.getString("url"))
            later(r)
        }
    }

    private fun waiting(r: JSONObject) {
        f.emptyOut()
        val url = r.getString("url")
        f.body.addView(
            v.caption(
                    if (read) s.tr("L’assistente sta scrivendo…")
                    else s.tr("Manda la richiesta nella pagina di Claude: il testo torna qui da solo."),
                    15.5,
                    hue = v.col.text2,
                )
                .apply { accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE }
        )
        f.body.addView(
            v.button(s.tr("Apri Claude"), glyph = R.drawable.i_assistant) { s.openInTheBrowser(url) }
                .apply { layoutParams = spot(above = v.dp(12)) }
        )
        f.body.addView(
            v.button(s.tr("Copia la richiesta per un altro assistente"), false, R.drawable.i_copy) {
                    s.copyOut(r.getString("prompt"))
                }
                .apply { layoutParams = spot(above = v.dp(8)) }
        )
    }

    /** While this screen isn't in front nobody asks: one is on the assistant's page. */
    private fun later(r: JSONObject) {
        Screen.THREAD.postDelayed(
            {
                if (s.isDestroyed) forget()
                else if (f.isOpen) {
                    if (Screen.front) look(r) else later(r)
                }
            },
            2000,
        )
    }

    private fun look(r: JSONObject) =
        s.perform(
            { Api.obj(s, "GET", "/api/writing-help/" + Api.escape(r.getString("id"))) },
            { e ->
                // Gone for good, or only out of reach for a moment.
                if (e is Api.Failure && e.status == 404) {
                    id = null
                    f.shut()
                    s.showError(e)
                } else later(r)
            },
        ) { x ->
            if (!f.isOpen) return@perform
            when (x.optString("state")) {
                "done" -> {
                    forget()
                    done(x)
                }
                "read" -> {
                    if (!read) {
                        read = true
                        waiting(r)
                    }
                    later(r)
                }
                else -> later(r)
            }
        }

    private fun done(x: JSONObject) {
        f.emptyOut()
        f.heading(s.tr("Riassunto di {0}", x.optString("by")))
        val text = x.optString("text")
        f.body.addView(
            v.caption(text, 16).apply {
                setTextIsSelectable(true)
                setLineSpacing(0f, 1.12f)
                background = v.rounded(v.col.veil, 16)
                setPadding(v.dp(15), v.dp(12), v.dp(15), v.dp(12))
            }
        )
        f.push(v.button(s.tr("Copia"), false, R.drawable.i_copy) { s.copyOut(text) })
    }

    /** The request doesn't stay on the server for an assistant to find. */
    private fun forget() {
        val x = id ?: return
        id = null
        val c = s.applicationContext
        Screen.THREADS.execute {
            try {
                Api.text(c, "DELETE", "/api/writing-help/" + Api.escape(x))
            } catch (e: Exception) {}
        }
    }

    internal companion object {
        /** Shorter ones are read sooner than summed up. */
        private const val ENOUGH = 3

        fun offered(messages: Int) = messages >= ENOUGH && Waiting.known
    }
}
