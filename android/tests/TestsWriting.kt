package it.posta.app

// The tests on writing: big files in pieces and recipients. Part of Tests.kt.

internal fun bigFiles() {
    // Big files in pieces: it goes on from where the server says, tries again if the network drops, stops when told.
    fun uploadingState(
        still: () -> Boolean = { false },
        one: (Int, Long, Int) -> Uploading.Point,
    ): Pair<List<Pair<Long, Int>>, String> {
        val l = ArrayList<Pair<Long, Int>>()
        return l to
            try {
                Uploading.submit(25, 10, still, {}, {}, IllegalStateException("blocco")) { from, n ->
                    l += from to n
                    one(l.size, from, n)
                }
            } catch (e: Exception) {
                e.javaClass.simpleName + (e.message ?: "")
            }
    }
    val well = { from: Long, n: Int -> Uploading.Point(from + n, if (from + n == 25L) "link" else null) }
    ok(
        uploadingState { _, from, n -> well(from, n) } == listOf(0L to 10, 10L to 10, 20L to 5) to "link",
        "file grande a pezzi",
    )
    ok(
        uploadingState { k, from, n ->
            if (k == 2) throw java.io.IOException() else if (k == 3) Uploading.Point(14, null) else well(from, n)
        } == listOf(0L to 10, 10L to 10, 10L to 10, 14L to 10, 24L to 1) to "link",
        "file grande dopo una caduta",
    )
    ok(
        uploadingState { _, _, _ -> throw Api.Failure("spazio", 502, false, false) } ==
            listOf(0L to 10) to "Failurespazio",
        "file grande rifiutato",
    )
    ok(
        uploadingState { _, _, _ -> throw java.io.IOException("rete") }.first.size == 6 &&
            uploadingState { _, _, _ -> Uploading.Point(0, null) }.second.endsWith("blocco"),
        "file grande: non insiste per sempre",
    )
    var stopped = false
    ok(
        uploadingState({ stopped }) { _, from, n ->
            stopped = true
            well(from, n)
        } == listOf(0L to 10) to "Stopped",
        "file grande fermato",
    )
    ok(
        Where().singleInbox &&
            !Where("a").singleInbox &&
            listOf(Where.SPAM, Where.TRASH, Where.STARS).none {
                Where(folder = it).singleInbox || Where(folder = it).usage == "inbox"
            } &&
            Where().usage == "inbox",
        "posta in arrivo di tutte le caselle",
    )
}

internal fun recipients() {
    // Recipients: commas in names don't divide, and each row stands by itself.
    val writtenAll = "\"Rossi, Anna\" <anna@example.com>, bruno@example.com; Carla"
    "a@example.com, b@example.com,"
        .let { s ->
            ok(
                Addresses.toClose(s, listOf(0..14)).map { s.substring(it.first, it.last) } == listOf("b@example.com"),
                "un indirizzo scritto dopo un riquadro ha il suo",
            )
            ok(
                Addresses.toClose(s, listOf(0..14, 15..28)).isEmpty() && Addresses.toClose(s, emptyList()).size == 2,
                "un riquadro non si fa due volte",
            )
        }
    ok(
        Pulling.down(2f, 3f, 8f) == null &&
            Pulling.down(3f, 20f, 8f) == true &&
            Pulling.down(20f, 20f, 8f) == false &&
            Pulling.down(0f, -20f, 8f) == false,
        "un riquadro si prende solo verso il basso",
    )
    ok(
        !Pulling.closes(100f, 700f, 0f) &&
            Pulling.closes(230f, 700f, 0f) &&
            Pulling.closes(40f, 700f, 1f) &&
            !Pulling.closes(10f, 700f, 3f) &&
            !Pulling.closes(400f, 700f, -1f),
        "un riquadro si chiude se tirato abbastanza o in fretta",
    )
    ok(
        Addresses.finishedAll(writtenAll).map { writtenAll.substring(it.first, it.last).trim() } ==
            listOf("\"Rossi, Anna\" <anna@example.com>", "bruno@example.com"),
        "destinatari finiti",
    )
    ok(
        listOf("anna@example.com ", "Anna Rossi <anna@example.com> ").all(Addresses::closedBySpace) &&
            listOf("anna@example.com", "Anna ", "Anna Rossi ", "anna@ ", " ", "").none(Addresses::closedBySpace),
        "spazio dopo un indirizzo",
    )
    Addresses.readFrom("\"Rossi, Anna\" <anna@example.com>").let {
        ok(
            it.label == "Rossi, Anna" &&
                it.address == "anna@example.com" &&
                Addresses.isValid(it.address) &&
                !Addresses.isValid("bruno"),
            "destinatario letto",
        )
    }
    ok(
        Addresses.rows(
            listOf(Person("Anna", "anna@example.com")),
            emptyList(),
            listOf(Person("", "b@example.com"), Person("", "c@example.com")),
            listOf(Person("", "d@example.com")),
        ) {
            it
        } ==
            listOf(
                "Da" to listOf("Anna <anna@example.com>"),
                "A" to listOf("(nascosti)"),
                "Cc" to listOf("b@example.com", "c@example.com"),
                "Ccn" to listOf("d@example.com"),
            ),
        "A, Cc e Ccn divisi",
    )
    ok(
        PrintOut.label("Re: conto 3/2026 \"finale\"?") == "Re conto 3 2026 finale" && PrintOut.label(" ") == "Posta",
        "nome del PDF",
    )
    PrintOut.head("Conto <b>", listOf("Da:" to "Anna & C. <anna@example.com>")).let {
        ok(
            "Conto &lt;b&gt;" in it && "Anna &amp; C. &lt;anna@example.com&gt;" in it && "Cc:" !in it,
            "testa della stampa",
        )
    }
    fun part(ms: Long) = SendWait.departure(ms) { t, x -> t.replace("{0}", x.toString()) }
    ok(
        part(14_200) == "Parte fra 15 secondi" &&
            part(600) == "Parte fra 1 secondo" &&
            part(125_000) == "Parte fra 2:05 minuti",
        "conto alla rovescia dell'invio",
    )
}

