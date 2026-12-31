package com.marvinjgarcia.bridge

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.marvinjgarcia.bridge.core.Message
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

data class MusicState(
    /** The user wants it, although the permission may be missing. */
    val wanted: Boolean = false,
    /** Android lets the app see what other apps play. */
    val allowed: Boolean = false,
)

/**
 * Tells the Mac what is playing on this phone and presses the keys the Mac asks for. It is off until
 * the user turns it on.
 *
 * It needs the permission to read notifications, although it reads none: see [NotificationAccess].
 */
class Music(private val context: Context, private val controller: BridgeController) {
    private val preferences = context.getSharedPreferences("music", Context.MODE_PRIVATE)
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(MusicState())
    val state: StateFlow<MusicState> = _state.asStateFlow()

    private val _shown = MutableStateFlow<Message.Music?>(null)

    /** What the Mac sees now, for the screen of the phone. Null while nobody tells the Mac. */
    val shown: StateFlow<Message.Music?> = _shown.asStateFlow()

    /** The player the Mac sees now, and its cover. */
    @Volatile
    private var chosen: MediaController? = null

    @Volatile
    private var cover: Cover? = null

    init {
        refresh()
    }

    fun refresh() = _state.update {
        it.copy(wanted = preferences.getBoolean(WANTED, false), allowed = controller.access.isGranted)
    }

    fun turnOn() {
        want(true)
        if (!_state.value.allowed) controller.access.ask()
    }

    fun turnOff() = want(false)

    private fun want(wanted: Boolean) {
        preferences.edit { putBoolean(WANTED, wanted) }
        refresh()
    }

    /**
     * What is playing now and each time it changes, for as long as someone collects it. A cover goes
     * just before the first music that names it, and not again while it is the same one.
     */
    fun changes(): Flow<Message> = flow {
        var sent: String? = null
        music().collect { music ->
            val cover = cover?.takeIf { it.id == music.art }
            if (cover != null && cover.id != sent) {
                emit(Message.Art(cover.id, cover.jpeg))
                sent = cover.id
            }
            // Without its picture the name is of no use to the Mac.
            emit(if (cover == null) music.copy(art = null) else music)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private fun music(): Flow<Message.Music> = state
        .map { it.wanted && it.allowed }
        .distinctUntilChanged()
        .flatMapLatest { if (it) watch() else flowOf(Message.Music()) }
        // An app changes the title, the artist and the state one after the other.
        .debounce(QUIET)
        .distinctUntilChanged()
        .onEach { _shown.value = it }
        .onCompletion { _shown.value = null }

    /** Presses a key of the player the Mac sees. */
    fun press(key: Message) {
        if (!_state.value.wanted) return
        val keys = chosen?.transportControls ?: return
        controller.crossed(Traffic.TO_PHONE)
        when (key) {
            Message.Play -> keys.play()
            Message.Pause -> keys.pause()
            Message.Next -> keys.skipToNext()
            Message.Previous -> keys.skipToPrevious()
            else -> Unit
        }
    }

    /** Follows every player that is open. Everything here runs in the main thread. */
    private fun watch(): Flow<Message.Music> = callbackFlow {
        var players = emptyList<Player>()

        fun report() {
            // Android puts first the one that would get the keys of some headphones.
            val player = players.firstOrNull { it.playing } ?: players.firstOrNull { it.title != null }
            chosen = player?.controller
            cover = player?.cover
            trySend(player?.toMessage() ?: Message.Music())
        }

        fun follow(open: List<MediaController>) {
            val known = players.associateBy { it.controller.sessionToken }
            val next = open.map { known[it.sessionToken] ?: Player(it, ::report) }
            (players - next.toSet()).forEach(Player::close)
            players = next
            report()
        }

        val listener = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }
        try {
            sessions.addOnActiveSessionsChangedListener(listener, controller.access.listener, main)
            follow(sessions.getActiveSessions(controller.access.listener))
        } catch (_: SecurityException) {
            // The user took the permission away while the app was in the background.
            trySend(Message.Music())
            refresh()
        }
        awaitClose {
            sessions.removeOnActiveSessionsChangedListener(listener)
            players.forEach(Player::close)
            chosen = null
            cover = null
        }
    }.conflate().flowOn(Dispatchers.Main)

    /** One player and the last it said. Asking it each time would bring its cover along. */
    private inner class Player(val controller: MediaController, private val changed: () -> Unit) :
        MediaController.Callback() {
        var title: String? = null
        var artist: String? = null
        var cover: Cover? = null
        var playing = false
        var actions = 0L

        init {
            read(controller.metadata)
            read(controller.playbackState)
            controller.registerCallback(this, main)
        }

        fun close() = controller.unregisterCallback(this)

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            read(metadata)
            changed()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            read(state)
            changed()
        }

        private fun read(metadata: MediaMetadata?) {
            // The description already chooses between the names each app uses for the same thing.
            val description = metadata?.description
            title = description?.title.clean()
            artist = description?.subtitle.clean()
            cover = description?.iconBitmap?.let(Cover::of)
        }

        private fun read(state: PlaybackState?) {
            playing = state?.isActive == true
            actions = state?.actions ?: 0
        }

        fun toMessage() = Message.Music(
            title = title,
            artist = artist,
            playing = playing,
            next = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
            previous = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
            art = cover?.id,
        )
    }

    private companion object {
        const val WANTED = "wanted"
        const val TEXT_LIMIT = 200
        val QUIET = 200.milliseconds

        fun CharSequence?.clean(): String? = this?.toString()?.trim()?.take(TEXT_LIMIT)?.ifEmpty { null }
    }
}
