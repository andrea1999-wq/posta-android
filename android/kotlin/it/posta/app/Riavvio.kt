package it.posta.app

import android.content.*

/** Dopo un riavvio del telefono o un aggiornamento dell'app gli avvisi ripartono da soli. */
class Riavvio : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Avvisi.CONTROLLO)) Avvisi.sveglia(c, i.action == Avvisi.CONTROLLO) }
}
