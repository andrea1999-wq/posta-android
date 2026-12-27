package it.posta.app

import android.content.Intent
import android.text.*
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.*
import android.widget.*
import org.json.*

/** Google's and Microsoft's sign-ins, set once by the server's manager: as in web/src/components/ServerSignIns.tsx. */
internal class Accessi(private val s: Impostazioni, private val dove: LinearLayout) {
    private val v = s.v; private val corpo = v.colonna(0)
    private var tutti: List<JSONObject>? = null; private var fonti: List<JSONObject>? = null; /** Drive for big files: ok, off, missing, unknown. */ private var drive: String? = null; private var errore: String? = null; private var occupato = false
    /** What is being typed, and for whom. */
    private var aperto: String? = null; private var chiave = ""; private var segreto = ""
    init {
        dove.addView(corpo); disegna()
        s.fai({ Api.lista(s, "/api/server/oauth") }, { errore = Api.spiega(s, it); disegna() }) { l -> tutti = l; disegna(); if (l.any { it.optString("provider") == "google" && it.str("clientId") != null }) { calendari(); controllaDrive() } }
    }
    private fun calendari() = s.fai({ Api.lista(s, "/api/calendars") }, {}) { fonti = it; disegna() }
    /** An older server doesn't have it: nothing is said. */
    private fun controllaDrive(detto: Boolean = false) = s.fai({ Api.ogg(s, "GET", "/api/drives/check").optString("google") }, {}) { drive = it; disegna(); if (detto && it == "off") s.avviso(s.tr("L’API di Google Drive è spenta.")) }
    private fun manda(metodo: String, chi: String, dati: JSONObject? = null) {
        if (occupato) return
        occupato = true; errore = null; s.nascondiTastiera(); disegna()
        s.fai({ JSONArray(Api.testo(s, metodo, "/api/server/oauth/$chi", dati)).oggetti() to Api.ogg(s, "GET", "/api/me") }, { occupato = false; errore = Api.spiega(s, it); disegna() }) { (l, io) -> occupato = false; Posta.io = io; tutti = l; aperto = null; chiave = ""; segreto = ""; if (chi == "google") { drive = null; calendari(); controllaDrive() }; s.accessiCambiati() }
    }
    private fun disegna() {
        corpo.removeAllViews(); val l = tutti
        if (l == null) { corpo.addView(errore?.let { v.testo(it, 15, colore = v.col.pericolo) } ?: v.gira()); return }
        for (a in l) corpo.addView(uno(a))
        errore?.let { corpo.addView(v.testo(it, 14.5, colore = v.col.pericolo).apply { layoutParams = posto(lato = v.dp(8), sotto = v.dp(12)) }) }
    }
    private fun uno(a: JSONObject): View {
        val chi = a.optString("provider"); val google = chi == "google"; val client = a.str("clientId"); val nome = DalSito.NOMI.getValue(chi); val manca = google && client != null && fonti?.none { it.optString("kind") == "google" } == true
        val c = v.scheda(v.fila(ImageView(s).apply { setImageResource(if (google) R.drawable.i_google else R.drawable.i_microsoft); imageTintList = android.content.res.ColorStateList.valueOf(v.col.testo); layoutParams = posto(v.dp(22), v.dp(22)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, v.testo(if (google) s.tr("Google (Gmail e calendari)") else s.tr("Microsoft (Outlook, Hotmail, 365)"), 16, true).apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(12) } }))
        val mancaDrive = google && client != null && drive in listOf("off", "missing")
        val (stato, tinta) = if (manca) s.tr("Acceso, manca il calendario") to v.col.notifica else if (mancaDrive) s.tr("Acceso, manca Google Drive") to v.col.notifica else if (client != null) s.tr("Acceso") to v.col.successo else s.tr("Da configurare") to v.col.notifica
        c.addView(v.fila(v.figura(if (client != null && !manca && !mancaDrive) R.drawable.i_fatto else R.drawable.i_attento, tinta, 15), v.testo(stato, 14, true, tinta).apply { setPadding(v.dp(7), 0, 0, 0) }).apply { layoutParams = posto(sopra = v.dp(8)) })
        if (manca) c.addView(avvisoCalendari(s, client))
        if (mancaDrive) c.addView(avvisoDrive(s, client, drive == "off") { if (drive == "off") controllaDrive(true) else Grandi(s).collegaGoogle { controllaDrive() } })
        if (client != null) {
            if (a.optBoolean("fixed")) c.addView(v.spiega(s.tr("Deciso dalla configurazione del server.")))
            else c.addView(v.bottone(s.tr("Spegni"), false, rosso = true, alto = 42) { s.chiedi(s.tr("Spegni"), s.tr("Spegnere l'accesso con {0}? Per riaccenderlo servono di nuovo i dati dell'app.", nome), s.tr("Spegni"), true) { manda("DELETE", chi) } }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(12)); isEnabled = !occupato })
            return c
        }
        c.addView(v.spiega(if (google) s.tr("Senza, le caselle Gmail si collegano solo con una password per le app, e i calendari di Google solo in lettura.") else s.tr("Senza, le caselle Outlook, Hotmail e Microsoft 365 non si possono collegare: Microsoft non accetta più le password.")))
        if (aperto != chi) { c.addView(v.bottone(s.tr("Configura"), false, alto = 42) { aperto = chi; chiave = ""; segreto = ""; errore = null; disegna() }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(12)) }); return c }
        passi(c, a, google)
        lateinit var ok: TextView
        fun pronto() { val si = !occupato && if (google) chiave.isNotBlank() && segreto.isNotBlank() else idMicrosoft(chiave); ok.isEnabled = si; ok.alpha = if (si) 1f else .45f }
        val testo = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        if (google) c.addView(v.bottone(s.tr("Carica il file JSON"), false, alto = 42) { s.scegliFile { t -> val r = leggiGoogle(t, a.optString("redirect")); if (r.first == null) { errore = s.tr(r.second, a.optString("redirect")) } else { errore = null; chiave = r.first!!; segreto = r.second }; disegna() } }.apply { layoutParams = posto(GIUSTO, sopra = v.dp(12)) })
        val nomeId = if (google) s.tr("ID client") else s.tr("ID applicazione")
        c.addView(v.campo(if (google) nomeId else "00000000-0000-0000-0000-000000000000", testo).apply { setText(chiave); isSingleLine = true; contentDescription = nomeId; quandoCambia { chiave = it; pronto() } }, posto(sopra = v.dp(12)))
        if (google) c.addView(v.campo(s.tr("Segreto del client"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD).apply { setText(segreto); isSingleLine = true; contentDescription = s.tr("Segreto del client"); quandoCambia { segreto = it; pronto() } }, posto(sopra = v.dp(8)))
        ok = v.bottone(s.tr("Accendi"), alto = 42) { manda("PUT", chi, JSONObject().put("clientId", chiave.trim()).put("secret", if (google) segreto.trim() else "")) }
        c.addView(v.fila(v.bottone(s.tr("Annulla"), false, alto = 42) { aperto = null; errore = null; disegna() }.apply { layoutParams = posto(0, peso = 1f) }, ok.apply { layoutParams = posto(0, peso = 1f).apply { marginStart = v.dp(8) } }).apply { layoutParams = posto(sopra = v.dp(12)) })
        pronto(); return c
    }
    /** The steps on Google's or Microsoft's site, with the names one reads there. */
    private fun passi(c: LinearLayout, a: JSONObject, google: Boolean) {
        val ritorno = a.optString("redirect"); val base = ritorno.substringBefore("/auth/"); var n = 0
        fun passo(t: CharSequence) { n++; c.addView(passo(s, n, t)) }
        fun copiare(t: String) = c.addView(v.fila(v.testo(t, 13).apply { typeface = android.graphics.Typeface.MONOSPACE; setTextIsSelectable(true); layoutParams = posto(0, peso = 1f) }, v.icona(R.drawable.i_copia, s.tr("Copia"), misura = 38, dentro = 17) { s.copia(t) }).apply { background = v.tondo(v.col.superficie2, 12); setPadding(v.dp(12), v.dp(2), v.dp(2), v.dp(2)); layoutParams = posto(sopra = v.dp(6)).apply { marginStart = v.dp(24) } })
        if (!google) {
            passo(legami(s, s.tr("Apri {0} e premi «Nuova registrazione»."), s.tr("Entra, Registrazioni app") to "https://entra.microsoft.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade"))
            passo(s.tr("Compila il modulo così, poi premi «Registra»:"))
            for ((k, x) in listOf(s.tr("Nome") to "Posta", s.tr("Tipi di account supportati") to s.tr("Qualsiasi tenant Entra ID + account Microsoft personali"), s.tr("URI di reindirizzamento, la tendina") to s.tr("Client pubblico/nativo (per dispositivi mobili e desktop)")))
                c.addView(v.colonna(0, v.testo(k, 12.5, colore = v.col.tenue), v.testo(x, 14, true)).apply { background = v.tondo(0, 10, v.col.bordo); setPadding(v.dp(12), v.dp(7), v.dp(12), v.dp(7)); layoutParams = posto(sopra = v.dp(6)).apply { marginStart = v.dp(24) } })
            c.addView(v.testo(s.tr("URI di reindirizzamento, l'indirizzo"), 12.5, colore = v.col.tenue).apply { layoutParams = posto(sopra = v.dp(8)).apply { marginStart = v.dp(24) } }); copiare(ritorno)
            passo(s.tr("Nella pagina che si apre copia «ID applicazione (client)» e incollalo qui sotto. Non servono né un segreto né le «Autorizzazioni API»: Posta le chiede quando colleghi la casella."))
            c.addView(v.testo(s.tr("Qualcosa non torna?"), 13.5, true, v.col.testo2).apply { layoutParams = posto(sopra = v.dp(12)) })
            c.addView(v.spiega(s.tr("Hai già registrato l'app senza indirizzo: aprila, poi «Gestisci», «Autenticazione», «Aggiungi URI di reindirizzamento», «Applicazioni per dispositivi mobili e desktop». Non «Web».")))
            c.addView(v.spiega(s.tr("Entra non ti lascia registrare app: serve un account di lavoro che possa farlo, o uno personale con Azure attivo.")))
            return
        }
        passo(legami(s, s.tr("Apri {0}, crea un progetto e premi «Inizia». Nome: Posta. Email: la tua. Pubblico: Esterno."), "Google Auth Platform" to "https://console.cloud.google.com/auth/overview"))
        passo(s.tr("In «Branding», senza logo, metti nell'ordine la pagina iniziale, la privacy e i termini qui sotto. Come dominio autorizzato va il tuo, senza la parte prima (example.com)."))
        for (p in listOf("informazioni", "privacy", "condizioni")) copiare("$base/$p")
        passo(s.tr("In «Pubblico» premi «Pubblica app»: finché resta in prova, Google scollega le caselle ogni 7 giorni."))
        passo(s.tr("In «Client» crea un client di tipo «Applicazione web» con questo URI di reindirizzamento:")); copiare(ritorno)
        passo(s.tr("Scarica subito il file JSON, perché Google mostra il segreto una volta sola, e caricalo qui sotto. Poi cancellalo dal dispositivo."))
        passo(legami(s, s.tr("Per avere anche i calendari apri {0} e {1} e premi «Abilita» in tutte e due: senza, funziona solo la posta."), api("calendar-json", "Google Calendar API", null), api("caldav", "CalDAV API", null)))
        passo(legami(s, s.tr("Per mandare i file troppo grandi con un link apri {0} e premi «Abilita»."), api("drive", "Google Drive API", null)))
    }

    companion object {
        fun idMicrosoft(t: String) = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}", RegexOption.IGNORE_CASE).matches(t.trim())
        /** The JSON file of a "Web application" client, exactly as Google gives it: id and secret, or null and what is wrong. */
        fun leggiGoogle(testo: String, ritorno: String): Pair<String?, String> {
            val w = try { JSONObject(testo).optJSONObject("web") } catch (e: JSONException) { null }
            val id = w?.str("client_id"); val segreto = w?.str("client_secret")
            if (id.isNullOrEmpty() || segreto.isNullOrEmpty()) return null to "Non è il file giusto: serve il JSON di un client «Applicazione web», con il segreto."
            if (ritorno !in w.optJSONArray("redirect_uris").stringhe()) return null to "In questo client manca l'URI di reindirizzamento {0}: aggiungilo su Google e scarica di nuovo il file."
            return id to segreto
        }
        /** Google's client IDs start with the project number: the links open the right project, not the last one used. */
        fun progetto(client: String?) = Regex("^(\\d+)-").find(client ?: "")?.groupValues?.get(1)
        private fun api(quale: String, nome: String, progetto: String?) = nome to "https://console.cloud.google.com/apis/library/$quale.googleapis.com" + if (progetto == null) "" else "?project=$progetto"
        private fun passo(s: Schermata, n: Int, t: CharSequence) = s.v.fila(s.v.testo("$n.", 14, true, s.v.col.tenue).apply { minWidth = s.v.dp(24) }, s.v.testo(t, 14, colore = s.v.col.testo2).apply { if (t is Spanned) movementMethod = LinkMovementMethod.getInstance(); setLinkTextColor(s.v.col.accento); layoutParams = posto(0, peso = 1f) }).apply { gravity = Gravity.TOP; layoutParams = posto(sopra = s.v.dp(10)) }
        /** Puts links in place of {0}, {1}… */
        private fun legami(s: Schermata, t: String, vararg l: Pair<String, String>): CharSequence {
            val b = SpannableStringBuilder(t)
            l.forEachIndexed { i, (nome, u) -> val p = b.indexOf("{$i}"); if (p >= 0) { b.replace(p, p + 3, nome); b.setSpan(object : ClickableSpan() { override fun onClick(x: View) { s.apriNelBrowser(u) } }, p, p + nome.length, 0) } }
            return b
        }
        /** Google sign-in alone is enough for mail, not for calendars: what to do stays in sight until one is connected. */
        fun avvisoCalendari(s: Schermata, client: String?): View {
            val v = s.v; val p = progetto(client)
            val c = v.colonna(0, v.testo(s.tr("Manca il calendario di Google."), 15, true), v.spiega(s.tr("L’accesso per la posta è a posto, ma per vedere e modificare gli appuntamenti servono altri tre passi:")),
                passo(s, 1, legami(s, s.tr("Apri {0} e premi «Abilita»."), api("calendar-json", "Google Calendar API", p))), passo(s, 2, legami(s, s.tr("Apri {0} e premi «Abilita»."), api("caldav", "CalDAV API", p))),
                passo(s, 3, s.tr("Aspetta un paio di minuti, poi collega Google da Calendario, «Gestisci i calendari»: scegli il tuo account e lascia tutte le spunte.")),
                v.testo(s.tr("Non funziona?"), 13.5, true, v.col.testo2).apply { layoutParams = posto(sopra = v.dp(12)) },
                v.spiega(s.tr("Vedi «Gestisci» invece di «Abilita»: quell’API è già attiva, passa al passo dopo.")),
                v.spiega(if (p != null) s.tr("Google dice che non hai accesso al progetto: in alto a destra scegli l’account con cui hai preparato l’accesso.") else s.tr("In alto controlla che sia scelto lo stesso progetto in cui hai preparato l’accesso.")),
                v.spiega(s.tr("Posta dice che un’API è spenta: controlla i primi due passi, aspetta qualche minuto e riprova.")))
            return c.apply { background = v.tondo(v.col.velata(v.col.notifica, .12f), 18); v.dp(14).let { setPadding(it, it, it, it) }; layoutParams = posto(sopra = v.dp(12)) }
        }
        /** Google Drive for big files: it stays in sight until its API is on and Drive is connected, then it goes away. */
        fun avvisoDrive(s: Schermata, client: String?, spenta: Boolean, fai: () -> Unit): View {
            val v = s.v
            return v.colonna(0, v.testo(s.tr(if (spenta) "L’API di Google Drive è spenta." else "Manca Google Drive."), 15, true), v.spiega(s.tr("Serve per mandare con un link i file troppo grandi per una mail:")),
                passo(s, 1, legami(s, s.tr("Apri {0} e premi «Abilita»."), api("drive", "Google Drive API", progetto(client)))),
                passo(s, 2, s.tr(if (spenta) "Aspetta un paio di minuti, poi premi «Ricontrolla»." else "Aspetta un paio di minuti, poi premi qui sotto, scegli il tuo account e lascia tutte le spunte.")),
                v.bottone(if (spenta) s.tr("Ricontrolla") else s.tr("Collega {0}", "Google Drive"), false, alto = 42, fai = fai).apply { layoutParams = posto(GIUSTO, sopra = v.dp(12)) })
                .apply { background = v.tondo(v.col.velata(v.col.notifica, .12f), 18); v.dp(14).let { setPadding(it, it, it, it) }; layoutParams = posto(sopra = v.dp(12)) }
        }
        /** Google warns that the app isn't verified: said before going there. */
        fun avvisoGoogle(s: Schermata): View = s.v.colonna(0, s.v.testo(s.tr("Google dirà che l’app non è verificata o non è sicura: è normale."), 14, true), s.v.spiega(s.tr("L’app l’ha creata chi gestisce questo server e Google non l’ha controllata. Se ti fidi di chi lo gestisce, vai avanti così:")),
            passo(s, 1, s.tr("Premi «Avanzate», in piccolo sotto l’avviso.")), passo(s, 2, s.tr("Premi «Apri Posta (non sicura)». Al posto di Posta può esserci un altro nome, quello dato all’app.")), passo(s, 3, s.tr("Lascia tutte le spunte e premi «Continua».")))
            .apply { layoutParams = posto(sopra = s.v.dp(12)) }
    }
}
