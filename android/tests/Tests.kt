package it.posta.app

import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.system.exitProcess

/**
 * The tests that don't need a phone. Arguments: the code's folder and, if there is one, a server with its fingerprint.
 */
private var n = 0

internal fun ok(b: Boolean, s: String) {
    n++
    if (!b) {
        println("NO: $s")
        exitProcess(1)
    }
}

private fun network(a: List<String>) {
    for ((x, y) in
        listOf(
            "posta.example.com" to "https://posta.example.com",
            " https://10.0.0.1:8443/x?y#z " to "https://10.0.0.1:8443",
            "HTTPS://Posta.Example.com:443/" to "https://posta.example.com",
            "" to null,
            "http://x.it" to null,
            "file:///etc/passwd" to null,
            "javascript:alert(1)" to null,
            "https://a:b@x.it" to null,
            "https://" to null,
            "https://x.it:99999" to null,
        )) ok(Net.address(x) == y, "$x -> ${Net.address(x)}")
    val b = "https://10.0.0.1:8443"
    ok(Net.ours("$b/api", b), "nostro")
    for (s in
        listOf(
            "https://10.0.0.1/",
            "https://10.0.0.1:8443@evil.it/",
            "https://10.0.0.1:8443.evil.it/",
            "http://10.0.0.1:8443/",
            "about:blank",
            "blob:$b/x",
            null,
        )) ok(!Net.ours(s, b), "non nostro $s")
    for (s in listOf("//evil.it", "/\\evil.it", "https://x", null, "javascript:1")) ok(
        Net.route(s) == null,
        "percorso $s",
    )
    ok(Net.route("/x?y") == "/x?y", "percorso buono")
    val e = ArrayList<String>()
    Net.events(
        ": vivo\n\nevent: pronto\ndata: 12\n\nid: 3\nevent:avviso\ndata: {\"id\":1,\ndata: \"x\":2}\n\nevent: tronco\n"
            .byteInputStream(),
        object : Net.Listening {
            override fun alive() {}

            override fun event(label: String, store: String) {
                e += "$label=$store"
            }
        },
    )
    ok(e.toString() == "[pronto=12, avviso={\"id\":1,\"x\":2}]", e.toString())
    if (a.size > 1) {
        val r = Net.tryOut(a[0], null)
        ok(!r.ok && r.mistake == null && r.fingerprint == a[1], "impronta ${r.fingerprint} / ${r.mistake}")
        ok(Net.tryOut(a[0], r.keyName).ok, "con chiave")
        val c = Net.tryOut(a[0], "AAAA")
        ok(!c.ok && "cambiato" in c.mistake!!, "chiave diversa ${c.mistake}")
        ok("non risponde" in Net.tryOut("https://127.0.0.1:1", null).mistake!!, "spento")
    }
}

