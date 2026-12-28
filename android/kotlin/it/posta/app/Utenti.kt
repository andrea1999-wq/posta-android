package it.posta.app

import android.animation.*
import android.content.Intent
import android.graphics.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.*

/** What the server allows (`sotto` in its users.rs), and the sums of the bars: as in web/src/components/UserSettings.tsx. */
internal object Regole {
    val COSE = listOf("accounts", "sends", "cache")
    /** What `mine` may do to somebody whose role is `role`. */
    fun azioni(mio: String, ruolo: String, me: Boolean): List<String> = when {
        me || ruolo == "owner" || (mio != "owner" && ruolo != "user") -> emptyList()
        mio == "owner" -> listOf("limits", "manager", "owner", "reset", "delete")
        else -> listOf("limits", "reset", "delete")
    }
    /** The space is told in bytes and limited in MB. */
    fun usato(cosa: String, n: Long): Double = if (cosa == "cache") Math.round(n / 104857.6) / 10.0 else n.toDouble()
    /** From 0 to 100; null: there's no limit. */
    fun percento(n: Double, limite: Long): Int? = if (limite <= 0) null else minOf(100, Math.round(n / limite * 100).toInt())
    /** How much of its time an invitation still has, from 0 to 1. */
    fun resta(from: Long, to: Long, ora: Long): Float = if (to <= from) 0f else ((to - ora).toFloat() / (to - from)).coerceIn(0f, 1f)
    fun massimo(cosa: String) = if (cosa == "accounts") 50L else 100_000L
    /** Where one starts from when choosing a number: what there is now, otherwise what new servers have. */
    fun partenza(cosa: String, vararg noti: Long?): Long = noti.firstOrNull { it != null && it > 0 } ?: when (cosa) { "accounts" -> 5L; "sends" -> 200L; else -> 50L }
}

/** The people on this server, for whoever manages it: who is there and how much they take, never their mail. */
internal class Utenti(private val s: Impostazioni, posizione: LinearLayout, private val tinta: Int) {
    private val v = s.v
    private val inviti = v.colonna(0); private val persone = v.colonna(0); private val perTutti = v.colonna(0)
    /** The first time the cards come up one after the other and the bars fill. */
    private var nuova = true
    private var fermi = false
    /** The colours of the roles, readable as text too on every theme. */
    private val ombra = Sezioni.misto(tinta, v.col.testo, .62f); private val oro = Sezioni.misto(PROPRIETARIO, v.col.testo, .62f)
    private val numeri = java.text.NumberFormat.getInstance(Quando.lingua(s)).apply { maximumFractionDigits = 1 }

    init {
        posizione.addView(v.spiega(s.tr("Ognuno ha le sue caselle, i suoi calendari e le sue impostazioni. Qui vedi chi c'è e quanto usa, mai la loro posta.")).apply { layoutParams = posto(lato = v.dp(6), sotto = v.dp(12)) })
        for (x in listOf(inviti, persone, perTutti)) posizione.addView(x)
        persone.addView(v.gira())
        s.fai({ Api.ogg(s, "GET", "/api/users") }, { persone.removeAllViews(); persone.addView(v.scheda(v.testo(Api.spiega(s, it), 14.5, colore = v.col.pericolo))) }) { metti(it) }
    }
    private fun giorno(t: String?) = Quando.corta(s, istante(t))
    /** One thing at a time, however quickly one taps. */
    private fun <T> manda(lavoro: () -> T, fatto: (T) -> Unit) {
        if (fermi) return
        fermi = true; s.nascondiTastiera()
        s.fai(lavoro, { fermi = false; s.sbaglio(it) }) { fermi = false; fatto(it) }
    }

