package it.posta.app

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout

/** Where an event is: the search among the places of OpenStreetMap, asked by our server, and the link to the map. */
internal object Places {
    /** Not a link, and long enough to say something. */
    fun isAddress(t: String) = t.trim().length > 2 && !t.contains("http://", true) && !t.contains("https://", true)

    /** Google Maps; null: it isn't a place but a link. */
    fun map(location: String): String? {
        val l = location.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
        return if (l.isEmpty() || l.length > 2 && !isAddress(l)) null
        else "https://www.google.com/maps/search/?api=1&query=" + Api.escape(l.take(300))
    }

    /** Under the field: the search with what it found, and the map. */
    fun placeSearch(s: Screen, field: EditText): LinearLayout {
        val v = s.v
        val found = v.stack(0)
        fun say(t: String) {
            found.removeAllViews()
            found.addView(v.explain(t))
        }
        fun look() {
            val words = field.text.toString().trim()
            if (!isAddress(words)) return say(s.tr("Scrivi almeno tre lettere."))
            s.hideKeyboard()
            say(s.tr("Cerco…"))
            s.perform({ Api.obj(s, "GET", "/api/places?q=" + Api.escape(words)) }, { say(Api.explain(s, it)) }) { j ->
                val l = j.optJSONArray("places").subjects()
                if (!j.optBoolean("available", true))
                    return@perform say(s.tr("La ricerca dei luoghi è spenta su questo server."))
                if (l.isEmpty()) return@perform say(s.tr("Nessun posto con queste parole: va bene anche scritto così."))
                found.removeAllViews()
                found.addView(
                    v.listing(
                            l.map { p ->
                                v.row(
                                        v.figure(R.drawable.i_place, v.col.text2, 18),
                                        v.stack(
                                                0,
                                                v.caption(p.optString("title"), 15.5, true, rows = 1),
                                                v.caption(p.optString("detail"), 13, hue = v.col.muted, rows = 2),
                                            )
                                            .apply {
                                                layoutParams = spot(0, bulk = 1f).apply { marginStart = v.dp(11) }
                                            },
                                    )
                                    .apply {
                                        background = v.tap(null, 14)
                                        accessibilityDelegate = Ui.PUSH
                                        setOnClickListener {
                                            field.setText(p.optString("address"))
                                            found.removeAllViews()
                                        }
                                    }
                            }
                        )
                        .apply { layoutParams = spot(above = v.dp(8)) }
                )
                found.addView(v.explain("© OpenStreetMap"))
            }
        }
        val map =
            v.button(s.tr("Apri in Google Maps"), false, bare = true, tall = 40) {
                map(field.text.toString())?.let(s::openInTheBrowser)
            }
        fun follow(t: String) {
            map.visibility = if (map(t) != null) View.VISIBLE else View.GONE
        }
        field.whenChanged(::follow)
        follow(field.text.toString())
        val push =
            if (Reminders.alerts == null) emptyList()
            else listOf<View>(v.button(s.tr("Cerca il luogo"), false, R.drawable.i_search, tall = 40, perform = ::look))
        return v.stack(0, SideBySide(v, push + map).apply { layoutParams = spot(above = v.dp(8)) }, found)
    }
}
