package it.posta.app

import android.animation.*
import android.content.Intent
import android.graphics.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.*

/**
 * What the server allows (`managed_user` in its users.rs), and the sums of the bars: as in
 * web/src/settings/components/UserSettings.tsx.
 */
internal object UserRules {
    val WHAT = listOf("accounts", "sends", "cache")

    /** What `mine` may do to somebody whose role is `role`. */
    fun actions(mine: String, role: String, me: Boolean): List<String> =
        when {
            me || role == "owner" || (mine != "owner" && role != "user") -> emptyList()
            mine == "owner" -> listOf("limits", "manager", "owner", "reset", "delete")
            else -> listOf("limits", "reset", "delete")
        }

    /** The space is told in bytes and limited in MB. */
    fun used(what: String, n: Long): Double = if (what == "cache") Math.round(n / 104857.6) / 10.0 else n.toDouble()

    /** From 0 to 100; null: there's no limit. */
    fun percent(n: Double, limit: Long): Int? =
        if (limit <= 0) null else minOf(100, Math.round(n / limit * 100).toInt())

    /** How much of its time an invitation still has, from 0 to 1. */
    fun left(from: Long, to: Long, now: Long): Float =
        if (to <= from) 0f else ((to - now).toFloat() / (to - from)).coerceIn(0f, 1f)

    fun maximum(what: String) = if (what == "accounts") 50L else 100_000L

    /** Where one starts from when choosing a number: what there is now, otherwise what new servers have. */
    fun starting(what: String, vararg known: Long?): Long =
        known.firstOrNull { it != null && it > 0 }
            ?: when (what) {
                "accounts" -> 5L
                "sends" -> 200L
                else -> 50L
            }
}

/** The people on this server, for whoever manages it: who is there and how much they take, never their mail. */
internal class Users(private val s: SettingsScreen, place: LinearLayout, private val hue: Int) {
    private val v = s.v
    private val invites = v.stack(0)
    private val people = v.stack(0)
    private val forEveryone = v.stack(0)
    /** The first time the cards come up one after the other and the bars fill. */
    private var fresh = true
    private var stillAll = false
    /** The colours of the roles, readable as text too on every theme. */
    private val shade = Sections.mix(hue, v.col.caption, .62f)
    private val ownerTint = Sections.mix(OWNER, v.col.caption, .62f)
    private val numberFormat = java.text.NumberFormat.getInstance(When.locale(s)).apply { maximumFractionDigits = 1 }

    init {
        place.addView(
            v.explain(
                    s.tr(
                        "Ognuno ha le sue caselle, i suoi calendari e le sue impostazioni. Qui vedi chi c'è e quanto usa, mai la loro posta."
                    )
                )
                .apply { layoutParams = spot(side = v.dp(6), below = v.dp(12)) }
        )
        for (x in listOf(invites, people, forEveryone)) place.addView(x)
        people.addView(v.spin())
        s.perform(
            { Api.obj(s, "GET", "/api/users") },
            {
                people.removeAllViews()
                people.addView(v.tab(v.caption(Api.explain(s, it), 14.5, hue = v.col.danger)))
            },
        ) {
            putIn(it)
        }
    }

    private fun day(t: String?) = When.short(s, instant(t))

    /** One thing at a time, however quickly one taps. */
    private fun <T> submit(job: () -> T, done: (T) -> Unit) {
        if (stillAll) return
        stillAll = true
        s.hideKeyboard()
        s.perform(
            job,
            {
                stillAll = false
                s.showError(it)
            },
        ) {
            stillAll = false
            done(it)
        }
    }

