package com.marvinjgarcia.bridge

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** Shows the paired Mac by its name in the first row of the share menu. */
object MacShortcut {
    private const val ID = "mac"

    /** The same as in `shortcuts.xml`. */
    private const val CATEGORY = "com.marvinjgarcia.bridge.MAC"

    fun update(context: Context, macName: String?) {
        if (macName == null) return ShortcutManagerCompat.removeLongLivedShortcuts(context, listOf(ID))
        val shortcut = ShortcutInfoCompat.Builder(context, ID)
            .setShortLabel(macName)
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_mac))
            .setIntent(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW))
            .setCategories(setOf(CATEGORY))
            .setLongLived(true)
            .build()
        ShortcutManagerCompat.setDynamicShortcuts(context, listOf(shortcut))
    }

    /** Android puts first what is used the most. */
    fun used(context: Context) = ShortcutManagerCompat.reportShortcutUsed(context, ID)
}