private fun parcel() {
    val k = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    val pub = Base64.getEncoder().encodeToString(k.public.encoded)
    val body = "{\"versione\":\"1.0.0\"}\n"
    val signature =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(k.private)
            update(body.toByteArray())
            Base64.getEncoder().encodeToString(sign())
        }
    ok(UpdatePackage.verified("$signature\n$body".toByteArray(), pub) == body, "firma buona")
    for (x in listOf("$signature\n$body ", "AAAA\n$body", body, "", "\n$body")) ok(
        UpdatePackage.verified(x.toByteArray(), pub) == null,
        "da rifiutare: $x",
    )
    val s = "a".repeat(64)
    ok(UpdatePackage("1.10.0", "Posta-1.10.0.apk", s, 9).good("1.9.9"), "più nuova")
    ok(
        UpdatePackage("1.0", "Posta-1.0.apk", s, 9).good("0.22.6") &&
            UpdatePackage("1.1", "Posta-1.1.apk", s, 9).good("1.0") &&
            !UpdatePackage("1.0", "x.apk", s, 9).good("1.0.0"),
        "versioni con due numeri",
    )
    for (p in
        listOf(
            UpdatePackage("1.9.9", "x.apk", s, 9),
            UpdatePackage("1.9.8", "x.apk", s, 9),
            UpdatePackage("2.0.0", "../x.apk", s, 9),
            UpdatePackage("2.0.0", "x.apk", "zz", 9),
            UpdatePackage("2.0.0", "x.apk", s, 0),
            UpdatePackage("2", "x.apk", s, 9),
            UpdatePackage("2.0.0", null, null, 9),
        )) ok(!p.good("1.9.9"), "da rifiutare ${p.version} ${p.file}")
    ok(!UpdatePackage("2.0.0", "x.apk", s, 9).good("boh"), "versione attuale strana")
    val day = 24 * 3600_000L
    ok(
        UpdatePackage.toPropose("1.10", null, 0, day) &&
            UpdatePackage.toPropose("1.10", "1.9", day, day) &&
            !UpdatePackage.toPropose("1.10", "1.10", day, day + 5) &&
            UpdatePackage.toPropose("1.10", "1.10", day, 2 * day) &&
            UpdatePackage.toPropose("1.10", "1.10", day, 5),
        "versione rimandata: di nuovo dopo un giorno",
    )
    ok(UpdatePackage("1.10", "Posta-1.10.apk", s, 9).good("1.9"), "1.10 viene dopo 1.9")
    for (t in
        listOf(
            "anna/posta",
            " https://github.com/anna/posta/ ",
            "github.com/anna/posta.git",
            "https://github.com/anna/posta/releases",
            "https://www.github.com/anna/posta/releases/latest",
        )) ok(UpdatePackage.repo(t) == "anna/posta", "repo da: $t")
    for (t in
        listOf(
            "",
            "anna",
            "http://github.com/anna/posta",
            "https://evil.example/anna/posta",
            "https://github.com.evil.example/a/b",
            "anna/..",
            "anna/posta/altro",
            "anna/po sta",
            "anna@github.com/a/b",
            "github.com/anna",
        )) ok(UpdatePackage.repo(t) == null, "non è una repo: $t")
    ok(UpdatePackage.withToken(java.net.URL("https://api.github.com/repos/a/b")), "token all'API")
    for (t in
        listOf(
            "http://api.github.com/x",
            "https://github.com/x",
            "https://api.github.com.evil.example/x",
            "https://api.github.com:8443/x",
            "https://a@api.github.com/x",
            "https://release-assets.githubusercontent.com/x",
        )) ok(!UpdatePackage.withToken(java.net.URL(t)), "token mai a: $t")
}

private fun conversations() {
    fun m(
        uid: Long,
        id: String?,
        subjectLine: String,
        folder: String = "INBOX",
        mailbox: String = "a",
        answers: String? = null,
        quoted: List<String> = emptyList(),
        from: String = "anna@example.com",
        label: String = "",
        read: Boolean = true,
    ) =
        Message(
            MailRef(mailbox, folder, uid, "1"),
            id,
            answers,
            quoted,
            subjectLine,
            listOf(Person(label, from)),
            emptyList(),
            uid * 1000,
            "",
            read,
            false,
            false,
            false,
            "notification",
        )
    ok(Conversations.baseSubject("Re: [lista] AW:  Ciao   Mondo ") == "ciao mondo", "oggetto")
    val l = listOf(m(9, "<9>", "Re: Cena", answers = "<5>", read = false), m(8, "<8>", "Altro"), m(5, "<5>", "Cena"))
    val r =
        Conversations.groupUp(
            l,
            listOf(
                m(7, "<7>", "Re: Cena", "Sent", quoted = listOf("<5>"), from = "io@example.com"),
                m(3, "<3>", "Slegato", "Sent"),
            ),
        )
    ok(
        r.map { x -> x.thread.map { it.mailRef.uid } } == listOf(listOf(5L, 7L, 9L), listOf(8L)),
        "gruppi ${r.map { x -> x.thread.map { it.mailRef.uid } }}",
    )
    ok(
        r[0].members.map { it.mailRef.uid }.toSet() == setOf(5L, 9L) &&
            !r[0].isRead &&
            r[0].cluster == "person" &&
            r[1].cluster == "notification",
        "membri e gruppo",
    )
    ok(
        Conversations.groupUp(listOf(m(2, "<x>", "Cena"), m(1, "<x>", "Cena", mailbox = "b")), emptyList()).size == 2,
        "mai fra caselle diverse",
    )
    ok(
        Conversations.groupUp(listOf(m(2, "<y>", "Altra cosa", answers = "<x>"), m(1, "<x>", "Cena")), emptyList())
            .size == 2,
        "oggetto diverso",
    )
    ok(Conversations.groupUp(l, emptyList(), false).size == 3, "bozze separate")
    val own = { s: String -> s == "io@example.com" }
    ok(
        Conversations.participants(r[0].thread, own, "io") == "anna, io",
        "chi: " + Conversations.participants(r[0].thread, own, "io"),
    )
    ok(Conversations.participants(listOf(m(1, null, "", label = "Anna Rossi")), own, "io") == "Anna Rossi", "una sola")
    ok(Person("Rossi, \"Anna\"", "a@example.com").whole == "\"Rossi, Anna\" <a@example.com>", "destinatario")
    ok(
        Store.cookie(listOf("altro=1; Path=/", "__Host-posta=abc; Path=/; HttpOnly")) == "__Host-posta=abc" &&
            Store.cookie(listOf("__Host-posta=; Max-Age=0")) == null &&
            Store.cookie(null) == null,
        "biscotto",
    )
}

