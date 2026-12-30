package it.posta.app

import android.content.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.*
import android.widget.*
import org.json.*

/**
 * Una conversazione aperta: i messaggi uno sotto l'altro, i più vecchi chiusi. Disposta come web/src/reading/components/Reader.tsx sul telefono.
 * On a phone it fills a screen of its own (`Reading.kt`), on a tablet it is next to the list (`MainPanes.kt`): there `beside` is true.
 */
internal class Conversation(private val s: Screen, val mailRef: MailRef, private val beside: Boolean, /** It is over: archived, deleted, or gone back. */ private val end: () -> Unit) {
    private val v = s.v
    private var mailRow: Row? = null
    /** Another one took its place: what still arrives is no longer for anyone. */
    private var over = false
    val viewOf: View
    /** The row it was opened from, as it is now. */
    val row get() = mailRow
    private lateinit var bodyOf: LinearLayout; private lateinit var subjectLine: TextView; private lateinit var sumUp: View; private lateinit var footer: LinearLayout; private lateinit var everyone: View; private lateinit var scrolls: ScrollView
    private val openOnes = HashSet<MailRef>()
    /** L'icona dei pixel di ogni messaggio: si vede solo se ce ne sono. */
    private val eyes = HashMap<MailRef, ImageButton>()
    /** The virus and fraud check of each message: its shield, where the outcome goes, and the outcome. */
    private class Checker(val shield: ImageButton, val place: LinearLayout) { var outcome: JSONObject? = null; var inRunning = false; var shown = false }
    private val checks = HashMap<MailRef, Checker>()
    /** The two icons next to the shield: white or dark background, and the version of the message. */
    private val looks = HashMap<MailRef, Pair<ImageButton, ImageButton>>()
    init {
        mailRow = Mail.opened?.takeIf { r -> r.thread.any { it.mailRef == mailRef } }
        // Above the messages, and it scrolls away with them: touched it shows whole, kept pressed it is copied.
        subjectLine = v.caption("", 17.5, true, rows = 2).apply {
            setPadding(v.dp(17), v.dp(if (beside) 18 else BACK + 14), v.dp(17), v.dp(10))
            setOnClickListener { maxLines = if (maxLines == 2) 12 else 2 }
            setOnLongClickListener { mailRow?.let { s.copyOut(it.head.subjectLine) }; true }
        }
        // Floating: it stays above the mail while the subject and the messages scroll below it.
        val goBack = v.glyph(R.drawable.i_back, tr("Indietro"), v.col.caption, v.col.surface, BACK) { end() }.apply { background = v.tap(v.rounded(v.col.surface, 99, v.col.edging), 99); elevation = v.dp(4).toFloat() }
        // Under the subject, and only of a long one.
        sumUp = v.button(tr("Riassumi la conversazione"), false, R.drawable.i_assistant, tall = 38) { mailRow?.let { r -> Summary(s, r.thread.map { it.mailRef }) } }.apply { visibility = View.GONE; layoutParams = spot(CORRECT, side = v.dp(17), below = v.dp(8)) }
        bodyOf = v.stack(0)
        scrolls = ScrollView(s).apply { sideBar(v); clipToPadding = false; setBackgroundColor(v.col.surface); addView(v.stack(0, subjectLine, sumUp, bodyOf)) }
        footer = v.row().apply { visibility = View.GONE; clipChildren = false; clipToPadding = false }
        // Small, at the bottom right; keeping one pressed says its name.
        for ((n, i, m) in listOf(Triple(tr("Rispondi a tutti"), R.drawable.i_reply_all, "replyAll"), Triple(tr("Rispondi"), R.drawable.i_reply, "reply"))) {
            val firstOne = m == "reply"
            val iconButton = v.glyph(i, n, if (firstOne) android.graphics.Color.WHITE else v.col.caption, if (firstOne) v.col.full else v.col.surface, 58, 25) { reply(m) }.apply { elevation = v.dp(4).toFloat(); (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(10) }
            // "Reply all" shows up once the message is read, if there is more than one address.
            if (!firstOne) { everyone = iconButton; iconButton.visibility = View.GONE }
            footer.addView(iconButton)
        }
        viewOf = FrameLayout(s).apply { clipChildren = false; addView(scrolls, FrameLayout.LayoutParams(FULL, FULL)); addView(footer, FrameLayout.LayoutParams(CORRECT, CORRECT, Gravity.BOTTOM or Gravity.END)); if (!beside) addView(goBack, FrameLayout.LayoutParams(v.dp(BACK), v.dp(BACK), Gravity.TOP or Gravity.START).apply { topMargin = v.dp(8); marginStart = v.dp(10) }) }
        below(0)
        val r = mailRow
        if (r != null) {
            // Aperti di serie: l'ultimo e quelli non ancora letti.
            openOnes += r.thread.last().mailRef; r.thread.filter { !it.read }.mapTo(openOnes) { it.mailRef }
            redraw(); markRead()
        } else { openOnes += mailRef; upload(mailRef, null, null) }
    }
    /** How much room to leave at the bottom, for the bars of the system. */
    fun below(g: Int) { footer.setPadding(v.dp(12), v.dp(8), v.dp(14), g + v.dp(12)); scrolls.setPadding(0, 0, 0, g + v.dp(82)) }
    /** Whether s row of the list is the one open here. */
    fun holds(r: Row) = r.head.mailRef == mailRef || mailRow?.let { o -> o.head.mailRef == r.head.mailRef } == true
    /** Its pages go with their memory. */
    fun shut() { over = true; fun via(x: View) { if (x is Page) x.destroy() else if (x is ViewGroup) for (i in 0 until x.childCount) via(x.getChildAt(i)) }; (viewOf.parent as? ViewGroup)?.removeView(viewOf); via(viewOf) }
    private fun finish() { if (!over) end() }
    private fun tr(keyName: String, vararg valuesOf: Any?) = s.tr(keyName, *valuesOf)
    private fun <T> perform(job: () -> T, mistake: (Exception) -> Unit = s::slip, done: (T) -> Unit) = s.perform(job, mistake, done)
    private fun notice(t: String) = s.notice(t)
    private fun choose(heading: String?, choices: List<Screen.Entry>, explain: String? = null, topOf: ((() -> Unit) -> View)? = null) = s.choose(heading, choices, explain, topOf)
    private fun markRead() { val r = mailRow ?: return; if (!r.isRead && Mail.prefs.optBoolean("markReadOnOpen", true)) { Actions.read(s, r, true); renew() } }
    /** Le azioni cambiano i messaggi in memoria: la conversazione aperta li segue. */
    fun renew() {
        val r = mailRow ?: return; val rightNow = (Mail.messages + Mail.rest).associateBy { it.mailRef }
        fun newer(m: Message) = rightNow[m.mailRef] ?: m
        mailRow = Row(newer(r.head), r.thread.map(::newer), r.members.map(::newer))
    }
    /** What can be done with the conversation, in "More" next to each open message: as web/src/reading/components/MessageMenu.tsx. */
    private fun commands(): List<Screen.Entry> {
        val r = mailRow ?: return emptyList(); val usage = Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder); val trash = Mail.usage(mailRef.mailbox, mailRef.folder) == "trash"
        return listOfNotNull(
            Screen.Entry(tr("Inoltra"), R.drawable.i_forward) { reply("forward") },
            if (r.isRead) Screen.Entry(tr("Segna da leggere"), R.drawable.i_unread) { Actions.read(s, r, false); finish() } else Screen.Entry(tr("Segna letto"), R.drawable.i_read) { Actions.read(s, r, true); renew() },
            if (r.star) Screen.Entry(tr("Togli il contrassegno"), R.drawable.i_star_full, shade = v.col.star) { Actions.star(s, r, false); renew() } else Screen.Entry(tr("Contrassegna"), R.drawable.i_star) { Actions.star(s, r, true); renew() },
            if (Reminders.alerts == null) null else Screen.Entry(tr("Crea un evento"), R.drawable.i_calendar_add) { Invites.eventFrom(s, r.head.mailRef) },
            Screen.Entry(tr("Archivia"), R.drawable.i_archive) { Actions.archive(s, r); finish() },
            Screen.Entry(tr("Posticipa"), R.drawable.i_alarm) { Actions.moment(s, tr("Posticipa")) { Actions.snooze(s, listOf(r), it); finish() } },
            Screen.Entry(tr("Sposta in…"), R.drawable.i_move) { Actions.chooseFolder(s, listOf(r)) { finish() } },
            if (usage in MY || Mail.topics.isEmpty()) null else Screen.Entry(tr("Categoria"), R.drawable.i_categories) { Topic.choose(s, r) },
            sender(r)?.let { m -> Screen.Entry(tr("Gruppo del mittente"), R.drawable.i_group) { Actions.chooseGroup(s, m, r.cluster) } },
            if (usage in MY) null else Screen.Entry(if (usage == "junk") tr("Non è spam") else tr("È spam"), if (usage == "junk") R.drawable.i_shield else R.drawable.i_spam) { if (Actions.spam(s, listOf(r), usage != "junk")) finish() else notice(tr("Questa casella non ha una cartella Spam.")) },
            Screen.Entry(tr("Elimina"), R.drawable.i_delete, redOne = true) { Actions.discard(s, r); if (!trash) finish() })
    }
    private fun sender(r: Row) = r.thread.last().from.firstOrNull()?.takeIf { !Mail.own(it.address) }