    private fun putIn(j: JSONObject) {
        val all = j.optJSONArray("users").subjects()
        val mine = all.firstOrNull { it.optBoolean("me") }?.optString("role") ?: "manager"
        val defaultLimits = j.getJSONObject("limits")
        for (x in listOf(invites, people, forEveryone)) x.removeAllViews()
        invites.addView(inviteCard())
        waiting(j.optJSONArray("invites").subjects())
        people.addView(
            v.labelOf(if (all.size == 1) s.tr("1 persona") else s.tr("{0} persone", all.size)).apply {
                layoutParams = spot(above = v.dp(4), side = v.dp(6), below = v.dp(8))
            }
        )
        all.forEachIndexed { i, u -> people.addView(person(u, mine, defaultLimits).also { if (fresh) comeIn(it, i) }) }
        if (mine == "owner")
            forEveryone.addView(
                v.tab(
                    v.labelOf(s.tr("Limiti di chi non ne ha di suoi")),
                    measures(defaultLimits, null),
                    v.explain(
                            s.tr(
                                "Valgono per tutti tranne te. Abbassandoli non si toglie nulla: si fermano solo le aggiunte."
                            )
                        )
                        .apply { layoutParams = spot(above = v.dp(12)) },
                    v.button(s.tr("Cambia"), false, R.drawable.i_limits, tall = 42) {
                            limits(s.tr("Limiti di chi non ne ha di suoi"), defaultLimits, null, "/api/users/limits")
                        }
                        .apply { layoutParams = spot(CORRECT, above = v.dp(12)) },
                )
            )
        fresh = false
    }

    private fun comeIn(x: View, i: Int) {
        x.alpha = 0f
        x.translationY = v.dp(18).toFloat()
        x.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(minOf(i, 8) * 55L)
            .setDuration(Motion.ms(300))
            .setInterpolator(Motion.CURVE)
    }

    // ---- invitations ----------------------------------------------------------------------------------

