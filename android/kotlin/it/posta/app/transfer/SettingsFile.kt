package it.posta.app

import android.content.Intent
import android.view.View
import android.widget.LinearLayout
import org.json.*

/**
 * The settings in a file, and back: what a move to another server needs besides the mail. As SettingsFile.tsx on the
 * site.
 */
internal class SettingsFile(private val s: SettingsScreen, place: LinearLayout) {
    private val v = s.v
    private val outcome =
        v.caption(last, 14.5, hue = v.col.text2).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = if (last.isEmpty()) View.GONE else View.VISIBLE
            layoutParams = spot(above = v.dp(10))
        }

    init {
        place.addView(
            v.tab(
                v.caption(s.tr("Le impostazioni"), 17, true).apply { layoutParams = spot(below = v.dp(10)) },
                v.button(s.tr("Scarica le impostazioni"), glyph = R.drawable.i_download) { save() },
                v.button(s.tr("Riprendi da un file"), false, R.drawable.i_attachment) { choose() }
                    .apply { layoutParams = spot(above = v.dp(8)) },
                outcome,
                v.explain(
                    s.tr(
                        "Firme, regole, categorie, risposte pronte, risposta automatica e preferenze; per chi gestisce il server anche ciò che ha deciso per tutti. Nessuna password: su un altro server collega prima le stesse caselle."
                    )
                ),
            )
        )
    }

    private fun save() =
        s.pick(
            Intent(Intent.ACTION_CREATE_DOCUMENT)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "posta-impostazioni.json")
        ) { to ->
            s.perform({
                val d = Api.obj(s, "GET", "/api/settings/export").toString(2).toByteArray()
                // "wt": over a file already there, nothing of the old one is left.
                (s.contentResolver.openOutputStream(to, "wt") ?: throw java.io.IOException("file")).use { it.write(d) }
                Transfers.nameAndSize(s, to).first
            }) {
                s.notice(s.tr("Salvato: {0}", it))
            }
        }

    private fun choose() =
        s.pick(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")) { from ->
            s.perform({
                try {
                    JSONObject(s.contentResolver.openInputStream(from)!!.use { Net.readFrom(it, LARGEST) })
                } catch (e: Exception) {
                    null
                }
            }) { d ->
                if (d == null) s.notice(s.tr("Questo file non contiene le impostazioni di Posta"))
                else
                    s.ask(
                        s.tr("Riprendere le impostazioni da questo file?"),
                        s.tr(
                            "Aspetto, notifiche e le altre preferenze diventano quelle del file. Firme, regole e risposte pronte si aggiungono a quelle che hai."
                        ),
                        s.tr("Riprendi"),
                    ) {
                        importFrom(d)
                    }
            }
        }

    private fun importFrom(d: JSONObject) =
        s.perform({ Api.obj(s, "POST", "/api/settings/import", d, 120_000) to Api.obj(s, "GET", "/api/me") }) { (r, me)
            ->
            last = importSummary(r) { k, x -> s.tr(k, *x) }
            outcome.text = last
            outcome.visibility = View.VISIBLE
            Mail.me = me
            Signatures.forgetIt()
            Mail.forget(s)
            if (MainActivity.follow(s)) s.recreate()
        }

    internal companion object {
        private const val LARGEST = 40 shl 20
        /** What the last file brought: it stays while the page is made again in its new colours. */
        private var last = ""

        /** What came in, and which mailboxes it named that aren't here. */
        fun importSummary(r: JSONObject, words: (String, Array<out Any?>) -> String): String {
            fun tr(k: String, vararg x: Any?) = words(k, x)
            val l = ArrayList<String>()
            if (r.optBoolean("preferences")) l += tr("preferenze")
            if (r.optBoolean("away")) l += tr("risposta automatica")
            for ((k, name) in
                listOf(
                    "signatures" to tr("firme"),
                    "replies" to tr("risposte pronte"),
                    "rules" to tr("regole"),
                    "topics" to tr("categorie"),
                    "senders" to tr("scelte sui mittenti"),
                    "office" to tr("voci decise per tutti"),
                )) r.optInt(k).let { if (it > 0) l += "$name $it" }
            val imported =
                if (l.isEmpty()) tr("Non c’era niente di nuovo da aggiungere.")
                else tr("Riprese: {0}.", l.joinToString(", "))
            val missing = r.optJSONArray("missing").strings()
            return if (missing.isEmpty()) imported
            else
                imported +
                    " " +
                    tr(
                        "Qui non ci sono le caselle {0}: collegale e riprendi il file, così firme e scelte tornano al loro posto.",
                        missing.joinToString(", "),
                    )
        }
    }
}
