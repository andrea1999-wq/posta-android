package it.posta.app

import android.content.*
import android.content.res.Configuration
import android.graphics.Color
import android.os.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.JSONObject

// How Posta looks: the theme, the list and its rows, the size of the text. Part of SettingsScreen.

internal fun SettingsScreen.look() {
    val redo = { if (MainActivity.follow(this)) recreate() }
    boxOf(
        v.labelOf(tr("Tema")),
        v.themes(
            listOf(Triple("system", tr("Automatico"), null)) + Themes.ALL.map { (k, t) -> Triple(k, tr(t.label), t) },
            Mail.prefs.optString("theme").ifEmpty { "system" },
        ) { k ->
            Preferences.change(this, "theme", k, redo)
        },
    )
    boxOf(
        v.labelOf(tr("Colore")),
        v.dots(
            Colors.TINTS.map { it.key to it.value.first.toInt() },
            Mail.prefs.optString("accent").ifEmpty { "blue" },
        ) { k ->
            Preferences.change(this, "accent", k, redo)
        },
    )
    boxOf(
        v.labelOf(tr("Dimensione del testo")),
        v.segments(
            listOf(tr("Piccolo"), tr("Normale"), tr("Grande"), tr("Massimo")),
            maxOf(0, Store.SIZES.indexOf(Store.textScale(this))),
        ) {
            Store.of(this).edit().putFloat("dimensione", Store.SIZES[it]).commit()
            recreate()
        },
        v.explain(tr("Vale per tutte le schermate e i messaggi, solo su questo dispositivo.")),
    )
    scaleOf()
    boxOf(
        v.chosen(tr("Animazioni"), Store.motion(this)) { Store.motion(this, it) },
        v.explain(
            tr("Le mail entrano da destra, menu e fogli scorrono. Spente, tutto compare subito. Solo su questo dispositivo.")
        ),
    )
    boxOf(
        *choice(
            tr("Lingua"),
            "language",
            listOf(
                JSONObject.NULL to tr("Come il dispositivo"),
                "it" to "Italiano",
                "en" to "English",
                "de" to "Deutsch",
            ),
            redo,
        )
    )
}

internal fun SettingsScreen.listLook() {
    rows()
    boxOf(
        *switch(
            tr("Foto dei mittenti"),
            "contactPhotos",
            tr(
                "Il server le cerca su Gravatar, Libravatar, DuckDuckGo o sul sito del mittente: quei servizi vedono di chi si chiede la foto, mai il tuo indirizzo IP. Spenta, si vedono le iniziali."
            ),
        )
    )
    boxOf(*choice(tr("Messaggi per pagina"), "pageSize", listOf(25, 50, 100).map { it to it.toString() }))
    val gestures =
        listOf(
            "none" to tr("Niente"),
            "archive" to tr("Archivia"),
            "delete" to tr("Elimina"),
            "toggleRead" to tr("Letto / da leggere"),
            "toggleFlag" to tr("Contrassegna"),
            "snooze" to tr("Posticipa a domani"),
        )
    boxOf(
        *choice(tr("Scorri a destra"), "swipeRight", gestures),
        v.stack(0).apply { layoutParams = spot(1, v.dp(14)) },
        *choice(tr("Scorri a sinistra"), "swipeLeft", gestures),
    )
    boxOf(
        v.labelOf(tr("Menu")),
        v.row(
            menuPreview(false),
            menuPreview(true).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = v.dp(10) },
        ),
        v.explain(
            tr("Dove stanno Tutte le caselle, Contrassegnate e le altre voci comuni, solo su questo dispositivo.")
        ),
        v.chosen(tr("Apri il menu scorrendo verso destra"), Store.menuGesture(this)) { yes ->
                Store.of(this).edit().putBoolean("menuGesto", yes).commit()
            }
            .apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = v.dp(10) },
        v.explain(
            tr(
                "Sull'elenco dei messaggi, da sinistra verso destra. Prende il posto dell'azione «Scorri a destra», solo su questo dispositivo."
            )
        ),
    )
}

/** Preview lines in the list, with a made-up message that grows and shrinks with the choice. */
internal fun SettingsScreen.rows() {
    val caption =
        v.caption(
                tr(
                    "Ciao, ti scrivo per la cena di sabato: pensavo di trovarci alle otto da me, così abbiamo tempo di cucinare insieme. Porta pure chi vuoi, basta che me lo dici entro venerdì. Se preferisci un altro giorno va bene lo stesso, per esempio domenica a pranzo. Fammi sapere anche se c’è qualcosa che non mangi."
                ),
                14.5,
                hue = v.col.muted,
            )
            .apply {
                setLineSpacing(0f, 1.06f)
                ellipsize = TextUtils.TruncateAt.END
            }
    fun reveal(n: Int) {
        caption.visibility = if (n == 0) View.GONE else View.VISIBLE
        caption.maxLines = maxOf(1, n)
    }
    reveal(Store.rows(this))
    val tryOut =
        v.stack(
                12,
                v.row(
                    v.caption("Anna Rossi", 16.5, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f) },
                    v.caption("09:41", 13.5, hue = v.col.muted),
                ),
                v.caption(tr("Cena di sabato"), 15, rows = 1),
                caption,
            )
            .apply {
                background = v.rounded(v.col.surface2, 16)
                layoutParams = spot(above = v.dp(10))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
    boxOf(
        v.labelOf(tr("Righe di anteprima nell'elenco")),
        v.segments((0..Store.ROWS_MAX).map { if (it == 0) tr("Nessuna") else it.toString() }, Store.rows(this)) {
            Store.of(this).edit().putInt("righe", it).commit()
            reveal(it)
        },
        tryOut,
        v.explain(tr("Quanto testo di ogni mail si vede sotto l'oggetto, solo su questo dispositivo.")),
    )
}

