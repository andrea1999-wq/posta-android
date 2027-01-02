package it.posta.app

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.WebStorage

/** What the app remembers: the server, the confirmed key, the sign-in, whether to notify. Never the messages. */
internal object Store {
    fun of(c: Context): SharedPreferences = c.getSharedPreferences("posta", Context.MODE_PRIVATE)

    fun base(c: Context): String? = of(c).getString("indirizzo", null)

    fun keyName(c: Context): String? = of(c).getString("chiave", null)

    /** How one gets to the server, with the password of the proxy. On this phone only. */
    fun way(c: Context): Way {
        val d = of(c)
        val kind = Way.Kind.entries.find { it.id == d.getString("via", "") } ?: Way.Kind.STRAIGHT
        if (kind == Way.Kind.STRAIGHT) return Way()
        if (kind >= Way.Kind.WIREGUARD) readyForTunnels(c)
        return Way(
            kind,
            d.getString("viaIndirizzo", null) ?: "",
            d.getInt("viaPorta", 0),
            d.getString("viaNome", null) ?: "",
            d.getString("viaPassword", null) ?: "",
            d.getBoolean("viaODiretto", false),
            d.getString("viaFile", null) ?: "",
        )
    }

    /** The program comes with the app; who this phone is for ZeroTier stays the same on every network. */
    fun readyForTunnels(c: Context) {
        val d = of(c)
        Tunnel.program = c.applicationInfo.nativeLibraryDir + "/libposta-tunnel.so"
        Tunnel.device = { d.getString("zerotier", null) ?: "" }
        Tunnel.keep = { d.edit().putString("zerotier", it).commit() }
    }

    /** With the app closed the private network stays on (0), or comes back every so many minutes to look for mail. */
    fun noticesEvery(c: Context) = if (way(c).isPrivate) of(c).getInt("avvisiOgni", 0) else 0

    fun noticesEvery(c: Context, minutes: Int) {
        of(c).edit().putInt("avvisiOgni", minutes).commit()
    }

    fun way(c: Context, w: Way) {
        of(c)
            .edit()
            .putString("via", w.kind.id)
            .putString("viaIndirizzo", w.host)
            .putInt("viaPorta", w.port)
            .putString("viaNome", w.user)
            .putString("viaPassword", w.word)
            .putBoolean("viaODiretto", w.orStraight)
            .putString("viaFile", w.file)
            .commit()
    }

    /** Things move on the screen; off, they are there straight away. On this phone only. */
    fun motion(c: Context) = of(c).getBoolean("animazioni", true)

    fun motion(c: Context, yes: Boolean) {
        of(c).edit().putBoolean("animazioni", yes).commit()
        Motion.isOn = yes
    }

    /** The notices of the appointments, apart from those of the mail. */
    fun appointments(c: Context) = of(c).getBoolean("avvisiCalendario", true)

    fun notices(c: Context) = of(c).getBoolean("avvisi", true)

    fun lock(c: Context) = of(c).getBoolean("blocco", false)

    /** Text size on this phone, on top of the system's: as web/src/appearance/textSize.ts. */
    val SIZES = listOf(.9f, 1f, 1.15f, 1.3f)

    fun textScale(c: Context) = of(c).getFloat("dimensione", 1f)

    /**
     * How many lines of each message's text the list shows, on this phone only: as web/src/appearance/previewLines.ts.
     */
    const val ROWS_MAX = 5

    fun rows(c: Context) = of(c).getInt("righe", 2).coerceIn(0, ROWS_MAX)

    /** Size of the whole interface on this phone, in hundredths: icons, spaces and text together. */
    const val ZOOM_MIN = 80
    const val ZOOM_MAX = 130
    const val ZOOM_PACE = 5

    fun zoom(c: Context) = validZoom(of(c).getInt("scala", 100)) / 100f

    fun validZoom(n: Int) = if (n in ZOOM_MIN..ZOOM_MAX) n else 100

    /**
     * The menu's shared entries (all mailboxes, starred, calendar…) below the mailboxes instead of above: as
     * web/src/appearance/menuPlace.ts.
     */
    /** Copies a code without the system showing it in its preview. */
    fun copySecret(c: Context, s: String) =
        c.getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(
                android.content.ClipData.newPlainText("", s).apply {
                    description.extras =
                        android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                }
            )

    /** Swiping right on the list opens the menu, instead of the action on the message. Off unless chosen. */
    fun menuGesture(c: Context) = of(c).getBoolean("menuGesto", false)

    /** An open message is left by swiping it to the right. On this phone only. */
    fun swipeBack(c: Context) = of(c).getBoolean("esciScorrendo", true)

    fun swipeBack(c: Context, yes: Boolean) = of(c).edit().putBoolean("esciScorrendo", yes).apply()

    /** The browser for the links of the mail, by its package; empty: Android decides. On this phone only. */
    fun browser(c: Context) = of(c).getString("browser", "").orEmpty()

    fun browser(c: Context, its: String) = of(c).edit().putString("browser", its).apply()

    /** Updates install by themselves while the app isn't used. On this phone only. */
    fun updatesAlone(c: Context) = of(c).getBoolean("aggiornaSola", true)

    /** PDFs are read inside Posta; off, they are downloaded as the rest. On this phone only. */
    fun pdfInside(c: Context) = of(c).getBoolean("pdfDentro", true)

    fun pdfInside(c: Context, yes: Boolean) = of(c).edit().putBoolean("pdfDentro", yes).apply()

    fun menuBelow(c: Context) = of(c).getBoolean("menuSotto", false)

    fun latest(c: Context) = of(c).getLong("ultimo", 0)

    fun latest(c: Context, n: Long) = of(c).edit().putLong("ultimo", n).apply()

    /** The sign-in token, ready for the Cookie header; null if not signed in. */
    @Synchronized
    fun signIn(c: Context): String? {
        val d = of(c)
        if (!d.contains("accesso")) {
            // Up to 0.20 the app showed the server's pages and the sign-in was in their cookies: whoever was signed in
            // stays signed in.
            val previous =
                base(c)?.let { b ->
                    try {
                        CookieManager.getInstance().getCookie(b)
                    } catch (e: RuntimeException) {
                        null
                    }
                }
            d.edit().putString("accesso", cookie(previous?.split(";")) ?: "").commit()
            if (previous != null) {
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
            }
        }
        return d.getString("accesso", null)?.ifEmpty { null }
    }

    fun signIn(c: Context, ticket: String?) {
        of(c).edit().putString("accesso", ticket ?: "").commit()
    }

    /** Our cookie among the given ones, if there is one and it isn't empty. */
    fun cookie(l: List<String>?) =
        l?.map { it.substringBefore(';').trim() }?.firstOrNull { it.startsWith("__Host-posta=") && it.length > 13 }

    /**
     * Another GitHub repo to take updates from ("user/repo") and, if it is private, the token to read it. On this phone
     * only.
     */
    fun fromWhere(c: Context): String? = of(c).getString("aggiornaDa", null)

    fun tokenGitHub(c: Context): String? = of(c).getString("aggiornaGettone", null)

    fun fromWhere(c: Context, repo: String?, ticket: String?) {
        of(c).edit().putString("aggiornaDa", repo).putString("aggiornaGettone", ticket).remove("rimandata").apply()
        Update.recurrence()
    }

    fun version(c: Context): String =
        try {
            c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"
        } catch (e: Exception) {
            "0"
        }
}
