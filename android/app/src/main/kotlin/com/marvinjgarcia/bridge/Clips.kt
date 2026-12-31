package com.marvinjgarcia.bridge

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.util.Log
import com.marvinjgarcia.bridge.core.Message
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Takes texts from the clipboard of one device to the other. */
class Clips(private val context: Context, private val controller: BridgeController) {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val oneAtATime = Mutex()

    @Volatile
    private var answer = CompletableDeferred<Unit>()

    /** Puts in the clipboard a text from the Mac. Android allows it even if the app is not in front. */
    fun copy(clip: Message.Clip) {
        if (!clip.fits) return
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

    /** Sends what is copied on this phone. Android lets an app read it only while it is in front. */
    fun sendCopied() {
        val data = clipboard.primaryClip
        val text = data?.let { (0 until it.itemCount).mapNotNull { i -> it.getItemAt(i).text }.joinToString("\n") }
        if (text.isNullOrEmpty()) return context.toast(R.string.nothing_copied)
        send(text, sensitive = data.description.extras?.getBoolean(SENSITIVE) == true)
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
    }
}
