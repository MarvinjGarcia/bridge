package com.marvinjgarcia.bridge

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.PersistableBundle
import android.os.PowerManager
import android.util.Log
import androidx.core.content.FileProvider
import com.marvinjgarcia.bridge.core.MacLink
import com.marvinjgarcia.bridge.core.Message
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Takes texts and images from the clipboard of one device to the other. */
class Clips(private val context: Context, private val controller: BridgeController) {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val oneAtATime = Mutex()

    @Volatile
    private var answer = CompletableDeferred<Unit>()

    /** The last image the Mac offered. A text or another image that comes later takes its place. */
    @Volatile
    private var awaited: String? = null

    /** Puts in the clipboard a text from the Mac. Android allows it even if the app is not in front. */
    fun copy(clip: Message.Clip) {
        if (!clip.fits) return
        awaited = null
        val data = ClipData.newPlainText(null, clip.text)
        if (clip.sensitive) data.description.extras = PersistableBundle().apply { putBoolean(SENSITIVE, true) }
        try {
            clipboard.setPrimaryClip(data)
            controller.crossed(Traffic.TO_PHONE)
        } catch (e: RuntimeException) {
            Log.w(BridgeController.TAG, "Android did not take the text", e)
        }
    }

    /** The Mac already has the last text in its clipboard. */
    fun copiedByMac() {
        answer.complete(Unit)
    }

    /**
     * Goes for an image that was copied on the Mac and leaves it ready to paste. It stays in a file of
     * this app, which Android lends to the app where the user pastes.
     */
    suspend fun receive(offer: Message.ClipOffer) {
        if (offer.bytes !in 1..PICTURE_LIMIT) return
        awaited = offer.id
        // Each one is whole in memory while it arrives, so they come one at a time, and only the
        // last one that was offered.
        val picture = oneAtATime.withLock {
            if (awaited == offer.id) onLink { it.pullPicture(offer, PICTURE_LIMIT) } else null
        } ?: return
        val type = typeOf(picture)
        if (type == null) {
            Log.w(BridgeController.TAG, "What the Mac sent is not an image")
            return
        }
        withContext(Dispatchers.IO) {
            try {
                // Something else was copied on the Mac while this one was on its way.
                if (awaited != offer.id) return@withContext
                val folder = File(context.cacheDir, FOLDER).apply { mkdirs() }
                // A new name each time, or the app that pastes could show the one from before.
                val file = File(folder, "${UUID.randomUUID()}.${if (type == PNG) "png" else "jpg"}")
                file.writeBytes(picture)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.clipboard", file)
                clipboard.setPrimaryClip(ClipData(ClipDescription(null, arrayOf(type)), ClipData.Item(uri)))
                folder.listFiles()?.filter { it != file }?.forEach(File::delete)
                controller.crossed(Traffic.TO_PHONE)
            } catch (e: IOException) {
                Log.w(BridgeController.TAG, "Could not keep the image", e)
            } catch (e: RuntimeException) {
                Log.w(BridgeController.TAG, "Android did not take the image", e)
            }
        }
    }

    /** Sends what is copied on this phone. Android lets an app read it only while it is in front. */
    fun sendCopied() {
        val data = clipboard.primaryClip
        val text = data?.let { (0 until it.itemCount).mapNotNull { i -> it.getItemAt(i).text }.joinToString("\n") }
        if (!text.isNullOrEmpty()) return send(text, sensitive = data.description.extras?.getBoolean(SENSITIVE) == true)
        val picture = data?.let(::pictureIn)
        if (picture == null) {
            // The kinds, never the content: enough to know why there was nothing to send.
            val kinds = data?.description?.let { d -> (0 until d.mimeTypeCount).map(d::getMimeType) }
            Log.i(BridgeController.TAG, "Nothing to send to the Mac. Copied: ${kinds ?: "nothing"}")
            return context.toast(R.string.nothing_copied)
        }
        sendPicture(picture)
    }

    /** The image of what is copied, if it is one. Apps copy them as an address that only they can open. */
    private fun pictureIn(data: ClipData): Uri? {
        val uri = (0 until data.itemCount).firstNotNullOfOrNull { data.getItemAt(it).uri } ?: return null
        val isImage = data.description.hasMimeType("image/*") ||
            runCatching { context.contentResolver.getType(uri) }.getOrNull()?.startsWith("image/") == true
        return uri.takeIf { isImage }
    }

    /**
     * Leaves in the clipboard of the Mac something that was shared with it, if it is an image. It
     * already went as a file, so this says something only when it works.
     */
    suspend fun copyShared(uri: Uri) {
        val isImage = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.startsWith("image/") == true
        if (!isImage) return
        val picture = withContext(Dispatchers.IO) { read(uri) }?.takeIf { it.size <= PICTURE_LIMIT } ?: return
        val id = UUID.randomUUID().toString()
        if (oneAtATime.withLock { onLink { it.pushPicture(id, picture) } } == null) return
        controller.crossed(Traffic.TO_MAC)
        withContext(Dispatchers.Main) { context.toast(R.string.ready_to_paste_on_mac) }
    }