    private fun inviteCard() =
        v.row(
                FrameLayout(s).apply {
                    background = v.rounded(hue, 15)
                    addView(
                        v.figure(R.drawable.i_user_add, Color.WHITE),
                        FrameLayout.LayoutParams(v.dp(22), v.dp(22), Gravity.CENTER),
                    )
                    layoutParams = spot(v.dp(44), v.dp(44))
                },
                v.stack(
                        0,
                        v.caption(s.tr("Invita qualcuno"), 16, true),
                        v.caption(
                            s.tr("Un collegamento che vale una volta sola, per 7 giorni."),
                            13,
                            hue = v.col.text2,
                        ),
                    )
                    .apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(13) } },
            )
            .apply {
                background =
                    v.tap(
                        v.rounded(
                            Sections.mix(hue, v.col.surface, if (v.col.dark) .22f else .09f),
                            24,
                            v.col.veiled(hue, .35f),
                        ),
                        24,
                    )
                v.dp(15).let { setPadding(it, it, it, it) }
                layoutParams = spot(below = v.dp(12))
                accessibilityDelegate = Ui.PUSH
                setOnClickListener { invite() }
            }

    private fun invite() {
        val f = Sheet(s, s.tr("Invita qualcuno"))
        val label = s.tr("Per chi è (solo per ricordartelo)")
        val note =
            v.inputField(label, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS).apply {
                contentDescription = label
                isSingleLine = true
                filters = arrayOf(InputFilter.LengthFilter(60))
            }
        f.body.addView(
            v.explain(s.tr("Un collegamento che vale una volta sola, per 7 giorni.")).apply {
                layoutParams = spot(below = v.dp(12))
            }
        )
        f.body.addView(note)
        f.push(
            v.button(s.tr("Annulla"), false) { f.shut() },
            v.button(s.tr("Crea l'invito")) {
                submit({
                    Api.obj(s, "POST", "/api/users/invites", JSONObject().put("note", note.text.toString().trim()))
                }) { r ->
                    link(f, r, null)
                    s.perform({ Api.obj(s, "GET", "/api/users") }) { putIn(it) }
                }
            },
        )
        f.openUp()
        note.requestFocus()
    }

    /** The link is told only once: closing asks nothing, but it says so. */
    private fun link(f: Sheet, r: JSONObject, whom: String?) {
        val u = r.getString("url")
        f.emptyOut()
        f.heading(if (whom == null) s.tr("Invita qualcuno") else s.tr("Nuovo accesso per {0}", whom))
        f.body.addView(
            v.caption(
                    if (whom == null) s.tr("Manda questo collegamento a chi vuoi invitare")
                    else s.tr("Manda questo collegamento a {0}", whom),
                    16,
                    true,
                )
                .apply { layoutParams = spot(below = v.dp(10)) }
        )
        f.body.addView(
            v.row(
                    v.caption(u, 14).apply {
                        typeface = Typeface.MONOSPACE
                        setTextIsSelectable(true)
                        layoutParams = spot(0, bulk = 1f)
                    },
                    v.button(s.tr("Copia"), false, tall = 40) { s.copyOut(u) }
                        .apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(10) } },
                )
                .apply {
                    background = v.rounded(v.col.veiled(hue, .1f), 18)
                    v.dp(13).let { setPadding(it, it, it, it) }
                }
        )
        f.body.addView(
            v.explain(
                    s.tr(
                        "Vale una volta sola, fino al {0}. Chi lo apre entra: mandalo solo alla persona giusta. Non lo rivedrai più.",
                        day(r.optString("expiresAt")),
                    )
                )
                .apply { layoutParams = spot(above = v.dp(12)) }
        )
        f.push(
            v.button(s.tr("Condividi"), false) {
                s.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u),
                        null,
                    )
                )
            },
            v.button(s.tr("Fatto")) { f.shut() },
        )
        f.inTop()
    }

    private fun waiting(l: List<JSONObject>) {
        if (l.isEmpty()) return
        invites.addView(
            v.listing(
                l.map { x ->
                    val part =
                        UserRules.left(
                            instant(x.str("createdAt")),
                            instant(x.str("expiresAt")),
                            System.currentTimeMillis(),
                        )
                    val label = x.optString("note").ifBlank { s.tr("Invito") }
                    v.row(
                        FrameLayout(s).apply {
                            addView(Ring(v, hue, part, fresh), FrameLayout.LayoutParams(FULL, FULL))
                            addView(
                                v.figure(R.drawable.i_unread, shade),
                                FrameLayout.LayoutParams(v.dp(15), v.dp(15), Gravity.CENTER),
                            )
                            layoutParams = spot(v.dp(36), v.dp(36))
                        },
                        v.stack(
                                0,
                                v.caption(label, 15, true, rows = 1),
                                v.caption(
                                    s.tr("in attesa, scade il {0}", day(x.str("expiresAt"))),
                                    13,
                                    hue = v.col.muted,
                                ),
                            )
                            .apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) } },
                        v.glyph(R.drawable.i_close, s.tr("Togli l'invito") + ", " + label) {
                            submit({ Api.obj(s, "DELETE", "/api/users/invites/" + Api.escape(x.getString("id"))) }) {
                                putIn(it)
                            }
                        },
                    )
                }
            )
        )
    }

    // ---- a person -------------------------------------------------------------------------------------

    private fun roleName(r: String) = if (r == "owner") s.tr("Proprietario") else s.tr("Gestore")

    private fun face(u: JSONObject, big: Int): View {
        val role = u.optString("role")
        return FrameLayout(s).apply {
            layoutParams = spot(v.dp(big + 4), v.dp(big + 4))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(
                Avatar(v, big).apply { showUser(u.optString("name")) },
                FrameLayout.LayoutParams(v.dp(big), v.dp(big)),
            )
            if (role != "user")
                addView(
                    FrameLayout(s).apply {
                        background =
                            v.rounded(if (role == "owner") OWNER else hue, 99).apply {
                                setStroke(v.dp(2), v.col.surface)
                            }
                        addView(
                            v.figure(if (role == "owner") R.drawable.i_crown else R.drawable.i_shield, Color.WHITE),
                            FrameLayout.LayoutParams(v.dp(12), v.dp(12), Gravity.CENTER),
                        )
                        if (fresh) {
                            scaleX = 0f
                            scaleY = 0f
                            animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .setStartDelay(260)
                                .setDuration(Motion.ms(340))
                                .setInterpolator(android.view.animation.OvershootInterpolator(2.4f))
                        }
                    },
                    FrameLayout.LayoutParams(v.dp(23), v.dp(23), Gravity.BOTTOM or Gravity.END),
                )
        }
    }

    private fun pill(t: String, shade: Int) =
        v.caption(t, 12, true, shade, 1).apply {
            background = v.rounded(v.col.veiled(shade, .14f), 99)
            setPadding(v.dp(8), v.dp(2), v.dp(8), v.dp(2))
            layoutParams = spot(CORRECT).apply { marginStart = v.dp(7) }
        }

    private fun who(u: JSONObject, big: Int): LinearLayout {
        val role = u.optString("role")
        val name = v.row(v.caption(u.optString("name"), 16, true, rows = 1))
        if (u.optBoolean("me")) name.addView(pill(s.tr("tu"), v.col.text2))
        if (role != "user") name.addView(pill(roleName(role), if (role == "owner") ownerTint else shade))
        val seen =
            (u.str("lastSeen")?.let { s.tr("visto {0}", day(it)) } ?: s.tr("nessun dispositivo collegato")) +
                if (u.optBoolean("twoFactor")) " · " + s.tr("due passaggi") else ""
        return v.row(
            face(u, big),
            v.stack(0, name, v.caption(seen, 13, hue = v.col.muted)).apply {
                layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) }
            },
        )
    }

    private fun person(u: JSONObject, mine: String, defaultLimits: JSONObject): View {
        val can = UserRules.actions(mine, u.optString("role"), u.optBoolean("me"))
        val head = who(u, 46)
        if (can.isNotEmpty()) head.addView(v.figure(R.drawable.i_right, v.col.muted, 18))
        lateinit var card: View
        card =
            v.tab(
                    head,
                    measures(u.getJSONObject("limits"), u).apply {
                        (layoutParams as LinearLayout.LayoutParams).topMargin = v.dp(14)
                    },
                )
                .apply {
                    if (can.isNotEmpty()) {
                        background = v.tap(v.rounded(v.col.surface, 24, v.col.edging), 24)
                        accessibilityDelegate = Ui.PUSH
                        setOnClickListener { actions(u, can, defaultLimits, card) }
                    }
                }
        return card
    }

    private fun nameOf(w: String) =
        when (w) {
            "accounts" -> s.tr("Caselle collegate")
            "sends" -> s.tr("Messaggi al giorno")
            else -> s.tr("Spazio (MB)")
        }

    private fun explain(w: String) =
        when (w) {
            "accounts" -> s.tr("Ogni casella tiene aperti dei collegamenti sul server.")
            "sends" -> s.tr("Quanti ne può spedire in un giorno, con tutte le sue caselle.")
            else ->
                s.tr(
                    "Le mail tenute pronte sul server, per aprirle subito. Oltre, le più vecchie si riprendono dalla casella."
                )
        }

    private fun glyphOf(w: String) =
        when (w) {
            "accounts" -> R.drawable.i_inbox
            "sends" -> R.drawable.i_send
            else -> R.drawable.i_disk
        }

    private fun amount(n: Long) = if (n == 0L) "∞" else numberFormat.format(n)

    /** The three measures side by side; `u` null: only the limits, with nobody using them. */
    private fun measures(limits: JSONObject, u: JSONObject?) =
        v.row().apply {
            layoutParams = spot()
            isBaselineAligned = false
            for (w in UserRules.WHAT) {
                val limit = limits.optLong(w)
                val n = u?.let { UserRules.used(w, it.optLong(w)) }
                val part = n?.let { UserRules.percent(it, limit) }
                val tint = if (part == null || part < 80) hue else if (part < 100) v.col.notification else v.col.danger
                val said =
                    SpannableStringBuilder(if (n == null) amount(limit) else numberFormat.format(n)).apply {
                        setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, length, 0)
                        if (n != null) {
                            val i = length
                            append(" / " + amount(limit))
                            setSpan(android.text.style.ForegroundColorSpan(v.col.muted), i, length, 0)
                        }
                    }
                addView(
                    v.stack(
                            0,
                            v.row(
                                v.figure(glyphOf(w), if (part != null && part >= 80) tint else v.col.muted, 15),
                                v.caption(said, 13.5, rows = 1).apply {
                                    layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(6) }
                                },
                            ),
                        )
                        .apply {
                            if (n != null)
                                addView(Gauge(v, tint, (part ?: 0) / 100f, fresh), spot(FULL, v.dp(5), above = v.dp(7)))
                            contentDescription = nameOf(w) + ": " + said
                            isFocusable = true
                        },
                    spot(0, bulk = 1f).apply { if (childCount > 0) marginStart = v.dp(14) },
                )
            }
        }

    private fun actions(u: JSONObject, can: List<String>, defaultLimits: JSONObject, card: View) {
        val f = Sheet(s, null)
        val name = u.optString("name")
        val manages = u.optString("role") == "manager"
        f.body.addView(who(u, 46).apply { setPadding(v.dp(12), v.dp(4), v.dp(12), v.dp(14)) })
        for (k in can) {
            val (glyph, label) =
                when (k) {
                    "limits" -> R.drawable.i_limits to s.tr("Limiti")
                    "manager" ->
                        if (manages) R.drawable.i_user_less to s.tr("Togli la gestione")
                        else R.drawable.i_shield to s.tr("Nomina gestore")
                    "owner" -> R.drawable.i_crown to s.tr("Cedi il server")
                    "reset" -> R.drawable.i_key to s.tr("Ha perso la password")
                    else -> R.drawable.i_delete to s.tr("Elimina utente")
                }
            val tint =
                when (k) {
                    "delete" -> v.col.danger
                    "owner" -> ownerTint
                    else -> shade
                }
            f.body.addView(
                v.row(
                        FrameLayout(s).apply {
                            background = v.rounded(v.col.veiled(tint, .13f), 13)
                            addView(v.figure(glyph, tint), FrameLayout.LayoutParams(v.dp(20), v.dp(20), Gravity.CENTER))
                            layoutParams = spot(v.dp(40), v.dp(40))
                        },
                        v.caption(label, 16, hue = if (k == "delete") v.col.danger else v.col.caption).apply {
                            layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(14) }
                        },
                    )
                    .apply {
                        background = v.tap(null, 18)
                        setPadding(v.dp(12), v.dp(7), v.dp(12), v.dp(7))
                        minimumHeight = v.dp(56)
                        accessibilityDelegate = Ui.PUSH
                        setOnClickListener {
                            f.shut()
                            if (k == "limits")
                                limits(
                                    name,
                                    u.getJSONObject("ownLimits"),
                                    defaultLimits,
                                    "/api/users/${Api.escape(u.getString("id"))}/limits",
                                )
                            else confirm(u, k, manages, card)
                        }
                    }
            )
        }
        f.openUp()
    }

    /** The question before doing something to somebody, with what will happen and one's own password. */
    private fun confirm(u: JSONObject, what: String, manages: Boolean, card: View) {
        val name = u.optString("name")
        val (heading, caption, push) =
            when (what) {
                "manager" ->
                    if (manages)
                        Triple(
                            s.tr("Togliere la gestione a {0}?", name),
                            s.tr(
                                "Resta un utente come gli altri. Gli inviti che ha creato e non ancora usati non valgono più."
                            ),
                            s.tr("Togli la gestione"),
                        )
                    else
                        Triple(
                            s.tr("{0} gestirà il server con te?", name),
                            s.tr(
                                "Potrà invitare persone, farle rientrare, eliminarle, cambiare i loro limiti e gli accessi di Google e Microsoft. Non potrà toccare te né gli altri gestori."
                            ),
                            s.tr("Nomina gestore"),
                        )
                "owner" ->
                    Triple(
                        s.tr("Cedere il server a {0}?", name),
                        s.tr(
                            "{0} diventa il proprietario e tu resti gestore. Per tornare indietro dovrà essere {1} a ridarti il server.",
                            name,
                            name,
                        ),
                        s.tr("Cedi il server"),
                    )
                "reset" ->
                    Triple(
                        s.tr("Nuovo accesso per {0}", name),
                        s.tr(
                            "Finché non usa il collegamento non cambia nulla. {0} riceverà un avviso sui dispositivi ancora collegati.",
                            name,
                        ),
                        s.tr("Crea il collegamento"),
                    )
                else ->
                    Triple(
                        s.tr("Eliminare {0}?", name),
                        s.tr(
                            "Spariscono da questo server le sue caselle collegate, i contatti, le regole e i messaggi non ancora spediti. La posta resta nelle sue caselle. Non si può annullare."
                        ),
                        s.tr("Elimina utente"),
                    )
            }
        val f = Sheet(s, heading)
        val label = s.tr("La tua password di Posta")
        val p =
            v.inputField(
                    label,
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    View.AUTOFILL_HINT_PASSWORD,
                )
                .apply { contentDescription = label }
        f.body.addView(
            v.caption(caption, 15, hue = v.col.text2).apply {
                setLineSpacing(0f, 1.12f)
                layoutParams = spot(below = v.dp(14))
            }
        )
        f.body.addView(p)
        val route = "/api/users/${Api.escape(u.getString("id"))}/" + if (what == "manager") "role" else what
        f.push(
            v.button(s.tr("Annulla"), false) { f.shut() },
            v.button(push, red = what == "delete") {
                val o = JSONObject().put("password", p.text.toString())
                if (what == "manager") o.put("manager", !manages)
                submit({ Api.obj(s, "POST", route, o) }) { r ->
                    when (what) {
                        "reset" -> link(f, r, name)
                        // It folds away first, then the list closes over it.
                        "delete" -> {
                            f.shut()
                            card
                                .animate()
                                .alpha(0f)
                                .scaleX(.9f)
                                .scaleY(.9f)
                                .setStartDelay(0)
                                .setDuration(Motion.ms(240))
                                .setInterpolator(Motion.CURVE)
                                .withEndAction { putIn(r) }
                        }
                        else -> {
                            f.shut()
                            putIn(r)
                            if (what == "owner") s.perform({ Api.obj(s, "GET", "/api/me") }, {}) { Mail.me = it }
                        }
                    }
                }
            },
        )
        f.openUp()
        p.requestFocus()
    }

    // ---- limits ---------------------------------------------------------------------------------------

    /**
     * Like everyone else, a number, or as much as they like. `defaultLimits` null: these are the limits of everyone
     * else.
     */
    private fun limits(heading: String, now: JSONObject, defaultLimits: JSONObject?, route: String) {
        val f = Sheet(s, heading)
        val chosen = UserRules.WHAT.associateWith { if (now.isNull(it)) null else now.optLong(it) }.toMutableMap()
        for (w in UserRules.WHAT) {
            val same = defaultLimits?.optLong(w)
            val big = v.caption("", 20, true, shade, 1)
            val field =
                v.inputField(nameOf(w), InputType.TYPE_CLASS_NUMBER).apply {
                    contentDescription = nameOf(w)
                    isSingleLine = true
                    filters = arrayOf(InputFilter.LengthFilter(6))
                    layoutParams = spot(above = v.dp(8))
                }
            fun say() {
                val n = chosen[w]
                big.text = amount(n ?: same ?: 0)
                field.visibility = if (n != null && n > 0) View.VISIBLE else View.GONE
            }
            val ways = listOfNotNull(if (same != null) "same" else null, "number", "free")
            val at = chosen[w].let { ways.indexOf(if (it == null) "same" else if (it == 0L) "free" else "number") }
            chosen[w]?.let { if (it > 0) field.setText(it.toString()) }
            field.whenChanged { t ->
                if (chosen[w].let { it != null && it > 0 }) {
                    t.toLongOrNull()?.let { chosen[w] = it.coerceIn(1, UserRules.maximum(w)) }
                    big.text = amount(chosen[w] ?: 0)
                }
            }
            say()
            f.body.addView(
                v.stack(
                        0,
                        v.row(
                            v.figure(glyphOf(w), shade, 18),
                            v.caption(nameOf(w), 15.5, true).apply {
                                layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(9) }
                            },
                            big,
                        ),
                        v.segments(
                                ways.map {
                                    when (it) {
                                        "same" -> s.tr("Come tutti")
                                        "number" -> s.tr("Al massimo")
                                        else -> s.tr("Senza limite")
                                    }
                                },
                                at,
                            ) { i ->
                                chosen[w] =
                                    when (ways[i]) {
                                        "same" -> null
                                        "free" -> 0L
                                        else ->
                                            UserRules.starting(
                                                w,
                                                field.text
                                                    .toString()
                                                    .toLongOrNull()
                                                    ?.coerceAtMost(UserRules.maximum(w)),
                                                same,
                                            )
                                    }
                                if (ways[i] == "number") field.setText(chosen[w].toString())
                                say()
                            }
                            .apply { layoutParams = spot(above = v.dp(9)) },
                        field,
                        v.explain(explain(w)),
                    )
                    .apply {
                        background = v.rounded(v.col.veiled(hue, .06f), 20)
                        v.dp(14).let { setPadding(it, it, it, it) }
                        layoutParams = spot(below = v.dp(10))
                    }
            )
        }
        f.push(
            v.button(s.tr("Annulla"), false) { f.shut() },
            v.button(s.tr("Salva i limiti")) {
                val o = JSONObject()
                for ((k, n) in chosen) o.put(k, n ?: JSONObject.NULL)
                submit({ Api.obj(s, "PUT", route, o) }) {
                    f.shut()
                    putIn(it)
                }
            },
        )
        f.openUp()
    }

    private companion object {
        val OWNER = 0xFFB45309.toInt()
    }
}
