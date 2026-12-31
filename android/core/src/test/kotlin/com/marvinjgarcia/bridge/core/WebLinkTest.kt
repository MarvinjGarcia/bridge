package com.marvinjgarcia.bridge.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebLinkTest {
    @Test
    fun `only a whole web address is a link`() {
        val pages = mapOf(
            "https://example.com" to "https://example.com",
            "http://example.com/a/b?c=d&e=f#g" to "http://example.com/a/b?c=d&e=f#g",
            "HTTPS://Example.com/Path" to "https://Example.com/Path",
            "  https://example.com/con%20espacio \n" to "https://example.com/con%20espacio",
            "https://ñandú.example/camino/ñ?q=café" to "https://ñandú.example/camino/ñ?q=café",
            "https://192.168.1.20:8080/" to "https://192.168.1.20:8080/",
            "https://example.com?q=1" to "https://example.com?q=1",
            "https://example.com/😀" to "https://example.com/😀",
        )
        pages.forEach { (text, address) -> assertEquals(text, address, WebLink.parse(text)) }
        val long = "https://example.com/" + "a".repeat(3_000)
        assertEquals(long, WebLink.parse(long))

        val others = listOf(
            "", "example.com", "file:///etc/passwd", "javascript:alert(1)", "ftp://example.com/file",
            "intent://example.com#Intent;scheme=https;end", "content://media/1", "tel:+50212345678",
            "mailto:a@example.com", "https://", "https:///only/a/path", "https://example.com/a b",
            "https://example.com/\u0000", "look at https://example.com", "https://example.com and more",
            "https://one.example\nhttps://two.example",
            // Shows one name and goes to another.
            "https://bank.example@evil.example/", "https://user:secret@example.com/", "https://bank.example\\@evil.example/",
            "https://example.com/" + "a".repeat(WebLink.LIMIT),
            // Reads as another address: letters turned around, what cannot be seen, a space that is not one.
            "https://example.com/\u202Egnp.exe", "https://exam\u200Bple.com/", "https://example.com/a\u00A0b",
            "https://example.com/a\u2003b", "https://example.com/\uDB40\uDC01",
        )
        others.forEach { assertNull(it, WebLink.parse(it)) }
    }

    @Test
    fun `a shared page is its address alone or after a short title`() {
        val pages = mapOf(
            "https://youtu.be/abc" to "https://youtu.be/abc",
            "Parque Central\nhttps://maps.app.goo.gl/abc" to "https://maps.app.goo.gl/abc",
            "Parque Central\n5a Calle, Guatemala\nhttps://maps.app.goo.gl/abc\n" to "https://maps.app.goo.gl/abc",
            "Mira esta app: HTTPS://play.google.com/store/apps/details?id=a.b" to "https://play.google.com/store/apps/details?id=a.b",
            "A headline — The Paper https://example.com/news/1?utm=x#top" to "https://example.com/news/1?utm=x#top",
        )
        pages.forEach { (text, address) -> assertEquals(text, address, WebLink.shared(text)) }

        val texts = listOf(
            "a note without any address",
            "mira https://example.com/a jaja",
            "https://one.example y https://two.example",
            "pegadohttps://example.com",
            "a".repeat(201) + " https://example.com",
            "Mira file:///etc/passwd",
            "título intent://example.com#Intent;end",
            "",
        )
        texts.forEach { assertNull(it, WebLink.shared(it)) }
    }
}