    /** Puts an image in the clipboard of the Mac and says how it went. */
    private fun sendPicture(uri: Uri) {
        if (context.requireMac() == null) return
        controller.scope.launch {
            // First of all, while Android still lets this app open it.
            val picture = withContext(Dispatchers.IO) { read(uri) }
            val result = when {
                picture == null -> R.string.picture_unreadable
                picture.size > PICTURE_LIMIT -> R.string.picture_too_large
                else -> {
                    if (controller.route.value == null) withContext(Dispatchers.Main) { context.toast(R.string.transfer_waiting) }
                    val id = UUID.randomUUID().toString()
                    val copied = oneAtATime.withLock { onLink { it.pushPicture(id, picture) } } != null
                    if (copied) controller.crossed(Traffic.TO_MAC)
                    if (copied) R.string.copied_on_mac else R.string.failed_unreachable
                }
            }
            withContext(Dispatchers.Main) { context.toast(result) }
        }
    }

    /**
     * The image as it travels: a PNG or a JPEG. Any other kind becomes a PNG. Null if it cannot be
     * read, and more than the limit if it is too large.
     */
    private fun read(uri: Uri): ByteArray? = try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val all = ByteArrayOutputStream()
            val piece = ByteArray(65_536)
            while (all.size() <= PICTURE_LIMIT) {
                val length = input.read(piece)
                if (length < 0) break
                all.write(piece, 0, length)
            }
            all.toByteArray()
        }
        when {
            bytes == null || bytes.size > PICTURE_LIMIT || typeOf(bytes) != null -> bytes
            else -> convert(bytes)
        }
    } catch (e: IOException) {
        // Only the kind of problem: its text may carry the address of a file of another app.
        Log.w(BridgeController.TAG, "Could not read the copied image: ${e.javaClass.simpleName}")
        null
    } catch (e: RuntimeException) {
        // The app that copied it decides who can open it, and can fail in any way.
        // Only the kind of problem: its text may carry the address of a file of another app.
        Log.w(BridgeController.TAG, "Could not read the copied image: ${e.javaClass.simpleName}")
        null
    }

    private fun convert(bytes: ByteArray): ByteArray? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 0 || size.outHeight <= 0 || size.outWidth.toLong() * size.outHeight > LARGEST_TO_CONVERT) return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** By how it starts, and only if Android can open it: nothing else goes to the clipboard. */
    private fun typeOf(picture: ByteArray): String? {
        val type = when {
            picture.startsWith(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> PNG
            picture.startsWith(0xFF, 0xD8, 0xFF) -> JPEG
            else -> return null
        }
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(picture, 0, picture.size, size)
        return type.takeIf { size.outWidth > 0 && size.outHeight > 0 && size.outMimeType == type }
    }

    private fun ByteArray.startsWith(vararg start: Int) =
        size >= start.size && start.indices.all { this[it] == start[it].toByte() }

    /**
     * Does something in a connection of its own, which is closed if it takes too long. Null if the
     * Mac could not be reached or it did not work out.
     */
    private suspend fun <T : Any> onLink(work: (MacLink) -> T): T? {
        val lock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bridge:clipboard")
        lock.acquire(PICTURE_TIME.inWholeMilliseconds)
        return try {
            val route = controller.reachMac() ?: return null
            withContext(Dispatchers.IO) {
                MacLink.open(route.mac.endpoint, route.mac.fingerprint, PhoneIdentityStore.get(), route.sockets).use { link ->
                    coroutineScope {
                        val limit = launch {
                            delay(PICTURE_TIME)
                            link.close()
                        }
                        try {
                            work(link)
                        } finally {
                            limit.cancel()
                        }
                    }
                }
            }
        } catch (e: IOException) {
            Log.i(BridgeController.TAG, "The image did not arrive: ${e.message}")
            null
        } catch (e: GeneralSecurityException) {
            Log.e(BridgeController.TAG, "Could not use the key of this phone", e)
            null
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    /** Puts a text in the clipboard of the Mac and says how it went. */
    fun send(text: String, sensitive: Boolean = false) {
        if (context.requireMac() == null) return
        val clip = Message.Clip(text, sensitive)
        if (!clip.fits) return context.toast(R.string.clip_too_long)
        controller.scope.launch {
            if (controller.route.value == null) withContext(Dispatchers.Main) { context.toast(R.string.transfer_waiting) }
            val copied = oneAtATime.withLock { deliver(clip) }
            if (copied) controller.crossed(Traffic.TO_MAC)
            withContext(Dispatchers.Main) {
                context.toast(if (copied) R.string.copied_on_mac else R.string.failed_unreachable)
            }
        }
    }

    private suspend fun deliver(clip: Message.Clip): Boolean {
        controller.reachMac() ?: return false
        answer = CompletableDeferred()
        withContext(Dispatchers.IO) { controller.tell(clip) }
        return withTimeoutOrNull(ANSWER_LIMIT) { answer.await() } != null
    }

    private companion object {
        /** The value of ClipDescription.EXTRA_IS_SENSITIVE, which older versions ignore. */
        const val SENSITIVE = "android.content.extra.IS_SENSITIVE"
        val ANSWER_LIMIT = 5.seconds

        /** In bytes, the same as on the Mac. A picture of the whole screen takes much less. */
        const val PICTURE_LIMIT = 33_554_432
        val PICTURE_TIME = 2.minutes

        /** In pixels. Opening a larger one to make a PNG of it would not fit in memory. */
        const val LARGEST_TO_CONVERT = 40_000_000L
        const val PNG = "image/png"
        const val JPEG = "image/jpeg"

        /** Inside the cache of the app. See `res/xml/clipboard_paths.xml`. */
        const val FOLDER = "clipboard"
    }
}
