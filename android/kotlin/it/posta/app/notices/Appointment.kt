package it.posta.app

import android.app.*
import android.content.*
import android.net.Uri
import org.json.JSONObject

/** The notice of an appointment: a channel of its own, so Android lets one silence it apart from the mail. */
internal object Appointment {
    const val CHANNEL = "appuntamenti"
    private const val N = 4

    fun channel(c: Context) =
        c.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(CHANNEL, Texts.of(c, "Appuntamenti"), NotificationManager.IMPORTANCE_HIGH).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                }
            )

    fun reveal(c: Context, d: JSONObject) {
        val tag = d.optString("tag", "evento")
        val body = d.optString("body")
        fun open(n: Int, i: Intent) =
            PendingIntent.getActivity(c, n, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val i =
            Intent(c, MainActivity::class.java)
                .setAction("it.posta.app.APRI")
                .setData(Uri.fromParts("posta", tag, null))
                .putExtra("apri", Net.route(d.optString("url", "/calendar")) ?: "/calendar")
        fun base() = Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.i_calendar).setColor(Ui.BLUE)
        val b =
            base()
                .setContentTitle(d.optString("title"))
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_EVENT)
                .setContentIntent(open(0, i))
                .setAutoCancel(true)
                .setPublicVersion(base().setContentTitle(Texts.of(c, "Appuntamento")).build())
        d.str("join")
            ?.takeIf { it.startsWith("https://") }
            ?.let { u ->
                b.addAction(
                    Notification.Action.Builder(
                            null,
                            Texts.of(c, "Partecipa"),
                            open(0, Intent(Intent.ACTION_VIEW, Uri.parse(u)).addCategory(Intent.CATEGORY_BROWSABLE)),
                        )
                        .build()
                )
            }
        c.getSystemService(NotificationManager::class.java).notify(tag, N, b.build())
    }
}
