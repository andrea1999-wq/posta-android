package it.posta.app

import android.graphics.*
import android.text.InputType
import android.text.format.DateFormat
import android.view.*
import android.widget.*
import org.json.*

/** Verifica in due passaggi, passkey, dispositivi, attività e password: come web/src/settings/components/SecuritySettings.tsx. */
internal class Security(private val s: Screen, bodyOf: LinearLayout) {
    private val v = s.v
    private val two = v.tab(); private val passkey = v.tab(); private val devices = v.tab(); private val activity = v.tab()
    private var withCode = false
    init { for (x in listOf(two, passkey, devices, activity)) bodyOf.addView(x); bodyOf.addView(changePassword()); passkey.visibility = View.GONE; readFrom() }
    private fun readFrom() { twoSteps(); keyNames(); linked(); events() }

    private fun heading(c: LinearLayout, t: String, explain: String? = null) { c.removeAllViews(); c.addView(v.labelOf(t)); if (explain != null) c.addView(v.explain(explain).apply { layoutParams = spot(below = v.dp(10)) }) }
    private fun <T> upload(c: LinearLayout, t: String, job: () -> T, done: (T) -> Unit) {
        if (c.childCount == 0) { heading(c, t); c.addView(v.spin()) }
        s.perform(job, { heading(c, t); c.addView(v.caption(Api.explain(s, it), 14, hue = v.col.danger)) }, done)
    }
    private fun entry(heading: String, below: String, redOne: Boolean = false, tick: String? = null, after: View? = null) = v.row(v.stack(0, v.row(v.caption(heading, 15.5, true, if (redOne) v.col.danger else v.col.caption, 2)).apply {
        if (tick != null) addView(v.caption(tick, 12, true, v.col.accent).apply { background = v.rounded(v.col.active, 99); setPadding(v.dp(8), v.dp(2), v.dp(8), v.dp(2)); layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } }) }, v.caption(below, 13, hue = v.col.muted)).apply { layoutParams = spot(0, bulk = 1f) }).apply { if (after != null) addView(after.apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(10) } }) }
    private fun word(label: String, newOne: Boolean = false) = v.inputField(label, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, if (newOne) null else View.AUTOFILL_HINT_PASSWORD).apply { contentDescription = label; layoutParams = spot(below = v.dp(10)) }
    private fun codeOf(label: String, only: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) = v.inputField(label, only).apply { contentDescription = label; layoutParams = spot(below = v.dp(10)) }
    private fun data(t: Long) = When.outlineOf(s, "dMMMyyyy", t)

    // ---- due passaggi ---------------------------------------------------------------------------------

    private fun twoSteps(): Unit = upload(two, s.tr("Verifica in due passaggi"), { Api.obj(s, "GET", "/api/2fa") }) { j ->
        heading(two, s.tr("Verifica in due passaggi")); val yes = j.optBoolean("enabled"); val stay = j.optInt("recoveryCodes"); withCode = yes
        val shade = if (yes) v.col.success else v.col.danger
        two.addView(v.row(v.figure(if (yes) R.drawable.i_shield else R.drawable.i_shield_warning, shade, 21), v.caption((if (yes) s.tr("Attiva. Codici di recupero rimasti: {0}.", stay) else s.tr("Non attiva: chi scopre la password entra nella tua posta.")) + if (yes && stay <= 2) " " + s.tr("Per averne di nuovi disattivala e riattivala.") else "", 14.5).apply { layoutParams = spot(0, bulk = 1f, side = v.dp(12)) },
            v.button(if (yes) s.tr("Disattiva") else s.tr("Attiva"), !yes, tall = 42) { if (yes) turnOff() else turnOn() }).apply { background = v.rounded(v.col.veiled(shade, .1f), 18); setPadding(v.dp(14), v.dp(12), v.dp(12), v.dp(12)) })
    }
    private fun changed() { twoSteps(); linked(); events(); Mail.io?.put("twoFactor", !withCode) }
    private fun turnOn() {
        val f = Sheet(s, s.tr("Verifica in due passaggi")); val p = word(s.tr("La tua password")); f.bodyOf.addView(p)
        f.push(v.button(s.tr("Annulla"), false) { f.shut() }, v.button(s.tr("Continua")) { s.hideKeyboard(); s.perform({ Api.obj(s, "POST", "/api/2fa/setup", JSONObject().put("password", p.text.toString())) }) { if (f.isOpen) frameIt(f, it) } }); f.openUp(); p.requestFocus()
    }
    private fun frameIt(f: Sheet, j: JSONObject) {
        f.emptyOut(); val secret = j.optString("secret")
        f.bodyOf.addView(v.explain(s.tr("Aggiungi Posta alla tua app di verifica (per esempio Aegis), poi scrivi le sei cifre.")).apply { layoutParams = spot(below = v.dp(12)) })
        // Niente QR: su questo stesso telefono non si può inquadrare lo schermo. Si apre l'app, o si copia il codice.
        val u = j.optString("uri"); if (u.startsWith("otpauth://")) f.bodyOf.addView(v.button(s.tr("Apri l'app di verifica"), false, R.drawable.i_phone) { try { s.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) } catch (e: android.content.ActivityNotFoundException) { s.notice(s.tr("Nessuna app di verifica su questo telefono: copia il codice.")) } }.apply { layoutParams = spot(below = v.dp(10)) })
        f.bodyOf.addView(v.explain(s.tr("Oppure copia lì questo codice:")))
        f.bodyOf.addView(v.row(v.caption(secret.chunked(4).joinToString(" "), 14.5).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); layoutParams = spot(0, bulk = 1f) }, v.button(s.tr("Copia"), false, tall = 40) { s.copyOut(secret) }).apply { layoutParams = spot(above = v.dp(6), below = v.dp(14)) })
        val c = codeOf(s.tr("Codice a sei cifre"), InputType.TYPE_CLASS_NUMBER); f.bodyOf.addView(c)
        f.push(v.button(s.tr("Annulla"), false) { f.shut() }, v.button(s.tr("Attiva")) { s.hideKeyboard(); s.perform({ Api.obj(s, "POST", "/api/2fa/enable", JSONObject().put("code", c.text.toString().trim())) }) { r -> withCode = false; changed(); recovery(f, r.optJSONArray("recoveryCodes").strings()) } })
    }
    private fun recovery(f: Sheet, l: List<String>) {
        f.emptyOut(); f.beforeClosing = { s.notice(s.tr("Prima salva i codici, poi tocca “Li ho salvati”.")); true }
        f.bodyOf.addView(v.caption(s.tr("Verifica attiva."), 16, true)); f.bodyOf.addView(v.explain(s.tr("Salva questi codici di recupero fuori da qui: ognuno vale una volta sola, se perdi il telefono. Non li rivedrai più.")).apply { layoutParams = spot(below = v.dp(12)) })
        f.bodyOf.addView(v.caption(l.joinToString("\n"), 16).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); setLineSpacing(0f, 1.25f); background = v.rounded(v.col.surface2, 18); v.dp(16).let { setPadding(it, it, it, it) } })
        f.push(v.button(s.tr("Copia"), false) { s.copyOut(l.joinToString("\n")) }, v.button(s.tr("Li ho salvati")) { f.shut() }); f.inTop()
    }
    private fun turnOff() {
        val f = Sheet(s, s.tr("Verifica in due passaggi")); val p = word(s.tr("La tua password")); val c = codeOf(s.tr("Codice di verifica o di recupero")); f.bodyOf.addView(p); f.bodyOf.addView(c)
        f.push(v.button(s.tr("Annulla"), false) { f.shut() }, v.button(s.tr("Disattiva"), redOne = true) { s.hideKeyboard(); s.perform({ Api.text(s, "POST", "/api/2fa/disable", JSONObject().put("password", p.text.toString()).put("code", c.text.toString().trim())) }) { f.shut(); withCode = true; changed() } }); f.openUp(); p.requestFocus()
    }

    // ---- passkey --------------------------------------------------------------------------------------

    private fun keyNames(): Unit = s.perform({ Api.obj(s, "GET", "/api/passkeys") }, {}) { j ->
        if (!j.optBoolean("available")) return@perform
        passkey.visibility = View.VISIBLE
        heading(passkey, s.tr("Impronta, volto o PIN (passkey)"), s.tr("Entri dal browser senza scrivere la password: con Face ID su iPhone, l'impronta sul telefono, Windows Hello sul PC. Vale anche al posto del codice di verifica."))
        val l = j.optJSONArray("passkeys").subjects()
        if (l.isNotEmpty()) passkey.addView(v.listing(l.map { p -> entry(p.optString("name"), s.tr("creata il {0}", data(instant(p.str("createdAt")))) + " · " + (p.str("lastUsed")?.let { s.tr("usata il {0}", data(instant(it))) } ?: s.tr("mai usata")), after = v.button(s.tr("Togli"), false, tall = 40) {
            s.ask(s.tr("Togli"), s.tr("Togliere la passkey “{0}”?", p.optString("name")), s.tr("Togli"), true) { s.perform({ Api.text(s, "DELETE", "/api/passkeys/" + android.net.Uri.encode(p.optString("id"))) }) { keyNames(); events() } } }) }))
        // La passkey nasce nel browser, dove funziona con qualsiasi server; da lì vale anche per entrare in questa app.
        passkey.addView(v.button(s.tr("Aggiungi questo dispositivo"), false, R.drawable.i_fingerprint, tall = 42) { s.openInTheBrowser(Store.base(s) + "/?settings=sicurezza") }.apply { layoutParams = spot(CORRECT, above = v.dp(4)) })
        passkey.addView(v.explain(s.tr("Si apre Posta nel browser: entra e tocca lo stesso pulsante. Poi da questa app potrai entrare senza password.")))
    }

    // ---- dispositivi e attività -----------------------------------------------------------------------

    private fun linked(): Unit = upload(devices, s.tr("Dispositivi collegati"), { Api.listing(s, "/api/sessions") }) { l ->
        heading(devices, s.tr("Dispositivi collegati"))
        devices.addView(v.listing(l.map { x -> val here = x.optBoolean("current"); entry(label(x.optString("userAgent")), x.optString("ip") + " · " + s.tr("usato {0}", When.shortOne(s, instant(x.str("lastUsed")))), tick = if (here) s.tr("questo") else null, after = if (here) null else v.button(s.tr("Scollega"), false, tall = 40) { s.perform({ Api.text(s, "DELETE", "/api/sessions/" + Api.q(x.optString("id"))) }) { linked(); events() } }) }))
        if (l.count { !it.optBoolean("current") } > 1) devices.addView(v.button(s.tr("Scollega tutti gli altri"), false, redOne = true, tall = 42) { s.perform({ Api.text(s, "POST", "/api/sessions/revoke-others") }) { linked(); events() } }.apply { layoutParams = spot(CORRECT) })
    }
    private fun label(ua: String): String {
        fun c(r: String) = Regex(r).containsMatchIn(ua)
        val b = if (c("\\bPostaApp/")) "App" else if (c("Edg/")) "Edge" else if (c("OPR/")) "Opera" else if (c("Firefox/|FxiOS")) "Firefox" else if (c("Chrome/|CriOS")) "Chrome" else if (c("Safari/")) "Safari" else null
        val o = if (c("Android")) "Android" else if (c("iPhone|iPad")) s.tr("iPhone o iPad") else if (c("Windows")) "Windows" else if (c("Mac OS X")) "Mac" else if (c("Linux")) "Linux" else null
        return if (b != null && o != null) s.tr("{0} su {1}", b, o) else b ?: o ?: s.tr("Dispositivo sconosciuto")
    }
    private fun event(k: String) = when (k) {
        "login" -> s.tr("Accesso con la password"); "passkey-login" -> s.tr("Accesso con passkey"); "app-login" -> s.tr("Accesso dell'app dal browser"); "recovery-login" -> s.tr("Accesso con un codice di recupero"); "registered" -> s.tr("Utente creato"); "wrong-password" -> s.tr("Password sbagliata")
        "wrong-code-once" -> s.tr("Password giusta, codice sbagliato"); "wrong-code" -> s.tr("Password giusta, codice sbagliato più volte"); "login-blocked" -> s.tr("Troppi tentativi: accesso bloccato per un po'"); "password-changed" -> s.tr("Password cambiata"); "sessions-closed" -> s.tr("Altri dispositivi scollegati"); "2fa-on" -> s.tr("Verifica in due passaggi attivata"); "2fa-off" -> s.tr("Verifica in due passaggi disattivata")
        "passkey-added" -> s.tr("Passkey aggiunta"); "passkey-removed" -> s.tr("Passkey tolta"); "assistant-added" -> s.tr("Assistente collegato"); "assistant-removed" -> s.tr("Assistente scollegato"); "reset" -> s.tr("Accesso reimpostato dal server")
        "user-invited" -> s.tr("Invito creato")
        "user-joined" -> s.tr("Un invitato si è iscritto")
        "user-deleted" -> s.tr("Utente eliminato")
        "access-link-made" -> s.tr("Collegamento di rientro creato")
        "access-link" -> s.tr("Chi gestisce il server ha creato un collegamento per farti rientrare")
        "manager-made" -> s.tr("Gestore nominato")
        "manager-removed" -> s.tr("Gestione tolta")
        "manager-on" -> s.tr("Ora gestisci anche tu il server")
        "manager-off" -> s.tr("Non gestisci più il server")
        "owner-given" -> s.tr("Server ceduto")
        "owner-received" -> s.tr("Il server ora è tuo")
        else -> k
    }
    private fun events(everyone: Boolean = false): Unit = upload(activity, s.tr("Attività recente"), { Api.listing(s, "/api/security-events") }) { l ->
        heading(activity, s.tr("Attività recente"), s.tr("Accessi e modifiche alla sicurezza. Se una riga non ti torna, cambia la password: scollega tutti gli altri."))
        if (l.isEmpty()) activity.addView(v.explain(s.tr("Ancora niente.")))
        else activity.addView(v.listing((if (everyone) l else l.take(6)).map { e -> entry(event(e.optString("kind")) + (e.str("detail")?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""), listOfNotNull(When.shortOne(s, instant(e.str("at"))), e.str("userAgent")?.takeIf { it.isNotEmpty() }?.let(::label), e.str("ip")?.takeIf { it.isNotEmpty() }).joinToString(" · "), e.optBoolean("failed")) }))
        if (!everyone && l.size > 6) activity.addView(v.button(s.tr("Mostra tutto"), false, tall = 42) { events(true) }.apply { layoutParams = spot(CORRECT) })
    }

    private fun changePassword(): View {
        val rightNow = word(s.tr("Password attuale")); val newOne = word(s.tr("Password nuova (almeno {0} caratteri)", 8), true); val again = word(s.tr("Ripeti la password nuova"), true)
        return v.tab(v.labelOf(s.tr("Cambia password")), rightNow, newOne, again, v.button(s.tr("Cambia password"), false) {
            if (newOne.text.toString() != again.text.toString()) s.notice(s.tr("Le due password nuove non coincidono"))
            else { s.hideKeyboard(); s.perform({ Api.text(s, "PUT", "/api/password", JSONObject().put("current", rightNow.text.toString()).put("next", newOne.text.toString())) }) { for (x in listOf(rightNow, newOne, again)) x.setText(""); readFrom(); s.notice(s.tr("Password cambiata. Gli altri dispositivi, gli assistenti e le passkey sono stati scollegati.")) } }
        }.apply { layoutParams = spot(CORRECT) })
    }
}