/** Who may do what to whom, and the bars: as the server and the web page. */
private fun users() {
    fun a(mine: String, role: String, me: Boolean = false) = UserRules.actions(mine, role, me).joinToString(" ")
    ok(
        a("owner", "user") == "limits manager owner reset delete" &&
            a("owner", "manager") == a("owner", "user") &&
            a("owner", "owner", true) == "",
        "il proprietario",
    )
    ok(
        a("manager", "user") == "limits reset delete" &&
            a("manager", "manager") == "" &&
            a("manager", "owner") == "" &&
            a("manager", "manager", true) == "",
        "un gestore",
    )
    ok(UserRules.used("cache", 13_002_342) == 12.4 && UserRules.used("sends", 7) == 7.0, "spazio in MB")
    ok(
        UserRules.percent(4.0, 5) == 80 &&
            UserRules.percent(9.0, 5) == 100 &&
            UserRules.percent(0.0, 5) == 0 &&
            UserRules.percent(9.0, 0) == null,
        "quanto è pieno",
    )
    ok(
        UserRules.left(0, 100, 25) == .75f &&
            UserRules.left(0, 100, 900) == 0f &&
            UserRules.left(50, 100, 0) == 1f &&
            UserRules.left(5, 5, 5) == 0f,
        "quanto resta a un invito",
    )
    ok(
        UserRules.starting("sends", null, 0, 30) == 30L &&
            UserRules.starting("accounts", null) == 5L &&
            UserRules.starting("cache") == 50L &&
            UserRules.maximum("accounts") == 50L,
        "da dove si parte",
    )
}

/** Every text of the app is translated, nothing is left over and the placeholders match. */
private fun texts(folder: String) {
    fun spots(s: String) = Regex("\\{\\d\\}").findAll(s).map { it.value }.sorted().toList()
    val allTexts = HashSet<String>()
    for (t in Texts.ALL) {
        ok(t.size == 3 && allTexts.add(t[0]), "riga doppia o incompleta: ${t[0]}")
        for (x in t) ok(x.isNotBlank() && spots(x) == spots(t[0]), "${t[0]} -> $x")
    }
    val codeOf =
        File(folder)
            .walk()
            .filter { it.name.endsWith(".kt") && !it.name.startsWith("Texts") }
            .associate { it.name to it.readText() }
    // `t`: the words as a function, where there is no screen.
    val p = Regex("(?:\\btr\\(|\\bt\\(|\\bof\\((?:c|a|this), |mistake = |failure = |said = )\"((?:[^\"\\\\]|\\\\.)*)\"")
    for ((f, s) in codeOf) for (m in p.findAll(s)) {
        val k = m.groupValues[1].replace("\\\"", "\"")
        ok(k in allTexts, "da tradurre in $f: $k")
    }
    for (x in Sections.ALL) for (k in listOf(x.label, x.about)) ok(k in allTexts, "sezione da tradurre: $k")
    for (k in allTexts) ok(codeOf.values.any { "\"" + k.replace("\"", "\\\"") + "\"" in it }, "non serve più: $k")
    ok(Texts.translate("de", "Scarico {0}…", "{0}\$1.pdf") == "Lade {0}\$1.pdf herunter…", "i valori non si rileggono")
    ok(
        Texts.translate("it", "Scarico {0}…", "x") == "Scarico x…" && Texts.translate("fr", "Chiudi") == "Chiudi",
        "italiano",
    )
    ok(
        Texts.translate("it", "Risposte§pronte") == "Risposte" &&
            Texts.translate("de", "Risposte§pronte") == "Vorlagen",
        "il contesto non si legge",
    )
}

