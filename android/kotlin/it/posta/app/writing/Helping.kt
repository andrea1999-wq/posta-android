package it.posta.app

import android.text.InputType
import android.view.View
import android.widget.TextView
import org.json.JSONObject

/**
 * Help while writing, from one's own assistant and only through the connector (MCP), as AssistantPanel.tsx on the site:
 * Posta leaves the request, the assistant reads it and hands back a text. With the direct answer on (settings,
 * assistants) it goes straight into the message and can be taken back; off, or if one went on writing meanwhile,
 * nothing changes until one says so.
 */
internal class Helping(
    private val s: Screen,
    private val text: EditorView,
    private val mailbox: () -> String,
    private val answering: () -> JSONObject?,
) {
    private val v = s.v

    private class Asked(
        val id: String,
        val url: String,
        val prompt: String,
        /** What was written when it was asked. */
        val was: String,
    ) {
        val some
            get() = was.isNotBlank()

        var read = false
        var done: JSONObject? = null
        var seen = false
        var busy = false
    }

    private var asked: Asked? = null
    private var sheet: Sheet? = null
    private var over = false

    fun start() {
        s.hideKeyboard()
        val a = asked
        if (a == null) text.written { question(it) } else if (a.done != null) proposal(a) else waiting(a)
    }

    /** The message is gone: nobody waits any more. */
    fun stop() {
        over = true
        asked?.let(::forget)
        asked = null
    }

    private fun unfold(heading: String, vararg inside: View): Sheet {
        sheet?.shut()
        return Sheet(s, heading).also { f ->
            sheet = f
            f.closed = { if (sheet === f) sheet = null }
            for (x in inside) f.body.addView(x)
            f.openUp()
        }
    }

    private fun small(t: String, glyph: Int = 0, primary: Boolean = false, perform: () -> Unit) =
        v.button(t, primary, glyph, tall = 44, perform = perform).apply { layoutParams = spot(above = v.dp(8)) }

    private fun question(written: String) {
        val some = written.isNotBlank()
        val reply = answering() != null
        val wish =
            v.inputField(
                    if (reply) s.tr("Che cosa rispondere, se vuoi: “sì, ma giovedì”")
                    else s.tr("Che cosa vuoi dire, in due parole"),
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                )
                .apply { filters = arrayOf(android.text.InputFilter.LengthFilter(900)) }
        fun wishText() = wish.text.toString().trim()
        val f = unfold(s.tr("Fatti aiutare dal tuo assistente"), wish)
        if (some) {
            f.body.addView(
                small(s.tr("Scrivi meglio il mio testo"), R.drawable.i_assistant, true) {
                    ask("improve", written, wishText())
                }
            )
            for (t in
                listOf(
                    s.tr("Più breve"),
                    s.tr("Più formale"),
                    s.tr("Più cordiale"),
                    s.tr("Correggi solo gli errori"),
                )) f.body.addView(
                small(t) {
                    ask("improve", written, listOf(t, wishText()).filter { it.isNotEmpty() }.joinToString(". "))
                }
            )
        }
        f.body.addView(
            small(if (reply) s.tr("Scrivi una risposta") else s.tr("Scrivi il messaggio"), R.drawable.i_reply, !some) {
                ask("reply", written, wishText())
            }
        )
        f.body.addView(
            v.explain(
                    if (reply)
                        s.tr("L’assistente legge questa richiesta e il messaggio a cui rispondi. Non spedisce niente.")
                    else s.tr("L’assistente legge questa richiesta. Non spedisce niente.")
                )
                .apply { layoutParams = spot(above = v.dp(12)) }
        )
    }

    private fun ask(task: String, written: String, wish: String) {
        s.hideKeyboard()
        val body =
            JSONObject()
                .put("accountId", mailbox())
                .put("task", task)
                .put("written", written)
                .put("wish", wish)
                .put("about", answering() ?: JSONObject.NULL)
        s.perform({ Api.obj(s, "POST", "/api/writing-help", body) }) { r ->
            val a = Asked(r.getString("id"), r.getString("url"), r.getString("prompt"), written)
            if (over) return@perform forget(a)
            asked = a
            waiting(a)
            s.openInTheBrowser(a.url)
            later(a)
        }
    }

    private fun waiting(a: Asked) {
        val state =
            v.caption(waitingText(a), 15.5, hue = v.col.text2).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                tag = "stato"
            }
        unfold(
            s.tr("Fatti aiutare dal tuo assistente"),
            state,
            small(s.tr("Apri Claude"), R.drawable.i_assistant, true) { s.openInTheBrowser(a.url) },
            small(s.tr("Copia la richiesta per un altro assistente"), R.drawable.i_copy) { s.copyOut(a.prompt) },
            small(s.tr("Annulla")) {
                asked = null
                forget(a)
                sheet?.shut()
            },
        )
    }

    private fun waitingText(a: Asked) =
        if (a.read) s.tr("L’assistente sta scrivendo…")
        else s.tr("Manda la richiesta nella pagina di Claude: il testo torna qui da solo.")

    /** Straight into the message; the page refuses if what is written is no longer what the assistant was given. */
    private fun putIn(a: Asked, r: JSONObject) =
        text.answer("rewriteIf", r.optString("text"), a.was) { yes ->
            if (asked !== a || over) return@answer
            if (yes != true) return@answer proposal(a)
            asked = null
            forget(a)
            sheet?.shut()
            s.notice(s.tr("Il testo di {0} è nel messaggio", r.optString("by")), s.tr("Annulla"), lasts = 20_000) {
                back()
            }
        }

    /** Changed since then: one's own changes aren't thrown away without a word. */
    private fun back() =
        text.answer("putBack") {
            if (it == false)
                s.ask(
                    s.tr("Rimettere il testo di prima?"),
                    s.tr("Quello che hai cambiato dopo si perde."),
                    s.tr("Rimetti"),
                    true,
                ) {
                    text.call("putBack", true)
                }
        }

    private fun proposal(a: Asked) {
        val r = a.done ?: return
        a.seen = true
        fun end() {
            asked = null
            forget(a)
            sheet?.shut()
        }
        unfold(
            s.tr("La proposta di {0}", r.optString("by")),
            v.caption(r.optString("text"), 16).apply {
                setTextIsSelectable(true)
                background = v.rounded(v.col.veil, 16)
                setPadding(v.dp(15), v.dp(12), v.dp(15), v.dp(12))
            },
            small(
                if (a.some) s.tr("Usa al posto del mio testo") else s.tr("Usa questo testo"),
                R.drawable.i_done,
                true,
            ) {
                end()
                text.call("rewrite", r.optString("text"))
            },
            small(s.tr("Chiedi di nuovo"), R.drawable.i_refresh) {
                end()
                text.written { question(it) }
            },
        )
    }

    /** While this screen isn't in front nobody asks: one is on the assistant's page. */
    private fun later(a: Asked) {
        Screen.THREAD.postDelayed(
            {
                if (asked === a && !over && !s.isDestroyed) {
                    if (Screen.front) look(a) else later(a)
                }
            },
            2000,
        )
    }

    private fun look(a: Asked) {
        if (a.busy || a.done != null) return
        a.busy = true
        s.perform(
            { Api.obj(s, "GET", "/api/writing-help/" + Api.escape(a.id)) },
            { e ->
                a.busy = false
                // Gone for good, or only out of reach for a moment.
                if (asked === a && e is Api.Failure && e.status == 404) {
                    asked = null
                    sheet?.shut()
                    s.showError(e)
                } else later(a)
            },
        ) { r ->
            a.busy = false
            if (asked !== a || over) return@perform
            when (r.optString("state")) {
                "done" -> {
                    a.done = r
                    if (Mail.prefs.optBoolean("assistantDirect")) putIn(a, r) else proposal(a)
                }
                "read" -> {
                    if (!a.read) {
                        a.read = true
                        sheet?.body?.findViewWithTag<TextView>("stato")?.text = waitingText(a)
                    }
                    later(a)
                }
                else -> later(a)
            }
        }
    }

    private fun forget(a: Asked) {
        val c = s.applicationContext
        Screen.THREADS.execute {
            try {
                Api.text(c, "DELETE", "/api/writing-help/" + Api.escape(a.id))
            } catch (e: Exception) {}
        }
    }

    companion object {
        val known
            get() = Mail.knows("1.29", "99")
    }
}
