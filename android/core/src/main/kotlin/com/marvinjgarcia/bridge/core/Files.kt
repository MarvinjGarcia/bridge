package com.marvinjgarcia.bridge.core

import java.io.Closeable
import java.io.IOException
import java.io.InputStream

/** A file to send. Some apps do not know the size of what they share. */
class OutgoingFile(val name: String, val size: Long?, val open: () -> InputStream)

/** A file that is arriving. Closing it without [keep] discards it. */
interface Draft : Closeable {
    fun write(piece: ByteArray, length: Int)
    fun keep()
}

interface TransferListener {
    fun started(name: String)
    fun moved(bytes: Int)
}

/** This phone could not go on with a transfer. The connection is fine. */
class TransferException(val reason: Reason, cause: Throwable? = null) : IOException(reason.code, cause) {
    enum class Reason(val code: String) {
        NO_SPACE("no_space"),
        CANNOT_READ("cannot_read"),
        CANNOT_SAVE("cannot_save"),
    }
}

/** The name comes from the other device. Without this it could point to another folder, or hide. */
fun safeFileName(name: String): String {
    val clean = tidy(name)
    if (clean.isEmpty()) return "File"

    val suffix = clean.substringAfterLast('.', "").let { if (it.isEmpty() || it.bytes > 20) "" else ".$it" }
    var stem = clean.removeSuffix(suffix)
    while (stem.bytes + suffix.bytes > LONGEST_NAME) {
        stem = stem.substring(0, stem.offsetByCodePoints(stem.length, -1))
    }
    return stem + suffix
}

/**
 * The folder of a file that came inside one: names with "/" between them, each one cleaned like the
 * name of a file. It never starts at the root nor goes up, and what has no name left is skipped.
 */
fun safeFolder(path: String?): String? = path.orEmpty().split('/')
    .filter { tidy(it).isNotEmpty() }
    .take(DEEPEST_FOLDER)
    .joinToString("/", transform = ::safeFileName)
    .ifEmpty { null }

/** Without what cannot be in a name, and without what would hide it. */
private fun tidy(name: String) = buildString {
    name.codePoints().forEach { appendCodePoint(if (isBanned(it)) '_'.code else it) }
}.trim(' ').trimStart('.')

/** A folder inside a folder, this many times. Nobody keeps their files deeper than that. */
private const val DEEPEST_FOLDER = 32

/** The file system allows 255 bytes. The rest is for the number of a repeated name. */
private const val LONGEST_NAME = 240

private val String.bytes get() = toByteArray().size

private fun isBanned(character: Int) = character in setOf('/'.code, ':'.code, '\\'.code) ||
    when (Character.getType(character).toByte()) {
        Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> true
        else -> false
    }
