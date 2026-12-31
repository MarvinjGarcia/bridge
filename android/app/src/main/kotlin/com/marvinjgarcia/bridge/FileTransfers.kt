package com.marvinjgarcia.bridge

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.marvinjgarcia.bridge.core.MacLink
import com.marvinjgarcia.bridge.core.Message
import com.marvinjgarcia.bridge.core.RefusedException
import com.marvinjgarcia.bridge.core.TransferException
import com.marvinjgarcia.bridge.core.TransferException.Reason
import com.marvinjgarcia.bridge.core.TransferListener
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One or more files on their way to or from the Mac. */
data class Transfer(
    val id: String,
    val incoming: Boolean,
    val count: Int,
    /** Null when it is not known. */
    val bytes: Long?,
    /** The file on its way now. */
    val name: String = "",
    val moved: Long = 0,
    val state: State = State.WAITING,
    /** Where the files that arrived are. */
    val saved: List<Uri> = emptyList(),
) {
    enum class State { WAITING, MOVING, DONE, CANCELLED, UNREACHABLE, INTERRUPTED, NO_SPACE, CANNOT_READ, CANNOT_SAVE }

    val active get() = state == State.WAITING || state == State.MOVING
    val failed get() = !active && state != State.DONE && state != State.CANCELLED

    /** From 0 to 1, or null if there is no way to know. */
    val progress get() = bytes?.takeIf { it > 0 }?.let { (moved.toFloat() / it).coerceAtMost(1f) }
}

/** Moves files in connections of their own, so the session keeps answering in the meantime. */
class FileTransfers(private val context: Context, private val controller: BridgeController) {
    private val _transfers = MutableStateFlow<List<Transfer>>(emptyList())

    /** The ones in progress and the last one that finished. */
    val transfers: StateFlow<List<Transfer>> = _transfers.asStateFlow()

    private val _finished = MutableSharedFlow<Transfer>(extraBufferCapacity = 64)
    val finished: SharedFlow<Transfer> = _finished.asSharedFlow()

    private val downloads = Downloads(context)
    private val links = ConcurrentHashMap<String, MacLink>()

    /** Sends the files and returns when it is over, for better or worse: whether they arrived. */
    suspend fun send(uris: List<Uri>): Boolean = withContext(Dispatchers.IO) {
        val files = uris.map { context.contentResolver.describe(it) }
        val sizes = files.mapNotNull { it.size }
        val transfer = Transfer(
            id = UUID.randomUUID().toString(),
            incoming = false,
            count = files.size,
            bytes = sizes.sum().takeIf { sizes.size == files.size },
            name = files.first().name,
        )
        _transfers.update { it + transfer }
        carry(transfer.id) { link, listener -> link.push(transfer.id, files, listener) }
        transfers.value.any { it.id == transfer.id && it.state == Transfer.State.DONE }
    }

    /** Goes for the files that the Mac offers. */
    suspend fun receive(offer: Message.Offer) = withContext(Dispatchers.IO) {
        val bytes = offer.bytes ?: 0
        if (offer.count !in 1..COUNT_LIMIT || bytes < 0 || transfers.value.any { it.id == offer.id }) return@withContext
        // Each one holds a connection and the phone awake, so a Mac cannot start as many as it likes.
        if (transfers.value.count { it.incoming && it.active } >= INCOMING_LIMIT) {
            controller.tell(Message.Cancel(offer.id))
            return@withContext
        }
        _transfers.update { it + Transfer(offer.id, incoming = true, offer.count, offer.bytes) }
        if (!downloads.hasRoom(bytes)) {
            controller.tell(Message.Cancel(offer.id, Reason.NO_SPACE.code))
            finish(offer.id, Transfer.State.NO_SPACE)
            return@withContext
        }
        // Each folder that comes gets a name that is free, the same one for all its files.
        val folders = mutableMapOf<String, String>()
        carry(offer.id) { link, listener ->
            link.pull(offer, listener) { name, folder ->
                val place = folder?.let {
                    val first = it.substringBefore('/')
                    folders.getOrPut(first) { downloads.newFolder(first) } + it.removePrefix(first)
                }
                downloads.create(name, place) { uri -> change(offer.id) { it.copy(saved = it.saved + uri) } }
            }
        }
    }

    fun cancel(id: String) {
        controller.scope.launch(Dispatchers.IO) {
            // First the reason, so that the Mac does not see just a cut.
            controller.tell(Message.Cancel(id))
            stop(id, Transfer.State.CANCELLED)
        }
    }

    /** The Mac cancelled, or could not go on. */
    fun endedByMac(id: String, reason: String?) = stop(id, if (reason == null) Transfer.State.CANCELLED else stateOf(reason))

