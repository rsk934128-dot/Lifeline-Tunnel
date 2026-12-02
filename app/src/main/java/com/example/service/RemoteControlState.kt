package com.example.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

data class RemoteCommandEvent(
    val action: String,
    val param: String = "",
    val message: String = "",
    val extra: String = ""
)

data class RemoteTelemetrySnapshot(
    val isInternetWorking: Boolean = true,
    val internetPing: Int? = null,
    val protocol: String = "WIREGUARD",
    val downloadSpeed: String = "0.0 KB/s",
    val uploadSpeed: String = "0.0 KB/s",
    val killSwitchEnabled: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val recentLogs: List<String> = emptyList()
)

data class TelemetryTrendPoint(
    val timestampMs: Long,
    val batteryPct: Float,
    val downloadKbps: Float,
    val uploadKbps: Float
)

data class DeviceSmsEntry(
    val id: Long,
    val address: String,
    val body: String,
    val timestamp: Long,
    val isSent: Boolean
)

data class DeviceCallEntry(
    val number: String,
    val name: String?,
    val callType: String,
    val durationSec: Long,
    val timestamp: Long
)

data class AudioChunkSnapshot(
    val seq: Long,
    val sampleRate: Int,
    val pcmBase64: String,
    val rmsPct: Int,
    val ts: Long
)

object RemoteControlState {
    const val DEFAULT_PORT = 8765
    private const val PREFS_NAME = "lifeline_remote_prefs"
    private const val KEY_DEVICE_ID = "cloud_device_id"
    private const val KEY_PAIRING_PIN = "pairing_pin"
    private const val KEY_CLOUD_RELAY_ENABLED = "cloud_relay_enabled"
    private const val KEY_PORTAL_AUTO_START = "portal_auto_start"
    private const val KEY_SMS_SYNC_ENABLED = "sms_sync_enabled"
    private const val KEY_CALL_SYNC_ENABLED = "call_sync_enabled"
    private const val KEY_CAMERA_STREAM_ENABLED = "camera_stream_enabled"
    private const val KEY_INTERCOM_RECEIVE_ENABLED = "intercom_receive_enabled"

    private val random = SecureRandom()
    @Volatile
    private var appContext: Context? = null

    private val _isWebServerRunning = MutableStateFlow(false)
    val isWebServerRunning = _isWebServerRunning.asStateFlow()

    private val _serverUrl = MutableStateFlow("http://127.0.0.1:$DEFAULT_PORT")
    val serverUrl = _serverUrl.asStateFlow()

    private val _localUrls = MutableStateFlow<List<String>>(emptyList())
    val localUrls = _localUrls.asStateFlow()

    private val _cloudDeviceId = MutableStateFlow(generateDeviceId())
    val cloudDeviceId = _cloudDeviceId.asStateFlow()

    private val _pairingPin = MutableStateFlow(generateSixDigitPin())
    val pairingPin = _pairingPin.asStateFlow()

    private val _isCloudRelayEnabled = MutableStateFlow(true)
    val isCloudRelayEnabled = _isCloudRelayEnabled.asStateFlow()

    private val _cloudRelayStatus = MutableStateFlow("OFFLINE")
    val cloudRelayStatus = _cloudRelayStatus.asStateFlow()

    private val _cloudRelayLatencyMs = MutableStateFlow<Int?>(null)
    val cloudRelayLatencyMs = _cloudRelayLatencyMs.asStateFlow()

    private val _isAlwaysOn24x7 = MutableStateFlow(true)
    val isAlwaysOn24x7 = _isAlwaysOn24x7.asStateFlow()

    private val _killSwitchEnabled = MutableStateFlow(false)
    val killSwitchEnabled = _killSwitchEnabled.asStateFlow()

    private val _isBatteryOptimizationIgnored = MutableStateFlow(false)
    val isBatteryOptimizationIgnored = _isBatteryOptimizationIgnored.asStateFlow()

    private val _isScreenSharingActive = MutableStateFlow(false)
    val isScreenSharingActive = _isScreenSharingActive.asStateFlow()

    // Live Camera Web Stream State
    private val _isCameraStreamingToWeb = MutableStateFlow(false)
    val isCameraStreamingToWeb = _isCameraStreamingToWeb.asStateFlow()

    private val _remoteCameraFacingBack = MutableStateFlow(true)
    val remoteCameraFacingBack = _remoteCameraFacingBack.asStateFlow()

    private val _remoteCameraTorch = MutableStateFlow(false)
    val remoteCameraTorch = _remoteCameraTorch.asStateFlow()

