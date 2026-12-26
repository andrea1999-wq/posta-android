package it.posta.app

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.Typeface
import android.net.*
import android.os.*
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.Log
import java.io.IOException
import javax.net.ssl.HttpsURLConnection
import org.json.*

/** Resta collegata al server e mostra gli avvisi di posta nuova, senza passare dai servizi di Google. */
class Avvisi : Service() {
    @Volatile private var vivo = false
    @Volatile private var corrente: HttpsURLConnection? = null
    @Volatile private var ultimoSegno = 0L
    private val attesa = Object()
    private var sveglio = false
    private lateinit var rete: ConnectivityManager.NetworkCallback
    private lateinit var blocco: PowerManager.WakeLock
    /** In italiano: si traduce quando si mostra, così segue la lingua se cambia. */
    private var detto = "Mi collego…"

    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        canali(this)
        blocco = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Posta:avvisi")
        blocco.setReferenceCounted(false)
        rete = object : ConnectivityManager.NetworkCallback() {
            private var prima: Network? = null
            // Wi-Fi, dati o VPN: il collegamento di prima non vale più.
            override fun onAvailable(n: Network) { if (n != prima) { prima = n; ricollega() } }
        }
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(rete)
    }
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (Build.VERSION.SDK_INT >= 34) startForeground(N_STATO, stato(detto), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(N_STATO, stato(detto))
        if (i?.action == "it.posta.app.AZIONE" && !Dati.blocco(this) && i.getStringExtra("base") == Dati.base(this)) {
            val tipo = i.getStringExtra("tipo")
            if (tipo in listOf("seen", "archive", "delete")) Schermata.FILI.execute {
                runCatching {
                    val rif = JSONObject(i.getStringExtra("rif") ?: return@execute)
                    val azione = JSONObject().put("type", tipo)
                    if (tipo == "seen") azione.put("value", true)
                    Api.ogg(this, "POST", "/api/messages/actions", JSONObject().put("messages", org.json.JSONArray().put(rif)).put("action", azione), 60_000)
                    getSystemService(NotificationManager::class.java).cancel(i.getStringExtra("tag"), N_POSTA)
                    Schermata.novita()
                }
            }
        }
        if (!vivo) { vivo = true; Thread(::gira, "avvisi").start() }
        else if (corrente == null || SystemClock.elapsedRealtime() - ultimoSegno > SILENZIO) ricollega()
        // Se il telefono dorme profondamente il filo può restare fermo: ogni tanto si controlla.
        getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 15 * 60_000, controllo())
        Aggiorna.cerca(this)
        return START_STICKY
    }
    private fun controllo() = PendingIntent.getBroadcast(this, 0, Intent(this, Riavvio::class.java).setAction(CONTROLLO), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    override fun onDestroy() {
        vivo = false
        getSystemService(AlarmManager::class.java).cancel(controllo())
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(rete)
        ricollega()
        if (blocco.isHeld) blocco.release()
        super.onDestroy()
    }
    private fun ricollega() {
        // Chiudere un collegamento usa la rete: mai sul filo dell'interfaccia.
        corrente?.let { c -> Thread { c.disconnect() }.start() }
        synchronized(attesa) { sveglio = true; attesa.notifyAll() }
    }

    private fun gira() {
        var pausa = 2000L
        while (vivo) {
            synchronized(attesa) { sveglio = false }
            blocco.acquire(40_000)
            val inizio = SystemClock.elapsedRealtime()
            val accesso = try { ascolta() } catch (e: Exception) { Log.i("Posta", "collegamento interrotto: " + e.javaClass.simpleName); true }
            corrente = null
            if (!vivo) break
            pausa = if (!accesso) 10 * 60_000L else if (SystemClock.elapsedRealtime() - inizio > 60_000) 2000L else minOf(pausa * 2, 5 * 60_000L)
            dice(if (accesso) "Server non raggiungibile, riprovo da sola" else "Apri Posta ed entra per ricevere gli avvisi")
            if (blocco.isHeld) blocco.release()
            synchronized(attesa) {
                val fine = SystemClock.elapsedRealtime() + pausa
                while (vivo && !sveglio) { val r = fine - SystemClock.elapsedRealtime(); if (r <= 0) break; attesa.wait(r) }
            }
        }
    }
    /** Falso se non si è entrati. */
    private fun ascolta(): Boolean {
        val base = Dati.base(this) ?: return false
        val b = Dati.accesso(this) ?: return false
        val da = Dati.ultimo(this)
        val c = Rete.apri("$base/api/notifications?battito=$BATTITO" + if (da > 0) "&da=$da" else "", Rete.Controllo(Dati.chiave(this)))
        corrente = c
        try {
            c.readTimeout = SILENZIO
            c.setRequestProperty("Cookie", b)
            c.setRequestProperty("X-Posta", "1")
            c.setRequestProperty("Accept-Encoding", "identity")
            c.setRequestProperty("User-Agent", Api.agente(this))
            val s = c.responseCode
            if (s == 401) return false
            if (s != 200) throw IOException("HTTP $s")
            Rete.eventi(c.inputStream, object : Rete.Ascolto {
                override fun vivo() { ultimoSegno = SystemClock.elapsedRealtime() }
                override fun evento(nome: String, dati: String) {
                    if (nome == "pronto") { if (Dati.ultimo(this@Avvisi) == 0L) Dati.ultimo(this@Avvisi, dati.toLong()); dice("Collegata al tuo server"); if (blocco.isHeld) blocco.release() }
                    if (nome == "avviso") { blocco.acquire(10_000); try { arriva(JSONObject(dati)) } catch (e: JSONException) { Log.w("Posta", "avviso illeggibile") } }
                }
            })
        } finally { c.disconnect() }
        return true
    }

    private fun arriva(v: JSONObject) {
        // Si segna prima di mostrarlo: meglio perderne uno in un guasto che ripeterlo all'infinito.
        Dati.ultimo(this, v.getLong("id"))
        val d = v.getJSONObject("data")
        val n = getSystemService(NotificationManager::class.java)
        Schermata.novita()
        if (d.optString("type") == "clear") { d.optJSONArray("tags")?.let { t -> for (i in 0 until t.length()) n.cancel(t.getString(i), N_POSTA) }; return }
        val gruppo = d.optString("account").ifBlank { null }
        val singole = d.optJSONArray("items").oggetti()
        if (singole.isEmpty()) mostra(d, gruppo, n)
        else singole.forEachIndexed { i, item -> mostra(item, gruppo, n, i > 0) }
    }
    private fun mostra(d: JSONObject, gruppo: String?, n: NotificationManager, silenziosa: Boolean = false) {
        val tag = d.optString("tag", "posta"); val corpo = d.optString("body")
        // Con l'anteprima la prima riga è l'oggetto: in grassetto si distingue dal testo.
        val testo = SpannableString(corpo); val riga = corpo.indexOf('\n')
        if (d.optBoolean("preview") && riga > 0) testo.setSpan(StyleSpan(Typeface.BOLD), 0, riga, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val i = Intent(this, MainActivity::class.java).setAction("it.posta.app.APRI").setData(Uri.fromParts("posta", tag, null)).putExtra("apri", Rete.percorso(d.optString("url", "/")) ?: "/")
        val p = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun base() = Notification.Builder(this, POSTA).setSmallIcon(R.drawable.segno).setColor(Vista.BLU)
        val b = base().setGroup(gruppo).setOnlyAlertOnce(true)
        if (silenziosa) b.setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        val apri = Uri.parse(d.optString("url")).getQueryParameter("open")?.split('.')
        if (apri != null && apri.size == 3 && apri[2].toLongOrNull() != null && !Dati.blocco(this)) {
            val rif = Rif(apri[0], "INBOX", apri[2].toLong(), apri[1])
            fun azione(tipo: String, nome: String, icona: Int) {
                val intento = Intent(this, Avvisi::class.java).setAction("it.posta.app.AZIONE")
                    .setData(Uri.fromParts("posta", "$tipo:$tag", null)).putExtra("tipo", tipo)
                    .putExtra("rif", rif.json().toString()).putExtra("tag", tag).putExtra("base", Dati.base(this))
                val pending = PendingIntent.getForegroundService(this, 0, intento, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val a = Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icona), nome, pending)
                if (Build.VERSION.SDK_INT >= 31) a.setAuthenticationRequired(true)
                b.addAction(a.build())
            }
            azione("seen", Testi.di(this, "Segna letto"), R.drawable.i_tutti_letti)
            azione("archive", Testi.di(this, "Archivia"), R.drawable.i_archivia)
            azione("delete", Testi.di(this, "Elimina"), R.drawable.i_elimina)
        }
        n.notify(tag, N_POSTA, b.setContentTitle(d.optString("title", Testi.di(this, "Nuova posta"))).setContentText(testo).setStyle(Notification.BigTextStyle().bigText(testo)).setCategory(Notification.CATEGORY_EMAIL)
            .setContentIntent(p).setAutoCancel(true).setNumber(maxOf(1, d.optInt("badge"))).setPublicVersion(base().setContentTitle(Testi.di(this, "Posta nuova")).build()).build())
    }
    private fun dice(t: String) { if (t != detto && vivo) { detto = t; getSystemService(NotificationManager::class.java).notify(N_STATO, stato(t)) } }
    private fun stato(t: String): Notification {
        val p = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val s = PendingIntent.getActivity(this, 1, Intent(this, Impostazioni::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CANALE_STATO).setSmallIcon(R.drawable.segno).setColor(Vista.BLU).setContentTitle(Testi.di(this, "Avvisi attivi")).setContentText(Testi.di(this, t)).setContentIntent(p).setOngoing(true).setShowWhen(false)
            .addAction(Notification.Action.Builder(null, Testi.di(this, "Impostazioni"), s).build()).build()
    }

    internal companion object {
        const val CANALE_STATO = "collegamento"
        const val CONTROLLO = "it.posta.app.CONTROLLO"
        private const val POSTA = "posta"
        private const val N_STATO = 1
        private const val N_POSTA = 2
        /** Ogni quanti secondi il server manda un segno di vita: più è raro, meno la radio si sveglia. */
        private const val BATTITO = 240
        private const val SILENZIO = (BATTITO + 40) * 1000

        /** Accende, spegne o ricollega secondo le impostazioni. */
        fun sveglia(c: Context) {
            val i = Intent(c, Avvisi::class.java)
            if (Dati.base(c) == null || !Dati.avvisi(c)) { c.stopService(i); return }
            // Da spento e sullo sfondo Android può rifiutare: ripartirà alla prossima apertura.
            try { c.startForegroundService(i) } catch (e: RuntimeException) { Log.w("Posta", "avvisi non avviati: $e") }
        }
        fun canali(c: Context) {
            val n = c.getSystemService(NotificationManager::class.java)
            n.createNotificationChannel(NotificationChannel(CANALE_STATO, Testi.di(c, "Collegamento al server"), NotificationManager.IMPORTANCE_MIN).apply { description = Testi.di(c, "Tiene attivi gli avvisi. Si può nascondere: gli avvisi arrivano lo stesso."); setShowBadge(false) })
            n.createNotificationChannel(NotificationChannel(POSTA, Testi.di(c, "Posta nuova"), NotificationManager.IMPORTANCE_HIGH).apply { lockscreenVisibility = Notification.VISIBILITY_PRIVATE })
        }
    }
}
