package it.posta.app

// The tests on the look: themes, tints, the dark sheet of the messages, the sections of the settings. Part of Tests.kt.

internal fun themes() {
    ok(
        Themes.ALL.keys.toList() ==
            listOf("light", "white", "sepia", "dark", "amoled", "gray", "darcula", "dracula", "nord"),
        "temi ${Themes.ALL.keys}",
    )
    ok(
        Themes.night("sepia") == false &&
            Themes.night("nord") == true &&
            Themes.night("system") == null &&
            Themes.night(null) == null,
        "chiari e scuri",
    )
    // The colours are opaque, and in its theme's box the text can be read.
    for ((k, t) in Themes.ALL) {
        ok(t.palette.values.all { it ushr 24 == 0xFFL }, "$k trasparente")
        val s = t.palette["superficie"] ?: continue
        val x = t.palette["testo"] ?: if (t.night) 0xFFFFFFFF else 0xFF000000
        fun lightLevel(c: Long) =
            listOf(16 to .2126, 8 to .7152, 0 to .0722).sumOf { (d, p) ->
                val y = ((c shr d) and 255) / 255.0
                p * if (y <= .03928) y / 12.92 else Math.pow((y + .055) / 1.055, 2.4)
            }
        val (a, b) = listOf(lightLevel(s), lightLevel(x)).sortedDescending()
        ok((a + .05) / (b + .05) >= 7, "$k si legge male")
    }
}

/** Mailbox colours: the suggested one is never already taken, and is far from the others. */
internal fun tints(util: String?) {
    ok(
        Tints.COLORS.size == 24 && Tints.COLORS.toSet().size == 24 && Tints.COLORS.all(Tints::isValid),
        "24 tonalità diverse",
    )
    ok(
        Tints.suggest(emptyList()) == Tints.COLORS[0] && Tints.suggest(listOf("rosso", "")) == Tints.COLORS[0],
        "senza altre caselle, il primo",
    )
    val used = ArrayList<String>()
    repeat(8) {
        val c = Tints.suggest(used)
        ok(used.none { Tints.distance(it, c) < Tints.SIMILAR }, "$c somiglia a uno di $used")
        used += c
    }
    ok(
        Tints.distance("#3b82f6", "#3B82F6") == 0.0 &&
            Tints.distance("#3b82f6", "#3b82f0") < Tints.SIMILAR &&
            Tints.distance("#000000", "#ffffff") in .99..1.01,
        "distanze",
    )
    ok(!Tints.isValid("#12345") && !Tints.isValid("blu") && !Tints.isValid("#12345g"), "colori non validi")
    if (util != null)
        ok(
            Regex("'(#[0-9a-f]{6})'")
                .findAll(util.substringAfter("ACCOUNT_COLORS").substringBefore("]"))
                .map { it.groupValues[1] }
                .toList() == Tints.COLORS,
            "colori diversi dal sito",
        )
}

/** The same checks as webui/web/test/darkMode.test.ts. */
internal fun darken() {
    val t = Darken(0x1b202a, 0xe9edf6)
    ok(
        Darken.read("#fff")!!.toList() == listOf(1.0, 1.0, 1.0, 1.0) &&
            Darken.read("rgb(255 0 0 / 50%)")!!.toList() == listOf(1.0, 0.0, 0.0, .5) &&
            Darken.read("White") != null,
        "colori",
    )
    ok(Darken.read("hsl(120, 100%, 50%)")!!.map { Math.round(it * 1000) } == listOf(0L, 1000L, 0L, 1000L), "hsl")
    for (x in listOf("inherit", "transparent", "currentcolor", "#12", "rgb(1,2)", "var(--x)", "solid")) ok(
        Darken.read(x) == null,
        x,
    )
    fun light(c: String) =
        Darken.read(c)!!.map { if (it <= .04045) it / 12.92 else Math.pow((it + .055) / 1.055, 2.4) }
            .let { .2126 * it[0] + .7152 * it[1] + .0722 * it[2] }
    fun contrast(a: String, b: String): Double {
        val x = light(a)
        val y = light(b)
        return (maxOf(x, y) + .05) / (minOf(x, y) + .05)
    }
    ok(
        contrast(t.colour("#ffffff", false), "#1b202a") < 1.03 && contrast(t.colour("#000", true), "#e9edf6") < 1.03,
        "bianco e nero",
    )
    for ((s, f) in
        listOf(
            "#202124" to "#fff",
            "#5f6368" to "#f8f9fa",
            "#4285f4" to "#fff",
            "#333" to "#fff3cd",
            "#000" to "#ffff00",
            "#fff" to "#0b57d0",
            "navy" to "white",
            "#fff" to "#111",
        )) ok(contrast(t.colour(s, true), t.colour(f, false)) > 4, "$s su $f")
    ok(
        t.css("background:#0b57d0;color:#ffffff") == "background:#0b57d0;color:#ffffff" &&
            t.css("a:hover{padding:0}.red #fff{margin:0 auto}") == "a:hover{padding:0}.red #fff{margin:0 auto}",
        "da non toccare",
    )
    val u = t.css(".a{background:#fff url(\"data:image/png;base64,color:red;#fff\") no-repeat}")
    ok(
        "url(\"data:image/png;base64,color:red;#fff\") no-repeat" in u &&
            "background-blend-mode:multiply" in u &&
            "background:#fff" !in u,
        u,
    )
    ok(
        t.html("<img style=\"width:90px;mix-blend-mode: multiply\">") ==
            "<img style=\"width:90px;mix-blend-mode:normal\">" &&
            t.css(".a{mix-blend-mode:multiply!important}.b{mix-blend-mode:screen}") ==
                ".a{mix-blend-mode:normal!important}.b{mix-blend-mode:screen}",
        "foto di un prodotto",
    )
    val h =
        t.html(
            "<table bgcolor=\"ffffff\" width=\"600\"><tr><td style=\"color: #000\" title=\"color:#000 style=\"><font color=\"black\">scrivi style=\"color:#000\"</font></td></tr></table>"
        )
    ok(
        "title=\"color:#000 style=\"" in h &&
            ">scrivi style=\"color:#000\"<" in h &&
            Regex("bgcolor=\"#[0-9a-f]{6}\" width=\"600\"").containsMatchIn(h) &&
            "\"black\"" !in h &&
            "color: #000\"" !in h,
        h,
    )
    val a = "A".repeat(10_000_000)
    for ((n, f) in
        listOf<Pair<String, () -> Any>>(
            "mai chiuso" to { t.html("<a " + "x ".repeat(200_000)) },
            "virgolette" to { t.html("<".repeat(200_000) + " style=\"".repeat(20_000)) },
            "url aperti" to { t.css("background:url(".repeat(20_000)) },
            "rgb aperti" to { t.css("color:" + "rgb(".repeat(50_000)) },
            "immagine" to { t.html("<img src=\"data:image/png;base64,$a\" style=\"color:#000\">") },
            "sfondo" to { t.html("<td style=\"background:#fff url(data:image/png;base64,$a)\">") },
        )) {
        val i = System.currentTimeMillis()
        f()
        ok(System.currentTimeMillis() - i < 2000, "lento: $n")
    }
}

