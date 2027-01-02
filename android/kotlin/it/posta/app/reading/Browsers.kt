package it.posta.app

import android.content.*
import android.content.pm.PackageManager
import android.net.Uri

/**
 * The browser that opens the links of the mail, chosen by the user: with one chosen a link goes there even when
 * another app (a shop's, say) would take it for itself. With none, Android decides as it always did.
 */
internal object Browsers {
    private fun anyPage() =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)

    /** The installed browsers, package and name: the apps that open any page, not those of one site only. */
    fun installed(c: Context): List<Pair<String, String>> =
        c.packageManager
            .queryIntentActivities(anyPage(), PackageManager.MATCH_ALL)
            .mapNotNull { it.activityInfo }
            .filter { it.packageName != c.packageName }
            .distinctBy { it.packageName }
            .map { it.packageName to it.loadLabel(c.packageManager).toString() }
            .sortedBy { it.second.lowercase() }

    /** The chosen one, if it is still installed. */
    fun chosen(c: Context): String? {
        val p = Store.browser(c)
        return p.takeIf { it.isNotEmpty() && installed(c).any { b -> b.first == it } }
    }

    fun isPage(u: String) = u.startsWith("https://", true) || u.startsWith("http://", true)

    /** Opens a page in the chosen browser. False when there is none, or it doesn't take it: then as usual. */
    fun open(c: Context, u: String): Boolean {
        if (!isPage(u)) return false
        val p = chosen(c) ?: return false
        return try {
            c.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(u)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(p)
            )
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}
