package it.posta.app

import java.security.*
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Aggiornamento annunciato da una release. Niente di Android qui dentro: si prova anche sul PC. */
internal class Pacchetto(val versione: String?, val file: String?, val sha256: String?, val misura: Long) {
    fun buono(attuale: String) = numero(attuale) >= 0 && numero(versione) > numero(attuale) && file != null && file.matches(Regex("[A-Za-z0-9._-]{1,99}")) &&
        sha256 != null && sha256.matches(Regex("[0-9a-f]{64}")) && misura > 0 && misura < (100L shl 20)

    companion object {
        /** Prima riga: firma. Il resto è l'avviso, che si legge solo se la firma è giusta. */
        fun verificato(b: ByteArray, chiave: String): String? {
            val n = b.indexOf('\n'.code.toByte())
            if (n < 0) return null
            return try {
                val s = Signature.getInstance("SHA256withECDSA")
                s.initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(chiave))))
                s.update(b, n + 1, b.size - n - 1)
                if (s.verify(Base64.getDecoder().decode(String(b, 0, n, Charsets.US_ASCII)))) String(b, n + 1, b.size - n - 1, Charsets.UTF_8) else null
            } catch (e: GeneralSecurityException) { null } catch (e: IllegalArgumentException) { null }
        }
        /** "1.2" o "1.2.3" -> numero confrontabile, -1 se non è una versione. */
        fun numero(v: String?): Long = if (v == null || !v.matches(Regex("\\d{1,4}\\.\\d{1,4}(\\.\\d{1,4})?"))) -1 else (v.split(".") + "0").take(3).fold(0L) { n, x -> n * 10000 + x.toInt() }
    }
}
