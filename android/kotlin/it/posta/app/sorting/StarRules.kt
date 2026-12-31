package it.posta.app

import android.text.*
import android.view.*
import android.widget.*
import org.json.*

/** Words that star a message by themselves when it arrives, as in web/src/sorting/components/StarRules.tsx. */
internal class StarRules(private val s: Screen, private val place: LinearLayout) {
    class Word(var spot: String = "any", var caption: String = "")

    private val v = s.v
    private val c = v.tab().apply { visibility = View.GONE }
    private var ruleList: List<JSONObject> = emptyList()
    private var rows = arrayListOf(Word())
    private var all = true
    private var already = false
    private var busy = false
    private var outcome: Pair<String, Boolean>? = null
    private val names =
        linkedMapOf(
            "any" to s.tr("Oggetto o testo"),
            "subject" to s.tr("Oggetto"),
            "text" to s.tr("Testo"),
            "from" to s.tr("Mittente"),
        )

    init {
        place.addView(c)
        // An older server has no rules: the card stays hidden.
        s.perform(
            { Api.listing(s, "/api/star-rules") },
            { e ->
                if ((e as? Api.Failure)?.status != 404) {
                    c.visibility = View.VISIBLE
                    outcome = Api.explain(s, e) to true
                    redraw()
                }
            },
        ) {
            ruleList = it
            c.visibility = View.VISIBLE
            redraw()
        }
    }

    private fun perform(job: () -> JSONObject?, done: (JSONObject?) -> Unit) {
        if (busy) return
        busy = true
        outcome = null
        s.hideKeyboard()
        redraw()
        s.perform(
            job,
            {
                busy = false
                outcome = Api.explain(s, it) to true
                redraw()
            },
        ) {
            busy = false
            done(it)
            redraw()
        }
    }

    private fun redraw() {
        c.removeAllViews()
        c.addView(v.labelOf(s.tr("Contrassegna da sola le mail con queste parole")))
        if (ruleList.isNotEmpty())
            c.addView(
                v.listing(
                    ruleList.map { r ->
                        v.row(
                            v.caption(describe(r, names, s.tr(" e "), s.tr(" oppure ")), 15).apply {
                                layoutParams = spot(0, bulk = 1f)
                            },
                            v.glyph(R.drawable.i_close, s.tr("Togli questa regola"), inner = 17) {
                                perform({
                                    JSONObject()
                                        .put(
                                            "rules",
                                            JSONArray(
                                                Api.text(
                                                    s,
                                                    "DELETE",
                                                    "/api/star-rules/" + Api.escape(r.getString("id")),
                                                )
                                            ),
                                        )
                                }) {
                                    ruleList = it!!.getJSONArray("rules").subjects()
                                }
                            },
                        )
                    }
                )
            )
        lateinit var save: TextView
        fun updateSave() {
            val filled = rows.filter { it.caption.isNotBlank() }
            val yes = !busy && filled.isNotEmpty() && filled.all { it.caption.trim().length >= 2 }
            save.isEnabled = yes
            save.alpha = if (yes) 1f else .45f
        }
        for (p in rows) {
            val inputField =
                v.inputField(
                        if (p.spot == "from") "@example.com" else s.tr("Parola o frase"),
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                    )
                    .apply {
                        setText(p.caption)
                        isSingleLine = true
                        contentDescription = s.tr("Parola o frase")
                        filters = arrayOf(InputFilter.LengthFilter(100))
                        whenChanged {
                            p.caption = it
                            updateSave()
                        }
                    }
            val which =
                v.dropdown(names.getValue(p.spot), s.tr("Dove cercare")) { t ->
                    s.choose(
                        s.tr("Dove cercare"),
                        names.map { (k, n) ->
                            Screen.Entry(n, chosen = k == p.spot) {
                                p.spot = k
                                t.text = n
                                inputField.hint = if (k == "from") "@example.com" else s.tr("Parola o frase")
                            }
                        },
                    )
                }
            val f = v.row(inputField.apply { layoutParams = spot(0, bulk = 1f) })
            if (rows.size > 1)
                f.addView(
                    v.glyph(R.drawable.i_close, s.tr("Togli questa parola"), inner = 17) {
                        rows.remove(p)
                        redraw()
                    }
                )
            c.addView(
                v.stack(0, which.apply { layoutParams = spot(below = v.dp(6)) }, f).apply {
                    layoutParams = spot(below = v.dp(12))
                }
            )
        }
        if (rows.size > 1)
            c.addView(
                v.segments(listOf(s.tr("Ci sono tutte"), s.tr("Ne basta una")), if (all) 0 else 1) { all = it == 0 }
                    .apply { layoutParams = spot(below = v.dp(8)) }
            )
        c.addView(
            v.chosen(s.tr("Vale anche per le ultime 500 mail di ogni casella"), already) { already = it }
                .apply { textSize = 15f }
        )
        save = v.button(if (busy) s.tr("Un momento…") else s.tr("Salva la regola"), tall = 42) { save() }
        c.addView(
            v.row(
                    v.button(s.tr("Un’altra parola"), false, R.drawable.i_plus, bare = true, tall = 42) {
                            if (rows.size < 10) {
                                rows.add(Word())
                                redraw()
                            }
                        }
                        .apply {
                            layoutParams = spot(CORRECT)
                            setPadding(0, 0, v.dp(8), 0)
                        },
                    View(s).apply { layoutParams = spot(0, 1, 1f) },
                    save.apply { layoutParams = spot(CORRECT) },
                )
                .apply { layoutParams = spot(above = v.dp(8)) }
        )
        updateSave()
        c.addView(
            v.explain(
                    s.tr(
                        "Basta l’inizio della parola: “fattur” trova fattura e fatture. Maiuscole e accenti non contano. Se togli la stella a mano, la regola non la rimette."
                    )
                )
                .apply { layoutParams = spot(above = v.dp(10)) }
        )
        outcome?.let { (t, red) ->
            c.addView(
                v.caption(t, 14, hue = if (red) v.col.danger else v.col.text2).apply {
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                    layoutParams = spot(above = v.dp(8))
                }
            )
        }
    }

    private fun save() {
        val j =
            JSONObject()
                .put("all", all)
                .put("existing", already)
                .put(
                    "conditions",
                    JSONArray(
                        rows
                            .filter { it.caption.isNotBlank() }
                            .map { JSONObject().put("in", it.spot).put("words", it.caption.trim()) }
                    ),
                )
        perform({ Api.obj(s, "POST", "/api/star-rules", j, 95_000) }) { r ->
            ruleList = r!!.optJSONArray("rules").subjects()
            rows = arrayListOf(Word())
            val n = r.optInt("starred")
            val silent = r.optJSONArray("unreachable").strings()
            outcome =
                (if (n > 0) s.tr("Regola salvata. Mail contrassegnate adesso: {0}.", n)
                else s.tr("Regola salvata: vale per le mail che arrivano da ora.")) +
                    (if (silent.isEmpty()) ""
                    else " " + s.tr("Queste caselle non hanno risposto: {0}.", silent.joinToString(", "))) to false
            Actions.altered()
        }
    }

    companion object {
        /** A rule in one line: "Subject: “invoice” and Sender: “@example.com”". */
        fun describe(r: JSONObject, names: Map<String, String>, e: String, orElse: String) =
            r.optJSONArray("conditions").subjects().joinToString(if (r.optBoolean("all")) e else orElse) {
                "${names[it.optString("in")]}: “${it.optString("words")}”"
            }
    }
}