    private fun metti(j: JSONObject) {
        val ognuno = j.optJSONArray("users").oggetti(); val mio = ognuno.firstOrNull { it.optBoolean("me") }?.optString("role") ?: "manager"; val tutti = j.getJSONObject("limits")
        for (x in listOf(inviti, persone, perTutti)) x.removeAllViews()
        inviti.addView(riquadroInvito()); attese(j.optJSONArray("invites").oggetti())
        persone.addView(v.etichetta(if (ognuno.size == 1) s.tr("1 persona") else s.tr("{0} persone", ognuno.size)).apply { layoutParams = posto(sopra = v.dp(4), lato = v.dp(6), sotto = v.dp(8)) })
        ognuno.forEachIndexed { i, u -> persone.addView(persona(u, mio, tutti).also { if (nuova) entra(it, i) }) }
        if (mio == "owner") perTutti.addView(v.scheda(v.etichetta(s.tr("Limiti di chi non ne ha di suoi")), misure(tutti, null), v.spiega(s.tr("Valgono per tutti tranne te. Abbassandoli non si toglie nulla: si fermano solo le aggiunte.")).apply { layoutParams = posto(sopra = v.dp(12)) },
            v.bottone(s.tr("Cambia"), false, R.drawable.i_limiti, alto = 42) { limiti(s.tr("Limiti di chi non ne ha di suoi"), tutti, null, "/api/users/limits") }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(12)) }))
        nuova = false
    }
    private fun entra(x: View, i: Int) { x.alpha = 0f; x.translationY = v.dp(18).toFloat(); x.animate().alpha(1f).translationY(0f).setStartDelay(minOf(i, 8) * 55L).setDuration(300).setInterpolator(Moto.CURVA) }

    // ---- invitations ----------------------------------------------------------------------------------

    private fun riquadroInvito() = v.fila(FrameLayout(s).apply { background = v.tondo(tinta, 15); addView(v.figura(R.drawable.i_utente_piu, Color.WHITE), FrameLayout.LayoutParams(v.dp(22), v.dp(22), Gravity.CENTER)); layoutParams = posto(v.dp(44), v.dp(44)) },
        v.colonna(0, v.testo(s.tr("Invita qualcuno"), 16, true), v.testo(s.tr("Un collegamento che vale una volta sola, per 7 giorni."), 13, colore = v.col.testo2)).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(13) } }).apply {
        background = v.tocco(v.tondo(Sezioni.misto(tinta, v.col.superficie, if (v.col.scuro) .22f else .09f), 24, v.col.velata(tinta, .35f)), 24); v.dp(15).let { setPadding(it, it, it, it) }; layoutParams = posto(sotto = v.dp(12))
        accessibilityDelegate = Vista.PULSANTE; setOnClickListener { invita() }
    }
    private fun invita() {
        val f = Foglio(s, s.tr("Invita qualcuno")); val nome = s.tr("Per chi è (solo per ricordartelo)")
        val nota = v.campo(nome, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS).apply { contentDescription = nome; isSingleLine = true; filters = arrayOf(InputFilter.LengthFilter(60)) }
        f.corpo.addView(v.spiega(s.tr("Un collegamento che vale una volta sola, per 7 giorni.")).apply { layoutParams = posto(sotto = v.dp(12)) }); f.corpo.addView(nota)
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, v.bottone(s.tr("Crea l'invito")) { manda({ Api.ogg(s, "POST", "/api/users/invites", JSONObject().put("note", nota.text.toString().trim())) }) { r ->
            collegamento(f, r, null); s.fai({ Api.ogg(s, "GET", "/api/users") }) { metti(it) }
        } }); f.apri(); nota.requestFocus()
    }
    /** The link is told only once: closing asks nothing, but it says so. */
    private fun collegamento(f: Foglio, r: JSONObject, perChi: String?) {
        val u = r.getString("url")
        f.svuota(); f.titolo(if (perChi == null) s.tr("Invita qualcuno") else s.tr("Nuovo accesso per {0}", perChi))
        f.corpo.addView(v.testo(if (perChi == null) s.tr("Manda questo collegamento a chi vuoi invitare") else s.tr("Manda questo collegamento a {0}", perChi), 16, true).apply { layoutParams = posto(sotto = v.dp(10)) })
        f.corpo.addView(v.fila(v.testo(u, 14).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); layoutParams = posto(0, peso = 1f) }, v.bottone(s.tr("Copia"), false, alto = 40) { s.copia(u) }.apply { layoutParams = posto(GIUSTO).apply { marginStart = v.dp(10) } })
            .apply { background = v.tondo(v.col.velata(tinta, .1f), 18); v.dp(13).let { setPadding(it, it, it, it) } })
        f.corpo.addView(v.spiega(s.tr("Vale una volta sola, fino al {0}. Chi lo apre entra: mandalo solo alla persona giusta. Non lo rivedrai più.", giorno(r.optString("expiresAt")))).apply { layoutParams = posto(sopra = v.dp(12)) })
        f.pulsanti(v.bottone(s.tr("Condividi"), false) { s.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u), null)) }, v.bottone(s.tr("Fatto")) { f.chiudi() }); f.inCima()
    }
    private fun attese(l: List<JSONObject>) {
        if (l.isEmpty()) return
        inviti.addView(v.lista(l.map { x ->
            val parte = Regole.resta(istante(x.str("createdAt")), istante(x.str("expiresAt")), System.currentTimeMillis()); val nome = x.optString("note").ifBlank { s.tr("Invito") }
            v.fila(FrameLayout(s).apply { addView(Anello(v, tinta, parte, nuova), FrameLayout.LayoutParams(PIENO, PIENO)); addView(v.figura(R.drawable.i_non_letto, ombra), FrameLayout.LayoutParams(v.dp(15), v.dp(15), Gravity.CENTER)); layoutParams = posto(v.dp(36), v.dp(36)) },
                v.colonna(0, v.testo(nome, 15, true, righe = 1), v.testo(s.tr("in attesa, scade il {0}", giorno(x.str("expiresAt"))), 13, colore = v.col.tenue)).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } },
                v.icona(R.drawable.i_chiudi, s.tr("Togli l'invito") + ", " + nome) { manda({ Api.ogg(s, "DELETE", "/api/users/invites/" + Api.q(x.getString("id"))) }) { metti(it) } })
        }))
    }

    // ---- a person -------------------------------------------------------------------------------------

    private fun nomeRuolo(r: String) = if (r == "owner") s.tr("Proprietario") else s.tr("Gestore")
    private fun faccia(u: JSONObject, grande: Int): View {
        val ruolo = u.optString("role")
        return FrameLayout(s).apply {
            layoutParams = posto(v.dp(grande + 4), v.dp(grande + 4)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(Avatar(v, grande).apply { chiamato(u.optString("name")) }, FrameLayout.LayoutParams(v.dp(grande), v.dp(grande)))
            if (ruolo != "user") addView(FrameLayout(s).apply {
                background = v.tondo(if (ruolo == "owner") PROPRIETARIO else tinta, 99).apply { setStroke(v.dp(2), v.col.superficie) }
                addView(v.figura(if (ruolo == "owner") R.drawable.i_corona else R.drawable.i_scudo, Color.WHITE), FrameLayout.LayoutParams(v.dp(12), v.dp(12), Gravity.CENTER))
                if (nuova) { scaleX = 0f; scaleY = 0f; animate().scaleX(1f).scaleY(1f).setStartDelay(260).setDuration(340).setInterpolator(android.view.animation.OvershootInterpolator(2.4f)) }
            }, FrameLayout.LayoutParams(v.dp(23), v.dp(23), Gravity.BOTTOM or Gravity.END))
        }
    }
    private fun pillola(t: String, ombra: Int) = v.testo(t, 12, true, ombra, 1).apply { background = v.tondo(v.col.velata(ombra, .14f), 99); setPadding(v.dp(8), v.dp(2), v.dp(8), v.dp(2)); layoutParams = posto(GIUSTO).apply { marginStart = v.dp(7) } }
    private fun chi(u: JSONObject, grande: Int): LinearLayout {
        val ruolo = u.optString("role"); val name = v.fila(v.testo(u.optString("name"), 16, true, righe = 1))
        if (u.optBoolean("me")) name.addView(pillola(s.tr("tu"), v.col.testo2))
        if (ruolo != "user") name.addView(pillola(nomeRuolo(ruolo), if (ruolo == "owner") oro else ombra))
        val visto = (u.str("lastSeen")?.let { s.tr("visto {0}", giorno(it)) } ?: s.tr("nessun dispositivo collegato")) + if (u.optBoolean("twoFactor")) " · " + s.tr("due passaggi") else ""
        return v.fila(faccia(u, grande), v.colonna(0, name, v.testo(visto, 13, colore = v.col.tenue)).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } })
    }
    private fun persona(u: JSONObject, mio: String, tutti: JSONObject): View {
        val puo = Regole.azioni(mio, u.optString("role"), u.optBoolean("me")); val testa = chi(u, 46)
        if (puo.isNotEmpty()) testa.addView(v.figura(R.drawable.i_destra, v.col.tenue, 18))
        lateinit var riquadro: View
        riquadro = v.scheda(testa, misure(u.getJSONObject("limits"), u).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = v.dp(14) }).apply {
            if (puo.isNotEmpty()) { background = v.tocco(v.tondo(v.col.superficie, 24, v.col.contorno), 24); accessibilityDelegate = Vista.PULSANTE; setOnClickListener { azioni(u, puo, tutti, riquadro) } }
        }
        return riquadro
    }
    private fun nomeDi(w: String) = when (w) { "accounts" -> s.tr("Caselle collegate"); "sends" -> s.tr("Messaggi al giorno"); else -> s.tr("Spazio (MB)") }
    private fun spiegaDi(w: String) = when (w) { "accounts" -> s.tr("Ogni casella tiene aperti dei collegamenti sul server."); "sends" -> s.tr("Quanti ne può spedire in un giorno, con tutte le sue caselle. Conta ogni destinatario."); else -> s.tr("Le mail tenute pronte sul server, per aprirle subito. Oltre, le più vecchie si riprendono dalla casella.") }
    private fun iconaDi(w: String) = when (w) { "accounts" -> R.drawable.i_arrivo; "sends" -> R.drawable.i_invia; else -> R.drawable.i_disco }
    private fun quanto(n: Long) = if (n == 0L) "∞" else numeri.format(n)
    /** The three measures side by side; `u` null: only the limits, with nobody using them. */
    private fun misure(limiti: JSONObject, u: JSONObject?) = v.fila().apply {
        layoutParams = posto(); isBaselineAligned = false
        for (w in Regole.COSE) {
            val limite = limiti.optLong(w); val n = u?.let { Regole.usato(w, it.optLong(w)) }; val parte = n?.let { Regole.percento(it, limite) }
            val colore = if (parte == null || parte < 80) tinta else if (parte < 100) v.col.notifica else v.col.pericolo
            val detto = SpannableStringBuilder(if (n == null) quanto(limite) else numeri.format(n)).apply { setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, length, 0); if (n != null) { val i = length; append(" / " + quanto(limite)); setSpan(android.text.style.ForegroundColorSpan(v.col.tenue), i, length, 0) } }
            addView(v.colonna(0, v.fila(v.figura(iconaDi(w), if (parte != null && parte >= 80) colore else v.col.tenue, 15), v.testo(detto, 13.5, righe = 1).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(6) } })).apply {
                if (n != null) addView(Barra(v, colore, (parte ?: 0) / 100f, nuova), posto(PIENO, v.dp(5), sopra = v.dp(7)))
                contentDescription = nomeDi(w) + ": " + detto; isFocusable = true
            }, posto(0, peso = 1f).apply { if (childCount > 0) marginStart = v.dp(14) })
        }
    }
    private fun azioni(u: JSONObject, puo: List<String>, tutti: JSONObject, riquadro: View) {
        val f = Foglio(s, null); val name = u.optString("name"); val gestisce = u.optString("role") == "manager"
        f.corpo.addView(chi(u, 46).apply { setPadding(v.dp(12), v.dp(4), v.dp(12), v.dp(14)) })
        for (k in puo) {
            val (icona, nome) = when (k) {
                "limits" -> R.drawable.i_limiti to s.tr("Limiti"); "manager" -> if (gestisce) R.drawable.i_utente_meno to s.tr("Togli la gestione") else R.drawable.i_scudo to s.tr("Nomina gestore")
                "owner" -> R.drawable.i_corona to s.tr("Cedi il server"); "reset" -> R.drawable.i_chiave to s.tr("Ha perso la password"); else -> R.drawable.i_elimina to s.tr("Elimina utente")
            }
            val colore = when (k) { "delete" -> v.col.pericolo; "owner" -> oro; else -> ombra }
            f.corpo.addView(v.fila(FrameLayout(s).apply { background = v.tondo(v.col.velata(colore, .13f), 13); addView(v.figura(icona, colore), FrameLayout.LayoutParams(v.dp(20), v.dp(20), Gravity.CENTER)); layoutParams = posto(v.dp(40), v.dp(40)) },
                v.testo(nome, 16, colore = if (k == "delete") v.col.pericolo else v.col.testo).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(14) } }).apply {
                background = v.tocco(null, 18); setPadding(v.dp(12), v.dp(7), v.dp(12), v.dp(7)); minimumHeight = v.dp(56); accessibilityDelegate = Vista.PULSANTE
                setOnClickListener { f.chiudi(); if (k == "limits") limiti(name, u.getJSONObject("ownLimits"), tutti, "/api/users/${Api.q(u.getString("id"))}/limits") else sicuro(u, k, gestisce, riquadro) }
            })
        }
        f.apri()
    }
    /** The question before doing something to somebody, with what will happen and one's own password. */
    private fun sicuro(u: JSONObject, cosa: String, gestisce: Boolean, riquadro: View) {
        val name = u.optString("name")
        val (titolo, testo, pulsanti) = when (cosa) {
            "manager" -> if (gestisce) Triple(s.tr("Togliere la gestione a {0}?", name), s.tr("Resta un utente come gli altri. Gli inviti che ha creato e non ancora usati non valgono più."), s.tr("Togli la gestione"))
                else Triple(s.tr("{0} gestirà il server con te?", name), s.tr("Potrà invitare persone, farle rientrare, eliminarle, cambiare i loro limiti e gli accessi di Google e Microsoft. Non potrà toccare te né gli altri gestori."), s.tr("Nomina gestore"))
            "owner" -> Triple(s.tr("Cedere il server a {0}?", name), s.tr("{0} diventa il proprietario e tu resti gestore. Per tornare indietro dovrà essere {1} a ridarti il server.", name, name), s.tr("Cedi il server"))
            "reset" -> Triple(s.tr("Nuovo accesso per {0}", name), s.tr("Finché non usa il collegamento non cambia nulla. {0} riceverà un avviso sui dispositivi ancora collegati.", name), s.tr("Crea il collegamento"))
            else -> Triple(s.tr("Eliminare {0}?", name), s.tr("Spariscono da questo server le sue caselle collegate, i contatti, le regole e i messaggi non ancora spediti. La posta resta nelle sue caselle. Non si può annullare."), s.tr("Elimina utente"))
        }
        val f = Foglio(s, titolo); val nome = s.tr("La tua password di Posta")
        val p = v.campo(nome, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, View.AUTOFILL_HINT_PASSWORD).apply { contentDescription = nome }
        f.corpo.addView(v.testo(testo, 15, colore = v.col.testo2).apply { setLineSpacing(0f, 1.12f); layoutParams = posto(sotto = v.dp(14)) }); f.corpo.addView(p)
        val percorso = "/api/users/${Api.q(u.getString("id"))}/" + if (cosa == "manager") "role" else cosa
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, v.bottone(pulsanti, rosso = cosa == "delete") {
            val o = JSONObject().put("password", p.text.toString()); if (cosa == "manager") o.put("manager", !gestisce)
            manda({ Api.ogg(s, "POST", percorso, o) }) { r -> when (cosa) {
                "reset" -> collegamento(f, r, name)
                // It folds away first, then the list closes over it.
                "delete" -> { f.chiudi(); riquadro.animate().alpha(0f).scaleX(.9f).scaleY(.9f).setStartDelay(0).setDuration(240).setInterpolator(Moto.CURVA).withEndAction { metti(r) } }
                else -> { f.chiudi(); metti(r); if (cosa == "owner") s.fai({ Api.ogg(s, "GET", "/api/me") }, {}) { Posta.io = it } }
            } }
        }); f.apri(); p.requestFocus()
    }

    // ---- limits ---------------------------------------------------------------------------------------

    /** Like everyone else, a number, or as much as they like. `everyone` null: these are the limits of everyone else. */
    private fun limiti(titolo: String, ora: JSONObject, tutti: JSONObject?, percorso: String) {
        val f = Foglio(s, titolo); val scelti = Regole.COSE.associateWith { if (ora.isNull(it)) null else ora.optLong(it) }.toMutableMap()
        for (w in Regole.COSE) {
            val uguale = tutti?.optLong(w); val grande = v.testo("", 20, true, ombra, 1)
            val campo = v.campo(nomeDi(w), InputType.TYPE_CLASS_NUMBER).apply { contentDescription = nomeDi(w); isSingleLine = true; filters = arrayOf(InputFilter.LengthFilter(6)); layoutParams = posto(sopra = v.dp(8)) }
            fun dillo() { val n = scelti[w]; grande.text = quanto(n ?: uguale ?: 0); campo.visibility = if (n != null && n > 0) View.VISIBLE else View.GONE }
            val modi = listOfNotNull(if (uguale != null) "same" else null, "number", "free")
            val qui = scelti[w].let { modi.indexOf(if (it == null) "same" else if (it == 0L) "free" else "number") }
            scelti[w]?.let { if (it > 0) campo.setText(it.toString()) }
            campo.quandoCambia { t -> if (scelti[w].let { it != null && it > 0 }) { t.toLongOrNull()?.let { scelti[w] = it.coerceIn(1, Regole.massimo(w)) }; grande.text = quanto(scelti[w] ?: 0) } }
            dillo()
            f.corpo.addView(v.colonna(0, v.fila(v.figura(iconaDi(w), ombra, 18), v.testo(nomeDi(w), 15.5, true).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(9) } }, grande),
                v.segmenti(modi.map { when (it) { "same" -> s.tr("Come tutti"); "number" -> s.tr("Al massimo"); else -> s.tr("Senza limite") } }, qui) { i ->
                    scelti[w] = when (modi[i]) { "same" -> null; "free" -> 0L; else -> Regole.partenza(w, campo.text.toString().toLongOrNull()?.coerceAtMost(Regole.massimo(w)), uguale) }
                    if (modi[i] == "number") campo.setText(scelti[w].toString()); dillo()
                }.apply { layoutParams = posto(sopra = v.dp(9)) }, campo, v.spiega(spiegaDi(w))).apply { background = v.tondo(v.col.velata(tinta, .06f), 20); v.dp(14).let { setPadding(it, it, it, it) }; layoutParams = posto(sotto = v.dp(10)) })
        }
        f.pulsanti(v.bottone(s.tr("Annulla"), false) { f.chiudi() }, v.bottone(s.tr("Salva i limiti")) {
            val o = JSONObject(); for ((k, n) in scelti) o.put(k, n ?: JSONObject.NULL)
            manda({ Api.ogg(s, "PUT", percorso, o) }) { f.chiudi(); metti(it) }
        }); f.apri()
    }
    companion object {
        private val PROPRIETARIO = 0xFFB45309.toInt()
        /** The secret in an invitation link, or written alone: null if there isn't one. */
        fun codice(testo: String) = Regex("^(?:\\S*#invito=)?([\\w-]{43})$").find(testo.trim())?.groupValues?.get(1)
    }
}

