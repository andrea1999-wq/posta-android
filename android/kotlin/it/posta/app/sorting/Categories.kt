package it.posta.app

import android.text.InputType
import android.view.*
import android.widget.*
import org.json.*

/**
 * A category the received mail is divided into, as in web/src/sorting/components/Topics.tsx. The server chooses, here
 * they are shown and changed.
 */
internal data class Topic(
    val id: String,
    val label: String,
    /** Not added by hand. */
    val series: Boolean,
    val total: Int,
    val new: Int,
    /** Kept, but out of the menu. */
    val hidden: Boolean = false,
) {
    var ruleList: List<JSONObject> = emptyList()

    constructor(
        j: JSONObject
    ) : this(
        j.getString("id"),
        j.optString("name"),
        j.optBoolean("builtin"),
        j.optInt("total"),
        j.optInt("unread"),
        j.optBoolean("hidden"),
    ) {
        ruleList = j.optJSONArray("rules").subjects()
    }

    val glyph
        get() = ICONS[id] ?: R.drawable.i_group

    companion object {
        val ICONS =
            mapOf(
                "work" to R.drawable.i_work,
                "orders" to R.drawable.i_parcel,
                "market" to R.drawable.i_shop,
                "bank" to R.drawable.i_bank,
                "bills" to R.drawable.i_receipt,
                "payslip" to R.drawable.i_euro,
                "security" to R.drawable.i_shield,
                "social" to R.drawable.i_people,
                "promo" to R.drawable.i_megaphone,
                "travel" to R.drawable.i_plane,
                "events" to R.drawable.i_calendar_now,
                "paperwork" to R.drawable.i_text,
                "tech" to R.drawable.i_computer,
                "games" to R.drawable.i_game,
            )

        /** In the menu: those with some mail, and those added by hand even when empty; never those hidden. */
        fun visible(l: List<Topic>) = l.filter { !it.hidden && (it.total > 0 || !it.series) }

        /** Everything the server has, even if empty; nothing if they are off. */
        fun parse(j: JSONObject) =
            if (j.optBoolean("on")) j.optJSONArray("topics").subjects().map(::Topic) else emptyList()

        /**
         * While the server reads everything again it may not know the numbers yet: the last ones stay, or the menu
         * would come and go.
         */
        fun renew(before: List<Topic>, after: List<Topic>, prepare: Boolean) =
            if (!prepare || after.any { it.total > 0 }) after
            else
                after.map { a ->
                    before
                        .find { it.id == a.id }
                        ?.let { p -> a.copy(total = p.total, new = p.new).also { it.ruleList = a.ruleList } } ?: a
                }

        /** Corrects a message: first where it goes, then whether the sender's others go there too. */
        fun choose(s: Screen, r: Row) {
            val m = r.members.lastOrNull() ?: r.head
            val who = m.from.firstOrNull()
            fun submit(id: String?, all: Boolean) =
                s.perform({
                    Api.obj(
                        s,
                        "POST",
                        "/api/topics/said",
                        JSONObject()
                            .put("messages", JSONArray(r.members.map { it.mailRef.json() }))
                            .put("topic", id ?: JSONObject.NULL)
                            .put("sender", all),
                        60_000,
                    )
                }) { j ->
                    Mail.topics = parse(j)
                    Actions.altered()
                    s.notice(
                        Mail.topics.find { it.id == id }?.let { s.tr("Spostata nella categoria “{0}”.", it.label) }
                            ?: s.tr("Tolta dalle categorie.")
                    )
                }
            fun then(id: String?) =
                if (who == null) submit(id, false)
                else
                    s.choose(
                        s.tr("Per quali mail?"),
                        listOf(
                            Screen.Entry(s.tr("Tutte quelle di {0}", who.view), R.drawable.i_user) {
                                submit(id, true)
                            },
                            Screen.Entry(s.tr("Solo questa"), R.drawable.i_read) { submit(id, false) },
                        ),
                    )
            s.choose(
                s.tr("Categoria"),
                Mail.topics.map { a -> Screen.Entry(a.label, a.glyph, a.id == m.topic) { then(a.id) } } +
                    Screen.Entry(s.tr("Nessuna categoria"), R.drawable.i_close, m.topic == null) { then(null) },
            )
        }
    }
}