    private val _cameraStatusNote = MutableStateFlow("OFF")
    val cameraStatusNote = _cameraStatusNote.asStateFlow()

    // Live Microphone Web Stream State
    private val _isMicStreamingToWeb = MutableStateFlow(false)
    val isMicStreamingToWeb = _isMicStreamingToWeb.asStateFlow()

    private val _micLevelPct = MutableStateFlow(0)
    val micLevelPct = _micLevelPct.asStateFlow()

    private val _micStatusNote = MutableStateFlow("OFF")
    val micStatusNote = _micStatusNote.asStateFlow()

    // Two-Way Audio Intercom (Web Console Mic -> Phone Speaker)
    private val _isIntercomReceiveEnabled = MutableStateFlow(true)
    val isIntercomReceiveEnabled = _isIntercomReceiveEnabled.asStateFlow()

    private val _isIntercomSpeakingToPhone = MutableStateFlow(false)
    val isIntercomSpeakingToPhone = _isIntercomSpeakingToPhone.asStateFlow()

    private val _intercomSpeakerLevelPct = MutableStateFlow(0)
    val intercomSpeakerLevelPct = _intercomSpeakerLevelPct.asStateFlow()

    // Consented Full SMS & Call Sync States
    private val _isFullSmsSyncEnabled = MutableStateFlow(false)
    val isFullSmsSyncEnabled = _isFullSmsSyncEnabled.asStateFlow()

    private val _isCallSyncEnabled = MutableStateFlow(false)
    val isCallSyncEnabled = _isCallSyncEnabled.asStateFlow()

    private val _liveCallState = MutableStateFlow("IDLE")
    val liveCallState = _liveCallState.asStateFlow()

    private val _liveCallNumber = MutableStateFlow<String?>(null)
    val liveCallNumber = _liveCallNumber.asStateFlow()

    private val _recentDeviceSms = MutableStateFlow<List<DeviceSmsEntry>>(emptyList())
    val recentDeviceSms = _recentDeviceSms.asStateFlow()

    private val _recentDeviceCalls = MutableStateFlow<List<DeviceCallEntry>>(emptyList())
    val recentDeviceCalls = _recentDeviceCalls.asStateFlow()

    private val _isRemoteSirenActive = MutableStateFlow(false)
    val isRemoteSirenActive = _isRemoteSirenActive.asStateFlow()

    private val _remoteBannerMessage = MutableStateFlow<String?>(null)
    val remoteBannerMessage = _remoteBannerMessage.asStateFlow()

    private val _lastRemoteActivity = MutableStateFlow<String?>(null)
    val lastRemoteActivity = _lastRemoteActivity.asStateFlow()

    private val _connectedWebClients = MutableStateFlow<List<String>>(emptyList())
    val connectedWebClients = _connectedWebClients.asStateFlow()
    private val clientLastSeenMap = ConcurrentHashMap<String, Long>()

    private val _remoteTabRequest = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val remoteTabRequest = _remoteTabRequest.asSharedFlow()

    private val _commandEvents = MutableSharedFlow<RemoteCommandEvent>(extraBufferCapacity = 32)
    val commandEvents = _commandEvents.asSharedFlow()

    val latestScreenFrame = AtomicReference<ByteArray?>(null)
    val screenFrameSeq = AtomicLong(0L)
    val latestCameraFrame = AtomicReference<ByteArray?>(null)
    val cameraFrameSeq = AtomicLong(0L)
    val latestCameraSnapshot = AtomicReference<ByteArray?>(null)
    val cameraSnapshotAt = AtomicLong(0L)
    val latestAudioChunk = AtomicReference<AudioChunkSnapshot?>(null)
    val latestTelemetry = AtomicReference(RemoteTelemetrySnapshot())
    val activeCloudFeedMode = AtomicReference("screen")
    val lastCloudViewerPingAt = AtomicLong(0L)
    val isUiCameraOwnerActive = AtomicBoolean(false)

    private const val TELEMETRY_WINDOW_MS = 600_000L // 10 minutes
    private val telemetryHistoryLock = Any()
    private val _telemetryHistory = MutableStateFlow<List<TelemetryTrendPoint>>(emptyList())
    val telemetryHistory = _telemetryHistory.asStateFlow()

    private val _batteryLevelPct = MutableStateFlow(-1)
    val batteryLevelPct = _batteryLevelPct.asStateFlow()

    private val _isDeviceCharging = MutableStateFlow(false)
    val isDeviceCharging = _isDeviceCharging.asStateFlow()

    private val _batteryDischargeRatePctPerHr = MutableStateFlow<Double?>(null)
    val batteryDischargeRatePctPerHr = _batteryDischargeRatePctPerHr.asStateFlow()

