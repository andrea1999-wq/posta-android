package it.posta.app

import android.content.*

/** After a phone restart or an app update the notifications start again by themselves. */
class Restart : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Notices.CHECKER))
            Notices.wake(c, i.action == Notices.CHECKER)
    }
}
