package com.marvinjgarcia.bridge

import android.app.Activity
import android.app.Service
import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/** Appears in the share menu of Android. It has no screen: it passes the files on and leaves. */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) SendService.start(this, sharedFiles())
        finish()
    }

    private fun sharedFiles(): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> emptyList()
    }
}

/**
 * Sends files, one request after another. The permission to read what another app shares lasts while
 * the service works on that request, so it does not depend on any screen.
 */
class SendService : Service() {
    private class Request(val startId: Int, val files: List<Uri>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val requests = Channel<Request>(Channel.UNLIMITED)
    private val notifications by lazy { Notifications(this) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val files = bridge.files
        scope.launch {
            for (request in requests) {
                if (request.files.isNotEmpty()) files.send(request.files)
                stopSelf(request.startId)
            }
        }
        scope.launch {
            files.transfers.mapNotNull { list -> list.find { it.active && !it.incoming } }.conflate().collect {
                notifications.show(Notifications.SENDING, notifications.progress(it))
                delay(Notifications.PROGRESS_EVERY)
            }
        }
    }

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, Notifications.SENDING, notifications.preparing(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        // If the app was closed halfway, starting over could repeat files.
        val again = flags and START_FLAG_REDELIVERY != 0
        requests.trySend(Request(startId, if (again) emptyList() else intent.clipData.uris()))
        // This is what keeps the permission until stopSelf.
        return START_REDELIVER_INTENT
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun ClipData?.uris() = this?.let { data -> (0 until data.itemCount).mapNotNull { data.getItemAt(it).uri } }.orEmpty()

    companion object {
        fun start(context: Context, shared: List<Uri>) {
            // An app could pass a path to our own private files. A provider checks who asks.
            val files = shared.filter { it.scheme == ContentResolver.SCHEME_CONTENT }
            val mac = context.bridge.state.value.mac
            if (mac == null) {
                context.toast(context.getString(R.string.send_not_paired))
                context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            if (files.isEmpty()) return context.toast(context.getString(R.string.send_only_files))

            val clip = ClipData.newRawUri(null, files.first())
            files.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            val intent = Intent(context, SendService::class.java)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply { clipData = clip }
            try {
                context.startForegroundService(intent)
                context.toast(context.getString(R.string.sending_to, mac.name))
            } catch (e: SecurityException) {
                Log.w(BridgeController.TAG, "The other app did not give permission to read", e)
                context.toast(context.getString(R.string.failed_cannot_read))
            }
        }

        private fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }
}
