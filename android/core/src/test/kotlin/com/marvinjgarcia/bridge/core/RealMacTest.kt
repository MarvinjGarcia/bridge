package com.marvinjgarcia.bridge.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.text.Normalizer
import java.text.Normalizer.Form.NFC
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.concurrent.thread
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Talks to the code of the Mac through `bridge-dev`. It runs only when BRIDGE_DEV has its path:
 *
 *     swift build --package-path ../mac/BridgeKit
 *     BRIDGE_DEV=$PWD/../mac/BridgeKit/.build/debug/bridge-dev ./gradlew :core:test
 */
class RealMacTest {
    private lateinit var mac: Process
    private val folder: File = Files.createTempDirectory("bridge-test").toFile()
    private val lines = LinkedBlockingQueue<String>()
    private val identity by lazy { newIdentity("phone") }

    @Before
    fun startMac() {
        val tool = System.getenv("BRIDGE_DEV").orEmpty()
        assumeTrue("BRIDGE_DEV is not set", tool.isNotEmpty())
        mac = ProcessBuilder(tool, File(folder, "mac").path).redirectErrorStream(true).start()
        thread(isDaemon = true) { mac.inputStream.bufferedReader().forEachLine(lines::add) }
        waitFor("connection=notPaired")
    }

    @After
    fun stopMac() {
        if (::mac.isInitialized) mac.destroy()
        folder.deleteRecursively()
    }

    @Test
    fun `pairs, reports the battery, rings and unpairs`() {
        val code = askForCode()
        open(code).use { assertEquals("bridge-dev", it.pair(code.secret, "Pixel 8")) }
        waitFor("phone=\"Pixel 8\"")

        open(code).use { link ->
            assertEquals("bridge-dev", link.greet("Pixel 8"))
            waitFor("connection=connected")
            link.send(Message.Battery(83, true))
            waitFor("battery=83 charging=true")

            tell("ring")
            assertEquals(Message.Ring, link.receive())
            link.send(Message.RingState(true))
            waitFor("ring=ringing")
            tell("stop")
            assertEquals(Message.StopRing, link.receive())
            link.send(Message.RingState(false))
            waitFor("ring=idle")

            tell("unpair")
            assertEquals(Message.Unpair, link.receive())
        }
        val refusal = assertThrows(RefusedException::class.java) { open(code).use { it.greet("Pixel 8") } }
        assertEquals("not_paired", refusal.code)
    }

    @Test
    fun `files go to the Mac whole`() = withSession { code, _ ->
        val photo = Random(1).nextBytes(3_000_000)
        val listener = Counter()
        val files = listOf("foto ñ.jpg" to photo, "empty.txt" to ByteArray(0), "../foto ñ.jpg" to "x".toByteArray())
        open(code).use { link ->
            link.push("a", files.map { (name, content) -> OutgoingFile(name, content.size.toLong()) { content.inputStream() } }, listener)
        }
        waitFor("transfer incoming done 3000001/3000001")
        assertEquals(3_000_001, listener.moved)
        val saved = File(folder, "mac/downloads").listFiles()!!.associate { it.name to it.readBytes().toList() }
        assertEquals(setOf("foto ñ.jpg", "empty.txt", "_foto ñ.jpg"), saved.keys.map { Normalizer.normalize(it, NFC) }.toSet())
        assertEquals(photo.toList(), saved.entries.first { it.key.startsWith("foto") }.value)
    }

    @Test
    fun `files come from the Mac whole`() = withSession { code, session ->
        val photo = Random(2).nextBytes(3_000_000)
        val sources = listOf("canción.mp3" to photo, "empty.txt" to ByteArray(0)).map { (name, content) ->
            File(folder, name).apply { writeBytes(content) }
        }
        tell("send " + sources.joinToString("|") { it.path })
        val offer = session.receive() as Message.Offer
        assertEquals(2 to 3_000_000L, offer.count to offer.bytes)

        val drafts = mutableListOf<MemoryDraft>()
        val listener = Counter()
        open(code).use { link -> link.pull(offer, listener) { name, _ -> MemoryDraft(name).also(drafts::add) } }
        waitFor("transfer outgoing done 3000000/3000000")
        assertEquals(listOf("canción.mp3", "empty.txt"), drafts.map { it.name })
        assertTrue(drafts.all { it.kept })
        assertEquals(photo.toList(), drafts[0].content.toByteArray().toList())
        assertEquals(3_000_000, listener.moved)
    }

    @Test
    fun `a folder comes from the Mac with everything inside`() = withSession { code, session ->
        val trip = File(folder, "Viaje").apply { File(this, "día 1/fotos").mkdirs() }
        File(trip, "notes.txt").writeText("a")
        File(trip, "día 1/fotos/one.jpg").writeText("bb")
        File(trip, ".hidden").writeText("secret")
        val loose = File(folder, "loose.txt").apply { writeText("c") }
        tell("send ${trip.path}|${loose.path}")
        val offer = session.receive() as Message.Offer
        assertEquals(3 to 4L, offer.count to offer.bytes)

        val places = mutableMapOf<String, String?>()
        open(code).use { link ->
            link.pull(offer, Counter()) { name, place ->
                places[name] = place
                MemoryDraft(name)
            }
        }
        waitFor("transfer outgoing done 4/4")
        assertEquals(mapOf("notes.txt" to "Viaje", "one.jpg" to "Viaje/día 1/fotos", "loose.txt" to null), places)
    }

