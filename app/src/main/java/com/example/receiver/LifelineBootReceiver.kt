package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.util.Log
import com.example.service.LifelineKeepAliveJobService
import com.example.service.LifelineMeshService
import com.example.service.LifelineRemoteService
import com.example.service.LifelineVpnService
import com.example.service.RemoteControlState

/**
 * Automatically starts the 24/7 Web Remote Portal, Cloud Relay, Guard, and VPN
 * when the phone finishes booting or the app APK is updated.
 */
class LifelineBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            Log.i("LifelineBootReceiver", "System event received ($action); restoring 24/7 services...")
            RemoteControlState.init(context)
            val meshPrefs = context.getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)

            if (RemoteControlState.isAutoStartPortal(context)) {
                LifelineRemoteService.start(context)
                LifelineWatchdogReceiver.schedulePeriodicWatchdog(context)
                LifelineKeepAliveJobService.schedulePeriodic(context)
            }
            if (meshPrefs.getBoolean("background_guard_enabled", true)) {
                LifelineMeshService.setAlwaysOnGuard(context, true)
            }
            if (meshPrefs.getBoolean("vpn_should_be_active", false)) {
                try {
                    if (VpnService.prepare(context) == null) {
                        val serverName = meshPrefs.getString("last_vpn_server_name", "Global Gateway") ?: "Global Gateway"
                        val serverIp = meshPrefs.getString("last_vpn_server_ip", null)
                        LifelineVpnService.start(context, serverName, serverIp)
                    }
                } catch (_: Exception) {}
            }
        }
    }
}
