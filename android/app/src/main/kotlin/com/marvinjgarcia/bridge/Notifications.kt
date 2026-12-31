package com.marvinjgarcia.bridge

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import kotlin.time.Duration.Companion.milliseconds

class Notifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CONNECTION_CHANNEL, context.getString(R.string.channel_connection), NotificationManager.IMPORTANCE_LOW,
                ).apply { setShowBadge(false) },
                NotificationChannel(
                    RINGING_CHANNEL, context.getString(R.string.channel_ringing), NotificationManager.IMPORTANCE_HIGH,
                ).apply { setSound(null, null) },
                NotificationChannel(
                    PROGRESS_CHANNEL, context.getString(R.string.channel_progress), NotificationManager.IMPORTANCE_LOW,
                ).apply { setShowBadge(false) },
                NotificationChannel(
                    FILES_CHANNEL, context.getString(R.string.channel_files), NotificationManager.IMPORTANCE_DEFAULT,
                ),
                // High, so that it shows itself over what is on the screen: the user has just sent it.
                NotificationChannel(
                    LINKS_CHANNEL, context.getString(R.string.channel_links), NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        )
    }

    fun connection(state: BridgeState): Notification {
        val text = if (state.connected) R.string.notification_connected else R.string.notification_searching
        return NotificationCompat.Builder(context, CONNECTION_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(text, state.mac?.name ?: "Mac"))
            .setContentIntent(openApp())
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun ringing(): Notification {
        val stop = PendingIntent.getBroadcast(
            context, 0, Intent(context, StopRingingReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, RINGING_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.ringing_title))
            .setContentText(context.getString(R.string.ringing_text))
            .setContentIntent(openApp())
            .setDeleteIntent(stop)
            .addAction(0, context.getString(R.string.stop), stop)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    /** While it finds out what the files are. */
    fun preparing(): Notification = working().setContentTitle(context.getString(R.string.preparing)).setProgress(0, 0, true).build()

    fun progress(transfer: Transfer): Notification {
        val cancel = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, CancelTransferReceiver::class.java).setData(Uri.fromParts("transfer", transfer.id, null)),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val progress = transfer.progress.takeIf { transfer.state == Transfer.State.MOVING }
        return working()
            .setContentTitle(transfer.title(context))
            .setContentText(transfer.status(context))
            .setProgress(100, ((progress ?: 0f) * 100).toInt(), progress == null)
            .addAction(0, context.getString(R.string.cancel), cancel)
            .build()
    }

    fun result(transfer: Transfer): Notification {
        val arrived = transfer.incoming && transfer.state == Transfer.State.DONE
        val open = if (!arrived) openApp() else PendingIntent.getActivity(
            context, transfer.id.hashCode(), transfer.viewIntent(context), PendingIntent.FLAG_IMMUTABLE,
        )
        // That something was sent is good to know, but not worth a sound nor staying there.
        val quiet = transfer.state == Transfer.State.DONE && !transfer.incoming
        return NotificationCompat.Builder(context, if (quiet) PROGRESS_CHANNEL else FILES_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(transfer.title(context))
            .setContentText(transfer.status(context))
            .setContentIntent(open)
            .setAutoCancel(true)
            .apply { if (quiet) setTimeoutAfter(SENT_MS) }
            .build()
    }

    /** A page that the Mac sent. Touching it opens it in the browser, or in the app that page belongs to. */
    fun link(address: String): Notification {
        val open = PendingIntent.getActivity(
            context, address.hashCode(),
            Intent(Intent.ACTION_VIEW, address.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        // Where it goes comes first, so it is still read when the line is cut.
        val place = address.substringAfter("://")
        return NotificationCompat.Builder(context, LINKS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.link_title))
            .setContentText(place)
            .setStyle(NotificationCompat.BigTextStyle().bigText(place))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }

    private fun working() = NotificationCompat.Builder(context, PROGRESS_CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentIntent(openApp())
        .setOngoing(true)
        .setSilent(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

    fun show(id: Int, notification: Notification, tag: String? = null) {
        if (canNotify(context)) manager.notify(tag, id, notification)
    }

    fun hide(id: Int, tag: String? = null) = manager.cancel(tag, id)

    private fun openApp() = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val CONNECTION = 1
        const val RINGING = 2
        const val SENDING = 3
        const val TRANSFER = 4
        const val LINK = 5

        /** Android drops the updates of an app that sends too many. */
        val PROGRESS_EVERY = 500.milliseconds
        private const val SENT_MS = 20_000L
        private const val CONNECTION_CHANNEL = "connection"
        private const val RINGING_CHANNEL = "ringing"
        private const val PROGRESS_CHANNEL = "progress"
        private const val FILES_CHANNEL = "files"
        private const val LINKS_CHANNEL = "links"

        fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
}
