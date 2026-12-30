package com.marvinjgarcia.bridge.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