    private fun redraw() {
        val r = mailRow ?: return
        val t = r.head.subjectLine.ifBlank { tr("(senza oggetto)") }
        subjectLine.text = if (r.thread.size == 1) t else android.text.SpannableStringBuilder("$t  ${r.thread.size}").apply { val from = t.length + 2; setSpan(android.text.style.RelativeSizeSpan(.58f), from, length, 0); setSpan(android.text.style.ForegroundColorSpan(v.col.muted), from, length, 0) }
        sumUp.visibility = if (Summary.offered(r.thread.size)) View.VISIBLE else View.GONE
        bodyOf.removeAllViews(); checks.clear(); looks.clear()
        r.thread.forEachIndexed { i, m -> if (i > 0) bodyOf.addView(v.line()); bodyOf.addView(tab(m), spot()) }
        footer.visibility = View.VISIBLE
    }
    private fun tab(m: Message): View {
        val r = mailRow!!; val only = r.thread.size == 1; val who = m.from.firstOrNull(); val label = who?.viewOf ?: tr("(mittente sconosciuto)")
        val inner = v.stack(0).apply { clipToPadding = false; setPadding(v.dp(17), 0, v.dp(17), v.dp(16)) }
        val outcome = v.stack(0); val details = v.caption("", 14, hue = v.col.text2).apply { setTextIsSelectable(true); setLineSpacing(0f, 1.25f); visibility = View.GONE; background = v.rounded(v.col.veil, 16); setPadding(v.dp(15), v.dp(11), v.dp(15), v.dp(12)); layoutParams = spot(side = v.dp(17), below = v.dp(12)) }
        val short = v.caption(m.preview, 14, hue = v.col.muted, rows = 1)
        val below = v.caption(tr("a {0}", m.a.joinToString(", ") { if (Mail.own(it.address)) tr("io") else it.viewOf }.ifEmpty { tr("(nascosti)") }), 13.5, hue = v.col.muted, rows = 1).apply { layoutParams = LinearLayout.LayoutParams(-2, -2); compoundDrawablePadding = v.dp(4); gravity = android.view.Gravity.CENTER_VERTICAL }
        /** The arrow says that behind the names there are the addresses. */
        fun arrow(up: Boolean) = below.setCompoundDrawablesRelative(null, null, (if (up) android.graphics.drawable.RotateDrawable().apply { drawable = s.getDrawable(R.drawable.i_down)!!.mutate(); fromDegrees = 180f; toDegrees = 180f; level = 1 } else s.getDrawable(R.drawable.i_down)!!.mutate()).apply { setTint(v.col.muted); setBounds(0, 0, v.dp(15), v.dp(15)) }, null)
        arrow(false)
        /** With several mailboxes, the one it is in; under the names, where it has the whole width. */
        val inside = Mail.mailboxes.takeIf { it.size > 1 }?.find { it.id == m.mailRef.mailbox }?.let { c -> v.caption(dotted(c), 13, hue = v.col.muted, rows = 1).apply { setPadding(v.dp(73), 0, v.dp(17), v.dp(12)); layoutParams = spot(above = -v.dp(8)) } }
        val lightMode = v.caption(label, 16.5, true, rows = 1)
        val shield = v.glyph(R.drawable.i_shield_empty, tr("Controlla se ci sono virus o truffe"), v.col.text2, v.col.veil, 40, 19) { checks[m.mailRef]?.let { if (it.shown) hideAway(it) else inspect(m.mailRef, true) } }
        checks[m.mailRef] = Checker(shield, outcome)
        val eye = v.glyph(R.drawable.i_pixel, tr("Pixel di tracciamento"), v.col.text2, v.col.veil, 40, 19) {}.apply { visibility = View.GONE; (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }
        eyes[m.mailRef] = eye
        fun silent(i: Int) = v.glyph(i, "", v.col.text2, v.col.veil, 40, 19) {}.apply { visibility = View.GONE; (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(6) }
        val backdrop = silent(R.drawable.i_sun); val moreOf = silent(R.drawable.i_dots).apply { contentDescription = tr("Altro"); tooltipText = tr("Altro"); tag = true; setOnClickListener { choose(null, commands()) } }; looks[m.mailRef] = backdrop to moreOf
        val data = v.caption(When.list(s, m.data), 13, hue = v.col.muted).apply { setPadding(v.dp(8), 0, v.dp(9), 0) }
        val meta = v.stack(0, lightMode, short, below).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(12) } }
        val head = v.row(Avatar(v).apply { putIn(who) }, meta, data, shield, backdrop, eye, moreOf).apply { setPadding(v.dp(17), v.dp(15), v.dp(13), v.dp(13)) }
        fun openUp(yes: Boolean) {
            short.visibility = if (yes) View.GONE else View.VISIBLE; val q = if (yes) View.VISIBLE else View.GONE
            inner.visibility = q; below.visibility = q; shield.visibility = q; outcome.visibility = q; inside?.visibility = q; if (!yes) { details.visibility = View.GONE; arrow(false) } else if (details.visibility == View.VISIBLE) inside?.visibility = View.GONE
            eye.visibility = if (yes && Mail.readOnes[m.mailRef]?.optJSONObject("trackers") != null) View.VISIBLE else View.GONE
            for (x in listOf(backdrop, moreOf)) x.visibility = if (yes && x.tag == true) View.VISIBLE else View.GONE
            if (yes) openOnes += m.mailRef else openOnes -= m.mailRef
            if (yes && inner.childCount == 0) upload(m.mailRef, inner, null)
        }
        // Il nome apre gli indirizzi; il resto della testata richiude il messaggio, se ce ne sono altri.
        val showWho = { val d = Mail.readOnes[m.mailRef]; details.text = whoAll(m, d); val yes = details.visibility != View.VISIBLE; details.visibility = if (yes) View.VISIBLE else View.GONE; inside?.visibility = if (yes) View.GONE else View.VISIBLE; arrow(yes) }
        head.background = v.tap(null, 0); head.accessibilityDelegate = Ui.PUSH
        head.setOnClickListener { if (only) showWho() else openUp(inner.visibility != View.VISIBLE) }
        meta.setOnClickListener { if (inner.visibility == View.VISIBLE) showWho() else openUp(true) }
        inside?.setOnClickListener { showWho() }
        val everything = v.stack(0, head, *listOfNotNull(inside).toTypedArray(), details, outcome.apply { setPadding(v.dp(17), 0, v.dp(17), 0) }, inner).apply { setBackgroundColor(v.col.surface) }
        openUp(m.mailRef in openOnes)
        return everything
    }
    private fun whoAll(m: Message, d: JSONObject?): CharSequence {
        val mailbox = Mail.mailboxes.takeIf { it.size > 1 }?.find { it.id == m.mailRef.mailbox }
        val people = Addresses.rows(m.from, d?.people("to")?.ifEmpty { null } ?: m.a, d?.people("cc").orEmpty(), d?.people("bcc").orEmpty(), ::tr)
        return Addresses.drawn(v, people + listOfNotNull(tr("Data") to listOf(When.wholeOne(s, m.data)), mailbox?.let { tr("Casella") to listOf(it.email.ifBlank { it.label }) }), 66)
    }
    /** The address of the mailbox, with its colour in front. */
    private fun dotted(c: Mailbox) = android.text.SpannableStringBuilder("●  ${c.email.ifBlank { c.label }}").apply { setSpan(android.text.style.ForegroundColorSpan(c.hue), 0, 1, 0) }

