package it.posta.app

import android.view.View

/** How much room the mail without the server may take, under Reading. It is of this phone only. */
internal class OfflineSettings(private val s: Screen) {
    private val v = s.v
    val view = v.tab().also { redraw(it) }

    private fun redraw(c: android.widget.LinearLayout) {
        c.removeAllViews()
        c.addView(
            v.labelOf(s.tr("Leggi la posta anche senza server")).apply {
                layoutParams = spot(above = v.dp(4), below = v.dp(4))
            }
        )
        c.addView(
            v.explain(
                s.tr(
                    "Tiene su questo telefono, cifrati, gli ultimi 90 giorni di posta in arrivo e inviati, e ciò che apri nelle altre cartelle con i suoi allegati. Si aggiorna ogni ora. Si cancella quando esci."
                )
            )
        )
        fun sizeText(mb: Int) = android.text.format.Formatter.formatShortFileSize(s, mb * 1_000_000L)
        val label = s.tr("Spazio massimo")
        val now = Kept.megabytes(s)
        c.addView(v.labelOf(label).apply { layoutParams = spot(above = v.dp(14), below = v.dp(7)) })
        c.addView(
            v.dropdown(sizeText(now), label) {
                s.choose(
                    label,
                    (listOf(250, 500, 1000, 2000, 5000) + now).distinct().sorted().map { n ->
                        Screen.Entry(sizeText(n), chosen = n == now) {
                            Store.of(s).edit().putInt("copiaMb", n).commit()
                            val app = s.applicationContext
                            Screen.THREADS.execute {
                                Kept.trim(app)
                                Collect.collectNow(app)
                            }
                            redraw(c)
                        }
                    },
                )
            }
        )
        c.addView(
            v.chosen(s.tr("Scarica la copia solo con il Wi-Fi"), Kept.onlyWifi(s)) {
                    Store.of(s).edit().putBoolean("copiaWifi", it).commit()
                }
                .apply { layoutParams = spot(above = v.dp(10)) }
        )
        val state = v.explain("").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        c.addView(state)
        fun say() {
            val app = s.applicationContext
            s.perform({ Kept.vault.used(app) }, {}) { n ->
                val how =
                    if (Collect.working && !Kept.away) s.tr("Scarico i messaggi…")
                    else Kept.updated(s).let { if (it > 0) s.tr("Aggiornata: {0}.", When.full(s, it)) else "" }
                state.text =
                    listOf(
                            s.tr(
                                "Occupa {0} su {1}.",
                                android.text.format.Formatter.formatShortFileSize(s, n),
                                sizeText(Kept.megabytes(s)),
                            ),
                            how,
                            s.tr(
                                "Quando lo spazio finisce se ne vanno le mail più vecchie e gli allegati aperti da più tempo."
                            ),
                            s.tr("Ad app chiusa si aggiorna se gli avvisi sono accesi."),
                        )
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                // While it works the numbers go on.
                if (state.isAttachedToWindow && Collect.working) state.postDelayed(::say, 3000)
            }
        }
        say()
    }
}
