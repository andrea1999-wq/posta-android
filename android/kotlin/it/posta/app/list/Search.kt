package it.posta.app

import android.annotation.SuppressLint
import android.transition.*
import android.view.*
import android.widget.*
import org.json.JSONObject

/**
 * The search page: the field on top, the filters, then the latest searches (the same on every device) and, while
 * typing, the contacts below them.
 */
@SuppressLint("ViewConstructor")
internal class Lookup(private val s: Screen, private val search: (String) -> Unit) {
    private val v = s.v
    private val language = Texts.language(s)
    private var contacts: List<Person> = emptyList()
    private var turn = 0
    var opened = false
        private set

    val inputField = v.search(s.tr("Cerca"), v.col.veil)
    private val filterList = v.row().apply { setPadding(v.dp(14), 0, v.dp(14), 0) }
    private val body = v.stack(0).apply { setPadding(v.dp(8), v.dp(4), v.dp(8), v.dp(20)) }
    private val rows = HashMap<String, View>()
    private val scrolls =
        ScrollView(s).apply {
            sideBar(v)
            addView(body)
        }
    val view: LinearLayout =
        v.stack(
                0,
                v.row(
                        v.glyph(R.drawable.i_back, s.tr("Indietro"), v.col.caption, measured = 46, inner = 22) {
                            shut()
                        },
                        inputField.apply { layoutParams = spot(0, bulk = 1f) },
                    )
                    .apply { setPadding(v.dp(6), v.dp(9), v.dp(14), v.dp(9)) },
                HorizontalScrollView(s).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(filterList)
                },
                scrolls.apply { layoutParams = spot(FULL, 0, 1f) },
            )
            .apply {
                setBackgroundColor(v.col.surface)
                isClickable = true
                visibility = View.GONE
            }
    private val ask = Runnable { suggest() }

    init {
        inputField.setOnEditorActionListener { _, _, _ ->
            go(inputField.text.toString())
            true
        }
        inputField.addTextChangedListener(
            object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}

                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}

                override fun afterTextChanged(e: android.text.Editable?) {
                    if (!opened) return
                    Screen.THREAD.removeCallbacks(ask)
                    if (caption().isBlank()) {
                        turn++
                        contacts = emptyList()
                    } else Screen.THREAD.postDelayed(ask, 140)
                    redraw()
                }
            }
        )
    }

    private fun caption() = inputField.text.toString()

    fun openUp(q: String) {
        opened = true
        contacts = emptyList()
        writeOut(q)
        redraw(false)
        view.animate().cancel()
        view.alpha = 0f
        view.visibility = View.VISIBLE
        view.animate().alpha(1f).setDuration(Motion.DROPDOWN).withEndAction(null)
        inputField.requestFocus()
        s.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(inputField, 0)
        // Other devices may have searched since. An older server doesn't keep them: those of this phone stay.
        s.perform({ org.json.JSONArray(Api.text(s, "GET", "/api/searches")).strings() }, {}) {
            Mail.lookups = it
            if (opened) redraw()
        }
    }

    fun shut() {
        if (!opened) return
        opened = false
        turn++
        s.hideKeyboard()
        inputField.clearFocus()
        view.animate().cancel()
        view.animate().alpha(0f).setDuration(Motion.ms(160)).withEndAction { view.visibility = View.GONE }
    }

    private fun go(q: String) {
        val t = q.trim()
        shut()
        if (t.isNotEmpty()) {
            Mail.lookups = MailFilter.addTo(Mail.lookups, t)
            s.perform(
                { org.json.JSONArray(Api.text(s, "POST", "/api/searches", JSONObject().put("q", t))).strings() },
                {},
            ) {
                Mail.lookups = it
            }
        }
        search(t)
    }

    /** Without one, all of them. */
    private fun takeAway(q: String?) {
        Mail.lookups = if (q == null) emptyList() else Mail.lookups - q
        redraw()
        s.perform({
            org.json
                .JSONArray(
                    Api.text(s, "POST", "/api/searches/remove", JSONObject().apply { if (q != null) put("q", q) })
                )
                .strings()
        }) {
            Mail.lookups = it
            if (opened) redraw()
        }
    }

    private fun writeOut(q: String) {
        inputField.setText(q)
        inputField.setSelection(inputField.text.length)
    }

    private fun suggest() {
        val (t, person) = MailFilter.typing(caption())
        val g = ++turn
        if (t.isEmpty() || !person && ':' in t) {
            contacts = emptyList()
            redraw()
            return
        }
        s.perform({ Api.listing(s, "/api/recipients?q=" + Api.escape(t)).map(::Person) }, {}) {
            if (g == turn && opened) {
                contacts = it.take(6)
                redraw()
            }
        }
    }

    private fun iconButton(label: String, lit: Boolean, perform: () -> Unit) =
        v.caption(label, 14, hue = if (lit) v.col.accent else v.col.text2, rows = 1).apply {
            gravity = Gravity.CENTER
            minHeight = v.dp(36)
            maxWidth = v.dp(240)
            setPadding(v.dp(14), 0, v.dp(14), 0)
            background = v.tap(v.rounded(if (lit) v.col.active else v.col.veil, 99), 99)
            isSelected = lit
            accessibilityDelegate = Ui.PUSH
            setOnClickListener { perform() }
            layoutParams = spot(CORRECT).apply { marginEnd = v.dp(7) }
        }

    /** Those one can choose from: none when looking at a single one, or with a server that doesn't know this filter. */
    private fun mailboxes() =
        Mail.mailboxes.takeIf { it.size > 1 && Mail.place.mailbox == null && Mail.knows("1.18", "0.40") }.orEmpty()

    private fun drawFilters() {
        filterList.removeAllViews()
        val q = caption()
        val own = mailboxes()
        for ((f, label) in
            (if (own.isEmpty()) emptyList() else listOf(MailFilter.MAILBOX to s.tr("Casella"))) +
                listOf(
                    MailFilter.FROM to s.tr("Da"),
                    MailFilter.A to s.tr("A"),
                    MailFilter.SUBJECT to s.tr("Oggetto"),
                    MailFilter.ATTACHMENTS to s.tr("Con allegati"),
                    MailFilter.NOT_READ to s.tr("Da leggere"),
                    MailFilter.STAR to s.tr("Contrassegnate"),
                    MailFilter.AFTER to s.tr("Dal"),
                    MailFilter.BEFORE to s.tr("Prima del"),
                )) {
            val x =
                f.amount(q).let { x ->
                    if (f == MailFilter.MAILBOX) own.find { it.email.equals(x, true) }?.label?.ifBlank { null } ?: x
                    else x
                }
            val withValue = f !in listOf(MailFilter.ATTACHMENTS, MailFilter.NOT_READ, MailFilter.STAR)
            filterList.addView(
                iconButton(if (x != null && withValue) "$label: $x" else label, x != null) {
                    if (x != null) writeOut(f.without(caption()))
                    else if (f == MailFilter.AFTER || f == MailFilter.BEFORE)
                        s.chooseDay(java.time.LocalDate.now()) {
                            writeOut(f.having(caption(), language, it.toString()))
                        }
                    else writeOut(f.having(caption(), language))
                }
            )
        }
    }

    /** The rows still there stay the same views, so they slide while the others fade in and out. */
    private fun redraw(gentle: Boolean = true) {
        drawFilters()
        val q = caption()
        val (t, person) = MailFilter.typing(q)
        val chosen = if (mailboxes().isEmpty()) null else MailFilter.choosing(q)
        val oldAll = if (person || chosen != null) emptyList() else MailFilter.recents(Mail.lookups, q, 5)
        val who = if (t.isEmpty() || chosen != null) emptyList() else contacts
        val l = ArrayList<Pair<String, () -> View>>()
        if (chosen != null) {
            l += "t:caselle" to { heading(s.tr("Caselle"), null) }
            for (c in
                mailboxes().filter {
                    MailFilter.contains(it.label, chosen) || MailFilter.contains(it.email, chosen)
                }) l +=
                "m:${c.id}" to
                    {
                        entry(
                            Logos.mono(c),
                            false,
                            c.label.ifBlank { c.email },
                            c.email.takeIf { c.label.isNotBlank() && c.label != c.email },
                            { writeOut(MailFilter.withMailbox(caption(), c.email)) },
                            null,
                            v.col.logo(c.hue),
                        )
                    }
        }
        if (oldAll.isNotEmpty()) {
            l +=
                "t:recenti:${q.isBlank()}" to
                    {
                        heading(
                            s.tr("Ricerche recenti"),
                            if (q.isBlank())
                                v.button(s.tr("Cancella tutto"), false, bare = true, tall = 36) { takeAway(null) }
                                    .apply { textSize = 13.5f }
                            else null,
                        )
                    }
            for (x in oldAll) l += "r:$x" to { entry(R.drawable.i_clock, false, x, null, { go(x) }, { takeAway(x) }) }
        }
        if (who.isNotEmpty()) {
            l += "t:contatti" to { heading(s.tr("Contatti"), null) }
            for (x in who) l +=
                "c:${x.address}" to
                    {
                        entry(
                            R.drawable.i_user,
                            true,
                            x.view,
                            x.address.takeIf { x.label.isNotBlank() },
                            { go(MailFilter.withPerson(caption(), x.address)) },
                            null,
                        )
                    }
        }
        if (l.isEmpty() && q.isBlank())
            l +=
                "vuoto" to
                    {
                        v.caption(
                                s.tr(
                                    "Le tue ricerche compariranno qui, su tutti i dispositivi. Puoi anche scrivere i filtri, per esempio {0}",
                                    "da:anna@example.com oggetto:ciao",
                                ),
                                14,
                                hue = v.col.muted,
                            )
                            .apply { setPadding(v.dp(14), v.dp(16), v.dp(14), v.dp(16)) }
                    }
        val added = l.map { (k, perform) -> k to (rows[k] ?: perform()) }
        if (added.map { it.second } == (0 until body.childCount).map(body::getChildAt)) return
        if (gentle)
            TransitionManager.beginDelayedTransition(
                body,
                TransitionSet().apply {
                    ordering = TransitionSet.ORDERING_TOGETHER
                    addTransition(Fade(Fade.OUT))
                    addTransition(ChangeBounds())
                    addTransition(Fade(Fade.IN))
                    duration = Motion.ms(200)
                    interpolator = Motion.CURVE
                },
            )
        body.removeAllViews()
        rows.clear()
        for ((k, x) in added) {
            rows[k] = x
            body.addView(x)
        }
    }

    private fun heading(t: String, deed: View?) =
        v.row(v.caption(t, 13, true, v.col.muted).apply { layoutParams = spot(0, bulk = 1f) }).apply {
            minimumHeight = v.dp(40)
            setPadding(v.dp(10), 0, 0, 0)
            if (deed != null) addView(deed)
            layoutParams = spot()
        }

    private fun entry(
        glyph: Int,
        contact: Boolean,
        t: String,
        below: String?,
        perform: () -> Unit,
        onForget: (() -> Unit)?,
        hue: Int = if (contact) v.col.accent else v.col.muted,
    ) =
        v.row(
                FrameLayout(s).apply {
                    background = v.rounded(if (contact) v.col.active else v.col.veil, 99)
                    addView(v.figure(glyph, hue, 18), FrameLayout.LayoutParams(v.dp(18), v.dp(18), Gravity.CENTER))
                    layoutParams = spot(v.dp(36), v.dp(36))
                },
                v.stack(0, v.caption(t, 16, rows = 1)).apply {
                    if (below != null) addView(v.caption(below, 13, hue = v.col.muted, rows = 1))
                    layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(13) }
                },
            )
            .apply {
                minimumHeight = v.dp(54)
                setPadding(v.dp(8), v.dp(5), v.dp(4), v.dp(5))
                background = v.tap(null, 14)
                accessibilityDelegate = Ui.PUSH
                setOnClickListener { perform() }
                layoutParams = spot()
                if (onForget != null)
                    addView(
                        v.glyph(R.drawable.i_close, s.tr("Togli dalle ricerche recenti"), v.col.muted, inner = 16) {
                            onForget()
                        }
                    )
            }
}
