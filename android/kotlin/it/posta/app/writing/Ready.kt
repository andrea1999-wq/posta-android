package it.posta.app

import org.json.JSONObject

/**
 * While writing: a ready-made reply where the cursor is, its details filled in by the server, and after how many days
 * to be told that nobody has answered. As ReplyMenu.tsx and WaitMenu.tsx on the site.
 */
internal class Ready(
    private val s: Screen,
    private val text: EditorView,
    private val mailbox: () -> String,
    /** Whom it goes to, and the subject. */
    private val fields: () -> Pair<String, String>,
) {
    /** 0: not to be told. */
    var days = 0
        private set

    fun choose() {
        s.hideKeyboard()
        val where = mailbox()
        s.perform({ Api.obj(s, "GET", "/api/replies") }) { r ->
            val l = usable(r, where)
            s.choose(
                s.tr("Quale risposta?"),
                l.map { (x, shared) ->
                    Screen.Entry(
                        x.optString("name"),
                        R.drawable.i_ready,
                        note = if (shared) s.tr("condivisa§risposta") else null,
                    ) {
                        put(x.getString("id"))
                    }
                },
                if (l.isEmpty()) s.tr("Non hai ancora risposte pronte: si scrivono nelle impostazioni, in “Risposte”.")
                else null,
            )
        }
    }

    private fun put(id: String) {
        val (to, subject) = fields()
        s.perform({
            Api.obj(
                s,
                "POST",
                "/api/replies/" + Api.escape(id) + "/text",
                JSONObject().put("accountId", mailbox()).put("to", to).put("subject", subject),
            )
        }) {
            text.call("insertReply", it.getString("html"))
        }
    }

    fun wait(changed: () -> Unit) {
        s.hideKeyboard()
        fun set(n: Int) {
            days = n
            changed()
        }
        s.choose(
            s.tr("Avvisarti se nessuno risponde entro…"),
            Waiting.DAYS.map { n ->
                Screen.Entry(Waiting.daysName(n) { k, x -> s.tr(k, *x) }, R.drawable.i_hourglass, n == days) { set(n) }
            } + Screen.Entry(s.tr("Non avvisarmi"), R.drawable.i_close, days == 0) { set(0) },
        )
    }

    companion object {
        /** Those for the mailbox one writes from, and whether they're shared. */
        fun usable(r: JSONObject, mailbox: String) =
            r.optJSONArray("own").subjects().map { it to false } +
                r.optJSONArray("shared")
                    .subjects()
                    .filter { mailbox in it.optJSONArray("accounts").strings() }
                    .map { it to true }
    }
}