/** The mail services are the same as in the web interface. */
private fun providers(ts: String) {
    val l = Providers.all { it }
    val rows = Regex("""id: '(\w+)', nome: (?:'([^']*)'|tr`([^`]*)`)""").findAll(ts).toList()
    ok(
        l.map { it.id } == rows.map { it.groupValues[1] },
        "servizi: ${l.map { it.id }} / ${rows.map { it.groupValues[1] }}",
    )
    l.forEachIndexed { i, f ->
        val m = rows[i]
        val t = ts.substring(m.range.first, rows.getOrNull(i + 1)?.range?.first ?: ts.indexOf("const M365"))
        ok(f.label == m.groupValues[2] + m.groupValues[3], f.label)
        fun server(k: String) =
            Regex("""$k: (tls|starttls)\('([^']+)', (\d+)\)""").find(t)?.destructured?.let { (x, h, p) -> "$h:$p:$x" }
        for ((k, x) in listOf("imap" to f.imap, "smtp" to f.smtp)) ok(
            server(k) == x?.run { "$host:$portOf:$tls" },
            "${f.id} $k ${server(k)}",
        )
        val domains =
            if ("domini: YAHOO" in t) yahoo(ts)
            else
                Regex("""'([^']+)'""")
                    .findAll(t.substringAfter("domini: [").substringBefore("]"))
                    .map { it.groupValues[1] }
                    .toList()
        ok(domains == f.domains, "${f.id} domini")
        for ((k, x) in
            listOf(
                "principale: true" to f.first,
                "appendSent: true" to f.copyOut,
                "perApp: true" to f.forApp,
                "senzaDominio: true" to f.withoutDomain,
                "chiuso: " to (f.closed != null),
                "nota: " to (f.note != null),
            )) ok((k in t) == x, "${f.id} $k")
        ok(
            Regex("""oauth: '(\w+)'""").find(t)?.groupValues?.get(1) == f.site &&
                Regex("""link: '([^']+)'""").find(t)?.groupValues?.get(1) == f.link,
            "${f.id} sito o link",
        )
    }
    ok(
        Providers.fromServer(l, "smtp.office365.com")?.id == "m365" &&
            Providers.fromServer(l, "imap.gmail.com")?.id == "gmail" &&
            Providers.fromServer(l, "x.example.com") == null,
        "dal server",
    )
    ok(
        Providers.ofAddress(l, "a@Libero.it ")?.id == "libero" && Providers.ofAddress(l, "libero.it") == null,
        "dall'indirizzo",
    )
}

/** YAHOO is built from pieces: the full names, then the countries of each ending. */
private fun yahoo(ts: String): List<String> {
    val y = ts.substringAfter("YAHOO = [").substringBefore("\n];")
    fun names(s: String) = Regex("""'([^']+)'""").findAll(s).map { it.groupValues[1] }.toList()
    return names(y.substringBefore("...[")) +
        Regex("""\.\.\.\[([^\]]*)\]\.map\(\(p\) => `([^$]*)\$""").findAll(y).flatMap { m ->
            names(m.groupValues[1]).map { m.groupValues[2] + it }
        }
}

