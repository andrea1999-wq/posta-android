package it.posta.app

import android.content.*
import android.net.Uri
import android.os.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.JSONObject

// Reading, writing, filters, downloads and spam. Part of SettingsScreen.

internal fun SettingsScreen.reading() {
    val p = Mail.prefs
    val reload = { Mail.forget(this) }
    boxOf(*switch(tr("Segna come letti i messaggi aperti"), "markReadOnOpen"))
    boxOf(
        v.chosen(tr("Esci dalla mail scorrendo verso destra"), Store.swipeBack(this)) { yes -> Store.swipeBack(this, yes) },
        v.explain(
            tr(
                "Da sinistra verso destra sul messaggio aperto, come il tasto Indietro. Solo su questo dispositivo."
            )
        ),
    )
    boxOf(*browserChoice())
    // A server not updated yet may not have them.
    if (p.has("alwaysShowImages"))
        boxOf(
            *switch(
                tr("Mostra sempre le immagini"),
                "alwaysShowImages",
                tr(
                    "Le immagini esterne si vedono appena apri un messaggio, senza chiedere. Restano bloccate nello spam, nel cestino e quando il mittente sembra falso. Le scarica il server, ma chi scrive può capire che hai aperto il messaggio."
                ),
            ) {
                reload()
                redraw()
            }
        )
    if (p.optBoolean("alwaysShowImages") && p.has("imagesEverywhere"))
        boxOf(
            *switch(
                tr("Per tutte le mail, senza eccezioni"),
                "imagesEverywhere",
                tr(
                    "Anche nello spam, nel cestino e quando il mittente sembra falso. Chi manda spam può capire che il tuo indirizzo è attivo. I pixel di tracciamento restano bloccati, se lo hai scelto qui sotto."
                ),
            ) {
                reload()
                redraw()
            }
        )
    if (!p.optBoolean("alwaysShowImages")) body.addView(domains())
    if (p.has("blockTrackers"))
        boxOf(
            *switch(
                tr("Blocca i pixel di tracciamento degli altri"),
                "blockTrackers",
                tr(
                    "Le immagini invisibili di Amazon, Google, Mailchimp e simili non si scaricano mai, nemmeno quando mostri le immagini o le permetti a un dominio. Il messaggio aperto ti avvisa se ce n'è uno."
                ),
            ) {
                reload()
                redraw()
            }
        )
    if (p.optBoolean("blockTrackers")) body.addView(grants())
    if (Mail.knows("1.25", "0.40")) body.addView(OfflineSettings(this).view)
    downloads()
}

/** Which browser opens the links of the mail: those installed, or as Android decides. On this phone only. */
private fun SettingsScreen.browserChoice(): Array<View> {
    val label = tr("Apri i link delle mail con")
    val browsers = Browsers.installed(this)
    fun current() = Browsers.chosen(this)
    fun name() = browsers.find { it.first == current() }?.second ?: tr("Come decide Android")
    return arrayOf(
        v.labelOf(label),
        v.dropdown(name(), label) { t ->
            choose(
                label,
                (listOf("" to tr("Come decide Android")) + browsers).map { (k, n) ->
                    Screen.Entry(n, chosen = k == current().orEmpty()) {
                        Store.browser(this, k)
                        t.text = name()
                    }
                },
            )
        },
        v.explain(
            tr(
                "Con un browser scelto, i link delle mail si aprono sempre lì, anche quando un'altra app vorrebbe aprirli al suo posto, per esempio quella di un negozio. Solo su questo dispositivo."
            )
        ),
    )
}

internal fun SettingsScreen.writing() {
    val p = Mail.prefs
    if (!Signatures.known) body.addView(signatures())
    val waits =
        (listOf(0, 5, 10, 20, 30, 40, 50, 60, 120, 300, 600) + p.optInt("undoSendSeconds", 10)).distinct().sorted()
    boxOf(
        *choice(tr("Dopo “Invia” aspetta"), "undoSendSeconds", waits.map { it to waitName(it) }),
        v.explain(
            tr(
                "Finché non parte puoi fermare il messaggio con “Annulla” o da “In uscita”. Parte anche se chiudi Posta."
            )
        ),
    )
    if (p.has("askTracking"))
        boxOf(
            *switch(
                tr("“Invia” chiede del pixel di lettura"),
                "askTracking",
                tr(
                    "Se è spento il messaggio parte subito, senza pixel. Per metterlo c’è l’occhio in basso, accanto ad “Allega file”."
                ),
            )
        )
    body.addView(BigFiles(this).settingsBox())
}

internal fun SettingsScreen.filters() {
    val p = Mail.prefs
    boxOf(
        *switch(
            tr("Posta smart"),
            "smartInbox",
            tr(
                "Divide la posta nuova in Persone, Notifiche e Newsletter. Il gruppo di un mittente si corregge dal messaggio aperto."
            ),
        )
    )
    val topicList = v.stack(0)
    body.addView(topicList)
    Categories(this, topicList)
    val ruleList = v.stack(0)
    body.addView(ruleList)
    StarRules(this, ruleList)
    // From the starred list one comes here for the rules.
    for ((which, x0) in listOf("regole" to ruleList, "categorie" to topicList)) if (
        intent.getBooleanExtra(which, false)
    ) {
        intent.removeExtra(which)
        x0.addOnLayoutChangeListener(
            object : View.OnLayoutChangeListener {
                override fun onLayoutChange(
                    x: View,
                    a: Int,
                    b: Int,
                    c: Int,
                    d: Int,
                    e: Int,
                    f: Int,
                    g: Int,
                    h: Int,
                ) {
                    if (d - b > 0) {
                        x.removeOnLayoutChangeListener(this)
                        scrolls.post { scrolls.scrollTo(0, x.top) }
                    }
                }
            }
        )
    }
    if (p.has("spamFilter")) body.addView(spam())
}

