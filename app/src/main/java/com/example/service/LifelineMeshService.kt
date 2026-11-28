package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * LifelineMeshService keeps Offline Bluetooth Mesh SOS (Beacon Broadcasting,
 * Radar Scanning, Auto-Relay) and Background Emergency Guard alive even when
 * the user exits the app UI or swipes it away from Recents.
 */
class LifelineMeshService : Service() {

    companion object {
        private const val TAG = "LifelineMeshService"
        const val ACTION_SYNC = "com.example.mesh.SYNC"
        const val ACTION_ENABLE_GUARD = "com.example.mesh.ENABLE_GUARD"
        const val ACTION_STOP_ALL = "com.example.mesh.STOP_ALL"

        private const val CHANNEL_ID = "lifeline_mesh_background_channel"
        private const val NOTIFICATION_ID = 2002

        private val _isBackgroundServiceRunning = MutableStateFlow(false)
        val isBackgroundServiceRunning = _isBackgroundServiceRunning.asStateFlow()

        private val _isAlwaysOnGuardEnabled = MutableStateFlow(false)
        val isAlwaysOnGuardEnabled = _isAlwaysOnGuardEnabled.asStateFlow()

        fun syncState(context: Context) {
            val mesh = BluetoothMeshManager.getInstance(context)
            val shouldRun = mesh.isAdvertisingActive.value ||
                mesh.isScanningActive.value ||
                _isAlwaysOnGuardEnabled.value

            val intent = Intent(context, LifelineMeshService::class.java).apply {
                action = if (shouldRun) ACTION_SYNC else ACTION_STOP_ALL
            }
            try {
                if (shouldRun) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "syncState non-fatal: ${e.message}")
            }
        }

        fun setAlwaysOnGuard(context: Context, enabled: Boolean) {
            _isAlwaysOnGuardEnabled.value = enabled
            val prefs = context.getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)
            prefs.edit().putBoolean("background_guard_enabled", enabled).apply()
            if (enabled) {
                val intent = Intent(context, LifelineMeshService::class.java).apply {
                    action = ACTION_ENABLE_GUARD
                }
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "enableGuard non-fatal: ${e.message}")
                }
            } else {
                syncState(context)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_ALL -> {
                _isAlwaysOnGuardEnabled.value = false
                getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)
                    .edit().putBoolean("background_guard_enabled", false).apply()
                val mesh = BluetoothMeshManager.getInstance(applicationContext)
                if (mesh.isAdvertisingActive.value) mesh.stopBroadcastingSos()
                if (mesh.isScanningActive.value) mesh.stopScanning()
                _isBackgroundServiceRunning.value = false
                try {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) {}
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ENABLE_GUARD, ACTION_SYNC, null -> {
                promoteToForeground()
                return START_STICKY
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.i(TAG, "App swiped from Recents; LifelineMeshService remains active in background.")
        val mesh = BluetoothMeshManager.getInstance(applicationContext)
        if (_isAlwaysOnGuardEnabled.value || mesh.isAdvertisingActive.value || mesh.isScanningActive.value) {
            LifelineKeepAliveJobService.scheduleImmediateRevive(applicationContext, 1200L)
            com.example.receiver.LifelineWatchdogReceiver.scheduleImmediateRevive(applicationContext, 1200L)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun promoteToForeground() {
        val mesh = BluetoothMeshManager.getInstance(applicationContext)
        val isAdv = mesh.isAdvertisingActive.value
        val isScan = mesh.isScanningActive.value

        val statusTitle = when {
            isAdv && isScan -> "📡 SOS Beacon + Mesh Radar Active"
            isAdv -> "📡 Offline SOS Beacon Active (${mesh.activeSosType.value ?: "SOS"})"
            isScan -> "🔍 BLE Mesh Radar & Relay Active"
            else -> "🛡️ Lifeline Background Guard Active"
        }

        val statusBody = buildString {
            append("Node: ${mesh.myNodeId}")
            if (isAdv || isScan) {
                append(" • Auto-Relay: ${if (mesh.isMeshRelayEnabled.value) "ON" else "OFF"}")
            } else {
                append(" • GSM SMS & Emergency Listener Ready")
            }
        }

        val notification = buildNotification(statusTitle, statusBody)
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
            _isBackgroundServiceRunning.value = true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground mesh service", e)
            _isBackgroundServiceRunning.value = false
        }
    }

    override fun onDestroy() {
        _isBackgroundServiceRunning.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Lifeline Offline Mesh & SOS Guard",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps offline Bluetooth Mesh SOS, Radar, and Emergency Guard running in background"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            201,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, LifelineMeshService::class.java).apply {
            action = ACTION_STOP_ALL
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            202,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(body)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(contentPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Service", stopPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