private fun sentAndPixel() {
    ok(
        Mail.atLeast("0.40", "0.40") && Mail.atLeast("0.41", "0.40") && !Mail.atLeast("0.39", "0.40"),
        "il server dice solo i primi due numeri",
    )
    ok(
        listOf("0.40", "0.41", "1.26", "1.28.0", "1.29", "2.0").all { Mail.has(it, "1.26", "0.40") } &&
            listOf("0.39", "1.25", "1.0", "", "x").none { Mail.has(it, "1.26", "0.40") },
        "esporta e importa con tutti e due i server",
    )
    ok(
        Mail.atLeast("0.22.5", "0.22.5") &&
            Mail.atLeast("0.23.0", "0.22.5") &&
            Mail.atLeast("1.0", "0.22.5") &&
            listOf("0.22.4", "0.9.9", "", "x").none { Mail.atLeast(it, "0.22.5") },
        "bozze unite solo con un server che le conosce",
    )
    for ((q, usage) in
        listOf(
            Where.SENT to "sent",
            Where.SPAM to "junk",
            Where.TRASH to "trash",
            Where.DRAFTS to "drafts",
            Where.STARS to "flagged",
        )) ok(
        Where(null, q).let { it.singleFolder && it.usage == usage } && !Where("c", q).singleFolder,
        "di tutte le caselle: $q",
    )
    ok(
        Where().run { !singleFolder && usage == "inbox" } && !Where(null, "\\Altro").singleFolder,
        "la posta in arrivo di tutte",
    )
    ok(
        Page.withoutDark(
            "@media (prefers-color-scheme: dark) { p { color: white } } @media screen and ( Prefers-Color-Scheme:light ) { a { } }"
        ) == "@media (max-width: 0px) { p { color: white } } @media screen and (min-width: 0px) { a { } }",
        "tema scuro della mail su foglio chiaro",
    )
    ok(
        Page.withoutDark(":root { color-scheme: light dark; margin: 0 } a { Color-Scheme:dark }") ==
            ":root {  margin: 0 } a { }",
        "la mail non dichiara di saper fare il tema scuro",
    )
    ok(
        Page.withoutNotice(
            "<p>Ciao</p><p style=\"x\" class=\"posta-avviso\">Questo messaggio dice se lo apri.</p><p class=\"altro\">resta</p>"
        ) == "<p>Ciao</p><p class=\"altro\">resta</p>",
        "avviso del pixel",
    )
}

/** What the reply buttons, the interface size and "Do not disturb" decide. */
private fun picks() {
    fun p(vararg x: String) = x.map { Person("", it) }
    val own = { x: String -> x.lowercase() in setOf("io@example.com", "io2@example.com") }
    ok(
        !toEveryone(p("a@example.com"), p(), p("Io@example.com"), own) &&
            !toEveryone(p("a@example.com"), p(), p("io@example.com", "io2@example.com", "A@example.com"), own),
        "un solo indirizzo, i miei non contano",
    )
    ok(
        toEveryone(p("a@example.com"), p(), p("io@example.com", "b@example.com"), own) &&
            toEveryone(p("a@example.com"), p("b@example.com"), p("lista@example.com"), own),
        "più di un indirizzo",
    )
    ok(
        !toEveryone(p("io@example.com"), p("io@example.com"), p("a@example.com"), own) &&
            toEveryone(p("io@example.com"), p(), p("a@example.com", "b@example.com"), own) &&
            !toEveryone(p("no-reply@example.com"), p("aiuto@example.com"), p(), own),
        "scritte da me, o con un altro indirizzo per rispondere",
    )
    ok(
        Page.whereQuote("<p>Ciao</p><p>---------- Messaggio inoltrato ----------<br>Da: a</p><div>x</div>") == 11 &&
            Page.whereQuote("<p>Ciao</p><blockquote type=\"cite\">x</blockquote>") == 11 &&
            Page.whereQuote("<p>Ciao ---------- a tutti</p>") == -1,
        "una bozza inoltrata ritrova l'originale",
    )
    val spots =
        "<p>a</p><img data-posta-part=\"2\" alt=\"x\"><img data-posta-part=\"3\"><img src=\"data:image/png;base64,BB\">"
    val quoting = Page.toQuote(spots, mapOf("2" to "data:image/png;base64,AA"))
    ok(
        quoting.contains("src=\"data:image/png;base64,AA\"") &&
            quoting.contains("base64,BB") &&
            Regex("<img").findAll(quoting).count() == 2 &&
            !quoting.contains("posta-part"),
        "da citare restano le foto arrivate: $quoting",
    )
    ok(
        Page.placeholder("<p><br></p> &nbsp;") && !Page.placeholder("<p>x</p>") && !Page.placeholder("<img alt=x>"),
        "originale cancellato tutto",
    )
    ok(
        listOf(80, 100, 130).all { Store.validZoom(it) == it } &&
            listOf(0, 79, 131, -5).all { Store.validZoom(it) == 100 } &&
            (Store.ZOOM_MAX - Store.ZOOM_MIN) % Store.ZOOM_PACE == 0 &&
            (100 - Store.ZOOM_MIN) % Store.ZOOM_PACE == 0,
        "dimensione dell'interfaccia",
    )
    ok(
        Notices.missingStep(false, false, false) == null &&
            Notices.missingStep(true, false, true) == null &&
            Notices.missingStep(true, true, true) == null &&
            Notices.missingStep(true, false, false) == "permesso" &&
            Notices.missingStep(true, true, false) == "canale",
        "che cosa manca per il Non disturbare",
    )
    ok(
        Sounds.channelOf(null) == Notices.MAIL &&
            Sounds.channelOf("") == Notices.MAIL &&
            Sounds.channelOf("nuovo") == Notices.MAIL &&
            Sounds.channelOf("bell") == "posta-bell" &&
            Sounds.channelOf("none") == "posta-none",
        "il canale di ogni suono",
    )
}