/** The "Looks like spam" notice and what the filter has learned. */
/** Where attachments go and which open by themselves: on this phone only. */
internal fun SettingsScreen.downloads() {
    fun change(u: android.net.Uri?) {
        Downloads.place(this, u)
        redraw()
    }
    fun ask() =
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 8)
        } catch (e: android.content.ActivityNotFoundException) {
            notice(tr("Questo telefono non lascia scegliere la cartella."))
        }
    val chosen = Downloads.place(this) != null
    boxOf(
        *listOfNotNull(
                v.labelOf(tr("Salva gli allegati in")),
                v.dropdown(Downloads.placeName(this), tr("Salva gli allegati in")) { ask() },
                if (chosen)
                    v.button(tr("Torna a Download"), false, tall = 42) { change(null) }
                        .apply { layoutParams = spot(CORRECT, above = v.dp(10)) }
                else null,
                v.explain(
                    tr("Solo su questo telefono. “Scarica tutti” ci crea una cartella con l’oggetto della mail.")
                ),
            )
            .toTypedArray()
    )
    boxOf(
        v.chosen(tr("Leggi i PDF dentro Posta"), Store.pdfInside(this)) { Store.pdfInside(this, it) },
        v.explain(
            tr(
                "Spento, un tocco li scarica e si aprono con l’app del telefono. Il lettore si carica solo quando apri un PDF. Solo su questo telefono."
            )
        ),
    )
    fun switch(k: Downloads.Kind, label: String) =
        v.chosen(label, Downloads.canOpen(this, k)) { Downloads.canOpen(this, k, it) }
    boxOf(
        v.labelOf(tr("Apri da soli, appena scaricati")),
        switch(Downloads.Kind.PDF, "PDF"),
        switch(Downloads.Kind.OFFICE, tr("Word, Excel, PowerPoint, Visio e simili")),
        switch(Downloads.Kind.PROGRAMS, tr("Programmi e app")),
        switch(Downloads.Kind.ARCHIVES, tr("Archivi (.zip, .rar e simili)")),
        v.explain(
            tr(
                "Si aprono con l’app predefinita del telefono. Lascia spenti i programmi se non sei sicuro: un allegato può essere pericoloso. Dallo spam non si apre mai niente da solo."
            )
        ),
    )
}

internal fun SettingsScreen.spam(): View {
    val c =
        v.tab(
            *switch(
                tr("Avvisami se un messaggio sembra spam"),
                "spamFilter",
                tr(
                    "Impara da ciò che segni con “È spam” e “Non è spam”. Il messaggio resta in arrivo: decidi tu. Tutto avviene sul tuo server, che non conserva le parole ma solo impronte illeggibili."
                ),
            ) {
                Mail.forget(this)
                redraw()
            }
        )
    if (!Mail.prefs.optBoolean("spamFilter")) return c
    val howMany = v.explain("")
    lateinit var learn: TextView
    lateinit var forget: TextView
    fun reveal(j: JSONObject) {
        val s = j.optInt("spam")
        val b = j.optInt("ham")
        howMany.text =
            (listOf(
                    tr(
                        "Messaggi imparati: {0} di spam, {1} buoni. Per riconoscere le parole ne servono almeno 10 e 10.",
                        s,
                        b,
                    )
                ) + j.optJSONArray("errors").subjects().map { it.optString("error") })
                .joinToString(" ")
        forget.visibility = if (s + b > 0) View.VISIBLE else View.GONE
    }
    fun call(how: String, path: String) {
        learn.isEnabled = false
        forget.isEnabled = false
        learn.text = tr("Un momento…")
        fun ready() {
            learn.isEnabled = true
            forget.isEnabled = true
            learn.text = tr("Impara dalla posta che ho già")
        }
        perform(
            { Api.obj(this, how, path, timeout = 120_000) },
            { e ->
                ready()
                showError(e)
            },
        ) { j ->
            ready()
            reveal(j)
            Mail.forget(this)
        }
    }
    learn =
        v.button(tr("Impara dalla posta che ho già"), false, tall = 42) { call("POST", "/api/spam/learn") }
            .apply { layoutParams = spot(CORRECT, above = v.dp(10)) }
    forget =
        v.button(tr("Dimentica tutto"), false, bare = true, tall = 42) {
                ask(
                    tr("Dimentica tutto"),
                    tr("Dimenticare tutto quello che il filtro ha imparato?"),
                    tr("Dimentica tutto"),
                    true,
                ) {
                    call("DELETE", "/api/spam")
                }
            }
            .apply {
                layoutParams = spot(CORRECT, above = v.dp(4))
                visibility = View.GONE
            }
    c.addView(learn)
    c.addView(forget)
    c.addView(howMany)
    perform({ Api.obj(this, "GET", "/api/spam") }, {}) { reveal(it) }
    return c
}

internal fun SettingsScreen.waitName(n: Int) =
    when {
        n == 0 -> tr("Non aspettare: parte subito")
        n < 60 -> tr("{0} secondi", n)
        n == 60 -> tr("1 minuto")
        else -> tr("{0} minuti", n / 60)
    }
