package it.posta.app

import java.security.*
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** An update announced by a release. Nothing from Android in here: it is tested on the PC too. */
internal class UpdatePackage(val version: String?, val file: String?, val sha256: String?, val measured: Long) {
    fun good(present: String) =
        number(present) >= 0 &&
            number(version) > number(present) &&
            file != null &&
            file.matches(Regex("[A-Za-z0-9._-]{1,99}")) &&
            sha256 != null &&
            sha256.matches(Regex("[0-9a-f]{64}")) &&
            measured > 0 &&
            measured < (100L shl 20)

    companion object {
        /**
         * "user/repo" out of what is typed: that alone, or the address of the repo or of its releases. Null if it is
         * not GitHub.
         */
        fun repo(t: String): String? =
            Regex(
                    "(?:(?:https://)?(?:www\\.)?github\\.com/)?([A-Za-z0-9-]{1,39}/[A-Za-z0-9._-]{1,100}?)(?:\\.git)?(?:/releases(?:/latest)?)?/?"
                )
                .matchEntire(t.trim())
                ?.groupValues
                ?.get(1)
                ?.takeUnless { it.substringAfter('/').matches(Regex("\\.+")) || it.startsWith("github.com/", true) }

        /** A version put off is proposed again after a day; a newer one at once. */
        fun toPropose(v: String, postponed: String?, moment: Long, now: Long) =
            v != postponed || now - moment !in 0 until 24 * 3600_000L

        /** The GitHub token goes to its API alone: files are on another server, with their own signed address. */
        fun withToken(u: java.net.URL) =
            u.protocol == "https" && u.host == "api.github.com" && u.port == -1 && u.userInfo == null

        /** First line: signature. The rest is the announcement, which is read only if the signature is right. */
        fun verified(b: ByteArray, keyName: String): String? {
            val n = b.indexOf('\n'.code.toByte())
            if (n < 0) return null
            return try {
                val s = Signature.getInstance("SHA256withECDSA")
                s.initVerify(
                    KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(keyName)))
                )
                s.update(b, n + 1, b.size - n - 1)
                if (s.verify(Base64.getDecoder().decode(String(b, 0, n, Charsets.US_ASCII))))
                    String(b, n + 1, b.size - n - 1, Charsets.UTF_8)
                else null
            } catch (e: GeneralSecurityException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            }
        }

        /** "1.2" or "1.2.3" -> a number that can be compared, -1 if it isn't a version. */
        fun number(v: String?): Long =
            if (v == null || !v.matches(Regex("\\d{1,4}\\.\\d{1,4}(\\.\\d{1,4})?"))) -1
            else (v.split(".") + "0").take(3).fold(0L) { n, x -> n * 10000 + x.toInt() }
    }
}
