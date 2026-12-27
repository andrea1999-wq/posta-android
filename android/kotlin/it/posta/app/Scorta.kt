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
 * Messages already opened and the lists as they were last time, kept on the phone: they open at once and without asking the
 * server again. Encrypted with a key that only this phone can open, in the folder Android empties by itself when room is short.
 * Signing out throws it all away. Never from the main thread, except `svuota`.
 */
internal object Scorta {
    private const val GIORNO = 86_400_000L
    private const val VALE = 7 * GIORNO
    private const val MASSIMO = 80L * 1024 * 1024; private const val UNA = 6 * 1024 * 1024
    private const val NOME = "posta-scorta"
    private var chiave: SecretKey? = null; private var rotta = false; private var peso = -1L
    /** Grows whenever everything is thrown away: what was being read before must not come back. */
    @Volatile var giro = 0; private set
    private fun cartella(c: Context) = File(c.cacheDir, "scorta")

    /** What may have changed on its own stays out: openings, snoozes, warnings, drafts, pictures not loaded. */
    fun tenibile(d: JSONObject) = !d.has("reads") && d.str("snoozedUntil") == null && !d.optBoolean("draft") && d.optJSONArray("spam").stringhe().isEmpty() && (d.optInt("remoteContentBlocked") == 0 || d.optBoolean("remoteContentLoaded"))
    /** A whole first page, from every mailbox. */
    fun intera(j: JSONObject) = !j.optBoolean("stale") && (j.optJSONArray("pending")?.length() ?: 0) == 0 && (j.optJSONArray("errors")?.length() ?: 0) == 0
    fun messaggio(q: Rif, p: JSONObject) = "m ${q.chiesta} ${p.optBoolean("blockTrackers")} ${p.optBoolean("alwaysShowImages")}"
    fun elenco(d: Dove) = "l ${d.casella}\n${d.cartella}\n${d.nonLetti}\n${d.cerca.trim().lowercase()}"

    fun nome(k: SecretKey, cosa: String) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k.encoded, "HmacSHA256")); doFinal(cosa.toByteArray()) }.take(16).joinToString("") { "%02x".format(it) }
    fun chiudi(k: SecretKey, cosa: String, t: String, ora: Long): ByteArray {
        val b = ByteArrayOutputStream()
        DataOutputStream(b).writeLong(ora)
        DeflaterOutputStream(b, Deflater(Deflater.BEST_SPEED)).use { it.write(t.toByteArray()) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k); updateAAD(cosa.toByteArray()) }
        return c.iv + c.doFinal(b.toByteArray())
    }
    /** Null if it is too old, damaged or something else's. */
    fun riapri(k: SecretKey, cosa: String, b: ByteArray, ora: Long): String? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, b, 0, 12)); updateAAD(cosa.toByteArray()) }
        val d = ByteArrayInputStream(c.doFinal(b, 12, b.size - 12))
        val quando = DataInputStream(d).readLong()
        if (ora - quando !in 0..VALE) null else InflaterInputStream(d).readBytes().toString(Charsets.UTF_8)
    } catch (e: GeneralSecurityException) { null } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null }
    /** Used least recently first (name, size, last use), until a tenth is free. */
    fun via(l: List<Triple<String, Long, Long>>, massimo: Long): List<String> {
        var tot = l.sumOf { it.second }
        return if (tot <= massimo) emptyList() else l.sortedBy { it.third }.takeWhile { val si = tot > massimo / 10 * 9; tot -= it.second; si }.map { it.first }
    }

    /** The key is a random one, itself locked by the phone's key store: using that one for every file would be slow. */
    @Synchronized private fun chiave(c: Context): SecretKey? {
        chiave?.let { return it }
        if (rotta) return null
        val f = File(cartella(c), "chiave")
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val fuori = ks.getKey(NOME, null) as? SecretKey
            if (fuori != null && f.exists()) try {
                val b = f.readBytes()
                val k = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, fuori, GCMParameterSpec(128, b, 0, 12)); doFinal(b, 12, b.size - 12) }
                return SecretKeySpec(k, "AES").also { chiave = it }
            } catch (e: GeneralSecurityException) { } catch (e: IllegalArgumentException) { }
            cartella(c).deleteRecursively(); cartella(c).mkdirs(); peso = 0
            val nuova = fuori ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(NOME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()); generateKey()
            }
            val k = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val x = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, nuova) }
            f.writeBytes(x.iv + x.doFinal(k))
            return SecretKeySpec(k, "AES").also { chiave = it }
        } catch (e: Exception) { rotta = true; return null } // Some phones have a broken key store: everything works as before, asking the server.
    }
    fun leggi(c: Context, cosa: String): JSONObject? {
        val k = chiave(c) ?: return null; val f = File(cartella(c), nome(k, cosa))
        return try {
            if (!f.exists()) return null
            val ora = System.currentTimeMillis(); val t = riapri(k, cosa, f.readBytes(), ora)
            if (t == null) { f.delete(); return null }
            if (ora - f.lastModified() > GIORNO / 24) f.setLastModified(ora)
            JSONObject(t)
        } catch (e: IOException) { null } catch (e: org.json.JSONException) { null }
    }
    /** `da`: `giro` when it was asked for. */
    fun scrivi(c: Context, cosa: String, j: JSONObject, da: Int) {
        val k = chiave(c) ?: return
        try {
            val b = chiudi(k, cosa, j.toString(), System.currentTimeMillis()); if (b.size > UNA) return
            synchronized(this) {
                if (da != giro) return
                val dove = cartella(c); dove.mkdirs()
                // Written aside and then renamed, so half a file is never read.
                val t = File.createTempFile("nuova", null, dove); t.writeBytes(b); t.renameTo(File(dove, nome(k, cosa)))
                if (peso < 0) peso = dove.listFiles().orEmpty().sumOf { it.length() } else peso += b.size
                if (peso > MASSIMO) {
                    val l = dove.listFiles().orEmpty().filter { it.name != "chiave" }.map { Triple(it.name, it.length(), it.lastModified()) }
                    via(l, MASSIMO).forEach { File(dove, it).delete() }
                    peso = -1
                }
            }
        } catch (e: IOException) { } catch (e: GeneralSecurityException) { }
    }
    /** All of it: signing out, or a choice that changes how messages look. */
    fun svuota(c: Context) {
        giro++; val app = c.applicationContext
        Schermata.FILI.execute { synchronized(this) { cartella(app).listFiles()?.forEach { if (it.name != "chiave") it.delete() }; peso = -1 } }
    }
}
