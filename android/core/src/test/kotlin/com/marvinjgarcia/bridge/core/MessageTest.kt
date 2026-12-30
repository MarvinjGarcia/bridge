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
            Message.Error("c"), Message.Push("i", 2, 5_000_000_000), Message.Push("i", 1), Message.Pull("i"),
            Message.Offer("i", 1, 0), Message.Go, Message.File("ñ.txt", 3), Message.File("a"), Message.Received,
            Message.Cancel("i"), Message.Cancel("i", "no_space"),
            Message.Clip("a\n\"ñ\" 👋🏽 /"), Message.Clip("a", sensitive = true), Message.Copied,
            Message.Code("482913"), Message.Announce("i"), Message.Announce(), Message.Announcing(), Message.Announcing("p"),
        )
        messages.forEach { assertEquals(it, Message.fromJson(it.toJson())) }
        assertEquals("""{"type":"ring"}""", Message.Ring.toJson())
        assertEquals("""{"type":"push","id":"i","count":1}""", Message.Push("i", 1).toJson())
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