/** The sections of the settings are those of the web page, with the same colours. */
internal fun sections(site: String?) {
    val l = Sections.ALL
    ok(l.map { it.id }.toSet().size == l.size && l.map { it.hue }.toSet().size == l.size, "sezioni diverse fra loro")
    ok(
        Sections.way(0, 4) == 1 &&
            Sections.way(8, 1) == -1 &&
            Sections.at("risposte") == 5 &&
            Sections.at("maschere") == 6 &&
            Sections.at("filtri") == 7 &&
            Sections.at("calendario") == 9 &&
            Sections.at("utenti") == 13 &&
            Sections.at("accessi") == 14,
        "verso e posto delle sezioni",
    )
    ok(
        Sections.mix(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), .5f) == 0xFF808080.toInt() &&
            Sections.mix(0xFF123456.toInt(), 0, 1f) == 0xFF123456.toInt(),
        "colori mescolati",
    )
    ok(
        SwipeBack.starts(3f, 2f, 8f, false) == null &&
            SwipeBack.starts(30f, 4f, 8f, false) == true &&
            SwipeBack.starts(-30f, 4f, 8f, false) == false &&
            SwipeBack.starts(4f, 30f, 8f, false) == false &&
            SwipeBack.starts(30f, 4f, 8f, true) == false,
        "uscire scorrendo: solo verso destra, e non mentre si sceglie il testo",
    )
    ok(
        SwipeBack.leaves(.4f, 0f) &&
            !SwipeBack.leaves(.2f, 0f) &&
            SwipeBack.leaves(.1f, 900f) &&
            !SwipeBack.leaves(.6f, -900f),
        "uscire scorrendo: quanto basta",
    )
    ok(Turning.way(-5f) == 1 && Turning.way(5f) == -1 && Turning.way(0f) == 0, "spingere a sinistra porta avanti")
    ok(
        Turning.sideways(-3f, 2f, 8f) == null &&
            Turning.sideways(-30f, 4f, 8f) == true &&
            Turning.sideways(10f, 9f, 8f) == null &&
            Turning.sideways(5f, 20f, 8f) == false &&
            Turning.sideways(-20f, 20f, 8f) == false,
        "di lato solo se è proprio di lato",
    )
    ok(
        Turning.done(-.4f, 0f) == 1 &&
            Turning.done(.4f, 0f) == -1 &&
            Turning.done(-.2f, 0f) == 0 &&
            Turning.done(-.1f, -900f) == 1 &&
            Turning.done(-.6f, 900f) == 0 &&
            Turning.done(0f, 0f) == 0,
        "si cambia se spinta abbastanza o in fretta",
    )
    if (site == null) return
    val there =
        Regex("id: '(\\w+)', nome: tr`([^`]+)`, che: tr`[^`]+`, colore: '#(\\w{6})'")
            .findAll(site)
            .map { it.groupValues.drop(1) }
            .toList()
    ok(there == l.map { listOf(it.id, it.label, "%06x".format(it.hue and 0xFFFFFF)) }, "sezioni come nel sito: $there")
}