private fun signIns() {
    ok(
        Notices.mailMessage("/?open=a-1.7.42")?.let {
            it.mailbox == "a-1" && it.folder == "INBOX" && it.validity == "7" && it.uid == 42L
        } == true,
        "messaggio dell'avviso",
    )
    for (x in
        listOf("/", "/?settings=sicurezza", "/?outbox=1", "/?open=a.7", "/?open=a.7.x", "https://x/?open=a.7.4")) ok(
        Notices.mailMessage(x) == null,
        "avviso senza messaggio: $x",
    )
    ok(
        Attachments.eMessage("Inoltro.EML", "") &&
            Attachments.eMessage("x", "message/rfc822") &&
            !Attachments.eMessage("conto.pdf", "application/pdf"),
        "allegati che sono messaggi",
    )
    ok(
        Attachments.blockedIn(listOf("b.doc"), listOf("a.pdf", "b.doc")) == listOf("b.doc") &&
            Attachments.blockedIn(listOf("b.doc"), listOf("a.pdf")).isEmpty() &&
            Attachments.blockedIn(null, listOf("b.doc")).isEmpty(),
        "allegati bloccati dall'antivirus",
    )
    val kinds =
        mapOf(
            "a.PDF" to Downloads.Kind.PDF,
            "conto.docx" to Downloads.Kind.OFFICE,
            "disegno.vsdx" to Downloads.Kind.OFFICE,
            "x.pdf.apk" to Downloads.Kind.PROGRAMS,
            "x.exe. " to Downloads.Kind.PROGRAMS,
            "foto.rar" to Downloads.Kind.ARCHIVES,
            "foto.jpg" to null,
            "senza" to null,
        )
    for ((x, y) in kinds) ok(Downloads.kindOf(x, "application/octet-stream") == y, "$x è ${Downloads.kindOf(x, "")}")
    ok(
        Downloads.kindOf("x.pdf", "application/vnd.android.package-archive") == Downloads.Kind.PROGRAMS &&
            Downloads.kindOf("senza", "application/pdf") == Downloads.Kind.PDF,
        "tipo dichiarato",
    )
    ok(
        Downloads.mimeType("a.pdf", "application/octet-stream") == "application/pdf" &&
            Downloads.mimeType("a.txt", "") == "application/octet-stream",
        "tipo da aprire",
    )
    ok(
        Downloads.Kind.values().filter { it.byDefault } == listOf(Downloads.Kind.PDF),
        "di serie si aprono da soli solo i PDF",
    )
    for ((x, y) in
        listOf(
            "Re: Conto 12/2026 " to "Re Conto 12 2026",
            "../../x" to "x",
            "  ... " to "Allegati",
            null to "Allegati",
            "a\tb\n<c>|?*" to "a b c",
            "Fine." to "Fine",
        )) ok(Downloads.folderName(x) == y, "cartella $x -> ${Downloads.folderName(x)}")
    ok(
        Downloads.folderName("è".repeat(59) + "😀😀").let { it.length == 59 && !Character.isHighSurrogate(it.last()) },
        "cartella lunga",
    )
    ok(
        Downloads.fileName("../a\u202Efdp.exe") == "_a_fdp.exe" &&
            Downloads.fileName("") == "allegato" &&
            Downloads.fileName("x".repeat(300) + ".pdf").let { it.length == 114 && it.endsWith(".pdf") },
        "nomi dei file",
    )
    ok(
        Downloads.written("primary:Documenti/Posta") == "Documenti/Posta" && Downloads.written("primary:") == "primary",
        "nome della cartella scelta",
    )
    ok(
        Weight.comeIn(listOf(6, 6, 1, -1), 12, 20) == listOf(true, false, true, true) &&
            Weight.comeIn(listOf(30, 4), 0, 25) == listOf(false, true) &&
            Weight.comeIn(listOf(900), 0, -1) == listOf(true),
        "peso degli allegati",
    )
    ok(
        (0..2).map { n ->
            Weight.joinUp(
                "Parte",
                Weight.withAttachments(n, 1048576) { t, x ->
                    x.foldIndexed(t) { i, s, y -> s.replace("{$i}", y.toString()) }.replace(",", ".")
                },
            )
        } == listOf("Parte", "Parte · con 1 allegato (1.0 MB)", "Parte · con 2 allegati (1.0 MB)"),
        "partenza con allegati",
    )
}

