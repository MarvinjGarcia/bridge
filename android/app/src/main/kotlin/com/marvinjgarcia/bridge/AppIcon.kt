package com.marvinjgarcia.bridge

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.util.Base64
import android.util.Log
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** The icon of an app, small and ready to travel. Its name changes when the picture does. */
class AppIcon private constructor(val id: String, val png: String) {
    companion object {
        /** In pixels. A notification of the Mac shows it smaller, even on its sharpest screen. */
        private const val SIDE = 96

        /** In bytes, the most the Mac takes. A drawing of this size is far from it; a photograph is not. */
        private const val LIMIT = 65_536

        /** The icon as the launcher draws it, or null if Android does not give one. */
        fun picture(context: Context, packageName: String, side: Int = SIDE): Bitmap? = try {
            val icon = context.packageManager.getApplicationIcon(packageName)
            val picture = createBitmap(side, side)
            val canvas = Canvas(picture)
            if (icon is AdaptiveIconDrawable) {
                // These come as a full square, and each launcher cuts them in its own shape.
                val corner = side * 0.24f
                canvas.clipPath(Path().apply { addRoundRect(0f, 0f, side.toFloat(), side.toFloat(), corner, corner, Path.Direction.CW) })
            }
            icon.setBounds(0, 0, side, side)
            icon.draw(canvas)
            picture
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (e: RuntimeException) {
            Log.w(BridgeController.TAG, "Could not draw the icon of an app", e)
            null
        }

        fun of(context: Context, packageName: String): AppIcon? {
            val picture = picture(context, packageName) ?: return null
            val bytes = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            if (bytes.size > LIMIT) return null
            return AppIcon(Names.of(bytes), Base64.encodeToString(bytes, Base64.NO_WRAP))
        }
    }
}

/** Short names for things that travel: the same thing always gets the same one. */
object Names {
    fun of(text: String) = of(text.toByteArray())

    fun of(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString("") { "%02x".format(it) }
}
