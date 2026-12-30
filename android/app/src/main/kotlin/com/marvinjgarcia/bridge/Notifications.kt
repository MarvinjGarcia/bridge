package com.marvinjgarcia.bridge

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat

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

    fun show(id: Int, notification: Notification) {
        if (canNotify(context)) manager.notify(id, notification)
    }

    fun hide(id: Int) = manager.cancel(id)

    private fun openApp() = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val CONNECTION = 1
        const val RINGING = 2
        private const val CONNECTION_CHANNEL = "connection"
        private const val RINGING_CHANNEL = "ringing"

        fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
}
