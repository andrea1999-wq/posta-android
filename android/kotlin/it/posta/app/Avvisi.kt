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
        if (!vivo) { vivo = true; Thread(::gira, "avvisi").start() }
        else if (corrente == null || SystemClock.elapsedRealtime() - ultimoSegno > SILENZIO) ricollega()
        Aggiorna.daSola(this)
        // Se il telefono dorme profondamente il filo può restare fermo: ogni tanto si controlla.
        getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 15 * 60_000, controllo())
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
                    if (nome == "pronto") { if (Dati.ultimo(this@Avvisi) == 0L) Dati.ultimo(this@Avvisi, dati.toLong()); dice("Collegata al tuo server"); if (blocco.isHeld) blocco.release(); Scorta.arrivato(); Scorta.aggiorna(this@Avvisi) }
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
        Schermata.novita(); Scorta.aggiorna(this, nuova = true)
        if (d.optString("type") == "clear") { d.optJSONArray("tags")?.let { t -> for (i in 0 until t.length()) n.cancel(t.getString(i), N_POSTA); raccogli(this, t.stringhe().toSet()) }; return }
        // Several messages together come one by one too: each gets its own line, and only the first makes a sound.
        val singole = d.optJSONArray("items").oggetti()
        if (singole.isEmpty()) mostra(n, d, d, false) else singole.reversed().forEachIndexed { i, x -> mostra(n, x, d, i > 0) }
        // The system needs a moment before it counts the ones just shown.
        SystemClock.sleep(400); raccogli(this)
    }
    /** One message: who wrote and the subject, together with the others of the same mailbox. */
    private fun mostra(n: NotificationManager, d: JSONObject, tutto: JSONObject, zitta: Boolean) {
        val tag = d.optString("tag", "posta"); val corpo = d.optString("body"); val casella = tutto.str("account")?.let { id -> Posta.caselle.find { it.id == id }?.nome ?: id.takeIf { it.contains("@") } ?: Testi.di(this, "Posta nuova") }
        // Con l'anteprima la prima riga è l'oggetto: in grassetto si distingue dal testo.
        val testo = SpannableString(corpo); val riga = corpo.indexOf('\n')
        if (d.optBoolean("preview") && riga > 0) testo.setSpan(StyleSpan(Typeface.BOLD), 0, riga, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val evento = d.optBoolean("event")
        val i = Intent(this, MainActivity::class.java).setAction("it.posta.app.APRI").setData(Uri.fromParts("posta", tag, null)).putExtra("apri", Rete.percorso(d.optString("url", "/")) ?: "/")
        val p = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun base() = Notification.Builder(this, if (evento) EVENTI else POSTA).setSmallIcon(R.drawable.segno).setColor(Vista.BLU)
        // The reminder of an event: on its own, with the way into the meeting.
        if (evento) {
            val b = base().setContentTitle(d.optString("title")).setContentText(testo).setStyle(Notification.BigTextStyle().bigText(testo)).setCategory(Notification.CATEGORY_EVENT).setContentIntent(p).setAutoCancel(true).setPublicVersion(base().setContentTitle(Testi.di(this, "Appuntamento")).build())
            d.str("join")?.takeIf { it.startsWith("https://") }?.let { u -> b.addAction(Notification.Action.Builder(null, Testi.di(this, "Partecipa"), PendingIntent.getActivity(this, 2, Intent(Intent.ACTION_VIEW, Uri.parse(u)).addCategory(Intent.CATEGORY_BROWSABLE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()) }
            n.notify(tag, N_POSTA, b.build()); return
        }
        val b = base().setContentTitle(d.optString("title", Testi.di(this, "Nuova posta"))).setContentText(testo).setStyle(Notification.BigTextStyle().bigText(testo)).setCategory(Notification.CATEGORY_EMAIL)
            .setContentIntent(p).setAutoCancel(true).setNumber(maxOf(1, tutto.optInt("badge"))).setPublicVersion(base().setContentTitle(Testi.di(this, "Posta nuova")).build())
        if (casella != null) b.setSubText(casella).setGroup(GRUPPO + tag.substringBefore(':')).setGroupAlertBehavior(if (zitta) Notification.GROUP_ALERT_SUMMARY else Notification.GROUP_ALERT_CHILDREN)
        // What can be done without opening Posta.
        if (!Dati.blocco(this)) messaggio(d.optString("url"))?.let { rif ->
            for ((tipo, nome) in listOf("seen" to "Segna letto", "archive" to "Archivia", "delete" to "Elimina")) {
                val x = Intent(this, AzioneAvviso::class.java).setAction(tipo).setData(Uri.fromParts("posta", tag, null)).putExtra("rif", rif.json().toString()).putExtra("base", Dati.base(this))
                val az = Notification.Action.Builder(null, Testi.di(this, nome), PendingIntent.getBroadcast(this, 0, x, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                // With Posta locked, not even from the lock screen without unlocking.
                if (Build.VERSION.SDK_INT >= 31) az.setAuthenticationRequired(Dati.blocco(this))
                b.addAction(az.build())
            }
        }
        n.notify(tag, N_POSTA, b.build())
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
        private const val EVENTI = "eventi"
        private const val N_STATO = 1
        const val N_POSTA = 2
        private const val N_GRUPPO = 3
        private const val GRUPPO = "casella:"
        /** Ogni quanti secondi il server manda un segno di vita: più è raro, meno la radio si sveglia. */
        private const val BATTITO = 240
        private const val SILENZIO = (BATTITO + 40) * 1000

        /** The message a notification is about, from the address it opens. */
        fun messaggio(url: String) = Regex("/\\?open=([A-Za-z0-9_-]{1,64})\\.(\\d{1,20})\\.(\\d{1,10})").matchEntire(url)?.groupValues?.let { Rif(it[1], "INBOX", it[3].toLong(), it[2]) }
        /** One heading per mailbox over its notifications, with the last senders and subjects; gone together with the last of them. `tolti`: tags just closed, that the system may still count. */
        fun raccogli(c: Context, tolti: Set<String> = emptySet()) {
            val n = c.getSystemService(NotificationManager::class.java)
            val tutte = n.activeNotifications.filter { it.notification.group?.startsWith(GRUPPO) == true }
            for ((g, l) in tutte.groupBy { it.notification.group!! }) {
                val figli = l.filter { it.id == N_POSTA && it.tag !in tolti }.sortedByDescending { it.postTime }
                if (figli.isEmpty()) { n.cancel(g, N_GRUPPO); continue }
                fun base() = Notification.Builder(c, POSTA).setSmallIcon(R.drawable.segno).setColor(Vista.BLU)
                val stile = Notification.InboxStyle()
                for (x in figli.take(6)) { val e = x.notification.extras; val chi = e.getCharSequence(Notification.EXTRA_TITLE) ?: ""
                    stile.addLine(SpannableString("$chi  " + (e.getCharSequence(Notification.EXTRA_TEXT) ?: "").lines().first()).apply { setSpan(StyleSpan(Typeface.BOLD), 0, chi.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }) }
                val casella = figli[0].notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
                val apri = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                n.notify(g, N_GRUPPO, base().setStyle(stile).setSubText(casella).setContentTitle(Testi.di(c, "Posta nuova")).setContentText(casella).setGroup(g).setGroupSummary(true).setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
                    .setCategory(Notification.CATEGORY_EMAIL).setContentIntent(apri).setAutoCancel(true).setNumber(figli.size).setPublicVersion(base().setContentTitle(Testi.di(c, "Posta nuova")).build()).build())
            }
        }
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
            n.createNotificationChannel(NotificationChannel(EVENTI, Testi.di(c, "Appuntamenti"), NotificationManager.IMPORTANCE_HIGH).apply { lockscreenVisibility = Notification.VISIBILITY_PRIVATE })
            n.createNotificationChannel(NotificationChannel(POSTA, Testi.di(c, "Posta nuova"), NotificationManager.IMPORTANCE_HIGH).apply { lockscreenVisibility = Notification.VISIBILITY_PRIVATE })
        }
    }
}
