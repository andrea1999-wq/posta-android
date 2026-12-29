package it.posta.app

import android.view.View

/** The choices about the mail without the server, under Reading. They are of this phone only. */
internal class OfflineSettings(private val s: Screen) {
    private val v = s.v
    val viewOf = v.tab().also { redraw(it) }
    private fun redraw(c: android.widget.LinearLayout) {
        c.removeAllViews(); val on = Kept.on(s)
        c.addView(v.chosen(s.tr("Leggi la posta anche senza server"), on) { yes -> Store.of(s).edit().putBoolean("copia", yes).commit(); if (yes) Collect.now(s) else Kept.emptyOut(s); redraw(c) })
        c.addView(v.explain(s.tr("Tiene su questo telefono, cifrati, posta in arrivo, inviati e ciò che apri nelle altre cartelle, con gli allegati già aperti. Si cancella quando esci o la spegni.")))
        if (!on) return
        fun pick(label: String, key: String, l: List<Int>, now: Int, name: (Int) -> String, again: Boolean) {
            c.addView(v.labelOf(label).apply { layoutParams = spot(above = v.dp(14), below = v.dp(7)) })
            c.addView(v.dropdown(name(now), label) { t -> s.choose(label, (l + now).distinct().sorted().map { n -> Screen.Entry(name(n), chosen = n == now) {
                Store.of(s).edit().putInt(key, n).commit(); t.text = name(n)
                if (again) { val app = s.applicationContext; Screen.THREADS.execute { Kept.trim(app); Collect.now(app) } }
                redraw(c) } }) })
        }
        fun weight(mb: Int) = android.text.format.Formatter.formatShortFileSize(s, mb * 1_000_000L)
        pick(s.tr("Giorni da tenere"), "copiaGiorni", listOf(7, 14, 30, 60, 90, 180, 365), Kept.days(s), { it.toString() }, true)
        pick(s.tr("Spazio massimo"), "copiaMb", listOf(100, 250, 500, 1000, 2000, 5000), Kept.megabytes(s), ::weight, true)
        pick(s.tr("Aggiorna la copia ogni"), "copiaMinuti", listOf(5, 10, 30, 60), Kept.every(s), { s.tr("{0} minuti", it) }, false)
        pick(s.tr("Se il server è lento, usa la copia dopo"), "copiaAttesa", listOf(3, 5, 10, 20), Kept.wait(s), { s.tr("{0} secondi", it) }, false)
        c.addView(v.chosen(s.tr("Scarica la copia solo con il Wi-Fi"), Kept.onlyWifi(s)) { Store.of(s).edit().putBoolean("copiaWifi", it).commit() }.apply { layoutParams = spot(above = v.dp(10)) })
        val state = v.explain("").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }; c.addView(state)
        fun say() {
            val app = s.applicationContext
            s.perform({ Kept.vault.used(app) }, {}) { n ->
                val how = if (Collect.working && !Kept.away) s.tr("Scarico i messaggi…") else Kept.updated(s).let { if (it > 0) s.tr("Aggiornata: {0}.", When.wholeOne(s, it)) else "" }
                state.text = listOf(s.tr("Occupa {0} su {1}.", android.text.format.Formatter.formatShortFileSize(s, n), weight(Kept.megabytes(s))), how, s.tr("Quando lo spazio finisce se ne vanno le mail più vecchie e gli allegati aperti da più tempo."), s.tr("Ad app chiusa si aggiorna se gli avvisi sono accesi.")).filter { it.isNotEmpty() }.joinToString(" ")
                // While it works the numbers go on.
                if (state.isAttachedToWindow && Collect.working) state.postDelayed(::say, 3000)
            }
        }
        say()
    }
}
