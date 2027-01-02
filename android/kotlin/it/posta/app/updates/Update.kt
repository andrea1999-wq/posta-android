package it.posta.app

import android.app.*
import android.content.*
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.os.*
import android.util.Log
import java.io.*
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import org.json.*

/**
 * Updates from GitHub's releases: if it can't be reached nothing happens. Another repo can be chosen by holding "Check
 * for updates", with a token if it is private: the signature asked for stays the same. Only what is signed with our key
 * counts; then Android checks the app's signature too. From Android 12, on a network that isn't paid for, new versions
 * install by themselves while the app isn't used (it can be turned off). Where that can't be done, opening the app
 * looks for a new version and asks.
 */
class Update : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != OUTCOME) return
        val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (s == PackageInstaller.STATUS_SUCCESS) return
        if (s != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Log.w("Posta", "aggiornamento non riuscito: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            return
        }
        @Suppress("DEPRECATION") val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
        val v = i.getStringExtra("versione")
        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Screen.front && !i.getBooleanExtra("sola", false))
            try {
                c.startActivity(confirm)
                return
            } catch (e: RuntimeException) {
                Log.i("Posta", "conferma: $e")
            }
        val n = c.getSystemService(NotificationManager::class.java)
        n.createNotificationChannel(
            NotificationChannel(CHANNEL, Texts.of(c, "Aggiornamenti"), NotificationManager.IMPORTANCE_DEFAULT)
        )
        n.notify(
            N,
            Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.tick)
                .setColor(Ui.BLUE)
                .setContentTitle(Texts.of(c, "Aggiornamento di Posta"))
                .setContentText(Texts.of(c, "La versione {0} è pronta: tocca per installarla.", v))
                .setContentIntent(
                    PendingIntent.getActivity(
                        c,
                        N,
                        confirm,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                )
                .setAutoCancel(true)
                .build(),
        )
    }

    internal companion object {
        private const val OUTCOME = "it.posta.app.INSTALLATO"
        private const val CHANNEL = "aggiornamenti"
        private const val N = 3
        private const val AFTER = 3600_000L
        private const val RETRY = 14 * 60_000L
        private val spin = AtomicBoolean()
        @Volatile private var nextCheck = 0L
        @Volatile private var nextAlone = 0L

        /** Android lets an app update itself in silence only from version 12. */
        val canAlone
            get() = Build.VERSION.SDK_INT >= 31

        private fun alone(c: Context) =
            canAlone &&
                Store.updatesAlone(c) &&
                !c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

        /** One try a day for each version: if Android wants a yes, or it fails, it doesn't insist. */
        private fun toTry(c: Context, v: String) =
            Store.of(c).let {
                UpdatePackage.toPropose(
                    v,
                    it.getString("solaVersione", null),
                    it.getLong("solaIl", 0),
                    System.currentTimeMillis(),
                )
            }

        /**
         * Looks and installs without asking, only while nobody is using the app. Called now and then by the service and
         * after leaving the app.
         */
        fun byItself(c: Context) {
            if (
                Channel.SIGNATURE.isEmpty() ||
                    SystemClock.elapsedRealtime() < nextAlone ||
                    Screen.busy() ||
                    !alone(c) ||
                    !spin.compareAndSet(false, true)
            )
                return
            val a = c.applicationContext
            nextAlone = SystemClock.elapsedRealtime() + RETRY
            Thread(
                    {
                        try {
                            val openUp = latestRelease(a)
                            val p = lookFor(a, openUp)
                            if (p != null && toTry(a, p.version!!)) {
                                val f = fetch(a, p, openUp)
                                // Someone may have opened the app meanwhile: the package stays ready for the next time.
                                if (Screen.busy() || Actions.inRunning > 0) return@Thread
                                Store.of(a)
                                    .edit()
                                    .putString("solaVersione", p.version)
                                    .putLong("solaIl", System.currentTimeMillis())
                                    .commit()
                                install(a, f, p.version, true)
                            }
                            nextAlone = SystemClock.elapsedRealtime() + 3 * AFTER
                        } catch (e: Exception) {
                            Log.i("Posta", "aggiornamenti: $e")
                        } finally {
                            spin.set(false)
                        }
                    },
                    "aggiornamenti",
                )
                .start()
        }

        /**
         * When the app comes to the front: at most once an hour, and in silence if there is nothing new or no network.
         * `onNewVersion` gets the version, on another thread.
         */
        fun watch(c: Context, onNewVersion: (String) -> Unit) {
            if (
                Channel.SIGNATURE.isEmpty() ||
                    SystemClock.elapsedRealtime() < nextCheck ||
                    !spin.compareAndSet(false, true)
            )
                return
            val a = c.applicationContext
            nextCheck = SystemClock.elapsedRealtime() + RETRY
            Thread(
                    {
                        val p =
                            try {
                                lookFor(a, latestRelease(a)).also { nextCheck = SystemClock.elapsedRealtime() + AFTER }
                            } catch (e: Exception) {
                                Log.i("Posta", "aggiornamenti: $e")
                                null
                            } finally {
                                spin.set(false)
                            }
                        val v = p?.version
                        val d = Store.of(a)
                        // It is about to install by itself: no need to ask.
                        if (v != null && alone(a) && Store.notices(a) && toTry(a, v)) return@Thread
                        if (
                            v != null &&
                                UpdatePackage.toPropose(
                                    v,
                                    d.getString("rimandata", null),
                                    d.getLong("rimandataIl", 0),
                                    System.currentTimeMillis(),
                                )
                        )
                            onNewVersion(v)
                    },
                    "aggiornamenti",
                )
                .start()
        }

        /** It could not be shown now: the next time the app comes to the front it looks again. */
        fun recurrence() {
            nextCheck = 0
        }

        /** "Not now": the same version is proposed again after a day. */
        fun postpone(c: Context, version: String) =
            Store.of(c)
                .edit()
                .putString("rimandata", version)
                .putLong("rimandataIl", System.currentTimeMillis())
                .apply()

        /** "Check for updates" installs what it finds only if updating by itself is on; otherwise it says so and waits. */
        fun installsFound(c: Context) = canAlone && Store.updatesAlone(c)

        /**
         * The user asked: looks, downloads and installs. With `found` it only looks, and a new version goes there.
         * `outcome` gets what to tell them.
         */
        fun search(c: Context, found: ((String) -> Unit)? = null, outcome: (String) -> Unit) {
            // Without a key to check them with, updates are never installed, wherever they come from.
            if (Channel.SIGNATURE.isEmpty()) {
                outcome(Texts.of(c, "Questa versione non si aggiorna da sola."))
                return
            }
            if (!spin.compareAndSet(false, true)) {
                outcome(Texts.of(c, "Sto già cercando."))
                return
            }
            val a = c.applicationContext
            Thread(
                    {
                        val t =
                            try {
                                tryOut(a, found)
                            } catch (e: Missing) {
                                Log.i("Posta", "aggiornamenti: $e")
                                Texts.of(
                                    a,
                                    if (e.status == 401) "GitHub non accetta il token: è scaduto o sbagliato."
                                    else
                                        "Non trovo aggiornamenti in {0}. Se la repo è privata serve un token: tieni premuto “Cerca aggiornamenti”.",
                                    place(a),
                                )
                            } catch (e: Exception) {
                                Log.i("Posta", "aggiornamenti: $e")
                                Texts.of(a, "Non riesco a cercare aggiornamenti: controlla il collegamento a Internet.")
                            } finally {
                                spin.set(false)
                            }
                        outcome(t)
                    },
                    "aggiornamenti",
                )
                .start()
        }

        private class Missing(val status: Int) : IOException("HTTP $status")

        /** "user/repo" the updates come from. */
        fun place(c: Context) = Store.fromWhere(c) ?: UpdatePackage.repo(Channel.BASE) ?: ""

        private fun ask(address: String, ticket: String? = null, kind: String? = null): HttpsURLConnection {
            var u = URL(address)
            // Normal certificates. GitHub redirects to another address: redirects are followed by hand, only encrypted,
            // and the token doesn't follow them.
            repeat(6) {
                if (u.protocol != "https") throw IOException("rinvio non cifrato")
                val h = u.openConnection() as HttpsURLConnection
                h.connectTimeout = 15_000
                h.readTimeout = 20_000
                h.useCaches = false
                h.instanceFollowRedirects = false
                h.setRequestProperty("Accept-Encoding", "identity")
                if (kind != null) h.setRequestProperty("Accept", kind)
                if (ticket != null && UpdatePackage.withToken(u))
                    h.setRequestProperty("Authorization", "Bearer $ticket")
                val s = h.responseCode
                if (s == 200) return h
                val then = h.getHeaderField("Location")
                h.disconnect()
                if (s !in 301..308 || then == null)
                    throw if (s in listOf(401, 403, 404)) Missing(s) else IOException("HTTP $s")
                u = URL(u, then)
            }
            throw IOException("troppi rinvii")
        }

        /** Opens a file of the latest release by name. A private repo answers only through the API. */
        private fun latestRelease(
            c: Context,
            repo: String = place(c),
            g: String? = Store.tokenGitHub(c),
        ): (String, String?) -> HttpsURLConnection {
            if (g == null)
                return { label, version ->
                    ask(
                        "https://github.com/$repo/releases/" +
                            (if (version == null) "latest/download/" else "download/v$version/") +
                            label
                    )
                }
            val h = ask("https://api.github.com/repos/$repo/releases/latest", g, "application/vnd.github+json")
            val o = ByteArrayOutputStream()
            try {
                h.inputStream.use { copyOut(it, o, 2L shl 20) }
            } finally {
                h.disconnect()
            }
            val l = JSONObject(o.toString("UTF-8")).getJSONArray("assets")
            return { label, _ ->
                ask(
                    (0 until l.length())
                        .map { l.getJSONObject(it) }
                        .find { it.optString("name") == label }
                        ?.getString("url") ?: throw Missing(404),
                    g,
                    "application/octet-stream",
                )
            }
        }

        /** Copies at most `max` bytes: beyond that it is an error. */
        private fun copyOut(i: InputStream, o: OutputStream, max: Long) {
            val b = ByteArray(65536)
            var total = 0L
            while (true) {
                val n = i.read(b)
                if (n <= 0) return
                total += n
                if (total > max) throw IOException("più grande del previsto")
                o.write(b, 0, n)
            }
        }

        /** Tries a repo and a token before they are saved: reads and checks the notice, installs nothing. */
        fun sample(c: Context, repo: String?, ticket: String?, outcome: (String) -> Unit) {
            if (Channel.SIGNATURE.isEmpty()) {
                outcome(Texts.of(c, "Questa versione non si aggiorna da sola."))
                return
            }
            val a = c.applicationContext
            Thread(
                    {
                        outcome(
                            try {
                                Texts.of(
                                    a,
                                    "Funziona: l'ultima versione è la {0}.",
                                    announcement(
                                            latestRelease(a, repo ?: UpdatePackage.repo(Channel.BASE) ?: "", ticket)
                                        )
                                        .version,
                                )
                            } catch (e: Missing) {
                                Texts.of(
                                    a,
                                    if (e.status == 401) "GitHub non accetta il token: è scaduto o sbagliato."
                                    else if (ticket == null)
                                        "Non trovo aggiornamenti qui. Se la repo è privata serve il token."
                                    else
                                        "Non trovo aggiornamenti qui: controlla la repo e che il token possa leggerla.",
                                )
                            } catch (e: SecurityException) {
                                Texts.of(
                                    a,
                                    "Gli aggiornamenti di questa repo non sono firmati con la chiave di questa app.",
                                )
                            } catch (e: Exception) {
                                Log.i("Posta", "aggiornamenti: $e")
                                Texts.of(a, "Non riesco a cercare aggiornamenti: controlla il collegamento a Internet.")
                            }
                        )
                    },
                    "aggiornamenti",
                )
                .start()
        }

        /** The version announced by the latest release, if newer than this one. */
        private fun lookFor(c: Context, openUp: (String, String?) -> HttpsURLConnection): UpdatePackage? =
            announcement(openUp).takeIf { it.good(Store.version(c)) }

        private fun announcement(openUp: (String, String?) -> HttpsURLConnection): UpdatePackage {
            val h = openUp("ultima.txt", null)
            val o = ByteArrayOutputStream()
            try {
                h.inputStream.use { copyOut(it, o, 65536) }
            } finally {
                h.disconnect()
            }
            val a =
                JSONObject(
                    UpdatePackage.verified(o.toByteArray(), Channel.SIGNATURE)
                        ?: throw SecurityException("la firma dell'aggiornamento non è valida")
                )
            val x = a.optJSONObject("android")
            return UpdatePackage(
                a.optString("versione"),
                x?.optString("file"),
                x?.optString("sha256"),
                x?.optLong("misura") ?: 0,
            )
        }

        private fun tryOut(c: Context, found: ((String) -> Unit)?): String {
            val openUp = latestRelease(c)
            val p = lookFor(c, openUp)
            val d = File(c.cacheDir, "aggiornamento")
            if (p == null) {
                d.deleteRecursively()
                return Texts.of(c, "Hai già la versione più recente.")
            }
            if (found != null) {
                found(p.version!!)
                return Texts.of(c, "È uscita la versione {0}.", p.version)
            }
            install(c, fetch(c, p, openUp), p.version!!, false)
            return Texts.of(c, "Installo la versione {0}…", p.version)
        }

        /** The package, downloaded unless it is already here, and checked against the signed notice. */
        private fun fetch(c: Context, p: UpdatePackage, openUp: (String, String?) -> HttpsURLConnection): File {
            val d = File(c.cacheDir, "aggiornamento")
            val f = File(d, "Posta-${p.version}.apk")
            if (p.sha256 != fingerprint(f)) {
                d.deleteRecursively()
                d.mkdirs()
                val h = openUp(p.file!!, p.version)
                h.readTimeout = 60_000
                try {
                    h.inputStream.use { i -> f.outputStream().use { copyOut(i, it, p.measured) } }
                } finally {
                    h.disconnect()
                }
                if (p.sha256 != fingerprint(f)) {
                    f.delete()
                    throw SecurityException("il pacchetto non corrisponde a quello firmato")
                }
            }
            return f
        }

        private fun fingerprint(f: File): String? {
            val m = MessageDigest.getInstance("SHA-256")
            try {
                f.inputStream().use { i ->
                    val b = ByteArray(65536)
                    while (true) {
                        val n = i.read(b)
                        if (n <= 0) break
                        m.update(b, 0, n)
                    }
                }
            } catch (e: IOException) {
                return null
            }
            return m.digest().joinToString("") { "%02x".format(it) }
        }

        private fun install(c: Context, f: File, version: String, alone: Boolean) {
            val q = c.packageManager.packageInstaller
            for (s in q.mySessions) try {
                q.abandonSession(s.sessionId)
            } catch (e: RuntimeException) {
                Log.i("Posta", "sessione: $e")
            }
            val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            p.setAppPackageName(c.packageName)
            p.setSize(f.length())
            if (Build.VERSION.SDK_INT >= 31)
                p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            val id = q.createSession(p)
            q.openSession(id).use { s ->
                f.inputStream().use { i ->
                    s.openWrite("posta.apk", 0, f.length()).use { o ->
                        i.copyTo(o)
                        s.fsync(o)
                    }
                }
                // Android writes the outcome in it, so it must be mutable; it is addressed only to this class.
                val i =
                    Intent(c, Update::class.java)
                        .setAction(OUTCOME)
                        .putExtra("versione", version)
                        .putExtra("sola", alone)
                s.commit(
                    PendingIntent.getBroadcast(
                            c,
                            id,
                            i,
                            PendingIntent.FLAG_UPDATE_CURRENT or
                                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
                        )
                        .intentSender
                )
            }
        }
    }
}
