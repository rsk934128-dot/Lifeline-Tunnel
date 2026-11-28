package com.example.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Plays encrypted incoming PCM audio chunks sent from the paired Web Console
 * directly through the phone's loudspeaker (Two-Way Audio Intercom / Walkie-Talkie).
 * Includes anti-lag backlog trimming, sequence deduplication, and low-latency AudioTrack output.
 */
object LifelineIntercomPlayer {
    private const val TAG = "LifelineIntercomPlayer"
    private const val MAX_QUEUED_CHUNKS = 4
    private val audioExecutor = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Volatile
    private var audioTrack: AudioTrack? = null
    @Volatile
    private var activeSampleRate: Int = 8000
    @Volatile
    private var lastChunkAtMs: Long = 0L
    @Volatile
    private var focusManager: AudioManager? = null
    @Volatile
    private var focusRequest: Any? = null
    @Volatile
    private var hasAudioFocus: Boolean = false

    private val pendingChunks = AtomicInteger(0)
    private val lastReceivedSeq = AtomicLong(0L)
    private var idleWatchJob: Job? = null

    fun playPcmBase64(
        pcmBase64: String,
        sampleRate: Int = 8000,
        rmsPct: Int = 0,
        seq: Long = 0L,
        context: Context? = null
    ) {
        if (!RemoteControlState.isIntercomReceiveEnabled.value) {
            return
        }
        if (pcmBase64.isBlank()) return

        if (seq > 0L) {
            val prev = lastReceivedSeq.get()
            if (seq <= prev && prev - seq < 5000L) {
                return
            }
            lastReceivedSeq.set(seq)
        }

        // Prevent runaway playback lag if cellular network delivers a delayed burst of chunks
        if (pendingChunks.get() >= MAX_QUEUED_CHUNKS) {
            return
        }

        val sr = sampleRate.coerceIn(8000, 48000)
        lastChunkAtMs = System.currentTimeMillis()
        RemoteControlState.setIntercomSpeakingToPhone(true, rmsPct)
        context?.applicationContext?.let { requestAudioFocusIfNeeded(it) }
        scheduleIdleAutoStop()

        pendingChunks.incrementAndGet()
        audioExecutor.execute {
            try {
                if (!RemoteControlState.isIntercomReceiveEnabled.value) return@execute
                val bytes = Base64.decode(pcmBase64, Base64.DEFAULT)
                if (bytes.isEmpty()) return@execute

                val track = ensureAudioTrack(sr) ?: return@execute
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    track.play()
                }
                track.write(bytes, 0, bytes.size)
            } catch (e: Exception) {
                Log.w(TAG, "AudioTrack write error: ${e.message}")
            } finally {
                pendingChunks.updateAndGet { c -> if (c > 0) c - 1 else 0 }
            }
        }
    }

    fun stopImmediately() {
        idleWatchJob?.cancel()
        idleWatchJob = null
        lastReceivedSeq.set(0L)
        pendingChunks.set(0)
        RemoteControlState.setIntercomSpeakingToPhone(false, 0)
        audioExecutor.execute {
            releaseTrackInternal()
            abandonAudioFocus()
        }
    }

    private fun scheduleIdleAutoStop() {
        if (idleWatchJob?.isActive == true) return
        idleWatchJob = scope.launch {
            while (true) {
                delay(650L)
                if (System.currentTimeMillis() - lastChunkAtMs > 2400L) {
                    lastReceivedSeq.set(0L)
                    RemoteControlState.setIntercomSpeakingToPhone(false, 0)
                    audioExecutor.execute {
                        releaseTrackInternal()
                        abandonAudioFocus()
                    }
                    break
                }
            }
        }
    }

    private fun requestAudioFocusIfNeeded(appCtx: Context) {
        if (hasAudioFocus) return
        try {
            val am = focusManager ?: (appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager).also {
                focusManager = it
            } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .build()
                val res = am.requestAudioFocus(req)
                if (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    focusRequest = req
                    hasAudioFocus = true
                }
            } else {
                @Suppress("DEPRECATION")
                val res = am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
                if (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    hasAudioFocus = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus request non-fatal: ${e.message}")
        }
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        try {
            val am = focusManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                (focusRequest as? AudioFocusRequest)?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        } finally {
            focusRequest = null
            hasAudioFocus = false
        }
    }

    private fun ensureAudioTrack(sampleRate: Int): AudioTrack? {
        val current = audioTrack
        if (current != null && activeSampleRate == sampleRate && current.state == AudioTrack.STATE_INITIALIZED) {
            return current
        }
        releaseTrackInternal()
        return try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()
            } else {
                AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()
            }
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                activeSampleRate = sampleRate
                audioTrack = track
                track
            } else {
                track.release()
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create AudioTrack: ${e.message}")
            null
        }
    }

    private fun releaseTrackInternal() {
        val t = audioTrack
        audioTrack = null
        if (t != null) {
            try {
                t.pause()
                t.flush()
            } catch (_: Exception) {}
            try {
                t.release()
            } catch (_: Exception) {}
        }
    }
}