/** Size of the whole interface: the sample changes while the finger moves, the rest only when asked. */
internal fun SettingsScreen.scaleOf() {
    val current = Math.round(Store.zoom(this) * 100)
    var chosen = current
    val percent = v.caption("", 14, true, v.col.accent)
    val real = resources.configuration
    val points = real.densityDpi * 100f / current
    val tryOut =
        FrameLayout(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            layoutParams = spot(below = v.dp(10))
        }
    fun keep(n: Int) {
        Store.of(this).edit().putInt("scala", n).commit()
        recreate()
    }
    val uses =
        v.button(tr("Usa questa dimensione"), tall = 42) { keep(chosen) }
            .apply { layoutParams = spot(CORRECT, above = v.dp(4)) }
    fun reveal() {
        percent.text = "$chosen%"
        uses.visibility = if (chosen == current) View.GONE else View.VISIBLE
        tryOut.removeAllViews()
        tryOut.addView(
            preview(
                Ui(
                    createConfigurationContext(
                        Configuration(real).apply { densityDpi = Math.round(points * chosen / 100) }
                    )
                )
            )
        )
    }
    val bar =
        SeekBar(this).apply {
            max = (Store.ZOOM_MAX - Store.ZOOM_MIN) / Store.ZOOM_PACE
            progress = (current - Store.ZOOM_MIN) / Store.ZOOM_PACE
            contentDescription = tr("Dimensione dell'interfaccia")
            progressTintList = android.content.res.ColorStateList.valueOf(v.col.accent)
            thumbTintList = progressTintList
            layoutParams = spot(FULL, v.dp(44))
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(x: SeekBar?, p: Int, from: Boolean) {
                        chosen = Store.ZOOM_MIN + p * Store.ZOOM_PACE
                        reveal()
                    }

                    override fun onStartTrackingTouch(x: SeekBar?) {}

                    override fun onStopTrackingTouch(x: SeekBar?) {}
                }
            )
        }
    reveal()
    val c =
        boxOf(
            v.row(
                v.labelOf(tr("Dimensione dell'interfaccia")).apply { layoutParams = spot(0, bulk = 1f) },
                percent,
            ),
            bar,
            tryOut,
            uses,
        )
    if (current != 100)
        c.addView(
            v.button(tr("Torna alla dimensione normale"), false, tall = 42) { keep(100) }
                .apply { layoutParams = spot(CORRECT, above = v.dp(8)) }
        )
    c.addView(
        v.explain(tr("Rimpicciolisce o ingrandisce tutto insieme: icone, spazi e testo. Solo su questo dispositivo."))
    )
}

/** A made-up row of the list with two buttons, drawn at the size of `p`. */
internal fun SettingsScreen.preview(p: Ui) =
    p.stack(
            12,
            p.row(
                p.caption("A", 17, true, android.graphics.Color.WHITE).apply {
                    gravity = android.view.Gravity.CENTER
                    background = p.rounded(p.col.full, 99)
                    layoutParams = spot(p.dp(42), p.dp(42))
                },
                p.stack(
                        0,
                        p.row(
                            p.caption("Anna Rossi", 16, true, rows = 1).apply { layoutParams = spot(0, bulk = 1f) },
                            p.caption("09:41", 13, hue = p.col.muted),
                        ),
                        p.caption(tr("Posta nuova"), 15, rows = 1),
                        p.caption(tr("Mittente, oggetto e inizio del messaggio"), 14, hue = p.col.muted, rows = 1),
                    )
                    .apply { layoutParams = spot(0, bulk = 1f).apply { marginStart = p.dp(12) } },
            ),
            p.row(
                    p.button(tr("Rispondi"), tall = 40) {}
                        .apply {
                            isClickable = false
                            layoutParams = spot(CORRECT)
                        },
                    p.glyph(R.drawable.i_archive, "", bottom = p.col.veil) {}
                        .apply {
                            isClickable = false
                            (layoutParams as LinearLayout.LayoutParams).marginStart = p.dp(8)
                        },
                )
                .apply { layoutParams = spot(above = p.dp(10)) },
        )
        .apply { background = p.rounded(p.col.surface2, 16) }
