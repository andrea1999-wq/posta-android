package it.mail.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.*
import java.security.*
import java.util.zip.*
import javax.crypto.*
import javax.crypto.spec.*
import org.json.JSONObject

/**
 * Messages already opened and the lists as they were last time, kept on the phone: they open at once and without asking the
 * server again. Encrypted with a key that only this phone can open, in the folder Android empties by itself when room is short.
 * Signing out throws it all away. Never from the main thread, except `svuota`.
 */
internal object Stash {
    private const val DAY = 86_400_000L
    private const val HOLDS = 7 * DAY
    private const val MAXIMUM = 80L * 1024 * 1024; private const val UNA = 6 * 1024 * 1024
    private const val NAME = "posta-scorta"
    private var keyName: SecretKey? = null; private var broken = false; private var bulk = -1L
    /** Grows whenever everything is thrown away: what was being read before must not come back. */
    @Volatile var turn = 0; private set
    private fun folder(c: Context) = File(c.cacheDir, "scorta")

    /** What may have changed on its own stays out: openings, snoozes, warnings, drafts, pictures not loaded. */
    fun keepable(d: JSONObject) = !d.has("reads") && d.str("snoozedUntil") == null && !d.optBoolean("draft") && d.optJSONArray("spam").strings().isEmpty() && (d.optInt("remoteContentBlocked") == 0 || d.optBoolean("remoteContentLoaded"))
    /** A whole first page, from every mailbox. */
    fun wholeOne(j: JSONObject) = !j.optBoolean("stale") && (j.optJSONArray("pending")?.length() ?: 0) == 0 && (j.optJSONArray("errors")?.length() ?: 0) == 0
    fun mailMessage(q: MailRef, p: JSONObject) = "m ${q.asked} ${p.optBoolean("blockTrackers")} ${p.optBoolean("alwaysShowImages")}"
    fun list(d: Where) = "l ${d.mailbox}\n${d.folder}\n${d.notRead}\n${d.search.trim().lowercase()}"

    fun label(k: SecretKey, whatIs: String) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k.encoded, "HmacSHA256")); doFinal(whatIs.toByteArray()) }.take(16).joinToString("") { "%02x".format(it) }
    fun shut(k: SecretKey, whatIs: String, t: String, rightNow: Long): ByteArray {
        val b = ByteArrayOutputStream()
        DataOutputStream(b).writeLong(rightNow)
        DeflaterOutputStream(b, Deflater(Deflater.BEST_SPEED)).use { it.write(t.toByteArray()) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k); updateAAD(whatIs.toByteArray()) }
        return c.iv + c.doFinal(b.toByteArray())
    }
    /** Null if it is too old, damaged or something else's. */
    fun reopen(k: SecretKey, whatIs: String, b: ByteArray, rightNow: Long): String? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, b, 0, 12)); updateAAD(whatIs.toByteArray()) }
        val d = ByteArrayInputStream(c.doFinal(b, 12, b.size - 12))
        val moment = DataInputStream(d).readLong()
        if (rightNow - moment !in 0..HOLDS) null else InflaterInputStream(d).readBytes().toString(Charsets.UTF_8)
    } catch (e: GeneralSecurityException) { null } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null }
    /** Used least recently first (name, size, last use), until a tenth is free. */
    fun via(l: List<Triples<String, Long, Long>>, maximum: Long): List<String> {
        var tot = l.sumOf { it.second }
        return if (tot <= maximum) emptyList() else l.sortedBy { it.third }.takeWhile { val yes = tot > maximum / 10 * 9; tot -= it.second; yes }.map { it.first }
    }

    /** The key is a random one, itself locked by the phone's key store: using that one for every file would be slow. */
    @Synchronized private fun keyName(c: Context): SecretKey? {
        keyName?.let { return it }
        if (broken) return null
        val f = File(folder(c), "chiave")
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val outside = ks.getKey(NAME, null) as? SecretKey
            if (outside != null && f.exists()) try {
                val b = f.readBytes()
                val k = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, outside, GCMParameterSpec(128, b, 0, 12)); doFinal(b, 12, b.size - 12) }
                return SecretKeySpec(k, "AES").also { keyName = it }
            } catch (e: GeneralSecurityException) { } catch (e: IllegalArgumentException) { }
            folder(c).deleteRecursively(); folder(c).mkdirs(); bulk = 0
            val newOne = outside ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()); generateKey()
            }
            val k = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val x = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, newOne) }
            f.writeBytes(x.iv + x.doFinal(k))
            return SecretKeySpec(k, "AES").also { keyName = it }
        } catch (e: Exception) { broken = true; return null } // Some phones have a broken key store: everything works as before, asking the server.
    }
    fun readFrom(c: Context, whatIs: String): JSONObject? {
        val k = keyName(c) ?: return null; val f = File(folder(c), label(k, whatIs))
        return try {
            if (!f.exists()) return null
            val rightNow = System.currentTimeMillis(); val t = reopen(k, whatIs, f.readBytes(), rightNow)
            if (t == null) { f.delete(); return null }
            if (rightNow - f.lastModified() > DAY / 24) f.setLastModified(rightNow)
            JSONObject(t)
        } catch (e: IOException) { null } catch (e: org.json.JSONException) { null }
    }
    /** `da`: `giro` when it was asked for. */
    fun writeOut(c: Context, whatIs: String, j: JSONObject, from: Int) {
        val k = keyName(c) ?: return
        try {
            val b = shut(k, whatIs, j.toString(), System.currentTimeMillis()); if (b.size > UNA) return
            synchronized(this) {
                if (from != turn) return
                val place = folder(c); place.mkdirs()
                // Written aside and then renamed, so half a file is never read.
                val t = File.createTempFile("nuova", null, place); t.writeBytes(b); t.renameTo(File(place, label(k, whatIs)))
                if (bulk < 0) bulk = place.listFiles().orEmpty().sumOf { it.length() } else bulk += b.size
                if (bulk > MAXIMUM) {
                    val l = place.listFiles().orEmpty().filter { it.name != "chiave" }.map { Triples(it.name, it.length(), it.lastModified()) }
                    via(l, MAXIMUM).forEach { File(place, it).delete() }
                    bulk = -1
                }
            }
        } catch (e: IOException) { } catch (e: GeneralSecurityException) { }
    }
    /** All of it: signing out, or a choice that changes how messages look. */
    fun emptyOut(c: Context) {
        turn++; val app = c.applicationContext
        Screen.THREADS.execute { synchronized(this) { folder(app).listFiles()?.forEach { if (it.name != "chiave") it.delete() }; bulk = -1 } }
    }
}
