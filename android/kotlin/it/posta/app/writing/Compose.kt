package it.posta.app

import android.content.Intent
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import android.text.*
import android.view.*
import android.widget.*
import java.util.UUID
import org.json.*

/** A message to write: new, reply, forward or resumed draft. */
class Compose : Screen() {
    override val widest
        get() = 840

    private lateinit var from: TextView
    internal lateinit var a: AddressField
    internal lateinit var cc: AddressField
    internal lateinit var ccn: AddressField
    internal lateinit var subjectLine: EditText
    internal lateinit var caption: EditorView
    internal lateinit var attachments: LinearLayout
    private lateinit var rest: LinearLayout
    private lateinit var more: TextView
    internal lateinit var quotation: Remover
    private lateinit var submit: TextView
    private lateinit var clock: ImageButton
    internal lateinit var save: TextView
    internal lateinit var eye: ImageButton
    /**
     * The reading pixel chosen with the button: 0 none, 1 hidden, 2 with a notice; -1 not chosen yet, and then none.
     */
    internal var pixel = -1
    /** Bytes the attachments can weigh in all with each mailbox, once known. An older server doesn't say it. */
    private val limits = HashMap<String, Long>()

    internal fun limit() = if (mailboxes.isEmpty()) -1 else limits[mailbox().id] ?: -1

    internal fun bulk() =
        oldAttachments.sumOf { maxOf(0L, it.optLong("size", 0)) } + new.sumOf { maxOf(0L, it.measured) }

    private fun askLimit() {
        val c = mailbox().id
        if (c !in limits)
            perform({ Api.obj(this, "GET", "/api/send-limit?accountId=" + Api.escape(c)) }, {}) {
                limits[c] = it.optLong("files", -1)
                drawAttachments()
            }
    }

    /** What whoever manages the server has decided will be under the message. */
    private lateinit var office: TextView

    private fun askOffice() {
        office.visibility = View.GONE
        val c = mailbox().id
        if (!Signatures.officeKnown) return
        perform({ Api.obj(this, "GET", "/api/office/mine?accountId=" + Api.escape(c)) }, {}) { r ->
            if (c == mailbox().id)
                Signatures.office(this, r)?.let {
                    office.text = it
                    office.visibility = View.VISIBLE
                }
        }
    }

    private lateinit var bar: Bar
    private lateinit var helping: Helping
    internal lateinit var answering: Ready
    internal lateinit var waits: ImageButton
    private var chosen = 0
    override val noticeSpace
        get() = 74

    private var mailboxes: List<Mailbox> = emptyList()
    /** The original below the reply, as it is. */
    internal var quoted = ""
    /** The original as it will be sent, under what is written, and the page over everything to change it. */
    internal lateinit var view: LinearLayout
    internal lateinit var everything: FrameLayout
    internal lateinit var editOriginal: View
    internal var isOpen: View? = null
    internal var answers: String? = null
    internal var chain = JSONArray()
    internal var answerA: JSONObject? = null
    internal var draft: JSONObject? = null
    internal var forwarded: JSONObject? = null
    internal val oldAttachments = ArrayList<JSONObject>()
    /** What another app wants written. */
    private var typed = ""

    internal class Newer(val uri: Uri, val label: String, val kind: String, val measured: Long)