    @Test
    fun `texts go from one clipboard to the other`() = withSession { _, session ->
        session.send(Message.Clip("hola ñ 👋🏽"))
        assertEquals(Message.Copied, session.receive())
        waitFor("clip sensitive=false hola ñ 👋🏽")
        session.send(Message.Clip("clave", sensitive = true))
        assertEquals(Message.Copied, session.receive())
        waitFor("clip sensitive=true clave")

        // The longest one, with characters that JSON makes longer.
        val longest = "\"".repeat(262_144)
        session.send(Message.Clip(longest))
        assertEquals(Message.Copied, session.receive())

        tell("copy adiós 👋🏽 / \"x\"")
        assertEquals(Message.Clip("adiós 👋🏽 / \"x\""), session.receive())
        tell("copy $longest")
        assertEquals(Message.Clip(longest), session.receive())
    }

    @Test
    fun `images go from one clipboard to the other`() = withSession { code, session ->
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + Random(3).nextBytes(400_000)
        open(code).use { it.pushPicture("p1", png) }
        waitFor("image ${png.size} png")
        // What is not an image is not copied, and the Mac says so by leaving.
        assertThrows(IOException::class.java) { open(code).use { it.pushPicture("p2", "#!/bin/sh".toByteArray()) } }
        assertEquals(Message.Cancel("p2", "cannot_save"), session.receive())

        val source = File(folder, "copied.png").apply { writeBytes(png) }
        tell("image ${source.path}")
        val offer = session.receive() as Message.ClipOffer
        assertEquals(png.size.toLong(), offer.bytes)
        assertThrows(IOException::class.java) { open(code).use { it.pullPicture(offer, limit = 1_000) } }
        // Copied again: only the last offer counts.
        tell("image ${source.path}")
        val again = session.receive() as Message.ClipOffer
        assertEquals(png.toList(), open(code).use { it.pullPicture(again, limit = 1_000_000) }.toList())
    }

    @Test
    fun `the Mac shows a code and announces itself`() = withSession { _, session ->
        // Only the second one looks like a code.
        session.send(Message.Code("not a code"))
        session.send(Message.Code("482913"))
        assertEquals("code 482913", waitFor("code "))

        val id = "0F4B7C1E-52A3-4D6B-9E8F-1A2B3C4D5E6F"
        session.send(Message.Announce(id))
        assertEquals(Message.Announcing(), session.receive())
        waitFor("announce $id")
        session.send(Message.Announce())
        waitFor("announce nothing")
    }

    @Test
    fun `the Mac shows the music and presses its keys`() = withSession { _, session ->
        session.send(Message.Music(" Canción ñ ", "Alguien", playing = true, next = true))
        waitFor("music playing=true next=true previous=false \"Canción ñ\" — \"Alguien\"")
        for ((key, message) in listOf("pause" to Message.Pause, "play" to Message.Play, "next" to Message.Next, "previous" to Message.Previous)) {
            tell(key)
            assertEquals(message, session.receive())
        }
        session.send(Message.Music("Canción ñ", playing = false))
        waitFor("music playing=false next=false previous=false \"Canción ñ\" — \"\"")
        session.send(Message.Music())
        waitFor("music nothing")
    }

    @Test
    fun `the Mac shows the notifications and answers them`() = withSession { _, session ->
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2)
        session.send(Message.Icon("i1", java.util.Base64.getEncoder().encodeToString(png)))
        session.send(Message.Notification("a1", "Mensajes", " Ana ", "Hola ñ", reply = true, icon = "i1"))
        waitFor("notification a1 app=\"Mensajes\" reply=true icon=10 \"Ana\" — \"Hola ñ\"")
        // One that says nothing is not shown.
        session.send(Message.Notification("a2", "Mensajes", " ", ""))
        session.send(Message.Notification("a3", "Correo", text = "b"))
        waitFor("notification a3 app=\"Correo\" reply=false \"\" — \"b\"")

        tell("reply a1 Voy para allá")
        assertEquals(Message.Reply("a1", "Voy para allá"), session.receive())
        session.send(Message.Replied("a1"))
        waitFor("reply a1 given")

