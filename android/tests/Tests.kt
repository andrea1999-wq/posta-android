package it.posta.app

import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.system.exitProcess

/** Le prove che non hanno bisogno di un telefono. Argomenti: la cartella del codice e, se c'è, un server con la sua impronta. */
private var n = 0
private fun ok(b: Boolean, s: String) { n++; if (!b) { println("NO: $s"); exitProcess(1) } }

private fun network(a: List<String>) {
    for ((x, y) in listOf("posta.example.com" to "https://posta.example.com", " https://10.0.0.1:8443/x?y#z " to "https://10.0.0.1:8443", "HTTPS://Posta.Example.com:443/" to "https://posta.example.com", "" to null, "http://x.it" to null, "file:///etc/passwd" to null, "javascript:alert(1)" to null, "https://a:b@x.it" to null, "https://" to null, "https://x.it:99999" to null))
        ok(Net.address(x) == y, "$x -> ${Net.address(x)}")
    val b = "https://10.0.0.1:8443"
    ok(Net.ours("$b/api", b), "nostro")
    for (s in listOf("https://10.0.0.1/", "https://10.0.0.1:8443@evil.it/", "https://10.0.0.1:8443.evil.it/", "http://10.0.0.1:8443/", "about:blank", "blob:$b/x", null)) ok(!Net.ours(s, b), "non nostro $s")
    for (s in listOf("//evil.it", "/\\evil.it", "https://x", null, "javascript:1")) ok(Net.route(s) == null, "percorso $s")
    ok(Net.route("/x?y") == "/x?y", "percorso buono")
    val e = ArrayList<String>()
    Net.events(": vivo\n\nevent: pronto\ndata: 12\n\nid: 3\nevent:avviso\ndata: {\"id\":1,\ndata: \"x\":2}\n\nevent: tronco\n".byteInputStream(), object : Net.Listening { override fun alive() {}; override fun event(label: String, store: String) { e += "$label=$store" } })
    ok(e.toString() == "[pronto=12, avviso={\"id\":1,\"x\":2}]", e.toString())
    if (a.size > 1) {
        val r = Net.tryOut(a[0], null); ok(!r.ok && r.mistake == null && r.fingerprint == a[1], "impronta ${r.fingerprint} / ${r.mistake}")
        ok(Net.tryOut(a[0], r.keyName).ok, "con chiave"); val c = Net.tryOut(a[0], "AAAA"); ok(!c.ok && "cambiato" in c.mistake!!, "chiave diversa ${c.mistake}")
        ok("non risponde" in Net.tryOut("https://127.0.0.1:1", null).mistake!!, "spento")
    }
}
private fun parcel() {
    val k = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair(); val pub = Base64.getEncoder().encodeToString(k.public.encoded)
    val bodyOf = "{\"versione\":\"1.0.0\"}\n"
    val signature = Signature.getInstance("SHA256withECDSA").run { initSign(k.private); update(bodyOf.toByteArray()); Base64.getEncoder().encodeToString(sign()) }
    ok(UpdatePackage.verified("$signature\n$bodyOf".toByteArray(), pub) == bodyOf, "firma buona")
    for (x in listOf("$signature\n$bodyOf ", "AAAA\n$bodyOf", bodyOf, "", "\n$bodyOf")) ok(UpdatePackage.verified(x.toByteArray(), pub) == null, "da rifiutare: $x")
    val s = "a".repeat(64)
    ok(UpdatePackage("1.10.0", "Posta-1.10.0.apk", s, 9).good("1.9.9"), "più nuova")
    ok(UpdatePackage("1.0", "Posta-1.0.apk", s, 9).good("0.22.6") && UpdatePackage("1.1", "Posta-1.1.apk", s, 9).good("1.0") && !UpdatePackage("1.0", "x.apk", s, 9).good("1.0.0"), "versioni con due numeri")
    for (p in listOf(UpdatePackage("1.9.9", "x.apk", s, 9), UpdatePackage("1.9.8", "x.apk", s, 9), UpdatePackage("2.0.0", "../x.apk", s, 9), UpdatePackage("2.0.0", "x.apk", "zz", 9), UpdatePackage("2.0.0", "x.apk", s, 0), UpdatePackage("2", "x.apk", s, 9), UpdatePackage("2.0.0", null, null, 9))) ok(!p.good("1.9.9"), "da rifiutare ${p.version} ${p.file}")
    ok(!UpdatePackage("2.0.0", "x.apk", s, 9).good("boh"), "versione attuale strana")
    val day = 24 * 3600_000L
    ok(UpdatePackage.toPropose("1.10", null, 0, day) && UpdatePackage.toPropose("1.10", "1.9", day, day) && !UpdatePackage.toPropose("1.10", "1.10", day, day + 5) && UpdatePackage.toPropose("1.10", "1.10", day, 2 * day) && UpdatePackage.toPropose("1.10", "1.10", day, 5), "versione rimandata: di nuovo dopo un giorno")
    ok(UpdatePackage("1.10", "Posta-1.10.apk", s, 9).good("1.9"), "1.10 viene dopo 1.9")
    for (t in listOf("anna/posta", " https://github.com/anna/posta/ ", "github.com/anna/posta.git", "https://github.com/anna/posta/releases", "https://www.github.com/anna/posta/releases/latest")) ok(UpdatePackage.repo(t) == "anna/posta", "repo da: $t")
    for (t in listOf("", "anna", "http://github.com/anna/posta", "https://evil.example/anna/posta", "https://github.com.evil.example/a/b", "anna/..", "anna/posta/altro", "anna/po sta", "anna@github.com/a/b", "github.com/anna")) ok(UpdatePackage.repo(t) == null, "non è una repo: $t")
    ok(UpdatePackage.withToken(java.net.URL("https://api.github.com/repos/a/b")), "token all'API")
    for (t in listOf("http://api.github.com/x", "https://github.com/x", "https://api.github.com.evil.example/x", "https://api.github.com:8443/x", "https://a@api.github.com/x", "https://release-assets.githubusercontent.com/x")) ok(!UpdatePackage.withToken(java.net.URL(t)), "token mai a: $t")
}
private fun conversations() {
    fun m(uid: Long, id: String?, subjectLine: String, folder: String = "INBOX", mailbox: String = "a", answers: String? = null, quotedOnes: List<String> = emptyList(), from: String = "anna@example.com", label: String = "", read: Boolean = true) =
        Message(MailRef(mailbox, folder, uid, "1"), id, answers, quotedOnes, subjectLine, listOf(Person(label, from)), emptyList(), uid * 1000, "", read, false, false, false, "notification")
    ok(Conversations.baseSubject("Re: [lista] AW:  Ciao   Mondo ") == "ciao mondo", "oggetto")
    val l = listOf(m(9, "<9>", "Re: Cena", answers = "<5>", read = false), m(8, "<8>", "Altro"), m(5, "<5>", "Cena"))
    val r = Conversations.groupUp(l, listOf(m(7, "<7>", "Re: Cena", "Sent", quotedOnes = listOf("<5>"), from = "io@example.com"), m(3, "<3>", "Slegato", "Sent")))
    ok(r.map { x -> x.thread.map { it.mailRef.uid } } == listOf(listOf(5L, 7L, 9L), listOf(8L)), "gruppi ${r.map { x -> x.thread.map { it.mailRef.uid } }}")
    ok(r[0].members.map { it.mailRef.uid }.toSet() == setOf(5L, 9L) && !r[0].isRead && r[0].cluster == "person" && r[1].cluster == "notification", "membri e gruppo")
    ok(Conversations.groupUp(listOf(m(2, "<x>", "Cena"), m(1, "<x>", "Cena", mailbox = "b")), emptyList()).size == 2, "mai fra caselle diverse")
    ok(Conversations.groupUp(listOf(m(2, "<y>", "Altra cosa", answers = "<x>"), m(1, "<x>", "Cena")), emptyList()).size == 2, "oggetto diverso")
    ok(Conversations.groupUp(l, emptyList(), false).size == 3, "bozze separate")
    val own = { s: String -> s == "io@example.com" }
    ok(Conversations.who(r[0].thread, own, "io") == "anna, io", "chi: " + Conversations.who(r[0].thread, own, "io"))
    ok(Conversations.who(listOf(m(1, null, "", label = "Anna Rossi")), own, "io") == "Anna Rossi", "una sola")
    ok(Person("Rossi, \"Anna\"", "a@example.com").whole == "\"Rossi, Anna\" <a@example.com>", "destinatario")
    ok(Store.cookie(listOf("altro=1; Path=/", "__Host-posta=abc; Path=/; HttpOnly")) == "__Host-posta=abc" && Store.cookie(listOf("__Host-posta=; Max-Age=0")) == null && Store.cookie(null) == null, "biscotto")
}
/** Who may do what to whom, and the bars: as the server and the web page. */
private fun users() {
    fun a(mine: String, role: String, me: Boolean = false) = UserRules.actions(mine, role, me).joinToString(" ")
    ok(a("owner", "user") == "limits manager owner reset delete" && a("owner", "manager") == a("owner", "user") && a("owner", "owner", true) == "", "il proprietario")
    ok(a("manager", "user") == "limits reset delete" && a("manager", "manager") == "" && a("manager", "owner") == "" && a("manager", "manager", true) == "", "un gestore")
    ok(UserRules.used("cache", 13_002_342) == 12.4 && UserRules.used("sends", 7) == 7.0, "spazio in MB")
    ok(UserRules.percent(4.0, 5) == 80 && UserRules.percent(9.0, 5) == 100 && UserRules.percent(0.0, 5) == 0 && UserRules.percent(9.0, 0) == null, "quanto è pieno")
    ok(UserRules.left(0, 100, 25) == .75f && UserRules.left(0, 100, 900) == 0f && UserRules.left(50, 100, 0) == 1f && UserRules.left(5, 5, 5) == 0f, "quanto resta a un invito")
    ok(UserRules.starting("sends", null, 0, 30) == 30L && UserRules.starting("accounts", null) == 5L && UserRules.starting("cache") == 50L && UserRules.most("accounts") == 50L, "da dove si parte")
}
/** The sections of the settings are those of the web page, with the same colours. */
private fun sections(site: String?) {
    val l = Sections.ALL
    ok(l.map { it.id }.toSet().size == l.size && l.map { it.hue }.toSet().size == l.size, "sezioni diverse fra loro")
    ok(Sections.way(0, 4) == 1 && Sections.way(8, 1) == -1 && Sections.at("risposte") == 5 && Sections.at("filtri") == 6 && Sections.at("calendario") == 8 && Sections.at("utenti") == 12 && Sections.at("accessi") == 13, "verso e posto delle sezioni")
    ok(Sections.mix(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), .5f) == 0xFF808080.toInt() && Sections.mix(0xFF123456.toInt(), 0, 1f) == 0xFF123456.toInt(), "colori mescolati")
    ok(Turning.way(-5f) == 1 && Turning.way(5f) == -1 && Turning.way(0f) == 0, "spingere a sinistra porta avanti")
    ok(Turning.sideways(-3f, 2f, 8f) == null && Turning.sideways(-30f, 4f, 8f) == true && Turning.sideways(10f, 9f, 8f) == null && Turning.sideways(5f, 20f, 8f) == false && Turning.sideways(-20f, 20f, 8f) == false, "di lato solo se è proprio di lato")
    ok(Turning.done(-.4f, 0f) == 1 && Turning.done(.4f, 0f) == -1 && Turning.done(-.2f, 0f) == 0 && Turning.done(-.1f, -900f) == 1 && Turning.done(-.6f, 900f) == 0 && Turning.done(0f, 0f) == 0, "si cambia se spinta abbastanza o in fretta")
    if (site == null) return
    val there = Regex("id: '(\\w+)', nome: tr`([^`]+)`, che: tr`[^`]+`, colore: '#(\\w{6})'").findAll(site).map { it.groupValues.drop(1) }.toList()
    ok(there == l.map { listOf(it.id, it.label, "%06x".format(it.hue and 0xFFFFFF)) }, "sezioni come nel sito: $there")
}
/** Ogni testo dell'app è tradotto, niente avanza e i segnaposto tornano. */
private fun texts(folder: String) {
    fun spots(s: String) = Regex("\\{\\d\\}").findAll(s).map { it.value }.sorted().toList()
    val everyone = HashSet<String>()
    for (t in Texts.ALL) { ok(t.size == 3 && everyone.add(t[0]), "riga doppia o incompleta: ${t[0]}"); for (x in t) ok(x.isNotBlank() && spots(x) == spots(t[0]), "${t[0]} -> $x") }
    val codeOf = File(folder).walk().filter { it.name.endsWith(".kt") && !it.name.startsWith("Texts") }.associate { it.name to it.readText() }
    // `t`: the words as a function, where there is no screen.
    val p = Regex("(?:\\btr\\(|\\bt\\(|\\bof\\((?:c|a|this), |mistake = |failure = |said = )\"((?:[^\"\\\\]|\\\\.)*)\"")
    for ((f, s) in codeOf) for (m in p.findAll(s)) { val k = m.groupValues[1].replace("\\\"", "\""); ok(k in everyone, "da tradurre in $f: $k") }
    for (x in Sections.ALL) for (k in listOf(x.label, x.about)) ok(k in everyone, "sezione da tradurre: $k")
    for (k in everyone) ok(codeOf.values.any { "\"" + k.replace("\"", "\\\"") + "\"" in it }, "non serve più: $k")
    ok(Texts.inThe("de", "Scarico {0}…", "{0}\$1.pdf") == "Lade {0}\$1.pdf herunter…", "i valori non si rileggono")
    ok(Texts.inThe("it", "Scarico {0}…", "x") == "Scarico x…" && Texts.inThe("fr", "Chiudi") == "Chiudi", "italiano")
    ok(Texts.inThe("it", "Risposte§pronte") == "Risposte" && Texts.inThe("de", "Risposte§pronte") == "Vorlagen", "il contesto non si legge")
}
/** I servizi di posta sono gli stessi dell'interfaccia web. */
private fun providers(ts: String) {
    val l = Providers.everyone { it }; val rows = Regex("""id: '(\w+)', nome: (?:'([^']*)'|tr`([^`]*)`)""").findAll(ts).toList()
    ok(l.map { it.id } == rows.map { it.groupValues[1] }, "servizi: ${l.map { it.id }} / ${rows.map { it.groupValues[1] }}")
    l.forEachIndexed { i, f ->
        val m = rows[i]; val t = ts.substring(m.range.first, rows.getOrNull(i + 1)?.range?.first ?: ts.indexOf("const M365")); ok(f.label == m.groupValues[2] + m.groupValues[3], f.label)
        fun server(k: String) = Regex("""$k: (tls|starttls)\('([^']+)', (\d+)\)""").find(t)?.destructured?.let { (x, h, p) -> "$h:$p:$x" }
        for ((k, x) in listOf("imap" to f.imap, "smtp" to f.smtp)) ok(server(k) == x?.run { "$host:$bring:$tls" }, "${f.id} $k ${server(k)}")
        val domains = if ("domini: YAHOO" in t) yahoo(ts) else Regex("""'([^']+)'""").findAll(t.substringAfter("domini: [").substringBefore("]")).map { it.groupValues[1] }.toList(); ok(domains == f.domains, "${f.id} domini")
        for ((k, x) in listOf("principale: true" to f.firstOne, "appendSent: true" to f.copyOut, "perApp: true" to f.forApp, "senzaDominio: true" to f.withoutDomain, "chiuso: " to (f.closed != null), "nota: " to (f.note != null))) ok((k in t) == x, "${f.id} $k")
        ok(Regex("""oauth: '(\w+)'""").find(t)?.groupValues?.get(1) == f.site && Regex("""link: '([^']+)'""").find(t)?.groupValues?.get(1) == f.link, "${f.id} sito o link")
    }
    ok(Providers.fromServer(l, "smtp.office365.com")?.id == "m365" && Providers.fromServer(l, "imap.gmail.com")?.id == "gmail" && Providers.fromServer(l, "x.example.com") == null, "dal server")
    ok(Providers.of(l, "a@Libero.it ")?.id == "libero" && Providers.of(l, "libero.it") == null, "dall'indirizzo")
}
/** YAHOO is built from pieces: the full names, then the countries of each ending. */
private fun yahoo(ts: String): List<String> {
    val y = ts.substringAfter("YAHOO = [").substringBefore("\n];"); fun names(s: String) = Regex("""'([^']+)'""").findAll(s).map { it.groupValues[1] }.toList()
    return names(y.substringBefore("...[")) + Regex("""\.\.\.\[([^\]]*)\]\.map\(\(p\) => `([^$]*)\$""").findAll(y).flatMap { m -> names(m.groupValues[1]).map { m.groupValues[2] + it } }
}
private fun calendar() {
    val m = Days.monthOf(java.time.LocalDate.of(2026, 12, 26)); ok(m.first().toString() == "2026-11-30" && m.last().toString() == "2027-01-03" && m.size == 35, "mese $m")
    val g = java.time.LocalDate.of(2026, 12, 26); val x = EventForm.newer("c", g, g.atTime(23, 40)); ok(x.atFrom.hour == 23 && x.toward == g.plusDays(1) && x.atA.hour == 0, "ultima ora")
    val y = x.copy(heading = "x").withStart(g.plusDays(2), java.time.LocalTime.of(8, 30)); ok(y.toward == g.plusDays(2) && y.atA.toString() == "09:30" && y.mistake(null) == null, "durata")
    ok(x.mistake(null) != null && y.copy(toward = g).mistake(null) != null && y.copy(repeatOf = "daily", untilTo = g).mistake(null) != null, "errori")
}
private fun themes() {
    ok(Themes.ALL.keys.toList() == listOf("light", "white", "sepia", "dark", "amoled", "gray", "darcula", "dracula", "nord"), "temi ${Themes.ALL.keys}")
    ok(Themes.night("sepia") == false && Themes.night("nord") == true && Themes.night("system") == null && Themes.night(null) == null, "chiari e scuri")
    // I colori sono pieni, e nel riquadro del suo tema il testo si legge.
    for ((k, t) in Themes.ALL) {
        ok(t.palette.values.all { it ushr 24 == 0xFFL }, "$k trasparente")
        val s = t.palette["superficie"] ?: continue; val x = t.palette["testo"] ?: if (t.night) 0xFFFFFFFF else 0xFF000000
        fun lightLevel(c: Long) = listOf(16 to .2126, 8 to .7152, 0 to .0722).sumOf { (d, p) -> val y = ((c shr d) and 255) / 255.0; p * if (y <= .03928) y / 12.92 else Math.pow((y + .055) / 1.055, 2.4) }
        val (a, b) = listOf(lightLevel(s), lightLevel(x)).sortedDescending(); ok((a + .05) / (b + .05) >= 7, "$k si legge male")
    }
}
private fun sentEPixel() {
    ok(Mail.atLeast("0.40", "0.40") && Mail.atLeast("0.41", "0.40") && !Mail.atLeast("0.39", "0.40"), "il server dice solo i primi due numeri")
    ok(listOf("0.40", "0.41", "1.26", "1.28.0", "1.29", "2.0").all { Mail.has(it, "1.26", "0.40") } && listOf("0.39", "1.25", "1.0", "", "x").none { Mail.has(it, "1.26", "0.40") }, "esporta e importa con tutti e due i server")
    ok(Mail.atLeast("0.22.5", "0.22.5") && Mail.atLeast("0.23.0", "0.22.5") && Mail.atLeast("1.0", "0.22.5") && listOf("0.22.4", "0.9.9", "", "x").none { Mail.atLeast(it, "0.22.5") }, "bozze unite solo con un server che le conosce")
    for ((q, usage) in listOf(Where.SENT to "sent", Where.SPAM to "junk", Where.TRASH to "trash", Where.DRAFTS to "drafts", Where.STARS to "flagged")) ok(Where(null, q).let { it.singleOne && it.usage == usage } && !Where("c", q).singleOne, "di tutte le caselle: $q")
    ok(Where().run { !singleOne && usage == "inbox" } && !Where(null, "\\Altro").singleOne, "la posta in arrivo di tutte")
    ok(Page.withoutDark("@media (prefers-color-scheme: dark) { p { color: white } } @media screen and ( Prefers-Color-Scheme:light ) { a { } }") == "@media (max-width: 0px) { p { color: white } } @media screen and (min-width: 0px) { a { } }", "tema scuro della mail su foglio chiaro")
    ok(Page.withoutDark(":root { color-scheme: light dark; margin: 0 } a { Color-Scheme:dark }") == ":root {  margin: 0 } a { }", "la mail non dichiara di saper fare il tema scuro")
    ok(Page.withoutNotice("<p>Ciao</p><p style=\"x\" class=\"posta-avviso\">Questo messaggio dice se lo apri.</p><p class=\"altro\">resta</p>") == "<p>Ciao</p><p class=\"altro\">resta</p>", "avviso del pixel")
}
/** What the reply buttons, the interface size and "Do not disturb" decide. */
private fun picks() {
    fun p(vararg x: String) = x.map { Person("", it) }
    val own = { x: String -> x.lowercase() in setOf("io@example.com", "io2@example.com") }
    ok(!toEveryone(p("a@example.com"), p(), p("Io@example.com"), own) && !toEveryone(p("a@example.com"), p(), p("io@example.com", "io2@example.com", "A@example.com"), own), "un solo indirizzo, i miei non contano")
    ok(toEveryone(p("a@example.com"), p(), p("io@example.com", "b@example.com"), own) && toEveryone(p("a@example.com"), p("b@example.com"), p("lista@example.com"), own), "più di un indirizzo")
    ok(!toEveryone(p("io@example.com"), p("io@example.com"), p("a@example.com"), own) && toEveryone(p("io@example.com"), p(), p("a@example.com", "b@example.com"), own) && !toEveryone(p("no-reply@example.com"), p("aiuto@example.com"), p(), own), "scritte da me, o con un altro indirizzo per rispondere")
    ok(Page.whereQuote("<p>Ciao</p><p>---------- Messaggio inoltrato ----------<br>Da: a</p><div>x</div>") == 11 && Page.whereQuote("<p>Ciao</p><blockquote type=\"cite\">x</blockquote>") == 11 && Page.whereQuote("<p>Ciao ---------- a tutti</p>") == -1, "una bozza inoltrata ritrova l'originale")
    val spots = "<p>a</p><img data-posta-part=\"2\" alt=\"x\"><img data-posta-part=\"3\"><img src=\"data:image/png;base64,BB\">"
    val quoting = Page.toQuote(spots, mapOf("2" to "data:image/png;base64,AA"))
    ok(quoting.contains("src=\"data:image/png;base64,AA\"") && quoting.contains("base64,BB") && Regex("<img").findAll(quoting).count() == 2 && !quoting.contains("posta-part"), "da citare restano le foto arrivate: $quoting")
    ok(Page.placeholder("<p><br></p> &nbsp;") && !Page.placeholder("<p>x</p>") && !Page.placeholder("<img alt=x>"), "originale cancellato tutto")
    ok(listOf(80, 100, 130).all { Store.rightOne(it) == it } && listOf(0, 79, 131, -5).all { Store.rightOne(it) == 100 } && (Store.ZOOM_MAX - Store.ZOOM_MIN) % Store.ZOOM_PACE == 0 && (100 - Store.ZOOM_MIN) % Store.ZOOM_PACE == 0, "dimensione dell'interfaccia")
    ok(Notices.lacks(false, false, false) == null && Notices.lacks(true, false, true) == null && Notices.lacks(true, true, true) == null && Notices.lacks(true, false, false) == "permesso" && Notices.lacks(true, true, false) == "canale", "che cosa manca per il Non disturbare")
    ok(Sounds.channelOf(null) == Notices.MAIL && Sounds.channelOf("") == Notices.MAIL && Sounds.channelOf("nuovo") == Notices.MAIL && Sounds.channelOf("bell") == "posta-bell" && Sounds.channelOf("none") == "posta-none", "il canale di ogni suono")
}
/** Mailbox colours: the suggested one is never already taken, and is far from the others. */
private fun tints(util: String?) {
    ok(Tints.COLORS.size == 24 && Tints.COLORS.toSet().size == 24 && Tints.COLORS.all(Tints::isValid), "24 tonalità diverse")
    ok(Tints.suggest(emptyList()) == Tints.COLORS[0] && Tints.suggest(listOf("rosso", "")) == Tints.COLORS[0], "senza altre caselle, il primo")
    val used = ArrayList<String>()
    repeat(8) { val c = Tints.suggest(used); ok(used.none { Tints.distance(it, c) < Tints.SIMILAR }, "$c somiglia a uno di $used"); used += c }
    ok(Tints.distance("#3b82f6", "#3B82F6") == 0.0 && Tints.distance("#3b82f6", "#3b82f0") < Tints.SIMILAR && Tints.distance("#000000", "#ffffff") in .99..1.01, "distanze")
    ok(!Tints.isValid("#12345") && !Tints.isValid("blu") && !Tints.isValid("#12345g"), "colori non validi")
    if (util != null) ok(Regex("'(#[0-9a-f]{6})'").findAll(util.substringAfter("ACCOUNT_COLORS").substringBefore("]")).map { it.groupValues[1] }.toList() == Tints.COLORS, "colori diversi dal sito")
}
private fun signIns() {
    ok(Notices.mailMessage("/?open=a-1.7.42")?.let { it.mailbox == "a-1" && it.folder == "INBOX" && it.validity == "7" && it.uid == 42L } == true, "messaggio dell'avviso")
    for (x in listOf("/", "/?settings=sicurezza", "/?outbox=1", "/?open=a.7", "/?open=a.7.x", "https://x/?open=a.7.4")) ok(Notices.mailMessage(x) == null, "avviso senza messaggio: $x")
    ok(Attachments.eMessage("Inoltro.EML", "") && Attachments.eMessage("x", "message/rfc822") && !Attachments.eMessage("conto.pdf", "application/pdf"), "allegati che sono messaggi")
    ok(Attachments.blockedIn(listOf("b.doc"), listOf("a.pdf", "b.doc")) == listOf("b.doc") && Attachments.blockedIn(listOf("b.doc"), listOf("a.pdf")).isEmpty() && Attachments.blockedIn(null, listOf("b.doc")).isEmpty(), "allegati bloccati dall'antivirus")
    val kinds = mapOf("a.PDF" to Downloads.Kind.PDF, "conto.docx" to Downloads.Kind.OFFICE, "disegno.vsdx" to Downloads.Kind.OFFICE, "x.pdf.apk" to Downloads.Kind.PROGRAMS, "x.exe. " to Downloads.Kind.PROGRAMS, "foto.rar" to Downloads.Kind.ARCHIVES, "foto.jpg" to null, "senza" to null)
    for ((x, y) in kinds) ok(Downloads.kindOf(x, "application/octet-stream") == y, "$x è ${Downloads.kindOf(x, "")}")
    ok(Downloads.kindOf("x.pdf", "application/vnd.android.package-archive") == Downloads.Kind.PROGRAMS && Downloads.kindOf("senza", "application/pdf") == Downloads.Kind.PDF, "tipo dichiarato")
    ok(Downloads.variant("a.pdf", "application/octet-stream") == "application/pdf" && Downloads.variant("a.txt", "") == "application/octet-stream", "tipo da aprire")
    ok(Downloads.Kind.values().filter { it.byDefault } == listOf(Downloads.Kind.PDF), "di serie si aprono da soli solo i PDF")
    for ((x, y) in listOf("Re: Conto 12/2026 " to "Re Conto 12 2026", "../../x" to "x", "  ... " to "Allegati", null to "Allegati", "a\tb\n<c>|?*" to "a b c", "Fine." to "Fine")) ok(Downloads.folderName(x) == y, "cartella $x -> ${Downloads.folderName(x)}")
    ok(Downloads.folderName("è".repeat(59) + "😀😀").let { it.length == 59 && !Character.isHighSurrogate(it.last()) }, "cartella lunga")
    ok(Downloads.fileName("../a\u202Efdp.exe") == "_a_fdp.exe" && Downloads.fileName("") == "allegato" && Downloads.fileName("x".repeat(300) + ".pdf").let { it.length == 114 && it.endsWith(".pdf") }, "nomi dei file")
    ok(Downloads.written("primary:Documenti/Posta") == "Documenti/Posta" && Downloads.written("primary:") == "primary", "nome della cartella scelta")
    ok(Weight.comeIn(listOf(6, 6, 1, -1), 12, 20) == listOf(true, false, true, true) && Weight.comeIn(listOf(30, 4), 0, 25) == listOf(false, true) && Weight.comeIn(listOf(900), 0, -1) == listOf(true), "peso degli allegati")
    ok((0..2).map { n -> Weight.joinUp("Parte", Weight.withAttachments(n, 1048576) { t, x -> x.foldIndexed(t) { i, s, y -> s.replace("{$i}", y.toString()) }.replace(",", ".") }) } == listOf("Parte", "Parte · con 1 allegato (1.0 MB)", "Parte · con 2 allegati (1.0 MB)"), "partenza con allegati")
    // Big files in pieces: it goes on from where the server says, tries again if the network drops, stops when told.
    fun uploadingState(still: () -> Boolean = { false }, one: (Int, Long, Int) -> Uploading.Point): Pair<List<Pair<Long, Int>>, String> {
        val l = ArrayList<Pair<Long, Int>>()
        return l to try { Uploading.submit(25, 10, still, {}, {}, IllegalStateException("blocco")) { from, n -> l += from to n; one(l.size, from, n) } } catch (e: Exception) { e.javaClass.simpleName + (e.message ?: "") }
    }
    val well = { from: Long, n: Int -> Uploading.Point(from + n, if (from + n == 25L) "link" else null) }
    ok(uploadingState { _, from, n -> well(from, n) } == listOf(0L to 10, 10L to 10, 20L to 5) to "link", "file grande a pezzi")
    ok(uploadingState { k, from, n -> if (k == 2) throw java.io.IOException() else if (k == 3) Uploading.Point(14, null) else well(from, n) } == listOf(0L to 10, 10L to 10, 10L to 10, 14L to 10, 24L to 1) to "link", "file grande dopo una caduta")
    ok(uploadingState { _, _, _ -> throw Api.Failure("spazio", 502, false, false) } == listOf(0L to 10) to "Failurespazio", "file grande rifiutato")
    ok(uploadingState { _, _, _ -> throw java.io.IOException("rete") }.first.size == 6 && uploadingState { _, _, _ -> Uploading.Point(0, null) }.second.endsWith("blocco"), "file grande: non insiste per sempre")
    var via = false; ok(uploadingState({ via }) { _, from, n -> via = true; well(from, n) } == listOf(0L to 10) to "Stopped", "file grande fermato")
    ok(Where().singleInbox && !Where("a").singleInbox && listOf(Where.SPAM, Where.TRASH, Where.STARS).none { Where(folder = it).singleInbox || Where(folder = it).usage == "inbox" } && Where().usage == "inbox", "posta in arrivo di tutte le caselle")
    // Recipients: commas in names don't divide, and each row stands by itself.
    val writtenAll = "\"Rossi, Anna\" <anna@example.com>, bruno@example.com; Carla"
    "a@example.com, b@example.com,".let { s ->
        ok(Addresses.toClose(s, listOf(0..14)).map { s.substring(it.first, it.last) } == listOf("b@example.com"), "un indirizzo scritto dopo un riquadro ha il suo")
        ok(Addresses.toClose(s, listOf(0..14, 15..28)).isEmpty() && Addresses.toClose(s, emptyList()).size == 2, "un riquadro non si fa due volte")
    }
    ok(Pulling.down(2f, 3f, 8f) == null && Pulling.down(3f, 20f, 8f) == true && Pulling.down(20f, 20f, 8f) == false && Pulling.down(0f, -20f, 8f) == false, "un riquadro si prende solo verso il basso")
    ok(!Pulling.closes(100f, 700f, 0f) && Pulling.closes(230f, 700f, 0f) && Pulling.closes(40f, 700f, 1f) && !Pulling.closes(10f, 700f, 3f) && !Pulling.closes(400f, 700f, -1f), "un riquadro si chiude se tirato abbastanza o in fretta")
    ok(Addresses.finishedAll(writtenAll).map { writtenAll.substring(it.first, it.last).trim() } == listOf("\"Rossi, Anna\" <anna@example.com>", "bruno@example.com"), "destinatari finiti")
    ok(listOf("anna@example.com ", "Anna Rossi <anna@example.com> ").all(Addresses::closedBySpace) && listOf("anna@example.com", "Anna ", "Anna Rossi ", "anna@ ", " ", "").none(Addresses::closedBySpace), "spazio dopo un indirizzo")
    Addresses.readFrom("\"Rossi, Anna\" <anna@example.com>").let { ok(it.label == "Rossi, Anna" && it.address == "anna@example.com" && Addresses.isValid(it.address) && !Addresses.isValid("bruno"), "destinatario letto") }
    ok(Addresses.rows(listOf(Person("Anna", "anna@example.com")), emptyList(), listOf(Person("", "b@example.com"), Person("", "c@example.com")), listOf(Person("", "d@example.com"))) { it } == listOf("Da" to listOf("Anna <anna@example.com>"), "A" to listOf("(nascosti)"), "Cc" to listOf("b@example.com", "c@example.com"), "Ccn" to listOf("d@example.com")), "A, Cc e Ccn divisi")
    ok(PrintOut.label("Re: conto 3/2026 \"finale\"?") == "Re conto 3 2026 finale" && PrintOut.label(" ") == "Posta", "nome del PDF")
    PrintOut.head("Conto <b>", listOf("Da:" to "Anna & C. <anna@example.com>")).let { ok("Conto &lt;b&gt;" in it && "Anna &amp; C. &lt;anna@example.com&gt;" in it && "Cc:" !in it, "testa della stampa") }
    fun part(ms: Long) = SendWait.departure(ms) { t, x -> t.replace("{0}", x.toString()) }
    ok(part(14_200) == "Parte fra 15 secondi" && part(600) == "Parte fra 1 secondo" && part(125_000) == "Parte fra 2:05 minuti", "conto alla rovescia dell'invio")
    // The menu pulled in with the finger: sideways only, in the right direction, and a flick is enough.
    ok(Drawer.headingTo(5f, 2f, 16, false) == null && Drawer.headingTo(40f, 6f, 16, false) == true && Drawer.headingTo(-40f, 6f, 16, false) == false && Drawer.headingTo(10f, 40f, 16, false) == false, "menu: apre solo verso destra")
    ok(Drawer.headingTo(-40f, 6f, 16, true) == true && Drawer.headingTo(40f, 6f, 16, true) == false, "menu: chiude solo verso sinistra")
    ok(Notices.silent(160_000, true) && !Notices.silent(160_000, false) && !Notices.silent(100_000, true) && Notices.silent(300_000, false), "avvisi: quando rifare il collegamento")
    ok(Motion.lasting(1f, false) == 280L && Motion.lasting(-1f, false) == 280L && Motion.lasting(.5f, true) == 160L && Motion.lasting(0f, true) == 140L, "menu: quanto dura lo scorrimento")
    ok(Drawer.stays(.6f, 0f) && !Drawer.stays(.4f, 0f) && Drawer.stays(.1f, 900f) && !Drawer.stays(.9f, -900f), "menu: resta aperto o no")
    ok(Motion.arrivals(listOf(3, 2, 1), listOf(5, 4, 3, 2, 1, 0)) == setOf(5, 4) && Motion.arrivals(listOf(3, 2), listOf(3, 2, 1)).isEmpty() && Motion.arrivals(listOf(3), (20 downTo 3).toList()).isEmpty() && Motion.arrivals(emptyList(), listOf(1)).isEmpty(), "righe appena arrivate")
    // The categories: what the menu shows, how they are asked for and how many are to read.
    val themes = listOf(Topic("bills", "Bollette", true, 3, 2), Topic("travel", "Viaggi", true, 0, 0), Topic("abc", "Casa", false, 0, 0))
    ok(Topic.visibleOnes(themes).map { it.id } == listOf("bills", "abc"), "categorie nel menu")
    ok(Topic.visibleOnes(themes.map { it.copy(hidden = it.id == "bills") }).map { it.id } == listOf("abc"), "una categoria nascosta resta fuori dal menu")
    themes.map { it.copy(everyone = 0, new = 0) }.let { emptyOnes ->
        ok(Topic.renew(themes, emptyOnes, true) == themes && Topic.renew(themes, emptyOnes, false) == emptyOnes && Topic.renew(emptyList(), emptyOnes, true) == emptyOnes, "mentre il server prepara restano gli ultimi numeri")
    }
    ok(themes[0].glyph == R.drawable.i_receipt && themes[2].glyph == R.drawable.i_group, "icona della categoria")
    Where(folder = Where.TOPIC + "bills").let { ok(it.topic == "bills" && it.together && !it.singleOne && !it.singleInbox && it.usage == "topic", "elenco di una categoria") }
    ok(Where().singleInbox && !Where().together && Where("a").topic == null && Where(folder = Where.SPAM).together, "gli altri elenchi")
    Mail.topics = themes; Mail.stars = 4
    ok(Mail.unreadOnly(Where(folder = Where.TOPIC + "bills")) == 2 && Mail.unreadOnly(Where(folder = Where.STARS)) == 4 && Mail.unreadOnly(Where(folder = Where.SENT)) == 0, "quante da leggere, anche nelle contrassegnate")
    Mail.topics = emptyList(); Mail.stars = 0
    ok(Motion.vanished(listOf(3, 2, 1), listOf(3, 1)) == setOf(2) && Motion.vanished(listOf(1), emptyList()) == setOf(1) && Motion.vanished((1..50).toList(), listOf(99)).isEmpty() && Motion.vanished(listOf(2), listOf(3, 2)).isEmpty(), "righe appena sparite")
    ok(Api.unreachable(Api.Failure("HTTP 502", 502)) && Api.unreachable(java.net.ConnectException()) && Api.unreachable(java.net.SocketTimeoutException()), "server che non risponde")
    ok(!Api.unreachable(Api.Failure("La casella non risponde", 502)) && !Api.unreachable(Api.Failure("HTTP 500", 500)) && !Api.unreachable(Api.GoneOut()) && !Api.unreachable(javax.net.ssl.SSLException("x")), "gli errori che il server spiega restano")
    // A touched recipient shows the address the name was hiding, and the name again.
    for (q in listOf("da:anna@example.com", "da: anna@example.com", "fattura FROM:anna@example.com luce", "von : anna@example.com")) ok(MailFilter.FROM.amount(q) == "anna@example.com", "filtro $q")
    for (q in listOf("Re: ciao", "agenda:x", "da:", "https://example.com")) ok(MailFilter.FROM.amount(q) == null, "non un filtro: $q")
    ok(MailFilter.SUBJECT.amount("betreff: \"due parole\"") == "due parole" && MailFilter.ATTACHMENTS.amount("hat:anhang") != null && MailFilter.NOT_READ.amount("è:nonletto") != null && MailFilter.STAR.amount("è:nonletto") == null, "filtri nelle tre lingue")
    ok(MailFilter.FROM.having("fattura from:x", "de", "y@example.com") == "fattura von:y@example.com" && MailFilter.SUBJECT.having("", "en", "due parole") == "subject:\"due parole\"" && MailFilter.NOT_READ.without("fattura is:unread luce") == "fattura luce", "filtri messi e tolti")
    ok(MailFilter.FROM.having("fattura da:", "it") == "fattura da:" && MailFilter.MAILBOX.having("fattura da: ", "it") == "fattura casella:" && MailFilter.ATTACHMENTS.having("casella:", "it") == "ha:allegato" && MailFilter.MAILBOX.having("da:anna", "en") == "da:anna mailbox:", "filtro lasciato a metà")
    ok(listOf("casella:casa", "mailbox: casa", "fattura POSTFACH:casa luce").all { MailFilter.MAILBOX.amount(it) == "casa" } && listOf("fattura casella:", "casella: la", "casella:lavoro ", "fattura").map(MailFilter::choosing) == listOf("", "la", null, null) && MailFilter.withMailbox("fattura casella:la", "due@example.com") == "fattura casella:due@example.com " && MailFilter.contains("Città", "citta"), "filtro casella")
    ok(MailFilter.typing("fattura da: pep") == ("pep" to true) && MailFilter.typing("pep") == ("pep" to false) && MailFilter.withPerson("fattura to:pep", "p@example.com") == "fattura to:p@example.com" && MailFilter.withPerson("pep", "p@example.com") == "p@example.com", "contatti suggeriti")
    ok(MailFilter.recents(listOf("la città", "Citta di mare", "treno"), "citta", 5) == listOf("Citta di mare", "la città") && MailFilter.addTo(listOf("a", "Treno"), "treno") == listOf("treno", "a") && MailFilter.addTo((1..60).map { "n$it" }, "x").size == 50, "ricerche recenti")
    ok(Motion.spinner(0f, 60) == -60f && Motion.spinner(.5f, 60) == -30f && Motion.spinner(3f, 60) == 0f, "rotella: scende con il dito e si ferma al suo posto")
    ok(Foto.label("a@example.com", "1") == Foto.label("a@example.com", "1") && Foto.label("a@example.com", "1") != Foto.label("a@example.com", "2") && Foto.label("a@example.com", "1").matches(Regex("[0-9a-f]{32}")), "nome del file di una foto")
    ok(Person("", "a@example.com").foto == null, "foto di cui il server non dice niente")
    // Buttons side by side: as they are, then narrower, and stacked only if a word doesn't fit.
    ok(SideBySide.widths(listOf(100, 150), listOf(80, 90), 260) == listOf(100, 150) && SideBySide.widths(listOf(100, 150), listOf(80, 90), 210) == listOf(90, 120) && SideBySide.widths(listOf(100, 150), listOf(80, 90), 160) == null, "tasti affiancati")
    Person("Anna", "anna@example.com").let { ok(Addresses.shown(it, false) == "Anna" && Addresses.shown(it, true) == "anna@example.com" && Addresses.hides(it) && !Addresses.hides(Person("", "b@example.com")), "indirizzo dietro il nome") }
    ok(Notices.actions("482913").let { it.size == 3 && it[0].first == Notices.COPY } && Notices.actions(null).none { it.first == Notices.COPY }, "codice da copiare nell'avviso")
    ok(ServerSignIns.idMicrosoft(" 01234567-89ab-cdef-0123-456789ABCDEF ") && !ServerSignIns.idMicrosoft("01234567-89ab-cdef-0123") && !ServerSignIns.idMicrosoft(""), "ID di Microsoft")
    ok(ServerSignIns.project("12345-abc.apps.googleusercontent.com") == "12345" && ServerSignIns.project("abc") == null && ServerSignIns.project(null) == null, "progetto di Google")
}
private fun logos() {
    val l = Providers.everyone { it }
    ok(l.filter { it.firstOne }.all { Logos.full(it.id) != 0 }, "prime scelte senza logo")
    ok(Logos.full("m365") == R.drawable.s_microsoft && Logos.full("inventato") == 0, "logo condiviso o assente")
    // Outlook resta fra le prime scelte anche se il server non lo ha ancora acceso.
    ok(l.take(3).map { it.id } == listOf("gmail", "outlook", "m365") && l.take(3).all { it.firstOne }, "prime scelte")
}
private fun stash() {
    ok(Foto.holds(null) == 86_400_000L && Foto.holds("abc") == 30 * 86_400_000L, "quanto vale una foto salvata")
    val k = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES"); val g = 86_400_000L
    val b = Vault.shut(k, "m uno", "{\"a\":\"perché\"}".toByteArray(), g)
    fun back(whatIs: String, x: ByteArray, at: Long) = Vault.reopen(k, whatIs, x, at, 7 * g)?.let { String(it) }
    ok("perch" !in String(b, Charsets.ISO_8859_1) && back("m uno", b, g + 1) == "{\"a\":\"perché\"}", "scorta: andata e ritorno")
    ok(back("m due", b, g + 1) == null && back("m uno", b, 9 * g) == null && back("m uno", b.copyOf(20), g) == null && back("m uno", ByteArray(3), g) == null, "scorta: di altri, vecchia o rotta")
    ok(Vault.label(k, "a").length == 32 && Vault.label(k, "a") != Vault.label(k, "b"), "scorta: nomi")
    ok(Vault.via(listOf(Triple("a", 40L, 3L), Triple("b", 40L, 1L), Triple("c", 40L, 2L)), 100) == listOf("b") && Vault.via(listOf(Triple("a", 40L, 1L)), 100).isEmpty(), "scorta: escono le meno usate")
    ok(Stash.list(Where(search = " Ciao")) == Stash.list(Where(search = "ciao")) && Stash.list(Where()) != Stash.list(Where(notRead = true)), "scorta: elenchi diversi")
}
/** The bar offers what the page knows how to do, and the words of the page are all translated. */
private fun page(folder: File) {
    fun read(n: String) = File(folder, n).readText()
    val f = read("formatting.js")
    for (x in Looks.FONTS) ok("'$x'" in f || "$x:" in f, "carattere $x")
    for (x in Looks.TINTS + Looks.MARKERS) ok(x in f, "colore $x")
    ok(Looks.number("500", Looks.SMALLEST, Looks.LARGEST) == 120 && Looks.number("12,6", 6, 120) == 13 && Looks.number("", 6, 120) == null, "grandezza scritta a mano")
    ok(Looks.color("1C7ED6") == "#1c7ed6" && Looks.color("#1c7ed6 ") == "#1c7ed6" && Looks.color("boh") == null, "colore scritto a mano")
    val said = Regex("\\btr\\('([^']+)'").findAll(read("signature_panels.js")) + Regex("\\btr\\s?`([^`]+)`").findAll(read("signatures.js")) + Regex("\\btr\\('([^']+)'").findAll(read("signatures.js"))
    val words = said.map { it.groupValues[1] }.toSet()
    ok(words.size > 20 && words.all { it in SignatureWords.LIST }, "parole della pagina: mancano ${words - SignatureWords.LIST.toSet()}")
    for (x in SignatureWords.LIST) ok(Texts.ALL.any { it[0] == x }, "parola da tradurre: $x")
}
/** How the window is shared out: phones as before, tablets with the message next to the list. */
private fun panes() {
    for ((w, h) in listOf(411 to 914, 914 to 411, 360 to 640, 600 to 960, 699 to 1200)) ok(Panes.of(w, h) == Panes(0, 0), "$w x $h: una cosa alla volta")
    for ((w, h) in listOf(800 to 1280, 700 to 480, 1099 to 800)) ok(Panes.of(w, h).run { two && menu == 0 && list in 320..440 }, "$w x $h: elenco e mail")
    for ((w, h) in listOf(1280 to 800, 1100 to 700, 1920 to 1200)) ok(Panes.of(w, h).run { two && menu > 0 && w - menu - list >= 440 }, "$w x $h: anche il menu, e alla mail resta posto")
}
/** Reminders, places, and the days typed in a search of the copy. */
private fun appointments() {
    fun r(n: Int, whole: Boolean = false) = Reminders.said(n, whole) { k, x -> x.foldIndexed(k) { i, t, y -> t.replace("{$i}", y.toString()) } }
    ok(listOf(0, 1, 30, 60, 120, 1440, 2880, -5).map { r(it) } == listOf("All'inizio", "Un minuto prima", "30 minuti prima", "Un'ora prima", "2 ore prima", "Un giorno prima", "2 giorni prima", "5 minuti dopo l'inizio"), "promemoria a ore")
    ok(listOf(-540, 900, 2340).map { r(it, true) } == listOf("Il giorno stesso alle 09:00", "Il giorno prima alle 09:00", "2 giorni prima alle 09:00"), "promemoria di un giorno intero")
    ok(Places.map("Via Roma 1\nTorino")?.endsWith("query=Via+Roma+1%2C+Torino") == true && Places.map("https://meet.example.com/x") == null && Places.map(" ") == null, "mappa")
    ok(Places.worth("Via Roma") && !Places.worth("ab") && !Places.worth("https://example.com"), "luoghi da cercare")
    ok(Find.dayOf("2026-12-01") == Find.dayOf("1/12/2026") && Find.dayOf("1.12.26") == Find.dayOf("1/12/2026") && Find.dayOf("31/2/2026") == null && Find.dayOf("ieri") == null, "giorni di una ricerca")
    ok(Days.quarter(607) == 600 && Days.quarter(608) == 615 && Days.quarter(-20) == 0 && Days.quarter(2000) == 1425, "eventi trascinati al quarto d'ora")
    ok(Invites.isIcs("invito.ICS", "") && Invites.isIcs("x", "text/calendar") && !Invites.isIcs("x.pdf", "application/pdf"), "file di un invito")
}
/** Gli stessi controlli di webui/web/test/darkMode.test.ts. */
private fun darken() {
    val t = Darken(0x1b202a, 0xe9edf6)
    ok(Darken.read("#fff")!!.toList() == listOf(1.0, 1.0, 1.0, 1.0) && Darken.read("rgb(255 0 0 / 50%)")!!.toList() == listOf(1.0, 0.0, 0.0, .5) && Darken.read("White") != null, "colori")
    ok(Darken.read("hsl(120, 100%, 50%)")!!.map { Math.round(it * 1000) } == listOf(0L, 1000L, 0L, 1000L), "hsl")
    for (x in listOf("inherit", "transparent", "currentcolor", "#12", "rgb(1,2)", "var(--x)", "solid")) ok(Darken.read(x) == null, x)
    fun light(c: String) = Darken.read(c)!!.map { if (it <= .04045) it / 12.92 else Math.pow((it + .055) / 1.055, 2.4) }.let { .2126 * it[0] + .7152 * it[1] + .0722 * it[2] }
    fun contrast(a: String, b: String): Double { val x = light(a); val y = light(b); return (maxOf(x, y) + .05) / (minOf(x, y) + .05) }
    ok(contrast(t.colour("#ffffff", false), "#1b202a") < 1.03 && contrast(t.colour("#000", true), "#e9edf6") < 1.03, "bianco e nero")
    for ((s, f) in listOf("#202124" to "#fff", "#5f6368" to "#f8f9fa", "#4285f4" to "#fff", "#333" to "#fff3cd", "#000" to "#ffff00", "#fff" to "#0b57d0", "navy" to "white", "#fff" to "#111")) ok(contrast(t.colour(s, true), t.colour(f, false)) > 4, "$s su $f")
    ok(t.css("background:#0b57d0;color:#ffffff") == "background:#0b57d0;color:#ffffff" && t.css("a:hover{padding:0}.red #fff{margin:0 auto}") == "a:hover{padding:0}.red #fff{margin:0 auto}", "da non toccare")
    val u = t.css(".a{background:#fff url(\"data:image/png;base64,color:red;#fff\") no-repeat}"); ok("url(\"data:image/png;base64,color:red;#fff\") no-repeat" in u && "background-blend-mode:multiply" in u && "background:#fff" !in u, u)
    val h = t.html("<table bgcolor=\"ffffff\" width=\"600\"><tr><td style=\"color: #000\" title=\"color:#000 style=\"><font color=\"black\">scrivi style=\"color:#000\"</font></td></tr></table>")
    ok("title=\"color:#000 style=\"" in h && ">scrivi style=\"color:#000\"<" in h && Regex("bgcolor=\"#[0-9a-f]{6}\" width=\"600\"").containsMatchIn(h) && "\"black\"" !in h && "color: #000\"" !in h, h)
    val a = "A".repeat(10_000_000)
    for ((n, f) in listOf<Pair<String, () -> Any>>("mai chiuso" to { t.html("<a " + "x ".repeat(200_000)) }, "virgolette" to { t.html("<".repeat(200_000) + " style=\"".repeat(20_000)) }, "url aperti" to { t.css("background:url(".repeat(20_000)) },
        "rgb aperti" to { t.css("color:" + "rgb(".repeat(50_000)) }, "immagine" to { t.html("<img src=\"data:image/png;base64,$a\" style=\"color:#000\">") }, "sfondo" to { t.html("<td style=\"background:#fff url(data:image/png;base64,$a)\">") })) { val i = System.currentTimeMillis(); f(); ok(System.currentTimeMillis() - i < 2000, "lento: $n") }
}
/** Ready-made replies, answers awaited, the automatic one, and the settings that come back from a file. */
private fun answers() {
    val words = { k: String, x: Array<out Any?> -> x.foldIndexed(k) { i, t, y -> t.replace("{$i}", y.toString()) } }
    val t = "Ciao {{destinatario}},\n\nsì & no: <ok>"
    ok(PlainText.of(PlainText.html(t)) == t && PlainText.of("<div>uno<br>due</div><div><br /></div><p>tre</p>") == "uno\ndue\n\ntre" && PlainText.of("") == "", "testo semplice e ritorno")
    for (x in listOf("<div><b>uno</b></div>", "<div style=\"color:red\">uno</div>", "<div")) ok(PlainText.of(x) == null, "ha un suo stile: $x")
    ok(Waiting.answerBy(0, 0) == null && Waiting.answerBy(0, 3) == "1970-01-04T00:00:00Z", "fino a quando si aspetta")
    ok(Waiting.DAYS.map { Waiting.daysName(it, words) } == listOf("Un giorno", "2 giorni", "3 giorni", "Una settimana", "Due settimane"), "quanto si aspetta")
    ok(Away.period(null, null, words) == "finché non la spegni" && Away.period("a", "b", words) == "dal a al b" && Away.period(null, "b", words) == "fino al b" && Away.day("2026-02-30") == null && Away.day("2026-12-24")?.dayOfMonth == 24, "quando vale la risposta automatica")
}
/** An invitation's code, alone or in its link. */
private fun invites() {
    val k = "aB3_-".repeat(8) + "xyz"
    ok(Invitation.code(" https://posta.example.com/#invito=$k ") == k && Invitation.code(k) == k && Invitation.code("https://posta.example.com/") == null && Invitation.code("#invito=${k}x") == null && Invitation.code("") == null, "codice di un invito")
}
fun main(a: Array<String>) {
    network(a.drop(1)); parcel(); conversations(); texts(a[0]); calendar(); themes(); picks(); sentEPixel(); logos(); signIns(); stash(); page(File(a[0], "../assets/writing")); appointments(); panes()
    // Nel repo dell'app il sito non c'è: il confronto si fa solo dove c'è anche l'altro repo, dicendo dove con POSTA_SITO (la sua cartella web/src).
    val src = System.getenv("POSTA_SITO")?.let(::File) ?: File(a[0], "../../web/src"); tints(File(src, "core/util.ts").takeIf { it.exists() }?.readText())
    users(); darken(); invites(); answers()
    sections(File(src, "settings/components/sections.tsx").takeIf { it.exists() }?.readText())
    val site = File(src, "mailboxes/accountForm.ts"); if (site.exists()) providers(site.readText()) else println("servizi di posta: confronto con il sito saltato")
    println("Android: $n controlli passati, ${Texts.ALL.size} testi")
}
