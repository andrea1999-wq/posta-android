package it.posta.app

// The tests on the list: the menu pulled in, the categories, the buttons side by side. Part of Tests.kt.

internal fun menuGestures() {
    // The menu pulled in with the finger: sideways only, in the right direction, and a flick is enough.
    ok(
        Drawer.headingTo(5f, 2f, 16, false) == null &&
            Drawer.headingTo(40f, 6f, 16, false) == true &&
            Drawer.headingTo(-40f, 6f, 16, false) == false &&
            Drawer.headingTo(10f, 40f, 16, false) == false,
        "menu: apre solo verso destra",
    )
    ok(
        Drawer.headingTo(-40f, 6f, 16, true) == true && Drawer.headingTo(40f, 6f, 16, true) == false,
        "menu: chiude solo verso sinistra",
    )
    ok(
        Notices.silent(160_000, true) &&
            !Notices.silent(160_000, false) &&
            !Notices.silent(100_000, true) &&
            Notices.silent(300_000, false),
        "avvisi: quando rifare il collegamento",
    )
    ok(
        Motion.lasting(1f, false) == 280L &&
            Motion.lasting(-1f, false) == 280L &&
            Motion.lasting(.5f, true) == 160L &&
            Motion.lasting(0f, true) == 140L &&
            Motion.run {
                isOn = false
                val none = lasting(1f, true) + DROPDOWN + ms(300)
                isOn = true
                none == 0L && ms(300) == 300L
            },
        "menu: quanto dura lo scorrimento",
    )
    ok(
        Drawer.stays(.6f, 0f) && !Drawer.stays(.4f, 0f) && Drawer.stays(.1f, 900f) && !Drawer.stays(.9f, -900f),
        "menu: resta aperto o no",
    )
    ok(
        Motion.arrivals(listOf(3, 2, 1), listOf(5, 4, 3, 2, 1, 0)) == setOf(5, 4) &&
            Motion.arrivals(listOf(3, 2), listOf(3, 2, 1)).isEmpty() &&
            Motion.arrivals(listOf(3), (20 downTo 3).toList()).isEmpty() &&
            Motion.arrivals(emptyList(), listOf(1)).isEmpty(),
        "righe appena arrivate",
    )
}

internal fun categories() {
    // The categories: what the menu shows, how they are asked for and how many are to read.
    val themes =
        listOf(
            Topic("bills", "Bollette", true, 3, 2),
            Topic("travel", "Viaggi", true, 0, 0),
            Topic("abc", "Casa", false, 0, 0),
        )
    ok(Topic.visible(themes).map { it.id } == listOf("bills", "abc"), "categorie nel menu")
    ok(
        Topic.visible(themes.map { it.copy(hidden = it.id == "bills") }).map { it.id } == listOf("abc"),
        "una categoria nascosta resta fuori dal menu",
    )
    themes
        .map { it.copy(total = 0, new = 0) }
        .let { emptyOnes ->
            ok(
                Topic.renew(themes, emptyOnes, true) == themes &&
                    Topic.renew(themes, emptyOnes, false) == emptyOnes &&
                    Topic.renew(emptyList(), emptyOnes, true) == emptyOnes,
                "mentre il server prepara restano gli ultimi numeri",
            )
        }
    ok(themes[0].glyph == R.drawable.i_receipt && themes[2].glyph == R.drawable.i_group, "icona della categoria")
    Where(folder = Where.TOPIC + "bills").let {
        ok(
            it.topic == "bills" && it.together && !it.singleFolder && !it.singleInbox && it.usage == "topic",
            "elenco di una categoria",
        )
    }
    ok(
        Where().singleInbox && !Where().together && Where("a").topic == null && Where(folder = Where.SPAM).together,
        "gli altri elenchi",
    )
    Mail.topics = themes
    Mail.stars = 4
    ok(
        Mail.unreadOnly(Where(folder = Where.TOPIC + "bills")) == 2 &&
            Mail.unreadOnly(Where(folder = Where.STARS)) == 4 &&
            Mail.unreadOnly(Where(folder = Where.SENT)) == 0,
        "quante da leggere, anche nelle contrassegnate",
    )
    Mail.topics = emptyList()
    Mail.stars = 0
    ok(
        Motion.vanished(listOf(3, 2, 1), listOf(3, 1)) == setOf(2) &&
            Motion.vanished(listOf(1), emptyList()) == setOf(1) &&
            Motion.vanished((1..50).toList(), listOf(99)).isEmpty() &&
            Motion.vanished(listOf(2), listOf(3, 2)).isEmpty(),
        "righe appena sparite",
    )
    ok(
        Api.unreachable(Api.Failure("HTTP 502", 502)) &&
            Api.unreachable(java.net.ConnectException()) &&
            Api.unreachable(java.net.SocketTimeoutException()),
        "server che non risponde",
    )
    ok(
        !Api.unreachable(Api.Failure("La casella non risponde", 502)) &&
            !Api.unreachable(Api.Failure("HTTP 500", 500)) &&
            !Api.unreachable(Api.GoneOut()) &&
            !Api.unreachable(javax.net.ssl.SSLException("x")),
        "gli errori che il server spiega restano",
    )
}

internal fun buttonsSideBySide() {
    // Buttons side by side: as they are, then narrower, and stacked only if a word doesn't fit.
    ok(
        SideBySide.widths(listOf(100, 150), listOf(80, 90), 260) == listOf(100, 150) &&
            SideBySide.widths(listOf(100, 150), listOf(80, 90), 210) == listOf(90, 120) &&
            SideBySide.widths(listOf(100, 150), listOf(80, 90), 160) == null,
        "tasti affiancati",
    )
    Person("Anna", "anna@example.com").let {
        ok(
            Addresses.shown(it, false) == "Anna" &&
                Addresses.shown(it, true) == "anna@example.com" &&
                Addresses.hides(it) &&
                !Addresses.hides(Person("", "b@example.com")),
            "indirizzo dietro il nome",
        )
    }
    ok(
        Notices.actions("482913").let { it.size == 3 && it[0].first == Notices.COPY } &&
            Notices.actions(null).none { it.first == Notices.COPY },
        "codice da copiare nell'avviso",
    )
    ok(
        ServerSignIns.idMicrosoft(" 01234567-89ab-cdef-0123-456789ABCDEF ") &&
            !ServerSignIns.idMicrosoft("01234567-89ab-cdef-0123") &&
            !ServerSignIns.idMicrosoft(""),
        "ID di Microsoft",
    )
    ok(
        ServerSignIns.project("12345-abc.apps.googleusercontent.com") == "12345" &&
            ServerSignIns.project("abc") == null &&
            ServerSignIns.project(null) == null,
        "progetto di Google",
    )
}
