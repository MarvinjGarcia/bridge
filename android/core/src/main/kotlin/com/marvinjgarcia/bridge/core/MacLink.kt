package com.marvinjgarcia.bridge.core

import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.SocketFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager
import kotlinx.serialization.SerializationException

/** The key of this phone and the self-signed certificate that carries it. */
class PhoneIdentity(val key: PrivateKey, val certificate: X509Certificate)

/** The Mac understood the request and said no. `code` is one of the errors of the protocol. */
class RefusedException(val code: String) : IOException("The Mac refused: $code")

/** An encrypted connection to a Mac that carries whole messages. Its calls block. */
class MacLink private constructor(private val socket: SSLSocket) : Closeable {
    private val input = DataInputStream(socket.inputStream.buffered())
    private val output = socket.outputStream

    fun send(message: Message) {
        val body = message.toJson().toByteArray()
        val frame = ByteBuffer.allocate(4 + body.size).putInt(body.size).put(body).array()
        synchronized(output) {
            output.write(frame)
            output.flush()
        }
    }

    fun receive(): Message {
        val length = input.readInt()
        if (length !in 1..MAX_LENGTH) throw IOException("Message of $length bytes")
        val body = ByteArray(length)
        input.readFully(body)
        try {
            return Message.fromJson(body.decodeToString())
        } catch (e: SerializationException) {
            throw IOException("Unreadable message", e)
        }
    }

    /** Shows the secret of the code. Returns the name of the Mac. */
    fun pair(secret: String, phoneName: String): String {
        send(Message.Pair(secret, phoneName))
        return when (val answer = receive()) {
            is Message.Paired -> tidyName(answer.name)
            is Message.Error -> throw RefusedException(answer.code)
            else -> throw IOException("Unexpected answer")
        }
    }

    /** Starts a session. Returns the name of the Mac. */
    fun greet(phoneName: String): String {
        send(Message.Hello(PROTOCOL_VERSION, phoneName))
        val answer = try {
            receive()
        } catch (e: EOFException) {
            throw IOException("The Mac hung up", e)
        }
        // From now on the Mac speaks at least once in this time, or the connection is dead.
        socket.soTimeout = SILENCE_LIMIT_MS
        return when (answer) {
            is Message.Hello -> tidyName(answer.name)
            is Message.Error -> throw RefusedException(answer.code)
            else -> throw IOException("Unexpected answer")
        }
    }

    override fun close() {
        try {
            socket.close()
        } catch (_: IOException) {
            // It was already broken.
        }
    }

    companion object {
        private const val MAX_LENGTH = 65_536
        private const val CONNECT_TIMEOUT_MS = 3_000
        private const val ANSWER_TIMEOUT_MS = 10_000
        private const val SILENCE_LIMIT_MS = 240_000

        /** Connects only if the other side owns the certificate with that fingerprint. */
        fun open(
            endpoint: Endpoint,
            mac: Fingerprint,
            identity: PhoneIdentity,
            sockets: SocketFactory = SocketFactory.getDefault(),
        ): MacLink {
            val context = SSLContext.getInstance("TLS")
            context.init(arrayOf(OneKey(identity)), arrayOf(OneMac(mac)), null)

            val plain: Socket = sockets.createSocket()
            try {
                plain.connect(InetSocketAddress(endpoint.address, endpoint.port), CONNECT_TIMEOUT_MS)
                plain.tcpNoDelay = true
                val secure = context.socketFactory
                    .createSocket(plain, endpoint.address, endpoint.port, true) as SSLSocket
                secure.enabledProtocols = arrayOf("TLSv1.3")
                secure.soTimeout = ANSWER_TIMEOUT_MS
                secure.startHandshake()
                return MacLink(secure)
            } catch (e: Exception) {
                plain.close()
                throw e
            }
        }
    }
}

/** Trusts a single certificate. TLS proves that the other side owns its key. */
private class OneMac(private val expected: Fingerprint) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        if (Fingerprint.of(chain.first()) != expected) throw CertificateException("This is not the paired Mac")
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String): Unit =
        throw CertificateException("The phone is never the server")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/** Always presents the certificate of this phone. */
private class OneKey(private val identity: PhoneIdentity) : X509ExtendedKeyManager() {
    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
    override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) =
        ALIAS

    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
    override fun getCertificateChain(alias: String?) = arrayOf(identity.certificate)
    override fun getPrivateKey(alias: String?) = identity.key
    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null

    private companion object {
        const val ALIAS = "phone"
    }
}
