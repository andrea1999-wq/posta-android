package it.posta.app

import android.content.Intent
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import android.text.*
import android.view.*
import android.widget.*
import java.io.OutputStream
import java.util.UUID
import org.json.*

/** Un messaggio da scrivere: nuovo, risposta, inoltro o bozza ripresa. */
class Compose : Screen() {
    override val widest get() = 840
    private lateinit var from: TextView; private lateinit var a: AddressField; private lateinit var cc: AddressField; private lateinit var ccn: AddressField
    private lateinit var subjectLine: EditText; private lateinit var caption: Editore; private lateinit var attachments: LinearLayout; private lateinit var rest: LinearLayout; private lateinit var more: TextView; private lateinit var quotation: Remover
    private lateinit var submit: TextView; private lateinit var clock: ImageButton; private lateinit var save: TextView; private lateinit var eye: ImageButton
    /** The reading pixel chosen with the button: 0 none, 1 hidden, 2 with a notice; -1 not chosen yet, and then none. */
    private var pixel = -1
    /** Bytes the attachments can weigh in all with each mailbox, once known. An older server doesn't say it. */
    private val limits = HashMap<String, Long>()
    private fun limit() = if (mailboxes.isEmpty()) -1 else limits[mailbox().id] ?: -1
    private fun bulk() = oldOnes.sumOf { maxOf(0L, it.optLong("size", 0)) } + new.sumOf { maxOf(0L, it.measured) }
    private fun askLimit() { val c = mailbox().id; if (c !in limits) perform({ Api.obj(this, "GET", "/api/send-limit?accountId=" + Api.q(c)) }, { }) { limits[c] = it.optLong("files", -1); drawAttachments() } }
    /** What whoever manages the server has decided will be under the message. */
    private lateinit var office: TextView
    private fun askOffice() {
        office.visibility = View.GONE; val c = mailbox().id; if (!Signatures.officeKnown) return
        perform({ Api.obj(this, "GET", "/api/office/mine?accountId=" + Api.q(c)) }, { }) { r -> if (c == mailbox().id) Signatures.office(this, r)?.let { office.text = it; office.visibility = View.VISIBLE } }
    }
    private lateinit var bar: Bar; private lateinit var helping: Helping; private lateinit var answering: Ready; private lateinit var waits: ImageButton
    private var chosen = 0
    override val noticeSpace get() = 74
    private var mailboxes: List<Mailbox> = emptyList()
    /** L'originale sotto la risposta, così com'è. */
    private var quoted = ""
    /** The original as it will be sent, under what is written, and the page over everything to change it. */
    private lateinit var viewOf: LinearLayout; private lateinit var everything: FrameLayout; private lateinit var editIt: View
    private var isOpen: View? = null
    private var answers: String? = null; private var chain = JSONArray()
    private var answerA: JSONObject? = null; private var draft: JSONObject? = null; private var forwarded: JSONObject? = null
    private val oldOnes = ArrayList<JSONObject>()
    /** What another app wants written. */
    private var typed = ""
    private class Newer(val uri: Uri, val label: String, val kind: String, val measured: Long)
    private val new = ArrayList<Newer>()
    /** Files gone to Drive or OneDrive: the message carries their link. The orphans are in no draft and no message sent. */
    private val linked = ArrayList<BigFiles.Link>(); private val orphans = HashSet<String>()
    private var ready = false; private var sending = false; private var before = ""
    private var saving = UUID.randomUUID().toString()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        fun mailRow(label: String, x: View, vararg after: View) = v.row(v.caption(label, 15, hue = v.col.muted).apply { minWidth = v.dp(66) }, x.apply { layoutParams = spot(0, bulk = 1f) }, *after).apply { minimumHeight = v.dp(46) }
        from = v.caption("", 16, rows = 1).apply { gravity = Gravity.CENTER_VERTICAL; minHeight = v.dp(46); contentDescription = tr("Da"); accessibilityDelegate = Ui.PUSH; setOnClickListener { chooseMailbox() }
            setCompoundDrawablesRelative(null, null, getDrawable(R.drawable.i_down)!!.mutate().apply { setTint(v.col.text2); setBounds(0, 0, v.dp(17), v.dp(17)) }, null) }
        a = addresses(); cc = addresses(); ccn = addresses()
        subjectLine = bare(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        caption = Editore(this).apply { heard = ::heard; layoutParams = spot(FULL, CORRECT, bulk = 1f) }
        rest = v.stack(0, mailRow("Cc", cc), v.line(), mailRow(tr("Ccn"), ccn), v.line()).apply { visibility = View.GONE }
        attachments = v.stack(0)
        quotation = v.chosen(tr("Aggiungi sotto il messaggio originale"), true) { showOriginal(false) }.apply { visibility = View.GONE; textSize = 15f; setTextColor(v.col.text2) }
        viewOf = v.stack(0); editIt = v.button(tr("Modifica il messaggio originale"), false, R.drawable.i_write, tall = 40) { changeOriginal() }.apply { visibility = View.GONE; layoutParams = spot(CORRECT, above = v.dp(4), below = v.dp(8)) }
        more = v.caption(tr("Cc/Ccn"), 13.5, true, v.col.accent).apply { setPadding(v.dp(12), v.dp(12), 0, v.dp(12)); accessibilityDelegate = Ui.PUSH; setOnClickListener { rest.visibility = View.VISIBLE; visibility = View.GONE } }
        val heading = v.caption(tr("Nuovo messaggio"), 22, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }
        subjectLine.whenChanged { heading.text = it.ifBlank { tr("Nuovo messaggio") } }
        waits = v.glyph(R.drawable.i_hourglass, tr("Aspetto risposta"), inner = 19) { if (ready && !sending) answering.wait(::markWait) }.apply { visibility = View.GONE }
        val head = v.row(heading, waits, v.glyph(R.drawable.i_delete, tr("Butta via"), inner = 19) { throwAway() }, v.glyph(R.drawable.i_close, tr("Chiudi"), inner = 19) { back() }).apply { setPadding(v.dp(20), v.dp(8), v.dp(10), v.dp(4)) }
        office = v.explain("").apply { visibility = View.GONE }
        helping = Helping(this, caption, { mailbox().id }, { answerA }); answering = Ready(this, caption, { mailbox().id }) { clean(a) to subjectLine.text.toString() }
        bar = Bar(this, caption, ::pickPhoto, ::chooseSignature, { if (ready && !sending) helping.start() }) { if (ready && !sending) answering.choose() }
        val inner = v.stack(0, mailRow(tr("Da"), from), v.line(), mailRow(tr("A"), a, more), v.line(), rest, mailRow(tr("Oggetto"), subjectLine), v.line(), bar.view, caption, office, attachments, quotation, editIt, viewOf).apply { setPadding(v.dp(20), 0, v.dp(20), v.dp(16)) }
        submit = v.button(tr("Invia"), glyph = R.drawable.i_send, tall = 44) { send(null) }.apply { background = v.tap(meta(true)); setPadding(v.dp(16), 0, v.dp(14), 0) }
        clock = v.glyph(R.drawable.i_calendar_now, tr("Programma l'invio"), android.graphics.Color.WHITE, measured = 44, inner = 18) { hideKeyboard(); Actions.moment(this, tr("Invia")) { send(it) } }.apply { background = v.tap(meta(false)); layoutParams = spot(v.dp(42), v.dp(44)).apply { marginStart = v.dp(1) } }
        save = v.button(tr("Salva bozza"), false, tall = 44) { saveDraft(false) }.apply { maxLines = 1; setPadding(v.dp(15), 0, v.dp(15), 0); layoutParams = spot(CORRECT).apply { marginStart = v.dp(7) } }
        eye = v.glyph(R.drawable.i_eye_off, tr("Pixel di lettura: spento"), measured = 44, inner = 19) { hideKeyboard(); pixelQuestion(tr("No, senza pixel"), R.drawable.i_eye_off) { pixel = it; markPixel() } }.apply { visibility = View.GONE }
        val footer = v.row(submit, clock, save, View(this).apply { layoutParams = spot(0, 1, 1f) }, eye, v.glyph(R.drawable.i_attachment, tr("Allega file"), measured = 44, inner = 19) { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 1) }).apply { setPadding(v.dp(12), v.dp(7), v.dp(8), v.dp(9)) }
        everything = FrameLayout(this).apply { addView(v.stack(0, head, ScrollView(this@Compose).apply { isFillViewport = true; sideBar(v); layoutParams = spot(FULL, 0, 1f); addView(inner) }, footer).apply { setBackgroundColor(v.col.sheet.takeIf { !v.col.dark } ?: v.col.bottomOf) }) }
        reveal(everything)
        turnOn(false)
        toCompose = true
        b?.getString("salvataggio")?.let { intent.putExtra("ripresa", it) }
        prepare()
    }
    /** Le due metà del pulsante per spedire: subito, o più tardi. */
    private fun meta(leftSide: Boolean) = android.graphics.drawable.GradientDrawable().apply { val r = v.dp(22).toFloat(); setColor(v.col.full); cornerRadii = if (leftSide) floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r) else floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f) }
    private fun turnOn(yes: Boolean) { for (x in listOf(submit, clock, save)) { x.isEnabled = yes; x.alpha = if (yes) 1f else .55f } }
    private fun mailboxName(c: Mailbox) = c.store.optString("displayName").let { if (it.isBlank()) c.email else "$it <${c.email}>" }
    private fun chooseMailbox() { if (mailboxes.size > 1) choose(tr("Da"), mailboxes.mapIndexed { i, c -> Entry(mailboxName(c), chosen = i == chosen) { chosen = i; from.text = mailboxName(c); renewSignature(); drawAttachments(); askLimit(); askOffice() } }) }
    private fun bare(kind: Int) = EditText(this).apply { inputType = kind; background = null; textSize = 16f; setTextColor(v.col.caption); setHintTextColor(v.col.muted); importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO }
    private fun addresses() = AddressField(v, this).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_MULTI_LINE; background = null; textSize = 16f; setTextColor(v.col.caption); threshold = 2; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        setAdapter(object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1) {
            override fun getFilter() = object : Filter() {
                override fun performFiltering(s: CharSequence?): FilterResults { val l = if (s.isNullOrBlank()) emptyList() else try { Api.listing(this@Compose, "/api/recipients?q=" + Api.q(s.trim())).map { Person(it).whole } } catch (e: Exception) { emptyList() }; return FilterResults().apply { values = l; count = l.size } }
                @Suppress("UNCHECKED_CAST") override fun publishResults(s: CharSequence?, r: FilterResults) { clear(); addAll(r.values as List<String>); if (r.count > 0) notifyDataSetChanged() else notifyDataSetInvalidated() }
            }
        })
    }

    /** Legge ciò che serve dal server, poi riempie i campi. */
    private fun prepare() {
        val way = intent.getStringExtra("modo"); val headingTo = intent.getStringExtra("a")?.let { MailRef(JSONObject(it)) }; val old = intent.getStringExtra("bozza")?.let { MailRef(JSONObject(it)) }; val resumed = intent.getStringExtra("ripresa")
        val here = headingTo?.let(Mail::here)
        perform({
            if (Mail.io == null) { val io = Api.obj(this, "GET", "/api/me"); THREAD.post { if (Mail.io == null) Mail.io = io } }
            val c = Mail.mailboxes.ifEmpty { Api.listing(this, "/api/accounts").map(::Mailbox) }
            // To quote, the one already here as it is; the server is asked only for a message never opened, and for a draft.
            val d = when { resumed != null -> Api.obj(this, "GET", "/api/autosaves/" + Api.q(resumed)); headingTo != null || old != null -> (here ?: headingTo?.let { Mail.kept(this, it) } ?: Api.obj(this, "GET", "/api/message?" + (headingTo ?: old)!!.asked + "&remote=0", timeSpan = 75_000)).also { d -> if (d.optBoolean("partial")) d.str("html")?.let { h -> d.put("html", Page.toQuote(h, Page.fetched(this, (headingTo ?: old)!!, d, h))) } }; else -> null }
            c to d
        }, { e -> toCompose = false; finish(); say(Api.explain(this, e)) }) { (c, d) ->
            if (c.isEmpty()) { toCompose = false; finish(); say(tr("Aggiungi una casella di posta per cominciare.")); return@perform }
            mailboxes = c
            val which = d?.str("accountId") ?: intent.getStringExtra("casella") ?: Mail.place.mailbox
            chosen = maxOf(0, c.indexOfFirst { it.id == which }); from.text = mailboxName(mailbox())
            when { resumed != null -> { saving = resumed; resumeIt(d!!) }; old != null -> fromDraft(d!!); headingTo != null -> reply(way!!, d!!); else -> { intent.getStringExtra("mailto")?.let(::fromAddress); putIn(typed) } }
            for (x in listOf(a, cc, ccn)) x.shut()
            eye.visibility = View.VISIBLE
            showOriginal(true)
            if (cc.text.isNotEmpty() || ccn.text.isNotEmpty()) { rest.visibility = View.VISIBLE; more.visibility = View.GONE }
            drawAttachments()
            askLimit(); askOffice()
            if (Helping.known) bar.help?.visibility = View.VISIBLE
            if (Waiting.known) { bar.ready?.visibility = View.VISIBLE; waits.visibility = View.VISIBLE }
            ready = true; turnOn(true); before = fingerprint()
            perform({ Signatures.load(this) }, {}) { renewSignature() }
            if (a.text.isEmpty()) a.requestFocus() else caption.keyboard()
        }
    }
    private fun mailbox() = mailboxes[chosen]
    private val replying get() = answerA != null || forwarded != null
    /** The text with the mailbox's signature below. */
    private fun putIn(t: String) = caption.start((if (t.isBlank()) "<p><br></p>" else "<p>" + Page.fromText(t) + "</p>") + Signatures.under(mailbox().id, replying))
    /** The mailbox changed, or the signatures were read again: changed by hand, it stays. A draft has its own already. */
    private fun renewSignature() { if (draft == null && intent.getStringExtra("ripresa") == null) caption.call("firma", Signatures.under(mailbox().id, replying), false) }
    private fun chooseSignature() {
        hideKeyboard(); val l = Signatures.usable(Signatures.all, mailbox().id)
        fun put(x: JSONObject?) = caption.call("firma", if (x == null && !Signatures.known) "" else Signatures.block(x, Signatures.using().optBoolean("line", true)), true)
        choose(tr("Quale firma?"), l.map { x -> Entry(x.optString("name"), R.drawable.i_signature, note = Signatures.said(x)) { put(x) } } + Entry(tr("Nessuna firma"), R.drawable.i_close) { put(null) }, if (l.isEmpty() && Signatures.known) tr("Le firme si fanno nelle impostazioni, in “Firme”.") else null)
    }
    /** What the page of the text says. */
    private fun heard(t: String, x: Any?) {
        when (t) {
            // The page writes the same text in its own way, and the signature can arrive later: nobody has touched anything.
            "pronto", "firmata" -> { if (ready && fingerprint(caption.past) == before) before = fingerprint(); if (t == "pronto") renewSignature() }
            "illeggibile" -> notice(tr("Immagine non leggibile"))
        }
    }
    private fun List<Person>.writtenOnes() = joinToString("") { it.whole + ", " }
    private fun fromAddress(s: String) {
        val m = try { android.net.MailTo.parse(s) } catch (e: RuntimeException) { return }
        a.setText(m.to?.let { if (it.isBlank()) "" else "$it, " }); subjectLine.setText(m.subject?.replace(Regex("[\r\n]+"), " ")); typed = m.body.orEmpty()
        val h = m.headers.mapKeys { it.key.lowercase() }; cc.setText(h["cc"]); ccn.setText(h["bcc"])
    }
    private fun reply(way: String, d: JSONObject) {
        val my = mailbox().email.lowercase(); val senders = d.people("from"); val a0 = d.people("to"); val own = senders.any { it.address.lowercase() == my }
        val o = d.optString("subject"); val html = original(d)
        chain = JSONArray(d.optJSONArray("references").strings() + listOfNotNull(d.str("messageId")))
        val mailRef = MailRef(d).json()
        fun h(s: String) = TextUtils.htmlEncode(s)
        if (way == "forward") {
            subjectLine.setText(if (Regex("^\\s*(fwd?|wg|vs|i|inoltro)\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(o)) o else "Fwd: $o")
            val t = listOfNotNull("---------- " + tr("Messaggio inoltrato") + " ----------", tr("Da") + ": " + senders.joinToString(", ") { it.whole }, tr("Data") + ": " + When.wholeOne(this, instant(d.str("date"))), tr("Oggetto") + ": $o", tr("A") + ": " + a0.joinToString(", ") { it.whole }, d.people("cc").joinToString(", ") { it.whole }.ifEmpty { null }?.let { "Cc: $it" })
            quoted = "<p>" + t.joinToString("<br>", transform = ::h) + "</p><div>$html</div>"
            forwarded = mailRef; oldOnes += d.optJSONArray("attachments").subjects().filter { !it.optBoolean("inline") }
        } else {
            subjectLine.setText(if (Regex("^\\s*(re|aw|sv|antw|r|rif)\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(o)) o else "Re: $o")
            val firstOnes = d.people("replyTo").ifEmpty { senders }
            val seenOnes = hashSetOf(my)
            val dest = if (way == "replyAll") (if (own) a0 else firstOnes + a0).filter { seenOnes.add(it.address.lowercase()) } else if (own) a0 else firstOnes
            a.setText(dest.ifEmpty { firstOnes }.writtenOnes())
            if (way == "replyAll") cc.setText(d.people("cc").filter { seenOnes.add(it.address.lowercase()) }.writtenOnes())
            quoted = "<p>" + h(tr("{0}, {1} ha scritto:", When.wholeOne(this, instant(d.str("date"))), senders.firstOrNull()?.whole ?: tr("qualcuno"))) + "</p><blockquote type=\"cite\">$html</blockquote>"
            answers = d.str("messageId"); answerA = mailRef
        }
        putIn("")
    }
    /** La riga che annuncia il pixel vale per l'invio di allora, non per una bozza ripresa o una citazione. */
    private fun original(d: JSONObject) = d.str("html")?.let { Page.withoutNotice(it) } ?: Page.fromText(d.str("text") ?: "")
    private fun fromDraft(d: JSONObject) {
        a.setText(d.people("to").writtenOnes()); cc.setText(d.people("cc").writtenOnes()); ccn.setText(d.people("bcc").writtenOnes()); subjectLine.setText(d.optString("subject"))
        answers = d.str("inReplyTo"); chain = d.optJSONArray("references") ?: JSONArray()
        draft = MailRef(d).json(); forwarded = draft; oldOnes += d.optJSONArray("attachments").subjects().filter { !it.optBoolean("inline") }
        openHtml(original(d))
    }
    /** La parte scritta si può ritoccare; quella citata resta intera, com'è. */
    private fun openHtml(html: String) {
        val n = Page.whereQuote(html)
        quoted = if (n >= 0) html.substring(n) else ""
        caption.start(if (n >= 0) html.substring(0, n) else html)
    }
    private fun showOriginal(newer: Boolean) {
        val yes = quoted.isNotEmpty() && quotation.isChecked
        quotation.visibility = if (quoted.isEmpty()) View.GONE else View.VISIBLE
        editIt.visibility = if (yes) View.VISIBLE else View.GONE; viewOf.visibility = editIt.visibility
        if (newer) { for (i in 0 until viewOf.childCount) (viewOf.getChildAt(i) as? Page)?.destroy(); viewOf.removeAllViews() }
        // Without a system WebView there is nothing to show it with: it is sent all the same.
        if (yes && viewOf.childCount == 0) try { viewOf.addView(Page(this) {}.apply { reveal(quoted, "", true, v.col) }, spot()) } catch (e: RuntimeException) { editIt.visibility = View.GONE }
    }
    /** The original on a page of its own: the message's scripts stay forbidden (CSP), only ours can read back what was written. */
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private fun changeOriginal() {
        if (isOpen != null || sending) return
        hideKeyboard()
        var startOf: String? = null
        val p = Page(this) {}
        fun readFrom(then: (String) -> Unit) = p.evaluateJavascript("document.body.innerHTML") { r -> (JSONTokener(r ?: "null").nextValue() as? String)?.let(then) }
        p.settings.javaScriptEnabled = true; p.sideBar(v)
        p.readyOne = { if (startOf == null) p.evaluateJavascript("document.body.contentEditable='true';document.body.style.minHeight='90vh';document.body.style.outline='none'") { readFrom { startOf = it } } }
        val done = v.button(tr("Fatto"), tall = 40) { if (startOf == null) closeOriginal() else readFrom { after -> if (after != startOf) { quoted = if (Page.placeholder(after)) "" else after; showOriginal(true) }; closeOriginal() } }
        val head = v.row(v.caption(tr("Messaggio originale"), 20, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }, v.button(tr("Annulla"), false, tall = 40) { closeOriginal() }.apply { layoutParams = spot(CORRECT).apply { marginEnd = v.dp(8) } }, done.apply { layoutParams = spot(CORRECT) }).apply { setPadding(v.dp(20), v.dp(8), v.dp(12), v.dp(8)) }
        p.reveal(quoted, "", true, v.col)
        isOpen = v.stack(0, head, p.apply { layoutParams = spot(FULL, 0, 1f) }).apply { isClickable = true; setBackgroundColor(v.col.sheet.takeIf { !v.col.dark } ?: v.col.bottomOf); tag = p }
        everything.getChildAt(0).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        everything.addView(isOpen, FrameLayout.LayoutParams(FULL, FULL)); p.requestFocus()
    }
    private fun closeOriginal() {
        val x = isOpen ?: return; isOpen = null; hideKeyboard(); everything.removeView(x); (x.tag as Page).destroy()
        everything.getChildAt(0).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }
    private fun resumeIt(d: JSONObject) {
        a.setText(d.optString("to")); cc.setText(d.optString("cc")); ccn.setText(d.optString("bcc")); subjectLine.setText(d.optString("subject")); answers = d.str("inReplyTo"); chain = d.optJSONArray("references") ?: JSONArray()
        forwarded = d.optJSONObject("forwardFrom"); draft = d.optJSONObject("replaceDraft"); answerA = d.optJSONObject("answering"); oldOnes += d.optJSONArray("forwardAttachments").subjects()
        openHtml(d.optString("html"))
        val f = d.optJSONArray("files").strings(); if (f.isNotEmpty()) notice(tr("Riallega questi file: {0}", f.joinToString(", ")))
    }

    private fun pickPhoto() = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 2)
    private fun putPhoto(u: Uri) = perform({ Photo.read(this, u) }) { src -> if (src == null) notice(tr("Immagine non leggibile")) else { caption.inText(); caption.call("immagine", src, 0, 0) } }

    // ---- allegati -----------------------------------------------------------------------------------

    @Deprecated("") override fun onActivityResult(n: Int, outcome: Int, i: Intent?) {
        if (outcome != RESULT_OK || i == null) return
        if (n == 2) { i.data?.takeIf { it.scheme == "content" && it.authority != packageName }?.let(::putPhoto); return }
        if (n != 1) return
        val l = i.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } } ?: listOfNotNull(i.data)
        val chosenOnes = ArrayList<Newer>()
        // Solo documenti scelti dall'utente: mai file interni dell'app.
        for (u in l) if (u.scheme == "content" && u.authority != packageName) {
            var label = "allegato"; var measured = -1L
            try { contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) { label = it.getString(0) ?: label; measured = if (it.isNull(1)) -1 else it.getLong(1) } } } catch (e: RuntimeException) { }
            chosenOnes += Newer(u, label, contentResolver.getType(u) ?: "application/octet-stream", measured)
        }
        val max = limit(); val well = Weight.comeIn(chosenOnes.map { it.measured }, bulk(), max); val outside = chosenOnes.filterIndexed { n, _ -> !well[n] }
        new += chosenOnes.filterIndexed { n, _ -> well[n] }
        drawAttachments()
        val huge = outside.find { it.measured > max }
        val motivo = if (huge != null) tr("“{0}” pesa {1}: con questa casella gli allegati possono pesare al massimo {2} in tutto.", huge.label, Weight.mega(huge.measured), Weight.mega(max))
        else if (outside.isNotEmpty()) tr("Non c’è più posto per {0}: con questa casella gli allegati possono pesare al massimo {1} in tutto.", outside.joinToString(", ") { "“${it.label}”" }, Weight.mega(max)) else return
        BigFiles(this).propose(outside.map { BigFiles.File(it.uri, it.label, it.kind, it.measured) }, motivo, mailbox().email) { l ->
            linked += l; orphans += l.map { it.id }; putLink(l); drawAttachments()
        }
    }
    /** One line for each file, above the signature. */
    private fun putLink(l: List<BigFiles.Link>) {
        fun h(x: String) = TextUtils.htmlEncode(x)
        for (f in l) caption.call("metti", "<div data-file=\"\"><a href=\"${h(f.url)}\">${h(f.label)}</a> (${h(Weight.mega(f.measured))}, ${h(f.cloudDrive)})</div>")
    }
    private fun removeLink(f: BigFiles.Link) { caption.call("togliLink", f.url); linked -= f; orphans -= f.id; BigFiles.takeAway(applicationContext, f.id) }
    private fun drawAttachments() {
        attachments.removeAllViews()
        fun one(label: String, measured: Long, takeAway: () -> Unit) = attachments.addView(v.row(v.figure(R.drawable.i_attachment, v.col.text2, 18), v.caption(label, 14, rows = 1).apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(10) } }, v.caption(if (measured >= 0) android.text.format.Formatter.formatShortFileSize(this, measured) else "", 12, hue = v.col.muted), v.glyph(R.drawable.i_close, tr("Togli {0}", label)) { takeAway(); drawAttachments() })
            .apply { background = v.rounded(v.col.surface2, 16); setPadding(v.dp(14), 0, v.dp(4), 0); minimumHeight = v.dp(48); layoutParams = spot(above = v.dp(8)) })
        for (x in oldOnes.toList()) one(x.optString("filename"), x.optLong("size", -1)) { oldOnes -= x }
        for (x in new.toList()) one(x.label, x.measured) { new -= x }
        val max = limit(); val withWeight = max >= 0 && attachments.childCount > 0
        for (x in linked.toList()) one(x.label + " · " + x.cloudDrive, x.measured) { removeLink(x) }
        if (withWeight) attachments.addView(v.caption(tr("{0} su {1} al massimo", Weight.mega(bulk()), Weight.mega(max)), 12.5, hue = if (bulk() > max) v.col.danger else v.col.muted).apply { setPadding(v.dp(14), v.dp(8), 0, 0) })
    }

    // ---- salvare e spedire --------------------------------------------------------------------------

    private fun html(): String {
        return caption.html + if (quoted.isNotEmpty() && quotation.isChecked) "<br>$quoted" else ""
    }
    private fun clean(e: EditText) = e.text.toString().trim().trimEnd(',').trim()
    private fun sharedOne() = JSONObject().put("accountId", mailbox().id).put("to", clean(a)).put("cc", clean(cc)).put("bcc", clean(ccn)).put("subject", subjectLine.text.toString()).put("html", html()).put("inReplyTo", answers ?: JSONObject.NULL).put("references", chain)
        .put("replaceDraft", draft ?: JSONObject.NULL).put("answering", answerA ?: JSONObject.NULL)
    private fun uploadingState(sendAction: Boolean, moment: Long? = null) = sharedOne().put("forwardFrom", forwarded?.takeIf { oldOnes.isNotEmpty() }?.let { r -> JSONObject(r.toString()).put("indices", JSONArray(oldOnes.filter { it.str("part") == null }.map { it.getInt("index") })).put("parts", JSONArray(oldOnes.mapNotNull { it.str("part") })) } ?: JSONObject.NULL)
        .put("autosave", saving).apply { if (sendAction) put("undoSeconds", Mail.prefs.optInt("undoSendSeconds", 10)).put("sendAt", moment?.let { java.time.Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
            .apply { Waiting.answerBy(moment ?: (System.currentTimeMillis() + Mail.prefs.optInt("undoSendSeconds", 10) * 1000L), answering.days)?.let { put("awaitUntil", it) } } }
    private fun form(route: String, uploadingState: JSONObject): JSONObject {
        val sep = "posta" + UUID.randomUUID().toString().replace("-", "")
        fun OutputStream.says(s: String) = write(s.toByteArray())
        return Api.openUp(this, "POST", route, "multipart/form-data; boundary=$sep", 180_000) { o ->
            o.says("--$sep\r\nContent-Disposition: form-data; name=\"payload\"\r\n\r\n$uploadingState\r\n")
            for (f in new) {
                val label = f.label.replace(Regex("[\\p{Cntrl}]"), "_").replace("\"", "%22")
                o.says("--$sep\r\nContent-Disposition: form-data; name=\"files\"; filename=\"$label\"\r\nContent-Type: ${f.kind.replace(Regex("[\\r\\n]"), "")}\r\n\r\n")
                (contentResolver.openInputStream(f.uri) ?: throw java.io.IOException(f.label)).use { it.copyTo(o) }
                o.says("\r\n")
            }
            o.says("--$sep--\r\n")
        }.inputStream.use { JSONObject(Net.readFrom(it, 1 shl 20)) }
    }
    /** `quando` null: parte dopo l'attesa scelta nelle impostazioni. */
    private fun send(moment: Long?) { if (ready && !sending) caption.read { leaveNow(moment) } }
    private fun leaveNow(moment: Long?) {
        if (!ready || sending) return
        if (listOf(a, cc, ccn).all { clean(it).isEmpty() }) { notice(tr("Aggiungi almeno un destinatario")); return }
        // With another mailbox chosen, what was fine before may be too much.
        limit().let { if (it >= 0 && bulk() > it) { notice(tr("Gli allegati pesano {0}: con questa casella possono pesare al massimo {1} in tutto.", Weight.mega(bulk()), Weight.mega(it))); return } }
        val via = { trace: Boolean, tellAbout: Boolean ->
            sending = true; turnOn(false); hideKeyboard()
            val file = Weight.withAttachments(oldOnes.size + new.size, bulk()) { t, x -> tr(t, *x) }
            notice(if (file.isEmpty()) tr("Invio…") else tr("Invio…") + " " + file)
            val c = uploadingState(true, moment).put("track", trace).put("trackNotice", tellAbout)
            perform({ form("/api/send", c) }, { e -> sending = false; turnOn(true); slip(e) }) { r ->
                toCompose = false; ready = false
                // First it closes: a notice shown here would go away with this screen, together with its buttons.
                finish()
                val queue = r.optJSONObject("queued")
                if (queue != null) say(if (queue.optBoolean("scheduled")) Weight.joinUp(tr("Parte {0}", When.comeBack(this, instant(queue.str("sendAt")))), file) else file, tr("Annulla"),
                    // A message with a time chosen has its own page for leaving earlier.
                    if (queue.optBoolean("scheduled")) null else tr("Invia ora") to { s: Screen -> s.perform({ Api.text(s, "POST", "/api/outbox/" + Api.q(queue.getString("id")) + "/send-now", timeSpan = 60_000) }) { news(); s.notice(s.tr("Invio…")) } },
                    // Never more than the chosen wait, even if the phone's clock is behind.
                    if (queue.optBoolean("scheduled")) 0 else android.os.SystemClock.elapsedRealtime() + (instant(queue.str("sendAt")) - System.currentTimeMillis()).coerceIn(1000, maxOf(1, Mail.prefs.optInt("undoSendSeconds", 10)) * 1000L)) { s -> s.perform({ Api.obj(s, "POST", "/api/outbox/" + Api.q(queue.getString("id")) + "/cancel") }) { x -> news(); x.optJSONObject("draft")?.let { s.startActivity(Intent(s, Compose::class.java).putExtra("bozza", it.toString())) } ?: s.notice(s.tr("Invio annullato")) } }
                else say(Weight.joinUp(r.str("warning")?.let { tr("Inviato. {0}", it) } ?: tr("Inviato"), file))
                news()
            }
        }
        // Asked every time, if so chosen in the settings and the eye wasn't used: without an answer nothing leaves.
        val question = { if (pixel < 0 && asksPixel()) { hideKeyboard(); pixelQuestion(tr("No, invia e basta"), R.drawable.i_send) { via(it > 0, it == 2) } } else via(pixel > 0, pixel == 2) }
        if (subjectLine.text.isBlank()) ask(tr("Senza oggetto?"), tr("Il messaggio non ha un oggetto."), tr("Invia lo stesso"), perform = question) else question()
    }
    /** An older server doesn't have the choice: it's asked, as before. */
    private fun asksPixel() = Mail.prefs.optBoolean("askTracking", true)
    private fun pixelQuestion(no: String, glyph: Int, then: (Int) -> Unit) = choose(tr("Vuoi sapere se viene aperto?"), listOf(
        Entry(no, glyph, note = tr("Nessun tracciamento.")) { then(0) },
        Entry(tr("Sì, nascosto"), R.drawable.i_eye_off, note = tr("Chi riceve non viene avvisato, ma può scoprirlo.")) { then(1) },
        Entry(tr("Sì, con un avviso"), R.drawable.i_eye, note = tr("Una riga in fondo al messaggio lo dice a chi riceve.")) { then(2) }),
        tr("Chi blocca le immagini non risulta. Nell'Unione Europea di regola serve il consenso di chi riceve."))
    private fun markWait() {
        val yes = answering.days > 0; waits.isSelected = yes; waits.background = v.tap(if (yes) v.rounded(v.col.active, 99) else null, 99)
        waits.imageTintList = android.content.res.ColorStateList.valueOf(if (yes) v.col.accent else v.col.text2)
    }
    private fun markPixel() {
        eye.setImageResource(if (pixel <= 0) R.drawable.i_eye_off else R.drawable.i_eye)
        eye.imageTintList = android.content.res.ColorStateList.valueOf(if (pixel <= 0) v.col.text2 else v.col.accent)
        eye.contentDescription = tr(when (pixel) { 1 -> "Pixel di lettura: acceso, nascosto"; 2 -> "Pixel di lettura: acceso, con avviso"; else -> "Pixel di lettura: spento" })
    }
    /** Mette il messaggio nelle Bozze; gli allegati da lì in poi stanno nella bozza. */
    private fun saveDraft(leave: Boolean) { if (ready && !sending) caption.read { keepDraft(leave) } }
    private fun keepDraft(leave: Boolean) {
        if (!ready || sending) return
        sending = true; turnOn(false); save.text = tr("Salvo…"); val c = uploadingState(false); val doneOne = fingerprint()
        fun ending() { sending = false; turnOn(true); save.text = tr("Salva bozza") }
        perform({ val r = form("/api/drafts", c).optJSONObject("draft"); r to if (r != null && !leave && (new.isNotEmpty() || oldOnes.isNotEmpty())) Api.obj(this, "GET", "/api/message?" + MailRef(r).asked + "&remote=0", timeSpan = 75_000) else null }, { e -> ending(); slip(e) }) { (r, d) ->
            ending(); dropSaving(); news(); orphans.clear()
            if (leave) { ready = false; toCompose = false; finish(); say(tr("Bozza salvata")); return@perform }
            // Il salvataggio automatico di prima è stato buttato: il prossimo è nuovo.
            saving = UUID.randomUUID().toString()
            val same = fingerprint() == doneOne
            if (r != null) draft = r
            if (d != null) { forwarded = r; oldOnes.clear(); oldOnes += d.optJSONArray("attachments").subjects().filter { !it.optBoolean("inline") }; new.clear(); drawAttachments() }
            if (same) before = fingerprint()
            notice(tr("Bozza salvata"))
        }
    }
    private fun fingerprint(html: String = caption.html) = listOf(a, cc, ccn, subjectLine).joinToString("\u0000") { it.text.toString() } + "\u0000" + html + oldOnes.size + "," + new.size + "\u0000" + quotation.isChecked + quoted
    private fun dropSaving() { val c = applicationContext; val id = saving; THREADS.execute { try { Api.text(c, "DELETE", "/api/autosaves/" + Api.q(id)) } catch (e: Exception) { } } }
    // Nobody will get these links: the files must not stay there for nothing.
    private fun leave() { orphans.forEach { BigFiles.takeAway(applicationContext, it) }; dropSaving(); ready = false; toCompose = false; finish() }
    private fun touched() = ready && (fingerprint() != before || intent.getStringExtra("ripresa") != null)
    private fun throwAway() { if (sending) return; if (!touched()) back() else ask(tr("Butta via"), tr("Buttare questo messaggio?"), tr("Butta via"), true, ::leave) }
    override fun back() {
        if (isOpen != null) { closeOriginal(); return }
        if (!sending) caption.read(::askBeforeLeaving)
    }
    private fun askBeforeLeaving(html: String) {
        if (isDestroyed || sending) return
        if (!touched()) { if (ready) leave() else { toCompose = false; finish() }; return }
        choose(tr("Salvare la bozza?"), listOf(Entry(tr("Salva bozza"), R.drawable.i_drafts) { saveDraft(true) }, Entry(tr("Continua a scrivere"), R.drawable.i_write) {}, Entry(tr("Butta via"), R.drawable.i_delete, redOne = true, perform = ::leave)))
    }
    /** Se Android chiude l'app mentre è dietro, ciò che si stava scrivendo è già sul server. */
    override fun onStop() {
        super.onStop()
        if (!ready || sending || fingerprint() == before) return
        val c = applicationContext; val id = saving
        val s = sharedOne().put("forwardFrom", forwarded ?: JSONObject.NULL).put("forwardAttachments", JSONArray(oldOnes)).put("files", JSONArray(new.map { it.label }))
        THREADS.execute { try { Api.text(c, "PUT", "/api/autosaves/" + Api.q(id), s) } catch (e: Exception) { android.util.Log.i("Posta", "salvataggio: $e") } }
    }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); if (ready && fingerprint() != before) b.putString("salvataggio", saving) }
    override fun onDestroy() { if (isFinishing) toCompose = false; if (::helping.isInitialized) helping.stop(); caption.destroy(); super.onDestroy() }
}
