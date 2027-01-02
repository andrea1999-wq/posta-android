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

/** Stays connected to the server and shows new mail notifications, without going through Google's services. */
class Notices : Service() {
    @Volatile private var alive = false
    @Volatile private var openConnection: HttpsURLConnection? = null
    @Volatile private var latestTick = 0L
    private val waiting = Object()
    private var awake = false
    /** Until when nobody looks for mail, because one chose to look only now and then. */
    @Volatile private var restsUntil = 0L

    private fun resting() = SystemClock.elapsedRealtime() < restsUntil - 3000 && !Screen.front

    /** One look and then closed: only with the app out of sight. */
    private fun every() = if (Screen.front) 0 else Store.noticesEvery(this)

    private lateinit var network: ConnectivityManager.NetworkCallback
    private lateinit var lock: PowerManager.WakeLock
    /** In Italian: it is translated when shown, so it follows the language if that changes. */
    private var said = "Mi collego…"

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        channels(this)
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Posta:avvisi")
        lock.setReferenceCounted(false)
        network =
            object : ConnectivityManager.NetworkCallback() {
                private var before: Network? = null

                // Wi-Fi, mobile data or VPN: the previous connection is no longer valid.
                override fun onAvailable(n: Network) {
                    if (n != before) {
                        before = n
                        Tunnel.moved()
                        if (!resting()) relink()
                    }
                }
            }
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network)
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(N_STATE, status(said), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(N_STATE, status(said))
        if (!alive) {
            alive = true
            Thread(::listenForever, "avvisi").start()
        } else {
            // On a resting phone a dead connection looks alive, above all through a VPN: at each check little silence
            // is enough to redo it.
            val checker = i?.action == CHECKER
            if (checker) {
                lock.acquire(10_000)
                Collect.tick(this)
            }
            val dead = openConnection == null || silent(SystemClock.elapsedRealtime() - latestTick, checker)
            // Left on while the app was in sight: now one looks only now and then.
            if (if (checker && every() > 0) !resting() else dead) relink()
        }
        Update.byItself(this)
        lookAgain()
        return START_STICKY
    }

    private fun lookAgain() {
        // If the phone sleeps deeply the thread can stall: every now and then it is checked.
        val alarms = getSystemService(AlarmManager::class.java)
        val moment = if (resting()) restsUntil else SystemClock.elapsedRealtime() + EVERY
        // Exact ones only for whom Android allows them: with battery saving lifted, it does.
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms())
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, moment, checker())
        else alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, moment, checker())
    }

    private fun checker() =
        PendingIntent.getBroadcast(
            this,
            0,
            Intent(this, Restart::class.java).setAction(CHECKER),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    override fun onDestroy() {
        alive = false
        getSystemService(AlarmManager::class.java).cancel(checker())
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        relink()
        if (lock.isHeld) lock.release()
        // With the app in sight it starts again by itself.
        if (!Screen.front) Thread { Tunnel.letGo() }.start()
        super.onDestroy()
    }

    private fun relink() {
        // Closing a connection uses the network: never on the interface thread.
        openConnection?.let { c -> Thread { c.disconnect() }.start() }
        synchronized(waiting) {
            awake = true
            waiting.notifyAll()
        }
    }

    private fun listenForever() {
        var pauseTime = 2000L
        while (alive) {
            synchronized(waiting) { awake = false }
            restsUntil = 0
            looked = false
            lock.acquire(40_000)
            val startedAt = SystemClock.elapsedRealtime()
            val signIn =
                try {
                    listen()
                } catch (e: Exception) {
                    Log.i("Posta", "collegamento interrotto: " + e.javaClass.simpleName)
                    true
                }
            openConnection = null
            if (!alive) break
            val minutes = every()
            if (looked && minutes > 0) {
                restsUntil = SystemClock.elapsedRealtime() + minutes * 60_000L
                Tunnel.letGo()
                lookAgain()
                says("Guardo la posta ogni tanto, come hai scelto")
                if (lock.isHeld) lock.release()
                rest(restsUntil)
                pauseTime = 2000
                continue
            }
            pauseTime =
                if (!signIn) 10 * 60_000L
                else if (SystemClock.elapsedRealtime() - startedAt > 60_000) 2000L
                else minOf(pauseTime * 2, 5 * 60_000L)
            says(
                if (signIn) "Server non raggiungibile, riprovo da sola"
                else "Apri Posta ed entra per ricevere gli avvisi"
            )
            if (lock.isHeld) lock.release()
            rest(SystemClock.elapsedRealtime() + pauseTime)
        }
    }

    private fun rest(ending: Long) =
        synchronized(waiting) {
            while (alive && !awake) {
                val r = ending - SystemClock.elapsedRealtime()
                if (r <= 0) break
                waiting.wait(r)
            }
        }

    /** The server answered and there was nothing more to say: with a look now and then, it's over. */
    private var looked = false

    /** False if not signed in. */
    private fun listen(): Boolean {
        val base = Store.base(this) ?: return false
        val b = Store.signIn(this) ?: return false
        val from = Store.latest(this)
        val c =
            Net.openUp(
                "$base/api/notifications?battito=$HEARTBEAT" +
                    (if (from > 0) "&da=$from" else "") +
                    if (Store.appointments(this)) "&appuntamenti=1" else "",
                Net.Checker(Store.keyName(this)),
                Store.way(this),
            )
        openConnection = c
        try {
            // What came in the meantime is said at once: a few seconds without anything else, and the look is over.
            val brief = every() > 0
            c.readTimeout = if (brief) LOOK else SILENCE
            c.setRequestProperty("Cookie", b)
            c.setRequestProperty("X-Posta", "1")
            c.setRequestProperty("Accept-Encoding", "identity")
            c.setRequestProperty("User-Agent", Api.agent(this))
            val s = c.responseCode
            if (s == 401) return false
            if (s != 200) throw IOException("HTTP $s")
            Net.events(
                c.inputStream,
                object : Net.Listening {
                    override fun alive() {
                        latestTick = SystemClock.elapsedRealtime()
                        tick = System.currentTimeMillis()
                    }

                    override fun event(label: String, store: String) {
                        if (label == "pronto") {
                            if (Store.latest(this@Notices) == 0L) Store.latest(this@Notices, store.toLong())
                            looked = brief
                            says("Collegata al tuo server")
                            if (!brief && lock.isHeld) lock.release()
                        }
                        if (label == "avviso") {
                            lock.acquire(10_000)
                            try {
                                arrives(JSONObject(store))
                            } catch (e: JSONException) {
                                Log.w("Posta", "avviso illeggibile")
                            }
                        }
                    }
                },
            )
        } finally {
            c.disconnect()
        }
        return true
    }

    private fun arrives(v: JSONObject) {
        // It is marked before being shown: better to lose one in a crash than to repeat it forever.
        Store.latest(this, v.getLong("id"))
        val d = v.getJSONObject("data")
        val n = getSystemService(NotificationManager::class.java)
        if (d.optBoolean("event")) {
            if (Store.appointments(this)) Appointment.reveal(this, d)
            return
        }
        Screen.news()
        if (d.optString("type") == "clear") {
            d.optJSONArray("tags")?.let { t ->
                for (i in 0 until t.length()) n.cancel(t.getString(i), N_MAIL)
                collect(this, t.strings().toSet())
            }
            return
        }
        // Connected only for the appointments.
        if (!Store.notices(this)) return
        // Several messages together come one by one too: each gets its own line, and only the first makes a sound.
        val singles = d.optJSONArray("items").subjects()
        if (singles.isEmpty()) reveal(n, d, d, false)
        else singles.reversed().forEachIndexed { i, x -> reveal(n, x, d, i > 0) }
        // The system needs a moment before it counts the ones just shown.
        SystemClock.sleep(400)
        collect(this)
    }

    /** One message: who wrote and the subject, together with the others of the same mailbox. */
    private fun reveal(n: NotificationManager, d: JSONObject, everything: JSONObject, quiet: Boolean) {
        val channel = Sounds.channel(this, everything.str("sound"))
        val tag = d.optString("tag", "posta")
        val body = d.optString("body")
        val mailbox = everything.str("account")
        // With the preview the first line is the subject: in bold it stands out from the text.
        val caption = SpannableString(body)
        val mailRow = body.indexOf('\n')
        if (d.optBoolean("preview") && mailRow > 0)
            caption.setSpan(StyleSpan(Typeface.BOLD), 0, mailRow, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val i =
            Intent(this, MainActivity::class.java)
                .setAction("it.posta.app.APRI")
                .setData(Uri.fromParts("posta", tag, null))
                .putExtra("apri", Net.route(d.optString("url", "/")) ?: "/")
        val p = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun base() = Notification.Builder(this, channel).setSmallIcon(R.drawable.tick).setColor(Ui.BLUE)
        val b =
            base()
                .setContentTitle(d.optString("title", Texts.of(this, "Nuova posta")))
                .setContentText(caption)
                .setStyle(Notification.BigTextStyle().bigText(caption))
                .setCategory(Notification.CATEGORY_EMAIL)
                .setContentIntent(p)
                .setAutoCancel(true)
                .setNumber(maxOf(1, everything.optInt("badge")))
                .setPublicVersion(base().setContentTitle(Texts.of(this, "Posta nuova")).build())
        if (mailbox != null)
            b.setSubText(mailbox)
                .setGroup(GROUP + tag.substringBefore(':'))
                .setGroupAlertBehavior(
                    if (quiet) Notification.GROUP_ALERT_SUMMARY else Notification.GROUP_ALERT_CHILDREN
                )
        // What can be done without opening Posta.
        mailMessage(d.optString("url"))?.let { mailRef ->
            val signInCode = d.str("code")
            for ((kind, label) in actions(signInCode)) {
                val x =
                    Intent(this, NoticeAction::class.java)
                        .setAction(kind)
                        .setData(Uri.fromParts("posta", tag, null))
                        .putExtra("rif", mailRef.json().toString())
                        .putExtra("codice", signInCode)
                val az =
                    Notification.Action.Builder(
                        null,
                        Texts.of(this, label) + if (kind == COPY) " $signInCode" else "",
                        PendingIntent.getBroadcast(
                            this,
                            0,
                            x,
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                        ),
                    )
                // With Posta locked, not even from the lock screen without unlocking.
                if (Build.VERSION.SDK_INT >= 31) az.setAuthenticationRequired(Store.lock(this))
                b.addAction(az.build())
            }
        }
        n.notify(tag, N_MAIL, b.build())
    }

    private fun says(t: String) {
        if (t != said && alive) {
            said = t
            getSystemService(NotificationManager::class.java).notify(N_STATE, status(t))
        }
    }

    private fun status(t: String): Notification {
        val p = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val s =
            PendingIntent.getActivity(this, 1, Intent(this, SettingsScreen::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL_STATE)
            .setSmallIcon(R.drawable.tick)
            .setColor(Ui.BLUE)
            .setContentTitle(Texts.of(this, "Avvisi attivi"))
            .setContentText(Texts.of(this, t))
            .setContentIntent(p)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(Notification.Action.Builder(null, Texts.of(this, "Impostazioni"), s).build())
            .build()
    }

    internal companion object {
        const val CHANNEL_STATE = "collegamento"
        const val CHECKER = "it.posta.app.CONTROLLO"
        const val MAIL = "posta"
        private const val N_STATE = 1
        const val N_MAIL = 2
        private const val N_GROUP = 3
        private const val GROUP = "casella:"
        /** Every how many seconds the server sends a sign of life: the rarer it is, the less the radio wakes up. */
        private const val HEARTBEAT = 240
        private const val SILENCE = (HEARTBEAT + 40) * 1000
        private const val EVERY = 5 * 60_000L
        private const val LOOK = 20_000
        /** When the server was last heard, for the settings. 0: not since the app started. */
        @Volatile
        var tick = 0L
            private set

        /** Silent for too long: the connection is to be made again. */
        fun silent(silence: Long, checker: Boolean) = silence > if (checker) 150_000 else SILENCE

        /** Android doesn't put the connection to sleep. */
        fun freeUp(c: Context) =
            c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

        fun askBattery(c: Context) =
            c.startActivity(
                Intent(
                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + c.packageName),
                )
            )

        private fun mail(c: Context) = c.getSystemService(NotificationManager::class.java)

        /** New mail gets through "Do not disturb", whoever decided it. */
        fun passes(c: Context) = mail(c).getNotificationChannel(MAIL)?.canBypassDnd() == true

        /** What one asked for here, or gave by hand in Android's settings. */
        fun through(c: Context) = Store.of(c).getBoolean("disturba", false) || passes(c)

        fun grant(c: Context) = mail(c).isNotificationPolicyAccessGranted

        /**
         * What is still missing for alerts to get through: Android's permission or, once the user has touched the
         * channel, their own hand.
         */
        fun missingStep(wants: Boolean, grant: Boolean, passes: Boolean) =
            if (!wants || passes) null else if (!grant) "permesso" else "canale"

        /** Straight to Posta's own page, or to the list of apps where there is none. */
        fun askGrant(c: Context) {
            if (Build.VERSION.SDK_INT >= 30)
                try {
                    c.startActivity(
                        Intent(
                            "android.settings.NOTIFICATION_POLICY_ACCESS_DETAIL_SETTINGS",
                            Uri.parse("package:" + c.packageName),
                        )
                    )
                    return
                } catch (e: RuntimeException) {
                    Log.i("Posta", "niente pagina del permesso: " + e.javaClass.simpleName)
                }
            c.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }

        /** The message a notification is about, from the address it opens. */
        fun mailMessage(url: String) =
            Regex("/\\?open=([A-Za-z0-9_-]{1,64})\\.(\\d{1,20})\\.(\\d{1,10})").matchEntire(url)?.groupValues?.let {
                MailRef(it[1], "INBOX", it[3].toLong(), it[2])
            }

        const val COPY = "copy"

        /** The buttons of a notification: Android shows three, and a one-time code to copy comes first. */
        fun actions(signInCode: String?) =
            if (signInCode != null) listOf(COPY to "Copia", "seen" to "Segna letto", "delete" to "Elimina")
            else listOf("seen" to "Segna letto", "archive" to "Archivia", "delete" to "Elimina")

        /**
         * One heading per mailbox over its notifications, with the last senders and subjects; gone together with the
         * last of them. `removed`: tags just closed, that the system may still count.
         */
        fun collect(c: Context, removed: Set<String> = emptySet()) {
            val n = c.getSystemService(NotificationManager::class.java)
            val all = n.activeNotifications.filter { it.notification.group?.startsWith(GROUP) == true }
            for ((g, l) in all.groupBy { it.notification.group!! }) {
                val children = l.filter { it.id == N_MAIL && it.tag !in removed }.sortedByDescending { it.postTime }
                if (children.isEmpty()) {
                    n.cancel(g, N_GROUP)
                    continue
                }
                fun base() = Notification.Builder(c, MAIL).setSmallIcon(R.drawable.tick).setColor(Ui.BLUE)
                val styling = Notification.InboxStyle()
                for (x in children.take(6)) {
                    val e = x.notification.extras
                    val who = e.getCharSequence(Notification.EXTRA_TITLE) ?: ""
                    styling.addLine(
                        SpannableString("$who  " + (e.getCharSequence(Notification.EXTRA_TEXT) ?: "").lines().first())
                            .apply {
                                setSpan(StyleSpan(Typeface.BOLD), 0, who.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                    )
                }
                val mailbox = children[0].notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
                val openUp =
                    PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                n.notify(
                    g,
                    N_GROUP,
                    base()
                        .setStyle(styling)
                        .setSubText(mailbox)
                        .setContentTitle(Texts.of(c, "Posta nuova"))
                        .setContentText(mailbox)
                        .setGroup(g)
                        .setGroupSummary(true)
                        .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
                        .setCategory(Notification.CATEGORY_EMAIL)
                        .setContentIntent(openUp)
                        .setAutoCancel(true)
                        .setNumber(children.size)
                        .setPublicVersion(base().setContentTitle(Texts.of(c, "Posta nuova")).build())
                        .build(),
                )
            }
        }

        /** Turns on, off or reconnects according to the settings. */
        fun wake(c: Context, checker: Boolean = false) {
            val i = Intent(c, Notices::class.java).setAction(if (checker) CHECKER else null)
            if (Store.base(c) == null || !Store.notices(c) && !Store.appointments(c)) {
                c.stopService(i)
                return
            }
            // When off and in the background Android may refuse: it will start again the next time the app opens.
            try {
                c.startForegroundService(i)
            } catch (e: RuntimeException) {
                Log.w("Posta", "avvisi non avviati: $e")
            }
        }

        fun channels(c: Context) {
            Appointment.channel(c)
            val n = c.getSystemService(NotificationManager::class.java)
            n.createNotificationChannel(
                NotificationChannel(
                        CHANNEL_STATE,
                        Texts.of(c, "Collegamento al server"),
                        NotificationManager.IMPORTANCE_MIN,
                    )
                    .apply {
                        description =
                            Texts.of(c, "Tiene attivi gli avvisi. Si può nascondere: gli avvisi arrivano lo stesso.")
                        setShowBadge(false)
                    }
            )
            n.createNotificationChannel(
                NotificationChannel(MAIL, Texts.of(c, "Posta nuova"), NotificationManager.IMPORTANCE_HIGH).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    setBypassDnd(Store.of(c).getBoolean("disturba", false))
                }
            )
            Sounds.again(c, n)
        }
    }
}
