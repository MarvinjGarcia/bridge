package com.marvinjgarcia.bridge

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.marvinjgarcia.bridge.core.Endpoint
import com.marvinjgarcia.bridge.core.MacLink
import com.marvinjgarcia.bridge.core.Message
import com.marvinjgarcia.bridge.core.PairingCode
import com.marvinjgarcia.bridge.core.RefusedException
import java.io.IOException
import java.security.GeneralSecurityException
import javax.net.SocketFactory
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class BridgeState(
    val mac: PairedMac? = null,
    val connected: Boolean = false,
    val pairing: Boolean = false,
    val problem: Problem? = null,
) {
    enum class Problem { NOT_A_CODE, NEWER_VERSION, EXPIRED, UNREACHABLE, FORGOTTEN }
}

/** Which way something crossed from one device to the other. */
enum class Traffic { TO_MAC, TO_PHONE }

/** How to reach the Mac while the session is open. */
class Route(val mac: PairedMac, val sockets: SocketFactory)

/** Knows which Mac is paired and what the screen has to show. */
class BridgeController(private val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val ringer = Ringer(context, scope)
    val files = FileTransfers(context, this)
    val clips = Clips(context, this)
    val links = Links(context, this)
    val access = NotificationAccess(context)
    val codes by lazy { Codes(context, this) }
    val music by lazy { Music(context, this) }
    val relay by lazy { Relay(context, this) }

    private val store = MacStore(context)
    private val finder = MacFinder(context)
    private val _state = MutableStateFlow(BridgeState(mac = store.load()))
    val state: StateFlow<BridgeState> = _state.asStateFlow()

    private val _route = MutableStateFlow<Route?>(null)
    val route: StateFlow<Route?> = _route.asStateFlow()

    private val _traffic = MutableSharedFlow<Traffic>(extraBufferCapacity = 16)

    /** Each thing that crosses, so the screen can draw it. Nobody waits for it. */
    val traffic: SharedFlow<Traffic> = _traffic.asSharedFlow()

    /** The open session, if there is one. */
    @Volatile
    private var link: MacLink? = null

    /** The name the user gave to this phone. */
    val phoneName: String
        get() = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL

    fun pair(text: String) {
        val code = when (val result = PairingCode.parse(text)) {
            is PairingCode.Result.Valid -> result.code
            PairingCode.Result.NotACode -> return report(BridgeState.Problem.NOT_A_CODE)
            PairingCode.Result.NewerVersion -> return report(BridgeState.Problem.NEWER_VERSION)
        }
        if (_state.value.pairing || _state.value.mac != null) return
        _state.update { it.copy(pairing = true, problem = null) }
        scope.launch(Dispatchers.IO) {
            val problem = tryToPair(code)
            _state.update { it.copy(mac = store.load(), pairing = false, problem = problem) }
            if (problem == null) BridgeService.start(context)
        }
    }

    private suspend fun tryToPair(code: PairingCode): BridgeState.Problem? {
        val problem = tryToPair(code, code.endpoints)
        if (problem != BridgeState.Problem.UNREACHABLE) return problem
        // The network may have given the Mac another address after it drew the code.
        return tryToPair(code, finder.find(code.fingerprint.shortId) - code.endpoints.toSet())
    }

    private fun tryToPair(code: PairingCode, endpoints: List<Endpoint>): BridgeState.Problem? {
        for (endpoint in endpoints) {
            try {
                val name = MacLink.open(endpoint, code.fingerprint, PhoneIdentityStore.get()).use {
                    it.pair(code.secret, phoneName)
                }
                store.save(PairedMac(name, code.fingerprint, endpoint))
                return null
            } catch (e: RefusedException) {
                Log.w(TAG, "Pairing refused", e)
                return BridgeState.Problem.EXPIRED
            } catch (e: IOException) {
                Log.w(TAG, "Could not pair through $endpoint", e)
            } catch (e: GeneralSecurityException) {
                Log.e(TAG, "Could not use the key of this phone", e)
            }
        }
        return BridgeState.Problem.UNREACHABLE
    }

    fun unpair() {
        scope.launch(Dispatchers.IO) {
            // First the goodbye: forgetting the Mac closes the connection.
            tell(Message.Unpair)
            forget(null)
        }
    }

    /** Usually it is already connected. If not, it tries now instead of waiting for its turn. */
    suspend fun reachMac(): Route? {
        route.value?.let { return it }
        BridgeService.start(context)
        Wakeups.retryNow(context)
        return withTimeoutOrNull(CONNECT_LIMIT) { route.filterNotNull().first() }
    }

    /** Sends a message if there is a session. It blocks. */
    fun tell(message: Message) {
        try {
            link?.send(message)
        } catch (e: IOException) {
            Log.w(TAG, "The Mac did not hear $message", e)
        }
    }

    fun crossed(direction: Traffic) {
        _traffic.tryEmit(direction)
    }

    /** The Mac no longer wants this phone. */
    fun forgottenByMac() = forget(BridgeState.Problem.FORGOTTEN)

    fun connected(link: MacLink, mac: PairedMac, sockets: SocketFactory) {
        this.link = link
        _route.value = Route(mac, sockets)
        store.save(mac)
        _state.update { it.copy(mac = mac, connected = true, problem = null) }
    }

    fun disconnected(link: MacLink) {
        if (this.link !== link) return
        this.link = null
        _route.value = null
        // The sound goes on: whoever closed the Mac may be on the way to find the phone.
        _state.update { it.copy(connected = false) }
    }

    private fun forget(problem: BridgeState.Problem?) {
        link = null
        _route.value = null
        files.cancelAll()
        ringer.stop()
        codes.turnOff()
        music.turnOff()
        relay.turnOff()
        store.clear()
        _state.update { BridgeState(problem = problem) }
    }

    private fun report(problem: BridgeState.Problem) = _state.update { it.copy(problem = problem) }

    companion object {
        const val TAG = "Bridge"
        private val CONNECT_LIMIT = 15.seconds
    }
}