/** Gli assistenti (Claude e altri) che possono usare Posta, ognuno con i suoi permessi: come web/src/settings/components/AssistantSettings.tsx. */
internal class Assistants(private val s: Screen, private val bodyOf: LinearLayout) {
    private val v = s.v
    private val grants = listOf(Triple("mail:read", s.tr("Leggere la posta"), null), Triple("mail:organize", s.tr("Riordinarla"), s.tr("segna, archivia, sposta, cestina; mai elimina per sempre")), Triple("mail:draft", s.tr("Preparare bozze"), s.tr("le rileggi e le spedisci tu")),
        Triple("mail:send", s.tr("Spedire da solo"), s.tr("ricevi un avviso e hai un minuto per fermarlo")), Triple("calendar:read", s.tr("Leggere i calendari"), null), Triple("calendar:write", s.tr("Creare e cambiare eventi"), null))
    private val who = v.tab(); private val doneAll = v.tab().apply { visibility = View.GONE }
    init {
        bodyOf.addView(v.explain(s.tr("Un assistente come Claude può leggere la tua posta e i calendari, solo con i permessi che scegli tu. Quello che legge arriva a chi lo gestisce: per Claude, ad Anthropic.")).apply { layoutParams = spot(side = v.dp(8), below = v.dp(12)) })
        if (Mail.prefs.has("assistantDirect")) bodyOf.addView(v.tab(v.chosen(s.tr("Risposta diretta"), Mail.prefs.optBoolean("assistantDirect")) { Preferences.change(s, "assistantDirect", it) },
            v.explain(s.tr("Il testo che chiedi all'assistente finisce subito nel messaggio, senza ripassare dalla sua chat; con “Annulla” torna il tuo. Spenta, Posta te lo propone e decidi tu. Non parte mai niente da solo."))))
        bodyOf.addView(who); bodyOf.addView(doneAll); who.addView(v.spin()); readFrom()
    }
    private fun label(id: String) = Mail.mailboxes.find { it.id == id }?.label ?: s.tr("casella tolta")
    private fun readFrom() {
        s.perform({ Api.obj(s, "GET", "/api/assistants") }, { who.removeAllViews(); who.addView(v.caption(Api.explain(s, it), 14, hue = v.col.danger)) }) { j ->
            who.removeAllViews(); val url = j.optString("url")
            for ((i, t) in j.optJSONArray("tokens").subjects().withIndex()) {
                if (i > 0) who.addView(v.line().apply { layoutParams = spot(FULL, 1, above = v.dp(12), below = v.dp(12)) })
                val expires = t.str("expiresAt")?.let(::instant); val mailboxes = t.optJSONArray("accounts")
                who.addView(v.caption(t.optString("name"), 16.5, true)); who.addView(v.explain(t.optJSONArray("scopes").strings().mapNotNull { k -> grants.find { it.first == k }?.second }.joinToString(" · ")))
                who.addView(v.explain(listOf(mailboxes?.strings()?.joinToString(", ", transform = ::label) ?: s.tr("Tutte le caselle"), if (expires == null) s.tr("senza scadenza") else if (expires < System.currentTimeMillis()) s.tr("scaduta") else s.tr("scade il {0}", When.outlineOf(s, "dMMMyyyy", expires)),
                    t.str("lastUsed")?.let { s.tr("usata {0} da {1}", When.shortOne(s, instant(it)), t.optString("lastIp")) } ?: s.tr("mai usata")).joinToString(" · ")))
                who.addView(v.button(s.tr("Scollega"), false, redOne = true, tall = 40) { s.ask(s.tr("Scollega"), s.tr("Scollegare {0}?", t.optString("name")), s.tr("Scollega"), true) { s.perform({ Api.text(s, "DELETE", "/api/assistants/" + Api.q(t.optString("id"))) }) { readFrom() } } }.apply { layoutParams = spot(CORRECT, above = v.dp(10)) })
            }
            who.addView(v.button(s.tr("Collega un assistente"), glyph = R.drawable.i_assistant) { newer(url) }.apply { layoutParams = spot(CORRECT, above = if (who.childCount > 0) v.dp(16) else 0) })
        }
        s.perform({ Api.listing(s, "/api/assistants/activity") }, {}) { register(it, false) }
    }
    private fun newer(url: String) {
        val f = Sheet(s, s.tr("Collega un assistente"), whole = true); val chosenOnes = linkedSetOf("mail:read", "mail:draft", "calendar:read"); val mailboxes = Mail.mailboxes.mapTo(LinkedHashSet()) { it.id }; var all = true; var days: Int? = 90
        val label = v.inputField("", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS).apply { setText("Claude"); isSingleLine = true; contentDescription = s.tr("Nome") }
        val warned = v.caption(s.tr("Attenzione: una mail scritta apposta può provare a dare ordini all'assistente. Con questo permesso potrebbe spedire a tuo nome. Le bozze sono più sicure."), 14, hue = v.col.danger).apply { visibility = View.GONE }
        f.bodyOf.addView(v.tab(v.labelOf(s.tr("Nome")), label))
        f.bodyOf.addView(v.tab(v.labelOf(s.tr("Può"))).apply { for ((k, n, note) in grants) { addView(v.chosen(n, k in chosenOnes) { yes -> if (yes) chosenOnes += k else chosenOnes -= k; if (k == "mail:send") warned.visibility = if (yes) View.VISIBLE else View.GONE }); if (note != null) addView(v.explain(note).apply { layoutParams = spot(below = v.dp(6)) }) }; addView(warned) })
        if (Mail.mailboxes.size > 1) f.bodyOf.addView(v.tab(v.labelOf(s.tr("Caselle"))).apply {
            val una = v.stack(0).apply { visibility = View.GONE }; for (c in Mail.mailboxes) una.addView(v.chosen(c.label, true) { yes -> if (yes) mailboxes += c.id else mailboxes -= c.id })
            addView(v.chosen(s.tr("Tutte, anche quelle che aggiungerai"), true) { all = it; una.visibility = if (it) View.GONE else View.VISIBLE }); addView(una) })
        val durate = listOf(30 to s.tr("30 giorni"), 90 to s.tr("3 mesi"), 365 to s.tr("Un anno"), null to s.tr("Senza scadenza"))
        f.bodyOf.addView(v.tab(v.labelOf(s.tr("Vale per")), v.dropdown(durate[1].second, s.tr("Vale per")) { t -> s.choose(s.tr("Vale per"), durate.map { (g, n) -> Screen.Entry(n, chosen = g == days) { days = g; t.text = n } }) }))
        val p = v.inputField(s.tr("La tua password di Posta"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, View.AUTOFILL_HINT_PASSWORD).apply { contentDescription = s.tr("La tua password di Posta") }; f.bodyOf.addView(v.tab(p))
        f.push(v.button(s.tr("Annulla"), false) { f.shut() }, v.button(s.tr("Crea la chiave")) {
            if (chosenOnes.isEmpty() || !all && mailboxes.isEmpty()) { s.notice(s.tr("Scegli almeno un permesso e una casella.")); return@button }
            s.hideKeyboard()
            val j = JSONObject().put("name", label.text.toString().trim()).put("scopes", JSONArray(chosenOnes.toList())).put("accounts", if (all) JSONObject.NULL else JSONArray(mailboxes.toList())).put("days", days ?: JSONObject.NULL).put("password", p.text.toString())
            s.perform({ Api.obj(s, "POST", "/api/assistants", j) }) { r -> readFrom(); keyName(f, r.optString("token"), url) }
        }); f.openUp()
    }
    private fun keyName(f: Sheet, ticket: String, url: String) {
        f.emptyOut(); f.inTop(); f.beforeClosing = { s.notice(s.tr("Prima copia la chiave, poi tocca “L'ho copiata”.")); true }
        fun copyOut(t: String) = v.row(v.caption(t, 14.5).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); layoutParams = spot(0, bulk = 1f) }, v.button(s.tr("Copia"), false, tall = 40) { s.copyOut(t) }.apply { layoutParams = spot(CORRECT).apply { marginStart = v.dp(8) } }).apply { layoutParams = spot(below = v.dp(12)) }
        f.bodyOf.addView(v.tab(v.caption(s.tr("Fatto. Copia la chiave adesso: non la rivedrai più."), 16, true).apply { layoutParams = spot(below = v.dp(10)) }, copyOut(ticket), v.labelOf(s.tr("Indirizzo")), copyOut(url),
            v.explain(s.tr("Su claude.ai: Connettori, «Aggiungi connettore personalizzato», incolla l'indirizzo e scegli «API key» con la chiave. Se non c'è, scegli «No sign-in» e fra le «Request headers» metti {0} con valore {1}, uno spazio e la chiave.", "Authorization", "Bearer"))))
        f.push(v.button(s.tr("L'ho copiata")) { f.shut() })
    }
    private fun register(l: List<JSONObject>, everyone: Boolean) {
        doneAll.removeAllViews(); doneAll.visibility = if (l.isEmpty()) View.GONE else View.VISIBLE; if (l.isEmpty()) return
        doneAll.addView(v.labelOf(s.tr("Che cosa hanno fatto")))
        doneAll.addView(v.listing((if (everyone) l else l.take(8)).map { e -> v.stack(0, v.caption(descrivi(e) + if (e.optInt("times") > 1) " " + s.tr("({0} volte)", e.optInt("times")) else "", 15, hue = if (e.optBoolean("failed")) v.col.danger else v.col.caption), v.caption(listOfNotNull(e.str("assistant"), e.str("mailbox")?.takeIf { it.isNotEmpty() }, When.shortOne(s, instant(e.str("at")))).joinToString(" · "), 13, hue = v.col.muted)) }))
        if (!everyone && l.size > 8) doneAll.addView(v.button(s.tr("Mostra tutto"), false, tall = 42) { register(l, true) }.apply { layoutParams = spot(CORRECT) })
    }
    /** Una riga del registro in parole: "Ha archiviato 3 messaggi". */
    private fun descrivi(e: JSONObject): String {
        val no = e.optBoolean("failed"); val what = e.optString("detail"); val deed = what.substringBefore(':'); val n = what.substringAfter(':', "")
        fun d(yes: String, tried: String) = if (no) tried else yes
        return when (val k = e.optString("tool")) {
            "list_mailboxes" -> d(s.tr("Ha guardato l'elenco delle caselle"), s.tr("Ha provato a guardare l'elenco delle caselle, senza riuscirci")); "search_messages" -> d(s.tr("Ha cercato messaggi"), s.tr("Ha provato a cercare messaggi, senza riuscirci"))
            "read_message" -> d(s.tr("Ha letto un messaggio"), s.tr("Ha provato a leggere un messaggio, senza riuscirci")); "check_message" -> d(s.tr("Ha controllato un messaggio"), s.tr("Ha provato a controllare un messaggio, senza riuscirci"))
            "update_messages" -> if (no) s.tr("Ha provato a riordinare messaggi, senza riuscirci") else reordering(deed, n)
            "create_draft" -> d(s.tr("Ha preparato una bozza"), s.tr("Ha provato a preparare una bozza, senza riuscirci"))
            "get_writing_request" -> d(s.tr("Ha letto che cosa gli chiedevi di scrivere"), s.tr("Ha provato a leggere che cosa gli chiedevi di scrivere, senza riuscirci"))
            "answer_writing_request" -> d(s.tr("Ti ha consegnato un testo"), s.tr("Ha provato a consegnarti un testo, senza riuscirci"))
            "send_message" -> d(if (what.isEmpty()) s.tr("Ha messo in uscita un messaggio") else s.tr("Ha messo in uscita un messaggio per {0}", what), s.tr("Ha provato a spedire un messaggio, senza riuscirci"))
            "list_calendars" -> d(s.tr("Ha guardato l'elenco dei calendari"), s.tr("Ha provato a guardare l'elenco dei calendari, senza riuscirci")); "list_events" -> d(s.tr("Ha letto gli eventi"), s.tr("Ha provato a leggere gli eventi, senza riuscirci"))
            "create_event" -> d(s.tr("Ha creato un evento"), s.tr("Ha provato a creare un evento, senza riuscirci")); "update_event" -> d(s.tr("Ha cambiato un evento"), s.tr("Ha provato a cambiare un evento, senza riuscirci")); "delete_event" -> d(s.tr("Ha eliminato un evento"), s.tr("Ha provato a eliminare un evento, senza riuscirci"))
            else -> d(k, s.tr("Ha provato a usare {0}, senza riuscirci", k))
        }
    }
    private fun reordering(deed: String, n: String) = when (deed) {
        "mark_read" -> if (n == "1") s.tr("Ha segnato letto un messaggio") else s.tr("Ha segnato letti {0} messaggi", n); "mark_unread" -> if (n == "1") s.tr("Ha segnato da leggere un messaggio") else s.tr("Ha segnato da leggere {0} messaggi", n)
        "star" -> if (n == "1") s.tr("Ha contrassegnato un messaggio") else s.tr("Ha contrassegnato {0} messaggi", n); "unstar" -> if (n == "1") s.tr("Ha tolto il contrassegno a un messaggio") else s.tr("Ha tolto il contrassegno a {0} messaggi", n)
        "archive" -> if (n == "1") s.tr("Ha archiviato un messaggio") else s.tr("Ha archiviato {0} messaggi", n); "trash" -> if (n == "1") s.tr("Ha messo nel cestino un messaggio") else s.tr("Ha messo nel cestino {0} messaggi", n)
        "move" -> if (n == "1") s.tr("Ha spostato un messaggio") else s.tr("Ha spostato {0} messaggi", n); else -> s.tr("Ha riordinato messaggi")
    }
}