    internal val new = ArrayList<Newer>()
    /**
     * Files gone to Drive or OneDrive: the message carries their link. The orphans are in no draft and no message sent.
     */
    internal val linked = ArrayList<BigFiles.Link>()
    internal val orphans = HashSet<String>()
    internal var ready = false
    internal var sending = false
    internal var before = ""
    internal var saving = UUID.randomUUID().toString()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        fun mailRow(label: String, x: View, vararg after: View) =
            v.row(
                    v.caption(label, 15, hue = v.col.muted).apply { minWidth = v.dp(66) },
                    x.apply { layoutParams = spot(0, bulk = 1f) },
                    *after,
                )
                .apply { minimumHeight = v.dp(46) }
        from =
            v.caption("", 16, rows = 1).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = v.dp(46)
                contentDescription = tr("Da")
                accessibilityDelegate = Ui.PUSH
                setOnClickListener { chooseMailbox() }
                setCompoundDrawablesRelative(
                    null,
                    null,
                    getDrawable(R.drawable.i_down)!!.mutate().apply {
                        setTint(v.col.text2)
                        setBounds(0, 0, v.dp(17), v.dp(17))
                    },
                    null,
                )
            }
        a = addresses()
        cc = addresses()
        ccn = addresses()
        subjectLine = bare(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        caption =
            EditorView(this).apply {
                onEditorMessage = ::onEditorMessage
                layoutParams = spot(FULL, CORRECT, bulk = 1f)
            }
        rest =
            v.stack(0, mailRow("Cc", cc), v.line(), mailRow(tr("Ccn"), ccn), v.line()).apply { visibility = View.GONE }
        attachments = v.stack(0)
        quotation =
            v.chosen(tr("Aggiungi sotto il messaggio originale"), true) { showOriginal(false) }
                .apply {
                    visibility = View.GONE
                    textSize = 15f
                    setTextColor(v.col.text2)
                }
        view = v.stack(0)
        editOriginal =
            v.button(tr("Modifica il messaggio originale"), false, R.drawable.i_write, tall = 40) { changeOriginal() }
                .apply {
                    visibility = View.GONE
                    layoutParams = spot(CORRECT, above = v.dp(4), below = v.dp(8))
                }
        more =
            v.caption(tr("Cc/Ccn"), 13.5, true, v.col.accent).apply {
                setPadding(v.dp(12), v.dp(12), 0, v.dp(12))
                accessibilityDelegate = Ui.PUSH
                setOnClickListener {
                    rest.visibility = View.VISIBLE
                    visibility = View.GONE
                }
            }
        val heading = v.caption(tr("Nuovo messaggio"), 22, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f) }
        subjectLine.whenChanged { heading.text = it.ifBlank { tr("Nuovo messaggio") } }
        waits =
            v.glyph(R.drawable.i_hourglass, tr("Aspetto risposta"), inner = 19) {
                    if (ready && !sending) answering.wait(::markWait)
                }
                .apply { visibility = View.GONE }
        val head =
            v.row(
                    heading,
                    waits,
                    v.glyph(R.drawable.i_delete, tr("Butta via"), inner = 19) { throwAway() },
                    v.glyph(R.drawable.i_close, tr("Chiudi"), inner = 19) { back() },
                )
                .apply { setPadding(v.dp(20), v.dp(8), v.dp(10), v.dp(4)) }
        office = v.explain("").apply { visibility = View.GONE }
        helping = Helping(this, caption, { mailbox().id }, { answerA })
        answering = Ready(this, caption, { mailbox().id }) { clean(a) to subjectLine.text.toString() }
        bar =
            Bar(this, caption, ::pickPhoto, ::chooseSignature, { if (ready && !sending) helping.start() }) {
                if (ready && !sending) answering.choose()
            }
        val inner =
            v.stack(
                    0,
                    mailRow(tr("Da"), from),
                    v.line(),
                    mailRow(tr("A"), a, more),
                    v.line(),
                    rest,
                    mailRow(tr("Oggetto"), subjectLine),
                    v.line(),
                    bar.view,
                    caption,
                    office,
                    attachments,
                    quotation,
                    editOriginal,
                    view,
                )
                .apply { setPadding(v.dp(20), 0, v.dp(20), v.dp(16)) }
        submit =
            v.button(tr("Invia"), glyph = R.drawable.i_send, tall = 44) { send(null) }
                .apply {
                    background = v.tap(half(true))
                    setPadding(v.dp(16), 0, v.dp(14), 0)
                }
        clock =
            v.glyph(
                    R.drawable.i_calendar_now,
                    tr("Programma l'invio"),
                    android.graphics.Color.WHITE,
                    measured = 44,
                    inner = 18,
                ) {
                    hideKeyboard()
                    Actions.moment(this, tr("Invia")) { send(it) }
                }
                .apply {
                    background = v.tap(half(false))
                    layoutParams = spot(v.dp(42), v.dp(44)).apply { marginStart = v.dp(1) }
                }
        save =
            v.button(tr("Salva bozza"), false, tall = 44) { saveDraft(false) }
                .apply {
                    maxLines = 1
                    setPadding(v.dp(15), 0, v.dp(15), 0)
                    layoutParams = spot(CORRECT).apply { marginStart = v.dp(7) }
                }
        eye =
            v.glyph(R.drawable.i_eye_off, tr("Pixel di lettura: spento"), measured = 44, inner = 19) {
                    hideKeyboard()
                    pixelQuestion(tr("No, senza pixel"), R.drawable.i_eye_off) {
                        pixel = it
                        markPixel()
                    }
                }
                .apply { visibility = View.GONE }
        val footer =
            v.row(
                    submit,
                    clock,
                    save,
                    View(this).apply { layoutParams = spot(0, 1, 1f) },
                    eye,
                    v.glyph(R.drawable.i_attachment, tr("Allega file"), measured = 44, inner = 19) {
                        startActivityForResult(
                            Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("*/*")
                                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
                            1,
                        )
                    },
                )
                .apply { setPadding(v.dp(12), v.dp(7), v.dp(8), v.dp(9)) }
        everything =
            FrameLayout(this).apply {
                addView(
                    v.stack(
                            0,
                            head,
                            ScrollView(this@Compose).apply {
                                isFillViewport = true
                                sideBar(v)
                                layoutParams = spot(FULL, 0, 1f)
                                addView(inner)
                            },
                            footer,
                        )
                        .apply { setBackgroundColor(v.col.sheet.takeIf { !v.col.dark } ?: v.col.bottom) }
                )
            }
        reveal(everything)
        turnOn(false)
        toCompose = true
        b?.getString("salvataggio")?.let { intent.putExtra("ripresa", it) }
        prepare()
    }

    /** The two halves of the send button: now, or later. */
    private fun half(leftSide: Boolean) =
        android.graphics.drawable.GradientDrawable().apply {
            val r = v.dp(22).toFloat()
            setColor(v.col.full)
            cornerRadii =
                if (leftSide) floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r) else floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
        }

    internal fun turnOn(yes: Boolean) {
        for (x in listOf(submit, clock, save)) {
            x.isEnabled = yes
            x.alpha = if (yes) 1f else .55f
        }
    }

    private fun mailboxName(c: Mailbox) =
        c.store.optString("displayName").let { if (it.isBlank()) c.email else "$it <${c.email}>" }

    private fun chooseMailbox() {
        if (mailboxes.size > 1)
            choose(
                tr("Da"),
                mailboxes.mapIndexed { i, c ->
                    Entry(mailboxName(c), chosen = i == chosen) {
                        chosen = i
                        from.text = mailboxName(c)
                        renewSignature()
                        drawAttachments()
                        askLimit()
                        askOffice()
                    }
                },
            )
    }

    private fun bare(kind: Int) =
        EditText(this).apply {
            inputType = kind
            background = null
            textSize = 16f
            setTextColor(v.col.caption)
            setHintTextColor(v.col.muted)
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }

    private fun addresses() =
        AddressField(v, this).apply {
            inputType =
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE
            background = null
            textSize = 16f
            setTextColor(v.col.caption)
            threshold = 2
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setAdapter(
                object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1) {
                    override fun getFilter() =
                        object : Filter() {
                            override fun performFiltering(s: CharSequence?): FilterResults {
                                val l =
                                    if (s.isNullOrBlank()) emptyList()
                                    else
                                        try {
                                            Api.listing(this@Compose, "/api/recipients?q=" + Api.escape(s.trim())).map {
                                                Person(it).whole
                                            }
                                        } catch (e: Exception) {
                                            emptyList()
                                        }
                                return FilterResults().apply {
                                    values = l
                                    count = l.size
                                }
                            }

                            @Suppress("UNCHECKED_CAST")
                            override fun publishResults(s: CharSequence?, r: FilterResults) {
                                clear()
                                addAll(r.values as List<String>)
                                if (r.count > 0) notifyDataSetChanged() else notifyDataSetInvalidated()
                            }
                        }
                }
            )
        }

    /** Reads what is needed from the server, then fills in the fields. */
    private fun prepare() {
        val way = intent.getStringExtra("modo")
        val answered = intent.getStringExtra("a")?.let { MailRef(JSONObject(it)) }
        val old = intent.getStringExtra("bozza")?.let { MailRef(JSONObject(it)) }
        val resumed = intent.getStringExtra("ripresa")
        val here = answered?.let(Mail::cached)
        perform(
            {
                if (Mail.me == null) {
                    val me = Api.obj(this, "GET", "/api/me")
                    THREAD.post { if (Mail.me == null) Mail.me = me }
                }
                val c = Mail.mailboxes.ifEmpty { Api.listing(this, "/api/accounts").map(::Mailbox) }
                // To quote, the one already here as it is; the server is asked only for a message never opened, and for
                // a draft.
                val d =
                    when {
                        resumed != null -> Api.obj(this, "GET", "/api/autosaves/" + Api.escape(resumed))
                        answered != null || old != null ->
                            (here
                                    ?: answered?.let { Mail.kept(this, it) }
                                    ?: Api.obj(
                                        this,
                                        "GET",
                                        "/api/message?" + (answered ?: old)!!.asked + "&remote=0",
                                        timeout = 75_000,
                                    ))
                                .also { d ->
                                    if (d.optBoolean("partial"))
                                        d.str("html")?.let { h ->
                                            d.put(
                                                "html",
                                                Page.toQuote(h, Page.fetched(this, (answered ?: old)!!, d, h)),
                                            )
                                        }
                                }
                        else -> null
                    }
                c to d
            },
            { e ->
                toCompose = false
                finish()
                say(Api.explain(this, e))
            },
        ) { (c, d) ->
            if (c.isEmpty()) {
                toCompose = false
                finish()
                say(tr("Aggiungi una casella di posta per cominciare."))
                return@perform
            }
            mailboxes = c
            val which = d?.str("accountId") ?: intent.getStringExtra("casella") ?: Mail.place.mailbox
            chosen = maxOf(0, c.indexOfFirst { it.id == which })
            from.text = mailboxName(mailbox())
            when {
                resumed != null -> {
                    saving = resumed
                    resumeIt(d!!)
                }
                old != null -> fromDraft(d!!)
                answered != null -> reply(way!!, d!!)
                else -> {
                    intent.getStringExtra("mailto")?.let(::fromAddress)
                    putIn(typed)
                }
            }
            for (x in listOf(a, cc, ccn)) x.shut()
            eye.visibility = View.VISIBLE
            showOriginal(true)
            if (cc.text.isNotEmpty() || ccn.text.isNotEmpty()) {
                rest.visibility = View.VISIBLE
                more.visibility = View.GONE
            }
            drawAttachments()
            askLimit()
            askOffice()
            if (Helping.known) bar.help?.visibility = View.VISIBLE
            if (Waiting.known) {
                bar.ready?.visibility = View.VISIBLE
                waits.visibility = View.VISIBLE
            }
            ready = true
            turnOn(true)
            before = fingerprint()
            perform({ Signatures.load(this) }, {}) { renewSignature() }
            if (a.text.isEmpty()) a.requestFocus() else caption.keyboard()
        }
    }

    internal fun mailbox() = mailboxes[chosen]

    private val replying
        get() = answerA != null || forwarded != null

    /** The text with the mailbox's signature below. */
    internal fun putIn(t: String) =
        caption.start(
            (if (t.isBlank()) "<p><br></p>" else "<p>" + Page.fromText(t) + "</p>") +
                Signatures.under(mailbox().id, replying)
        )

    /**
     * The mailbox changed, or the signatures were read again: changed by hand, it stays. A draft has its own already.
     */
    private fun renewSignature() {
        if (draft == null && intent.getStringExtra("ripresa") == null)
            caption.call("setSignature", Signatures.under(mailbox().id, replying), false)
    }

    private fun chooseSignature() {
        hideKeyboard()
        val l = Signatures.usable(Signatures.all, mailbox().id)
        fun put(x: JSONObject?) =
            caption.call(
                "setSignature",
                if (x == null && !Signatures.known) ""
                else Signatures.block(x, Signatures.using().optBoolean("line", true)),
                true,
            )
        choose(
            tr("Quale firma?"),
            l.map { x ->
                Entry(x.optString("name"), R.drawable.i_signature, note = Signatures.plainText(x)) { put(x) }
            } + Entry(tr("Nessuna firma"), R.drawable.i_close) { put(null) },
            if (l.isEmpty() && Signatures.known) tr("Le firme si fanno nelle impostazioni, in “Firme”.") else null,
        )
    }

    /** What the page of the text says. */
    private fun onEditorMessage(t: String, x: Any?) {
        when (t) {
            // The page writes the same text in its own way, and the signature can arrive later: nobody has touched
            // anything.
            "pronto",
            "firmata" -> {
                if (ready && fingerprint(caption.past) == before) before = fingerprint()
                if (t == "pronto") renewSignature()
            }
            "illeggibile" -> notice(tr("Immagine non leggibile"))
        }
    }

    internal fun List<Person>.asRecipients() = joinToString("") { it.whole + ", " }

    private fun fromAddress(s: String) {
        val m =
            try {
                android.net.MailTo.parse(s)
            } catch (e: RuntimeException) {
                return
            }
        a.setText(m.to?.let { if (it.isBlank()) "" else "$it, " })
        subjectLine.setText(m.subject?.replace(Regex("[\r\n]+"), " "))
        typed = m.body.orEmpty()
        val h = m.headers.mapKeys { it.key.lowercase() }
        cc.setText(h["cc"])
        ccn.setText(h["bcc"])
    }

    // ---- attachments --------------------------------------------------------------------------------

    @Deprecated("")
    override fun onActivityResult(n: Int, outcome: Int, i: Intent?) {
        if (outcome != RESULT_OK || i == null) return
        if (n == 2) {
            i.data?.takeIf { it.scheme == "content" && it.authority != packageName }?.let(::putPhoto)
            return
        }
        if (n != 1) return
        val l = i.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } } ?: listOfNotNull(i.data)
        val picked = ArrayList<Newer>()
        // Only documents chosen by the user: never the app's internal files.
        for (u in l) if (u.scheme == "content" && u.authority != packageName) {
            var label = "allegato"
            var measured = -1L
            try {
                contentResolver
                    .query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use {
                        if (it.moveToFirst()) {
                            label = it.getString(0) ?: label
                            measured = if (it.isNull(1)) -1 else it.getLong(1)
                        }
                    }
            } catch (e: RuntimeException) {}
            picked += Newer(u, label, contentResolver.getType(u) ?: "application/octet-stream", measured)
        }
        val max = limit()
        val well = Weight.comeIn(picked.map { it.measured }, bulk(), max)
        val outside = picked.filterIndexed { n, _ -> !well[n] }
        new += picked.filterIndexed { n, _ -> well[n] }
        drawAttachments()
        val huge = outside.find { it.measured > max }
        val reason =
            if (huge != null)
                tr(
                    "“{0}” pesa {1}: con questa casella gli allegati possono pesare al massimo {2} in tutto.",
                    huge.label,
                    Weight.mega(huge.measured),
                    Weight.mega(max),
                )
            else if (outside.isNotEmpty())
                tr(
                    "Non c’è più posto per {0}: con questa casella gli allegati possono pesare al massimo {1} in tutto.",
                    outside.joinToString(", ") { "“${it.label}”" },
                    Weight.mega(max),
                )
            else return
        BigFiles(this).propose(
            outside.map { BigFiles.File(it.uri, it.label, it.kind, it.measured) },
            reason,
            mailbox().email,
        ) { l ->
            linked += l
            orphans += l.map { it.id }
            putLink(l)
            drawAttachments()
        }
    }

    // ---- saving and sending -------------------------------------------------------------------------

    private fun html(): String {
        return caption.html + if (quoted.isNotEmpty() && quotation.isChecked) "<br>$quoted" else ""
    }

    internal fun clean(e: EditText) = e.text.toString().trim().trimEnd(',').trim()

    internal fun commonFields() =
        JSONObject()
            .put("accountId", mailbox().id)
            .put("to", clean(a))
            .put("cc", clean(cc))
            .put("bcc", clean(ccn))
            .put("subject", subjectLine.text.toString())
            .put("html", html())
            .put("inReplyTo", answers ?: JSONObject.NULL)
            .put("references", chain)
            .put("replaceDraft", draft ?: JSONObject.NULL)
            .put("answering", answerA ?: JSONObject.NULL)

    public override fun back() {
        if (isOpen != null) {
            closeOriginal()
            return
        }
        if (!sending) caption.read(::askBeforeLeaving)
    }

    /** If Android closes the app while it is behind, what was being written is already on the server. */
    override fun onStop() {
        super.onStop()
        if (!ready || sending || fingerprint() == before) return
        val c = applicationContext
        val id = saving
        val s =
            commonFields()
                .put("forwardFrom", forwarded ?: JSONObject.NULL)
                .put("forwardAttachments", JSONArray(oldAttachments))
                .put("files", JSONArray(new.map { it.label }))
        THREADS.execute {
            try {
                Api.text(c, "PUT", "/api/autosaves/" + Api.escape(id), s)
            } catch (e: Exception) {
                android.util.Log.i("Posta", "salvataggio: $e")
            }
        }
    }

    override fun onSaveInstanceState(b: Bundle) {
        super.onSaveInstanceState(b)
        if (ready && fingerprint() != before) b.putString("salvataggio", saving)
    }

    override fun onDestroy() {
        if (isFinishing) toCompose = false
        if (::helping.isInitialized) helping.stop()
        caption.destroy()
        super.onDestroy()
    }
}
