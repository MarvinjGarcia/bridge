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
    data class Pair(val secret: String, val name: String) : Message {
        override fun toString() = "Pair"
    }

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
    data class File(val name: String, val size: Long? = null, val folder: String? = null) : Message

    @Serializable
    @SerialName("received")
    data object Received : Message

    @Serializable
    @SerialName("cancel")
    data class Cancel(val id: String, val reason: String? = null) : Message

    /** A text for the clipboard. `sensitive` is for passwords, which should not be shown nor kept. */
    @Serializable
    @SerialName("clip")
    data class Clip(val text: String, val sensitive: Boolean = false) : Message {
        val fits get() = text.isNotEmpty() && text.toByteArray().size <= LIMIT

        /** What the user copies must not end up in a log. */
        override fun toString() = "Clip(${text.length} characters)"

        companion object {
            /** In bytes. Android cannot put much more in its clipboard. */
            const val LIMIT = 262_144
        }
    }

    /** The text is already in the clipboard. */
    @Serializable
    @SerialName("copied")
    data object Copied : Message

    /** An image that was copied on the Mac. The phone goes for it with [Pull], as for a file. */
    @Serializable
    @SerialName("clip_offer")
    data class ClipOffer(val id: String, val bytes: Long) : Message

    /** An image for the clipboard of the Mac. It opens a connection of its own, like [Push]. */
    @Serializable
    @SerialName("clip_push")
    data class ClipPush(val id: String, val bytes: Long) : Message

    /** A one-time code that arrived in a notification. */
    @Serializable
    @SerialName("code")
    data class Code(val text: String) : Message {
        override fun toString() = "Code"
    }

    /** The address of a web page to open, as it came. `WebLink` says whether it is one. */
    @Serializable
    @SerialName("open")
    data class Open(val url: String) : Message {
        /** What the user reads must not end up in a log. */
        override fun toString() = "Open"
    }

    /** The page is already open on the Mac. */
    @Serializable
    @SerialName("opened")
    data class Opened(val later: Boolean = false) : Message

    /** The Mac is going to sleep. It will knock when it wakes up. */
    @Serializable
    @SerialName("sleeping")
    data object Sleeping : Message

    /** Asks the Mac to show itself over Bluetooth with this identifier, or to stop if there is none. */
    @Serializable
    @SerialName("announce")
    data class Announce(val id: String? = null) : Message

    /** The Mac is already showing itself, unless it has a problem. */
    @Serializable
    @SerialName("announcing")
    data class Announcing(val problem: String? = null) : Message

    /** Where this phone listens for a knock of the Mac, and what the knock has to say. */
    @Serializable
    @SerialName("knock")
    data class Knock(val port: Int, val token: String) : Message {
        /** The token is only for the Mac. */
        override fun toString() = "Knock"
    }

    /**
     * What is playing on the phone. Without `playing` there is nothing to control. `next` and
     * `previous` say whether the app that plays it can go to the next one and to the previous one.
     */
    @Serializable
    @SerialName("music")
    data class Music(
        val title: String? = null,
        val artist: String? = null,
        val playing: Boolean? = null,
        val next: Boolean = false,
        val previous: Boolean = false,
        /** The name of its cover, which travels apart in an [Art], and only once. */
        val art: String? = null,
    ) : Message {
        /** What the user listens to must not end up in a log. */
        override fun toString() = "Music"
    }

    /** The cover that a [Music] names: a small JPEG in base64. Its name changes when the picture does. */
    @Serializable
    @SerialName("art")
    data class Art(val id: String, val jpeg: String) : Message {
        override fun toString() = "Art"
    }

    /** The keys of the player of the phone that the Mac can press. */
    @Serializable
    @SerialName("play")
    data object Play : Message

    @Serializable
    @SerialName("pause")
    data object Pause : Message

    @Serializable
    @SerialName("next")
    data object Next : Message

    @Serializable
    @SerialName("previous")
    data object Previous : Message

    /**
     * What an app the user chose says in a notification. The same `id` again replaces what the Mac
     * shows. `reply` says whether it can be answered with a text, and `icon` names the icon of the
     * app, which travels apart in an [Icon], and only once.
     */
    @Serializable
    @SerialName("notification")
    data class Notification(
        val id: String,
        val app: String,
        val title: String? = null,
        val text: String? = null,
        val reply: Boolean = false,
        val icon: String? = null,
        /** A mark of who or what it is about. An answer brings it back; see [Reply]. */
        val chat: String? = null,
    ) : Message {
        /** What the user is told must not end up in a log. */
        override fun toString() = "Notification"
    }

    /** That notification is no longer on the phone. */
    @Serializable
    @SerialName("notification_gone")
    data class NotificationGone(val id: String) : Message

    /** The ones that are still on the phone. Any other the Mac shows is old. */
    @Serializable
    @SerialName("notifications")
    data class Notifications(val ids: List<String>) : Message

    /** The icon that a [Notification] names: a small PNG in base64. */
    @Serializable
    @SerialName("icon")
    data class Icon(val id: String, val png: String) : Message {
        override fun toString() = "Icon"
    }

    /**
     * What the user answers from the Mac to a notification. `chat` is the mark the notification
     * had when the answer was written: apps reuse notifications, and an answer must never reach
     * someone else.
     */
    @Serializable
    @SerialName("reply")
    data class Reply(val id: String, val text: String, val chat: String? = null) : Message {
        override fun toString() = "Reply"
    }

    /** The answer is already with the app. */
    @Serializable
    @SerialName("replied")
    data class Replied(val id: String) : Message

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
