package com.marvinjgarcia.bridge

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import android.webkit.MimeTypeMap
import com.marvinjgarcia.bridge.core.Draft
import com.marvinjgarcia.bridge.core.OutgoingFile
import com.marvinjgarcia.bridge.core.TransferException
import java.io.FileNotFoundException
import java.io.IOException

/** Saves files in the Downloads folder, which needs no permission. */
class Downloads(private val context: Context) {
    private val resolver = context.contentResolver

    fun hasRoom(bytes: Long): Boolean = try {
        val free = context.getSystemService(StorageManager::class.java).getAllocatableBytes(StorageManager.UUID_DEFAULT)
        free - MARGIN >= bytes
    } catch (_: IOException) {
        true
    }

    /** Other apps do not see the file until it is complete. If the name is taken, Android adds a number. */
    fun create(name: String, onSaved: (Uri) -> Unit): Draft {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, type ?: "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Android did not create the file")
        return Pending(uri, onSaved)
    }

    private inner class Pending(private val uri: Uri, private val onSaved: (Uri) -> Unit) : Draft {
        private val output = try {
            resolver.openOutputStream(uri) ?: throw FileNotFoundException("$uri")
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        private var kept = false

        override fun write(piece: ByteArray, length: Int) = noticingFullDisk { output.write(piece, 0, length) }

        override fun keep() {
            noticingFullDisk { output.close() }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            kept = true
            onSaved(uri)
        }

        override fun close() {
            if (kept) return
            try {
                output.close()
            } catch (_: IOException) {
                // It is about to be deleted.
            }
            resolver.delete(uri, null, null)
        }

        private fun noticingFullDisk(work: () -> Unit) = try {
            work()
        } catch (e: IOException) {
            if ((e.cause as? ErrnoException)?.errno != OsConstants.ENOSPC) throw e
            throw TransferException(TransferException.Reason.NO_SPACE, e)
        }
    }

    private companion object {
        /** What must be left free after a transfer. */
        const val MARGIN = 100_000_000L
    }
}

/** The name and size of something shared by another app, which may not say either. */
fun ContentResolver.describe(uri: Uri): OutgoingFile {
    var name: String? = null
    var size: Long? = null
    try {
        query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { row ->
            if (row.moveToFirst()) {
                name = row.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(row::getString)
                size = row.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !row.isNull(it) }?.let(row::getLong)
            }
        }
    } catch (_: Exception) {
        // The other app failed or took the permission back. Opening the file will tell.
    }
    val type = try {
        getType(uri)
    } catch (_: Exception) {
        null
    }
    val plain = name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type)
    val full = if ('.' in plain || extension == null) plain else "$plain.$extension"
    return OutgoingFile(full, size?.takeIf { it >= 0 }) { openInputStream(uri) ?: throw FileNotFoundException("$uri") }
}
