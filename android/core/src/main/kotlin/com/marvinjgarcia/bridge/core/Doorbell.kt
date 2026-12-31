package com.marvinjgarcia.bridge.core

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Where the Mac knocks to say that it is there again, so that this phone does not have to keep
 * asking. A knock is a datagram with the token that the phone gave the Mac in its last session.
 */
class Doorbell : Closeable {
    private val socket = DatagramSocket(0)
    private val random = SecureRandom()
    private var token = ByteArray(0)
    private var left = 0

    val port: Int get() = socket.localPort

    /** A token for the Mac. The previous one stops working. */
    @Synchronized
    fun newToken(): String {
        token = ByteArray(TOKEN_BYTES).also(random::nextBytes)
        left = KNOCKS
        return Base64.getUrlEncoder().withoutPadding().encodeToString(token)
    }

    /**
     * Waits for knocks until it is closed. [answer] returns whether the knock was of any use. Those
     * that were use up the token, so that whoever overhears one cannot keep the phone awake with it.
     */
    fun listen(answer: () -> Boolean) {
        // One byte more than a token, to tell apart what is longer.
        val packet = DatagramPacket(ByteArray(TOKEN_BYTES + 1), TOKEN_BYTES + 1)
        while (true) {
            try {
                packet.length = packet.data.size
                socket.receive(packet)
            } catch (_: IOException) {
                if (socket.isClosed) return
                continue
            }
            if (isGood(packet) && answer()) spend()
        }
    }

    @Synchronized
    private fun isGood(packet: DatagramPacket) =
        left > 0 && MessageDigest.isEqual(packet.data.copyOf(packet.length), token)

    @Synchronized
    private fun spend() {
        left--
    }

    override fun close() = socket.close()

    private companion object {
        const val TOKEN_BYTES = 16

        /** The Mac knocks a few times each time it comes back, in case the first ones get lost. */
        const val KNOCKS = 12
    }
}
