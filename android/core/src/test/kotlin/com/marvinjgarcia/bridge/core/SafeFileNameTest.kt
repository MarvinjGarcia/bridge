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
    fun `folders are harmless too`() {
        mapOf(
            "Viaje" to "Viaje",
            "Viaje/día 1/fotos" to "Viaje/día 1/fotos",
            "../../etc" to "etc",
            "/etc//cron.d/" to "etc/cron.d",
            "a/./../.ssh/b" to "a/ssh/b",
            "a:b\\c/d\ne" to "a_b_c/d_e",
            " a / b " to "a/b",
            "evil\u202Ename" to "evil_name",
        ).forEach { (path, expected) -> assertEquals(expected, safeFolder(path)) }
        listOf(null, "", "/", "..", "./..//. ").forEach { assertEquals(null, safeFolder(it)) }
        assertEquals(32, safeFolder("a/".repeat(100))!!.split('/').size)
        assertTrue(safeFolder("ñ".repeat(300) + "/b")!!.substringBefore('/').toByteArray().size <= 240)
    }

    @Test
    fun `a long name keeps its extension`() {
        val name = safeFileName("ñ".repeat(300) + ".jpeg")
        assertTrue(name.toByteArray().size <= 240 && name.endsWith("ñ.jpeg"))
        assertTrue(safeFileName("a." + "x".repeat(300)).toByteArray().size <= 240)
        assertTrue(safeFileName("😀".repeat(100)).toByteArray().size <= 240)
    }
}
