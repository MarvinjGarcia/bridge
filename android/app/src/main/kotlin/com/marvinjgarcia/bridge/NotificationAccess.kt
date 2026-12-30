package com.marvinjgarcia.bridge

import android.app.NotificationManager
import android.companion.CompanionDeviceManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log

/**
 * The permission of Android to read notifications. The codes need it to read them, and the music
 * because Android shows what other apps play only to an app that has it.
 */
class NotificationAccess(private val context: Context) {
    val listener = ComponentName(context, CodeListener::class.java)

    /** The user can change it in the settings of Android at any time. */
    val isGranted: Boolean
        get() = context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener)

    /**
     * Android asks the user, if the phone is linked with a companion device. Older versions, a phone
     * that is not linked and those where it fails do it in their settings.
     */
    fun ask() {
        try {
            if (Build.VERSION.SDK_INT >= 35) {
                return context.getSystemService(CompanionDeviceManager::class.java)!!.requestNotificationAccess(listener)
            }
        } catch (e: RuntimeException) {
            Log.i(BridgeController.TAG, "Android did not ask about the notifications: ${e.message}")
        }
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
