package com.marvinjgarcia.bridge

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import androidx.core.content.edit

/** The button in Quick Settings that takes to the Mac what is copied on the phone. */
class ClipTile : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            // It is a button, not a switch, so it never looks on.
            state = if (bridge.state.value.mac == null) Tile.STATE_UNAVAILABLE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() = if (isLocked) unlockAndRun(::open) else open()

    @SuppressLint("StartActivityAndCollapseDeprecated") // The new one does not exist before Android 14.
    private fun open() {
        val intent = Intent(this, ClipActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onTileAdded() = remember(this, true)
    override fun onTileRemoved() = remember(this, false)

    companion object {
        fun isAdded(context: Context) = preferences(context).getBoolean(ADDED, false)

        /** Whether it makes sense to offer it. Older versions only let the user add it by hand. */
        fun canBeOffered(context: Context) = Build.VERSION.SDK_INT >= 33 && !isAdded(context)

        @RequiresApi(33)
        fun offer(context: Context, onAnswer: () -> Unit) = context.getSystemService(StatusBarManager::class.java)
            .requestAddTileService(
                ComponentName(context, ClipTile::class.java),
                context.getString(R.string.copy_to_mac),
                Icon.createWithResource(context, R.drawable.ic_copy_to_mac),
                context.mainExecutor,
            ) { result ->
                if (result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) remember(context, true)
                onAnswer()
            }

        private const val ADDED = "tile_added"
        private fun preferences(context: Context) = context.getSharedPreferences("screen", MODE_PRIVATE)
        private fun remember(context: Context, added: Boolean) = preferences(context).edit { putBoolean(ADDED, added) }
    }
}

/** Is in front for an instant, because only then can it read what is copied. */
class ClipActivity : Activity() {
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || isFinishing) return
        bridge.clips.sendCopied()
        finish()
    }
}
