package it.posta.app

// The tests on the calendar: its days, the appointments in the messages, the invites. Part of Tests.kt.

internal fun calendar() {
    val m = Days.monthOf(java.time.LocalDate.of(2026, 12, 26))
    ok(m.first().toString() == "2026-11-30" && m.last().toString() == "2027-01-03" && m.size == 35, "mese $m")
    val g = java.time.LocalDate.of(2026, 12, 26)
    val x = EventForm.newEvent("c", g, g.atTime(23, 40))
    ok(x.fromTime.hour == 23 && x.toDay == g.plusDays(1) && x.toTime.hour == 0, "ultima ora")
    val y = x.copy(heading = "x").withStart(g.plusDays(2), java.time.LocalTime.of(8, 30))
    ok(y.toDay == g.plusDays(2) && y.toTime.toString() == "09:30" && y.mistake(null) == null, "durata")
    ok(
        x.mistake(null) != null &&
            y.copy(toDay = g).mistake(null) != null &&
            y.copy(recurrence = "daily", repeatUntil = g).mistake(null) != null,
        "errori",
    )
}

/** Reminders, places, and the days typed in a search of the copy. */
internal fun appointments() {
    fun r(n: Int, whole: Boolean = false) =
        Reminders.describe(n, whole) { k, x -> x.foldIndexed(k) { i, t, y -> t.replace("{$i}", y.toString()) } }
    ok(
        listOf(0, 1, 30, 60, 120, 1440, 2880, -5).map { r(it) } ==
            listOf(
                "All'inizio",
                "Un minuto prima",
                "30 minuti prima",
                "Un'ora prima",
                "2 ore prima",
                "Un giorno prima",
                "2 giorni prima",
                "5 minuti dopo l'inizio",
            ),
        "promemoria a ore",
    )
    ok(
        listOf(-540, 900, 2340).map { r(it, true) } ==
            listOf("Il giorno stesso alle 09:00", "Il giorno prima alle 09:00", "2 giorni prima alle 09:00"),
        "promemoria di un giorno intero",
    )
    ok(
        Places.map("Via Roma 1\nTorino")?.endsWith("query=Via+Roma+1%2C+Torino") == true &&
            Places.map("https://meet.example.com/x") == null &&
            Places.map(" ") == null,
        "mappa",
    )
    ok(
        Places.isAddress("Via Roma") && !Places.isAddress("ab") && !Places.isAddress("https://example.com"),
        "luoghi da cercare",
    )
    ok(
        Find.dayOf("2026-12-01") == Find.dayOf("1/12/2026") &&
            Find.dayOf("1.12.26") == Find.dayOf("1/12/2026") &&
            Find.dayOf("31/2/2026") == null &&
            Find.dayOf("ieri") == null,
        "giorni di una ricerca",
    )
    ok(
        Days.quarter(607) == 600 && Days.quarter(608) == 615 && Days.quarter(-20) == 0 && Days.quarter(2000) == 1425,
        "eventi trascinati al quarto d'ora",
    )
    ok(
        Invites.isIcs("invito.ICS", "") &&
            Invites.isIcs("x", "text/calendar") &&
            !Invites.isIcs("x.pdf", "application/pdf"),
        "file di un invito",
    )
    ok(
        EventFile.textIn("Città".byteInputStream()) == "Città" &&
            EventFile.textIn("Città".toByteArray(Charsets.ISO_8859_1).inputStream()) == "Città" &&
            EventFile.textIn(ByteArray(EventFile.LARGEST + 1).inputStream()).isEmpty(),
        "testo di un file .ics",
    )
}

/** An invitation's code, alone or in its link. */
internal fun invites() {
    val k = "aB3_-".repeat(8) + "xyz"
    ok(
        Invitation.code(" https://posta.example.com/#invito=$k ") == k &&
            Invitation.code(k) == k &&
            Invitation.code("https://posta.example.com/") == null &&
            Invitation.code("#invito=${k}x") == null &&
            Invitation.code("") == null,
        "codice di un invito",
    )
}
