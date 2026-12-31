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

/** An encrypted connection to a Mac that carries whole messages, and pieces of files. Its calls block. */
class MacLink private constructor(private val socket: SSLSocket) : Closeable {
    private val input = DataInputStream(socket.inputStream.buffered())
    private val output = socket.outputStream

    fun send(message: Message) {
        val body = message.toJson().toByteArray()
        // The Mac would hang up.
        if (body.size > MAX_LENGTH) throw IOException("Message of ${body.size} bytes")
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

    /** Takes files to the Mac. It needs a connection of its own. Returns when the Mac has saved them. */
    fun push(id: String, files: List<OutgoingFile>, listener: TransferListener) {
        val sizes = files.map { it.size }
        carry(Message.Push(id, files.size, if (null in sizes) null else sizes.sumOf { it ?: 0 }), files, listener)
    }

    /**
     * Takes an image, a PNG or a JPEG, to the clipboard of the Mac. It needs a connection of its own.
     * Returns when the Mac has it ready to paste.
     */
    fun pushPicture(id: String, picture: ByteArray) {
        val file = OutgoingFile("image", picture.size.toLong()) { picture.inputStream() }
        carry(Message.ClipPush(id, picture.size.toLong()), listOf(file), null)
    }

    private fun carry(opening: Message, files: List<OutgoingFile>, listener: TransferListener?) {
        socket.soTimeout = STALL_LIMIT_MS
        send(opening)
        expect<Message.Go>()

        // The length goes just before the piece, so that both leave together.
        val frame = ByteArray(4 + CHUNK)
        for (file in files) {
            listener?.started(file.name)
            reading { file.open() }.use { input ->
                send(Message.File(file.name, file.size))
                while (true) {
                    val length = reading { input.read(frame, 4, CHUNK) }
                    if (length < 0) break
                    if (length == 0) continue
                    sendPiece(frame, length)
                    listener?.moved(length)
                }
                sendPiece(frame, 0)
            }
        }
        expect<Message.Received>()
    }

    /**
     * Brings the image of an offer, which the Mac copied. It needs a connection of its own. More
     * than [limit] bytes, or than the offer said, ends it.
     */
    fun pullPicture(offer: Message.ClipOffer, limit: Int): ByteArray {
        if (offer.bytes !in 1..limit) throw IOException("An image of ${offer.bytes} bytes")
        val picture = java.io.ByteArrayOutputStream(offer.bytes.toInt())
        pull(Message.Offer(offer.id, 1, offer.bytes), null) { _, _ ->
            object : Draft {
                override fun write(piece: ByteArray, length: Int) {
                    if (picture.size() + length > offer.bytes) throw IOException("More than the offer said")
                    picture.write(piece, 0, length)
                }
                override fun keep() = Unit
                override fun close() = Unit
            }
        }
        return picture.toByteArray()
    }

    /** Brings the files of an offer. It needs a connection of its own. */
    fun pull(offer: Message.Offer, listener: TransferListener?, create: (name: String, folder: String?) -> Draft) {
        socket.soTimeout = STALL_LIMIT_MS
        send(Message.Pull(offer.id))
        var piece = ByteArray(CHUNK)
        repeat(offer.count) {
            val file = expect<Message.File>()
            val name = safeFileName(file.name)
            listener?.started(name)
            saving { create(name, safeFolder(file.folder)) }.use { draft ->
                while (true) {
                    val length = input.readInt()
                    if (length !in 0..CHUNK_LIMIT) throw IOException("Piece of $length bytes")
                    if (length == 0) break
                    if (length > piece.size) piece = ByteArray(length)
                    input.readFully(piece, 0, length)
                    saving { draft.write(piece, length) }
                    listener?.moved(length)
                }
                saving { draft.keep() }
            }
        }
        send(Message.Received)
    }

    private fun sendPiece(frame: ByteArray, length: Int) {
        ByteBuffer.wrap(frame).putInt(length)
        synchronized(output) {
            output.write(frame, 0, 4 + length)
            output.flush()
        }
    }

    private inline fun <reified T : Message> expect(): T = when (val answer = receive()) {
        is T -> answer
        is Message.Error -> throw RefusedException(answer.code)
        else -> throw IOException("Unexpected answer")
    }

    /** Other apps provide the files, and they can fail in any way. */
    private inline fun <T> reading(work: () -> T): T = try {
        work()
    } catch (e: Exception) {
        throw TransferException(TransferException.Reason.CANNOT_READ, e)
    }

    private inline fun <T> saving(work: () -> T): T = try {
        work()
    } catch (e: TransferException) {
        throw e
    } catch (e: Exception) {
        throw TransferException(TransferException.Reason.CANNOT_SAVE, e)
    }

    override fun close() {
        try {
            socket.close()
        } catch (_: IOException) {
            // It was already broken.
        }
    }

    companion object {
        /** Enough for the longest text, even if JSON needs more than one byte for some characters. */
        private const val MAX_LENGTH = 1_048_576
        private const val CONNECT_TIMEOUT_MS = 3_000
        private const val ANSWER_TIMEOUT_MS = 10_000
        private const val SILENCE_LIMIT_MS = 240_000
        private const val STALL_LIMIT_MS = 30_000

        /** The size of the pieces to send, and the largest one to accept. */
        private const val CHUNK = 131_072
        private const val CHUNK_LIMIT = 1_048_576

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
