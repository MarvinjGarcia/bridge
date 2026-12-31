package com.marvinjgarcia.bridge

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.marvinjgarcia.bridge.core.Backoff
import com.marvinjgarcia.bridge.core.Doorbell
import com.marvinjgarcia.bridge.core.Endpoint
import com.marvinjgarcia.bridge.core.MacLink
import com.marvinjgarcia.bridge.core.Message
import com.marvinjgarcia.bridge.core.RefusedException
import java.io.IOException
import java.security.GeneralSecurityException
import javax.net.SocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps this phone connected to its Mac for as long as they are paired. */
class MacConnection(private val context: Context, private val controller: BridgeController) {
    private val finder = MacFinder(context)
    private val power = context.getSystemService(PowerManager::class.java)

    /** When it last tested a connection because of a knock. */
    @Volatile
    private var lastTest = 0L

    /** Runs until it is cancelled or there is no paired Mac. Everything here may block, even closing. */
    suspend fun stayConnected() = withContext(Dispatchers.IO) {
        val backoff = Backoff()
        Wakeups(context).use { wakeups ->
            openDoor().use { door ->
                if (door != null) launch { door.listen { knocked(wakeups) } }
                while (true) {
                    val mac = controller.state.value.mac ?: break
                    val link = awake { connect(mac, wakeups) }
                    if (link != null) {
                        backoff.reset()
                        converse(link, wakeups, door)
                    }
                    if (wakeups.wait(backoff.next())) backoff.reset()
                }
            }
        }
    }

    /** Without a door everything works, only that the phone finds out later that the Mac is back. */
    private fun openDoor(): Doorbell? = try {
        Doorbell().also { Log.i(BridgeController.TAG, "The Mac can knock at port ${it.port}") }
    } catch (e: IOException) {
        Log.w(BridgeController.TAG, "Could not open a door for the Mac", e)
        null
    }

    /**
     * The Mac says it is there. If this phone was waiting, it tries now. If it believes it is
     * connected, the Mac does not, so it says something: a connection that died answers with an error.
     */
    private fun knocked(wakeups: Wakeups): Boolean {
        if (controller.route.value == null) {
            wakeups.now()
            return true
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastTest > TEST_EVERY_MS) {
            lastTest = now
            controller.tell(Message.Pong)
        }
        return false
    }

    private suspend fun connect(mac: PairedMac, wakeups: Wakeups): MacLink? {
        open(mac, mac.endpoint, wakeups)?.let { return it }
        for (endpoint in finder.find(mac.fingerprint.shortId)) {
            if (endpoint != mac.endpoint) open(mac, endpoint, wakeups)?.let { return it }
        }
        return null
    }

    private fun open(mac: PairedMac, endpoint: Endpoint, wakeups: Wakeups): MacLink? {
        var link: MacLink? = null
        try {
            val sockets = wakeups.wifi.value?.socketFactory ?: SocketFactory.getDefault()
            link = MacLink.open(endpoint, mac.fingerprint, PhoneIdentityStore.get(), sockets)
            val name = link.greet(controller.phoneName)
            controller.connected(link, mac.copy(name = name, endpoint = endpoint), sockets)
            return link
        } catch (e: RefusedException) {
            Log.w(BridgeController.TAG, "The Mac refused this phone", e)
            if (e.code == "not_paired") controller.forgottenByMac()
        } catch (e: IOException) {
            Log.i(BridgeController.TAG, "The Mac is not at $endpoint: ${e.message}")
        } catch (e: GeneralSecurityException) {
            Log.e(BridgeController.TAG, "Could not use the key of this phone", e)
        }
        link?.close()
        return null
    }

    /** Reports what changes here and does what the Mac asks, until one of the two leaves. */
    private suspend fun converse(link: MacLink, wakeups: Wakeups, door: Doorbell?) = try {
        coroutineScope {
            // When the Wi-Fi goes away Android may leave the connection open, waiting for nothing.
            val watcher = launch {
                // Just after starting, Android has not said yet which one is the network.
                val network = wakeups.wifi.filterNotNull().first()
                wakeups.wifi.first { it != network }
                link.close()
            }
            // Reading blocks and does not notice a cancellation. Closing the connection wakes it up.
            val closer = launch {
                try {
                    awaitCancellation()
                } finally {
                    link.close()
                }
            }
            val reports = launch {
                door?.let { link.send(Message.Knock(it.port, it.newToken())) }
                controller.relay.sessionStarted()
                merge(
                    context.batteryChanges(),
                    controller.ringer.ringing.map(Message::RingState),
                    controller.music.changes(),
                ).collect(link::send)
            }
            while (true) if (!obey(link.receive(), link)) break
            watcher.cancel()
            reports.cancel()
            closer.cancel()
        }
    } catch (e: IOException) {
        Log.i(BridgeController.TAG, "Disconnected: ${e.message}")
    } finally {
        link.close()
        controller.disconnected(link)
    }

    /** Returns false when the session is over. */
    private fun obey(message: Message, link: MacLink): Boolean {
        when (message) {
            Message.Ring -> controller.ringer.start()
            Message.StopRing -> controller.ringer.stop()
            Message.Ping -> link.send(Message.Pong)
            is Message.Offer -> controller.scope.launch { controller.files.receive(message) }
            is Message.Clip -> controller.clips.copy(message)
            is Message.ClipOffer -> controller.scope.launch { controller.clips.receive(message) }
            Message.Copied -> controller.clips.copiedByMac()
            is Message.Open -> controller.links.fromMac(message)
            Message.Opened -> controller.links.openedByMac()
            is Message.Announcing -> controller.codes.announcedByMac(message)
            Message.Play, Message.Pause, Message.Next, Message.Previous -> controller.music.press(message)
            is Message.Reply -> controller.relay.reply(message)
            is Message.Cancel -> controller.files.endedByMac(message.id, message.reason)
            Message.Unpair -> {
                controller.forgottenByMac()
                return false
            }
            else -> Unit
        }
        return true
    }

    private companion object {
        const val TEST_EVERY_MS = 30_000L
    }

    /** Keeps the processor on during an attempt, which may start while the phone sleeps. */
    private suspend fun <T> awake(block: suspend () -> T): T {
        val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bridge:connect")
        lock.acquire(30_000)
        try {
            return block()
        } finally {
            if (lock.isHeld) lock.release()
        }
    }
}
