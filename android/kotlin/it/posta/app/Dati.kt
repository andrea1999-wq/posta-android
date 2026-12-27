package it.posta.app

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.WebStorage

/** Ciò che l'app ricorda: il server, la chiave confermata, l'accesso, se avvisare. I messaggi, se si vuole, stanno cifrati in Scorta. */
internal object Dati {
    fun di(c: Context): SharedPreferences = c.getSharedPreferences("posta", Context.MODE_PRIVATE)
    fun base(c: Context): String? = di(c).getString("indirizzo", null)
    fun chiave(c: Context): String? = di(c).getString("chiave", null)
    fun avvisi(c: Context) = di(c).getBoolean("avvisi", true)
    fun blocco(c: Context) = di(c).getBoolean("blocco", false)
    /** Text size on this phone, on top of the system's: as web/src/textSize.ts. */
    val DIMENSIONI = listOf(.9f, 1f, 1.15f, 1.3f)
    fun dimensione(c: Context) = di(c).getFloat("dimensione", 1f)
    /** Size of the whole interface on this phone, in hundredths: icons, spaces and text together. */
    const val SCALA_MIN = 80; const val SCALA_MAX = 130; const val SCALA_PASSO = 5
    fun scala(c: Context) = giusta(di(c).getInt("scala", 100)) / 100f
    fun giusta(n: Int) = if (n in SCALA_MIN..SCALA_MAX) n else 100
    /** The menu's shared entries (all mailboxes, starred, calendar…) below the mailboxes instead of above: as web/src/menuPlace.ts. */
    fun menuSotto(c: Context) = di(c).getBoolean("menuSotto", false)
    /** Scorrendo verso destra sull'elenco si apre il menu delle caselle, al posto dell'azione sul messaggio. Spento di serie. */
    fun menuGesto(c: Context) = di(c).getBoolean("menuGesto", false)
    fun ultimo(c: Context) = di(c).getLong("ultimo", 0)
    fun ultimo(c: Context, n: Long) = di(c).edit().putLong("ultimo", n).apply()

    /** Il gettone dell'accesso, già pronto per l'intestazione Cookie; null se non si è entrati. */
    @Synchronized fun accesso(c: Context): String? {
        val d = di(c)
        if (!d.contains("accesso")) {
            // Fino alla 0.20 l'app mostrava le pagine del server e l'accesso stava nei loro cookie: chi era entrato resta dentro.
            val vecchio = base(c)?.let { b -> try { CookieManager.getInstance().getCookie(b) } catch (e: RuntimeException) { null } }
            d.edit().putString("accesso", biscotto(vecchio?.split(";")) ?: "").commit()
            if (vecchio != null) { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData() }
        }
        return d.getString("accesso", null)?.ifEmpty { null }
    }
    fun accesso(c: Context, gettone: String?) { di(c).edit().putString("accesso", gettone ?: "").commit(); if (gettone.isNullOrEmpty()) Scorta.svuota(c) }
    /** Il nostro cookie fra quelli dati, se c'è e non è vuoto. */
    fun biscotto(l: List<String>?) = l?.map { it.substringBefore(';').trim() }?.firstOrNull { it.startsWith("__Host-posta=") && it.length > 13 }

    /** Another GitHub repo to take updates from ("user/repo") and, if it is private, the token to read it. On this phone only. */
    fun aggiornaDa(c: Context): String? = di(c).getString("aggiornaDa", null)
    fun gettoneGitHub(c: Context): String? = di(c).getString("aggiornaGettone", null)
    fun aggiornaDa(c: Context, repo: String?, gettone: String?) { di(c).edit().putString("aggiornaDa", repo).putString("aggiornaGettone", gettone).remove("rimandata").apply(); Aggiorna.riguarda() }

    /** Updates install by themselves while the app isn't used. On this phone only. */
    fun aggiornaSola(c: Context) = di(c).getBoolean("aggiornaSola", true)

    fun versione(c: Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0" } catch (e: Exception) { "0" }
}
