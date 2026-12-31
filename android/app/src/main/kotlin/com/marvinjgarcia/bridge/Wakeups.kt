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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** Waits between attempts, but not when something suggests that the Mac may be there again. */
class Wakeups(private val context: Context) : Closeable {
    /** The Wi-Fi network. It may not be the default one, for example if it has no internet. */
    val wifi: StateFlow<Network?> get() = _wifi
    private val _wifi = MutableStateFlow<Network?>(null)

    private val signals = Channel<Unit>(Channel.CONFLATED)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val alarm = PendingIntent.getBroadcast(
        context, 0, Intent(ACTION_RETRY).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE,
    )

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            signals.trySend(Unit)
        }
    }

    private val networks = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _wifi.value = network
            signals.trySend(Unit)
        }

        override fun onLost(network: Network) {
            _wifi.compareAndSet(network, null)
        }
    }

    init {
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(ACTION_RETRY) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        connectivity.registerNetworkCallback(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
            networks,
        )
    }

    /** Returns true if it was interrupted before the time was up. */
    suspend fun wait(duration: Duration): Boolean {
        // While the phone sleeps a plain timer stands still, so long waits also set an alarm.
        if (duration >= 1.minutes) {
            alarms.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + duration.inWholeMilliseconds,
                alarm,
            )
        }
        try {
            return withTimeoutOrNull(duration) { signals.receive() } != null
        } finally {
            alarms.cancel(alarm)
        }
    }

    /** Ends the current wait, or the next one if there is none now. */
    fun now() {
        signals.trySend(Unit)
    }

    override fun close() {
        alarms.cancel(alarm)
        context.unregisterReceiver(receiver)
        connectivity.unregisterNetworkCallback(networks)
    }

    companion object {
        private const val ACTION_RETRY = "com.marvinjgarcia.bridge.RETRY"

        /** Ends the current wait, if there is one. */
        fun retryNow(context: Context) = context.sendBroadcast(Intent(ACTION_RETRY).setPackage(context.packageName))
    }
}