    private fun hideAway(c: Checker) { c.shown = false; c.place.removeAllViews() }
    /**
     * Viruses and signs of fraud. The server says it, once per message: by itself when a message is opened, and then the
     * warning shows if the shield is orange or red; with everything it found when the shield is touched (`chiesto`).
     */
    private fun inspect(q: MailRef, askedFor: Boolean) {
        val k = checks[q] ?: return; val place = k.place
        fun only(x: View) { place.removeAllViews(); place.addView(x) }
        if (askedFor) k.shown = true
        k.outcome?.let { if (k.shown) only(outcome(it, k)); return }
        val waiting = v.row(v.waitFor().apply { layoutParams = spot(v.dp(18), v.dp(18)) }, v.caption(tr("Controllo allegati, mittente e collegamenti…"), 14, hue = v.col.text2).apply { setPadding(v.dp(11), 0, 0, 0) }).apply { background = v.rounded(v.col.surface2, 18); setPadding(v.dp(14), v.dp(12), v.dp(14), v.dp(12)); layoutParams = spot(below = v.dp(12)) }
        if (k.shown) only(waiting)
        if (k.inRunning) return
        k.inRunning = true
        perform({ Api.obj(s, "POST", "/api/message/check", q.json().put("once", true), 95_000) }, { e -> k.inRunning = false; if (k.shown) only(v.note(R.drawable.i_warning, tr("Controllo non riuscito: {0}", Api.explain(s, e)), v.button(tr("Riprova"), false, tall = 40) { inspect(q, true) })) }) { j ->
            k.inRunning = false; k.outcome = j; val how = j.optString("verdict")
            k.shield.setImageResource(shieldOf(how)); k.shield.imageTintList = android.content.res.ColorStateList.valueOf(tintOf(how)); titleOf(how).let { k.shield.contentDescription = it; k.shield.tooltipText = it }
            if (how != "ok") k.shown = true
            if (k.shown) only(outcome(j, k))
        }
    }
    private fun shieldOf(how: String) = when (how) { "ok" -> R.drawable.i_shield; "danger" -> R.drawable.i_shield_off; else -> R.drawable.i_shield_warning }
    private fun tintOf(how: String) = when (how) { "ok" -> v.col.success; "danger" -> v.col.danger; else -> v.col.notificationOf }
    private fun titleOf(how: String) = when (how) { "ok" -> tr("Non ho trovato niente di sospetto"); "danger" -> tr("Questo messaggio è pericoloso"); else -> tr("Fai attenzione") }
    private fun outcome(j: JSONObject, k: Checker): View {
            val how = j.optString("verdict"); val shade = tintOf(how)
            val c = v.stack(0, v.row(v.figure(shieldOf(how), shade, 21), v.caption(titleOf(how), 15.5, true).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(10) } }, v.glyph(R.drawable.i_close, tr("Chiudi"), measured = 36, inner = 17) { hideAway(k) }))
            for (n in j.optJSONArray("notes").subjects()) { val l = n.optString("level"); c.addView(v.row(v.figure(when (l) { "ok" -> R.drawable.i_done; "info" -> R.drawable.i_info; else -> R.drawable.i_warning }, when (l) { "ok" -> v.col.success; "danger" -> v.col.danger; "warning" -> v.col.star; else -> v.col.muted }, 16), v.caption(n.optString("text"), 14.5, hue = v.col.text2).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(10) } }).apply { gravity = Gravity.TOP; layoutParams = spot(above = v.dp(7)) }) }
            c.addView(v.explain(if (how == "ok") tr("Non è una garanzia: se il messaggio ti chiede soldi, dati o fretta, verifica per un'altra via.") else tr("Nel dubbio non aprire allegati e collegamenti e non rispondere: contatta il mittente per un'altra via.")).apply { layoutParams = spot(above = v.dp(10)) })
            return c.apply { background = v.rounded(v.col.veiled(shade, .11f), 18); setPadding(v.dp(14), v.dp(8), v.dp(8), v.dp(13)); layoutParams = spot(below = v.dp(12)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    }

    /** Legge il messaggio. `remoto` null: decide il server secondo le impostazioni; vero: con le immagini. */
    private fun upload(q: MailRef, place: LinearLayout?, remoto: Boolean?, /** Per questa volta passano anche i pixel. */ pixel: Boolean = false) {
        val already = if (remoto == null) Mail.readOnes[q] else null
        if (already != null && place != null) { fill(q, place, already); return }
        (place ?: bodyOf).run { removeAllViews(); addView(v.spin()) }
        // Already opened once: from the phone, unless the list says something that can change by itself.
        val r = mailRow?.thread?.find { it.mailRef == q }; val app = s.applicationContext; val from = Stash.turn
        val k = if (remoto == null && !pixel && r != null && r.comeBack == 0L && !r.seemsSpam && r.openings == null && !r.draft) Stash.mailMessage(q, Mail.prefs) else null
        perform({ k?.let { Stash.readFrom(app, it) }?.also { Pec.open(s, q, it, remoto == true) } ?: try {
            Api.obj(s, "GET", "/api/message?" + q.asked + (if (remoto == true) "&remote=1" else "") + if (pixel) "&pixel=1" else "", timeSpan = 75_000).also { d ->
                Pec.open(s, q, d, remoto == true)
                val keep = k != null && Stash.keepable(d); if (keep || !d.optBoolean("draft")) Screen.THREADS.execute { if (keep) Stash.writeOut(app, k!!, d, from); if (!d.optBoolean("draft") && !d.optBoolean("partial")) Kept.put(app, q, d, instant(d.str("date"))) }
            }
        } catch (e: java.io.IOException) { (if (Kept.lost(e)) Kept.message(app, q) else null) ?: throw e } }, { e ->
            (place ?: bodyOf).run {
                removeAllViews()
                addView(v.stack(if (place == null) 18 else 0, v.caption(if (e is Api.Failure && e.expired) tr("Il messaggio non è più qui.") else Api.explain(s, e), 15, hue = v.col.text2), v.button(tr("Riprova"), false) { upload(q, place, remoto, pixel) }.apply { layoutParams = spot(CORRECT, above = v.dp(10)) }))
            }
        }) { d ->
            Mail.readOnes[q] = d
            if (over) return@perform
            if (place != null) fill(q, place, d) else { val m = Message(d); mailRow = Row(m, listOf(m), listOf(m)); redraw(); markRead() }
        }
    }
    private fun readAgain(q: MailRef, place: LinearLayout) { Mail.forget(s); upload(q, place, null) }

    private fun fill(q: MailRef, place: LinearLayout, d: JSONObject) {
        place.removeAllViews()
        if (q == mailRow?.thread?.last()?.mailRef) everyone.visibility = if (toEveryone(d, Mail::own)) View.VISIBLE else View.GONE
        // What we wrote ourselves needs no check.
        if (Mail.usage(q.mailbox, q.folder) !in MY && !d.optBoolean("draft") && d.people("from").none { Mail.own(it.address) && Mail.usage(q.mailbox, q.folder) == null }) inspect(q, false)
        fun iconButton(n: String, bare: Boolean = false, f: () -> Unit) = v.button(n, false, bare = bare, tall = 40, perform = f)
        d.str("snoozedUntil")?.let { t -> place.addView(v.note(R.drawable.i_alarm, tr("Posticipato: torna nella posta in arrivo {0}.", When.comeBack(s, instant(t))), iconButton(tr("Riporta ora")) { mailRow?.let { Actions.bringBack(s, it); finish() } })) }
        val spam = d.optJSONArray("spam").strings()
        if (spam.isNotEmpty()) {
            val push = ArrayList<View>()
            // Aperto da un avviso, l'elenco delle cartelle può non esserci ancora: si chiede al tocco.
            val noteList = Mail.mailboxes.find { it.id == q.mailbox }?.folders
            fun place(l: List<Folder>) = l.find { it.usage == "junk" }
            fun via(f: Folder) { mailRow?.let { Actions.moveTo(s, listOf(it), f); finish() } }
            if (noteList == null || place(noteList) != null) push += iconButton(tr("È spam")) {
                if (noteList != null) via(place(noteList)!!) else perform({ place(Api.listing(s, "/api/folders").find { it.optString("accountId") == q.mailbox }?.optJSONArray("folders").subjects().map(::Folder)) }) { f -> if (f != null) via(f) else notice(tr("Questa casella non ha una cartella Spam.")) }
            }
            // Resta dov'è: il server impara e toglie l'avviso.
            push += iconButton(tr("Non è spam"), true) { perform({ Api.text(s, "POST", "/api/not-spam", JSONObject().put("messages", org.json.JSONArray().put(q.json())), 60_000) }) { Actions.after(s, tr("Fatto: ne terrò conto."), emptyList()); readAgain(q, place) } }
            place.addView(v.note(R.drawable.i_spam, tr("Sembra spam.") + " " + spam.joinToString(" "), *push.toTypedArray(), hue = v.col.danger))
        }
        val html = d.str("html"); val blocked = d.optInt("remoteContentBlocked"); val domain = d.optJSONObject("senderDomain")
        if (html != null && blocked > 0 && !d.optBoolean("remoteContentLoaded")) {
            val fake = d.str("allowlistSkipped") == "dmarc-fail" && domain != null
            val push = arrayListOf<View>(iconButton(tr("Mostra immagini")) { upload(q, place, true) })
            if (domain != null && !fake) push += iconButton(tr("Sempre da {0}", domain.optString("display")), true) { perform({ Api.text(s, "POST", "/api/image-domains", JSONObject().put("domain", domain.optString("domain"))) }) { readAgain(q, place) } }
            if (!fake && Mail.prefs.has("alwaysShowImages") && !Mail.prefs.optBoolean("alwaysShowImages") && Mail.usage(q.mailbox, q.folder) !in listOf("junk", "trash"))
                push += iconButton(tr("Sempre, da tutti"), true) { Preferences.change(s, "alwaysShowImages", true) { readAgain(q, place); notice(tr("Fatto. Si cambia nelle impostazioni.")) } }
            place.addView(v.note(R.drawable.i_no_images, if (fake) tr("Attenzione: il controllo del mittente (DMARC) per {0} è fallito. Immagini bloccate.", domain!!.optString("display")) else tr("Contenuti esterni bloccati ({0}) per proteggere la tua privacy.", blocked), *push.toTypedArray()))
        }
        eyes[q]?.let { o -> val t = d.optJSONObject("trackers"); o.visibility = if (t == null) View.GONE else View.VISIBLE
            if (t != null) { o.imageTintList = android.content.res.ColorStateList.valueOf(if (passes(d, t)) v.col.notificationOf else v.col.text2); o.setOnClickListener { pixel(q, place, d, t) } } }
        d.optJSONObject("reads")?.let { r -> val n = r.optInt("opens"); place.addView(v.note(if (n > 0) R.drawable.i_eye else R.drawable.i_eye_off, openings(r, d.people("to").size + d.people("cc").size + d.people("bcc").size > 1))) }
        d.str("code")?.let { c -> place.addView(v.note(R.drawable.i_key, tr("Codice monouso") + "  " + c, iconButton(tr("Copia")) { Store.copySecret(s, c); notice(tr("Copiato")) })) }
        d.optJSONObject("unsubscribe")?.let { u ->
            val spot = FrameLayout(s).apply { layoutParams = spot() }
            fun putIn(x: View) { spot.removeAllViews(); spot.addView(x, FrameLayout.LayoutParams(FULL, CORRECT).apply { bottomMargin = v.dp(12) }) }
            fun already() = putIn(v.note(R.drawable.i_done, tr("È una newsletter: ti sei già disiscritto.")))
            if (d.str("unsubscribedAt") != null) already() else putIn(v.note(R.drawable.i_subscriptions, if (d.optBoolean("unsubscribeForged")) tr("È una newsletter, ma il mittente potrebbe essere falso. Disiscriviti solo se lo conosci.") else tr("È una newsletter o una lista."), iconButton(if (u.optString("kind") == "pagina") tr("Disiscriviti sul sito") else tr("Disiscriviti")) { unsubscribe(q, u, d.optBoolean("unsubscribeForged")) { d.put("unsubscribedAt", java.time.Instant.now().toString()); already(); notice(tr("Richiesta accettata. Può servire qualche giorno perché smettano.")) } },
                iconButton(tr("Non è una newsletter"), true) { d.people("from").firstOrNull()?.let { p -> perform({ Api.text(s, "POST", "/api/categories", JSONObject().put("address", p.address).put("category", "notification")) }) { Screen.news(); readAgain(q, place); notice(tr("Fatto: vale anche per i prossimi messaggi.")) } } }))
            place.addView(spot)
        }
        d.optJSONObject("pec")?.let { p -> val bad = Pec.trouble(p); val inside = d.optBoolean("inside")
            place.addView(v.note(if (bad) R.drawable.i_warning else R.drawable.i_shield, Pec.label(p, ::tr), *if (!d.has("other")) emptyArray() else arrayOf(iconButton(if (inside) tr("Mostra la busta") else tr("Nascondi la busta"), true) { Pec.turn(d); fill(q, place, d) }), hue = if (bad) v.col.danger else v.col.accent)) }
        val attachments = d.optJSONArray("attachments").subjects().filter { !it.optBoolean("inline") }; val files = Attachments(s, q, ::connection) { checks[q]?.outcome }; val envelope = if (d.optBoolean("inside")) d.optJSONObject("envelope") else null
        if (envelope == null) Invites(s, q, attachments) { files.download(it) }.let { place.addView(it.viewOf); it.look() }
        for (x in files.rows(attachments, d.str("subject"), rootOf = envelope)) place.addView(x)

        val caption = d.str("text")
        fun plain() = v.caption("", 16).apply { autoLinkMask = Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES; text = caption ?: ""; setLinkTextColor(v.col.accent); setTextIsSelectable(true); setLineSpacing(0f, 1.15f); movementMethod = LinkMovementMethod.getInstance(); layoutParams = spot(above = v.dp(4)) }
        fun prints(html: () -> String?) = listOf(Screen.Entry(tr("Stampa"), R.drawable.i_print) { PrintOut.launch(s, d, html(), attachments) }, Screen.Entry(tr("Esporta in PDF"), R.drawable.i_pdf) { PrintOut.launch(s, d, html(), attachments, pdf = true) })
        if (html == null) {
            looks[q]?.second?.let { moreOf -> moreOf.tag = true; moreOf.visibility = View.VISIBLE; moreOf.setOnClickListener { choose(null, commands() + prints { null }) } }
            place.addView(plain()); return
        }
        val spot = v.stack(0); var whole: String = html; /** Seen against the theme: on white, or on dark. */ var otherWay = false; var onlyText = false; var pageOf: Page? = null
        val css = d.optString("css"); val graphic = d.str("htmlStyle") == "designed"
        fun reveal() {
            spot.removeAllViews()
            // A designed message takes the whole width; plain text keeps the margins of the rest.
            spot.layoutParams = spot(side = if (graphic && !onlyText) -v.dp(17) else 0)
            if (onlyText) { spot.addView(plain()); return }
            val p = pageOf ?: try { Page(if (otherWay && !v.col.dark) Page.night(s) else s, ::connection).also { pageOf = it } } catch (e: RuntimeException) { spot.addView(v.caption(caption ?: tr("Su questo telefono manca Android System WebView: non posso mostrare il messaggio."), 16)); return }
            p.reveal(whole, css, graphic, if (otherWay && !v.col.dark) Colors(s, alwaysDark = true) else v.col, light = otherWay && v.col.dark); spot.addView(p, spot())
        }
        looks[q]?.let { (backdrop, moreOf) ->
            fun mark() {
                val onDark = v.col.dark != otherWay
                backdrop.tag = !onlyText; backdrop.visibility = if (backdrop.tag == true) View.VISIBLE else View.GONE
                backdrop.setImageResource(if (onDark) R.drawable.i_sun else R.drawable.i_moon); (if (onDark) tr("Messaggio su sfondo bianco") else tr("Messaggio su sfondo scuro")).let { backdrop.contentDescription = it; backdrop.tooltipText = it }
            }
            // Whether the system may darken a page is decided when the page is made: the other way round needs a new one.
            backdrop.setOnClickListener { otherWay = !otherWay; pageOf?.let { spot.removeView(it); it.destroy() }; pageOf = null; mark(); reveal() }
            moreOf.tag = true; moreOf.visibility = View.VISIBLE
            moreOf.setOnClickListener { choose(null, commands() + prints { if (onlyText) null else whole }, topOf = if (caption == null) null else { shut -> v.versions(listOf(Triple("HTML", tr("Versione HTML"), R.drawable.i_html), Triple(tr("Testo"), tr("Solo testo"), R.drawable.i_text)), if (onlyText) 1 else 0) { shut(); onlyText = it == 1; mark(); reveal() } }) }
            mark()
        }
        place.addView(spot); reveal()
        if (d.optBoolean("partial")) pictures(q, d, html) { whole = it; reveal() }
    }
    /** Chi ha scritto sa, o può già sapere, che il messaggio è stato aperto. */
    private fun passes(d: JSONObject, t: JSONObject) = t.optJSONArray("passed").strings().isNotEmpty() || !t.optBoolean("blocked") && d.optBoolean("remoteContentLoaded")
    /** Chi c'è dietro i pixel di un messaggio e a chi permetterli, come web/src/reading/components/Pixel.tsx. */
    private fun pixel(q: MailRef, place: LinearLayout, d: JSONObject, t: JSONObject) {
        val names = t.optJSONArray("names").strings(); val past = t.optJSONArray("passed").strings(); val still = t.optBoolean("blocked"); val howMany = t.optInt("count")
        fun firstOnes(l: List<String>) = l.take(3).joinToString(", ") + if (l.size > 3) "…" else ""
        val sentences = listOfNotNull(
            if (howMany == 0) null else if (still) tr("Pixel di tracciamento bloccato ({0}): serviva a sapere se e quando apri il messaggio.", firstOnes(names)) else if (d.optBoolean("remoteContentLoaded")) tr("Questo messaggio ha un pixel di tracciamento ({0}): chi l'ha mandato può sapere che l'hai aperto.", firstOnes(names)) else tr("Questo messaggio ha un pixel di tracciamento ({0}): si attiva se mostri le immagini.", firstOnes(names)),
            if (past.isEmpty()) null else tr("Un pixel di tracciamento è passato ({0}): si è riconosciuto solo dopo averlo caricato, quindi chi l'ha mandato può sapere che hai aperto il messaggio.", firstOnes(past)))
        fun permit(who: String, yes: Boolean) = perform({ if (yes) Api.text(s, "POST", "/api/pixel-allowed", JSONObject().put("who", who)) else Api.text(s, "DELETE", "/api/pixel-allowed/" + Api.q(who)) }) { readAgain(q, place) }
        val choices = ArrayList<Screen.Entry>()
        if (still && howMany > 0) {
            choices += Screen.Entry(tr("Solo per questo messaggio"), R.drawable.i_done) { upload(q, place, true, true) }
            val who = d.people("from").firstOrNull()?.address; val domain = d.optJSONObject("senderDomain")
            // Un mittente che non supera i controlli potrebbe essere un altro: niente permessi a suo nome.
            if (!who.isNullOrBlank() && domain != null && d.str("allowlistSkipped") == null) {
                choices += Screen.Entry(tr("Sempre a {0}", who), R.drawable.i_done) { permit(who, true) }
                choices += Screen.Entry(tr("Sempre a tutto {0}", domain.optString("display")), R.drawable.i_done) { permit(domain.optString("domain"), true) }
            }
        }
        t.str("allowedBy")?.let { who -> choices += Screen.Entry(tr("Blocca di nuovo {0}", who), R.drawable.i_shield) { permit(who, false) } }
        choose(tr("Pixel di tracciamento"), choices, (sentences + (names + past).distinct().joinToString(" · ") + if (still && howMany > 0) listOf(tr("Lascia che sappia quando apri") + ":") else emptyList()).joinToString("\n\n"))
    }
    private fun openings(r: JSONObject, lotsOf: Boolean) = Reading.openings(s, r, lotsOf)
    /** Di un messaggio grande le immagini interne arrivano a parte. */
    private fun pictures(q: MailRef, d: JSONObject, html: String, done: (String) -> Unit) {
        if (Page.awaited(html, d).isEmpty()) return
        perform({ Page.fetched(s, q, d, html) }) { m -> if (m.isNotEmpty() && !over) done(Page.filled(html, m)) }
    }
    private fun unsubscribe(q: MailRef, u: JSONObject, forged: Boolean, done: () -> Unit) {
        when (u.optString("kind")) {
            "clic" -> s.ask(tr("Disiscriviti"), if (forged) tr("Chiedere a {0} di non mandarti più questi messaggi? Il mittente potrebbe essere falso. Se non lo conosci, la richiesta conferma solo che il tuo indirizzo è in uso.", u.optString("host")) else tr("Chiedere a {0} di non mandarti più questi messaggi? Chi li manda saprà che li hai aperti. Se è spam, meglio di no.", u.optString("host")), tr("Disiscriviti")) { perform({ Api.text(s, "POST", "/api/message/unsubscribe", q.json().put("forged", forged), 60_000) }) { done() } }
            "mail" -> s.startActivity(Intent(s, Compose::class.java).putExtra("mailto", u.optString("mailto")).putExtra("casella", q.mailbox))
            "pagina" -> connection(Uri.parse(u.optString("url")))
        }
    }
    /** I collegamenti escono nel browser, dopo aver detto dove portano. */
    private fun connection(u: Uri) {
        val kind = u.scheme?.lowercase()
        if (kind == "mailto") { s.startActivity(Intent(s, Compose::class.java).putExtra("mailto", u.toString()).putExtra("casella", mailRef.mailbox)); return }
        if (kind != "http" && kind != "https" && kind != "tel") return
        if (kind == "tel") { s.openInTheBrowser(u.toString()); return }
        val f = Sheet(s, u.host ?: tr("Apri"))
        f.bodyOf.addView(v.caption(u.toString().take(600), 14.5, hue = v.col.text2).apply { setTextIsSelectable(true) })
        f.push(v.button(tr("Copia"), false) { f.shut(); s.copyOut(u.toString()) }, v.button(tr("Apri")) { f.shut(); s.openInTheBrowser(u.toString()) }); f.openUp()
    }

    /** Si risponde all'ultimo messaggio della conversazione. */
    private fun reply(way: String) { val m = mailRow?.thread?.last() ?: return; s.startActivity(Intent(s, Compose::class.java).putExtra("modo", way).putExtra("a", m.mailRef.json().toString())) }

    internal companion object {
        private const val BACK = 44
        /** Folders with what we wrote. */
        private val MY = listOf("sent", "drafts")
    }
}
