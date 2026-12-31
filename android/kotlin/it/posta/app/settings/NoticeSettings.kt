package it.posta.app

import android.Manifest
import android.app.NotificationManager
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.provider.Settings
import android.text.*
import android.view.*
import android.widget.*

// The notifications, and when they stay silent. Part of SettingsScreen.

internal fun SettingsScreen.notifications() {
    val a =
        boxOf(
            v.labelOf(tr("Su questo dispositivo")),
            v.chosen(tr("Avvisami della posta nuova"), Store.notices(this)) { yes ->
                Store.of(this).edit().putBoolean("avvisi", yes).commit()
                Notices.wake(this)
                redraw()
            },
        )
    if (!Store.notices(this)) return
    switch(tr("Solo per i messaggi di persone"), "notifyPeopleOnly").forEach(a::addView)
    a.addView(v.explain(tr("L'app resta collegata al tuo server: gli avvisi non passano da Google.")))
    boxOf(
        *choice(
            tr("Cosa mostrano"),
            "notificationContent",
            listOf(
                "preview" to tr("Mittente, oggetto e inizio del messaggio"),
                "full" to tr("Mittente e oggetto"),
                "minimal" to tr("Con privacy: solo “Nuovo messaggio” e la casella"),
            ),
        )
    )
    Sounds.settings(this)?.let(body::addView)
    fun iconButton(n: String, perform: () -> Unit) =
        v.button(n, false, tall = 42, perform = perform).apply { layoutParams = spot(CORRECT, above = v.dp(10)) }
    if (
        Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    )
        boxOf(
            v.caption(tr("Android non lascia mostrare gli avvisi di Posta."), 15.5),
            iconButton(tr("Permetti le notifiche")) {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            },
        )
    doNotDisturb(::iconButton)
    boxOf(
        v.explain(
                if (Notices.tick > 0) tr("Ultimo segno dal server alle {0}.", When.timeOf(this, Notices.tick))
                else tr("In questo momento il server non risponde agli avvisi.")
            )
            .apply { layoutParams = spot() }
    )
    if (!Notices.freeUp(this))
        boxOf(
            v.explain(
                    tr(
                        "Per risparmiare batteria Android ferma il collegamento quando il telefono riposa, e gli avvisi arrivano solo riaprendo Posta. Se raggiungi il server con una VPN, togli il risparmio batteria anche alla sua app."
                    )
                )
                .apply { layoutParams = spot() },
            iconButton(tr("Lascia attivi gli avvisi a telefono fermo")) { Notices.askBattery(this) },
        )
    Notices.channels(this)
    if (
        getSystemService(NotificationManager::class.java).getNotificationChannel(Notices.CHANNEL_STATE).importance !=
            NotificationManager.IMPORTANCE_NONE
    )
        boxOf(
            v.explain(
                    tr(
                        "Per questo Android mostra sempre la notifica “Avvisi attivi”. Puoi spegnere solo quella: la posta nuova continua ad arrivare."
                    )
                )
                .apply { layoutParams = spot() },
            iconButton(tr("Nascondi la notifica fissa")) {
                startActivity(
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, Notices.CHANNEL_STATE)
                )
            },
        )
}

/** Alerts that get through "Do not disturb": Android wants its own permission, which only the user can give. */
internal fun SettingsScreen.doNotDisturb(iconButton: (String, () -> Unit) -> View) {
    Notices.channels(this)
    val passes = Notices.passes(this)
    val wants = Store.of(this).getBoolean("disturba", false)
    fun channel() =
        startActivity(
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, Notices.MAIL)
        )
    val c =
        boxOf(
            v.chosen(tr("Avvisami anche con “Non disturbare”"), wants || passes) { yes ->
                Store.of(this).edit().putBoolean("disturba", yes).commit()
                Notices.channels(this)
                // Turned on by hand in Android's own settings: only there can it be turned off.
                if (!yes && Notices.passes(this)) channel()
                redraw()
            },
            v.explain(
                tr(
                    "La posta nuova suona e si vede anche quando il telefono è in “Non disturbare”. Nel silenzio totale Android tace comunque."
                )
            ),
        )
    when (Notices.missingStep(wants, Notices.grant(this), passes)) {
        "permesso" -> {
            c.addView(
                v.caption(tr("Manca il permesso di Android: cerca Posta nell'elenco e accendila."), 15).apply {
                    layoutParams = spot(above = v.dp(10))
                }
            )
            c.addView(iconButton(tr("Dai il permesso")) { Notices.askGrant(this) })
        }
        "canale" -> {
            c.addView(
                v.caption(
                        tr(
                            "Hai cambiato tu questi avvisi nelle impostazioni di Android: accendi lì “Ignora Non disturbare”."
                        ),
                        15,
                    )
                    .apply { layoutParams = spot(above = v.dp(10)) }
            )
            c.addView(iconButton(tr("Apri le impostazioni degli avvisi"), ::channel))
        }
    }
}
