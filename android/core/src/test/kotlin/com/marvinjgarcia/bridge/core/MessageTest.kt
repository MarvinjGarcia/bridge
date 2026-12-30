package com.marvinjgarcia.bridge.core

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageTest {
    @Test
    fun `messages keep their shape`() {
        val messages = listOf(
            Message.Pair("s", "n"), Message.Paired("n"), Message.Hello(1, "n"), Message.Battery(83, true),
            Message.Ring, Message.StopRing, Message.RingState(true), Message.Ping, Message.Pong, Message.Unpair,
            Message.Error("c"),
        )
        messages.forEach { assertEquals(it, Message.fromJson(it.toJson())) }
        assertEquals("""{"type":"ring"}""", Message.Ring.toJson())
        assertEquals("""{"type":"battery","level":83,"charging":true}""", Message.Battery(83, true).toJson())
    }

    @Test
    fun `newer messages and fields do not break anything`() {
        assertEquals(Message.Unknown, Message.fromJson("""{"type":"from_the_future","x":1}"""))
        assertEquals(Message.Ring, Message.fromJson("""{"type":"ring","volume":3}"""))
    }

    @Test
    fun `waits longer after each failure`() {
        val backoff = Backoff()
        assertEquals(1.seconds, backoff.next())
        assertEquals(2.seconds, backoff.next())
        repeat(20) { backoff.next() }
        assertEquals(5.minutes, backoff.next())
        backoff.reset()
        assertEquals(1.seconds, backoff.next())
    }
}