/** In the settings: categories on or off, added, renamed, with their rules, deleted. */
internal class Categories(private val s: Screen, place: LinearLayout) {
    private val v = s.v
    private val c = v.tab().apply { visibility = View.GONE }
    private var j: JSONObject? = null
    private var busy = false
    private var mistake: String? = null
    /** The one being changed; empty: a new one. */
    private var opens: String? = null
    private var label = ""
    private var ruleList = ArrayList<JSONObject>()
    private var word = StarRules.Word()
    private val names =
        linkedMapOf(
            "any" to s.tr("Oggetto o testo"),
            "subject" to s.tr("Oggetto"),
            "text" to s.tr("Testo"),
            "from" to s.tr("Mittente"),
        )

    init {
        place.addView(c)
        // An older server has none, and one that doesn't keep the mail on disk can't: the card stays hidden.
        s.perform({ Api.obj(s, "GET", "/api/topics", timeout = 60_000) }, {}) { arrives(it) }
    }

    private fun arrives(x: JSONObject) {
        j = x
        Mail.topics = Topic.renew(Mail.topics, Topic.parse(x), x.optBoolean("preparing"))
        Mail.prepare = x.optBoolean("preparing")
        c.visibility = if (x.optBoolean("available")) View.VISIBLE else View.GONE
        redraw()
    }

    private fun perform(method: String, path: String, body: JSONObject? = null) {
        if (busy) return
        busy = true
        mistake = null
        s.hideKeyboard()
        redraw()
        s.perform(
            { Api.obj(s, method, "/api/topics$path", body, 95_000) },
            {
                busy = false
                mistake = Api.explain(s, it)
                redraw()
            },
        ) {
            busy = false
            opens = null
            arrives(it)
            Actions.altered()
        }
    }

    private fun openUp(a: Topic?) {
        opens = a?.id ?: ""
        label = a?.label ?: ""
        ruleList = ArrayList(a?.ruleList.orEmpty())
        word = StarRules.Word()
        redraw()
    }

