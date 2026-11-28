package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Dedicated Consented Foreground Camera Service (`foregroundServiceType="camera"`).
 * Owns headless CameraX streaming & one-shot snapshot capture cleanly without colliding
 * with AiVisionScreen's foreground CameraX Preview/ImageCapture use cases.
 */
class LifelineCameraService : Service() {

    companion object {
        private const val TAG = "LifelineCameraService"
        const val ACTION_START = "com.example.camera.START"
        const val ACTION_STOP = "com.example.camera.STOP"
        const val ACTION_SYNC = "com.example.camera.SYNC"
        const val ACTION_SNAPSHOT = "com.example.camera.SNAPSHOT"
        const val ACTION_PAUSE_FOR_UI = "com.example.camera.PAUSE_FOR_UI"

        private const val CHANNEL_ID = "lifeline_camera_channel"
        private const val NOTIFICATION_ID = 2006
        private const val PROMPT_NOTIFICATION_ID = 2007

        @Volatile
        private var activeInstance: LifelineCameraService? = null

        fun start(context: Context): Boolean {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                RemoteControlState.setCameraStreamingToWeb(false, "PERMISSION_NEEDED")
                LifelineRemoteService.publishStatusNow()
                return false
            }

            RemoteControlState.setCameraStreamingToWeb(true, "STARTING")
            LifelineRemoteService.publishStatusNow()

            val intent = Intent(context, LifelineCameraService::class.java).apply {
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
                Log.w(TAG, "Cannot start camera FGS from background: ${e.message}")
                RemoteControlState.setCameraStreamingToWeb(false, "OPEN_APP_OR_TAP_NOTIF")
                postEnableCameraPromptNotification(context)
                LifelineRemoteService.publishStatusNow()
                false
            }
        }

        fun stop(context: Context) {
            RemoteControlState.setCameraStreamingToWeb(false, "OFF")
            LifelineRemoteService.publishStatusNow()
            if (activeInstance == null) return
            val intent = Intent(context, LifelineCameraService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                activeInstance?.stopHeadlessCameraAndSelf()
            }
        }

        fun stopForUiTakeover(context: Context) {
            activeInstance?.let { instance ->
                instance.unbindHeadlessCameraOnly()
                val intent = Intent(context, LifelineCameraService::class.java).apply {
                    action = ACTION_PAUSE_FOR_UI
                }
                try {
                    context.startService(intent)
                } catch (_: Exception) {}
            }
        }

        fun syncState(context: Context) {
            val wantStream = RemoteControlState.isCameraStreamingToWeb.value
            val uiOwnsCamera = RemoteControlState.isUiCameraOwnerActive.get()
            if (wantStream && !uiOwnsCamera) {
                val instance = activeInstance
                if (instance != null) {
                    val intent = Intent(context, LifelineCameraService::class.java).apply {
                        action = ACTION_SYNC
                    }
                    try {
                        context.startService(intent)
                    } catch (_: Exception) {
                        instance.bindHeadlessCamera(oneShotMode = false)
                    }
                } else {
                    start(context)
                }
            } else if (!wantStream) {
                stop(context)
            } else {
                stopForUiTakeover(context)
            }
        }

        fun captureSnapshot(context: Context): Boolean {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                RemoteControlState.setCameraStatusNote("PERMISSION_NEEDED")
                LifelineRemoteService.publishStatusNow()
                return false
            }

            if (RemoteControlState.isUiCameraOwnerActive.get()) {
                val existing = RemoteControlState.latestCameraFrame.get()
                if (existing != null) {
                    RemoteControlState.pushCameraFrame(existing, alsoSaveSnapshot = true)
                    LifelineRemoteService.publishCameraFrameNow(existing)
                    return true
                }
            }

            val intent = Intent(context, LifelineCameraService::class.java).apply {
                action = ACTION_SNAPSHOT
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (e: Exception) {
                Log.w(TAG, "Cannot start snapshot FGS from background: ${e.message}")
                RemoteControlState.setCameraStatusNote("OPEN_APP_OR_TAP_NOTIF")
                postEnableCameraPromptNotification(context)
                LifelineRemoteService.publishStatusNow()
                false
            }
        }

