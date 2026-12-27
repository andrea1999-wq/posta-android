package it.posta.app

import android.content.*

/** Dopo un riavvio del telefono o un aggiornamento dell'app gli avvisi ripartono da soli. */
class Restart : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Notices.CHECKER)) Notices.wake(c, i.action == Notices.CHECKER) }
}