private fun logos() {
    val l = Providers.all { it }
    ok(l.filter { it.first }.all { Logos.full(it.id) != 0 }, "prime scelte senza logo")
    for (d in listOf("postecert.it", "postecertifica.it")) {
        val f = Providers.ofAddress(l, "a@$d")
        ok(f?.imap?.host == "mail.$d" && f.smtp?.portOf == 465 && f.note != null, "PEC di Poste: $d")
        ok(f != null && Logos.full(f.id) == R.drawable.s_postecert, "logo della PEC di Poste: $d")
    }
    ok(Logos.full("m365") == R.drawable.s_microsoft && Logos.full("inventato") == 0, "logo condiviso o assente")
    // Outlook stays among the first choices even if the server hasn't turned it on yet.
    ok(l.take(3).map { it.id } == listOf("gmail", "outlook", "m365") && l.take(3).all { it.first }, "prime scelte")
}

private fun stash() {
    ok(
        SenderPhotos.lifetime(null) == 86_400_000L && SenderPhotos.lifetime("abc") == 30 * 86_400_000L,
        "quanto vale una foto salvata",
    )
    val k = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES")
    val g = 86_400_000L
    val b = Vault.shut(k, "m uno", "{\"a\":\"perché\"}".toByteArray(), g)
    fun back(content: String, x: ByteArray, at: Long) = Vault.reopen(k, content, x, at, 7 * g)?.let { String(it) }
    ok(
        "perch" !in String(b, Charsets.ISO_8859_1) && back("m uno", b, g + 1) == "{\"a\":\"perché\"}",
        "scorta: andata e ritorno",
    )
    ok(
        back("m due", b, g + 1) == null &&
            back("m uno", b, 9 * g) == null &&
            back("m uno", b.copyOf(20), g) == null &&
            back("m uno", ByteArray(3), g) == null,
        "scorta: di altri, vecchia o rotta",
    )
    ok(Vault.label(k, "a").length == 32 && Vault.label(k, "a") != Vault.label(k, "b"), "scorta: nomi")
    ok(
        Vault.overflow(listOf(Triple("a", 40L, 3L), Triple("b", 40L, 1L), Triple("c", 40L, 2L)), 100) == listOf("b") &&
            Vault.overflow(listOf(Triple("a", 40L, 1L)), 100).isEmpty(),
        "scorta: escono le meno usate",
    )
    ok(
        Stash.list(Where(search = " Ciao")) == Stash.list(Where(search = "ciao")) &&
            Stash.list(Where()) != Stash.list(Where(notRead = true)),
        "scorta: elenchi diversi",
    )
}

/** The bar offers what the page knows how to do, and the words of the page are all translated. */
private fun page(folder: File) {
    fun read(n: String) = File(folder, n).readText()
    val f = read("formatting.js")
    for (x in Looks.FONTS) ok("'$x'" in f || "$x:" in f, "carattere $x")
    for (x in Looks.TINTS + Looks.MARKERS) ok(x in f, "colore $x")
    ok(
        Looks.number("500", Looks.SMALLEST, Looks.LARGEST) == 120 &&
            Looks.number("12,6", 6, 120) == 13 &&
            Looks.number("", 6, 120) == null,
        "grandezza scritta a mano",
    )
    ok(
        Looks.color("1C7ED6") == "#1c7ed6" && Looks.color("#1c7ed6 ") == "#1c7ed6" && Looks.color("boh") == null,
        "colore scritto a mano",
    )
    val said =
        Regex("\\btr\\('([^']+)'").findAll(read("signature_panels.js")) +
            Regex("\\btr\\s?`([^`]+)`").findAll(read("signatures.js")) +
            Regex("\\btr\\('([^']+)'").findAll(read("signatures.js"))
    val words = said.map { it.groupValues[1] }.toSet()
    ok(
        words.size > 20 && words.all { it in SignatureWords.LIST },
        "parole della pagina: mancano ${words - SignatureWords.LIST.toSet()}",
    )
    for (x in SignatureWords.LIST) ok(Texts.ALL.any { it[0] == x }, "parola da tradurre: $x")
}