    private val audioSeqCounter = AtomicLong(0L)
    private val audioRingLock = Any()
    private val audioRingBuffer = ArrayDeque<AudioChunkSnapshot>(16)

    @Synchronized
    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext != null) {
            refreshBatteryOptimizationStatus(ctx)
            return
        }
        appContext = ctx
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val savedId = prefs.getString(KEY_DEVICE_ID, null)
        if (!savedId.isNullOrBlank()) {
            _cloudDeviceId.value = savedId
        } else {
            prefs.edit().putString(KEY_DEVICE_ID, _cloudDeviceId.value).apply()
        }

        val savedPin = prefs.getString(KEY_PAIRING_PIN, null)
        if (!savedPin.isNullOrBlank() && savedPin.length == 6) {
            _pairingPin.value = savedPin
        } else {
            prefs.edit().putString(KEY_PAIRING_PIN, _pairingPin.value).apply()
        }

        _isCloudRelayEnabled.value = prefs.getBoolean(KEY_CLOUD_RELAY_ENABLED, true)
        val autoStart = prefs.getBoolean(KEY_PORTAL_AUTO_START, true)
        _isAlwaysOn24x7.value = autoStart
        _isIntercomReceiveEnabled.value = prefs.getBoolean(KEY_INTERCOM_RECEIVE_ENABLED, true)

        // Restore SMS & Call sync preferences if permissions remain granted
        val smsGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        if (prefs.getBoolean(KEY_SMS_SYNC_ENABLED, false) && smsGranted) {
            _isFullSmsSyncEnabled.value = true
        }
        val callGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        if (prefs.getBoolean(KEY_CALL_SYNC_ENABLED, false) && callGranted) {
            _isCallSyncEnabled.value = true
        }
        val camGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (prefs.getBoolean(KEY_CAMERA_STREAM_ENABLED, false) && camGranted) {
            _isCameraStreamingToWeb.value = true
        }

        val appSettings = ctx.getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)
        val ks = appSettings.getBoolean("kill_switch_enabled", false)
        _killSwitchEnabled.value = ks
        latestTelemetry.set(latestTelemetry.get().copy(killSwitchEnabled = ks))

        refreshBatteryOptimizationStatus(ctx)
        refreshLocalIpUrl()
    }

    fun refreshBatteryOptimizationStatus(context: Context): Boolean {
        val ignoring = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } else {
            true
        }
        _isBatteryOptimizationIgnored.value = ignoring
        return ignoring
    }

    fun isAutoStartPortal(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_PORTAL_AUTO_START, true)
    }

    fun setAutoStartPortal(context: Context, enabled: Boolean) {
        _isAlwaysOn24x7.value = enabled
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_PORTAL_AUTO_START, enabled).apply()
    }

    fun isKillSwitchEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("kill_switch_enabled", _killSwitchEnabled.value)
        _killSwitchEnabled.value = enabled
        return enabled
    }

    fun setKillSwitchEnabled(context: Context, enabled: Boolean) {
        _killSwitchEnabled.value = enabled
        val prefs = context.applicationContext.getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("kill_switch_enabled", enabled).apply()
        val current = latestTelemetry.get()
        latestTelemetry.set(current.copy(killSwitchEnabled = enabled))
    }

    fun setCloudRelayEnabled(enabled: Boolean) {
        _isCloudRelayEnabled.value = enabled
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_CLOUD_RELAY_ENABLED, enabled)?.apply()
        if (!enabled) {
            _cloudRelayStatus.value = "OFFLINE"
        }
    }

    fun setCloudRelayStatus(status: String) {
        _cloudRelayStatus.value = status
        if (status != "CONNECTED") {
            _cloudRelayLatencyMs.value = null
        }
    }

    fun setCloudRelayLatencyMs(latencyMs: Int?) {
        _cloudRelayLatencyMs.value = latencyMs?.coerceAtLeast(1)
    }

    fun recordWebClient(label: String?) {
        val clean = label?.trim()?.removePrefix("/") ?: return
        if (clean.isBlank()) return
        val now = System.currentTimeMillis()
        clientLastSeenMap[clean] = now
        clientLastSeenMap.entries.removeIf { now - it.value > 18_000L }
        _connectedWebClients.value = clientLastSeenMap.keys.sorted()
    }

    fun clearWebClients() {
        clientLastSeenMap.clear()
        _connectedWebClients.value = emptyList()
    }

    private fun generateDeviceId(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val suffix = (1..6).map { chars[random.nextInt(chars.length)] }.joinToString("")
        return "LF-$suffix"
    }

    private fun generateSixDigitPin(): String {
        val code = 100000 + random.nextInt(900000)
        return code.toString()
    }

    fun regeneratePin(): String {
        val newPin = generateSixDigitPin()
        _pairingPin.value = newPin
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_PAIRING_PIN, newPin)?.apply()
        return newPin
    }

    fun setWebServerRunning(running: Boolean) {
        _isWebServerRunning.value = running
        if (running) {
            refreshLocalIpUrl()
        } else {
            _cloudRelayStatus.value = "OFFLINE"
        }
    }

    fun setScreenSharingActive(active: Boolean) {
        _isScreenSharingActive.value = active
        if (!active) {
            latestScreenFrame.set(null)
        }
    }

    fun pushScreenFrame(jpegBytes: ByteArray) {
        latestScreenFrame.set(jpegBytes)
        screenFrameSeq.incrementAndGet()
    }

    fun pushCameraFrame(jpegBytes: ByteArray, alsoSaveSnapshot: Boolean = false) {
        latestCameraFrame.set(jpegBytes)
        cameraFrameSeq.incrementAndGet()
        if (alsoSaveSnapshot) {
            latestCameraSnapshot.set(jpegBytes)
            cameraSnapshotAt.set(System.currentTimeMillis())
        }
    }

    fun setCameraStreamingToWeb(
        active: Boolean,
        statusNote: String = if (active) "STARTING" else "OFF"
    ) {
        _isCameraStreamingToWeb.value = active
        _cameraStatusNote.value = statusNote
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_CAMERA_STREAM_ENABLED, active)?.apply()
        if (!active) {
            latestCameraFrame.set(null)
            _remoteCameraTorch.value = false
        }
    }

    fun setCameraStatusNote(note: String) {
        _cameraStatusNote.value = note
    }

    fun setCameraFacingBack(back: Boolean) {
        _remoteCameraFacingBack.value = back
        if (!back) {
            _remoteCameraTorch.value = false
        }
    }

    fun setCameraTorch(enabled: Boolean) {
        _remoteCameraTorch.value = enabled
    }

    fun setMicStreamingToWeb(active: Boolean, statusNote: String = if (active) "LIVE" else "OFF") {
        _isMicStreamingToWeb.value = active
        _micStatusNote.value = statusNote
        if (!active) {
            _micLevelPct.value = 0
            latestAudioChunk.set(null)
            synchronized(audioRingLock) {
                audioRingBuffer.clear()
            }
        }
    }

    fun setMicStatusNote(note: String) {
        _micStatusNote.value = note
    }

    fun setIntercomReceiveEnabled(enabled: Boolean) {
        _isIntercomReceiveEnabled.value = enabled
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_INTERCOM_RECEIVE_ENABLED, enabled)?.apply()
        if (!enabled) {
            _isIntercomSpeakingToPhone.value = false
            _intercomSpeakerLevelPct.value = 0
        }
    }

    fun setIntercomSpeakingToPhone(active: Boolean, rmsPct: Int) {
        _isIntercomSpeakingToPhone.value = active
        _intercomSpeakerLevelPct.value = if (active) rmsPct.coerceIn(0, 100) else 0
    }

    fun pushAudioChunk(sampleRate: Int, pcmBase64: String, rmsPct: Int) {
        val nextSeq = audioSeqCounter.incrementAndGet()
        val snap = AudioChunkSnapshot(
            seq = nextSeq,
            sampleRate = sampleRate,
            pcmBase64 = pcmBase64,
            rmsPct = rmsPct.coerceIn(0, 100),
            ts = System.currentTimeMillis()
        )
        _micLevelPct.value = snap.rmsPct
        latestAudioChunk.set(snap)
        synchronized(audioRingLock) {
            if (audioRingBuffer.size >= 24) {
                audioRingBuffer.removeFirst()
            }
            audioRingBuffer.addLast(snap)
        }
    }

    fun getAudioChunksSince(sinceSeq: Long): List<AudioChunkSnapshot> {
        synchronized(audioRingLock) {
            if (sinceSeq <= 0L) {
                return audioRingBuffer.takeLast(3)
            }
            return audioRingBuffer.filter { it.seq > sinceSeq }
        }
    }

    fun setFullSmsSyncEnabled(enabled: Boolean) {
        _isFullSmsSyncEnabled.value = enabled
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_SMS_SYNC_ENABLED, enabled)?.apply()
        if (!enabled) {
            _recentDeviceSms.value = emptyList()
        }
    }

    fun setCallSyncEnabled(enabled: Boolean) {
        _isCallSyncEnabled.value = enabled
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_CALL_SYNC_ENABLED, enabled)?.apply()
        if (!enabled) {
            _recentDeviceCalls.value = emptyList()
            _liveCallState.value = "IDLE"
            _liveCallNumber.value = null
        }
    }

    fun updateLiveCallState(state: String, number: String?) {
        _liveCallState.value = state
        if (!number.isNullOrBlank()) {
            _liveCallNumber.value = number
        } else if (state == "IDLE") {
            _liveCallNumber.value = null
        }
    }

    fun updateRecentDeviceSms(items: List<DeviceSmsEntry>) {
        _recentDeviceSms.value = items
    }

    fun prependIncomingDeviceSms(entry: DeviceSmsEntry) {
        val updated = (listOf(entry) + _recentDeviceSms.value)
            .distinctBy { "${it.address}_${it.timestamp}_${it.body}" }
            .take(30)
        _recentDeviceSms.value = updated
    }

    fun updateRecentDeviceCalls(items: List<DeviceCallEntry>) {
        _recentDeviceCalls.value = items
    }

    fun setRemoteSirenActive(active: Boolean) {
        _isRemoteSirenActive.value = active
    }

    fun setRemoteBannerMessage(message: String?) {
        _remoteBannerMessage.value = message
    }

    fun recordActivity(activity: String) {
        _lastRemoteActivity.value = activity
    }

    fun emitTabSwitch(tabKey: String) {
        _remoteTabRequest.tryEmit(tabKey)
    }

    fun emitCommand(event: RemoteCommandEvent) {
        _commandEvents.tryEmit(event)
    }

    fun recordTelemetrySample(
        batteryPct: Int,
        isCharging: Boolean,
        dischargeRatePctPerHr: Double?,
        downloadKbps: Float,
        uploadKbps: Float,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        if (batteryPct in 0..100) {
            _batteryLevelPct.value = batteryPct
        }
        _isDeviceCharging.value = isCharging
        if (dischargeRatePctPerHr != null && dischargeRatePctPerHr > 0.0) {
            _batteryDischargeRatePctPerHr.value = dischargeRatePctPerHr
        }

        val safeBattery = if (batteryPct in 0..100) {
            batteryPct.toFloat()
        } else {
            _telemetryHistory.value.lastOrNull()?.batteryPct ?: 0f
        }
        val safeDl = downloadKbps.coerceAtLeast(0f)
        val safeUl = uploadKbps.coerceAtLeast(0f)

        synchronized(telemetryHistoryLock) {
            val cutoff = timestampMs - TELEMETRY_WINDOW_MS
            val existing = _telemetryHistory.value.filter { it.timestampMs >= cutoff }
            val last = existing.lastOrNull()
            val updated = if (last != null && (timestampMs - last.timestampMs) < 2_000L) {
                existing.dropLast(1) + TelemetryTrendPoint(
                    timestampMs = timestampMs,
                    batteryPct = safeBattery,
                    downloadKbps = safeDl,
                    uploadKbps = safeUl
                )
            } else {
                (existing + TelemetryTrendPoint(
                    timestampMs = timestampMs,
                    batteryPct = safeBattery,
                    downloadKbps = safeDl,
                    uploadKbps = safeUl
                )).takeLast(180)
            }
            _telemetryHistory.value = updated
        }
    }

    fun refreshLocalIpUrl(port: Int = DEFAULT_PORT): String {
        val discovered = discoverAllDeviceIpAddresses()
        val urls = discovered.map { "http://$it:$port" }
        _localUrls.value = urls
        val primary = urls.firstOrNull() ?: "http://127.0.0.1:$port"
        _serverUrl.value = primary
        return primary
    }

    fun discoverAllDeviceIpAddresses(): List<String> {
        val preferred = mutableListOf<String>()
        val secondary = mutableListOf<String>()
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (name.startsWith("tun") || name.startsWith("dummy")) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (host.startsWith("10.0.0.")) continue
                        val isLanIface = name.startsWith("wlan") ||
                            name.startsWith("ap") ||
                            name.startsWith("swlan") ||
                            name.startsWith("rndis") ||
                            name.startsWith("eth")
                        val isPrivateLanIp = host.startsWith("192.168.") ||
                            host.startsWith("172.")
                        if (isLanIface || isPrivateLanIp) {
                            preferred.add(host)
                        } else if (!name.startsWith("rmnet") && !host.startsWith("100.")) {
                            secondary.add(host)
                        }
                    }
                }
            }
            (preferred + secondary).distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }
}
