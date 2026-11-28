package com.example.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.VpnService
import android.util.Log

/**
 * System-managed persisted JobService that survives task swipe-kill and device reboots.
 * Revives LifelineRemoteService, LifelineMeshService, and VPN if Android killed the process.
 */
class LifelineKeepAliveJobService : JobService() {
    companion object {
        private const val TAG = "LifelineKeepAliveJob"
        private const val JOB_ID_PERIODIC = 7001
        private const val JOB_ID_IMMEDIATE = 7002

        fun schedulePeriodic(context: Context) {
            try {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                val component = ComponentName(context, LifelineKeepAliveJobService::class.java)
                val info = JobInfo.Builder(JOB_ID_PERIODIC, component)
                    .setPersisted(true)
                    .setPeriodic(15 * 60 * 1000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build()
                scheduler.schedule(info)
            } catch (e: Exception) {
                Log.w(TAG, "schedulePeriodic failed: ${e.message}")
            }
        }

        fun scheduleImmediateRevive(context: Context, delayMs: Long = 1500L) {
            try {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                val component = ComponentName(context, LifelineKeepAliveJobService::class.java)
                val info = JobInfo.Builder(JOB_ID_IMMEDIATE, component)
                    .setPersisted(true)
                    .setMinimumLatency(delayMs)
                    .setOverrideDeadline(delayMs + 4000L)
                    .build()
                scheduler.schedule(info)
            } catch (e: Exception) {
                Log.w(TAG, "scheduleImmediateRevive failed: ${e.message}")
            }
        }

        fun cancelAll(context: Context) {
            try {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                scheduler.cancel(JOB_ID_PERIODIC)
                scheduler.cancel(JOB_ID_IMMEDIATE)
            } catch (_: Exception) {}
        }
    }

    override fun onStartJob(params: JobParameters?): Boolean {
        RemoteControlState.init(applicationContext)
        val settings = getSharedPreferences("lifeline_settings", Context.MODE_PRIVATE)

        if (RemoteControlState.isAutoStartPortal(applicationContext)) {
            if (!RemoteControlState.isWebServerRunning.value) {
                Log.i(TAG, "JobScheduler reviving LifelineRemoteService...")
                LifelineRemoteService.start(applicationContext)
            }
        }

        if (settings.getBoolean("background_guard_enabled", true) && !LifelineMeshService.isBackgroundServiceRunning.value) {
            LifelineMeshService.setAlwaysOnGuard(applicationContext, true)
        }

        if (settings.getBoolean("vpn_should_be_active", false) && !LifelineVpnService.isVpnActive.value) {
            try {
                if (VpnService.prepare(applicationContext) == null) {
                    val serverName = settings.getString("last_vpn_server_name", "Global Gateway") ?: "Global Gateway"
                    val serverIp = settings.getString("last_vpn_server_ip", null)
                    LifelineVpnService.start(applicationContext, serverName, serverIp)
                }
            } catch (_: Exception) {}
        }

        jobFinished(params, false)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}
