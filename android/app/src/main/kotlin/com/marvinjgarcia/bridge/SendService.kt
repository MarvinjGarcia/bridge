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
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.marvinjgarcia.bridge.core.WebLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/** Appears in the share menu of Android and when selecting a text. It has no screen: it passes on what it gets and leaves. */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            val files = sharedFiles()
            val selected = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            val text = selected ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            // A page that is shared opens on the Mac. A selected text is always copied, even if it
            // is an address: whoever selects it wants those letters.
            val page = text?.takeIf { selected == null && files.isEmpty() }?.let { WebLink.shared(it.toString()) }
            when {
                page != null -> bridge.links.openOnMac(page)
                files.isEmpty() && !text.isNullOrEmpty() -> bridge.clips.send(text.toString())
                else -> SendService.start(this, files)
            }
            MacShortcut.used(this)
        }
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
                // An image that is shared alone is also left ready to paste on the Mac: from an
                // image there is no other way as short as this one. While this service works on
                // the request it can still read what the other app shared.
                if (request.files.isNotEmpty() && files.send(request.files)) {
                    request.files.singleOrNull()?.let { bridge.clips.copyShared(it) }
                }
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
            val mac = context.requireMac() ?: return
            if (files.isEmpty()) return context.toast(R.string.cannot_send_this)

            val clip = ClipData.newRawUri(null, files.first())
            files.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            val intent = Intent(context, SendService::class.java)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply { clipData = clip }
            try {
                context.startForegroundService(intent)
                context.toast(R.string.sending_to, mac.name)
            } catch (e: SecurityException) {
                Log.w(BridgeController.TAG, "The other app did not give permission to read", e)
                context.toast(R.string.failed_cannot_read)
            }
        }
    }
}
