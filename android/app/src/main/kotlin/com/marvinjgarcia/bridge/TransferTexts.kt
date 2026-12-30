package com.marvinjgarcia.bridge

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.text.format.Formatter

fun Transfer.title(context: Context): String =
    if (count == 1 && name.isNotEmpty()) name else context.resources.getQuantityString(R.plurals.files, count, count)

fun Transfer.status(context: Context): String = when (state) {
    Transfer.State.WAITING -> context.getString(R.string.transfer_waiting)
    Transfer.State.MOVING -> {
        val done = Formatter.formatShortFileSize(context, moved)
        if (bytes == null) done else context.getString(R.string.transfer_amount, done, Formatter.formatShortFileSize(context, bytes))
    }
    Transfer.State.DONE -> context.getString(if (incoming) R.string.transfer_saved else R.string.transfer_sent)
    Transfer.State.CANCELLED -> context.getString(R.string.transfer_cancelled)
    Transfer.State.UNREACHABLE -> context.getString(R.string.failed_unreachable)
    Transfer.State.INTERRUPTED -> context.getString(R.string.failed_interrupted)
    Transfer.State.NO_SPACE -> context.getString(if (incoming) R.string.failed_no_space_here else R.string.failed_no_space_mac)
    Transfer.State.CANNOT_READ -> context.getString(if (incoming) R.string.failed_cannot_read_mac else R.string.failed_cannot_read)
    Transfer.State.CANNOT_SAVE -> context.getString(if (incoming) R.string.failed_cannot_save_here else R.string.failed_cannot_save_mac)
}

/** Opens the file that arrived, or the list of downloads if there are several. */
fun Transfer.viewIntent(context: Context): Intent {
    val file = saved.singleOrNull() ?: return Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
    return Intent(Intent.ACTION_VIEW)
        .setDataAndType(file, context.contentResolver.getType(file))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
}
