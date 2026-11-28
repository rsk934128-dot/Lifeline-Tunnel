package com.example.receiver

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.SystemClock
import android.util.Log
import com.example.service.LifelineKeepAliveJobService
import com.example.service.LifelineMeshService
import com.example.service.LifelineRemoteService
import com.example.service.LifelineVpnService
import com.example.service.RemoteControlState

/**
 * Self-healing 24/7 watchdog receiver triggered if the app task is swiped away
 * or on periodic keep-alive checks to ensure Lifeline services stay reachable.
 */
class LifelineWatchdogReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "LifelineWatchdog"
        const val ACTION_REVIVE = "com.example.remote.WATCHDOG_REVIVE"
        private const val REQ_IMMEDIATE = 901
        private const val REQ_PERIODIC = 902

        fun scheduleImmediateRevive(context: Context, delayMs: Long = 1500L) {
            try {
                val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val intent = Intent(context, LifelineWatchdogReceiver::class.java).apply {
                    action = ACTION_REVIVE
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    REQ_IMMEDIATE,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                alarmMgr.set(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + delayMs,
                    pi
                )
            } catch (e: Exception) {
                Log.w(TAG, "scheduleImmediateRevive failed: ${e.message}")
            }
        }

        fun schedulePeriodicWatchdog(context: Context) {
            try {
                val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val intent = Intent(context, LifelineWatchdogReceiver::class.java).apply {
                    action = ACTION_REVIVE
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    REQ_PERIODIC,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                alarmMgr.setInexactRepeating(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
                    AlarmManager.INTERVAL_FIFTEEN_MINUTES,
                    pi
                )
            } catch (e: Exception) {
                Log.w(TAG, "schedulePeriodicWatchdog failed: ${e.message}")
            }
        }

        fun cancelWatchdog(context: Context) {
            LifelineKeepAliveJobService.cancelAll(context)
            try {
                val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                for (req in listOf(REQ_IMMEDIATE, REQ_PERIODIC)) {
                    val intent = Intent(context, LifelineWatchdogReceiver::class.java).apply {
                        action = ACTION_REVIVE
                    }
                    val pi = PendingIntent.getBroadcast(
                        context,
                        req,
                        intent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
                    )
                    if (pi != null) {
                        alarmMgr.cancel(pi)
                        pi.cancel()
                    }
                }
            } catch (_: Exception) {}
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        RemoteControlState.init(context)
        val settings = context.getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)

        if (RemoteControlState.isAutoStartPortal(context)) {
            if (!RemoteControlState.isWebServerRunning.value || RemoteControlState.cloudRelayStatus.value != "CONNECTED") {
                Log.i(TAG, "Watchdog reviving LifelineRemoteService for 24/7 web access...")
                LifelineRemoteService.start(context)
            }
        }

        if (settings.getBoolean("background_guard_enabled", true) && !LifelineMeshService.isBackgroundServiceRunning.value) {
            LifelineMeshService.setAlwaysOnGuard(context, true)
        }

        if (settings.getBoolean("vpn_should_be_active", false) && !LifelineVpnService.isVpnActive.value) {
            try {
                if (VpnService.prepare(context) == null) {
                    val serverName = settings.getString("last_vpn_server_name", "Global Gateway") ?: "Global Gateway"
                    val serverIp = settings.getString("last_vpn_server_ip", null)
                    LifelineVpnService.start(context, serverName, serverIp)
                }
            } catch (_: Exception) {}
        }
    }
}
