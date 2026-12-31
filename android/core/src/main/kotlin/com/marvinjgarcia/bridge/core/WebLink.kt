package com.marvinjgarcia.bridge.core

/** The address of a web page on its way to be opened on the other device. */
object WebLink {
    /** In bytes. An address that works in a browser is much shorter. */
    const val LIMIT = 4_096

    /** Just the name of the server after the two slashes: no name and password that hide where it goes. */
    private val shape = Regex("""(https?)(://[^\s/?#@\\]+([/?#]\S*)?)""", RegexOption.IGNORE_CASE)
    private val start = Regex("""https?://""", RegexOption.IGNORE_CASE)

    /** A title is short. A longer text that ends in an address is a text, and is copied. */
    private const val TITLE = 200

    /**
     * The address, if the text is a whole `http` or `https` one and nothing else. It is the only
     * thing either device opens because the other one says so, so it must never be a file or a
     * program.
     */
    fun parse(text: String): String? {
        val address = text.trim()
        if (address.toByteArray().size > LIMIT || address.codePoints().anyMatch(::misleads)) return null
        val parts = shape.matchEntire(address) ?: return null
        // Android looks for the app that opens it by the exact letters.
        return parts.groupValues[1].lowercase() + parts.groupValues[2]
    }

    /**
     * The address is shown before it opens. What cannot be seen, turns the letters around or
     * looks like a space would make it read as another one.
     */
    private fun misleads(character: Int) = when (Character.getType(character).toByte()) {
        Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
        Character.SPACE_SEPARATOR -> true
        else -> false
    }

    /**
     * What an app shares when it shares a page: its address, or a short title and then its address,
     * as the maps and the news do. Nothing if the text has more than that, because then the text
     * itself is what is shared.
     */
    fun shared(text: String): String? {
        val words = text.trim()
        parse(words)?.let { return it }
        val found = start.findAll(words).toList()
        val last = found.singleOrNull()?.range?.first ?: return null
        val title = words.substring(0, last)
        if (title.length > TITLE || !title.last().isWhitespace()) return null
        return parse(words.substring(last))
    }
}
