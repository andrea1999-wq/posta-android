package it.posta.app

import android.content.*
import android.net.Uri
import android.os.*
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.*
import android.widget.*
import org.json.*

// The inside of an open message: text, pictures, openings, unsubscribing, links. Part of Conversation.

internal fun Conversation.reload(q: MailRef, place: LinearLayout) {
    Mail.forget(s)
    upload(q, place, null)
}

internal fun Conversation.fill(q: MailRef, place: LinearLayout, d: JSONObject) {
    place.removeAllViews()
    if (q == mailRow?.thread?.last()?.mailRef)
        replyAllButton.visibility = if (toEveryone(d, Mail::own)) View.VISIBLE else View.GONE
    // What we wrote ourselves needs no check.
    if (
        Mail.usage(q.mailbox, q.folder) !in Conversation.MY &&
            !d.optBoolean("draft") &&
            d.people("from").none { Mail.own(it.address) && Mail.usage(q.mailbox, q.folder) == null }
    )
        inspect(q, false)
    fun iconButton(n: String, bare: Boolean = false, f: () -> Unit) =
        v.button(n, false, bare = bare, tall = 40, perform = f)
    d.str("snoozedUntil")?.let { t ->
        place.addView(
            v.note(
                R.drawable.i_alarm,
                tr("Posticipato: torna nella posta in arrivo {0}.", When.returning(s, instant(t))),
                iconButton(tr("Riporta ora")) {
                    mailRow?.let {
                        Actions.bringBack(s, it)
                        finish()
                    }
                },
            )
        )
    }
    val spam = d.optJSONArray("spam").strings()
    if (spam.isNotEmpty()) {
        val push = ArrayList<View>()
        // Opened from a notification, the folder list may not be there yet: it is asked for at the touch.
        val notes = Mail.mailboxes.find { it.id == q.mailbox }?.folders
        fun place(l: List<Folder>) = l.find { it.usage == "junk" }
        fun moveThere(f: Folder) {
            mailRow?.let {
                Actions.moveTo(s, listOf(it), f)
                finish()
            }
        }
        if (notes == null || place(notes) != null)
            push +=
                iconButton(tr("È spam")) {
                    if (notes != null) moveThere(place(notes)!!)
                    else
                        perform({
                            place(
                                Api.listing(s, "/api/folders")
                                    .find { it.optString("accountId") == q.mailbox }
                                    ?.optJSONArray("folders")
                                    .subjects()
                                    .map(::Folder)
                            )
                        }) { f ->
                            if (f != null) moveThere(f) else notice(tr("Questa casella non ha una cartella Spam."))
                        }
                }
        // It stays where it is: the server learns and removes the notice.
        push +=
            iconButton(tr("Non è spam"), true) {
                perform({
                    Api.text(
                        s,
                        "POST",
                        "/api/not-spam",
                        JSONObject().put("messages", org.json.JSONArray().put(q.json())),
                        60_000,
                    )
                }) {
                    Actions.after(s, tr("Fatto: ne terrò conto."), emptyList())
                    reload(q, place)
                }
            }
        place.addView(
            v.note(
                R.drawable.i_spam,
                tr("Sembra spam.") + " " + spam.joinToString(" "),
                *push.toTypedArray(),
                hue = v.col.danger,
            )
        )
    }
    val html = d.str("html")
    val blocked = d.optInt("remoteContentBlocked")
    val domain = d.optJSONObject("senderDomain")
    if (html != null && blocked > 0 && !d.optBoolean("remoteContentLoaded")) {
        val fake = d.str("allowlistSkipped") == "dmarc-fail" && domain != null
        val push = arrayListOf<View>(iconButton(tr("Mostra immagini")) { upload(q, place, true) })
        if (domain != null && !fake)
            push +=
                iconButton(tr("Sempre da {0}", domain.optString("display")), true) {
                    perform({
                        Api.text(
                            s,
                            "POST",
                            "/api/image-domains",
                            JSONObject().put("domain", domain.optString("domain")),
                        )
                    }) {
                        reload(q, place)
                    }
                }
        if (
            !fake &&
                Mail.prefs.has("alwaysShowImages") &&
                !Mail.prefs.optBoolean("alwaysShowImages") &&
                Mail.usage(q.mailbox, q.folder) !in listOf("junk", "trash")
        )
            push +=
                iconButton(tr("Sempre, da tutti"), true) {
                    Preferences.change(s, "alwaysShowImages", true) {
                        reload(q, place)
                        notice(tr("Fatto. Si cambia nelle impostazioni."))
                    }
                }
        place.addView(
            v.note(
                R.drawable.i_no_images,
                if (fake)
                    tr(
                        "Attenzione: il controllo del mittente (DMARC) per {0} è fallito. Immagini bloccate.",
                        domain!!.optString("display"),
                    )
                else tr("Contenuti esterni bloccati ({0}) per proteggere la tua privacy.", blocked),
                *push.toTypedArray(),
            )
        )
    }
    eyes[q]?.let { o ->
        val t = d.optJSONObject("trackers")
        o.visibility = if (t == null) View.GONE else View.VISIBLE
        if (t != null) {
            o.imageTintList =
                android.content.res.ColorStateList.valueOf(if (passes(d, t)) v.col.notification else v.col.text2)
            o.setOnClickListener { pixel(q, place, d, t) }
        }
    }
    d.optJSONObject("reads")?.let { r ->
        val n = r.optInt("opens")
        place.addView(
            v.note(
                if (n > 0) R.drawable.i_eye else R.drawable.i_eye_off,
                openings(r, d.people("to").size + d.people("cc").size + d.people("bcc").size > 1),
            )
        )
    }
    d.str("code")?.let { c ->
        place.addView(
            v.note(
                R.drawable.i_key,
                tr("Codice monouso") + "  " + c,
                iconButton(tr("Copia")) {
                    Store.copySecret(s, c)
                    notice(tr("Copiato"))
                },
            )
        )
    }
    val leaving = d.optJSONObject("unsubscribe")
    if (leaving != null || d.str("category") == "newsletter") {
        val spot = FrameLayout(s).apply { layoutParams = spot() }
        fun putIn(x: View) {
            spot.removeAllViews()
            spot.addView(x, FrameLayout.LayoutParams(FULL, CORRECT).apply { bottomMargin = v.dp(12) })
        }
        fun already() = putIn(v.note(R.drawable.i_done, tr("È una newsletter: ti sei già disiscritto.")))
        if (d.str("unsubscribedAt") != null) already()
        else
            putIn(
                v.note(
                    R.drawable.i_subscriptions,
                    if (d.optBoolean("unsubscribeForged"))
                        tr("È una newsletter, ma il mittente potrebbe essere falso. Disiscriviti solo se lo conosci.")
                    else tr("È una newsletter o una lista."),
                    // Without a way to leave it only says what the message is.
                    *listOfNotNull(
                            leaving?.let { u ->
                                iconButton(
                                    if (u.optString("kind") == "pagina") tr("Disiscriviti sul sito")
                                    else tr("Disiscriviti")
                                ) {
                                    unsubscribe(q, u, d.optBoolean("unsubscribeForged")) {
                                        d.put("unsubscribedAt", java.time.Instant.now().toString())
                                        already()
                                        notice(tr("Richiesta accettata. Può servire qualche giorno perché smettano."))
                                    }
                                }
                            }
                        )
                        .toTypedArray(),
                    iconButton(tr("Non è una newsletter"), true) {
                        d.people("from").firstOrNull()?.let { p ->
                            perform({
                                Api.text(
                                    s,
                                    "POST",
                                    "/api/categories",
                                    JSONObject()
                                        .put("address", p.address)
                                        .put("category", "notification")
                                        .put("message", q.json()),
                                )
                            }) {
                                Screen.news()
                                reload(q, place)
                                notice(tr("Fatto: vale anche per i prossimi messaggi."))
                            }
                        }
                    },
                )
            )
        place.addView(spot)
    }
    d.optJSONObject("pec")?.let { p ->
        val bad = Pec.trouble(p)
        val inside = d.optBoolean("inside")
        place.addView(
            v.note(
                if (bad) R.drawable.i_warning else R.drawable.i_shield,
                Pec.label(p, ::tr),
                *if (!d.has("other")) emptyArray()
                else
                    arrayOf(
                        iconButton(if (inside) tr("Mostra la busta") else tr("Nascondi la busta"), true) {
                            Pec.swapEnvelope(d)
                            fill(q, place, d)
                        }
                    ),
                hue = if (bad) v.col.danger else v.col.accent,
            )
        )
    }
    val attachments = d.optJSONArray("attachments").subjects().filter { !it.optBoolean("inline") }
    val files = Attachments(s, q, ::connection) { checks[q]?.outcome }
    val envelope = if (d.optBoolean("inside")) d.optJSONObject("envelope") else null
    if (envelope == null)
        Invites(s, InviteOrigin.Attached(q) { files.download(it) }, attachments)
            .let {
                place.addView(it.view)
                it.look()
            }
    for (x in files.rows(attachments, d.str("subject"), rootOf = envelope)) place.addView(x)

    val caption = d.str("text")
    fun plain() =
        v.caption("", 16).apply {
            autoLinkMask = Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES
            text = caption ?: ""
            setLinkTextColor(v.col.accent)
            setTextIsSelectable(true)
            setLineSpacing(0f, 1.15f)
            movementMethod = LinkMovementMethod.getInstance()
            layoutParams = spot(above = v.dp(4))
        }
    fun prints(html: () -> String?) =
        listOf(
            Screen.Entry(tr("Stampa"), R.drawable.i_print) { PrintOut.launch(s, d, html(), attachments) },
            Screen.Entry(tr("Esporta in PDF"), R.drawable.i_pdf) {
                PrintOut.launch(s, d, html(), attachments, pdf = true)
            },
        )
    if (html == null) {
        looks[q]?.second?.let { foldIcon ->
            foldIcon.tag = true
            foldIcon.visibility = View.VISIBLE
            foldIcon.setOnClickListener { choose(null, commands() + prints { null }) }
        }
        place.addView(plain())
        return
    }
    val spot = v.stack(0)
    var whole: String = html
    /** Seen against the theme: on white, or on dark. */
    var otherWay = false
    var onlyText = false
    var shownPage: Page? = null
    val css = d.optString("css")
    val graphic = d.str("htmlStyle") == "designed"
    fun reveal() {
        spot.removeAllViews()
        // A designed message takes the whole width; plain text keeps the margins of the rest.
        spot.layoutParams = spot(side = if (graphic && !onlyText) -v.dp(17) else 0)
        if (onlyText) {
            spot.addView(plain())
            return
        }
        val p =
            shownPage
                ?: try {
                    Page(if (otherWay && !v.col.dark) Page.night(s) else s, ::connection).also { shownPage = it }
                } catch (e: RuntimeException) {
                    spot.addView(
                        v.caption(
                            caption
                                ?: tr(
                                    "Su questo telefono manca Android System WebView: non posso mostrare il messaggio."
                                ),
                            16,
                        )
                    )
                    return
                }
        p.reveal(
            whole,
            css,
            graphic,
            if (otherWay && !v.col.dark) Colors(s, alwaysDark = true) else v.col,
            light = otherWay && v.col.dark,
        )
        spot.addView(p, spot())
    }
    looks[q]?.let { (backdrop, foldIcon) ->
        fun mark() {
            val onDark = v.col.dark != otherWay
            backdrop.tag = !onlyText
            backdrop.visibility = if (backdrop.tag == true) View.VISIBLE else View.GONE
            backdrop.setImageResource(if (onDark) R.drawable.i_sun else R.drawable.i_moon)
            (if (onDark) tr("Messaggio su sfondo bianco") else tr("Messaggio su sfondo scuro")).let {
                backdrop.contentDescription = it
                backdrop.tooltipText = it
            }
        }
        // Whether the system may darken a page is decided when the page is made: the other way round needs a new
        // one.
        backdrop.setOnClickListener {
            otherWay = !otherWay
            shownPage?.let {
                spot.removeView(it)
                it.destroy()
            }
            shownPage = null
            mark()
            reveal()
        }
        foldIcon.tag = true
        foldIcon.visibility = View.VISIBLE
        foldIcon.setOnClickListener {
            choose(
                null,
                commands() + prints { if (onlyText) null else whole },
                top =
                    if (caption == null) null
                    else
                        { shut ->
                            v.versions(
                                listOf(
                                    Triple("HTML", tr("Versione HTML"), R.drawable.i_html),
                                    Triple(tr("Testo"), tr("Solo testo"), R.drawable.i_text),
                                ),
                                if (onlyText) 1 else 0,
                            ) {
                                shut()
                                onlyText = it == 1
                                mark()
                                reveal()
                            }
                        },
            )
        }
        mark()
    }
    place.addView(spot)
    reveal()
    if (d.optBoolean("partial"))
        pictures(q, d, html) {
            whole = it
            reveal()
        }
}