    private fun redraw() {
        val x = j ?: return
        val lit = x.optBoolean("on")
        c.removeAllViews()
        c.addView(
            v.chosen(s.tr("Dividi le mail in categorie"), lit) {
                perform("PUT", "/settings", JSONObject().put("on", it))
            }
        )
        c.addView(
            v.explain(
                s.tr(
                    "Lavoro, acquisti, banca, bollette… Le mail restano dove sono: le categorie sono un altro modo di vederle, nel menu. Il server impara dalle tue mail e dalle tue correzioni, e niente esce da lì."
                )
            )
        )
        if (lit) {
            if (x.optBoolean("preparing"))
                c.addView(v.explain(s.tr("Sto leggendo le mail per dividerle: fra poco compaiono anche i numeri.")))
            val topics = Topic.parse(x)
            if (topics.isNotEmpty())
                c.addView(
                    v.listing(
                            topics.map { a ->
                                if (opens == a.id) form()
                                else
                                    v.row(
                                        v.figure(a.glyph, v.col.text2, 19),
                                        v.caption(a.label, 15.5, hue = if (a.hidden) v.col.muted else v.col.caption)
                                            .apply {
                                                layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) }
                                            },
                                        v.caption(
                                            if (a.total > 0) a.total.toString() else "",
                                            13.5,
                                            hue = v.col.muted,
                                        ),
                                        v.glyph(
                                            if (a.hidden) R.drawable.i_eye_off else R.drawable.i_eye,
                                            s.tr(if (a.hidden) "Mostra nel menu" else "Nascondi dal menu") +
                                                ": " +
                                                a.label,
                                            inner = 17,
                                        ) {
                                            perform(
                                                "PUT",
                                                "/" + Api.escape(a.id) + "/menu",
                                                JSONObject().put("on", a.hidden),
                                            )
                                        },
                                        v.glyph(R.drawable.i_write, s.tr("Modifica") + ": " + a.label, inner = 17) {
                                            openUp(a)
                                        },
                                        v.glyph(R.drawable.i_delete, s.tr("Elimina") + ": " + a.label, inner = 17) {
                                            s.ask(
                                                s.tr("Eliminare la categoria “{0}”?", a.label),
                                                s.tr("Le mail non si toccano: restano nelle loro cartelle."),
                                                s.tr("Elimina"),
                                                true,
                                            ) {
                                                perform("DELETE", "/" + Api.escape(a.id))
                                            }
                                        },
                                    )
                            }
                        )
                        .apply { layoutParams = spot(above = v.dp(10), below = v.dp(10)) }
                )
            if (opens == "") c.addView(form())
            else
                c.addView(
                    v.button(s.tr("Aggiungi una categoria"), false, R.drawable.i_plus, tall = 42) { openUp(null) }
                )
            if (x.optInt("removed") > 0)
                c.addView(
                    v.button(s.tr("Rimetti quelle di serie"), false, bare = true, tall = 42) {
                        perform("POST", "/defaults")
                    }
                )
            val proposals = x.optJSONArray("suggestions").subjects()
            if (proposals.isNotEmpty()) c.addView(v.explain(s.tr("Scrivono spesso e non sono in nessuna categoria:")))
            for (p in proposals) c.addView(
                v.button(
                    p.optString("name") + " · " + p.optString("words"),
                    false,
                    R.drawable.i_plus,
                    bare = true,
                    tall = 42,
                ) {
                    perform("POST", "", written(p.optString("name"), listOf(ruleOf("from", p.optString("words")))))
                }
            )
        }
        mistake?.let {
            c.addView(
                v.caption(it, 14, hue = v.col.danger).apply {
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                    layoutParams = spot(above = v.dp(8))
                }
            )
        }
    }

    /** Name and rules of a category, new or already there. */
    private fun form(): View {
        val m = v.stack(0)
        lateinit var save: TextView
        fun updateSave() {
            val p = word.caption.trim()
            val yes = !busy && label.isNotBlank() && p.length != 1
            save.isEnabled = yes
            save.alpha = if (yes) 1f else .45f
        }
        fun inputField(help: String, after: String, change: (String) -> Unit) =
            v.inputField(help, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply {
                setText(after)
                isSingleLine = true
                contentDescription = help
                addTextChangedListener(
                    object : android.text.TextWatcher {
                        override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}

                        override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}

                        override fun afterTextChanged(t: android.text.Editable) {
                            change(t.toString())
                            updateSave()
                        }
                    }
                )
            }
        m.addView(
            inputField(s.tr("Nome della categoria"), label) { label = it }
                .apply { filters = arrayOf(android.text.InputFilter.LengthFilter(40)) }
        )
        for (r in ruleList.toList()) m.addView(
            v.row(
                v.caption(StarRules.describe(r, names, s.tr(" e "), s.tr(" oppure ")), 15).apply {
                    layoutParams = spot(0, bulk = 1f)
                },
                v.glyph(R.drawable.i_close, s.tr("Togli questa regola"), inner = 17) {
                    ruleList.remove(r)
                    redraw()
                },
            )
        )
        m.addView(v.explain(s.tr("Regola precisa, se vuoi: le mail con queste parole vanno sempre qui.")))
        m.addView(
            v.dropdown(names.getValue(word.spot), s.tr("Dove cercare")) { t ->
                    s.choose(
                        s.tr("Dove cercare"),
                        names.map { (k, n) ->
                            Screen.Entry(n, chosen = k == word.spot) {
                                word.spot = k
                                t.text = n
                            }
                        },
                    )
                }
                .apply { layoutParams = spot(above = v.dp(8), below = v.dp(6)) }
        )
        m.addView(inputField(s.tr("Parola o frase"), word.caption) { word.caption = it })
        m.addView(
            v.button(s.tr("Un’altra regola"), false, R.drawable.i_plus, bare = true, tall = 42) {
                if (word.caption.trim().length >= 2) {
                    ruleList.add(ruleOf(word.spot, word.caption))
                    word = StarRules.Word()
                    redraw()
                }
            }
        )
        save =
            v.button(if (busy) s.tr("Un momento…") else s.tr("Salva"), tall = 42) {
                // What is still being typed counts too.
                val all =
                    ruleList +
                        if (word.caption.trim().length >= 2) listOf(ruleOf(word.spot, word.caption)) else emptyList()
                val id = opens.orEmpty()
                perform(
                    if (id.isEmpty()) "POST" else "PUT",
                    if (id.isEmpty()) "" else "/" + Api.escape(id),
                    written(label, all),
                )
            }
        m.addView(
            v.row(
                v.button(s.tr("Annulla"), false, bare = true, tall = 42) {
                        opens = null
                        s.hideKeyboard()
                        redraw()
                    }
                    .apply { layoutParams = spot(0, bulk = 1f) },
                save.apply { layoutParams = spot(0, bulk = 1f) },
            )
        )
        updateSave()
        return m
    }

    companion object {
        fun ruleOf(place: String, words: String): JSONObject =
            JSONObject()
                .put("all", true)
                .put("conditions", JSONArray().put(JSONObject().put("in", place).put("words", words.trim())))

        fun written(label: String, ruleList: List<JSONObject>): JSONObject =
            JSONObject().put("name", label.trim()).put("rules", JSONArray(ruleList))
    }
}