    /** For when there is nobody to tell. */
    fun cancelAll() = transfers.value.filter { it.active }.forEach { stop(it.id, Transfer.State.CANCELLED) }

    /** Takes a finished transfer off the list. */
    fun dismiss(id: String) = _transfers.update { list -> list.filterNot { it.id == id && !it.active } }

    private suspend fun carry(id: String, work: (MacLink, TransferListener) -> Unit) {
        val lock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bridge:files")
        lock.acquire(WAKE_LIMIT_MS)
        try {
            val route = controller.reachMac() ?: return finish(id, Transfer.State.UNREACHABLE)
            MacLink.open(route.mac.endpoint, route.mac.fingerprint, PhoneIdentityStore.get(), route.sockets).use { link ->
                links[id] = link
                if (transfers.value.none { it.id == id && it.active }) return
                change(id) { it.copy(state = Transfer.State.MOVING) }
                withWatchdog(id, link) { work(link, it) }
            }
            finish(id, Transfer.State.DONE)
        } catch (e: TransferException) {
            // Only the reason: what caused it may name a file of another app.
            Log.w(BridgeController.TAG, "Could not go on with the files: ${e.reason.code}")
            finish(id, stateOf(e.reason.code))
        } catch (e: RefusedException) {
            Log.w(BridgeController.TAG, "The Mac refused the files", e)
            finish(id, stateOf(e.code))
        } catch (e: IOException) {
            Log.i(BridgeController.TAG, "The files stopped: ${e.message}")
            // If the Mac had a reason to leave, it says so in the session, which may take a moment.
            delay(500)
            finish(id, Transfer.State.INTERRUPTED)
        } catch (e: GeneralSecurityException) {
            Log.e(BridgeController.TAG, "Could not use the key of this phone", e)
            finish(id, Transfer.State.INTERRUPTED)
        } finally {
            links.remove(id)
            if (lock.isHeld) lock.release()
        }
    }

    /** Runs the work, publishes how it goes and closes the connection if it stops moving. */
    private suspend fun withWatchdog(id: String, link: MacLink, work: (TransferListener) -> Unit) = withContext(Dispatchers.IO) {
        val meter = Meter(id)
        val watchdog = launch {
            while (true) {
                delay(STALL_LIMIT / 4)
                if (SystemClock.elapsedRealtime() - meter.lastMoved > STALL_LIMIT.inWholeMilliseconds) link.close()
            }
        }
        try {
            work(meter)
            meter.flush()
        } catch (e: TransferException) {
            controller.tell(Message.Cancel(id, e.reason.code))
            throw e
        } finally {
            watchdog.cancel()
        }
    }

    private inner class Meter(private val id: String) : TransferListener {
        @Volatile
        var lastMoved = SystemClock.elapsedRealtime()
        private var pending = 0L
        private var lastShown = 0L

        override fun started(name: String) = change(id) { it.copy(name = name) }

        override fun moved(bytes: Int) {
            pending += bytes
            lastMoved = SystemClock.elapsedRealtime()
            if (lastMoved - lastShown > 200) flush()
        }

        fun flush() {
            lastShown = lastMoved
            val bytes = pending
            pending = 0
            change(id) { it.copy(moved = it.moved + bytes) }
        }
    }

    private fun stop(id: String, state: Transfer.State) {
        finish(id, state)
        links[id]?.close()
    }

    private fun finish(id: String, state: Transfer.State) {
        var done: Transfer? = null
        _transfers.update { list ->
            done = list.find { it.id == id && it.active }?.copy(state = state)
            // Of the finished ones, only the last is worth showing.
            done?.let { last -> list.filter { it.active && it.id != id } + last } ?: list
        }
        done?.let(_finished::tryEmit)
    }

    private fun change(id: String, edit: (Transfer) -> Transfer) =
        _transfers.update { list -> list.map { if (it.id == id && it.active) edit(it) else it } }

    private fun stateOf(reason: String) = when (reason) {
        Reason.NO_SPACE.code -> Transfer.State.NO_SPACE
        Reason.CANNOT_READ.code -> Transfer.State.CANNOT_READ
        Reason.CANNOT_SAVE.code -> Transfer.State.CANNOT_SAVE
        else -> Transfer.State.INTERRUPTED
    }

    private companion object {
        const val COUNT_LIMIT = 10_000

        /** As many as the Mac takes from this phone at once. */
        const val INCOMING_LIMIT = 4
        const val WAKE_LIMIT_MS = 3_600_000L
        val STALL_LIMIT = 30.seconds
    }
}
