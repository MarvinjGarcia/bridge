package com.marvinjgarcia.bridge

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.VolumeShaper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.content.edit
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Makes the phone ring as an alarm, so that it is heard even when it is on silent. It is a sound to
 * find the phone at home, not to wake anybody up: a small bell at a moderate volume that starts
 * low and grows for a few seconds. It stops by itself after a minute.
 */
class Ringer(private val context: Context, private val scope: CoroutineScope) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val preferences = context.getSharedPreferences("ringer", Context.MODE_PRIVATE)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .build()

    private var player: MediaPlayer? = null
    private var timeout: Job? = null

    private val _ringing = MutableStateFlow(false)
    val ringing: StateFlow<Boolean> = _ringing.asStateFlow()

    init {
        // If Android closed the app while it was ringing, the volume is still the one of the ring.
        restoreVolume()
    }

    @Synchronized
    fun start() {
        if (player != null) return
        raiseVolume()
        try {
            player = MediaPlayer.create(context, R.raw.ring, attributes, audio.generateAudioSessionId())?.apply {
                isLooping = true
                setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                createVolumeShaper(GROWING).apply(VolumeShaper.Operation.PLAY)
                start()
            } ?: error("There is no player")
        } catch (e: IllegalStateException) {
            Log.e(BridgeController.TAG, "Could not ring", e)
            return stop()
        }
        audio.requestAudioFocus(focus)
        @Suppress("DEPRECATION") // The replacement needs Android 13, and this one still works.
        vibrator().vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 500), 0), attributes)
        timeout = scope.launch {
            delay(60.seconds)
            stop()
        }
        _ringing.value = true
    }

    @Synchronized
    fun stop() {
        timeout?.cancel()
        timeout = null
        player?.release()
        player = null
        vibrator().cancel()
        audio.abandonAudioFocusRequest(focus)
        restoreVolume()
        _ringing.value = false
    }

    private fun raiseVolume() {
        val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        // Written at once: if the app dies while ringing, the value must be on disk.
        preferences.edit(commit = true) { putInt(PREVIOUS_VOLUME, current) }
        val loudest = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, (loudest * VOLUME).roundToInt().coerceAtLeast(1), 0)
    }

    private fun restoreVolume() {
        val previous = preferences.getInt(PREVIOUS_VOLUME, -1)
        if (previous < 0) return
        audio.setStreamVolume(AudioManager.STREAM_ALARM, previous, 0)
        preferences.edit(commit = true) { remove(PREVIOUS_VOLUME) }
    }

    private fun vibrator(): Vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator

    private companion object {
        const val PREVIOUS_VOLUME = "previous_volume"

        /** How loud it rings, as a part of the loudest an alarm can be. */
        const val VOLUME = 0.65f

        /** The first notes are quiet and the sound reaches its volume little by little. */
        val GROWING: VolumeShaper.Configuration = VolumeShaper.Configuration.Builder()
            .setDuration(5_000)
            .setCurve(floatArrayOf(0f, 1f), floatArrayOf(0.35f, 1f))
            .setInterpolatorType(VolumeShaper.Configuration.INTERPOLATOR_TYPE_LINEAR)
            .build()
    }
}