/** Whoever wrote knows, or may already know, that the message was opened. */
internal fun Conversation.passes(d: JSONObject, t: JSONObject) =
    t.optJSONArray("passed").strings().isNotEmpty() || !t.optBoolean("blocked") && d.optBoolean("remoteContentLoaded")

/** Who is behind a message's pixels and whom to allow them to, like web/src/reading/components/Pixel.tsx. */
internal fun Conversation.pixel(q: MailRef, place: LinearLayout, d: JSONObject, t: JSONObject) {
    val names = t.optJSONArray("names").strings()
    val past = t.optJSONArray("passed").strings()
    val still = t.optBoolean("blocked")
    val howMany = t.optInt("count")
    fun firstThree(l: List<String>) = l.take(3).joinToString(", ") + if (l.size > 3) "…" else ""
    val sentences =
        listOfNotNull(
            if (howMany == 0) null
            else if (still)
                tr(
                    "Pixel di tracciamento bloccato ({0}): serviva a sapere se e quando apri il messaggio.",
                    firstThree(names),
                )
            else if (d.optBoolean("remoteContentLoaded"))
                tr(
                    "Questo messaggio ha un pixel di tracciamento ({0}): chi l'ha mandato può sapere che l'hai aperto.",
                    firstThree(names),
                )
            else
                tr(
                    "Questo messaggio ha un pixel di tracciamento ({0}): si attiva se mostri le immagini.",
                    firstThree(names),
                ),
            if (past.isEmpty()) null
            else
                tr(
                    "Un pixel di tracciamento è passato ({0}): si è riconosciuto solo dopo averlo caricato, quindi chi l'ha mandato può sapere che hai aperto il messaggio.",
                    firstThree(past),
                ),
        )
    fun permit(who: String, yes: Boolean) =
        perform({
            if (yes) Api.text(s, "POST", "/api/pixel-allowed", JSONObject().put("who", who))
            else Api.text(s, "DELETE", "/api/pixel-allowed/" + Api.escape(who))
        }) {
            reload(q, place)
        }
    val choices = ArrayList<Screen.Entry>()
    if (still && howMany > 0) {
        choices += Screen.Entry(tr("Solo per questo messaggio"), R.drawable.i_done) { upload(q, place, true, true) }
        val who = d.people("from").firstOrNull()?.address
        val domain = d.optJSONObject("senderDomain")
        // A sender that doesn't pass the checks could be someone else: no permissions in their name.
        if (!who.isNullOrBlank() && domain != null && d.str("allowlistSkipped") == null) {
            choices += Screen.Entry(tr("Sempre a {0}", who), R.drawable.i_done) { permit(who, true) }
            choices +=
                Screen.Entry(tr("Sempre a tutto {0}", domain.optString("display")), R.drawable.i_done) {
                    permit(domain.optString("domain"), true)
                }
        }
    }
    t.str("allowedBy")?.let { who ->
        choices += Screen.Entry(tr("Blocca di nuovo {0}", who), R.drawable.i_shield) { permit(who, false) }
    }
    choose(
        tr("Pixel di tracciamento"),
        choices,
        (sentences +
                (names + past).distinct().joinToString(" · ") +
                if (still && howMany > 0) listOf(tr("Lascia che sappia quando apri") + ":") else emptyList())
            .joinToString("\n\n"),
    )
}

