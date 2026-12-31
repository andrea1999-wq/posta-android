package it.posta.app

import android.content.*
import android.os.*
import android.view.*
import android.widget.*
import org.json.*

/**
 * An open conversation: the messages one below the other, the older ones closed. Laid out like
 * web/src/reading/components/Reader.tsx on a phone. On a phone it fills a screen of its own (`Reading.kt`), on a tablet
 * it is next to the list (`MainPanes.kt`): there `beside` is true.
 */
internal class Conversation(
    internal val s: Screen,
    val mailRef: MailRef,
    private val beside: Boolean,
    /** It is over: archived, deleted, or gone back. */
    private val end: () -> Unit,
) {
    internal val v = s.v
    internal var mailRow: Row? = null
    /** Another one took its place: what still arrives is no longer for anyone. */
    internal var over = false
    val view: View
    /** The row it was opened from, as it is now. */
    val row
        get() = mailRow

    internal lateinit var body: LinearLayout
    private lateinit var subjectLine: TextView
    private lateinit var sumUp: View
    private lateinit var footer: LinearLayout
    internal lateinit var replyAllButton: View
    private lateinit var scrolls: ScrollView
    private val open = HashSet<MailRef>()
    /** Each message's pixel icon: it shows only if there are any. */
    internal val eyes = HashMap<MailRef, ImageButton>()

    /** The virus and fraud check of each message: its shield, where the outcome goes, and the outcome. */
    internal class Checker(val shield: ImageButton, val place: LinearLayout) {
        var outcome: JSONObject? = null
        var inRunning = false
        var shown = false
    }

    internal val checks = HashMap<MailRef, Checker>()
    /** The two icons next to the shield: white or dark background, and the version of the message. */
    internal val looks = HashMap<MailRef, Pair<ImageButton, ImageButton>>()

    init {
        mailRow = Mail.opened?.takeIf { r -> r.thread.any { it.mailRef == mailRef } }
        // Above the messages, and it scrolls away with them: touched it shows whole, kept pressed it is copied.
        subjectLine =
            v.caption("", 17.5, true, rows = 2).apply {
                setPadding(v.dp(17), v.dp(if (beside) 18 else BACK + 14), v.dp(17), v.dp(10))
                setOnClickListener { maxLines = if (maxLines == 2) 12 else 2 }
                setOnLongClickListener {
                    mailRow?.let { s.copyOut(it.head.subjectLine) }
                    true
                }
            }
        // Floating: it stays above the mail while the subject and the messages scroll below it.
        val goBack =
            v.glyph(R.drawable.i_back, tr("Indietro"), v.col.caption, v.col.surface, BACK) { end() }
                .apply {
                    background = v.tap(v.rounded(v.col.surface, 99, v.col.edging), 99)
                    elevation = v.dp(4).toFloat()
                }
        // Under the subject, and only of a long one.
        sumUp =
            v.button(tr("Riassumi la conversazione"), false, R.drawable.i_assistant, tall = 38) {
                    mailRow?.let { r -> Summary(s, r.thread.map { it.mailRef }) }
                }
                .apply {
                    visibility = View.GONE
                    layoutParams = spot(CORRECT, side = v.dp(17), below = v.dp(8))
                }
        body = v.stack(0)
        scrolls =
            ScrollView(s).apply {
                sideBar(v)
                clipToPadding = false
                setBackgroundColor(v.col.surface)
                addView(v.stack(0, subjectLine, sumUp, body))
            }
        footer =
            v.row().apply {
                visibility = View.GONE
                clipChildren = false
                clipToPadding = false
            }
        // Small, at the bottom right; keeping one pressed says its name.
        for ((n, i, m) in
            listOf(
                Triple(tr("Rispondi a tutti"), R.drawable.i_reply_all, "replyAll"),
                Triple(tr("Rispondi"), R.drawable.i_reply, "reply"),
            )) {
            val first = m == "reply"
            val iconButton =
                v.glyph(
                        i,
                        n,
                        if (first) android.graphics.Color.WHITE else v.col.caption,
                        if (first) v.col.full else v.col.surface,
                        58,
                        25,
                    ) {
                        reply(m)
                    }
                    .apply {
                        elevation = v.dp(4).toFloat()
                        (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(10)
                    }
            // "Reply all" shows up once the message is read, if there is more than one address.
            if (!first) {
                replyAllButton = iconButton
                iconButton.visibility = View.GONE
            }
            footer.addView(iconButton)
        }
        view =
            FrameLayout(s).apply {
                clipChildren = false
                addView(scrolls, FrameLayout.LayoutParams(FULL, FULL))
                addView(footer, FrameLayout.LayoutParams(CORRECT, CORRECT, Gravity.BOTTOM or Gravity.END))
                if (!beside)
                    addView(
                        goBack,
                        FrameLayout.LayoutParams(v.dp(BACK), v.dp(BACK), Gravity.TOP or Gravity.START).apply {
                            topMargin = v.dp(8)
                            marginStart = v.dp(10)
                        },
                    )
            }
        below(0)
        val r = mailRow
        if (r != null) {
            // Open by default: the last one and those not read yet.
            open += r.thread.last().mailRef
            r.thread.filter { !it.read }.mapTo(open) { it.mailRef }
            redraw()
            markRead()
        } else {
            open += mailRef
            upload(mailRef, null, null)
        }
    }

    /** How much room to leave at the bottom, for the bars of the system. */
    fun below(g: Int) {
        footer.setPadding(v.dp(12), v.dp(8), v.dp(14), g + v.dp(12))
        scrolls.setPadding(0, 0, 0, g + v.dp(82))
    }

    /** Whether s row of the list is the one open here. */
    fun holds(r: Row) = r.head.mailRef == mailRef || mailRow?.let { o -> o.head.mailRef == r.head.mailRef } == true

    /** Its pages go with their memory. */
    fun shut() {
        over = true
        fun dispose(x: View) {
            if (x is Page) x.destroy() else if (x is ViewGroup) for (i in 0 until x.childCount) dispose(x.getChildAt(i))
        }
        (view.parent as? ViewGroup)?.removeView(view)
        dispose(view)
    }

    internal fun finish() {
        if (!over) end()
    }

    internal fun tr(keyName: String, vararg values: Any?) = s.tr(keyName, *values)

    internal fun <T> perform(job: () -> T, mistake: (Exception) -> Unit = s::showError, done: (T) -> Unit) =
        s.perform(job, mistake, done)

    internal fun notice(t: String) = s.notice(t)

    internal fun choose(
        heading: String?,
        choices: List<Screen.Entry>,
        explain: String? = null,
        top: ((() -> Unit) -> View)? = null,
    ) = s.choose(heading, choices, explain, top)

    internal fun markRead() {
        val r = mailRow ?: return
        if (!r.isRead && Mail.prefs.optBoolean("markReadOnOpen", true)) {
            Actions.read(s, r, true)
            renew()
        }
    }

    /** The actions change the messages in memory: the open conversation follows them. */
    fun renew() {
        val r = mailRow ?: return
        val byRef = (Mail.messages + Mail.rest).associateBy { it.mailRef }
        fun latest(m: Message) = byRef[m.mailRef] ?: m
        mailRow = Row(latest(r.head), r.thread.map(::latest), r.members.map(::latest))
    }

    /**
     * What can be done with the conversation, in "More" next to each open message: as
     * web/src/reading/components/MessageMenu.tsx.
     */
    internal fun commands(): List<Screen.Entry> {
        val r = mailRow ?: return emptyList()
        val usage = Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder)
        val trash = Mail.usage(mailRef.mailbox, mailRef.folder) == "trash"
        return listOfNotNull(
            Screen.Entry(tr("Inoltra"), R.drawable.i_forward) { reply("forward") },
            if (r.isRead)
                Screen.Entry(tr("Segna da leggere"), R.drawable.i_unread) {
                    Actions.read(s, r, false)
                    finish()
                }
            else
                Screen.Entry(tr("Segna letto"), R.drawable.i_read) {
                    Actions.read(s, r, true)
                    renew()
                },
            if (r.star)
                Screen.Entry(tr("Togli il contrassegno"), R.drawable.i_star_full, shade = v.col.star) {
                    Actions.star(s, r, false)
                    renew()
                }
            else
                Screen.Entry(tr("Contrassegna"), R.drawable.i_star) {
                    Actions.star(s, r, true)
                    renew()
                },
            if (Reminders.alerts == null) null
            else Screen.Entry(tr("Crea un evento"), R.drawable.i_calendar_add) { Invites.eventFrom(s, r.head.mailRef) },
            Screen.Entry(tr("Archivia"), R.drawable.i_archive) {
                Actions.archive(s, r)
                finish()
            },
            Screen.Entry(tr("Posticipa"), R.drawable.i_alarm) {
                Actions.moment(s, tr("Posticipa")) {
                    Actions.snooze(s, listOf(r), it)
                    finish()
                }
            },
            Screen.Entry(tr("Sposta in…"), R.drawable.i_move) { Actions.chooseFolder(s, listOf(r)) { finish() } },
            if (usage in MY || Mail.topics.isEmpty()) null
            else Screen.Entry(tr("Categoria"), R.drawable.i_categories) { Topic.choose(s, r) },
            sender(r)?.let { m ->
                Screen.Entry(tr("Gruppo del mittente"), R.drawable.i_group) { Actions.chooseGroup(s, m, r.cluster) }
            },
            if (usage in MY) null
            else
                Screen.Entry(
                    if (usage == "junk") tr("Non è spam") else tr("È spam"),
                    if (usage == "junk") R.drawable.i_shield else R.drawable.i_spam,
                ) {
                    if (Actions.spam(s, listOf(r), usage != "junk")) finish()
                    else notice(tr("Questa casella non ha una cartella Spam."))
                },
            Screen.Entry(tr("Elimina"), R.drawable.i_delete, red = true) {
                Actions.discard(s, r)
                if (!trash) finish()
            },
        )
    }

    private fun sender(r: Row) = r.thread.last().from.firstOrNull()?.takeIf { !Mail.own(it.address) }

    internal fun redraw() {
        val r = mailRow ?: return
        val t = r.head.subjectLine.ifBlank { tr("(senza oggetto)") }
        subjectLine.text =
            if (r.thread.size == 1) t
            else
                android.text.SpannableStringBuilder("$t  ${r.thread.size}").apply {
                    val from = t.length + 2
                    setSpan(android.text.style.RelativeSizeSpan(.58f), from, length, 0)
                    setSpan(android.text.style.ForegroundColorSpan(v.col.muted), from, length, 0)
                }
        sumUp.visibility = if (Summary.offered(r.thread.size)) View.VISIBLE else View.GONE
        body.removeAllViews()
        checks.clear()
        looks.clear()
        r.thread.forEachIndexed { i, m ->
            if (i > 0) body.addView(v.line())
            body.addView(tab(m), spot())
        }
        footer.visibility = View.VISIBLE
    }

    private fun tab(m: Message): View {
        val r = mailRow!!
        val only = r.thread.size == 1
        val who = m.from.firstOrNull()
        val label = who?.view ?: tr("(mittente sconosciuto)")
        val inner =
            v.stack(0).apply {
                clipToPadding = false
                setPadding(v.dp(17), 0, v.dp(17), v.dp(16))
            }
        val outcome = v.stack(0)
        val details =
            v.caption("", 14, hue = v.col.text2).apply {
                setTextIsSelectable(true)
                setLineSpacing(0f, 1.25f)
                visibility = View.GONE
                background = v.rounded(v.col.veil, 16)
                setPadding(v.dp(15), v.dp(11), v.dp(15), v.dp(12))
                layoutParams = spot(side = v.dp(17), below = v.dp(12))
            }
        val short = v.caption(m.preview, 14, hue = v.col.muted, rows = 1)
        val below =
            v.caption(
                    tr(
                        "a {0}",
                        m.a
                            .joinToString(", ") { if (Mail.own(it.address)) tr("io") else it.view }
                            .ifEmpty { tr("(nascosti)") },
                    ),
                    13.5,
                    hue = v.col.muted,
                    rows = 1,
                )
                .apply {
                    layoutParams = LinearLayout.LayoutParams(-2, -2)
                    compoundDrawablePadding = v.dp(4)
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
        /** The arrow says that behind the names there are the addresses. */
        fun arrow(up: Boolean) =
            below.setCompoundDrawablesRelative(
                null,
                null,
                (if (up)
                        android.graphics.drawable.RotateDrawable().apply {
                            drawable = s.getDrawable(R.drawable.i_down)!!.mutate()
                            fromDegrees = 180f
                            toDegrees = 180f
                            level = 1
                        }
                    else s.getDrawable(R.drawable.i_down)!!.mutate())
                    .apply {
                        setTint(v.col.muted)
                        setBounds(0, 0, v.dp(15), v.dp(15))
                    },
                null,
            )
        arrow(false)
        /** With several mailboxes, the one it is in; under the names, where it has the whole width. */
        val inside =
            Mail.mailboxes
                .takeIf { it.size > 1 }
                ?.find { it.id == m.mailRef.mailbox }
                ?.let { c ->
                    v.caption(dotted(c), 13, hue = v.col.muted, rows = 1).apply {
                        setPadding(v.dp(73), 0, v.dp(17), v.dp(12))
                        layoutParams = spot(above = -v.dp(8))
                    }
                }
        val lightMode = v.caption(label, 16.5, true, rows = 1)
        val shield =
            v.glyph(
                R.drawable.i_shield_empty,
                tr("Controlla se ci sono virus o truffe"),
                v.col.text2,
                v.col.veil,
                40,
                19,
            ) {
                checks[m.mailRef]?.let { if (it.shown) hideAway(it) else inspect(m.mailRef, true) }
            }
        checks[m.mailRef] = Checker(shield, outcome)
        val eye =
            v.glyph(R.drawable.i_pixel, tr("Pixel di tracciamento"), v.col.text2, v.col.veil, 40, 19) {}
                .apply {
                    visibility = View.GONE
                    (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6)
                }
        eyes[m.mailRef] = eye
        fun silent(i: Int) =
            v.glyph(i, "", v.col.text2, v.col.veil, 40, 19) {}
                .apply {
                    visibility = View.GONE
                    (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6)
                }
        val backdrop = silent(R.drawable.i_sun)
        val foldIcon =
            silent(R.drawable.i_dots).apply {
                contentDescription = tr("Altro")
                tooltipText = tr("Altro")
                tag = true
                setOnClickListener { choose(null, commands()) }
            }
        looks[m.mailRef] = backdrop to foldIcon
        val data = v.caption(When.list(s, m.data), 13, hue = v.col.muted).apply { setPadding(v.dp(8), 0, v.dp(9), 0) }
        val target =
            v.stack(0, lightMode, short, below).apply {
                layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) }
            }
        val head =
            v.row(Avatar(v).apply { putIn(who) }, target, data, shield, backdrop, eye, foldIcon).apply {
                setPadding(v.dp(17), v.dp(15), v.dp(13), v.dp(13))
            }
        fun openUp(yes: Boolean) {
            short.visibility = if (yes) View.GONE else View.VISIBLE
            val q = if (yes) View.VISIBLE else View.GONE
            inner.visibility = q
            below.visibility = q
            shield.visibility = q
            outcome.visibility = q
            inside?.visibility = q
            if (!yes) {
                details.visibility = View.GONE
                arrow(false)
            } else if (details.visibility == View.VISIBLE) inside?.visibility = View.GONE
            eye.visibility =
                if (yes && Mail.fetched[m.mailRef]?.optJSONObject("trackers") != null) View.VISIBLE else View.GONE
            for (x in listOf(backdrop, foldIcon)) x.visibility = if (yes && x.tag == true) View.VISIBLE else View.GONE
            if (yes) open += m.mailRef else open -= m.mailRef
            if (yes && inner.childCount == 0) upload(m.mailRef, inner, null)
        }
        // The name opens the addresses; the rest of the header closes the message again, if there are others.
        val showWho = {
            val d = Mail.fetched[m.mailRef]
            details.text = whoAll(m, d)
            val yes = details.visibility != View.VISIBLE
            details.visibility = if (yes) View.VISIBLE else View.GONE
            inside?.visibility = if (yes) View.GONE else View.VISIBLE
            arrow(yes)
        }
        head.background = v.tap(null, 0)
        head.accessibilityDelegate = Ui.PUSH
        head.setOnClickListener { if (only) showWho() else openUp(inner.visibility != View.VISIBLE) }
        target.setOnClickListener { if (inner.visibility == View.VISIBLE) showWho() else openUp(true) }
        inside?.setOnClickListener { showWho() }
        val everything =
            v.stack(
                    0,
                    head,
                    *listOfNotNull(inside).toTypedArray(),
                    details,
                    outcome.apply { setPadding(v.dp(17), 0, v.dp(17), 0) },
                    inner,
                )
                .apply { setBackgroundColor(v.col.surface) }
        openUp(m.mailRef in open)
        return everything
    }

    private fun whoAll(m: Message, d: JSONObject?): CharSequence {
        val mailbox = Mail.mailboxes.takeIf { it.size > 1 }?.find { it.id == m.mailRef.mailbox }
        val people =
            Addresses.rows(
                m.from,
                d?.people("to")?.ifEmpty { null } ?: m.a,
                d?.people("cc").orEmpty(),
                d?.people("bcc").orEmpty(),
                ::tr,
            )
        return Addresses.drawn(
            v,
            people +
                listOfNotNull(
                    tr("Data") to listOf(When.full(s, m.data)),
                    mailbox?.let { tr("Casella") to listOf(it.email.ifBlank { it.label }) },
                ),
            66,
        )
    }

    /** The address of the mailbox, with its colour in front. */
    private fun dotted(c: Mailbox) =
        android.text.SpannableStringBuilder("●  ${c.email.ifBlank { c.label }}").apply {
            setSpan(android.text.style.ForegroundColorSpan(c.hue), 0, 1, 0)
        }

    /** The reply goes to the last message of the conversation. */
    private fun reply(way: String) {
        val m = mailRow?.thread?.last() ?: return
        s.startActivity(Intent(s, Compose::class.java).putExtra("modo", way).putExtra("a", m.mailRef.json().toString()))
    }

    internal companion object {
        private const val BACK = 44
        /** Folders with what we wrote. */
        val MY = listOf("sent", "drafts")
    }
}
