package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.receiver.LifelineWatchdogReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Embedded HTTP Web Control Portal server running in a Foreground Service.
 * Allows paired web browsers (LAN / Hotspot / Tunnel) to view live telemetry,
 * consented MediaProjection screen frames, and remotely control Lifeline Tunnel
 * features even after the app UI is minimized or closed.
 */
class LifelineRemoteService : Service() {

    companion object {
        private const val TAG = "LifelineRemoteService"
        const val ACTION_START = "com.example.remote.START"
        const val ACTION_STOP = "com.example.remote.STOP"
        const val ACTION_STOP_SIREN = "com.example.remote.STOP_SIREN"
        const val ACTION_RESTART_CLOUD = "com.example.remote.RESTART_CLOUD"
        const val ACTION_SYNC_CAMERA = "com.example.remote.SYNC_CAMERA"

        private const val CHANNEL_ID = "lifeline_remote_portal_channel"
        private const val NOTIFICATION_ID = 2003

        @Volatile
        private var activeInstance: LifelineRemoteService? = null

        fun start(context: Context) {
            val intent = Intent(context, LifelineRemoteService::class.java).apply {
                action = ACTION_START
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error starting LifelineRemoteService", e)
            }
        }

        fun restartCloudRelay(context: Context) {
            if (!RemoteControlState.isWebServerRunning.value) return
            val intent = Intent(context, LifelineRemoteService::class.java).apply {
                action = ACTION_RESTART_CLOUD
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {}
        }

        fun syncCamera(context: Context) {
            LifelineCameraService.syncState(context)
        }

        fun publishStatusNow() {
            val inst = activeInstance ?: return
            inst.serviceScope.launch {
                inst.cloudRelay?.publishStatus(inst.buildStatusJson())
            }
        }

        fun publishCameraFrameNow(jpegBytes: ByteArray) {
            val inst = activeInstance ?: return
            if (!inst.isViewerActive()) return
            inst.serviceScope.launch {
                val relay = inst.cloudRelay ?: return@launch
                if (relay.canSendMediaFrame()) {
                    relay.publishFrame("camera", jpegBytes)
                }
            }
        }

        fun stop(context: Context) {
            LifelineWatchdogReceiver.cancelWatchdog(context)
            val intent = Intent(context, LifelineRemoteService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping LifelineRemoteService: ${e.message}")
            }
        }

        fun stopSiren(context: Context) {
            val intent = Intent(context, LifelineRemoteService::class.java).apply {
                action = ACTION_STOP_SIREN
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {}
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var cloudPublisherJob: Job? = null
    private var cloudRelay: LifelineCloudRelay? = null
    private var cachedHtml: ByteArray? = null
    private var activeRingtone: Ringtone? = null
    private var phoneStateReceiver: BroadcastReceiver? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var backgroundLocationListener: LocationListener? = null
    private var lastBatterySamplePct: Int = -1
    private var lastBatterySampleAtMs: Long = 0L
    private var emaDischargeRatePctPerHr: Double? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        RemoteControlState.init(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                LifelineWatchdogReceiver.cancelWatchdog(applicationContext)
                stopLocatorSiren()
                stopServer()
                try {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) {}
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_SIREN -> {
                stopLocatorSiren()
                return START_STICKY
            }
            ACTION_RESTART_CLOUD -> {
                startOrSyncCloudRelay(forceRestart = true)
                updateForegroundNotification()
                return START_STICKY
            }
            ACTION_SYNC_CAMERA -> {
                LifelineCameraService.syncState(applicationContext)
                return START_STICKY
            }
            ACTION_START, null -> {
                startWebPortal()
                return START_STICKY
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "System reported FGS timeout; scheduling watchdog revive.")
        if (RemoteControlState.isAutoStartPortal(applicationContext)) {
            LifelineWatchdogReceiver.scheduleImmediateRevive(applicationContext, 3000L)
            LifelineKeepAliveJobService.scheduleImmediateRevive(applicationContext, 3000L)
        }
        stopServer()
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.i(TAG, "App UI removed from recents; LifelineRemoteService stays active 24/7.")
        if (RemoteControlState.isAutoStartPortal(applicationContext)) {
            LifelineWatchdogReceiver.scheduleImmediateRevive(applicationContext, 1000L)
            LifelineKeepAliveJobService.scheduleImmediateRevive(applicationContext, 1200L)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun startWebPortal() {
        val url = RemoteControlState.refreshLocalIpUrl(RemoteControlState.DEFAULT_PORT)
        val pin = RemoteControlState.pairingPin.value
        val notification = buildNotification(url, pin)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "startForeground non-fatal: ${e.message}")
        }

        acquireKeepAliveLocks()
        registerNetworkCallback()
        registerPhoneStateReceiver()
        startBackgroundGpsListener()
        if (RemoteControlState.isAutoStartPortal(applicationContext)) {
            LifelineWatchdogReceiver.schedulePeriodicWatchdog(applicationContext)
            LifelineKeepAliveJobService.schedulePeriodic(applicationContext)
        }
        if (RemoteControlState.isFullSmsSyncEnabled.value) {
            RemoteDeviceBridge.syncDeviceSmsInbox(applicationContext)
        }
        if (RemoteControlState.isCallSyncEnabled.value) {
            RemoteDeviceBridge.syncRecentCallLog(applicationContext)
        }

        startOrSyncCloudRelay(forceRestart = false)
        LifelineCameraService.syncState(applicationContext)

        if (serverSocket != null && serverSocket?.isClosed == false) {
            RemoteControlState.setWebServerRunning(true)
            return
        }

        acceptJob?.cancel()
        acceptJob = serviceScope.launch {
            try {
                val socket = ServerSocket(RemoteControlState.DEFAULT_PORT).apply {
                    reuseAddress = true
                }
                serverSocket = socket
                RemoteControlState.setWebServerRunning(true)
                RemoteControlState.recordActivity("Portal active • Cloud ID: ${RemoteControlState.cloudDeviceId.value}")
                Log.i(TAG, "Remote Web Portal listening on $url (Cloud ID: ${RemoteControlState.cloudDeviceId.value})")

                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch {
                        handleClient(client)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Web Portal ServerSocket error", e)
                RemoteControlState.setWebServerRunning(false)
            }
        }
    }

    private fun isViewerActive(): Boolean {
        return (System.currentTimeMillis() - RemoteControlState.lastCloudViewerPingAt.get()) < 22_000L
    }

    private fun startOrSyncCloudRelay(forceRestart: Boolean = false) {
        if (!RemoteControlState.isCloudRelayEnabled.value) {
            cloudPublisherJob?.cancel()
            cloudPublisherJob = null
            cloudRelay?.stop()
            return
        }
        if (cloudRelay == null) {
            cloudRelay = LifelineCloudRelay(
                scope = serviceScope,
                onCommandReceived = { json ->
                    handleCloudCommand(json)
                },
                onConnectedReady = {
                    cloudRelay?.publishStatus(buildStatusJson())
                }
            )
        }
        val relay = cloudRelay!!
        if (forceRestart || !relay.isStarted()) {
            if (forceRestart) relay.restart() else relay.start()
        } else if (relay.isConnected()) {
            serviceScope.launch { relay.publishStatus(buildStatusJson()) }
        }
        if (cloudPublisherJob?.isActive != true) {
            startCloudPublisherLoop()
        }
    }

    private fun startCloudPublisherLoop() {
        cloudPublisherJob?.cancel()
        cloudPublisherJob = serviceScope.launch {
            var lastSentAudioSeq = 0L
            var lastSentCameraSeq = -1L
            var lastSentScreenSeq = -1L
            var lastSentFeedMode = RemoteControlState.activeCloudFeedMode.get()
            var lastStatusSentAt = 0L
            var lastFrameSentAt = 0L

            while (isActive && RemoteControlState.isCloudRelayEnabled.value) {
                delay(80L)
                val relay = cloudRelay ?: continue
                if (!relay.isConnected()) continue

                val now = System.currentTimeMillis()
                val viewerActive = isViewerActive()
                if (!viewerActive) {
                    if (now - lastStatusSentAt >= 15_000L) {
                        relay.publishStatus(buildStatusJson())
                        lastStatusSentAt = now
                    }
                    continue
                }

                if (RemoteControlState.isMicStreamingToWeb.value) {
                    val newChunks = RemoteControlState.getAudioChunksSince(lastSentAudioSeq)
                    newChunks.forEach { chunk ->
                        relay.publishAudio(chunk)
                        if (chunk.seq > lastSentAudioSeq) lastSentAudioSeq = chunk.seq
                    }
                }

                if (now - lastStatusSentAt >= 3_200L) {
                    relay.publishStatus(buildStatusJson())
                    lastStatusSentAt = now
                }

                val desiredFeed = RemoteControlState.activeCloudFeedMode.get()
                if (desiredFeed != lastSentFeedMode) {
                    lastSentFeedMode = desiredFeed
                    lastSentCameraSeq = -1L
                    lastSentScreenSeq = -1L
                }

                if (now - lastFrameSentAt >= 140L && relay.canSendMediaFrame()) {
                    if (desiredFeed == "camera" && RemoteControlState.isCameraStreamingToWeb.value) {
                        val camSeq = RemoteControlState.cameraFrameSeq.get()
                        if (camSeq != lastSentCameraSeq) {
                            RemoteControlState.latestCameraFrame.get()?.let { frame ->
                                if (relay.publishFrame("camera", frame)) {
                                    lastSentCameraSeq = camSeq
                                    lastFrameSentAt = now
                                }
                            }
                        }
                    } else if (desiredFeed == "screen" && RemoteControlState.isScreenSharingActive.value) {
                        val scrSeq = RemoteControlState.screenFrameSeq.get()
                        if (scrSeq != lastSentScreenSeq) {
                            RemoteControlState.latestScreenFrame.get()?.let { frame ->
                                if (relay.publishFrame("screen", frame)) {
                                    lastSentScreenSeq = scrSeq
                                    lastFrameSentAt = now
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun handleCloudCommand(json: JSONObject) {
        val action = json.optString("action", "").uppercase()
        val viewerId = json.optString("viewerId", "Web")
        val feedMode = json.optString("feedMode", "")
        val previousFeed = RemoteControlState.activeCloudFeedMode.get()
        if (feedMode == "screen" || feedMode == "camera") {
            RemoteControlState.activeCloudFeedMode.set(feedMode)
        }
        RemoteControlState.lastCloudViewerPingAt.set(System.currentTimeMillis())
        RemoteControlState.recordWebClient("Cloud:$viewerId")

        if (action == "VIEWER_PING") {
            cloudRelay?.publishStatus(buildStatusJson())
            if (feedMode != previousFeed || feedMode == "camera") {
                if (feedMode == "camera" && RemoteControlState.isCameraStreamingToWeb.value) {
                    RemoteControlState.latestCameraFrame.get()?.let { cloudRelay?.publishFrame("camera", it) }
                } else if (feedMode == "screen" && RemoteControlState.isScreenSharingActive.value) {
                    RemoteControlState.latestScreenFrame.get()?.let { cloudRelay?.publishFrame("screen", it) }
                }
            }
            return
        }
        if (action == "INTERCOM_AUDIO") {
            LifelineIntercomPlayer.playPcmBase64(
                pcmBase64 = json.optString("pcm", ""),
                sampleRate = json.optInt("sr", 8000),
                rmsPct = json.optInt("rms", 0),
                seq = json.optLong("seq", 0L),
                context = applicationContext
            )
            return
        }
        executeRemoteCommand(json.toString())
        cloudRelay?.publishStatus(buildStatusJson())
    }

    private fun stopServer() {
        LifelineIntercomPlayer.stopImmediately()
        LifelineCameraService.stop(applicationContext)
        stopBackgroundGpsListener()
        unregisterNetworkCallback()
        unregisterPhoneStateReceiver()
        releaseKeepAliveLocks()
        cloudPublisherJob?.cancel()
        cloudPublisherJob = null
        cloudRelay?.stop()
        RemoteControlState.clearWebClients()
        RemoteControlState.setWebServerRunning(false)
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
    }

    @SuppressLint("MissingPermission")
    private fun startBackgroundGpsListener() {
        val fineOk = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseOk = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fineOk && !coarseOk) return

        mainHandler.post {
            if (backgroundLocationListener != null) return@post
            try {
                val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@post
                val updateSnapshot: (Location) -> Unit = { loc ->
                    val prev = RemoteControlState.latestTelemetry.get()
                    RemoteControlState.latestTelemetry.set(
                        prev.copy(latitude = loc.latitude, longitude = loc.longitude)
                    )
                }
                val lastKnown = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                    .mapNotNull { provider -> try { lm.getLastKnownLocation(provider) } catch (_: Exception) { null } }
                    .maxByOrNull { it.time }
                lastKnown?.let(updateSnapshot)

                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        updateSnapshot(location)
                    }
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                backgroundLocationListener = listener
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 30_000L, 15f, listener, Looper.getMainLooper())
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 45_000L, 30f, listener, Looper.getMainLooper())
                }
            } catch (e: Exception) {
                Log.w(TAG, "startBackgroundGpsListener non-fatal: ${e.message}")
            }
        }
    }

    private fun stopBackgroundGpsListener() {
        mainHandler.post {
            backgroundLocationListener?.let { listener ->
                try {
                    val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    lm?.removeUpdates(listener)
                } catch (_: Exception) {}
            }
            backgroundLocationListener = null
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireKeepAliveLocks() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Lifeline::RemotePortal24x7Lock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire()
            }
        } catch (e: Exception) {
            Log.w(TAG, "WakeLock acquire non-fatal: ${e.message}")
        }

        try {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val lockType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(lockType, "Lifeline::RemoteWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        } catch (e: Exception) {
            Log.w(TAG, "WifiLock acquire non-fatal: ${e.message}")
        }
    }

    private fun releaseKeepAliveLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Exception) {}
    }

    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                RemoteControlState.refreshLocalIpUrl(RemoteControlState.DEFAULT_PORT)
                updateForegroundNotification()
                cloudRelay?.reconnectNow()
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                RemoteControlState.refreshLocalIpUrl(RemoteControlState.DEFAULT_PORT)
                if (RemoteControlState.isCloudRelayEnabled.value && cloudRelay?.isConnected() != true) {
                    cloudRelay?.reconnectNow()
                }
            }

            override fun onLost(network: Network) {
                RemoteControlState.refreshLocalIpUrl(RemoteControlState.DEFAULT_PORT)
            }
        }
        try {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, cb)
            networkCallback = cb
        } catch (e: Exception) {
            Log.w(TAG, "registerNetworkCallback non-fatal: ${e.message}")
        }
    }

    private fun unregisterNetworkCallback() {
        networkCallback?.let { cb ->
            try {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {}
        }
        networkCallback = null
    }


    private fun registerPhoneStateReceiver() {
        if (phoneStateReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
                if (!RemoteControlState.isCallSyncEnabled.value) return
                val rawState = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
                @Suppress("DEPRECATION")
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                val mappedState = when (rawState) {
                    TelephonyManager.EXTRA_STATE_RINGING -> "RINGING"
                    TelephonyManager.EXTRA_STATE_OFFHOOK -> "ACTIVE"
                    else -> "IDLE"
                }
                RemoteControlState.updateLiveCallState(mappedState, number)
                if (mappedState == "IDLE") {
                    RemoteDeviceBridge.syncRecentCallLog(applicationContext)
                }
            }
        }
        try {
            val filter = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, filter)
            }
            phoneStateReceiver = receiver
        } catch (e: Exception) {
            Log.w(TAG, "registerPhoneStateReceiver non-fatal: ${e.message}")
        }
    }