        session.send(Message.NotificationGone("a1"))
        waitFor("gone a1")
        session.send(Message.Notifications(listOf("a3")))
        waitFor("left 1 a3")
    }

    @Test
    fun `the Mac shows the cover of the music`() = withSession { _, session ->
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2)
        session.send(Message.Art("a1", java.util.Base64.getEncoder().encodeToString(jpeg)))
        session.send(Message.Music("a", playing = true, art = "a1"))
        waitFor("music playing=true next=false previous=false cover=6 \"a\"")
        // Something that is not a picture is left out, and the music is shown all the same.
        session.send(Message.Art("b2", java.util.Base64.getEncoder().encodeToString("<svg>".toByteArray())))
        session.send(Message.Music("b", playing = true, art = "b2"))
        waitFor("music playing=true next=false previous=false \"b\"")
    }

    @Test
    fun `a file that cannot be read or saved is not a network problem`() = withSession { code, session ->
        val broken = OutgoingFile("a.txt", 1) { throw SecurityException("no permission") }
        val reading = assertThrows(TransferException::class.java) {
            open(code).use { it.push("a", listOf(broken), Counter()) }
        }
        assertEquals(TransferException.Reason.CANNOT_READ, reading.reason)

        tell("send " + File(folder, "b.txt").apply { writeText("b") }.path)
        val offer = session.receive() as Message.Offer
        val draft = object : Draft {
            var closed = false
            override fun write(piece: ByteArray, length: Int) = throw IOException("disk")
            override fun keep() = Unit
            override fun close() { closed = true }
        }
        val saving = assertThrows(TransferException::class.java) {
            open(code).use { link -> link.pull(offer, Counter()) { _, _ -> draft } }
        }
        assertEquals(TransferException.Reason.CANNOT_SAVE, saving.reason)
        assertTrue(draft.closed)
    }

    @Test
    fun `an old offer is gone`() = withSession { code, _ ->
        val refusal = assertThrows(RefusedException::class.java) {
            open(code).use { link -> link.pull(Message.Offer("old", 1), Counter()) { name, _ -> MemoryDraft(name) } }
        }
        assertEquals("gone", refusal.code)
    }

    @Test
    fun `a code works only once`() {
        val code = askForCode()
        open(code).use { it.pair(code.secret, "First") }
        val refusal = assertThrows(RefusedException::class.java) {
            open(code, newIdentity("second")).use { it.pair(code.secret, "Second") }
        }
        assertEquals("bad_secret", refusal.code)
    }

    @Test
    fun `another phone cannot pass for the paired one`() {
        val code = askForCode()
        open(code).use { it.pair(code.secret, "Pixel 8") }
        val refusal = assertThrows(RefusedException::class.java) {
            open(code, newIdentity("intruder")).use { it.greet("Pixel 8") }
        }
        assertEquals("not_paired", refusal.code)
    }

    @Test
    fun `refuses a Mac that is not the one in the code`() {
        val code = askForCode()
        val other = Fingerprint.of(identity.certificate)
        assertThrows(SSLException::class.java) { MacLink.open(code.endpoints.first(), other, identity) }
    }

    @Test
    fun `fails when nobody answers`() {
        val code = askForCode()
        mac.destroy()
        mac.waitFor()
        assertThrows(IOException::class.java) { open(code) }
    }

    private fun withSession(test: (PairingCode, MacLink) -> Unit) {
        val code = askForCode()
        open(code).use { it.pair(code.secret, "Pixel 8") }
        open(code).use { session ->
            session.greet("Pixel 8")
            waitFor("connection=connected")
            test(code, session)
        }
    }

    private class Counter : TransferListener {
        var moved = 0
        override fun started(name: String) = Unit
        override fun moved(bytes: Int) { moved += bytes }
    }

    private class MemoryDraft(val name: String) : Draft {
        val content = ByteArrayOutputStream()
        var kept = false
        override fun write(piece: ByteArray, length: Int) = content.write(piece, 0, length)
        override fun keep() { kept = true }
        override fun close() = Unit
    }

    private fun open(code: PairingCode, identity: PhoneIdentity = this.identity) =
        MacLink.open(Endpoint("127.0.0.1", code.endpoints.first().port), code.fingerprint, identity)

    private fun askForCode(): PairingCode {
        tell("pair")
        val offer = waitFor("offer ")
        return (PairingCode.parse(offer.removePrefix("offer ")) as PairingCode.Result.Valid).code
    }

    private fun tell(command: String) {
        mac.outputStream.write("$command\n".toByteArray())
        mac.outputStream.flush()
    }

    private fun waitFor(text: String): String {
        val seen = mutableListOf<String>()
        while (true) {
            val line = lines.poll(5, TimeUnit.SECONDS) ?: error("Waited for <$text> and saw $seen")
            seen += line
            if (text in line) return line
        }
    }

    private fun newIdentity(name: String): PhoneIdentity {
        val file = File(folder, "$name.p12")
        val keytool = File(System.getProperty("java.home"), "bin/keytool").path
        val exit = ProcessBuilder(
            keytool, "-genkeypair", "-alias", "k", "-keyalg", "EC", "-groupname", "secp256r1", "-dname", "CN=$name",
            "-storetype", "PKCS12", "-keystore", file.path, "-storepass", "test-only",
        ).inheritIO().start().waitFor()
        check(exit == 0)
        val store = KeyStore.getInstance("PKCS12").apply { load(file.inputStream(), "test-only".toCharArray()) }
        return PhoneIdentity(
            store.getKey("k", "test-only".toCharArray()) as PrivateKey,
            store.getCertificate("k") as X509Certificate,
        )
    }
}
