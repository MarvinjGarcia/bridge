package com.marvinjgarcia.bridge.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic

const val PROTOCOL_VERSION = 1

/** The messages of `docs/protocol.md`. */
@Serializable
sealed interface Message {
    @Serializable
    @SerialName("pair")
    data class Pair(val secret: String, val name: String) : Message

    @Serializable
    @SerialName("paired")
    data class Paired(val name: String) : Message

    @Serializable
    @SerialName("hello")
    data class Hello(val version: Int, val name: String) : Message

    @Serializable
    @SerialName("battery")
    data class Battery(val level: Int, val charging: Boolean) : Message

    @Serializable
    @SerialName("ring")
    data object Ring : Message

    @Serializable
    @SerialName("stop_ring")
    data object StopRing : Message

    @Serializable
    @SerialName("ring_state")
    data class RingState(val ringing: Boolean) : Message

    @Serializable
    @SerialName("ping")
    data object Ping : Message

    @Serializable
    @SerialName("pong")
    data object Pong : Message

    @Serializable
    @SerialName("unpair")
    data object Unpair : Message

    @Serializable
    @SerialName("push")
    data class Push(val id: String, val count: Int, val bytes: Long? = null) : Message

    @Serializable
    @SerialName("pull")
    data class Pull(val id: String) : Message

    @Serializable
    @SerialName("offer")
    data class Offer(val id: String, val count: Int, val bytes: Long? = null) : Message

    @Serializable
    @SerialName("go")
    data object Go : Message

    @Serializable
    @SerialName("file")
    data class File(val name: String, val size: Long? = null) : Message

    @Serializable
    @SerialName("received")
    data object Received : Message

    @Serializable
    @SerialName("cancel")
    data class Cancel(val id: String, val reason: String? = null) : Message

    @Serializable
    @SerialName("error")
    data class Error(val code: String) : Message

    /** A type this version does not know. It must be ignored. */
    @Serializable
    @SerialName("unknown")
    data object Unknown : Message

    fun toJson(): String = format.encodeToString(serializer(), this)

    companion object {
        private val format = Json {
            ignoreUnknownKeys = true
            serializersModule = SerializersModule {
                polymorphic(Message::class) { defaultDeserializer { Unknown.serializer() } }
            }
        }

        fun fromJson(json: String): Message = format.decodeFromString(serializer(), json)
    }
}
