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
            Message.Offer("i", 1, 0), Message.Go, Message.File("ñ.txt", 3), Message.File("a"), Message.File("a", 1, "Viaje/día 1"), Message.Received,
            Message.Cancel("i"), Message.Cancel("i", "no_space"),
            Message.Clip("a\n\"ñ\" 👋🏽 /"), Message.Clip("a", sensitive = true), Message.Copied,
            Message.Open("https://example.com/a?b=c#d"), Message.Opened(), Message.Opened(later = true), Message.Sleeping,
            Message.Code("482913"), Message.Announce("i"), Message.Announce(), Message.Announcing(), Message.Announcing("p"),
            Message.Music(), Message.Music("Canción ñ", "a", playing = true, next = true, previous = true),
            Message.Music(playing = false), Message.Play, Message.Pause, Message.Next, Message.Previous,
            Message.Knock(40_123, "AQID"), Message.Art("a1", "/9j/"), Message.Music("a", playing = true, art = "a1"),
            Message.ClipOffer("i", 5), Message.ClipPush("i", 5),
            Message.Notification("a1", "Chat", "Ana", "Hola\nñ", reply = true, icon = "i1"), Message.Notification("a1", "Chat"),
            Message.NotificationGone("a1"), Message.Notifications(listOf("a1", "a2")), Message.Notifications(emptyList()),
            Message.Icon("i1", "iVBORw0KGgo="), Message.Reply("a1", "Voy"), Message.Replied("a1"),
            Message.Notification("a1", "Chat", "Ana", "Hola", reply = true, chat = "c0ffee"), Message.Reply("a1", "Voy", "c0ffee"),
        )
        messages.forEach { assertEquals(it, Message.fromJson(it.toJson())) }
        assertEquals("""{"type":"ring"}""", Message.Ring.toJson())
        assertEquals("""{"type":"push","id":"i","count":1}""", Message.Push("i", 1).toJson())
        assertEquals("""{"type":"battery","level":83,"charging":true}""", Message.Battery(83, true).toJson())
        assertEquals("""{"type":"music"}""", Message.Music().toJson())
        assertEquals(
            """{"type":"music","title":"a","playing":false,"previous":true}""",
            Message.Music("a", playing = false, previous = true).toJson(),
        )
        assertEquals("""{"type":"file","name":"a"}""", Message.File("a").toJson())
        assertEquals("""{"type":"next"}""", Message.Next.toJson())
        assertEquals("""{"type":"open","url":"https://example.com/"}""", Message.Open("https://example.com/").toJson())
        assertEquals("""{"type":"knock","port":40123,"token":"AQID"}""", Message.Knock(40_123, "AQID").toJson())
        assertEquals("Knock", Message.Knock(40_123, "AQID").toString())
        assertEquals("""{"type":"art","id":"a1","jpeg":"/9j/"}""", Message.Art("a1", "/9j/").toJson())
        assertEquals("""{"type":"clip_offer","id":"i","bytes":5}""", Message.ClipOffer("i", 5).toJson())
        assertEquals("""{"type":"clip_push","id":"i","bytes":5}""", Message.ClipPush("i", 5).toJson())
        assertEquals("""{"type":"music","playing":true,"art":"a1"}""", Message.Music(playing = true, art = "a1").toJson())
        assertEquals(
            """{"type":"notification","id":"a1","app":"Chat","title":"Ana","text":"Hola","reply":true,"icon":"i1"}""",
            Message.Notification("a1", "Chat", "Ana", "Hola", reply = true, icon = "i1").toJson(),
        )
        assertEquals("""{"type":"notification","id":"a1","app":"Chat","text":"a"}""", Message.Notification("a1", "Chat", text = "a").toJson())
        assertEquals("""{"type":"notification_gone","id":"a1"}""", Message.NotificationGone("a1").toJson())
        assertEquals("""{"type":"notifications","ids":[]}""", Message.Notifications(emptyList()).toJson())
        assertEquals("""{"type":"icon","id":"i1","png":"iVBORw0KGgo="}""", Message.Icon("i1", "iVBORw0KGgo=").toJson())
        assertEquals("""{"type":"reply","id":"a1","text":"Voy"}""", Message.Reply("a1", "Voy").toJson())
        assertEquals("""{"type":"replied","id":"a1"}""", Message.Replied("a1").toJson())
        assertEquals("Notification", Message.Notification("a1", "Chat", "Ana", "Hola").toString())
        assertEquals("Reply", Message.Reply("a1", "Voy").toString())
        assertEquals("""{"type":"reply","id":"a1","text":"Voy","chat":"c0ffee"}""", Message.Reply("a1", "Voy", "c0ffee").toJson())
        assertEquals("""{"type":"opened"}""", Message.Opened().toJson())
        assertEquals("""{"type":"opened","later":true}""", Message.Opened(later = true).toJson())
        assertEquals("""{"type":"sleeping"}""", Message.Sleeping.toJson())
        // The secret of a pairing must not end up in a log.
        assertEquals("Pair", Message.Pair("secret", "Pixel").toString())
        // What plays is of the user, like what they copy.
        assertEquals("Music", Message.Music("a", "b", true).toString())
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
        assertEquals(15.minutes, backoff.next())
        backoff.reset()
        assertEquals(1.seconds, backoff.next())
        // When the Mac says that it goes to sleep there is nothing to hurry for.
        backoff.rest()
        assertEquals(15.minutes, backoff.next())
        assertEquals(15.minutes, backoff.next())
    }
}