    private fun unregisterPhoneStateReceiver() {
        phoneStateReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {}
        }
        phoneStateReceiver = null
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 5000
            val input = socket.getInputStream()
            val reader = BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return

            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            val path = rawTarget.substringBefore("?")
            val query = rawTarget.substringAfter("?", "")

            val headers = mutableMapOf<String, String>()
            var line: String?
            while (reader.readLine().also { line = it } != null && line!!.isNotEmpty()) {
                val idx = line!!.indexOf(':')
                if (idx > 0) {
                    headers[line!!.substring(0, idx).trim().lowercase()] = line!!.substring(idx + 1).trim()
                }
            }

            if (method == "OPTIONS") {
                sendResponse(socket.getOutputStream(), 204, "text/plain", ByteArray(0))
                return
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 65536) ?: 0
            val bodyString = if (contentLength > 0) {
                val buf = CharArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = reader.read(buf, readTotal, contentLength - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                String(buf, 0, readTotal)
            } else ""

            val out = socket.getOutputStream()

            if (method == "GET" && (path == "/" || path == "/index.html")) {
                val htmlBytes = loadPortalHtml()
                sendResponse(out, 200, "text/html; charset=utf-8", htmlBytes)
                return
            }

            // Authenticate API routes using 6-digit Pairing PIN
            val providedPin = headers["x-lifeline-pin"] ?: extractQueryParam(query, "pin")
            if (providedPin != RemoteControlState.pairingPin.value) {
                val errJson = JSONObject().apply {
                    put("error", "INVALID_PIN")
                    put("message", "Invalid or missing 6-digit Pairing PIN")
                }.toString().toByteArray(StandardCharsets.UTF_8)
                sendResponse(out, 401, "application/json; charset=utf-8", errJson)
                return
            }

            RemoteControlState.recordWebClient(socket.inetAddress?.hostAddress)

            when {
                method == "GET" && path == "/api/status" -> {
                    val json = buildStatusJson().toByteArray(StandardCharsets.UTF_8)
                    sendResponse(out, 200, "application/json; charset=utf-8", json)
                }
                method == "GET" && path == "/api/screen.jpg" -> {
                    val frame = RemoteControlState.latestScreenFrame.get()
                    if (RemoteControlState.isScreenSharingActive.value && frame != null) {
                        sendResponse(out, 200, "image/jpeg", frame)
                    } else {
                        sendResponse(out, 204, "text/plain", ByteArray(0))
                    }
                }
                method == "GET" && path == "/api/camera.jpg" -> {
                    val wantsSnapshot = extractQueryParam(query, "snapshot") == "1"
                    val recentSnap = RemoteControlState.latestCameraSnapshot.get()?.takeIf {
                        System.currentTimeMillis() - RemoteControlState.cameraSnapshotAt.get() < 20_000L
                    }
                    val frame = when {
                        wantsSnapshot -> recentSnap ?: RemoteControlState.latestCameraFrame.get()
                        RemoteControlState.isCameraStreamingToWeb.value -> RemoteControlState.latestCameraFrame.get()
                        else -> recentSnap
                    }
                    if (frame != null) {
                        sendResponse(out, 200, "image/jpeg", frame)
                    } else {
                        sendResponse(out, 204, "text/plain", ByteArray(0))
                    }
                }
                method == "GET" && path == "/api/audio" -> {
                    val since = extractQueryParam(query, "since")?.toLongOrNull() ?: 0L
                    val chunks = RemoteControlState.getAudioChunksSince(since)
                    val chunksArr = JSONArray()
                    chunks.forEach { c ->
                        chunksArr.put(JSONObject().apply {
                            put("seq", c.seq)
                            put("sr", c.sampleRate)
                            put("pcm", c.pcmBase64)
                            put("rms", c.rmsPct)
                            put("ts", c.ts)
                        })
                    }
                    val audioResp = JSONObject().apply {
                        put("streaming", RemoteControlState.isMicStreamingToWeb.value)
                        put("rms", RemoteControlState.micLevelPct.value)
                        put("statusNote", RemoteControlState.micStatusNote.value)
                        put("chunks", chunksArr)
                    }.toString().toByteArray(StandardCharsets.UTF_8)
                    sendResponse(out, 200, "application/json; charset=utf-8", audioResp)
                }
                method == "POST" && path == "/api/intercom" -> {
                    val json = if (bodyString.isBlank()) JSONObject() else JSONObject(bodyString)
                    LifelineIntercomPlayer.playPcmBase64(
                        pcmBase64 = json.optString("pcm", ""),
                        sampleRate = json.optInt("sr", 8000),
                        rmsPct = json.optInt("rms", 0),
                        seq = json.optLong("seq", 0L),
                        context = applicationContext
                    )
                    val okResp = """{"ok":true}""".toByteArray(StandardCharsets.UTF_8)
                    sendResponse(out, 200, "application/json; charset=utf-8", okResp)
                }
                method == "POST" && path == "/api/command" -> {
                    val resp = executeRemoteCommand(bodyString)
                    sendResponse(out, 200, "application/json; charset=utf-8", resp.toByteArray(StandardCharsets.UTF_8))
                }
                else -> {
                    val notFound = """{"error":"NOT_FOUND"}""".toByteArray(StandardCharsets.UTF_8)
                    sendResponse(out, 404, "application/json; charset=utf-8", notFound)
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {}
        }
    }

    private fun executeRemoteCommand(bodyJson: String): String {
        return try {
            val json = if (bodyJson.isBlank()) JSONObject() else JSONObject(bodyJson)
            val action = json.optString("action", "").uppercase()
            val param = json.optString("param", "")
            val message = json.optString("message", "")
            val extra = json.optString("extra", "")

            val mesh = BluetoothMeshManager.getInstance(applicationContext)
            var resultMsg = "Executed $action"

            when (action) {
                "START_MESH_SOS" -> {
                    val type = param.ifBlank { "DISTRESS" }
                    val msg = message.ifBlank { "REMOTE SOS TRIGGERED FROM WEB CONSOLE" }
                    val started = mesh.startBroadcastingSos(type, msg, RemoteControlState.latestTelemetry.get().latitude, RemoteControlState.latestTelemetry.get().longitude)
                    LifelineMeshService.syncState(applicationContext)
                    resultMsg = if (started) "Mesh SOS started ($type)" else "Mesh SOS broadcast fallback/permission check"
                }
                "STOP_MESH_SOS" -> {
                    mesh.stopBroadcastingSos()
                    LifelineMeshService.syncState(applicationContext)
                    resultMsg = "Mesh SOS broadcast stopped"
                }
                "START_MESH_SCAN" -> {
                    mesh.startScanning()
                    LifelineMeshService.syncState(applicationContext)
                    resultMsg = "Mesh Radar scanner started"
                }
                "STOP_MESH_SCAN" -> {
                    mesh.stopScanning()
                    LifelineMeshService.syncState(applicationContext)
                    resultMsg = "Mesh Radar scanner stopped"
                }
                "TOGGLE_RELAY" -> {
                    val next = !mesh.isMeshRelayEnabled.value
                    mesh.setMeshRelayEnabled(next)
                    LifelineMeshService.syncState(applicationContext)
                    resultMsg = "Mesh auto-relay ${if (next) "enabled" else "disabled"}"
                }
                "SEND_GSM_SMS" -> {
                    val phone = param.trim()
                    val sosType = extra.ifBlank { "REMOTE SOS" }
                    val note = message.ifBlank { "Emergency alert triggered remotely via Lifeline Web Console." }
                    val coords = RemoteControlState.latestTelemetry.get().let {
                        if (it.latitude != null && it.longitude != null) "${it.latitude}, ${it.longitude}" else null
                    }
                    val ok = SmsTunnelManager.sendDistressSms(applicationContext, phone, sosType, note, coords)
                    resultMsg = if (ok) "GSM SMS sent to $phone" else (SmsTunnelManager.lastSentStatus.value ?: "SMS send failed")
                }
                "TRIGGER_FIND_SIREN" -> {
                    startLocatorSiren()
                    RemoteControlState.setRemoteBannerMessage(message.ifBlank { "🚨 Remote Emergency Siren Triggered from Web Portal!" })
                    resultMsg = "Device siren & vibration started"
                }
                "STOP_FIND_SIREN" -> {
                    stopLocatorSiren()
                    RemoteControlState.setRemoteBannerMessage(null)
                    resultMsg = "Device siren silenced"
                }
                "SHOW_REMOTE_MESSAGE" -> {
                    if (message.isNotBlank()) {
                        RemoteControlState.setRemoteBannerMessage("💬 Web Console: $message")
                        resultMsg = "Banner message displayed on device"
                    }
                }
                "CLEAR_REMOTE_MESSAGE" -> {
                    RemoteControlState.setRemoteBannerMessage(null)
                    resultMsg = "Remote banner cleared"
                }
                "CONNECT_VPN" -> {
                    val prepared = VpnService.prepare(applicationContext) == null
                    if (!prepared) {
                        resultMsg = "VPN consent required on phone once: tap Connect in Tunnel tab on phone"
                    } else {
                        val settings = getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)
                        val serverName = settings.getString("last_vpn_server_name", "Global Gateway") ?: "Global Gateway"
                        val serverIp = settings.getString("last_vpn_server_ip", null)
                        settings.edit().putBoolean("vpn_should_be_active", true).apply()
                        LifelineVpnService.start(applicationContext, serverName, serverIp)
                        resultMsg = "VPN tunnel started ($serverName)"
                    }
                }
                "DISCONNECT_VPN" -> {
                    getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("vpn_should_be_active", false)
                        .apply()
                    LifelineVpnService.stop(applicationContext)
                    resultMsg = "VPN tunnel disconnected"
                }
                "STOP_SCREEN_SHARE" -> {
                    LifelineScreenShareService.stop(applicationContext)
                    resultMsg = "Screen sharing stopped"
                }
                "SWITCH_TAB" -> {
                    if (param.isNotBlank()) {
                        RemoteControlState.emitTabSwitch(param)
                        resultMsg = "Switched app view to $param"
                    }
                }
                "TOGGLE_KILL_SWITCH" -> {
                    val nextKs = !RemoteControlState.isKillSwitchEnabled(applicationContext)
                    RemoteControlState.setKillSwitchEnabled(applicationContext, nextKs)
                    RemoteControlState.emitCommand(RemoteCommandEvent("SET_KILL_SWITCH", nextKs.toString()))
                    resultMsg = "Kill Switch ${if (nextKs) "ARMED (Active)" else "DISARMED"}"
                }
                "TOGGLE_GLOBAL_KILL_SWITCH" -> {
                    val nextKs = if (json.has("enabled")) {
                        json.optBoolean("enabled")
                    } else {
                        !RemoteControlState.isKillSwitchEnabled(applicationContext)
                    }
                    RemoteControlState.setKillSwitchEnabled(applicationContext, nextKs)
                    if (nextKs) {
                        getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean("vpn_should_be_active", false)
                            .apply()
                        LifelineVpnService.stop(applicationContext)
                        RemoteControlState.setRemoteBannerMessage(
                            message.ifBlank { "🚨 GLOBAL KILL SWITCH ARMED — All VPN tunnels & connections severed!" }
                        )
                    } else {
                        RemoteControlState.setRemoteBannerMessage(null)
                    }
                    RemoteControlState.emitCommand(
                        RemoteCommandEvent(
                            action = "SET_KILL_SWITCH",
                            param = nextKs.toString(),
                            extra = if (nextKs) "sever" else ""
                        )
                    )
                    resultMsg = if (nextKs) {
                        "Global Kill Switch ARMED — All tunnels & VPN severed"
                    } else {
                        "Global Kill Switch DISARMED"
                    }
                }
                "SWITCH_CAMERA_LENS" -> {
                    val nextBack = when (param.lowercase()) {
                        "back" -> true
                        "front" -> false
                        else -> !RemoteControlState.remoteCameraFacingBack.value
                    }
                    RemoteControlState.setCameraFacingBack(nextBack)
                    LifelineCameraService.syncState(applicationContext)
                    resultMsg = "Camera lens switched to ${if (nextBack) "BACK" else "FRONT"}"
                }
                "TOGGLE_CAMERA_TORCH" -> {
                    val nextTorch = when (param.lowercase()) {
                        "on" -> true
                        "off" -> false
                        else -> !RemoteControlState.remoteCameraTorch.value
                    }
                    RemoteControlState.setCameraTorch(nextTorch)
                    LifelineCameraService.applyTorchDirect(applicationContext, nextTorch)
                    resultMsg = "Camera flashlight ${if (nextTorch) "ON" else "OFF"}"
                }
                "START_CAMERA_STREAM" -> {
                    val camGranted = ContextCompat.checkSelfPermission(
                        applicationContext,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!camGranted) {
                        RemoteControlState.setCameraStreamingToWeb(false, "PERMISSION_NEEDED")
                        resultMsg = "CAMERA permission required on phone (enable Live Camera toggle in Remote tab)"
                    } else {
                        RemoteControlState.activeCloudFeedMode.set("camera")
                        val started = LifelineCameraService.start(applicationContext)
                        resultMsg = if (started) {
                            "Live camera stream starting on phone"
                        } else {
                            "Android 14+ requires phone tap: notification sent to phone (or enable Camera switch in Remote tab)"
                        }
                    }
                }
                "STOP_CAMERA_STREAM" -> {
                    LifelineCameraService.stop(applicationContext)
                    resultMsg = "Live camera stream stopped"
                }
                "CAPTURE_CAMERA_SNAPSHOT" -> {
                    val camGranted = ContextCompat.checkSelfPermission(
                        applicationContext,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!camGranted) {
                        RemoteControlState.setCameraStatusNote("PERMISSION_NEEDED")
                        resultMsg = "CAMERA permission required on phone (enable Live Camera toggle in Remote tab)"
                    } else {
                        RemoteControlState.activeCloudFeedMode.set("camera")
                        val started = LifelineCameraService.captureSnapshot(applicationContext)
                        resultMsg = if (started) {
                            "Capturing remote camera snapshot..."
                        } else {
                            "Android 14+ requires phone tap: notification sent to phone to capture snapshot"
                        }
                    }
                }
                "START_MIC_STREAM" -> {
                    val micGranted = ContextCompat.checkSelfPermission(
                        applicationContext,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!micGranted) {
                        RemoteControlState.setMicStreamingToWeb(false, "PERMISSION_NEEDED")
                        resultMsg = "RECORD_AUDIO permission required on phone (enable Live Microphone in Remote tab)"
                    } else {
                        val started = LifelineMicService.start(applicationContext)
                        resultMsg = if (started) {
                            "Live microphone audio streaming started"
                        } else {
                            "Android 14+ requires phone tap: notification sent to phone (or enable Mic switch in Remote tab)"
                        }
                    }
                }
                "STOP_MIC_STREAM" -> {
                    LifelineMicService.stop(applicationContext)
                    resultMsg = "Live microphone stream stopped"
                }
                "START_INTERCOM_TALK" -> {
                    if (RemoteControlState.isIntercomReceiveEnabled.value) {
                        resultMsg = "Two-way intercom ready: Web voice playing on phone speaker"
                    } else {
                        resultMsg = "Incoming intercom speaker is muted on phone (toggle ON in Remote tab)"
                    }
                }
                "STOP_INTERCOM_TALK" -> {
                    LifelineIntercomPlayer.stopImmediately()
                    resultMsg = "Intercom talk session ended"
                }
                "SEND_NORMAL_SMS" -> {
                    val (_, msg) = RemoteDeviceBridge.sendStandardSms(applicationContext, param, message)
                    resultMsg = msg
                }
                "REFRESH_SMS_AND_CALLS" -> {
                    val smsOk = androidx.core.content.ContextCompat.checkSelfPermission(
                        applicationContext,
                        android.Manifest.permission.READ_SMS
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    val callOk = androidx.core.content.ContextCompat.checkSelfPermission(
                        applicationContext,
                        android.Manifest.permission.READ_CALL_LOG
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (smsOk && !RemoteControlState.isFullSmsSyncEnabled.value) {
                        RemoteControlState.setFullSmsSyncEnabled(true)
                    }
                    if (callOk && !RemoteControlState.isCallSyncEnabled.value) {
                        RemoteControlState.setCallSyncEnabled(true)
                    }
                    RemoteDeviceBridge.syncDeviceSmsInbox(applicationContext)
                    RemoteDeviceBridge.syncRecentCallLog(applicationContext)
                    resultMsg = if (smsOk || callOk) {
                        "SMS inbox & Call logs refreshed"
                    } else {
                        "Grant SMS / Call permissions in phone Remote tab first"
                    }
                }
                "PLACE_PHONE_CALL" -> {
                    val (_, msg) = RemoteDeviceBridge.initiatePhoneCall(applicationContext, param)
                    resultMsg = msg
                }
                "TRIGGER_CALL_SIGNAL" -> {
                    val caller = param.ifBlank { "WEB CONSOLE" }
                    val msg = message.ifBlank { "Incoming Remote Lifeline Voice/Alert Signal" }
                    SmsTunnelManager.simulateIncomingDistressSignal(
                        applicationContext,
                        caller,
                        extra.ifBlank { "REMOTE CALL ALERT" },
                        msg
                    )
                    resultMsg = "Lifeline call alert triggered on device"
                }
                else -> {
                    resultMsg = "Dispatched $action"
                }
            }

            if (action != "TOGGLE_KILL_SWITCH" && action != "TOGGLE_GLOBAL_KILL_SWITCH") {
                RemoteControlState.emitCommand(RemoteCommandEvent(action, param, message, extra))
            }
            RemoteControlState.recordActivity("$action • $resultMsg")

            JSONObject().apply {
                put("ok", true)
                put("message", resultMsg)
            }.toString()
        } catch (e: Exception) {
            JSONObject().apply {
                put("ok", false)
                put("message", e.localizedMessage ?: "Command failed")
            }.toString()
        }
    }

    private fun buildStatusJson(): String {
        val mesh = BluetoothMeshManager.getInstance(applicationContext)
        val telemetry = RemoteControlState.latestTelemetry.get()

        val beaconsJson = JSONArray()
        mesh.discoveredBeacons.value.take(10).forEach { b ->
            beaconsJson.put(JSONObject().apply {
                put("nodeId", b.nodeId)
                put("type", b.emergencyType)
                put("message", b.message)
                put("distanceMeters", b.distanceMeters.toDouble())
                put("rssi", b.rssi)
            })
        }

        val smsJson = JSONArray()
        SmsTunnelManager.incomingSignalsHistory.value.take(10).forEach { s ->
            smsJson.put(JSONObject().apply {
                put("sender", s.senderNumber)
                put("type", s.sosType)
                put("message", s.message)
                put("coords", s.locationCoords ?: "")
            })
        }

        val logsJson = JSONArray()
        telemetry.recentLogs.take(15).forEach { logsJson.put(it) }

        val deviceSmsJson = JSONArray()
        RemoteControlState.recentDeviceSms.value.take(25).forEach { entry ->
            deviceSmsJson.put(JSONObject().apply {
                put("id", entry.id)
                put("address", entry.address)
                put("body", entry.body)
                put("timestamp", entry.timestamp)
                put("isSent", entry.isSent)
            })
        }

        val callLogsJson = JSONArray()
        RemoteControlState.recentDeviceCalls.value.take(20).forEach { call ->
            callLogsJson.put(JSONObject().apply {
                put("number", call.number)
                put("name", call.name ?: "")
                put("callType", call.callType)
                put("durationSec", call.durationSec)
                put("timestamp", call.timestamp)
            })
        }

        return JSONObject().apply {
            put("nodeId", mesh.myNodeId)
            put("cloudDeviceId", RemoteControlState.cloudDeviceId.value)
            put("cloudRelayStatus", RemoteControlState.cloudRelayStatus.value)
            put("cloudRelayLatencyMs", RemoteControlState.cloudRelayLatencyMs.value ?: JSONObject.NULL)
            val batteryPct = getBatteryLevelPct()
            val charging = isDeviceCharging()
            val dischargeRate = getAverageDischargeRatePctPerHr(batteryPct, charging)
            put("is24x7AlwaysOn", RemoteControlState.isAutoStartPortal(applicationContext))
            put("batteryUnrestricted", RemoteControlState.refreshBatteryOptimizationStatus(applicationContext))
            put("batteryLevel", batteryPct)
            put("isCharging", charging)
            put("batteryDischargeRatePctPerHr", dischargeRate ?: JSONObject.NULL)
            put("networkTransport", getActiveNetworkTransport())
            put("serverTime", System.currentTimeMillis())
            put("deviceName", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")
            put("connectedViewers", RemoteControlState.connectedWebClients.value.size)
            put("serverUrl", RemoteControlState.serverUrl.value)
            put("vpnActive", LifelineVpnService.isVpnActive.value)
            put("vpnServer", LifelineVpnService.activeServerName.value)
            put("protocol", telemetry.protocol)
            put("internetWorking", telemetry.isInternetWorking)
            put("internetPing", telemetry.internetPing ?: JSONObject.NULL)
            put("downloadSpeed", telemetry.downloadSpeed)
            put("uploadSpeed", telemetry.uploadSpeed)
            put("killSwitch", RemoteControlState.isKillSwitchEnabled(applicationContext))
            put("meshAdvertising", mesh.isAdvertisingActive.value)
            put("meshScanning", mesh.isScanningActive.value)
            put("meshRelay", mesh.isMeshRelayEnabled.value)
            put("activeSosType", mesh.activeSosType.value ?: "")
            put("screenSharingActive", RemoteControlState.isScreenSharingActive.value)
            put("cameraStreaming", RemoteControlState.isCameraStreamingToWeb.value)
            put("cameraBack", RemoteControlState.remoteCameraFacingBack.value)
            put("cameraTorch", RemoteControlState.remoteCameraTorch.value)
            put("cameraStatusNote", RemoteControlState.cameraStatusNote.value)
            put("micStreaming", RemoteControlState.isMicStreamingToWeb.value)
            put("micLevelPct", RemoteControlState.micLevelPct.value)
            put("micStatusNote", RemoteControlState.micStatusNote.value)
            put("intercomReceiveEnabled", RemoteControlState.isIntercomReceiveEnabled.value)
            put("intercomSpeakingToPhone", RemoteControlState.isIntercomSpeakingToPhone.value)
            put("intercomSpeakerLevelPct", RemoteControlState.intercomSpeakerLevelPct.value)
            put("fullSmsSyncEnabled", RemoteControlState.isFullSmsSyncEnabled.value)
            put("callSyncEnabled", RemoteControlState.isCallSyncEnabled.value)
            put("liveCallState", RemoteControlState.liveCallState.value)
            put("liveCallNumber", RemoteControlState.liveCallNumber.value ?: "")
            put("sirenActive", RemoteControlState.isRemoteSirenActive.value)
            put("remoteBanner", RemoteControlState.remoteBannerMessage.value ?: "")
            put("backgroundGuardActive", LifelineMeshService.isBackgroundServiceRunning.value)
            put("readiness", buildReadinessJson())
            put("latitude", telemetry.latitude ?: JSONObject.NULL)
            put("longitude", telemetry.longitude ?: JSONObject.NULL)
            put("beacons", beaconsJson)
            put("smsHistory", smsJson)
            put("deviceSms", deviceSmsJson)
            put("callLogs", callLogsJson)
            put("logs", logsJson)
        }.toString()
    }

    private fun buildReadinessJson(): JSONObject {
        val camOk = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val micOk = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val readSmsOk = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        val sendSmsOk = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val readCallOk = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        val placeCallOk = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val gpsOk = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val vpnOk = try { VpnService.prepare(applicationContext) == null } catch (_: Exception) { false }
        val batteryOk = RemoteControlState.refreshBatteryOptimizationStatus(applicationContext)

        return JSONObject().apply {
            put("permCamera", camOk)
            put("permMic", micOk)
            put("permSms", readSmsOk && sendSmsOk)
            put("permCall", readCallOk || placeCallOk)
            put("permGps", gpsOk)
            put("permVpnReady", vpnOk)
            put("permBatteryUnrestricted", batteryOk)
            put("screenConsentActive", RemoteControlState.isScreenSharingActive.value)
        }
    }

    private fun getBatteryLevelPct(): Int {
        return try {
            val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: -1
        } catch (_: Exception) {
            -1
        }
    }

    private fun isDeviceCharging(): Boolean {
        return try {
            val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.isCharging == true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    private fun getAverageDischargeRatePctPerHr(batteryPct: Int, isCharging: Boolean): Double? {
        if (batteryPct !in 1..100) return null
        val now = System.currentTimeMillis()

        if (isCharging) {
            lastBatterySamplePct = -1
            lastBatterySampleAtMs = 0L
            return emaDischargeRatePctPerHr
        }

        if (lastBatterySamplePct < 0) {
            lastBatterySamplePct = batteryPct
            lastBatterySampleAtMs = now
        } else if (batteryPct < lastBatterySamplePct) {
            val elapsedHrs = (now - lastBatterySampleAtMs) / 3_600_000.0
            if (elapsedHrs >= (30.0 / 3600.0)) {
                val instantRate = ((lastBatterySamplePct - batteryPct) / elapsedHrs).coerceIn(0.5, 65.0)
                emaDischargeRatePctPerHr = emaDischargeRatePctPerHr?.let { prev ->
                    (0.4 * instantRate) + (0.6 * prev)
                } ?: instantRate
                lastBatterySamplePct = batteryPct
                lastBatterySampleAtMs = now
            }
        } else if (batteryPct > lastBatterySamplePct) {
            lastBatterySamplePct = batteryPct
            lastBatterySampleAtMs = now
        }

        val hwRate = try {
            val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val currentMicroA = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
            val chargeCounterMicroAh = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: Int.MIN_VALUE
            if (currentMicroA != Int.MIN_VALUE && chargeCounterMicroAh > 0) {
                val absCurrent = kotlin.math.abs(currentMicroA.toLong())
                if (absCurrent in 20_000L..5_000_000L) {
                    val estFullCapacityUah = chargeCounterMicroAh.toDouble() / (batteryPct / 100.0)
                    val rate = (absCurrent.toDouble() / estFullCapacityUah) * 100.0
                    if (rate in 0.5..65.0) rate else null
                } else null
            } else null
        } catch (_: Exception) {
            null
        }

        val combined = when {
            emaDischargeRatePctPerHr != null && hwRate != null -> (emaDischargeRatePctPerHr!! * 0.65) + (hwRate * 0.35)
            emaDischargeRatePctPerHr != null -> emaDischargeRatePctPerHr
            else -> hwRate
        }
        return combined?.let { kotlin.math.round(it * 10.0) / 10.0 }
    }

    private fun getActiveNetworkTransport(): String {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "UNKNOWN"
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "OFFLINE"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WI-FI"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "4G/5G DATA"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
                else -> "ONLINE"
            }
        } catch (_: Exception) {
            "UNKNOWN"
        }
    }

    private fun startLocatorSiren() {
        try {
            RemoteControlState.setRemoteSirenActive(true)
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            activeRingtone?.stop()
            activeRingtone = RingtoneManager.getRingtone(applicationContext, uri)?.apply {
                play()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 600, 300, 600, 300), 0)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                @Suppress("DEPRECATION")
                v?.vibrate(longArrayOf(0, 600, 300, 600, 300), 0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "startLocatorSiren non-fatal: ${e.message}")
        }
    }

    private fun stopLocatorSiren() {
        RemoteControlState.setRemoteSirenActive(false)
        try {
            activeRingtone?.stop()
            activeRingtone = null
        } catch (_: Exception) {}
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.cancel()
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.cancel()
            }
        } catch (_: Exception) {}
    }

