package com.marvinjgarcia.bridge

import android.content.Context
import com.marvinjgarcia.bridge.core.Message
import com.marvinjgarcia.bridge.core.WebLink
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Opens on one device a web page that is on the other. */
class Links(private val context: Context, private val controller: BridgeController) {
    private val notifications by lazy { Notifications(context) }
    private val oneAtATime = Mutex()

    @Volatile
    private var answer = CompletableDeferred<Boolean>()

    /** Opens a page in the browser of the Mac and says how it went. */
    fun openOnMac(address: String) {
        if (context.requireMac() == null) return
        controller.scope.launch {
            if (controller.route.value == null) withContext(Dispatchers.Main) { context.toast(R.string.transfer_waiting) }
            val later = oneAtATime.withLock { deliver(Message.Open(address)) }
            if (later != null) controller.crossed(Traffic.TO_MAC)
            withContext(Dispatchers.Main) {
                context.toast(
                    when (later) {
                        null -> R.string.failed_unreachable
                        true -> R.string.link_waits_on_mac
                        false -> R.string.opened_on_mac
                    }
                )
            }
        }
    }

    /** The Mac already has the last page open, or keeps it for later because it is locked. */
    fun openedByMac(later: Boolean) {
        answer.complete(later)
    }

    /**
     * A page that the Mac sends. Android does not let an app that is not in front open a screen, so
     * it becomes a notification that opens the page when it is touched. It also shows where the
     * page is before anything opens.
     */
    fun fromMac(message: Message.Open) {
        val address = WebLink.parse(message.url) ?: return
        notifications.show(Notifications.LINK, notifications.link(address), tag = address)
        controller.crossed(Traffic.TO_PHONE)
    }

    /** Returns null if the Mac did not take it, and otherwise whether it keeps it for later. */
    private suspend fun deliver(page: Message.Open): Boolean? {
        controller.reachMac() ?: return null
        answer = CompletableDeferred()
        withContext(Dispatchers.IO) { controller.tell(page) }
        return withTimeoutOrNull(ANSWER_LIMIT) { answer.await() }
    }

    private companion object {
        val ANSWER_LIMIT = 5.seconds
    }
}
