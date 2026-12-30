package it.posta.app

import android.view.View
import org.json.JSONObject

/** "Continua con Google" o "Continua con Microsoft": si entra dal loro sito, in una finestra privata del browser vero, e intanto si aspetta qui. */
internal class FromTheSite(private val f: Sheet, private val who: String, private val store: () -> JSONObject, private val relink: Boolean = false, private val short: Boolean = false, private val calendars: Boolean = false, /** The permission to upload files to Drive or OneDrive. */ private val file: Boolean = false, /** What to warn about, and the mailbox. */ private val done: (String?, String?) -> Unit) {
    private val s = f.s; private val v = s.v; private val label = NAMES.getValue(who)
    val viewOf = v.stack(0)
    private var waiting: String? = null
    init { pushButton(null) }
    private fun pushButton(mistake: String?) {
        waiting = null; viewOf.removeAllViews()
        viewOf.addView(v.button(if (relink) s.tr("Ricollega con {0}", label) else s.tr("Continua con {0}", label), short.not(), if (who == "google") R.drawable.i_google else R.drawable.i_microsoft) { parts(true) })
        if (mistake != null) viewOf.addView(v.caption(mistake, 14, hue = v.col.danger).apply { layoutParams = spot(above = v.dp(8)) })
        if (!short) viewOf.addView(v.explain(if (file) s.tr("Si apre il sito di {0} e ti chiede il permesso per i file, separato da quello per la posta.", label) else if (calendars) s.tr("Si apre il sito di Google e ti chiede il permesso per i calendari, separato da quello per la posta.")
            else if (who == "google") s.tr("Si apre il sito di Google: Posta non vede la tua password.")
            else s.tr("Si apre il sito di Microsoft: Posta non vede la tua password. Con una casella di lavoro può servire il via libera di chi gestisce l’azienda.")))
        if (!short) { viewOf.addView(v.explain(s.tr("Si apre in una finestra privata: l’account non resta nel browser."))); viewOf.addView(v.button(s.tr("Usa il browser normale"), false, bare = true, tall = 40) { parts(false) }) }
        if (!short && who == "google") viewOf.addView(ServerSignIns.googleNotice(s))
    }
    private fun parts(forgets: Boolean) = s.perform({ Api.obj(s, "POST", "/api/oauth/$who/start", store().apply { if (calendars) put("calendar", true); if (file) put("files", true) }) }, { pushButton(Api.explain(s, it)) }) { r ->
        waiting = r.getString("id"); viewOf.removeAllViews()
        viewOf.addView(v.note(R.drawable.i_clock, s.tr("Ti aspetto: finisci l'accesso nella pagina di {0}.", label), v.button(s.tr("Ricomincia"), false, tall = 40) { pushButton(null) }))
        // The same page, if the private window didn't open or isn't wanted after all.
        val page = r.getString("url"); viewOf.addView(v.button(s.tr("Usa il browser normale"), false, bare = true, tall = 40) { s.openInTheBrowser(page) })
        if (who == "google") viewOf.addView(ServerSignIns.googleNotice(s))
        if (forgets) PrivateWindow.open(s, page) else s.openInTheBrowser(page); watch(waiting!!)
    }
    private fun watch(id: String) { Screen.THREAD.postDelayed({
        if (waiting != id || !f.isOpen || s.isDestroyed) return@postDelayed
        s.perform({ Api.obj(s, "GET", "/api/oauth/$who/start/" + Api.q(id)) }, { watch(id) }) { r ->
            if (waiting == id) when (r.optString("state")) { "done" -> { waiting = null; done(r.str("warning"), r.str("accountId")) }; "error" -> pushButton(r.str("error") ?: s.tr("Accesso non riuscito.")); else -> watch(id) }
        }
    }, 2000) }
    companion object { val NAMES = mapOf("google" to "Google", "microsoft" to "Microsoft") }
}