internal fun touchedRecipients() {
    // A touched recipient shows the address the name was hiding, and the name again.
    for (q in
        listOf(
            "da:anna@example.com",
            "da: anna@example.com",
            "fattura FROM:anna@example.com luce",
            "von : anna@example.com",
        )) ok(MailFilter.FROM.amount(q) == "anna@example.com", "filtro $q")
    for (q in listOf("Re: ciao", "agenda:x", "da:", "https://example.com")) ok(
        MailFilter.FROM.amount(q) == null,
        "non un filtro: $q",
    )
    ok(
        MailFilter.SUBJECT.amount("betreff: \"due parole\"") == "due parole" &&
            MailFilter.ATTACHMENTS.amount("hat:anhang") != null &&
            MailFilter.NOT_READ.amount("è:nonletto") != null &&
            MailFilter.STAR.amount("è:nonletto") == null,
        "filtri nelle tre lingue",
    )
    ok(
        MailFilter.FROM.having("fattura from:x", "de", "y@example.com") == "fattura von:y@example.com" &&
            MailFilter.SUBJECT.having("", "en", "due parole") == "subject:\"due parole\"" &&
            MailFilter.NOT_READ.without("fattura is:unread luce") == "fattura luce",
        "filtri messi e tolti",
    )
    ok(
        MailFilter.FROM.having("fattura da:", "it") == "fattura da:" &&
            MailFilter.MAILBOX.having("fattura da: ", "it") == "fattura casella:" &&
            MailFilter.ATTACHMENTS.having("casella:", "it") == "ha:allegato" &&
            MailFilter.MAILBOX.having("da:anna", "en") == "da:anna mailbox:",
        "filtro lasciato a metà",
    )
    ok(
        listOf("dopo:2027-01-02 prima:2027-01-01", "before:1/1/2027 luce after:2.1.27")
            .all(MailFilter::datesReversed) &&
            listOf(
                    "dopo:2027-01-01 prima:2027-01-02",
                    "dopo:2027-01-01 prima:2027-01-01",
                    "dopo:2027-01-02",
                    "dopo:x prima:y",
                    "",
                )
                .none(MailFilter::datesReversed) &&
            MailFilter.datesSwapped("luce dopo:2027-01-02 prima:2027-01-01", "it") ==
                "luce dopo:2027-01-01 prima:2027-01-02",
        "date invertite",
    )
    ok(
        listOf("casella:casa", "mailbox: casa", "fattura POSTFACH:casa luce").all {
            MailFilter.MAILBOX.amount(it) == "casa"
        } &&
            listOf("fattura casella:", "casella: la", "casella:lavoro ", "fattura").map(MailFilter::choosing) ==
                listOf("", "la", null, null) &&
            MailFilter.withMailbox("fattura casella:la", "due@example.com") == "fattura casella:due@example.com " &&
            MailFilter.contains("Città", "citta"),
        "filtro casella",
    )
    ok(
        MailFilter.typing("fattura da: pep") == ("pep" to true) &&
            MailFilter.typing("pep") == ("pep" to false) &&
            MailFilter.withPerson("fattura to:pep", "p@example.com") == "fattura to:p@example.com" &&
            MailFilter.withPerson("pep", "p@example.com") == "p@example.com",
        "contatti suggeriti",
    )
    ok(
        MailFilter.recents(listOf("la città", "Citta di mare", "treno"), "citta", 5) ==
            listOf("Citta di mare", "la città") &&
            MailFilter.addTo(listOf("a", "Treno"), "treno") == listOf("treno", "a") &&
            MailFilter.addTo((1..60).map { "n$it" }, "x").size == 50,
        "ricerche recenti",
    )
    ok(
        Motion.spinner(0f, 60) == -60f && Motion.spinner(.5f, 60) == -30f && Motion.spinner(3f, 60) == 0f,
        "rotella: scende con il dito e si ferma al suo posto",
    )
    ok(
        SenderPhotos.label("a@example.com", "1") == SenderPhotos.label("a@example.com", "1") &&
            SenderPhotos.label("a@example.com", "1") != SenderPhotos.label("a@example.com", "2") &&
            SenderPhotos.label("a@example.com", "1").matches(Regex("[0-9a-f]{32}")),
        "nome del file di una foto",
    )
    ok(Person("", "a@example.com").photo == null, "foto di cui il server non dice niente")
}
