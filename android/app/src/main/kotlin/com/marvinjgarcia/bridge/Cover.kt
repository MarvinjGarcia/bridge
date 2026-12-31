package com.marvinjgarcia.bridge

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

/** The cover of what is playing, small and ready to travel. Its name changes when the picture does. */
class Cover private constructor(val id: String, val jpeg: String) {
    companion object {
        /** In pixels. The Mac shows it much smaller, even on its sharpest screen. */
        private const val SIDE = 192
        private const val QUALITY = 82

        /** Null if the app that plays gave a picture that cannot be used. */
        fun of(picture: Bitmap): Cover? = try {
            // Android cannot draw on its own what lives in the memory of the screen.
            val readable = if (picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
            val scale = SIDE.toFloat() / max(readable.width, readable.height)
            val small = if (scale >= 1) readable else Bitmap.createScaledBitmap(
                readable,
                (readable.width * scale).roundToInt().coerceAtLeast(1),
                (readable.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
            val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }.toByteArray()
            val name = MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString("") { "%02x".format(it) }
            Cover(name, Base64.encodeToString(bytes, Base64.NO_WRAP))
        } catch (e: RuntimeException) {
            Log.w(BridgeController.TAG, "Could not use the cover", e)
            null
        }
    }
}
