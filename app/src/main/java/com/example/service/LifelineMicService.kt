package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Consented Foreground Microphone Capture Service (`foregroundServiceType="microphone"`).
 * Streams compact 8kHz mono 16-bit PCM chunks (~250ms per packet) to RemoteControlState
 * for playback on the paired Web Console (both Cloud WSS & LAN HTTP).
 */
class LifelineMicService : Service() {

    companion object {
        private const val TAG = "LifelineMicService"
        const val ACTION_START = "com.example.mic.START"
        const val ACTION_STOP = "com.example.mic.STOP"

        private const val CHANNEL_ID = "lifeline_mic_channel"
        private const val NOTIFICATION_ID = 2004
        private const val PROMPT_NOTIFICATION_ID = 2005

        fun start(context: Context): Boolean {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                RemoteControlState.setMicStreamingToWeb(false, "PERMISSION_NEEDED")
                return false
            }
            val intent = Intent(context, LifelineMicService::class.java).apply {
                action = ACTION_START
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (e: Exception) {
                Log.w(TAG, "Cannot start mic FGS from background: ${e.message}")
                RemoteControlState.setMicStreamingToWeb(false, "OPEN_APP_OR_TAP_NOTIF")
                postEnableMicPromptNotification(context)
                false
            }
        }

        fun stop(context: Context) {
            RemoteControlState.setMicStreamingToWeb(false, "OFF")
            val intent = Intent(context, LifelineMicService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        fun postEnableMicPromptNotification(context: Context) {
            try {
                createChannelIfNeeded(context)
                val startIntent = Intent(context, LifelineMicService::class.java).apply {
                    action = ACTION_START
                }
                val startPending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    PendingIntent.getForegroundService(
                        context,
                        505,
                        startIntent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                } else {
                    PendingIntent.getService(
                        context,
                        505,
                        startIntent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                }

                val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setContentTitle("🎙️ Web Console Requested Live Microphone")
                    .setContentText("Tap here to activate Live Mic Stream safely (Android 14+).")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentIntent(startPending)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()

                val nm = context.getSystemService(NotificationManager::class.java)
                nm?.notify(PROMPT_NOTIFICATION_ID, notif)
            } catch (e: Exception) {
                Log.w(TAG, "Prompt notification skipped: ${e.message}")
            }
        }

        private fun createChannelIfNeeded(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Lifeline Live Microphone Stream",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Streams consented live microphone audio to your paired Web Console"
                }
                val manager = context.getSystemService(NotificationManager::class.java)
                manager?.createNotificationChannel(channel)
            }
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var captureJob: Job? = null
    @Volatile
    private var audioRecord: AudioRecord? = null
    private var micWakeLock: PowerManager.WakeLock? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    override fun onCreate() {
        super.onCreate()
        createChannelIfNeeded(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCapture()
                try {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) {}
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val nm = getSystemService(NotificationManager::class.java)
                nm?.cancel(PROMPT_NOTIFICATION_ID)
                beginForegroundCapture()
            }
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun beginForegroundCapture() {
        val granted = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            RemoteControlState.setMicStreamingToWeb(false, "PERMISSION_NEEDED")
            stopSelf()
            return
        }

        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Microphone startForeground denied by Android OS: ${e.message}")
            RemoteControlState.setMicStreamingToWeb(false, "OPEN_APP_OR_TAP_NOTIF")
            postEnableMicPromptNotification(applicationContext)
            stopSelf()
            return
        }

        if (captureJob?.isActive == true) {
            RemoteControlState.setMicStreamingToWeb(true, "LIVE")
            return
        }

        captureJob = serviceScope.launch {
            var captureRate = 16000
            var minBuf = AudioRecord.getMinBufferSize(
                captureRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                captureRate = 8000
                minBuf = AudioRecord.getMinBufferSize(
                    captureRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            }
            if (minBuf <= 0) minBuf = 4096

            var recorder: AudioRecord? = null
            try {
                recorder = createAudioRecord(captureRate, minBuf * 2)
                if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder?.release()
                    captureRate = 8000
                    val min8 = AudioRecord.getMinBufferSize(
                        8000,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(2048)
                    recorder = createAudioRecord(8000, min8 * 2)
                }

                if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder?.release()
                    RemoteControlState.setMicStreamingToWeb(false, "MIC_BUSY_OR_UNAVAILABLE")
                    stopSelf()
                    return@launch
                }

                audioRecord = recorder
                attachAudioEffects(recorder.audioSessionId)
                acquireMicWakeLock()
                recorder.startRecording()
                RemoteControlState.setMicStreamingToWeb(true, "LIVE")
                RemoteControlState.recordActivity("🎙️ Live Microphone streaming started (${captureRate}Hz -> 8kHz • 160ms)")
                LifelineRemoteService.publishStatusNow()

                // Read ~160ms per chunk (even sample count for crisp 16kHz -> 8kHz downsampling)
                val samplesPerChunk = ((captureRate * 160) / 1000).let { if (it % 2 != 0) it + 1 else it }
                val shortBuf = ShortArray(samplesPerChunk)
                val outBytes = ByteArray((if (captureRate == 16000) samplesPerChunk / 2 else samplesPerChunk) * 2)

                while (isActive && RemoteControlState.isMicStreamingToWeb.value) {
                    var offset = 0
                    while (offset < samplesPerChunk && isActive && RemoteControlState.isMicStreamingToWeb.value) {
                        val read = recorder.read(shortBuf, offset, samplesPerChunk - offset)
                        if (read > 0) {
                            offset += read
                        } else if (read == 0) {
                            delay(10)
                        } else {
                            break
                        }
                    }
                    if (offset <= 0) {
                        delay(50)
                        continue
                    }

                    var sumSq = 0.0
                    var outIdx = 0
                    if (captureRate == 16000) {
                        val pairs = offset / 2
                        for (i in 0 until pairs) {
                            val s1 = shortBuf[i * 2].toInt()
                            val s2 = shortBuf[i * 2 + 1].toInt()
                            val avg = ((s1 + s2) / 2).toShort()
                            sumSq += (avg * avg).toDouble()
                            val v = avg.toInt()
                            outBytes[outIdx++] = (v and 0xFF).toByte()
                            outBytes[outIdx++] = ((v ushr 8) and 0xFF).toByte()
                        }
                    } else {
                        for (i in 0 until offset) {
                            val v = shortBuf[i].toInt()
                            sumSq += (v * v).toDouble()
                            outBytes[outIdx++] = (v and 0xFF).toByte()
                            outBytes[outIdx++] = ((v ushr 8) and 0xFF).toByte()
                        }
                    }

                    if (outIdx > 0) {
                        val sampleCount = outIdx / 2
                        val rms = sqrt(sumSq / sampleCount.coerceAtLeast(1))
                        val rmsPct = ((rms / 6500.0) * 100.0).toInt().coerceIn(0, 100)
                        val b64 = Base64.encodeToString(outBytes, 0, outIdx, Base64.NO_WRAP)
                        RemoteControlState.pushAudioChunk(8000, b64, rmsPct)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Audio capture error: ${e.message}")
                RemoteControlState.setMicStreamingToWeb(false, "MIC_ERROR")
                LifelineRemoteService.publishStatusNow()
            } finally {
                releaseAudioEffects()
                releaseMicWakeLock()
                try {
                    recorder?.stop()
                } catch (_: Exception) {}
                try {
                    recorder?.release()
                } catch (_: Exception) {}
                audioRecord = null
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireMicWakeLock() {
        try {
            if (micWakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                micWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Lifeline::MicCaptureLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (micWakeLock?.isHeld == false) {
                micWakeLock?.acquire()
            }
        } catch (_: Exception) {}
    }

    private fun releaseMicWakeLock() {
        try {
            if (micWakeLock?.isHeld == true) {
                micWakeLock?.release()
            }
        } catch (_: Exception) {}
    }

    private fun attachAudioEffects(sessionId: Int) {
        releaseAudioEffects()
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
        } catch (_: Exception) {}
        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
        } catch (_: Exception) {}
    }

    private fun releaseAudioEffects() {
        try { echoCanceler?.release() } catch (_: Exception) {}
        echoCanceler = null
        try { noiseSuppressor?.release() } catch (_: Exception) {}
        noiseSuppressor = null
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(sampleRate: Int, bufferBytes: Int): AudioRecord? {
        return try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun stopCapture() {
        RemoteControlState.setMicStreamingToWeb(false, "OFF")
        LifelineRemoteService.publishStatusNow()
        captureJob?.cancel()
        captureJob = null
        releaseAudioEffects()
        releaseMicWakeLock()
        try {
            audioRecord?.stop()
        } catch (_: Exception) {}
        try {
            audioRecord?.release()
        } catch (_: Exception) {}
        audioRecord = null
    }

    override fun onDestroy() {
        stopCapture()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            501,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, LifelineMicService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            502,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("🎙️ Live Microphone Active")
            .setContentText("Streaming encrypted live audio to paired Web Console")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(contentPending)
            .addAction(android.R.drawable.ic_media_pause, "Stop Mic", stopPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
