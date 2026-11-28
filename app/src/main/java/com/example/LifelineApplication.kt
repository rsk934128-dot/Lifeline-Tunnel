package com.example

import android.app.Application
import android.content.Context
import android.net.VpnService
import android.util.Log
import com.example.receiver.LifelineWatchdogReceiver
import com.example.service.LifelineKeepAliveJobService
import com.example.service.LifelineMeshService
import com.example.service.LifelineRemoteService
import com.example.service.RemoteControlState

/**
 * Process-level entry point ensuring all 24/7 services and saved states
 * (Web Remote Portal, Cloud Relay, Background Guard, and VPN state)
 * are restored immediately whenever Android launches or revives the app process.
 */
class LifelineApplication : Application() {
    companion object {
        private const val TAG = "LifelineApplication"
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "Initializing Lifeline 24/7 persistent services...")
        RemoteControlState.init(this)

        val settings = getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)

        // Ensure Background Guard defaults to ON for 24/7 survival
        val guardEnabled = settings.getBoolean("background_guard_enabled", true)
        if (!settings.contains("background_guard_enabled")) {
            settings.edit().putBoolean("background_guard_enabled", true).apply()
        }
        if (guardEnabled) {
            LifelineMeshService.setAlwaysOnGuard(this, true)
        }

        // Start 24/7 Web Remote Portal + Cloud Relay if auto-start is enabled (default true)
        if (RemoteControlState.isAutoStartPortal(this)) {
            LifelineRemoteService.start(this)
            LifelineWatchdogReceiver.schedulePeriodicWatchdog(this)
            LifelineKeepAliveJobService.schedulePeriodic(this)
        }

        // Restore active VPN tunnel if user had connected it before process kill/reboot
        if (settings.getBoolean("vpn_should_be_active", false)) {
            try {
                if (VpnService.prepare(this) == null) {
                    val serverName = settings.getString("last_vpn_server_name", "Global Gateway") ?: "Global Gateway"
                    val serverIp = settings.getString("last_vpn_server_ip", null)
                    com.example.service.LifelineVpnService.start(this, serverName, serverIp)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Auto-restore VPN skipped: ${e.message}")
            }
        }
    }
}
