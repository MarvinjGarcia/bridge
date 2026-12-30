package com.marvinjgarcia.bridge.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as in the Mac. */
class SafeFileNameTest {
    @Test
    fun `names are harmless`() {
        mapOf(
            "photo.jpg" to "photo.jpg",
            "../../.ssh/config" to "_.._.ssh_config",
            "/etc/passwd" to "_etc_passwd",
            ".bashrc" to "bashrc",
            ".." to "File",
            "" to "File",
            "  a.txt " to "a.txt",
            "a:b\\c\n.txt" to "a_b_c_.txt",
            "evil\u202Egpj.exe" to "evil_gpj.exe",
            "sin extensión" to "sin extensión",
        ).forEach { (name, expected) -> assertEquals(expected, safeFileName(name)) }
    }

    @Test
    fun `a long name keeps its extension`() {
        val name = safeFileName("ñ".repeat(300) + ".jpeg")
        assertTrue(name.toByteArray().size <= 240 && name.endsWith("ñ.jpeg"))
        assertTrue(safeFileName("a." + "x".repeat(300)).toByteArray().size <= 240)
        assertTrue(safeFileName("😀".repeat(100)).toByteArray().size <= 240)
    }
}
