package it.posta.app

import android.os.*
import org.json.*

/** A conversation on a screen of its own: on a phone, or when it's opened with no list next to it. */
class Reading : Screen() {
    private var open: Conversation? = null
    private var page: SwipeBack? = null
    override val noticeSpace
        get() = 96

    override val widest
        get() = 900

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val c =
            Conversation(
                this,
                MailRef(
                    JSONObject(
                        intent.getStringExtra("rif")
                            ?: run {
                                finish()
                                return
                            }
                    )
                ),
                beside = false,
            ) {
                goAway()
            }
        open = c
        below = c::below
        val p =
            SwipeBack(this, c.view, { Store.swipeBack(this) && !sheetIsOpen }, ::startsLeaving, ::pushAside) {
                finish()
                @Suppress("DEPRECATION") overridePendingTransition(0, 0)
            }
        page = p
        reveal(p)
        // Made again, for a new theme or a turned phone, it's already there.
        if (b == null) p.comeIn()
    }

    private fun startsLeaving() {
        freshenBehind()
    }

    /** With the arrow, or after an action that takes the message away. */
    private fun goAway() {
        isLeaving = true
        page?.goAway() ?: finish()
    }

    override fun back() = goAway()

    /** The actions change the messages in memory: the open conversation follows them. */
    override fun repaint() {
        open?.renew()
    }

    internal companion object {
        /** Like web/src/writing/openings.ts. */
        fun openings(s: Screen, r: JSONObject, severalRecipients: Boolean): String {
            val n = r.optInt("opens")
            val before = r.str("first")
            val lastOpening = r.str("last")
            if (n > 0 && before != null) {
                val moment = When.full(s, instant(before))
                val t =
                    if (severalRecipients) s.tr("Probabilmente letto da almeno un destinatario: {0}", moment)
                    else s.tr("Probabilmente letto: {0}", moment)
                return if (n > 1 && lastOpening != null)
                    t + " · " + s.tr("{0} volte, l'ultima {1}", n, When.full(s, instant(lastOpening)))
                else t
            }
            return if (r.optBoolean("auto")) s.tr("Scaricato in automatico da un programma: forse non è stato letto.")
            else s.tr("Non risulta aperto. Se il destinatario blocca le immagini, non si può sapere.")
        }
    }
}