/** How the window is shared out: phones as before, tablets with the message next to the list. */
private fun panes() {
    for ((w, h) in listOf(411 to 914, 914 to 411, 360 to 640, 600 to 960, 699 to 1200)) ok(
        Panes.of(w, h) == Panes(0, 0),
        "$w x $h: una cosa alla volta",
    )
    for ((w, h) in listOf(800 to 1280, 700 to 480, 1099 to 800)) ok(
        Panes.of(w, h).run { two && menu == 0 && list in 320..440 },
        "$w x $h: elenco e mail",
    )
    for ((w, h) in listOf(1280 to 800, 1100 to 700, 1920 to 1200)) ok(
        Panes.of(w, h).run { two && menu > 0 && w - menu - list >= 440 },
        "$w x $h: anche il menu, e alla mail resta posto",
    )
}

/** Ready-made replies, answers awaited, the automatic one, and the settings that come back from a file. */
private fun answers() {
    val words = { k: String, x: Array<out Any?> -> x.foldIndexed(k) { i, t, y -> t.replace("{$i}", y.toString()) } }
    val t = "Ciao {{destinatario}},\n\nsì & no: <ok>"
    ok(
        PlainText.of(PlainText.html(t)) == t &&
            PlainText.of("<div>uno<br>due</div><div><br /></div><p>tre</p>") == "uno\ndue\n\ntre" &&
            PlainText.of("") == "",
        "testo semplice e ritorno",
    )
    for (x in listOf("<div><b>uno</b></div>", "<div style=\"color:red\">uno</div>", "<div")) ok(
        PlainText.of(x) == null,
        "ha un suo stile: $x",
    )
    ok(Waiting.answerBy(0, 0) == null && Waiting.answerBy(0, 3) == "1970-01-04T00:00:00Z", "fino a quando si aspetta")
    ok(
        Waiting.DAYS.map { Waiting.daysName(it, words) } ==
            listOf("Un giorno", "2 giorni", "3 giorni", "Una settimana", "Due settimane"),
        "quanto si aspetta",
    )
    ok(
        Away.period(null, null, words) == "finché non la spegni" &&
            Away.period("a", "b", words) == "dal a al b" &&
            Away.period(null, "b", words) == "fino al b" &&
            Away.day("2026-02-30") == null &&
            Away.day("2026-12-24")?.dayOfMonth == 24,
        "quando vale la risposta automatica",
    )
}

fun main(a: Array<String>) {
    proxiesMayAsk()
    network(a.drop(1))
    ways(a.drop(1))
    tunnels()
    parcel()
    conversations()
    texts(a[0])
    calendar()
    themes()
    picks()
    sentAndPixel()
    logos()
    signIns()
    bigFiles()
    recipients()
    menuGestures()
    categories()
    touchedRecipients()
    buttonsSideBySide()
    stash()
    page(File(a[0], "../assets/writing"))
    appointments()
    panes()
    // The app's repository doesn't contain the site: the comparison is made only where the other repository is there
    // too, saying where with POSTA_SITE (its web/src folder).
    val src = System.getenv("POSTA_SITE")?.let(::File) ?: File(a[0], "../../web/src")
    tints(File(src, "core/util.ts").takeIf { it.exists() }?.readText())
    users()
    darken()
    invites()
    answers()
    sections(File(src, "settings/components/sections.tsx").takeIf { it.exists() }?.readText())
    val site = File(src, "mailboxes/accountForm.ts")
    if (site.exists()) providers(site.readText()) else println("servizi di posta: confronto con il sito saltato")
    println("Android: $n controlli passati, ${Texts.ALL.size} testi")
}
