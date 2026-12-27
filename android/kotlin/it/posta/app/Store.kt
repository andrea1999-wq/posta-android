package it.posta.app

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.WebStorage

/** Ciò che l'app ricorda: il server, la chiave confermata, l'accesso, se avvisare. Mai i messaggi. */
internal object Store {
    fun belongsTo(c: Context): SharedPreferences = c.getSharedPreferences("posta", Context.MODE_PRIVATE)
    fun base(c: Context): String? = belongsTo(c).getString("indirizzo", null)
    fun keyName(c: Context): String? = belongsTo(c).getString("chiave", null)
    fun notices(c: Context) = belongsTo(c).getBoolean("avvisi", true)
    fun lock(c: Context) = belongsTo(c).getBoolean("blocco", false)
    /** Text size on this phone, on top of the system's: as web/src/textSize.ts. */
    val SIZES = listOf(.9f, 1f, 1.15f, 1.3f)
    fun sizeOf(c: Context) = belongsTo(c).getFloat("dimensione", 1f)
    /** How many lines of each message's text the list shows, on this phone only: as web/src/previewLines.ts. */
    const val ROWS_MAX = 5
    fun rows(c: Context) = belongsTo(c).getInt("righe", 2).coerceIn(0, ROWS_MAX)
    /** Size of the whole interface on this phone, in hundredths: icons, spaces and text together. */
    const val ZOOM_MIN = 80; const val ZOOM_MAX = 130; const val ZOOM_PACE = 5
    fun zoom(c: Context) = rightOne(belongsTo(c).getInt("scala", 100)) / 100f
    fun rightOne(n: Int) = if (n in ZOOM_MIN..ZOOM_MAX) n else 100
    /** The menu's shared entries (all mailboxes, starred, calendar…) below the mailboxes instead of above: as web/src/menuPlace.ts. */
    /** Copies a code without the system showing it in its preview. */
    fun copySecret(c: Context, s: String) = c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", s).apply {
        description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    })
    fun menuBelow(c: Context) = belongsTo(c).getBoolean("menuSotto", false)
    fun latest(c: Context) = belongsTo(c).getLong("ultimo", 0)
    fun latest(c: Context, n: Long) = belongsTo(c).edit().putLong("ultimo", n).apply()

    /** Il gettone dell'accesso, già pronto per l'intestazione Cookie; null se non si è entrati. */
    @Synchronized fun signIn(c: Context): String? {
        val d = belongsTo(c)
        if (!d.contains("accesso")) {
            // Fino alla 0.20 l'app mostrava le pagine del server e l'accesso stava nei loro cookie: chi era entrato resta dentro.
            val oldOne = base(c)?.let { b -> try { CookieManager.getInstance().getCookie(b) } catch (e: RuntimeException) { null } }
            d.edit().putString("accesso", cookie(oldOne?.split(";")) ?: "").commit()
            if (oldOne != null) { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData() }
        }
        return d.getString("accesso", null)?.ifEmpty { null }
    }
    fun signIn(c: Context, ticket: String?) { belongsTo(c).edit().putString("accesso", ticket ?: "").commit() }
    /** Il nostro cookie fra quelli dati, se c'è e non è vuoto. */
    fun cookie(l: List<String>?) = l?.map { it.substringBefore(';').trim() }?.firstOrNull { it.startsWith("__Host-posta=") && it.length > 13 }

    /** Another GitHub repo to take updates from ("user/repo") and, if it is private, the token to read it. On this phone only. */
    fun fromWhere(c: Context): String? = belongsTo(c).getString("aggiornaDa", null)
    fun tokenGitHub(c: Context): String? = belongsTo(c).getString("aggiornaGettone", null)
    fun fromWhere(c: Context, repo: String?, ticket: String?) { belongsTo(c).edit().putString("aggiornaDa", repo).putString("aggiornaGettone", ticket).remove("rimandata").apply(); Update.repeatOf() }

    fun version(c: Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0" } catch (e: Exception) { "0" }
}
