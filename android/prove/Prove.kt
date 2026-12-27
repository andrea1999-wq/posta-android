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

private fun rete(a: List<String>) {
    for ((x, y) in listOf("posta.example.com" to "https://posta.example.com", " https://10.0.0.1:8443/x?y#z " to "https://10.0.0.1:8443", "HTTPS://Posta.Example.com:443/" to "https://posta.example.com", "" to null, "http://x.it" to null, "file:///etc/passwd" to null, "javascript:alert(1)" to null, "https://a:b@x.it" to null, "https://" to null, "https://x.it:99999" to null))
        ok(Rete.indirizzo(x) == y, "$x -> ${Rete.indirizzo(x)}")
    val b = "https://10.0.0.1:8443"
    ok(Rete.nostro("$b/api", b), "nostro")
    for (s in listOf("https://10.0.0.1/", "https://10.0.0.1:8443@evil.it/", "https://10.0.0.1:8443.evil.it/", "http://10.0.0.1:8443/", "about:blank", "blob:$b/x", null)) ok(!Rete.nostro(s, b), "non nostro $s")
    for (s in listOf("//evil.it", "/\\evil.it", "https://x", null, "javascript:1")) ok(Rete.percorso(s) == null, "percorso $s")
    ok(Rete.percorso("/x?y") == "/x?y", "percorso buono")
    val e = ArrayList<String>()
    Rete.eventi(": vivo\n\nevent: pronto\ndata: 12\n\nid: 3\nevent:avviso\ndata: {\"id\":1,\ndata: \"x\":2}\n\nevent: tronco\n".byteInputStream(), object : Rete.Ascolto { override fun vivo() {}; override fun evento(nome: String, dati: String) { e += "$nome=$dati" } })
    ok(e.toString() == "[pronto=12, avviso={\"id\":1,\"x\":2}]", e.toString())
    if (a.size > 1) {
        val r = Rete.prova(a[0], null); ok(!r.ok && r.errore == null && r.impronta == a[1], "impronta ${r.impronta} / ${r.errore}")
        ok(Rete.prova(a[0], r.chiave).ok, "con chiave"); val c = Rete.prova(a[0], "AAAA"); ok(!c.ok && "cambiato" in c.errore!!, "chiave diversa ${c.errore}")
        ok("non risponde" in Rete.prova("https://127.0.0.1:1", null).errore!!, "spento")
    }
}
private fun pacchetto() {
    val k = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair(); val pub = Base64.getEncoder().encodeToString(k.public.encoded)
    val corpo = "{\"versione\":\"1.0.0\"}\n"
    val firma = Signature.getInstance("SHA256withECDSA").run { initSign(k.private); update(corpo.toByteArray()); Base64.getEncoder().encodeToString(sign()) }
    ok(Pacchetto.verificato("$firma\n$corpo".toByteArray(), pub) == corpo, "firma buona")
    for (x in listOf("$firma\n$corpo ", "AAAA\n$corpo", corpo, "", "\n$corpo")) ok(Pacchetto.verificato(x.toByteArray(), pub) == null, "da rifiutare: $x")
    val s = "a".repeat(64)
    ok(Pacchetto("1.10.0", "Posta-1.10.0.apk", s, 9).buono("1.9.9"), "più nuova")
    ok(Pacchetto("1.0", "Posta-1.0.apk", s, 9).buono("0.22.6") && Pacchetto("1.1", "Posta-1.1.apk", s, 9).buono("1.0") && !Pacchetto("1.0", "x.apk", s, 9).buono("1.0.0"), "versioni con due numeri")
    for (p in listOf(Pacchetto("1.9.9", "x.apk", s, 9), Pacchetto("1.9.8", "x.apk", s, 9), Pacchetto("2.0.0", "../x.apk", s, 9), Pacchetto("2.0.0", "x.apk", "zz", 9), Pacchetto("2.0.0", "x.apk", s, 0), Pacchetto("2", "x.apk", s, 9), Pacchetto("2.0.0", null, null, 9))) ok(!p.buono("1.9.9"), "da rifiutare ${p.versione} ${p.file}")
    ok(!Pacchetto("2.0.0", "x.apk", s, 9).buono("boh"), "versione attuale strana")
    val giorno = 24 * 3600_000L
    ok(Pacchetto.daProporre("1.10", null, 0, giorno) && Pacchetto.daProporre("1.10", "1.9", giorno, giorno) && !Pacchetto.daProporre("1.10", "1.10", giorno, giorno + 5) && Pacchetto.daProporre("1.10", "1.10", giorno, 2 * giorno) && Pacchetto.daProporre("1.10", "1.10", giorno, 5), "versione rimandata: di nuovo dopo un giorno")
    ok(Pacchetto("1.10", "Posta-1.10.apk", s, 9).buono("1.9"), "1.10 viene dopo 1.9")
    for (t in listOf("anna/posta", " https://github.com/anna/posta/ ", "github.com/anna/posta.git", "https://github.com/anna/posta/releases", "https://www.github.com/anna/posta/releases/latest")) ok(Pacchetto.repo(t) == "anna/posta", "repo da: $t")
    for (t in listOf("", "anna", "http://github.com/anna/posta", "https://evil.example/anna/posta", "https://github.com.evil.example/a/b", "anna/..", "anna/posta/altro", "anna/po sta", "anna@github.com/a/b", "github.com/anna")) ok(Pacchetto.repo(t) == null, "non è una repo: $t")
    ok(Pacchetto.conGettone(java.net.URL("https://api.github.com/repos/a/b")), "token all'API")
    for (t in listOf("http://api.github.com/x", "https://github.com/x", "https://api.github.com.evil.example/x", "https://api.github.com:8443/x", "https://a@api.github.com/x", "https://release-assets.githubusercontent.com/x")) ok(!Pacchetto.conGettone(java.net.URL(t)), "token mai a: $t")
}
private fun conversazioni() {
    fun m(uid: Long, id: String?, oggetto: String, cartella: String = "INBOX", casella: String = "a", risponde: String? = null, citati: List<String> = emptyList(), da: String = "anna@example.com", nome: String = "", letto: Boolean = true) =
        Messaggio(Rif(casella, cartella, uid, "1"), id, risponde, citati, oggetto, listOf(Persona(nome, da)), emptyList(), uid * 1000, "", letto, false, false, false, "notification")
    ok(Conversazioni.oggettoBase("Re: [lista] AW:  Ciao   Mondo ") == "ciao mondo", "oggetto")
    val l = listOf(m(9, "<9>", "Re: Cena", risponde = "<5>", letto = false), m(8, "<8>", "Altro"), m(5, "<5>", "Cena"))
    val r = Conversazioni.raggruppa(l, listOf(m(7, "<7>", "Re: Cena", "Sent", citati = listOf("<5>"), da = "io@example.com"), m(3, "<3>", "Slegato", "Sent")))
    ok(r.map { x -> x.filo.map { it.rif.uid } } == listOf(listOf(5L, 7L, 9L), listOf(8L)), "gruppi ${r.map { x -> x.filo.map { it.rif.uid } }}")
    ok(r[0].membri.map { it.rif.uid }.toSet() == setOf(5L, 9L) && !r[0].letta && r[0].gruppo == "person" && r[1].gruppo == "notification", "membri e gruppo")
    ok(Conversazioni.raggruppa(listOf(m(2, "<x>", "Cena"), m(1, "<x>", "Cena", casella = "b")), emptyList()).size == 2, "mai fra caselle diverse")
    ok(Conversazioni.raggruppa(listOf(m(2, "<y>", "Altra cosa", risponde = "<x>"), m(1, "<x>", "Cena")), emptyList()).size == 2, "oggetto diverso")
    ok(Conversazioni.raggruppa(l, emptyList(), false).size == 3, "bozze separate")
    val mio = { s: String -> s == "io@example.com" }
    ok(Conversazioni.chi(r[0].filo, mio, "io") == "anna, io", "chi: " + Conversazioni.chi(r[0].filo, mio, "io"))
    ok(Conversazioni.chi(listOf(m(1, null, "", nome = "Anna Rossi")), mio, "io") == "Anna Rossi", "una sola")
    ok(Persona("Rossi, \"Anna\"", "a@example.com").intero == "\"Rossi, Anna\" <a@example.com>", "destinatario")
    ok(Dati.biscotto(listOf("altro=1; Path=/", "__Host-posta=abc; Path=/; HttpOnly")) == "__Host-posta=abc" && Dati.biscotto(listOf("__Host-posta=; Max-Age=0")) == null && Dati.biscotto(null) == null, "biscotto")
}
/** Ogni testo dell'app è tradotto, niente avanza e i segnaposto tornano. */
private fun testi(cartella: String) {
    fun posti(s: String) = Regex("\\{\\d\\}").findAll(s).map { it.value }.sorted().toList()
    val tutti = HashSet<String>()
    for (t in Testi.TUTTI) { ok(t.size == 3 && tutti.add(t[0]), "riga doppia o incompleta: ${t[0]}"); for (x in t) ok(x.isNotBlank() && posti(x) == posti(t[0]), "${t[0]} -> $x") }
    val codice = File(cartella).walk().filter { it.name.endsWith(".kt") && it.name != "Testi.kt" }.associate { it.name to it.readText() }
    val p = Regex("(?:\\btr\\(|\\bdi\\((?:c|a|this), |errore = |detto = )\"((?:[^\"\\\\]|\\\\.)*)\"")
    for ((f, s) in codice) for (m in p.findAll(s)) { val k = m.groupValues[1].replace("\\\"", "\""); ok(k in tutti, "da tradurre in $f: $k") }
    for (k in tutti) ok(codice.values.any { "\"" + k.replace("\"", "\\\"") + "\"" in it }, "non serve più: $k")
    ok(Testi.nella("de", "Scarico {0}…", "{0}\$1.pdf") == "Lade {0}\$1.pdf herunter…", "i valori non si rileggono")
    ok(Testi.nella("it", "Scarico {0}…", "x") == "Scarico x…" && Testi.nella("fr", "Chiudi") == "Chiudi", "italiano")
}
/** I servizi di posta sono gli stessi dell'interfaccia web. */
private fun fornitori(ts: String) {
    val l = Fornitori.tutti { it }; val righe = Regex("""id: '(\w+)', nome: (?:'([^']*)'|tr`([^`]*)`)""").findAll(ts).toList()
    ok(l.map { it.id } == righe.map { it.groupValues[1] }, "servizi: ${l.map { it.id }} / ${righe.map { it.groupValues[1] }}")
    l.forEachIndexed { i, f ->
        val m = righe[i]; val t = ts.substring(m.range.first, righe.getOrNull(i + 1)?.range?.first ?: ts.indexOf("const M365")); ok(f.nome == m.groupValues[2] + m.groupValues[3], f.nome)
        fun server(k: String) = Regex("""$k: (tls|starttls)\('([^']+)', (\d+)\)""").find(t)?.destructured?.let { (x, h, p) -> "$h:$p:$x" }
        for ((k, x) in listOf("imap" to f.imap, "smtp" to f.smtp)) ok(server(k) == x?.run { "$host:$porta:$tls" }, "${f.id} $k ${server(k)}")
        val domini = if ("domini: YAHOO" in t) yahoo(ts) else Regex("""'([^']+)'""").findAll(t.substringAfter("domini: [").substringBefore("]")).map { it.groupValues[1] }.toList(); ok(domini == f.domini, "${f.id} domini")
        for ((k, x) in listOf("principale: true" to f.primo, "appendSent: true" to f.copia, "perApp: true" to f.perApp, "senzaDominio: true" to f.senzaDominio, "chiuso: " to (f.chiuso != null), "nota: " to (f.nota != null))) ok((k in t) == x, "${f.id} $k")
        ok(Regex("""oauth: '(\w+)'""").find(t)?.groupValues?.get(1) == f.sito && Regex("""link: '([^']+)'""").find(t)?.groupValues?.get(1) == f.link, "${f.id} sito o link")
    }
    ok(Fornitori.delServer(l, "smtp.office365.com")?.id == "m365" && Fornitori.delServer(l, "imap.gmail.com")?.id == "gmail" && Fornitori.delServer(l, "x.example.com") == null, "dal server")
    ok(Fornitori.di(l, "a@Libero.it ")?.id == "libero" && Fornitori.di(l, "libero.it") == null, "dall'indirizzo")
}
/** YAHOO is built from pieces: the full names, then the countries of each ending. */
private fun yahoo(ts: String): List<String> {
    val y = ts.substringAfter("YAHOO = [").substringBefore("\n];"); fun nomi(s: String) = Regex("""'([^']+)'""").findAll(s).map { it.groupValues[1] }.toList()
    return nomi(y.substringBefore("...[")) + Regex("""\.\.\.\[([^\]]*)\]\.map\(\(p\) => `([^$]*)\$""").findAll(y).flatMap { m -> nomi(m.groupValues[1]).map { m.groupValues[2] + it } }
}
private fun calendario() {
    val m = Giorni.mese(java.time.LocalDate.of(2026, 12, 26)); ok(m.first().toString() == "2026-11-30" && m.last().toString() == "2027-01-03" && m.size == 35, "mese $m")
    val g = java.time.LocalDate.of(2026, 12, 26); val x = Modulo.nuovo("c", g, g.atTime(23, 40)); ok(x.alleDa.hour == 23 && x.al == g.plusDays(1) && x.alleA.hour == 0, "ultima ora")
    val y = x.copy(titolo = "x").conInizio(g.plusDays(2), java.time.LocalTime.of(8, 30)); ok(y.al == g.plusDays(2) && y.alleA.toString() == "09:30" && y.errore(null) == null, "durata")
    ok(x.errore(null) != null && y.copy(al = g).errore(null) != null && y.copy(ripeti = "daily", finoAl = g).errore(null) != null, "errori")
}
private fun temi() {
    ok(Temi.TUTTI.keys.toList() == listOf("light", "white", "sepia", "dark", "amoled", "gray", "darcula", "dracula", "nord"), "temi ${Temi.TUTTI.keys}")
    ok(Temi.notte("sepia") == false && Temi.notte("nord") == true && Temi.notte("system") == null && Temi.notte(null) == null, "chiari e scuri")
    // I colori sono pieni, e nel riquadro del suo tema il testo si legge.
    for ((k, t) in Temi.TUTTI) {
        ok(t.colori.values.all { it ushr 24 == 0xFFL }, "$k trasparente")
        val s = t.colori["superficie"] ?: continue; val x = t.colori["testo"] ?: if (t.notte) 0xFFFFFFFF else 0xFF000000
        fun luce(c: Long) = listOf(16 to .2126, 8 to .7152, 0 to .0722).sumOf { (d, p) -> val y = ((c shr d) and 255) / 255.0; p * if (y <= .03928) y / 12.92 else Math.pow((y + .055) / 1.055, 2.4) }
        val (a, b) = listOf(luce(s), luce(x)).sortedDescending(); ok((a + .05) / (b + .05) >= 7, "$k si legge male")
    }
}
private fun inviatiEPixel() {
    ok(Posta.almeno("0.22.5", "0.22.5") && Posta.almeno("0.23.0", "0.22.5") && Posta.almeno("1.0", "0.22.5") && listOf("0.22.4", "0.9.9", "", "x").none { Posta.almeno(it, "0.22.5") }, "bozze unite solo con un server che le conosce")
    for ((q, uso) in listOf(Dove.INVIATI to "sent", Dove.SPAM to "junk", Dove.CESTINO to "trash", Dove.BOZZE to "drafts", Dove.STELLE to "flagged")) ok(Dove(null, q).let { it.unica && it.uso == uso } && !Dove("c", q).unica, "di tutte le caselle: $q")
    ok(Dove().run { !unica && uso == "inbox" } && !Dove(null, "\\Altro").unica, "la posta in arrivo di tutte")
    ok(Pagina.senzaBuio("@media (prefers-color-scheme: dark) { p { color: white } } @media screen and ( Prefers-Color-Scheme:light ) { a { } }") == "@media (max-width: 0px) { p { color: white } } @media screen and (min-width: 0px) { a { } }", "tema scuro della mail su foglio chiaro")
    ok(Pagina.senzaBuio(":root { color-scheme: light dark; margin: 0 } a { Color-Scheme:dark }") == ":root {  margin: 0 } a { }", "la mail non dichiara di saper fare il tema scuro")
    ok(Pagina.senzaAvviso("<p>Ciao</p><p style=\"x\" class=\"posta-avviso\">Questo messaggio dice se lo apri.</p><p class=\"altro\">resta</p>") == "<p>Ciao</p><p class=\"altro\">resta</p>", "avviso del pixel")
}
/** What the reply buttons, the interface size and "Do not disturb" decide. */
private fun scelte() {
    fun p(vararg x: String) = x.map { Persona("", it) }
    val mio = { x: String -> x.lowercase() in setOf("io@example.com", "io2@example.com") }
    ok(!aTutti(p("a@example.com"), p(), p("Io@example.com"), mio) && !aTutti(p("a@example.com"), p(), p("io@example.com", "io2@example.com", "A@example.com"), mio), "un solo indirizzo, i miei non contano")
    ok(aTutti(p("a@example.com"), p(), p("io@example.com", "b@example.com"), mio) && aTutti(p("a@example.com"), p("b@example.com"), p("lista@example.com"), mio), "più di un indirizzo")
    ok(!aTutti(p("io@example.com"), p("io@example.com"), p("a@example.com"), mio) && aTutti(p("io@example.com"), p(), p("a@example.com", "b@example.com"), mio) && !aTutti(p("no-reply@example.com"), p("aiuto@example.com"), p(), mio), "scritte da me, o con un altro indirizzo per rispondere")
    ok(Pagina.doveCita("<p>Ciao</p><p>---------- Messaggio inoltrato ----------<br>Da: a</p><div>x</div>") == 11 && Pagina.doveCita("<p>Ciao</p><blockquote type=\"cite\">x</blockquote>") == 11 && Pagina.doveCita("<p>Ciao ---------- a tutti</p>") == -1, "una bozza inoltrata ritrova l'originale")
    ok(Pagina.vuoto("<p><br></p> &nbsp;") && !Pagina.vuoto("<p>x</p>") && !Pagina.vuoto("<img alt=x>"), "originale cancellato tutto")
    ok(listOf(80, 100, 130).all { Dati.giusta(it) == it } && listOf(0, 79, 131, -5).all { Dati.giusta(it) == 100 } && (Dati.SCALA_MAX - Dati.SCALA_MIN) % Dati.SCALA_PASSO == 0 && (100 - Dati.SCALA_MIN) % Dati.SCALA_PASSO == 0, "dimensione dell'interfaccia")
    ok(Avvisi.manca(false, false, false) == null && Avvisi.manca(true, false, true) == null && Avvisi.manca(true, true, true) == null && Avvisi.manca(true, false, false) == "permesso" && Avvisi.manca(true, true, false) == "canale", "che cosa manca per il Non disturbare")
}
/** Mailbox colours: the suggested one is never already taken, and is far from the others. */
private fun tinte(util: String?) {
    ok(Tinte.COLORI.size == 24 && Tinte.COLORI.toSet().size == 24 && Tinte.COLORI.all(Tinte::valido), "24 tonalità diverse")
    ok(Tinte.suggerisci(emptyList()) == Tinte.COLORI[0] && Tinte.suggerisci(listOf("rosso", "")) == Tinte.COLORI[0], "senza altre caselle, il primo")
    val usati = ArrayList<String>()
    repeat(8) { val c = Tinte.suggerisci(usati); ok(usati.none { Tinte.distanza(it, c) < Tinte.SIMILI }, "$c somiglia a uno di $usati"); usati += c }
    ok(Tinte.distanza("#3b82f6", "#3B82F6") == 0.0 && Tinte.distanza("#3b82f6", "#3b82f0") < Tinte.SIMILI && Tinte.distanza("#000000", "#ffffff") in .99..1.01, "distanze")
    ok(!Tinte.valido("#12345") && !Tinte.valido("blu") && !Tinte.valido("#12345g"), "colori non validi")
    if (util != null) ok(Regex("'(#[0-9a-f]{6})'").findAll(util.substringAfter("ACCOUNT_COLORS").substringBefore("]")).map { it.groupValues[1] }.toList() == Tinte.COLORI, "colori diversi dal sito")
}
private fun accessi() {
    ok(Avvisi.messaggio("/?open=a-1.7.42")?.let { it.casella == "a-1" && it.cartella == "INBOX" && it.validita == "7" && it.uid == 42L } == true, "messaggio dell'avviso")
    for (x in listOf("/", "/?settings=sicurezza", "/?outbox=1", "/?open=a.7", "/?open=a.7.x", "https://x/?open=a.7.4")) ok(Avvisi.messaggio(x) == null, "avviso senza messaggio: $x")
    ok(Allegati.eMessaggio("Inoltro.EML", "") && Allegati.eMessaggio("x", "message/rfc822") && !Allegati.eMessaggio("conto.pdf", "application/pdf"), "allegati che sono messaggi")
    ok(Peso.entrano(listOf(6, 6, 1, -1), 12, 20) == listOf(true, false, true, true) && Peso.entrano(listOf(30, 4), 0, 25) == listOf(false, true) && Peso.entrano(listOf(900), 0, -1) == listOf(true), "peso degli allegati")
    ok((0..2).map { n -> Peso.unisci("Parte", Peso.conAllegati(n, 1048576) { t, x -> x.foldIndexed(t) { i, s, y -> s.replace("{$i}", y.toString()) }.replace(",", ".") }) } == listOf("Parte", "Parte · con 1 allegato (1.0 MB)", "Parte · con 2 allegati (1.0 MB)"), "partenza con allegati")
    // Big files in pieces: it goes on from where the server says, tries again if the network drops, stops when told.
    fun carico(fermo: () -> Boolean = { false }, uno: (Int, Long, Int) -> Carico.Punto): Pair<List<Pair<Long, Int>>, String> {
        val l = ArrayList<Pair<Long, Int>>()
        return l to try { Carico.manda(25, 10, fermo, {}, {}, IllegalStateException("blocco")) { da, n -> l += da to n; uno(l.size, da, n) } } catch (e: Exception) { e.javaClass.simpleName + (e.message ?: "") }
    }
    val bene = { da: Long, n: Int -> Carico.Punto(da + n, if (da + n == 25L) "link" else null) }
    ok(carico { _, da, n -> bene(da, n) } == listOf(0L to 10, 10L to 10, 20L to 5) to "link", "file grande a pezzi")
    ok(carico { k, da, n -> if (k == 2) throw java.io.IOException() else if (k == 3) Carico.Punto(14, null) else bene(da, n) } == listOf(0L to 10, 10L to 10, 10L to 10, 14L to 10, 24L to 1) to "link", "file grande dopo una caduta")
    ok(carico { _, _, _ -> throw Api.Errore("spazio", 502, false, false) } == listOf(0L to 10) to "Errorespazio", "file grande rifiutato")
    ok(carico { _, _, _ -> throw java.io.IOException("rete") }.first.size == 6 && carico { _, _, _ -> Carico.Punto(0, null) }.second.endsWith("blocco"), "file grande: non insiste per sempre")
    var via = false; ok(carico({ via }) { _, da, n -> via = true; bene(da, n) } == listOf(0L to 10) to "Fermato", "file grande fermato")
    ok(Dove().arrivoUnico && !Dove("a").arrivoUnico && listOf(Dove.SPAM, Dove.CESTINO, Dove.STELLE).none { Dove(cartella = it).arrivoUnico || Dove(cartella = it).uso == "inbox" } && Dove().uso == "inbox", "posta in arrivo di tutte le caselle")
    // Recipients: commas in names don't divide, and each row stands by itself.
    val scritti = "\"Rossi, Anna\" <anna@example.com>, bruno@example.com; Carla"
    "a@example.com, b@example.com,".let { s ->
        ok(Indirizzi.daChiudere(s, listOf(0..14)).map { s.substring(it.first, it.last) } == listOf("b@example.com"), "un indirizzo scritto dopo un riquadro ha il suo")
        ok(Indirizzi.daChiudere(s, listOf(0..14, 15..28)).isEmpty() && Indirizzi.daChiudere(s, emptyList()).size == 2, "un riquadro non si fa due volte")
    }
    ok(Tiro.giu(2f, 3f, 8f) == null && Tiro.giu(3f, 20f, 8f) == true && Tiro.giu(20f, 20f, 8f) == false && Tiro.giu(0f, -20f, 8f) == false, "un riquadro si prende solo verso il basso")
    ok(!Tiro.chiude(100f, 700f, 0f) && Tiro.chiude(230f, 700f, 0f) && Tiro.chiude(40f, 700f, 1f) && !Tiro.chiude(10f, 700f, 3f) && !Tiro.chiude(400f, 700f, -1f), "un riquadro si chiude se tirato abbastanza o in fretta")
    ok(Indirizzi.finiti(scritti).map { scritti.substring(it.first, it.last).trim() } == listOf("\"Rossi, Anna\" <anna@example.com>", "bruno@example.com"), "destinatari finiti")
    ok(listOf("anna@example.com ", "Anna Rossi <anna@example.com> ").all(Indirizzi::chiusoDaSpazio) && listOf("anna@example.com", "Anna ", "Anna Rossi ", "anna@ ", " ", "").none(Indirizzi::chiusoDaSpazio), "spazio dopo un indirizzo")
    Indirizzi.leggi("\"Rossi, Anna\" <anna@example.com>").let { ok(it.nome == "Rossi, Anna" && it.indirizzo == "anna@example.com" && Indirizzi.valido(it.indirizzo) && !Indirizzi.valido("bruno"), "destinatario letto") }
    ok(Indirizzi.righe(listOf(Persona("Anna", "anna@example.com")), emptyList(), listOf(Persona("", "b@example.com"), Persona("", "c@example.com")), listOf(Persona("", "d@example.com"))) { it } == listOf("Da" to listOf("Anna <anna@example.com>"), "A" to listOf("(nascosti)"), "Cc" to listOf("b@example.com", "c@example.com"), "Ccn" to listOf("d@example.com")), "A, Cc e Ccn divisi")
    ok(Stampa.nome("Re: conto 3/2026 \"finale\"?") == "Re conto 3 2026 finale" && Stampa.nome(" ") == "Posta", "nome del PDF")
    Stampa.testa("Conto <b>", listOf("Da:" to "Anna & C. <anna@example.com>")).let { ok("Conto &lt;b&gt;" in it && "Anna &amp; C. &lt;anna@example.com&gt;" in it && "Cc:" !in it, "testa della stampa") }
    fun parte(ms: Long) = Attesa.partenza(ms) { t, x -> t.replace("{0}", x.toString()) }
    ok(parte(14_200) == "Parte fra 15 secondi" && parte(600) == "Parte fra 1 secondo" && parte(125_000) == "Parte fra 2:05 minuti", "conto alla rovescia dell'invio")
    // The menu pulled in with the finger: sideways only, in the right direction, and a flick is enough.
    ok(Cassetto.verso(5f, 2f, 16, false) == null && Cassetto.verso(40f, 6f, 16, false) == true && Cassetto.verso(-40f, 6f, 16, false) == false && Cassetto.verso(10f, 40f, 16, false) == false, "menu: apre solo verso destra")
    ok(Cassetto.verso(-40f, 6f, 16, true) == true && Cassetto.verso(40f, 6f, 16, true) == false, "menu: chiude solo verso sinistra")
    ok(Avvisi.muta(160_000, true) && !Avvisi.muta(160_000, false) && !Avvisi.muta(100_000, true) && Avvisi.muta(300_000, false), "avvisi: quando rifare il collegamento")
    ok(Moto.durata(1f, false) == 280L && Moto.durata(-1f, false) == 280L && Moto.durata(.5f, true) == 160L && Moto.durata(0f, true) == 140L, "menu: quanto dura lo scorrimento")
    ok(Cassetto.resta(.6f, 0f) && !Cassetto.resta(.4f, 0f) && Cassetto.resta(.1f, 900f) && !Cassetto.resta(.9f, -900f), "menu: resta aperto o no")
    ok(Moto.arrivate(listOf(3, 2, 1), listOf(5, 4, 3, 2, 1, 0)) == setOf(5, 4) && Moto.arrivate(listOf(3, 2), listOf(3, 2, 1)).isEmpty() && Moto.arrivate(listOf(3), (20 downTo 3).toList()).isEmpty() && Moto.arrivate(emptyList(), listOf(1)).isEmpty(), "righe appena arrivate")
    // The categories: what the menu shows, how they are asked for and how many are to read.
    val temi = listOf(Argomento("bills", "Bollette", true, 3, 2), Argomento("travel", "Viaggi", true, 0, 0), Argomento("abc", "Casa", false, 0, 0))
    ok(Argomento.visibili(temi).map { it.id } == listOf("bills", "abc"), "categorie nel menu")
    ok(Argomento.visibili(temi.map { it.copy(nascosta = it.id == "bills") }).map { it.id } == listOf("abc"), "una categoria nascosta resta fuori dal menu")
    temi.map { it.copy(tutti = 0, nuovi = 0) }.let { vuoti ->
        ok(Argomento.aggiorna(temi, vuoti, true) == temi && Argomento.aggiorna(temi, vuoti, false) == vuoti && Argomento.aggiorna(emptyList(), vuoti, true) == vuoti, "mentre il server prepara restano gli ultimi numeri")
    }
    ok(temi[0].icona == R.drawable.i_ricevuta && temi[2].icona == R.drawable.i_gruppo, "icona della categoria")
    Dove(cartella = Dove.ARGOMENTO + "bills").let { ok(it.argomento == "bills" && it.insieme && !it.unica && !it.arrivoUnico && it.uso == "topic", "elenco di una categoria") }
    ok(Dove().arrivoUnico && !Dove().insieme && Dove("a").argomento == null && Dove(cartella = Dove.SPAM).insieme, "gli altri elenchi")
    Posta.argomenti = temi; Posta.stelle = 4
    ok(Posta.daLeggere(Dove(cartella = Dove.ARGOMENTO + "bills")) == 2 && Posta.daLeggere(Dove(cartella = Dove.STELLE)) == 4 && Posta.daLeggere(Dove(cartella = Dove.INVIATI)) == 0, "quante da leggere, anche nelle contrassegnate")
    Posta.argomenti = emptyList(); Posta.stelle = 0
    ok(Moto.sparite(listOf(3, 2, 1), listOf(3, 1)) == setOf(2) && Moto.sparite(listOf(1), emptyList()) == setOf(1) && Moto.sparite((1..50).toList(), listOf(99)).isEmpty() && Moto.sparite(listOf(2), listOf(3, 2)).isEmpty(), "righe appena sparite")
    ok(Api.irraggiungibile(Api.Errore("HTTP 502", 502)) && Api.irraggiungibile(java.net.ConnectException()) && Api.irraggiungibile(java.net.SocketTimeoutException()), "server che non risponde")
    ok(!Api.irraggiungibile(Api.Errore("La casella non risponde", 502)) && !Api.irraggiungibile(Api.Errore("HTTP 500", 500)) && !Api.irraggiungibile(Api.Uscito()) && !Api.irraggiungibile(javax.net.ssl.SSLException("x")), "gli errori che il server spiega restano")
    // A touched recipient shows the address the name was hiding, and the name again.
    for (q in listOf("da:anna@example.com", "da: anna@example.com", "fattura FROM:anna@example.com luce", "von : anna@example.com")) ok(Filtro.DA.valore(q) == "anna@example.com", "filtro $q")
    for (q in listOf("Re: ciao", "agenda:x", "da:", "https://example.com")) ok(Filtro.DA.valore(q) == null, "non un filtro: $q")
    ok(Filtro.OGGETTO.valore("betreff: \"due parole\"") == "due parole" && Filtro.ALLEGATI.valore("hat:anhang") != null && Filtro.NON_LETTI.valore("è:nonletto") != null && Filtro.STELLA.valore("è:nonletto") == null, "filtri nelle tre lingue")
    ok(Filtro.DA.con("fattura from:x", "de", "y@example.com") == "fattura von:y@example.com" && Filtro.OGGETTO.con("", "en", "due parole") == "subject:\"due parole\"" && Filtro.NON_LETTI.senza("fattura is:unread luce") == "fattura luce", "filtri messi e tolti")
    ok(Filtro.scrivendo("fattura da: pep") == ("pep" to true) && Filtro.scrivendo("pep") == ("pep" to false) && Filtro.conPersona("fattura to:pep", "p@example.com") == "fattura to:p@example.com" && Filtro.conPersona("pep", "p@example.com") == "p@example.com", "contatti suggeriti")
    ok(Filtro.recenti(listOf("la città", "Citta di mare", "treno"), "citta", 5) == listOf("Citta di mare", "la città") && Filtro.aggiungi(listOf("a", "Treno"), "treno") == listOf("treno", "a") && Filtro.aggiungi((1..60).map { "n$it" }, "x").size == 50, "ricerche recenti")
    ok(!Impostazioni.inVista(true, false, false) && Impostazioni.inVista(true, true, false) && Impostazioni.inVista(true, false, true) && !Impostazioni.inVista(false, true, true), "accessi in vista solo se c'è da sistemare")
    ok(Moto.rotella(0f, 60) == -60f && Moto.rotella(.5f, 60) == -30f && Moto.rotella(3f, 60) == 0f, "rotella: scende con il dito e si ferma al suo posto")
    ok(Foto.nome("a@example.com", "1") == Foto.nome("a@example.com", "1") && Foto.nome("a@example.com", "1") != Foto.nome("a@example.com", "2") && Foto.nome("a@example.com", "1").matches(Regex("[0-9a-f]{32}")), "nome del file di una foto")
    ok(Persona("", "a@example.com").foto == null, "foto di cui il server non dice niente")
    // Buttons side by side: as they are, then narrower, and stacked only if a word doesn't fit.
    ok(Affiancati.larghezze(listOf(100, 150), listOf(80, 90), 260) == listOf(100, 150) && Affiancati.larghezze(listOf(100, 150), listOf(80, 90), 210) == listOf(90, 120) && Affiancati.larghezze(listOf(100, 150), listOf(80, 90), 160) == null, "tasti affiancati")
    Persona("Anna", "anna@example.com").let { ok(Indirizzi.mostrato(it, false) == "Anna" && Indirizzi.mostrato(it, true) == "anna@example.com" && Indirizzi.nasconde(it) && !Indirizzi.nasconde(Persona("", "b@example.com")), "indirizzo dietro il nome") }
    ok(Avvisi.azioni("482913").let { it.size == 3 && it[0].first == Avvisi.COPIA } && Avvisi.azioni(null).none { it.first == Avvisi.COPIA }, "codice da copiare nell'avviso")
    ok(Accessi.idMicrosoft(" 01234567-89ab-cdef-0123-456789ABCDEF ") && !Accessi.idMicrosoft("01234567-89ab-cdef-0123") && !Accessi.idMicrosoft(""), "ID di Microsoft")
    ok(Accessi.progetto("12345-abc.apps.googleusercontent.com") == "12345" && Accessi.progetto("abc") == null && Accessi.progetto(null) == null, "progetto di Google")
}
private fun loghi() {
    val l = Fornitori.tutti { it }
    ok(l.filter { it.primo }.all { Loghi.pieno(it.id) != 0 }, "prime scelte senza logo")
    ok(Loghi.pieno("m365") == R.drawable.s_microsoft && Loghi.pieno("inventato") == 0, "logo condiviso o assente")
    // Outlook resta fra le prime scelte anche se il server non lo ha ancora acceso.
    ok(l.take(3).map { it.id } == listOf("gmail", "outlook", "m365") && l.take(3).all { it.primo }, "prime scelte")
}
private fun scorta() {
    val k = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES"); val g = 86_400_000L
    val b = Scorta.chiudi(k, "m uno", "{\"a\":\"perché\"}", g)
    ok("perch" !in String(b, Charsets.ISO_8859_1) && Scorta.riapri(k, "m uno", b, g + 1) == "{\"a\":\"perché\"}", "scorta: andata e ritorno")
    ok(Scorta.riapri(k, "m due", b, g + 1) == null && Scorta.riapri(k, "m uno", b, 9 * g) == null && Scorta.riapri(k, "m uno", b.copyOf(20), g) == null && Scorta.riapri(k, "m uno", ByteArray(3), g) == null, "scorta: di altri, vecchia o rotta")
    ok(Scorta.nome(k, "a").length == 32 && Scorta.nome(k, "a") != Scorta.nome(k, "b"), "scorta: nomi")
    ok(Scorta.via(listOf(Triple("a", 40L, 3L), Triple("b", 40L, 1L), Triple("c", 40L, 2L)), 100) == listOf("b") && Scorta.via(listOf(Triple("a", 40L, 1L)), 100).isEmpty(), "scorta: escono le meno usate")
    ok(Scorta.elenco(Dove(cerca = " Ciao")) == Scorta.elenco(Dove(cerca = "ciao")) && Scorta.elenco(Dove()) != Scorta.elenco(Dove(nonLetti = true)), "scorta: elenchi diversi")
}
fun main(a: Array<String>) {
    rete(a.drop(1)); pacchetto(); conversazioni(); testi(a[0]); calendario(); temi(); scelte(); inviatiEPixel(); loghi(); accessi(); scorta()
    // Nel repo dell'app il sito non c'è: il confronto si fa solo dove c'è anche l'altro repo, dicendo dove con POSTA_SITO (la sua cartella web/src).
    val src = System.getenv("POSTA_SITO")?.let(::File) ?: File(a[0], "../../web/src"); tinte(File(src, "util.ts").takeIf { it.exists() }?.readText())
    val sito = File(src, "accountForm.ts"); if (sito.exists()) fornitori(sito.readText()) else println("servizi di posta: confronto con il sito saltato")
    println("Android: $n controlli passati, ${Testi.TUTTI.size} testi")
}