        fun applyTorchDirect(context: Context, enabled: Boolean) {
            val inst = activeInstance
            if (inst != null && inst.boundCamera != null) {
                inst.applyTorch(enabled)
                return
            }
            try {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
                val backId = cm.cameraIdList.firstOrNull { id ->
                    val chars = cm.getCameraCharacteristics(id)
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK &&
                        chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                } ?: return
                cm.setTorchMode(backId, enabled)
            } catch (_: Exception) {}
        }

        fun postEnableCameraPromptNotification(context: Context) {
            try {
                createChannelIfNeeded(context)
                val startIntent = Intent(context, LifelineCameraService::class.java).apply {
                    action = ACTION_START
                }
                val startPending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    PendingIntent.getForegroundService(
                        context,
                        605,
                        startIntent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                } else {
                    PendingIntent.getService(
                        context,
                        605,
                        startIntent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                }

                val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setContentTitle("📷 Web Console Requested Live Camera")
                    .setContentText("Tap here to activate Live Camera Stream safely (Android 14+).")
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
                    "Lifeline Live Camera Stream",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Streams consented live camera frames to your paired Web Console"
                }
                val manager = context.getSystemService(NotificationManager::class.java)
                manager?.createNotificationChannel(channel)
            }
        }
    }

    private class ServiceCameraLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry

        init {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        fun moveToResumed() {
            if (registry.currentState == Lifecycle.State.CREATED) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            }
            if (registry.currentState == Lifecycle.State.STARTED) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
        }

        fun moveToStopped() {
            if (registry.currentState == Lifecycle.State.RESUMED) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            }
            if (registry.currentState == Lifecycle.State.STARTED) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            }
        }

        fun destroy() {
            moveToStopped()
            if (registry.currentState != Lifecycle.State.DESTROYED) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val cameraLifecycle = ServiceCameraLifecycleOwner()

    @Volatile
    private var boundCamera: Camera? = null
    @Volatile
    private var boundUseCase: ImageAnalysis? = null
    @Volatile
    private var boundLensFacingBack: Boolean? = null
    private var snapshotJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        RemoteControlState.init(applicationContext)
        createChannelIfNeeded(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                snapshotJob?.cancel()
                RemoteControlState.setCameraStreamingToWeb(false, "OFF")
                stopHeadlessCameraAndSelf()
                LifelineRemoteService.publishStatusNow()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_FOR_UI -> {
                snapshotJob?.cancel()
                stopHeadlessCameraAndSelf()
                return START_NOT_STICKY
            }
            ACTION_SNAPSHOT -> {
                val nm = getSystemService(NotificationManager::class.java)
                nm?.cancel(PROMPT_NOTIFICATION_ID)
                if (!promoteToCameraForeground()) {
                    return START_NOT_STICKY
                }
                runOneShotSnapshot()
                return START_NOT_STICKY
            }
            ACTION_SYNC -> {
                if (!RemoteControlState.isCameraStreamingToWeb.value || RemoteControlState.isUiCameraOwnerActive.get()) {
                    stopHeadlessCameraAndSelf()
                    return START_NOT_STICKY
                }
                if (!promoteToCameraForeground()) {
                    return START_NOT_STICKY
                }
                bindHeadlessCamera(oneShotMode = false)
                return START_STICKY
            }
            ACTION_START, null -> {
                val nm = getSystemService(NotificationManager::class.java)
                nm?.cancel(PROMPT_NOTIFICATION_ID)
                if (!promoteToCameraForeground()) {
                    return START_NOT_STICKY
                }
                if (!RemoteControlState.isCameraStreamingToWeb.value) {
                    RemoteControlState.setCameraStreamingToWeb(true, "STARTING")
                }
                if (RemoteControlState.isUiCameraOwnerActive.get()) {
                    RemoteControlState.setCameraStatusNote("LIVE_UI")
                    stopHeadlessCameraAndSelf()
                    return START_NOT_STICKY
                }
                bindHeadlessCamera(oneShotMode = false)
                return START_STICKY
            }
        }
        return START_STICKY
    }

    private fun promoteToCameraForeground(): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            RemoteControlState.setCameraStreamingToWeb(false, "PERMISSION_NEEDED")
            LifelineRemoteService.publishStatusNow()
            stopSelf()
            return false
        }

        return try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Camera startForeground denied by Android OS: ${e.message}")
            RemoteControlState.setCameraStreamingToWeb(false, "OPEN_APP_OR_TAP_NOTIF")
            postEnableCameraPromptNotification(applicationContext)
            LifelineRemoteService.publishStatusNow()
            stopSelf()
            false
        }
    }

    private fun bindHeadlessCamera(oneShotMode: Boolean) {
        mainHandler.post {
            if (RemoteControlState.isUiCameraOwnerActive.get()) {
                unbindHeadlessCameraImmediate()
                return@post
            }
            if (!oneShotMode && !RemoteControlState.isCameraStreamingToWeb.value) {
                unbindHeadlessCameraImmediate()
                return@post
            }

            val wantBack = RemoteControlState.remoteCameraFacingBack.value
            val alreadyBoundSameLens = boundCamera != null && boundUseCase != null && boundLensFacingBack == wantBack && !oneShotMode
            if (alreadyBoundSameLens) {
                applyTorchImmediate(RemoteControlState.remoteCameraTorch.value && wantBack)
                RemoteControlState.setCameraStatusNote("LIVE")
                LifelineRemoteService.publishStatusNow()
                return@post
            }

            try {
                val future = ProcessCameraProvider.getInstance(applicationContext)
                future.addListener({
                    try {
                        if (RemoteControlState.isUiCameraOwnerActive.get()) return@addListener
                        if (!oneShotMode && !RemoteControlState.isCameraStreamingToWeb.value) return@addListener

                        val provider = future.get()
                        boundUseCase?.let { old ->
                            try { provider.unbind(old) } catch (_: Exception) {}
                        }
                        boundUseCase = null
                        boundCamera = null

                        cameraLifecycle.moveToResumed()
                        val selector = if (wantBack) {
                            CameraSelector.DEFAULT_BACK_CAMERA
                        } else {
                            CameraSelector.DEFAULT_FRONT_CAMERA
                        }
                        RemoteDeviceBridge.resetCameraFrameThrottle()
                        val analyzer = RemoteDeviceBridge.buildCameraAnalysisUseCase(
                            executor = cameraExecutor,
                            bypassStreamCheck = oneShotMode,
                            minIntervalMs = 150L,
                            onFrameCaptured = { jpegBytes ->
                                if (oneShotMode || RemoteControlState.isCameraStreamingToWeb.value) {
                                    RemoteControlState.setCameraStatusNote("LIVE")
                                    LifelineRemoteService.publishCameraFrameNow(jpegBytes)
                                }
                            }
                        )
                        val cam = provider.bindToLifecycle(cameraLifecycle, selector, analyzer)
                        boundCamera = cam
                        boundUseCase = analyzer
                        boundLensFacingBack = wantBack
                        applyTorchImmediate(RemoteControlState.remoteCameraTorch.value && wantBack)
                        RemoteControlState.setCameraStatusNote(if (oneShotMode) "SNAPSHOT" else "LIVE")
                        if (!oneShotMode) {
                            RemoteControlState.recordActivity("📷 Headless Camera Stream started (${if (wantBack) "BACK" else "FRONT"})")
                        }
                        LifelineRemoteService.publishStatusNow()
                        Log.i(TAG, "Headless CameraX bound cleanly (facingBack=$wantBack, oneShot=$oneShotMode)")
                    } catch (e: Exception) {
                        Log.e(TAG, "Headless CameraX bind failed: ${e.message}")
                        if (!oneShotMode) {
                            RemoteControlState.setCameraStreamingToWeb(false, "CAMERA_BUSY_OR_UNAVAILABLE")
                        } else {
                            RemoteControlState.setCameraStatusNote("CAMERA_BUSY_OR_UNAVAILABLE")
                        }
                        LifelineRemoteService.publishStatusNow()
                    }
                }, ContextCompat.getMainExecutor(applicationContext))
            } catch (e: Exception) {
                Log.e(TAG, "ProcessCameraProvider getInstance failed: ${e.message}")
                if (!oneShotMode) {
                    RemoteControlState.setCameraStreamingToWeb(false, "CAMERA_ERROR")
                }
                LifelineRemoteService.publishStatusNow()
            }
        }
    }

    private fun runOneShotSnapshot() {
        snapshotJob?.cancel()
        snapshotJob = serviceScope.launch {
            val baseSeq = RemoteControlState.cameraFrameSeq.get()
            if (!RemoteControlState.isCameraStreamingToWeb.value) {
                bindHeadlessCamera(oneShotMode = true)
            } else if (boundCamera == null) {
                bindHeadlessCamera(oneShotMode = false)
            }

            var captured: ByteArray? = null
            for (i in 0 until 32) {
                delay(100L)
                if (RemoteControlState.cameraFrameSeq.get() > baseSeq) {
                    captured = RemoteControlState.latestCameraFrame.get()
                    if (captured != null) break
                }
            }

            if (captured != null) {
                RemoteControlState.pushCameraFrame(captured, alsoSaveSnapshot = true)
                LifelineRemoteService.publishCameraFrameNow(captured)
                RemoteControlState.recordActivity("📸 Remote Camera Snapshot captured")
            }

            if (!RemoteControlState.isCameraStreamingToWeb.value) {
                RemoteControlState.setCameraStatusNote("OFF")
                stopHeadlessCameraAndSelf()
            } else {
                RemoteControlState.setCameraStatusNote("LIVE")
            }
            LifelineRemoteService.publishStatusNow()
        }
    }

    fun applyTorch(enabled: Boolean) {
        mainHandler.post { applyTorchImmediate(enabled) }
    }

    private fun applyTorchImmediate(enabled: Boolean) {
        try {
            val cam = boundCamera ?: return
            if (cam.cameraInfo.hasFlashUnit()) {
                cam.cameraControl.enableTorch(enabled)
            }
        } catch (_: Exception) {}
    }

    fun unbindHeadlessCameraOnly() {
        mainHandler.post { unbindHeadlessCameraImmediate() }
    }

    private fun unbindHeadlessCameraImmediate() {
        try {
            boundCamera?.cameraControl?.enableTorch(false)
        } catch (_: Exception) {}
        val uc = boundUseCase
        boundCamera = null
        boundUseCase = null
        boundLensFacingBack = null
        if (uc != null) {
            try {
                val future = ProcessCameraProvider.getInstance(applicationContext)
                if (future.isDone) {
                    future.get().unbind(uc)
                } else {
                    future.addListener({
                        try { future.get().unbind(uc) } catch (_: Exception) {}
                    }, ContextCompat.getMainExecutor(applicationContext))
                }
            } catch (_: Exception) {}
        }
        cameraLifecycle.moveToStopped()
    }

    private fun stopHeadlessCameraAndSelf() {
        unbindHeadlessCameraOnly()
        mainHandler.post {
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (_: Exception) {}
            stopSelf()
        }
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        snapshotJob?.cancel()
        unbindHeadlessCameraImmediate()
        mainHandler.post { cameraLifecycle.destroy() }
        cameraExecutor.shutdown()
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
            601,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, LifelineCameraService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            602,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val lensLabel = if (RemoteControlState.remoteCameraFacingBack.value) "Back Camera" else "Front Camera"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("📷 Live Camera Stream Active")
            .setContentText("Streaming $lensLabel to paired Web Console")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(contentPending)
            .addAction(android.R.drawable.ic_media_pause, "Stop Camera", stopPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