    private fun loadPortalHtml(): ByteArray {
        cachedHtml?.let { return it }
        return try {
            val bytes = assets.open("remote_console.html").use { it.readBytes() }
            cachedHtml = bytes
            bytes
        } catch (e: Exception) {
            "<html><body style='background:#0A0E17;color:#00FF9C;font-family:monospace;padding:24px'><h2>Lifeline Tunnel Remote Console</h2><p>Asset loading error: ${e.message}</p></body></html>"
                .toByteArray(StandardCharsets.UTF_8)
        }
    }

    private fun extractQueryParam(query: String, key: String): String? {
        if (query.isBlank()) return null
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                if (k == key) v else null
            } else null
        }.firstOrNull()
    }

    private fun sendResponse(out: OutputStream, status: Int, contentType: String, body: ByteArray) {
        val statusText = when (status) {
            200 -> "OK"
            204 -> "No Content"
            401 -> "Unauthorized"
            404 -> "Not Found"
            else -> "Error"
        }
        val header = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store, no-cache\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Private-Network: true\r\n")
            append("Access-Control-Allow-Headers: Content-Type, X-Lifeline-Pin\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        out.write(header)
        if (body.isNotEmpty()) {
            out.write(body)
        }
        out.flush()
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        stopLocatorSiren()
        stopServer()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateForegroundNotification() {
        try {
            val url = RemoteControlState.refreshLocalIpUrl(RemoteControlState.DEFAULT_PORT)
            val pin = RemoteControlState.pairingPin.value
            val nm = getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIFICATION_ID, buildNotification(url, pin))
        } catch (_: Exception) {}
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Lifeline 24/7 Web Control Portal",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps 24/7 encrypted web console & cloud relay active in background"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(url: String, pin: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            401,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, LifelineRemoteService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            402,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cloudId = RemoteControlState.cloudDeviceId.value
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("🌐 24/7 Web Portal Active • $cloudId")
            .setContentText("PIN: $pin • $url")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(contentPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop 24/7", stopPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
