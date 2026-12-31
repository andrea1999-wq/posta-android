package it.posta.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import android.view.View
import org.json.JSONObject

/**
 * The sound of each mailbox's new mail, as web/src/core/sounds.ts: chosen on any device, the server keeps it and says
 * it with the notification. On Android a sound belongs to a channel and can't be changed afterwards: each has its own,
 * made the first time it's needed.
 */
internal object Sounds {
    /**
     * In the order they are offered. The files are in res/raw, made by scripts/sounds.py. Empty: the one of the phone.
     */
    private val NAMES =
        linkedMapOf(
            "" to "Quello del dispositivo",
            "bell" to "Campanella",
            "chime" to "Rintocchi",
            "drop" to "Goccia",
            "marimba" to "Marimba",
            "knock" to "Bussata",
            "pop" to "Bolla",
            "none" to "Nessun suono",
        )
    private val AS_NOTICE by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
    /** Held while it plays, or it would stop halfway. */
    private var playing: Ringtone? = null

    /** An older server doesn't know them. */
    val known
        get() = Mail.prefs.has("accountSounds")

    fun of(mailbox: String?) =
        mailbox?.let { Mail.prefs.optJSONObject("accountSounds")?.str(it) }.orEmpty().takeIf { it in NAMES }.orEmpty()

    private fun file(c: Context, sound: String) = Uri.parse("android.resource://${c.packageName}/raw/sound_$sound")

    // ---- the channels ----

    /** The channel of a sound; without one, or with one this version doesn't know, the usual one. */
    fun channelOf(sound: String?) =
        if (sound.isNullOrEmpty() || sound !in NAMES) Notices.MAIL else Notices.MAIL + "-" + sound

    /**
     * Where the notification goes. Whoever turned off "New mail" in Android's settings doesn't get it back from here.
     */
    fun channel(c: Context, sound: String?): String {
        val id = channelOf(sound)
        val n = c.getSystemService(NotificationManager::class.java)
        if (
            id == Notices.MAIL ||
                n.getNotificationChannel(Notices.MAIL)?.importance == NotificationManager.IMPORTANCE_NONE
        )
            return Notices.MAIL
        if (n.getNotificationChannel(id) == null) make(c, n, sound!!)
        return id
    }

    private fun make(c: Context, n: NotificationManager, sound: String) =
        n.createNotificationChannel(
            NotificationChannel(
                    channelOf(sound),
                    Texts.of(c, "Posta nuova") + " · " + Texts.of(c, NAMES.getValue(sound)),
                    NotificationManager.IMPORTANCE_HIGH,
                )
                .apply {
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    setBypassDnd(Notices.through(c))
                    if (sound == "none") setSound(null, null) else setSound(file(c, sound), AS_NOTICE)
                }
        )

    /** Those already made follow the language and "Do not disturb". */
    fun again(c: Context, n: NotificationManager) {
        for (k in NAMES.keys) if (k.isNotEmpty() && n.getNotificationChannel(channelOf(k)) != null) make(c, n, k)
    }

    // ---- choosing ----

    fun play(c: Context, sound: String) {
        playing?.stop()
        playing = null
        if (sound.isEmpty() || sound == "none") return
        try {
            playing =
                RingtoneManager.getRingtone(c.applicationContext, file(c, sound))?.apply {
                    audioAttributes = AS_NOTICE
                    play()
                }
        } catch (e: RuntimeException) {
            Log.i("Posta", "suono: " + e.javaClass.simpleName)
        }
    }

    /** Chosen, it's heard at once. */
    fun picker(s: Screen, title: String, now: () -> String, chosen: (String) -> Unit): View =
        s.v.dropdown(s.tr(NAMES.getValue(now())), title) { t ->
            s.choose(
                title,
                NAMES.map { (k, n) ->
                    Screen.Entry(s.tr(n), chosen = k == now()) {
                        play(s, k)
                        t.text = s.tr(n)
                        chosen(k)
                    }
                },
            )
        }

    /** The answer is the preferences as they are now: the next change doesn't bring the old ones back. */
    fun save(s: Screen, mailbox: String, sound: String, wrong: (Exception) -> Unit = s::showError) =
        s.perform(
            { Api.obj(s, "PUT", "/api/accounts/" + Api.escape(mailbox) + "/sound", JSONObject().put("sound", sound)) },
            wrong,
        ) { p ->
            if (p.has("accountSounds")) Mail.me?.put("preferences", p)
        }

    /** One for each mailbox, in the settings. Null: nothing to choose. */
    fun settings(s: Screen): View? {
        if (!known || Mail.mailboxes.isEmpty()) return null
        val v = s.v
        return v.tab(v.labelOf(s.tr("Suono di ogni casella"))).apply {
            for ((i, m) in Mail.mailboxes.withIndex()) {
                val name = m.label.ifBlank { m.email }
                val rows = v.stack(0).apply { layoutParams = spot(above = if (i > 0) v.dp(12) else 0) }
                fun draw() {
                    rows.removeAllViews()
                    rows.addView(v.caption(name, 15, rows = 1).apply { layoutParams = spot(below = v.dp(6)) })
                    rows.addView(
                        picker(s, name, { of(m.id) }) { k ->
                            save(s, m.id, k) { e ->
                                s.showError(e)
                                draw()
                            }
                        }
                    )
                }
                draw()
                addView(rows)
            }
            addView(v.explain(s.tr("Vale su tutti i tuoi dispositivi: computer, telefono e sito.")))
        }
    }
}
