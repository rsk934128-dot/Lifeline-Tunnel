package com.example.service

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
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

object RemoteControlState {
    const val DEFAULT_PORT = 8765

    private val random = SecureRandom()

    private val _isWebServerRunning = MutableStateFlow(false)
    val isWebServerRunning = _isWebServerRunning.asStateFlow()

    private val _serverUrl = MutableStateFlow("http://127.0.0.1:$DEFAULT_PORT")
    val serverUrl = _serverUrl.asStateFlow()

    private val _pairingPin = MutableStateFlow(generateSixDigitPin())
    val pairingPin = _pairingPin.asStateFlow()

    private val _isScreenSharingActive = MutableStateFlow(false)
    val isScreenSharingActive = _isScreenSharingActive.asStateFlow()

    // Live Camera Web Stream State
    private val _isCameraStreamingToWeb = MutableStateFlow(false)
    val isCameraStreamingToWeb = _isCameraStreamingToWeb.asStateFlow()

    private val _remoteCameraFacingBack = MutableStateFlow(true)
    val remoteCameraFacingBack = _remoteCameraFacingBack.asStateFlow()

    private val _remoteCameraTorch = MutableStateFlow(false)
    val remoteCameraTorch = _remoteCameraTorch.asStateFlow()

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
    private val clientLastSeenMap = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val _remoteTabRequest = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val remoteTabRequest = _remoteTabRequest.asSharedFlow()

    private val _commandEvents = MutableSharedFlow<RemoteCommandEvent>(extraBufferCapacity = 32)
    val commandEvents = _commandEvents.asSharedFlow()

    val latestScreenFrame = AtomicReference<ByteArray?>(null)
    val latestCameraFrame = AtomicReference<ByteArray?>(null)
    val latestTelemetry = AtomicReference(RemoteTelemetrySnapshot())

    fun recordWebClient(ip: String?) {
        val cleanIp = ip?.trim()?.removePrefix("/") ?: return
        if (cleanIp.isBlank()) return
        val now = System.currentTimeMillis()
        clientLastSeenMap[cleanIp] = now
        clientLastSeenMap.entries.removeIf { now - it.value > 15_000L }
        _connectedWebClients.value = clientLastSeenMap.keys.sorted()
    }

    fun clearWebClients() {
        clientLastSeenMap.clear()
        _connectedWebClients.value = emptyList()
    }

    private fun generateSixDigitPin(): String {
        val code = 100000 + random.nextInt(900000)
        return code.toString()
    }

    fun regeneratePin(): String {
        val newPin = generateSixDigitPin()
        _pairingPin.value = newPin
        return newPin
    }

    fun setWebServerRunning(running: Boolean) {
        _isWebServerRunning.value = running
        if (running) {
            refreshLocalIpUrl()
        }
    }

    fun setScreenSharingActive(active: Boolean) {
        _isScreenSharingActive.value = active
        if (!active) {
            latestScreenFrame.set(null)
        }
    }

    fun setCameraStreamingToWeb(active: Boolean) {
        _isCameraStreamingToWeb.value = active
        if (!active) {
            latestCameraFrame.set(null)
            _remoteCameraTorch.value = false
        }
    }

    fun setCameraFacingBack(back: Boolean) {
        _remoteCameraFacingBack.value = back
    }

    fun setCameraTorch(enabled: Boolean) {
        _remoteCameraTorch.value = enabled
    }

    fun setFullSmsSyncEnabled(enabled: Boolean) {
        _isFullSmsSyncEnabled.value = enabled
        if (!enabled) {
            _recentDeviceSms.value = emptyList()
        }
    }

    fun setCallSyncEnabled(enabled: Boolean) {
        _isCallSyncEnabled.value = enabled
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

    fun refreshLocalIpUrl(port: Int = DEFAULT_PORT): String {
        val ip = discoverDeviceIpAddress() ?: "127.0.0.1"
        val url = "http://$ip:$port"
        _serverUrl.value = url
        return url
    }

    fun discoverDeviceIpAddress(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallbackIp: String? = null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) {
                            return host
                        }
                        if (fallbackIp == null && !host.startsWith("10.0.0.")) {
                            fallbackIp = host
                        }
                    }
                }
            }
            fallbackIp
        } catch (_: Exception) {
            null
        }
    }
}
