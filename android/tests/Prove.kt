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

private fun cassa() {
    for (s in listOf("2026-12-01", "1/12/2026", "1.12.26")) ok(Scorta.giorno(s) == java.time.LocalDate.of(2026, 12, 1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), "giorno $s")
    for (s in listOf("ieri", "31/2/2026", "")) ok(Scorta.giorno(s) == null, "non è un giorno: $s")
    val d = java.nio.file.Files.createTempDirectory("cassa").toFile(); val k = ByteArray(32) { it.toByte() }
    try {
        val x = Cassa(File(d, "x"), k); val testo = "Ciao Anna, ".repeat(500)
        x.metti("uno", "corpo", testo.toByteArray()); x.metti("uno", "allegato", ByteArray(0)); x.metti("due", "corpo", byteArrayOf(1, 2, 3))
        ok(String(x.prendi("uno", "corpo")!!) == testo && x.prendi("uno", "allegato")!!.isEmpty() && x.prendi("tre", "corpo") == null, "si rilegge"); ok(x.ha("due", "corpo") && !x.ha("due", "altro"), "c'è")
        val file = File(d, "x").listFiles()!!; ok(file.size == 3 && file.none { f -> "Ciao" in f.readBytes().toString(Charsets.ISO_8859_1) || "uno" in f.name || "corpo" in f.name }, "niente in chiaro")
        ok(Cassa(File(d, "x"), ByteArray(32)).let { it.prendi("uno", "corpo") == null }, "con un'altra chiave non si trova")
        // One file in the place of another, or changed: refused.
        val (a, b) = file.filter { it.length() > 0 }.sortedBy { it.length() }.let { it.first() to it.last() }; val prima = b.readBytes(); b.writeBytes(a.readBytes()); ok(x.prendi("uno", "corpo") == null, "scambiato"); b.writeBytes(prima.also { it[40] = (it[40] + 1).toByte() }); ok(x.prendi("uno", "corpo") == null, "rovinato")
        x.metti("uno", "corpo", testo.toByteArray()); File(d, "x").listFiles()!!.forEach { it.setLastModified(1000) }; x.sfoltisci(5000, listOf("due")); ok(!x.ha("uno", "corpo") && !x.ha("uno", "allegato") && x.ha("due", "corpo"), "via i vecchi")
        x.togli(listOf("due")); ok(!x.ha("due", "corpo") && x.peso == 0L, "tolto")
        x.metti("uno", "corpo", byteArrayOf(1)); x.svuota(); x.metti("uno", "corpo", byteArrayOf(1)); ok(!File(d, "x").exists() && x.prendi("uno", "corpo") == null, "dopo svuotata non si scrive più")
    } finally { d.deleteRecursively() }
}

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
    for (p in listOf(Pacchetto("1.9.9", "x.apk", s, 9), Pacchetto("1.9.8", "x.apk", s, 9), Pacchetto("2.0.0", "../x.apk", s, 9), Pacchetto("2.0.0", "x.apk", "zz", 9), Pacchetto("2.0.0", "x.apk", s, 0), Pacchetto("2.0", "x.apk", s, 9), Pacchetto("2.0.0", null, null, 9))) ok(!p.buono("1.9.9"), "da rifiutare ${p.versione} ${p.file}")
    ok(!Pacchetto("2.0.0", "x.apk", s, 9).buono("boh"), "versione attuale strana")
    for (t in listOf("anna/posta", " https://github.com/anna/posta/ ", "github.com/anna/posta.git", "https://github.com/anna/posta/releases", "https://www.github.com/anna/posta/releases/latest")) ok(Pacchetto.repo(t) == "anna/posta", "repo da: $t")
    for (t in listOf("", "anna", "http://github.com/anna/posta", "https://evil.example/anna/posta", "https://github.com.evil.example/a/b", "anna/..", "anna/posta/altro", "anna/po sta", "anna@github.com/a/b", "github.com/anna")) ok(Pacchetto.repo(t) == null, "non è una repo: $t")
    val ora = 100 * 3600_000L; ok(Pacchetto.daProporre("1.2.0", null, 0, ora) && !Pacchetto.daProporre("1.2.0", "1.2.0", ora - 3600_000, ora) && Pacchetto.daProporre("1.2.0", "1.2.0", ora - 25 * 3600_000, ora) && Pacchetto.daProporre("1.3.0", "1.2.0", ora, ora) && Pacchetto.daProporre("1.2.0", "1.2.0", ora + 9, ora), "quando si ripropone")
    fun va(u: String) = Pacchetto.conGettone(java.net.URL(u))
    ok(va("https://api.github.com/repos/a/b") && !va("http://api.github.com/x") && !va("https://github.com/a/b") && !va("https://api.github.com.evil.example/") && !va("https://x@api.github.com/") && !va("https://api.github.com:444/"), "il token va solo a GitHub")
}
private fun conversazioni() {
    ok(bloccati(listOf("a.pdf","b.doc"),listOf("b.doc")) == listOf("b.doc") && bloccati(listOf("a.pdf"), emptyList()).isEmpty(), "allegati bloccati")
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
    for (q in listOf("da:anna@example.com", "da: anna@example.com", "fattura FROM:anna@example.com luce", "von : anna@example.com")) ok(Filtro.DA.valore(q) == "anna@example.com", "filtro $q")
    for (q in listOf("Re: ciao", "agenda:x", "da:", "https://example.com")) ok(Filtro.DA.valore(q) == null, "non un filtro: $q")
    ok(Filtro.OGGETTO.valore("betreff: \"due parole\"") == "due parole" && Filtro.ALLEGATI.valore("hat:anhang") != null && Filtro.NON_LETTI.valore("è:nonletto") != null && Filtro.STELLA.valore("è:nonletto") == null, "filtri nelle tre lingue")
    ok(Filtro.DA.con("fattura from:x", "de", "y@example.com") == "fattura von:y@example.com" && Filtro.OGGETTO.con("", "en", "due parole") == "subject:\"due parole\"" && Filtro.NON_LETTI.senza("fattura is:unread luce") == "fattura luce", "filtri messi e tolti")
    ok(Filtro.scrivendo("fattura da: pep") == ("pep" to true) && Filtro.scrivendo("pep") == ("pep" to false) && Filtro.conPersona("fattura to:pep", "p@example.com") == "fattura to:p@example.com" && Filtro.conPersona("pep", "p@example.com") == "p@example.com", "contatti suggeriti")
    ok(Filtro.recenti(listOf("la città", "Citta di mare", "treno"), "citta", 5) == listOf("Citta di mare", "la città") && Filtro.aggiungi(listOf("a", "Treno"), "treno") == listOf("treno", "a") && Filtro.aggiungi((1..60).map { "n$it" }, "x").size == 50, "ricerche recenti")
    ok(listOf(79, 80, 100, 130, 131).map(Dati::giusta) == listOf(100, 80, 100, 130, 100), "dimensione dell'interfaccia")
    ok(Dati.biscotto(listOf("altro=1; Path=/", "__Host-posta=abc; Path=/; HttpOnly")) == "__Host-posta=abc" && Dati.biscotto(listOf("__Host-posta=; Max-Age=0")) == null && Dati.biscotto(null) == null, "biscotto")
}
/** Gli stessi controlli di web/test/scuro.test.ts. */
private fun scuro() {
    val t = Scuro(0x1b202a, 0xe9edf6)
    ok(Scuro.leggi("#fff")!!.toList() == listOf(1.0, 1.0, 1.0, 1.0) && Scuro.leggi("rgb(255 0 0 / 50%)")!!.toList() == listOf(1.0, 0.0, 0.0, .5) && Scuro.leggi("White") != null, "colori")
    ok(Scuro.leggi("hsl(120, 100%, 50%)")!!.map { Math.round(it * 1000) } == listOf(0L, 1000L, 0L, 1000L), "hsl")
    for (x in listOf("inherit", "transparent", "currentcolor", "#12", "rgb(1,2)", "var(--x)", "solid")) ok(Scuro.leggi(x) == null, x)
    fun luce(c: String) = Scuro.leggi(c)!!.map { if (it <= .04045) it / 12.92 else Math.pow((it + .055) / 1.055, 2.4) }.let { .2126 * it[0] + .7152 * it[1] + .0722 * it[2] }
    fun contrasto(a: String, b: String): Double { val x = luce(a); val y = luce(b); return (maxOf(x, y) + .05) / (minOf(x, y) + .05) }
    ok(contrasto(t.colore("#ffffff", false), "#1b202a") < 1.03 && contrasto(t.colore("#000", true), "#e9edf6") < 1.03, "bianco e nero")
    for ((s, f) in listOf("#202124" to "#fff", "#5f6368" to "#f8f9fa", "#4285f4" to "#fff", "#333" to "#fff3cd", "#000" to "#ffff00", "#fff" to "#0b57d0", "navy" to "white", "#fff" to "#111")) ok(contrasto(t.colore(s, true), t.colore(f, false)) > 4, "$s su $f")
    ok(t.css("background:#0b57d0;color:#ffffff") == "background:#0b57d0;color:#ffffff" && t.css("a:hover{padding:0}.red #fff{margin:0 auto}") == "a:hover{padding:0}.red #fff{margin:0 auto}", "da non toccare")
    val u = t.css(".a{background:#fff url(\"data:image/png;base64,color:red;#fff\") no-repeat}"); ok("url(\"data:image/png;base64,color:red;#fff\") no-repeat" in u && "background-blend-mode:multiply" in u && "background:#fff" !in u, u)
    val h = t.html("<table bgcolor=\"ffffff\" width=\"600\"><tr><td style=\"color: #000\" title=\"color:#000 style=\"><font color=\"black\">scrivi style=\"color:#000\"</font></td></tr></table>")
    ok("title=\"color:#000 style=\"" in h && ">scrivi style=\"color:#000\"<" in h && Regex("bgcolor=\"#[0-9a-f]{6}\" width=\"600\"").containsMatchIn(h) && "\"black\"" !in h && "color: #000\"" !in h, h)
    val a = "A".repeat(10_000_000)
    for ((n, f) in listOf<Pair<String, () -> Any>>("mai chiuso" to { t.html("<a " + "x ".repeat(200_000)) }, "virgolette" to { t.html("<".repeat(200_000) + " style=\"".repeat(20_000)) }, "url aperti" to { t.css("background:url(".repeat(20_000)) },
        "rgb aperti" to { t.css("color:" + "rgb(".repeat(50_000)) }, "immagine" to { t.html("<img src=\"data:image/png;base64,$a\" style=\"color:#000\">") }, "sfondo" to { t.html("<td style=\"background:#fff url(data:image/png;base64,$a)\">") })) { val i = System.currentTimeMillis(); f(); ok(System.currentTimeMillis() - i < 2000, "lento: $n") }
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
    ok(Giorni.luogo("Via Roma 1\n Napoli") == "Via Roma 1, Napoli" && Giorni.luogo("https://meet.example.com/x") == null && Giorni.luogo(" ") == null, "luogo")
    fun nome(n: Int, intero: Boolean) = Modulo.nomePromemoria(n, intero) { k, v -> v.foldIndexed(k) { i, s, x -> s.replace("{$i}", x.toString()) } }
    ok(nome(0, false) == "All'inizio" && nome(120, false) == "2 ore prima" && nome(2880, false) == "2 giorni prima" && nome(15, false) == "15 minuti prima", "nomi dei promemoria")
    ok(nome(-540, true) == "Il giorno stesso alle 09:00" && nome(900, true) == "Il giorno prima alle 09:00" && nome(2340, true) == "2 giorni prima alle 09:00", "promemoria dei giorni interi")
}
/** `sito`: le impostazioni del web, se ci sono: nel repo pubblico di Android no. */
private fun impostazioni(sito: String?) {
    if (sito != null) {
        val web = sito.substringAfter("export const SEZIONI").substringBefore("\n];")
        val sue = Regex("""id: '(\w+)', nome: tr`([^`]+)`, che: tr`([^`]+)`, colore: '#(\w+)'""").findAll(web).map { it.groupValues.drop(1) }.toList()
        ok(sue.size == 10 && Sezioni.TUTTE.map { listOf(it.id, it.nome, "%06x".format(it.tinta and 0xFFFFFF)) } == sue.map { listOf(it[0], it[1], it[3]) }, "sezioni come nel web")
    }
    ok(Sezioni.misto(0xFF000000.toInt(), -1, .5f) == 0xFF808080.toInt() && Sezioni.dove("filtri") == 4 && Sezioni.dove("boh") == 0 && Sezioni.dove(null) == 0, "colori e posti")
    ok(Giro.diLato(30f, 4f, 10f) == true && Giro.diLato(3f, 30f, 10f) == false && Giro.diLato(4f, 3f, 10f) == null && Giro.fatto(-.4f, 0f) == 1 && Giro.fatto(-.1f, -900f) == 1 && Giro.fatto(.1f, 0f) == 0, "giro di pagina")
    ok(Regole.azioni("owner", "manager", false).size == 5 && Regole.azioni("manager", "manager", false).isEmpty() && Regole.azioni("manager", "user", false) == listOf("limits", "reset", "delete") && Regole.azioni("owner", "owner", true).isEmpty(), "chi può che cosa")
    ok(Regole.percento(8.0, 10) == 80 && Regole.percento(8.0, 0) == null && Regole.usato("cache", 104857600) == 100.0, "misure")
    ok(Peso.entra(listOf(5, 8, 3), 0, 10) == listOf(true, false, true) && Peso.entra(listOf(-1, 99), 0, -1) == listOf(true, true), "peso degli allegati")
    ok(Pagina.daCitare("<p>a</p><img data-posta-part=\"2\" alt=\"x\"><img data-posta-part=\"3\"><img src=\"data:image/png;base64,QQ\">", mapOf("2" to "data:image/png;base64,QQ")) == "<p>a</p><img src=\"data:image/png;base64,QQ\"  alt=\"x\"><img src=\"data:image/png;base64,QQ\">", "foto nella risposta")
    var mandati = 0L; val u = Caricamento.manda(10, 4, { false }, { mandati = it }, {}, Exception("fermo")) { da, n -> Caricamento.Punto(da + n, if (da + n == 10L) "https://example.com/x" else null) }; ok(u == "https://example.com/x" && mandati == 8L, "a pezzi")
    ok(try { Caricamento.manda(10, 4, { false }, {}, {}, java.io.IOException("fermo")) { da, _ -> Caricamento.Punto(da, null) }; false } catch (e: java.io.IOException) { e.message == "fermo" }, "non va avanti")
    ok(Filtro.scegliendo("casella:li") == "li" && Filtro.scegliendo("casella:li ") == null && Filtro.conCasella("ciao mailbox:li", "a@libero.it") == "ciao mailbox:a@libero.it " && Filtro.CASELLA.valore("casella:a@libero.it x") == "a@libero.it" && Filtro.contiene("LIB", "Libero") , "casella nella ricerca")
    ok(Filtro.OGGETTO.con("da:", "it") == "oggetto:", "un filtro a metà non inghiotte il nuovo")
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
    for ((q, uso) in listOf(Dove.INVIATI to "sent", Dove.SPAM to "junk", Dove.CESTINO to "trash", Dove.STELLE to "flagged")) ok(Dove(null, q).let { it.unica && it.uso == uso } && !Dove("c", q).unica, "di tutte le caselle: $q")
    // The categories: what the menu shows, how they are asked for and how many are to read.
    val temi = listOf(Argomento("bills", "Bollette", true, 3, 2), Argomento("travel", "Viaggi", true, 0, 0), Argomento("abc", "Casa", false, 0, 0))
    ok(Argomento.visibili(temi).map { it.id } == listOf("bills", "abc"), "categorie nel menu")
    ok(Argomento.visibili(temi.map { it.copy(nascosta = it.id == "bills") }).map { it.id } == listOf("abc"), "una categoria nascosta resta fuori dal menu")
    temi.map { it.copy(tutte = 0, nuove = 0) }.let { vuote -> ok(Argomento.rinnova(temi, vuote, true) == temi && Argomento.rinnova(temi, vuote, false) == vuote && Argomento.rinnova(emptyList(), vuote, true) == vuote, "mentre il server prepara restano gli ultimi numeri") }
    ok(temi[0].icona == R.drawable.i_ricevuta && temi[2].icona == R.drawable.i_gruppo, "icona della categoria")
    Dove(cartella = Dove.ARGOMENTO + "bills").let { ok(it.argomento == "bills" && it.insieme && !it.unica && it.uso == "topic", "elenco di una categoria") }
    ok(!Dove().insieme && Dove("a").argomento == null && Dove("a", Dove.ARGOMENTO + "x").argomento == null && Dove(cartella = Dove.SPAM).insieme, "gli altri elenchi")
    ok(Dove().run { !unica && uso == "inbox" } && !Dove(null, "\\Drafts").unica, "la posta in arrivo di tutte")
    ok(Pagina.senzaAvviso("<p>Ciao</p><p style=\"x\" class=\"posta-avviso\">Questo messaggio dice se lo apri.</p><p class=\"altro\">resta</p>") == "<p>Ciao</p><p class=\"altro\">resta</p>", "avviso del pixel")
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
    val k = "aB3_-".repeat(8) + "xyz"; ok(Utenti.codice(" https://posta.example.com/#invito=$k ") == k && Utenti.codice(k) == k && Utenti.codice("https://posta.example.com/") == null && Utenti.codice("#invito=${k}x") == null && Utenti.codice("") == null, "codice di un invito")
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
/** Gli stessi casi di web/test/zip.test.ts. */
private fun nomi() {
    for ((da, a) in listOf("Re: Fattura 12/2026: saldo?" to "Re - Fattura 12-2026 - saldo", "  ..offerta \"speciale\" <b>*  " to "offerta speciale b", "a\r\nb\tc\u0000" to "a b c", "../../etc/passwd" to "-..-etc-passwd", "CON" to "_CON", "nul.txt" to "_nul.txt", "Contratto" to "Contratto", "fine. . ." to "fine", "fattura\u202Efdp.exe" to "fatturafdp.exe", "Überweisung für Müller 🎉" to "Überweisung für Müller 🎉", "???" to ""))
        ok(Scaricati.sicuro(da) == a, "nome $da: ${Scaricati.sicuro(da)}")
    for (x in listOf("x".repeat(500), "🎉".repeat(200), "è".repeat(300))) { val n = Scaricati.sicuro(x); ok(n.toByteArray().size in 100..120 && '?' !in String(n.toByteArray(Charsets.UTF_8)), "lungo $n") }
    ok(Scaricati.nome("è".repeat(400) + ".pdf").takeLast(4) == ".pdf", "estensione"); ok(Scaricati.nome("a:b.PDF") == "a-b.PDF", "nome file"); ok(Scaricati.nome("???") == "allegato", "senza nome")
}
fun main(a: Array<String>) {
    cassa()
    rete(a.drop(1)); pacchetto(); conversazioni(); scuro(); testi(a[0]); calendario(); temi(); inviatiEPixel(); loghi(); accessi(); nomi()
    // Nel repo dell'app il sito non c'è: il confronto si fa solo dove c'è anche l'altro repo, dicendo dove con POSTA_SITO (la sua cartella web/src).
    val src = System.getenv("POSTA_SITO")?.let(::File) ?: File(a[0], "../../web/src"); tinte(File(src, "util.ts").takeIf { it.exists() }?.readText())
    impostazioni(File(src, "components/SettingsDialog.tsx").takeIf { it.exists() }?.readText())
    val sito = File(src, "accountForm.ts"); if (sito.exists()) fornitori(sito.readText()) else println("servizi di posta: confronto con il sito saltato")
    println("Android: $n controlli passati, ${Testi.TUTTI.size} testi")
}