/** A thin bar that fills up to `part`; `moves`: from empty, the first time it's seen. */
internal class Barra(private val v: Vista, private val tinta: Int, private val parte: Float, muove: Boolean) : View(v.c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val ora = Riempi(this, parte, muove)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); ora.parti() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); ora.fermati() }
    override fun onDraw(k: Canvas) {
        val r = height / 2f; p.color = v.col.velo; k.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
        if (parte > 0) { p.color = tinta; k.drawRoundRect(0f, 0f, maxOf(height.toFloat(), width * ora.qui), height.toFloat(), r, r, p) }
    }
}
/** The time an invitation still has, as a circle that empties. */
internal class Anello(private val v: Vista, private val tinta: Int, parte: Float, muove: Boolean) : View(v.c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = v.dp(3).toFloat(); strokeCap = Paint.Cap.ROUND }; private val ora = Riempi(this, parte, muove)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); ora.parti() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); ora.fermati() }
    override fun onDraw(k: Canvas) { val m = p.strokeWidth / 2 + 1; p.color = v.col.velo; k.drawArc(m, m, width - m, height - m, 0f, 360f, false, p); p.color = tinta; k.drawArc(m, m, width - m, height - m, -90f, 360 * ora.qui, false, p) }
}
private class Riempi(private val x: View, private val to: Float, private val muove: Boolean) {
    var qui = if (muove) 0f else to; private set
    private var a: ValueAnimator? = null
    fun parti() { if (qui != to && a == null) a = ValueAnimator.ofFloat(0f, to).apply { duration = 700; startDelay = 150; interpolator = Moto.CURVA; addUpdateListener { qui = it.animatedValue as Float; x.invalidate() }; start() } }
    fun fermati() { a?.cancel(); a = null; qui = to }
}
