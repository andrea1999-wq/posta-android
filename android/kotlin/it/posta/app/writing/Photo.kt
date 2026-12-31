package it.posta.app

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.util.Base64

/** A picture of the phone, ready to go in the text. */
internal object Photo {
    private val WEB = setOf("image/png", "image/gif", "image/webp", "image/jpeg")

    private fun kind(b: ByteArray) =
        BitmapFactory.Options()
            .apply { inJustDecodeBounds = true }
            .also { BitmapFactory.decodeByteArray(b, 0, b.size, it) }
            .outMimeType

    /**
     * As a `data:` address; the kinds only phones know (HEIC) become JPEG. Null if it can't be read. To call away from
     * the screen.
     */
    fun read(c: Context, u: Uri): String? =
        try {
            c.contentResolver.openInputStream(u)?.use { it.readBytes() }?.let(::address)
        } catch (e: java.io.IOException) {
            null
        }

    fun address(whole: ByteArray): String? {
        var b = whole
        var kind = kind(b) ?: return null
        if (kind !in WEB) {
            val m = BitmapFactory.decodeByteArray(b, 0, b.size) ?: return null
            b = java.io.ByteArrayOutputStream().also { m.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
            kind = "image/jpeg"
        }
        return "data:$kind;base64," + Base64.encodeToString(b, Base64.NO_WRAP)
    }
}
