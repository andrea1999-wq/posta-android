package it.posta.app

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.WebStorage

/** Ciò che l'app ricorda: il server, la chiave confermata, l'accesso, se avvisare. Mai i messaggi. */
internal object Dati {
    fun di(c: Context): SharedPreferences = c.getSharedPreferences("posta", Context.MODE_PRIVATE)
    fun base(c: Context): String? = di(c).getString("indirizzo", null)
    fun chiave(c: Context): String? = di(c).getString("chiave", null)
    fun avvisi(c: Context) = di(c).getBoolean("avvisi", true)
    fun blocco(c: Context) = di(c).getBoolean("blocco", false)
    /** Text size on this phone, on top of the system's: as web/src/textSize.ts. */
    val DIMENSIONI = listOf(.9f, 1f, 1.15f, 1.3f)
    fun dimensione(c: Context) = di(c).getFloat("dimensione", 1f)
    /** How many lines of each message's text the list shows, on this phone only: as web/src/previewLines.ts. */
    const val RIGHE_MAX = 5
    fun righe(c: Context) = di(c).getInt("righe", 2).coerceIn(0, RIGHE_MAX)
    /** Size of the whole interface on this phone, in hundredths: icons, spaces and text together. */
    const val SCALA_MIN = 80; const val SCALA_MAX = 130; const val SCALA_PASSO = 5
    fun scala(c: Context) = giusta(di(c).getInt("scala", 100)) / 100f
    fun giusta(n: Int) = if (n in SCALA_MIN..SCALA_MAX) n else 100
    /** The menu's shared entries (all mailboxes, starred, calendar…) below the mailboxes instead of above: as web/src/menuPlace.ts. */
    /** Copies a code without the system showing it in its preview. */
    fun copiaSegreto(c: Context, s: String) = c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", s).apply {
        description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    })
    fun menuSotto(c: Context) = di(c).getBoolean("menuSotto", false)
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
    fun accesso(c: Context, gettone: String?) { di(c).edit().putString("accesso", gettone ?: "").commit() }
    /** Il nostro cookie fra quelli dati, se c'è e non è vuoto. */
    fun biscotto(l: List<String>?) = l?.map { it.substringBefore(';').trim() }?.firstOrNull { it.startsWith("__Host-posta=") && it.length > 13 }

    /** Another GitHub repo to take updates from ("user/repo") and, if it is private, the token to read it. On this phone only. */
    fun daDove(c: Context): String? = di(c).getString("aggiornaDa", null)
    fun gettoneGitHub(c: Context): String? = di(c).getString("aggiornaGettone", null)
    fun daDove(c: Context, repo: String?, gettone: String?) { di(c).edit().putString("aggiornaDa", repo).putString("aggiornaGettone", gettone).remove("rimandata").apply(); Aggiorna.ripeti() }

    fun versione(c: Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0" } catch (e: Exception) { "0" }
}
