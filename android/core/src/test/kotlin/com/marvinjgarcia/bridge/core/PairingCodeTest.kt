package com.marvinjgarcia.bridge.core

import com.marvinjgarcia.bridge.core.PairingCode.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodeTest {
    private val fp = "A".repeat(43)
    private val secret = "A".repeat(22)

    private fun code(
        v: String = "1", n: String = "Mac", fp: String = this.fp, s: String = secret,
        p: String = "47823", a: String = "192.168.1.5",
    ) = PairingCode.parse("bridge://pair?v=$v&n=$n&fp=$fp&s=$s&p=$p&a=$a")

    @Test
    fun `reads every field`() {
        val code = (code(n = "Mac%20%2B%20%C3%B1and%C3%BA%20%26%20co", a = "192.168.1.5,10.0.0.2") as Result.Valid).code
        assertEquals("Mac + ñandú & co", code.macName)
        assertEquals(fp, code.fingerprint.toString())
        assertEquals("0000000000000000", code.fingerprint.shortId)
        assertEquals(secret, code.secret)
        assertEquals(listOf(Endpoint("192.168.1.5", 47823), Endpoint("10.0.0.2", 47823)), code.endpoints)
    }

    @Test
    fun `rejects anything else`() {
        val texts = listOf("", "https://example.com", "bridge://pair?", "bridge://pair?v=1", "bridge://other?v=1")
        texts.forEach { assertEquals(it, Result.NotACode, PairingCode.parse(it)) }
        assertEquals(Result.NotACode, code(fp = "AAAA"))
        assertEquals(Result.NotACode, code(fp = "!".repeat(43)))
        assertEquals(Result.NotACode, code(s = "AAAA"))
        assertEquals(Result.NotACode, code(p = "0"))
        assertEquals(Result.NotACode, code(p = "70000"))
        assertEquals(Result.NotACode, code(n = "%zz"))
    }

    @Test
    fun `tells a newer version apart`() {
        assertEquals(Result.NewerVersion, code(v = "2"))
    }

    @Test
    fun `ignores host names and broken addresses`() {
        val code = (code(a = "evil.example,1.2.3,1.2.3.999,::1,192.168.1.5") as Result.Valid).code
        assertEquals(listOf("192.168.1.5"), code.endpoints.map { it.address })
        assertTrue((code(a = "") as Result.Valid).code.endpoints.isEmpty())
    }

    @Test
    fun `cleans names`() {
        assertEquals("MacBook", tidyName(" Mac\u0000Bo\nok "))
        assertEquals("Mac", tidyName("\n"))
        assertEquals(64, tidyName("a".repeat(500)).length)
    }
}
