package com.marvinjgarcia.bridge

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.io.Closeable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** Why a wait ended. The later ones say more, so they win when two arrive together. */
enum class Wake {
    /** The time was up. */
    TIME,

    /** The screen turned on: someone is looking at the phone. */
    SCREEN,

    /** There is a Wi-Fi network that was not there. */
    NETWORK,

    /** The Mac knocked, or the user wants something from it now. */
    CALL,
}

/** Waits between attempts, but not when something suggests that the Mac may be there again. */
class Wakeups(private val context: Context) : Closeable {
    /** The Wi-Fi network. It may not be the default one, for example if it has no internet. */
    val wifi: StateFlow<Network?> get() = _wifi
    private val _wifi = MutableStateFlow<Network?>(null)

    /** What happened since the last wait ended, if anything. */
    private val news = MutableStateFlow<Wake?>(null)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val alarm = PendingIntent.getBroadcast(
        context, 0, Intent(ACTION_ALARM).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE,
    )

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            signal(
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> Wake.SCREEN
                    ACTION_RETRY -> Wake.CALL
                    // The alarm is the same wait, seen by a phone that was asleep. It is no news.
                    else -> Wake.TIME
                }
            )
        }
    }

    private val networks = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _wifi.value = network
            signal(Wake.NETWORK)
        }

        override fun onLost(network: Network) {
            _wifi.compareAndSet(network, null)
        }
    }

    init {
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply {
            addAction(ACTION_RETRY)
            addAction(ACTION_ALARM)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        connectivity.registerNetworkCallback(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
            networks,
        )
    }

    /**
     * Waits that long, or for as long as it takes if there is no time, and says why it ended.
     * What happened while nobody was waiting ends the next wait at once.
     */
    suspend fun wait(duration: Duration?): Wake {
        // An alarm that arrives late is about a wait that is already over.
        news.compareAndSet(Wake.TIME, null)
        // While the phone sleeps a plain timer stands still, so long waits also set an alarm.
        if (duration != null && duration >= 1.minutes) {
            alarms.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + duration.inWholeMilliseconds,
                alarm,
            )
        }
        try {
            if (duration == null) news.filterNotNull().first() else withTimeoutOrNull(duration) { news.filterNotNull().first() }
            return news.getAndUpdate { null } ?: Wake.TIME
        } finally {
            alarms.cancel(alarm)
        }
    }

    /** Ends the current wait, or the next one if there is none now. */
    fun now() = signal(Wake.CALL)

    /** Forgets what happened so far: after a session with the Mac all of it is old. */
    fun clear() {
        news.value = null
    }

    /** The network that was already there when this started is not a new one. */
    fun settle() {
        news.compareAndSet(Wake.NETWORK, null)
    }

    private fun signal(wake: Wake) = news.update { old -> if (old == null || wake > old) wake else old }

    override fun close() {
        alarms.cancel(alarm)
        context.unregisterReceiver(receiver)
        connectivity.unregisterNetworkCallback(networks)
    }

    companion object {
        private const val ACTION_RETRY = "com.marvinjgarcia.bridge.RETRY"
        private const val ACTION_ALARM = "com.marvinjgarcia.bridge.ALARM"

        /** Ends the current wait, if there is one. */
        fun retryNow(context: Context) = context.sendBroadcast(Intent(ACTION_RETRY).setPackage(context.packageName))
    }
}
