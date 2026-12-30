package com.marvinjgarcia.bridge

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps the connection alive when the app is not on the screen. */
class BridgeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notifications by lazy { Notifications(this) }
    private var lastStart = 0
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        try {
            ServiceCompat.startForeground(
                this, Notifications.CONNECTION, notifications.connection(bridge.state.value),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w(BridgeController.TAG, "Android does not let the service start now", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            work()
        }
        return START_STICKY
    }

    private fun work() {
        val controller = bridge
        scope.launch {
            controller.state.map { it.mac }.distinctUntilChangedBy { it?.fingerprint }.collectLatest { mac ->
                if (mac == null) stopSelf(lastStart) else MacConnection(applicationContext, controller).stayConnected()
            }
        }
        scope.launch {
            controller.state.collect { if (it.mac != null) notifications.show(Notifications.CONNECTION, notifications.connection(it)) }
        }
        scope.launch {
            controller.ringer.ringing.collect { ringing ->
                if (ringing) notifications.show(Notifications.RINGING, notifications.ringing())
                else notifications.hide(Notifications.RINGING)
            }
        }
        scope.launch {
            // What this phone sends has the notification of SendService.
            controller.files.transfers.map { list -> list.filter { it.active && it.incoming } }.conflate().collect { list ->
                list.forEach { notifications.show(Notifications.TRANSFER, notifications.progress(it), it.id) }
                delay(Notifications.PROGRESS_EVERY)
            }
        }
        scope.launch {
            controller.files.finished.collect {
                // The last progress may be about to come out, and it would replace this one.
                delay(Notifications.PROGRESS_EVERY)
                if (it.state == Transfer.State.CANCELLED) notifications.hide(Notifications.TRANSFER, it.id)
                else notifications.show(Notifications.TRANSFER, notifications.result(it), it.id)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        bridge.ringer.stop()
        super.onDestroy()
    }

    companion object {
        /** Starts the service if there is a paired Mac. */
        fun start(context: Context) {
            if (context.bridge.state.value.mac == null) return
            try {
                context.startForegroundService(Intent(context, BridgeService::class.java))
            } catch (e: ForegroundServiceStartNotAllowedException) {
                Log.w(BridgeController.TAG, "Android does not let the service start now", e)
            }
        }
    }
}

/** Connects again after turning the phone on or updating the app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            BridgeService.start(context)
        }
    }
}

class CancelTransferReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.bridge.files.cancel(intent.data?.schemeSpecificPart ?: return)
    }
}

class StopRingingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.bridge.ringer.stop()
}
