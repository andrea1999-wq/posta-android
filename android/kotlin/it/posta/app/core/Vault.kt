package it.posta.app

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
 * A folder of encrypted files. `inside`: where it is; `name`: its key in the phone's key store; `maximum`: how much it
 * may take; `heaviest`: the largest file; `holds`: how long one lasts; `lasting`: files keep the date they were written
 * with, instead of that of the last use.
 */
internal class Vault(
    private val inside: (Context) -> File,
    private val name: String,
    private val maximum: (Context) -> Long,
    private val heaviest: Int,
    private val holds: Long,
    private val lasting: Boolean = false,
) {
    private var keyName: SecretKey? = null
    private var broken = false
    private var bulk = -1L
    /** Grows whenever everything is thrown away: what was being read before must not come back. */
    @Volatile
    var turn = 0
        private set

    /** The key is a random one, itself locked by the phone's key store: using that one for every file would be slow. */
    @Synchronized
    private fun keyName(c: Context): SecretKey? {
        keyName?.let {
            return it
        }
        if (broken) return null
        val f = File(inside(c), "chiave")
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val outside = ks.getKey(name, null) as? SecretKey
            if (outside != null && f.exists())
                try {
                    val b = f.readBytes()
                    val k =
                        Cipher.getInstance("AES/GCM/NoPadding").run {
                            init(Cipher.DECRYPT_MODE, outside, GCMParameterSpec(128, b, 0, 12))
                            doFinal(b, 12, b.size - 12)
                        }
                    return SecretKeySpec(k, "AES").also { keyName = it }
                } catch (e: GeneralSecurityException) {} catch (e: IllegalArgumentException) {}
            inside(c).deleteRecursively()
            inside(c).mkdirs()
            bulk = 0
            val freshKey =
                outside
                    ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                        init(
                            KeyGenParameterSpec.Builder(
                                    name,
                                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                                )
                                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                                .setKeySize(256)
                                .build()
                        )
                        generateKey()
                    }
            val k = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val x = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, freshKey) }
            f.writeBytes(x.iv + x.doFinal(k))
            return SecretKeySpec(k, "AES").also { keyName = it }
        } catch (e: Exception) {
            broken = true
            return null
        } // Some phones have a broken key store: everything works as before, asking the server.
    }

    private fun at(c: Context, entry: String) = keyName(c)?.let { File(inside(c), label(it, entry)) }

    fun has(c: Context, entry: String) = at(c, entry)?.exists() == true

    fun forget(c: Context, entry: String) {
        val f = at(c, entry) ?: return
        synchronized(this) {
            val n = f.length()
            if (f.delete() && bulk >= 0) bulk -= n
        }
    }

    fun load(c: Context, entry: String): ByteArray? {
        val k = keyName(c) ?: return null
        val f = File(inside(c), label(k, entry))
        return try {
            if (!f.exists()) return null
            val now = System.currentTimeMillis()
            val b = reopen(k, entry, f.readBytes(), now, holds)
            if (b == null) {
                f.delete()
                return null
            }
            if (!lasting && now - f.lastModified() > 3_600_000) f.setLastModified(now)
            b
        } catch (e: IOException) {
            null
        }
    }

    fun json(c: Context, entry: String): JSONObject? =
        try {
            load(c, entry)?.let { JSONObject(it.toString(Charsets.UTF_8)) }
        } catch (e: org.json.JSONException) {
            null
        }

    /** `from`: `turn` when it was asked for. `date`: how old it counts, when the room is over; now, if not said. */
    fun save(c: Context, entry: String, x: ByteArray, from: Int = turn, date: Long = 0) {
        val k = keyName(c) ?: return
        try {
            val b = shut(k, entry, x, System.currentTimeMillis())
            if (b.size > heaviest) return
            synchronized(this) {
                if (from != turn) return
                val place = inside(c)
                place.mkdirs()
                // Written aside and then renamed, so half a file is never read.
                val t = File.createTempFile("nuova", null, place)
                t.writeBytes(b)
                if (date > 0) t.setLastModified(date)
                val f = File(place, label(k, entry))
                val before = f.length()
                t.renameTo(f)
                bulk = if (bulk < 0) weigh(c) else bulk + b.size - before
                if (bulk > maximum(c)) room(c)
            }
        } catch (e: IOException) {} catch (e: GeneralSecurityException) {}
    }

    private fun files(c: Context) = inside(c).listFiles().orEmpty().filter { it.name != "chiave" }

    private fun weigh(c: Context) = files(c).sumOf { it.length() }

    /** What it takes now. */
    @Synchronized
    fun used(c: Context): Long {
        if (bulk < 0) bulk = weigh(c)
        return bulk
    }

    /** Down to the room chosen, from the oldest. */
    @Synchronized
    fun room(c: Context) {
        overflow(files(c).map { Triple(it.name, it.length(), it.lastModified()) }, maximum(c)).forEach {
            File(inside(c), it).delete()
        }
        bulk = -1
    }

    fun nearlyFull(c: Context) = used(c) > maximum(c) / 100 * 85

    fun emptyOut(c: Context) {
        turn++
        val app = c.applicationContext
        Screen.THREADS.execute {
            synchronized(this) {
                files(app).forEach { it.delete() }
                bulk = -1
            }
        }
    }

    companion object {
        fun label(k: SecretKey, entry: String) =
            Mac.getInstance("HmacSHA256")
                .run {
                    init(SecretKeySpec(k.encoded, "HmacSHA256"))
                    doFinal(entry.toByteArray())
                }
                .take(16)
                .joinToString("") { "%02x".format(it) }

        fun shut(k: SecretKey, entry: String, t: ByteArray, now: Long): ByteArray {
            val b = ByteArrayOutputStream()
            DataOutputStream(b).writeLong(now)
            DeflaterOutputStream(b, Deflater(Deflater.BEST_SPEED)).use { it.write(t) }
            val c =
                Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(Cipher.ENCRYPT_MODE, k)
                    updateAAD(entry.toByteArray())
                }
            return c.iv + c.doFinal(b.toByteArray())
        }

        /** Null if it is too old, damaged or something else's. */
        fun reopen(k: SecretKey, entry: String, b: ByteArray, now: Long, holds: Long): ByteArray? =
            try {
                val c =
                    Cipher.getInstance("AES/GCM/NoPadding").apply {
                        init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, b, 0, 12))
                        updateAAD(entry.toByteArray())
                    }
                val d = ByteArrayInputStream(c.doFinal(b, 12, b.size - 12))
                val moment = DataInputStream(d).readLong()
                if (now - moment !in 0..holds) null else InflaterInputStream(d).readBytes()
            } catch (e: GeneralSecurityException) {
                null
            } catch (e: IOException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            }

        /** Used least recently first (name, size, last use), until a tenth is free. */
        fun overflow(l: List<Triple<String, Long, Long>>, maximum: Long): List<String> {
            var total = l.sumOf { it.second }
            return if (total <= maximum) emptyList()
            else
                l.sortedBy { it.third }
                    .takeWhile {
                        val yes = total > maximum / 10 * 9
                        total -= it.second
                        yes
                    }
                    .map { it.first }
        }
    }
}
