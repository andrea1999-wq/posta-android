package it.posta.app

import java.io.*
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.*
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted files in a folder (AES-256-GCM), each with a name that says nothing. What belongs to the same thing (a message,
 * its attachments) starts with the same letters, so it goes away together. Nothing of Android in here: it is tested on the PC too.
 */
internal class Cassa(val dir: File, chiave: ByteArray) {
    private fun mac(k: ByteArray, s: String) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); doFinal(s.toByteArray()) }
    private val dati = SecretKeySpec(mac(chiave, "dati"), "AES"); private val nomi = mac(chiave, "nomi")
    private val caso = SecureRandom()
    /** After emptying it, whoever was still writing writes nothing any more. */
    private var chiusa = false
    init { dir.mkdirs() }

    private fun gruppo(g: String) = mac(nomi, "g$g").take(12).joinToString("") { "%02x".format(it) }
    private fun file(g: String, n: String) = File(dir, gruppo(g) + "-" + mac(nomi, "n$n").take(12).joinToString("") { "%02x".format(it) })

    fun metti(g: String, n: String, b: ByteArray) {
        val f = file(g, n)
        val chiaro = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
        val iv = ByteArray(12).also(caso::nextBytes)
        // Tied to its name: one file cannot pass for another.
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, dati, GCMParameterSpec(128, iv)); updateAAD(f.name.toByteArray()) }
        val chiuso = c.doFinal(chiaro)
        synchronized(this) {
            if (chiusa) return
            val t = File(dir, f.name + ".tmp")
            try { t.outputStream().use { it.write(iv); it.write(chiuso) }; if (!t.renameTo(f)) throw IOException("non si scrive ${f.name}") } finally { t.delete() }
        }
    }
    /** Null if it isn't there, or can't be read any more. */
    fun prendi(g: String, n: String): ByteArray? {
        val f = file(g, n)
        val b = try { synchronized(this) { if (chiusa) return null; f.readBytes() } } catch (e: IOException) { return null }
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, dati, GCMParameterSpec(128, b, 0, 12)); updateAAD(f.name.toByteArray()) }
            GZIPInputStream(c.doFinal(b, 12, b.size - 12).inputStream()).use { it.readBytes() }
        } catch (e: GeneralSecurityException) { f.delete(); null } catch (e: IOException) { f.delete(); null } catch (e: IllegalArgumentException) { f.delete(); null }
    }
    fun ha(g: String, n: String) = file(g, n).exists()
    /** Everything that starts alike. */
    fun togli(gruppi: Collection<String>) { if (gruppi.isEmpty()) return; val q = gruppi.mapTo(HashSet(), ::gruppo); synchronized(this) { dir.listFiles()?.forEach { if (it.name.substringBefore('-') in q) it.delete() } } }
    /** Away what nobody wrote again since then, except these. */
    fun sfoltisci(prima: Long, tieni: Collection<String>) { val q = tieni.mapTo(HashSet(), ::gruppo); synchronized(this) { dir.listFiles()?.forEach { if (it.lastModified() < prima && it.name.substringBefore('-') !in q) it.delete() } } }
    val peso: Long get() = dir.listFiles()?.sumOf { it.length() } ?: 0
    fun svuota() = synchronized(this) { chiusa = true; dir.deleteRecursively() }
}
