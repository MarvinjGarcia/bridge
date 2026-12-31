package com.marvinjgarcia.bridge.core

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DoorbellTest {
    private val heard = LinkedBlockingQueue<Unit>()

    private fun knock(bell: Doorbell, what: ByteArray) = DatagramSocket().use {
        it.send(DatagramPacket(what, what.size, InetAddress.getLoopbackAddress(), bell.port))
    }

    private fun listening(useful: Boolean = true, work: (Doorbell) -> Unit) = Doorbell().use { bell ->
        val listener = thread {
            bell.listen {
                heard.put(Unit)
                useful
            }
        }
        work(bell)
        bell.close()
        listener.join(2_000)
        assertFalse("Closing the door must end the wait", listener.isAlive)
    }

    private fun someoneKnocked(wait: Long = 2_000) = heard.poll(wait, TimeUnit.MILLISECONDS) != null

    @Test
    fun `a knock with the token is heard`() = listening { bell ->
        val token = Base64.getUrlDecoder().decode(bell.newToken())
        assertEquals(16, token.size)
        knock(bell, token)
        assertTrue(someoneKnocked())
    }

    @Test
    fun `anything else is not`() = listening { bell ->
        val token = Base64.getUrlDecoder().decode(bell.newToken())
        knock(bell, ByteArray(16))
        knock(bell, token.copyOf(15))
        knock(bell, token + 0)
        knock(bell, ByteArray(0))
        knock(bell, ByteArray(2_000))
        assertFalse(someoneKnocked(300))
        // And it is still listening.
        knock(bell, token)
        assertTrue(someoneKnocked())
    }

    @Test
    fun `there is nothing to hear before the first token`() = listening { bell ->
        knock(bell, ByteArray(0))
        knock(bell, ByteArray(16))
        assertFalse(someoneKnocked(300))
    }

    @Test
    fun `a new token replaces the old one`() = listening { bell ->
        val old = Base64.getUrlDecoder().decode(bell.newToken())
        val new = Base64.getUrlDecoder().decode(bell.newToken())
        assertNotEquals(old.toList(), new.toList())
        knock(bell, old)
        assertFalse(someoneKnocked(300))
        knock(bell, new)
        assertTrue(someoneKnocked())
    }

    @Test
    fun `a token wears out with the knocks that were of use`() = listening { bell ->
        val token = Base64.getUrlDecoder().decode(bell.newToken())
        repeat(12) {
            knock(bell, token)
            assertTrue("Knock ${it + 1}", someoneKnocked())
        }
        knock(bell, token)
        assertFalse(someoneKnocked(300))
        // Until the phone gives the Mac another one.
        knock(bell, Base64.getUrlDecoder().decode(bell.newToken()))
        assertTrue(someoneKnocked())
    }

    @Test
    fun `knocks of no use do not wear it out`() = listening(useful = false) { bell ->
        val token = Base64.getUrlDecoder().decode(bell.newToken())
        repeat(30) { knock(bell, token) }
        repeat(30) { assertTrue("Knock ${it + 1}", someoneKnocked()) }
        assertNull(heard.poll())
    }
}
