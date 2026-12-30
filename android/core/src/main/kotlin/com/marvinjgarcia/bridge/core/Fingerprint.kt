package com.marvinjgarcia.bridge.core

import java.security.MessageDigest
import java.security.cert.Certificate
import java.util.Base64

/** The SHA-256 of a certificate, which is how a device is recognized. */
class Fingerprint private constructor(private val bytes: ByteArray) {
    /** The first 16 hex characters. It is the name the Mac advertises. */
    val shortId: String get() = bytes.take(8).joinToString("") { "%02x".format(it) }

    override fun equals(other: Any?) = other is Fingerprint && MessageDigest.isEqual(bytes, other.bytes)
    override fun hashCode() = bytes.contentHashCode()

    /** Base64url without padding. */
    override fun toString(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    companion object {
        fun of(certificate: Certificate) =
            Fingerprint(MessageDigest.getInstance("SHA-256").digest(certificate.encoded))

        fun parse(text: String): Fingerprint? = decodeBase64Url(text)?.takeIf { it.size == 32 }?.let(::Fingerprint)
    }
}

internal fun decodeBase64Url(text: String): ByteArray? =
    try {
        Base64.getUrlDecoder().decode(text)
    } catch (_: IllegalArgumentException) {
        null
    }