internal fun Conversation.openings(r: JSONObject, severalRecipients: Boolean) =
    Reading.openings(s, r, severalRecipients)

/** Of a large message the inner images arrive separately. */
internal fun Conversation.pictures(q: MailRef, d: JSONObject, html: String, done: (String) -> Unit) {
    if (Page.awaited(html, d).isEmpty()) return
    perform({ Page.fetched(s, q, d, html) }) { m -> if (m.isNotEmpty() && !over) done(Page.filled(html, m)) }
}

internal fun Conversation.unsubscribe(q: MailRef, u: JSONObject, forged: Boolean, done: () -> Unit) {
    when (u.optString("kind")) {
        "clic" ->
            s.ask(
                tr("Disiscriviti"),
                if (forged)
                    tr(
                        "Chiedere a {0} di non mandarti più questi messaggi? Il mittente potrebbe essere falso. Se non lo conosci, la richiesta conferma solo che il tuo indirizzo è in uso.",
                        u.optString("host"),
                    )
                else
                    tr(
                        "Chiedere a {0} di non mandarti più questi messaggi? Chi li manda saprà che li hai aperti. Se è spam, meglio di no.",
                        u.optString("host"),
                    ),
                tr("Disiscriviti"),
            ) {
                perform({
                    Api.text(s, "POST", "/api/message/unsubscribe", q.json().put("forged", forged), 60_000)
                }) {
                    done()
                }
            }
        "mail" ->
            s.startActivity(
                Intent(s, Compose::class.java).putExtra("mailto", u.optString("mailto")).putExtra("casella", q.mailbox)
            )
        "pagina" -> connection(Uri.parse(u.optString("url")))
    }
}

/** Links go out to the browser, after saying where they lead. */
internal fun Conversation.connection(u: Uri) {
    val kind = u.scheme?.lowercase()
    if (kind == "mailto") {
        s.startActivity(
            Intent(s, Compose::class.java).putExtra("mailto", u.toString()).putExtra("casella", mailRef.mailbox)
        )
        return
    }
    if (kind != "http" && kind != "https" && kind != "tel") return
    if (kind == "tel") {
        s.openInTheBrowser(u.toString())
        return
    }
    val f = Sheet(s, u.host ?: tr("Apri"))
    f.body.addView(v.caption(u.toString().take(600), 14.5, hue = v.col.text2).apply { setTextIsSelectable(true) })
    f.push(
        v.button(tr("Copia"), false) {
            f.shut()
            s.copyOut(u.toString())
        },
        v.button(tr("Apri")) {
            f.shut()
            s.openInTheBrowser(u.toString())
        },
    )
    f.openUp()
}
