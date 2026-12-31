package it.posta.app

import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle

/**
 * The page of somebody's sign-in in a tab that forgets everything when it's closed: the account doesn't stay in the
 * browser. The names are those of androidx.browser.
 */
internal object PrivateWindow {
    private const val SERVICE = "android.support.customtabs.action.CustomTabsService"
    private const val ABLE = "androidx.browser.customtabs.category.EphemeralBrowsing"
    const val SESSION = "android.support.customtabs.extra.SESSION"
    const val FORGETS = "androidx.browser.customtabs.extra.ENABLE_EPHEMERAL_BROWSING"

    /** The usual browser if it can, otherwise another one that can. */
    fun browser(c: Context): String? {
        val browsers =
            c.packageManager
                .queryIntentServices(Intent(SERVICE), PackageManager.GET_RESOLVED_FILTER)
                .filter { it.filter?.hasCategory(ABLE) == true }
                .mapNotNull { it.serviceInfo?.packageName }
        val usual =
            c.packageManager
                .resolveActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
                    PackageManager.MATCH_DEFAULT_ONLY,
                )
                ?.activityInfo
                ?.packageName
        return browsers.firstOrNull { it == usual } ?: browsers.firstOrNull()
    }

    /** If it can't be done the page opens as usual, and it's said. */
    fun open(s: Screen, u: String) {
        val p = browser(s)
        if (p != null)
            try {
                s.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(u))
                        .setPackage(p)
                        .putExtras(
                            Bundle().apply {
                                putBinder(SESSION, null)
                                putBoolean(FORGETS, true)
                            }
                        )
                )
                return
            } catch (e: ActivityNotFoundException) {}
        s.openInTheBrowser(u)
        s.notice(
            s.tr(
                "Qui non si può aprire una finestra privata: ho usato il browser normale, e l’account può restare collegato lì."
            )
        )
    }
}
