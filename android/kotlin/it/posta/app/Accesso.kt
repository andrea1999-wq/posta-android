package it.posta.app

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.Drawable
import android.net.Uri
import android.text.InputType
import android.util.Base64
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONObject

/** Entrare: nome utente e password qui, oppure impronta, volto o PIN nel browser. */
internal class Accesso(private val s: MainActivity, private val dentro: () -> Unit) {
    private val v = s.v
    private val scheda = v.colonna(28).apply { background = v.tondo(v.col.velata(v.col.superficie, .91f), 36, v.col.contorno); elevation = v.dp(if (v.col.scuro) 0 else 10).toFloat() }
    private var modi = JSONObject(); private var nuovo = false
    /** The invitation's code, once the server has recognised it, and the name of whoever is coming back (null: a new user). */
    private var invito: String? = null; private var rientra: String? = null; private var incolla = false

    init {
        disegna()
        val fuori = v.colonna(0, scheda.apply { layoutParams = posto(minOf(v.dp(400), s.resources.displayMetrics.widthPixels - v.dp(40))) },
            v.bottone(s.tr("Cambia server"), nudo = true, principale = false) { s.startActivity(Intent(s, Impostazioni::class.java)) }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(10)) }).apply { gravity = Gravity.CENTER; v.dp(20).let { setPadding(it, it, it, it) } }
        s.mostra(ScrollView(s).apply { background = Sfondo(v); isFillViewport = true; addView(fuori) })
        s.fai({ Api.ogg(s, "GET", "/auth/methods") }, {}) { modi = it; /* Al primissimo avvio non c'è ancora nessuno: si apre subito la registrazione. */ if (it.optBoolean("registrationCode")) nuovo = true; if (invito == null && !incolla && (it.optBoolean("passkey") || it.optBoolean("registration"))) disegna() }
        Dati.di(s).getString("invito", "")!!.takeIf { it.isNotEmpty() }?.let { c -> Dati.di(s).edit().remove("invito").commit(); riconosci(c) { incolla = true; disegna(it) } }
    }
    private fun riconosci(codice: String, no: (String) -> Unit) = s.fai({ Api.ogg(s, "POST", "/auth/invite", JSONObject().put("code", codice)) }, { no(Api.spiega(s, it)) }) { invito = codice; rientra = it.str("username"); incolla = false; disegna() }
    /** Where the link received is pasted. */
    private fun disegnaIncolla(giu: (View, Number) -> Unit, detto: String) {
        giu(v.testo(s.tr("Incolla il collegamento che hai ricevuto da chi gestisce il server."), 15, colore = v.col.tenue).apply { gravity = Gravity.CENTER }, 6)
        val campo = v.campo(s.tr("Collegamento"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { isSingleLine = true; contentDescription = s.tr("Collegamento") }
        val errore = errore(detto); giu(campo, 22); giu(errore, 4)
        giu(v.bottone(s.tr("Continua")) {
            val t = campo.text.toString().trim(); val c = Utenti.codice(t); val base = if ('#' in t) Rete.indirizzo(t) else null
            if (c == null) errore.text = s.tr("Questo non è un invito di Posta.")
            else if (base != null && base != Dati.base(s)) errore.text = s.tr("Questo invito è per un altro server: tocca «Cambia server» e incollalo lì.")
            else { errore.text = ""; s.nascondiTastiera(); riconosci(c) { errore.text = it } }
        }, 8)
        giu(v.bottone(s.tr("Indietro"), principale = false, nudo = true) { incolla = false; disegna() }, 6)
    }
    private fun errore(detto: String) = v.testo(detto, 14, colore = v.col.pericolo).apply { gravity = Gravity.CENTER; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    private fun disegnaInvito(giu: (View, Number) -> Unit, codice: String) {
        giu(v.testo(rientra?.let { s.tr("Ciao {0}, scegli una password nuova.", it) } ?: s.tr("Sei stato invitato: scegli come entrare."), 15, colore = v.col.tenue).apply { gravity = Gravity.CENTER }, 6)
        val segreto = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val nome = v.campo(s.tr("Nome utente"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, View.AUTOFILL_HINT_USERNAME); val parola = v.campo("Password", segreto); val ancora = v.campo(s.tr("Ripeti la password"), segreto)
        if (rientra == null) giu(nome, 22)
        giu(parola, if (rientra == null) 10 else 22); giu(ancora, 10); giu(v.testo(s.tr("Almeno {0} caratteri.", 8) + if (rientra == null) "" else " " + s.tr("Gli altri dispositivi, gli assistenti, le passkey e la verifica in due passaggi saranno scollegati."), 13, colore = v.col.tenue), 6)
        val errore = errore(""); giu(errore, 4)
        lateinit var ok: TextView
        val prova = prova@{
            if (parola.text.toString() != ancora.text.toString()) { errore.text = s.tr("Le due password non coincidono"); return@prova }
            errore.text = ""; ok.isEnabled = false; s.nascondiTastiera()
            s.fai({ Api.testo(s, "POST", "/auth/invite/accept", JSONObject().put("code", codice).put("username", nome.text.toString().trim()).put("password", parola.text.toString())) }, { ok.isEnabled = true; errore.text = Api.spiega(s, it) }) {
                if (Dati.accesso(s) == null) { ok.isEnabled = true; errore.text = s.tr("Il server non ha confermato l'accesso. Riprova.") } else { Posta.dimentica(); dentro() }
            }
        }
        ok = v.bottone(if (rientra == null) s.tr("Crea utente") else s.tr("Entra"), fai = prova)
        ancora.imeOptions = EditorInfo.IME_ACTION_GO; ancora.setOnEditorActionListener { _, _, _ -> prova(); true }
        giu(ok, 8); giu(v.bottone(s.tr("Annulla"), principale = false, nudo = true) { invito = null; rientra = null; disegna() }, 6)
    }
    private fun disegna(detto: String = "") {
        val testi = scheda.scritti(); scheda.removeAllViews()
        fun giu(x: View, n: Number = 10) = scheda.addView(x, posto(sopra = v.dp(n)))
        scheda.addView(ImageView(s).apply { setImageResource(R.mipmap.icona); clipToOutline = true; outlineProvider = object : ViewOutlineProvider() { override fun getOutline(x: View, o: Outline) = o.setRoundRect(0, 0, x.width, x.height, v.dp(16).toFloat()) }; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, posto(v.dp(68), v.dp(68), sopra = v.dp(8)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        giu(v.testo("Posta", 28, true).apply { gravity = Gravity.CENTER }, 12)
        invito?.let { disegnaInvito(::giu, it); return }
        if (incolla) { disegnaIncolla(::giu, detto); return }
        giu(v.testo(if (nuovo) s.tr("Crea il tuo accesso.") else s.tr("La tua posta, sul tuo server."), 15, colore = v.col.tenue).apply { gravity = Gravity.CENTER }, 6)
        val segreto = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; val semplice = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val nome = v.campo(s.tr("Nome utente"), semplice, View.AUTOFILL_HINT_USERNAME); val parola = v.campo("Password", segreto, View.AUTOFILL_HINT_PASSWORD); val ancora = v.campo(s.tr("Ripeti la password"), segreto)
        val conAvvio = nuovo && modi.optBoolean("registrationCode")
        val codice = v.campo(if (nuovo) s.tr("Codice di avvio") else s.tr("Codice di verifica o di recupero"), semplice).apply { visibility = if (conAvvio) View.VISIBLE else View.GONE }
        val errore = errore("")
        testi.getOrNull(0)?.let(nome::setText); testi.getOrNull(1)?.let(parola::setText)
        giu(nome, 22); giu(parola)
        if (nuovo) { giu(ancora); giu(v.testo(s.tr("Almeno {0} caratteri.", 8), 13, colore = v.col.tenue), 6) }
        giu(codice); if (conAvvio) giu(v.testo(s.tr("È scritto nel registro del server: così solo chi lo gestisce può creare il primo utente."), 13, colore = v.col.tenue), 6)
        lateinit var entra: TextView
        val prova = prova@{
            if (nuovo && parola.text.toString() != ancora.text.toString()) { errore.text = s.tr("Le due password non coincidono"); return@prova }
            errore.text = ""; entra.isEnabled = false; s.nascondiTastiera()
            val j = JSONObject().put("username", nome.text.toString().trim()).put("password", parola.text.toString()).put("code", codice.text.toString().trim())
            s.fai({ Api.testo(s, "POST", if (nuovo) "/auth/password/register" else "/auth/password/login", j) }, { e ->
                entra.isEnabled = true
                if (e is Api.Errore && e.codice) { if (codice.visibility == View.VISIBLE) errore.text = e.message; codice.visibility = View.VISIBLE; codice.setText(""); codice.requestFocus() } else errore.text = Api.spiega(s, e)
            }) { if (Dati.accesso(s) == null) { entra.isEnabled = true; errore.text = s.tr("Il server non ha confermato l'accesso. Riprova.") } else { Posta.dimentica(); dentro() } }
        }
        giu(errore, 4)
        entra = v.bottone(if (nuovo) s.tr("Crea utente") else s.tr("Entra"), fai = prova)
        for (c in listOf(if (nuovo) ancora else parola, codice)) { c.imeOptions = EditorInfo.IME_ACTION_GO; c.setOnEditorActionListener { _, _, _ -> prova(); true } }
        giu(entra, 8)
        if (modi.optBoolean("passkey") && !nuovo) giu(v.bottone(s.tr("Entra con impronta, volto o PIN"), false, R.drawable.i_impronta) { DalBrowser.vai(s) })
        if (modi.optBoolean("registration") && !modi.optBoolean("registrationCode")) giu(v.bottone(if (nuovo) s.tr("Ho già un utente") else s.tr("Crea un utente"), principale = false, nudo = true) { nuovo = !nuovo; disegna() }, 6)
        if (!conAvvio) giu(v.bottone(s.tr("Ho un invito"), principale = false, nudo = true) { incolla = true; disegna() }, 0)
    }
    private fun LinearLayout.scritti() = (0 until childCount).map { getChildAt(it) }.filterIsInstance<EditText>().map { it.text.toString() }

    /** Le due macchie di colore dietro la scheda. */
    private class Sfondo(private val v: Vista) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(k: Canvas) {
            val b = bounds; k.drawColor(v.col.fondo)
            fun macchia(x: Float, y: Float, r: Float, c: Int, a: Float) { p.shader = RadialGradient(x, y, r, v.col.velata(c, a), v.col.velata(c, 0f), Shader.TileMode.CLAMP); k.drawRect(b, p) }
            macchia(b.width() * .12f, 0f, b.width() * .95f, 0xFF0A64F0.toInt(), .28f); macchia(b.width().toFloat(), b.height().toFloat(), b.width() * .95f, 0xFF7C4BD0.toInt(), .26f)
        }
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(c: ColorFilter?) {}
        @Deprecated("") override fun getOpacity() = PixelFormat.OPAQUE
    }
}

/**
 * L'accesso fatto nel browser del telefono, dove le passkey funzionano con qualsiasi server.
 * Torna indietro un codice che vale due minuti e una volta sola, e solo insieme al segreto rimasto qui (come PKCE).
 */
internal object DalBrowser {
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    fun impronta(segreto: String) = b64(MessageDigest.getInstance("SHA-256").digest(segreto.toByteArray()))
    fun vai(s: Schermata) {
        val segreto = b64(ByteArray(32).also { SecureRandom().nextBytes(it) })
        Dati.di(s).edit().putString("segreto", segreto).putLong("segretoDa", System.currentTimeMillis()).commit()
        s.apriNelBrowser(Dati.base(s) + "/?app=" + impronta(segreto))
    }
    fun torna(s: Schermata, u: Uri, fatto: () -> Unit) {
        val d = Dati.di(s); val segreto = d.getString("segreto", null); val da = d.getLong("segretoDa", 0)
        d.edit().remove("segreto").remove("segretoDa").commit()
        val codice = u.getQueryParameter("code") ?: return
        // Solo se l'accesso era partito da qui, e da poco.
        if (segreto == null || System.currentTimeMillis() - da !in 0..900_000 || Dati.accesso(s) != null) return
        s.fai({ Api.testo(s, "POST", "/auth/app/token", JSONObject().put("code", codice).put("verifier", segreto)) }) { if (Dati.accesso(s) != null) { Posta.dimentica(); fatto() } else s.avviso(s.tr("Il server non ha confermato l'accesso. Riprova.")) }
    }
}
