package com.marvinjgarcia.bridge.core

import java.net.URLDecoder

/** What the QR code of the Mac says. */
data class PairingCode(
    val macName: String,
    val fingerprint: Fingerprint,
    val secret: String,
    val endpoints: List<Endpoint>,
) {
    /** It carries the secret, which must not end up in a log. */
    override fun toString() = "PairingCode"

    sealed interface Result {
        data class Valid(val code: PairingCode) : Result
        data object NotACode : Result
        data object NewerVersion : Result
    }

    companion object {
        private const val PREFIX = "bridge://pair?"
        private const val SECRET_BYTES = 16
        private const val MAX_ADDRESSES = 8

        fun parse(text: String): Result {
            if (!text.startsWith(PREFIX)) return Result.NotACode
            val fields = text.removePrefix(PREFIX).split("&").associate {
                val value = try {
                    URLDecoder.decode(it.substringAfter("=", ""), "UTF-8")
                } catch (_: IllegalArgumentException) {
                    return Result.NotACode
                }
                it.substringBefore("=") to value
            }

            val version = fields["v"]?.toIntOrNull() ?: return Result.NotACode
            if (version != PROTOCOL_VERSION) return Result.NewerVersion

            val fingerprint = fields["fp"]?.let(Fingerprint::parse) ?: return Result.NotACode
            val secret = fields["s"]?.takeIf { decodeBase64Url(it)?.size == SECRET_BYTES } ?: return Result.NotACode
            val port = fields["p"]?.toIntOrNull()?.takeIf { it in 1..65_535 } ?: return Result.NotACode
            val endpoints = fields["a"].orEmpty().split(",")
                .filter(::isIpv4)
                .take(MAX_ADDRESSES)
                .map { Endpoint(it, port) }
            return Result.Valid(PairingCode(tidyName(fields["n"].orEmpty()), fingerprint, secret, endpoints))
        }

        /** Only addresses, never host names, so that a code cannot start a DNS query. */
        private fun isIpv4(text: String): Boolean {
            val parts = text.split(".")
            return parts.size == 4 && parts.all { part ->
                part.length in 1..3 && part.all { it in '0'..'9' } && part.toInt() <= 255
            }
        }
    }
}

data class Endpoint(val address: String, val port: Int)

/** Names come from the other device, so they are cut and cleaned before showing them. */
fun tidyName(name: String): String =
    name.filterNot(Char::isISOControl).trim().take(64).ifEmpty { "Mac" }
