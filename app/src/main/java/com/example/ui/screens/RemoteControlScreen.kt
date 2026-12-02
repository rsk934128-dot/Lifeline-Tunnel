package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.TelemetryChartsCard
import com.example.ui.theme.*
import com.example.ui.viewmodel.LifelineViewModel

@Composable
fun RemoteControlScreen(viewModel: LifelineViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val isWebPortalRunning by viewModel.isWebPortalRunning.collectAsStateWithLifecycle()
    val serverUrl by viewModel.remoteServerUrl.collectAsStateWithLifecycle()
    val localPortalUrls by viewModel.localPortalUrls.collectAsStateWithLifecycle()
    val cloudDeviceId by viewModel.cloudDeviceId.collectAsStateWithLifecycle()
    val pairingPin by viewModel.remotePairingPin.collectAsStateWithLifecycle()
    val isCloudRelayEnabled by viewModel.isCloudRelayEnabled.collectAsStateWithLifecycle()
    val cloudRelayStatus by viewModel.cloudRelayStatus.collectAsStateWithLifecycle()
    val isAlwaysOn24x7 by viewModel.isAlwaysOn24x7.collectAsStateWithLifecycle()
    val isBatteryOptimizationIgnored by viewModel.isBatteryOptimizationIgnored.collectAsStateWithLifecycle()
    val isScreenSharingActive by viewModel.isScreenSharingActive.collectAsStateWithLifecycle()
    val isCameraStreamingToWeb by viewModel.isCameraStreamingToWeb.collectAsStateWithLifecycle()
    val remoteCameraFacingBack by viewModel.remoteCameraFacingBack.collectAsStateWithLifecycle()
    val remoteCameraTorch by viewModel.remoteCameraTorch.collectAsStateWithLifecycle()
    val cameraStatusNote by viewModel.cameraStatusNote.collectAsStateWithLifecycle()
    val isMicStreamingToWeb by viewModel.isMicStreamingToWeb.collectAsStateWithLifecycle()
    val micLevelPct by viewModel.micLevelPct.collectAsStateWithLifecycle()
    val micStatusNote by viewModel.micStatusNote.collectAsStateWithLifecycle()
    val isIntercomReceiveEnabled by viewModel.isIntercomReceiveEnabled.collectAsStateWithLifecycle()
    val isIntercomSpeakingToPhone by viewModel.isIntercomSpeakingToPhone.collectAsStateWithLifecycle()
    val intercomSpeakerLevelPct by viewModel.intercomSpeakerLevelPct.collectAsStateWithLifecycle()
    val isFullSmsSyncEnabled by viewModel.isFullSmsSyncEnabled.collectAsStateWithLifecycle()
    val isCallSyncEnabled by viewModel.isCallSyncEnabled.collectAsStateWithLifecycle()
    val liveCallState by viewModel.liveCallState.collectAsStateWithLifecycle()
    val recentDeviceSms by viewModel.recentDeviceSms.collectAsStateWithLifecycle()
    val recentDeviceCalls by viewModel.recentDeviceCalls.collectAsStateWithLifecycle()
    val isRemoteSirenActive by viewModel.isRemoteSirenActive.collectAsStateWithLifecycle()
    val remoteBannerMessage by viewModel.remoteBannerMessage.collectAsStateWithLifecycle()
    val lastRemoteActivity by viewModel.lastRemoteActivity.collectAsStateWithLifecycle()
    val connectedWebClients by viewModel.connectedWebClients.collectAsStateWithLifecycle()
    val telemetryHistory by viewModel.telemetryHistory.collectAsStateWithLifecycle()
    val batteryLevelPct by viewModel.batteryLevelPct.collectAsStateWithLifecycle()
    val isDeviceCharging by viewModel.isDeviceCharging.collectAsStateWithLifecycle()
    val batteryDischargeRate by viewModel.batteryDischargeRatePctPerHr.collectAsStateWithLifecycle()
    val downloadSpeed by viewModel.downloadSpeed.collectAsStateWithLifecycle()
    val uploadSpeed by viewModel.uploadSpeed.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        viewModel.refreshBatteryOptimizationStatus()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshBatteryOptimizationStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            if (!isWebPortalRunning) {
                viewModel.startWebPortal()
            }
            viewModel.startScreenShare(result.resultCode, data)
            Toast.makeText(
                context,
                "🖥️ লাইভ স্ক্রিন শেয়ারিং চালু হয়েছে!",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            Toast.makeText(
                context,
                "স্ক্রিন শেয়ারিং অনুমতি বাতিল করা হয়েছে",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setCameraStreamingToWeb(true)
            Toast.makeText(context, "📷 লাইভ ক্যামেরা ওয়েব স্ট্রিম চালু হয়েছে", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "ক্যামেরা স্ট্রিমের জন্য CAMERA অনুমতি প্রয়োজন", Toast.LENGTH_SHORT).show()
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setMicStreamingToWeb(true)
            Toast.makeText(context, "🎙️ লাইভ মাইক্রোফোন অডিও স্ট্রিম চালু হয়েছে", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "অডিও শোনার জন্য RECORD_AUDIO অনুমতি প্রয়োজন", Toast.LENGTH_SHORT).show()
        }
    }

    val smsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val readGranted = results[Manifest.permission.READ_SMS] == true
        if (readGranted) {
            viewModel.setFullSmsSyncEnabled(true)
            Toast.makeText(context, "✉️ SMS ইনবক্স ওয়েব সিঙ্ক চালু হয়েছে", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "SMS ইনবক্স সিঙ্কের জন্য READ_SMS অনুমতি প্রয়োজন", Toast.LENGTH_SHORT).show()
        }
    }

    val callPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val phoneGranted = results[Manifest.permission.READ_PHONE_STATE] == true
        val logGranted = results[Manifest.permission.READ_CALL_LOG] == true
        if (phoneGranted || logGranted) {
            viewModel.setCallSyncEnabled(true)
            Toast.makeText(context, "📞 কল ও ডায়ালার ওয়েব সিঙ্ক চালু হয়েছে", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "কল সিঙ্কের জন্য ফোন/কল লগ অনুমতি প্রয়োজন", Toast.LENGTH_SHORT).show()
        }
    }

    val leftColumnCards: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Web Remote Portal Header & Server Control Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(
                    1.dp,
                    if (isWebPortalRunning) CyberPrimary.copy(alpha = 0.6f) else CyberSurfaceVariant
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(
                                        if (isWebPortalRunning) CyberPrimary.copy(alpha = 0.16f) else CyberSurfaceVariant,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = "Web Remote Portal",
                                    tint = if (isWebPortalRunning) CyberPrimary else CyberSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "WEB REMOTE CONTROL PORTAL",
                                    style = TextStyle(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Black,
                                        color = CyberTextPrimary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                                Text(
                                    text = "ব্রাউজার থেকে স্ক্রিন, ক্যামেরা, কল ও SMS কন্ট্রোল",
                                    style = TextStyle(fontSize = 11.sp, color = CyberTextSecondary)
                                )
                            }
                        }

                        Surface(
                            color = if (isWebPortalRunning) CyberPrimary.copy(alpha = 0.2f) else CyberSurfaceVariant,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (isWebPortalRunning) "ONLINE" else "OFFLINE",
                                style = TextStyle(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isWebPortalRunning) CyberPrimary else CyberTextMuted,
                                    fontFamily = FontFamily.Monospace
                                ),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Cloud Relay Card Box (Vercel / PWABuilder / 4G-5G / Any Wi-Fi)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CyberBackground, RoundedCornerShape(12.dp))
                            .border(
                                1.dp,
                                if (cloudRelayStatus == "CONNECTED") CyberPrimary.copy(alpha = 0.5f) else CyberSurfaceVariant,
                                RoundedCornerShape(12.dp)
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "☁️ CLOUD RELAY ID (VERCEL / 4G-5G)",
                                    style = TextStyle(
                                        fontSize = 9.sp,
                                        color = CyberPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                                Text(
                                    text = cloudDeviceId,
                                    style = TextStyle(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Black,
                                        color = CyberTextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        letterSpacing = 1.5.sp
                                    ),
                                    modifier = Modifier.testTag("cloud_device_id_text")
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = when (cloudRelayStatus) {
                                        "CONNECTED" -> CyberPrimary.copy(alpha = 0.2f)
                                        "CONNECTING", "RECONNECTING" -> CyberTertiary.copy(alpha = 0.2f)
                                        else -> CyberSurfaceVariant
                                    },
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = cloudRelayStatus,
                                        style = TextStyle(
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            color = when (cloudRelayStatus) {
                                                "CONNECTED" -> CyberPrimary
                                                "CONNECTING", "RECONNECTING" -> CyberTertiary
                                                else -> CyberTextMuted
                                            },
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(cloudDeviceId))
                                        Toast.makeText(context, "Cloud ID কপি হয়েছে: $cloudDeviceId", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("copy_cloud_id_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy Cloud Device ID",
                                        tint = CyberPrimary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Vercel / যেকোনো নেটওয়ার্ক থেকে E2E এনক্রিপ্টেড সংযোগ",
                                style = TextStyle(fontSize = 10.sp, color = CyberTextSecondary),
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = isCloudRelayEnabled,
                                onCheckedChange = { viewModel.setCloudRelayEnabled(it) },
                                modifier = Modifier.testTag("cloud_relay_switch")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Local Wi-Fi / Hotspot URL Box
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CyberBackground, RoundedCornerShape(10.dp))
                            .border(1.dp, CyberSurfaceVariant, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "📶 SAME WI-FI / HOTSPOT URL (অফলাইন মোড)",
                                style = TextStyle(
                                    fontSize = 9.sp,
                                    color = CyberTextMuted,
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                            Text(
                                text = serverUrl,
                                style = TextStyle(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CyberSecondary,
                                    fontFamily = FontFamily.Monospace
                                ),
                                modifier = Modifier.testTag("remote_server_url_text")
                            )
                            if (localPortalUrls.size > 1) {
                                Text(
                                    text = "Alt: ${localPortalUrls.drop(1).joinToString(" • ")}",
                                    style = TextStyle(
                                        fontSize = 9.sp,
                                        color = CyberTextSecondary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                            }
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    viewModel.refreshWebPortalUrl()
                                    Toast.makeText(context, "IP রিফ্রেশ করা হয়েছে", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("refresh_remote_ip_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh IP Address",
                                    tint = CyberTextSecondary
                                )
                            }
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(serverUrl))
                                    Toast.makeText(context, "URL কপি হয়েছে: $serverUrl", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("copy_remote_url_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy Server URL",
                                    tint = CyberSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            if (isWebPortalRunning) viewModel.stopWebPortal() else viewModel.startWebPortal()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isWebPortalRunning) CyberError else CyberPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("web_portal_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isWebPortalRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (isWebPortalRunning) CyberTextPrimary else CyberBackground
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isWebPortalRunning) "STOP WEB PORTAL SERVER" else "START WEB PORTAL SERVER",
                            style = TextStyle(
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = if (isWebPortalRunning) CyberTextPrimary else CyberBackground
                            )
                        )
                    }

                    if (isWebPortalRunning) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                val target = if (serverUrl.contains("127.0.0.1")) "http://127.0.0.1:8765" else serverUrl
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                                } catch (_: Exception) {
                                    Toast.makeText(context, "ব্রাউজারে $target খুলুন", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("open_local_portal_browser_button")
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open Portal in Browser", tint = CyberSecondary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("🌐 ফোনের ব্রাউজারে কনসোল খুলুন (LOCAL TEST)", color = CyberSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (connectedWebClients.isEmpty()) {
                                "🖥️ সক্রিয় কানেক্টেড ডিভাইস: ০ (Cloud অথবা Wi-Fi থেকে যুক্ত হোন)"
                            } else {
                                "🖥️ সক্রিয় কানেক্টেড ডিভাইস (${connectedWebClients.size}): ${connectedWebClients.joinToString(", ")}"
                            },
                            style = TextStyle(
                                fontSize = 10.sp,
                                color = if (connectedWebClients.isNotEmpty()) CyberPrimary else CyberTextSecondary,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                    }
                }
            }

        // 1.5. 24/7 Always-On Access & Battery Unrestricted Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(
                    1.dp,
                    if (isAlwaysOn24x7 && isBatteryOptimizationIgnored) CyberPrimary.copy(alpha = 0.6f) else CyberTertiary.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "⚡ 24/7 ALWAYS-ON REMOTE ACCESS",
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CyberPrimary,
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                            Text(
                                text = "ফোন লক বা রিস্টার্ট হলেও ওয়েবসাইট থেকে সবসময় কানেক্ট থাকবে",
                                style = TextStyle(fontSize = 10.sp, color = CyberTextSecondary)
                            )
                        }
                        Switch(
                            checked = isAlwaysOn24x7,
                            onCheckedChange = { viewModel.setAlwaysOn24x7(it) },
                            modifier = Modifier.testTag("always_on_24x7_switch")
                        )
                    }

                    HorizontalDivider(color = CyberSurfaceVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBatteryOptimizationIgnored) {
                                    "✅ BATTERY UNRESTRICTED (২৪/৭ সক্রিয়)"
                                } else {
                                    "⚠️ BATTERY SAVER ON (স্ক্রিন বন্ধে ডিসকানেক্ট হতে পারে)"
                                },
                                style = TextStyle(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isBatteryOptimizationIgnored) CyberPrimary else CyberTertiary,
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                            Text(
                                text = if (isBatteryOptimizationIgnored) {
                                    "Doze মোডেও Cloud Relay ও SMS/Call সবসময় চালু থাকবে"
                                } else {
                                    "নিচের বাটনে চাপ দিয়ে Allow দিলে ব্যাকগ্রাউন্ডে কখনোই বন্ধ হবে না"
                                },
                                style = TextStyle(fontSize = 10.sp, color = CyberTextSecondary)
                            )
                        }
                    }

                    if (!isBatteryOptimizationIgnored) {
                        Button(
                            onClick = {
                                try {
                                    val reqIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(reqIntent)
                                } catch (_: Exception) {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Settings > Apps > Lifeline > Battery > Unrestricted সেট করুন", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CyberTertiary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("battery_unrestricted_button")
                        ) {
                            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = "Allow Unrestricted Battery", tint = CyberBackground)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "ALLOW 24/7 UNRESTRICTED BATTERY",
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = CyberBackground
                                )
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            try {
                                val appSettingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(appSettingsIntent)
                            } catch (_: Exception) {
                                Toast.makeText(context, "Settings > Apps > Lifeline এ গিয়ে Autostart ও Unrestricted দিন", Toast.LENGTH_LONG).show()
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_app_autostart_settings_button")
                    ) {
                        Icon(Icons.Rounded.SettingsApplications, contentDescription = "App Autostart Settings", tint = CyberSecondary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "⚙️ APP INFO (AUTOSTART / BACKGROUND ALLOW)",
                            style = TextStyle(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = CyberSecondary
                            )
                        )
                    }
                }
            }

        // 2. 6-Digit Pairing PIN & 1-Tap Pair Code Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(1.dp, CyberTertiary.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "🔐 PAIRING SECURITY PIN",
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CyberTertiary,
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = pairingPin,
                                style = TextStyle(
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CyberTextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 4.sp
                                ),
                                modifier = Modifier.testTag("remote_pairing_pin_text")
                            )
                            Text(
                                text = "ওয়েবসাইটে কানেক্ট করতে Cloud ID ও এই ৬-ডিজিট PIN দিন",
                                style = TextStyle(fontSize = 10.sp, color = CyberTextSecondary)
                            )
                        }

                        Row {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(pairingPin))
                                    Toast.makeText(context, "PIN কপি হয়েছে", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("copy_pin_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy Pairing PIN",
                                    tint = CyberTertiary
                                )
                            }
                            IconButton(
                                onClick = {
                                    viewModel.regenerateRemotePin()
                                    Toast.makeText(context, "নতুন পিন তৈরি হয়েছে", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("regenerate_pin_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SyncLock,
                                    contentDescription = "Regenerate PIN",
                                    tint = CyberSecondary
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            val pairCode = "$cloudDeviceId:$pairingPin"
                            clipboard.setText(AnnotatedString(pairCode))
                            Toast.makeText(context, "Quick Pair Code কপি হয়েছে: $pairCode", Toast.LENGTH_LONG).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyberTertiary.copy(alpha = 0.2f)),
                        border = BorderStroke(1.dp, CyberTertiary.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("copy_quick_pair_code_button")
                    ) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = "Copy Pair Code", tint = CyberTertiary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "⚡ COPY QUICK PAIR CODE ($cloudDeviceId:$pairingPin)",
                            style = TextStyle(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = CyberTertiary
                            )
                        )
                    }
                }
            }

        // 3. Live Screen Share (MediaProjection) + Live Camera Feed Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(
                    1.dp,
                    if (isScreenSharingActive || isCameraStreamingToWeb) CyberSecondary else CyberSurfaceVariant
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Screen Share Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.ScreenShare,
                                contentDescription = "Screen Share",
                                tint = if (isScreenSharingActive) CyberPrimary else CyberSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "LIVE SCREEN ACCESS",
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CyberTextPrimary,
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                        }
                        Surface(
                            color = if (isScreenSharingActive) CyberPrimary.copy(alpha = 0.2f) else CyberSurfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (isScreenSharingActive) "LIVE" else "OFF",
                                style = TextStyle(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isScreenSharingActive) CyberPrimary else CyberTextMuted,
                                    fontFamily = FontFamily.Monospace
                                ),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (isScreenSharingActive) {
                                viewModel.stopScreenShare()
                            } else {
                                val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                                if (mgr != null) {
                                    screenCaptureLauncher.launch(mgr.createScreenCaptureIntent())
                                } else {
                                    Toast.makeText(context, "MediaProjection সাপোর্ট করে না", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isScreenSharingActive) CyberError else CyberSecondary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("screen_share_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isScreenSharingActive) Icons.Rounded.StopScreenShare else Icons.Rounded.Cast,
                            contentDescription = null,
                            tint = if (isScreenSharingActive) CyberTextPrimary else CyberBackground
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isScreenSharingActive) "STOP SCREEN SHARE" else "START SCREEN SHARE",
                            style = TextStyle(
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = if (isScreenSharingActive) CyberTextPrimary else CyberBackground
                            )
                        )
                    }

                    HorizontalDivider(color = CyberSurfaceVariant)

                    // Live Camera Stream Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = "Camera Stream",
                                tint = if (isCameraStreamingToWeb) CyberPrimary else CyberSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "LIVE CAMERA STREAM TO WEB",
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black,
                                        color = CyberTextPrimary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                                Text(
                                    text = if (isCameraStreamingToWeb) {
                                        "ওয়েবসাইট থেকে ফোনের ফ্রন্ট/ব্যাক ক্যামেরা লাইভ চলছে ($cameraStatusNote)"
                                    } else if (cameraStatusNote != "OFF") {
                                        "ক্যামেরা স্ট্যাটাস: $cameraStatusNote"
                                    } else {
                                        "ওয়েবসাইট থেকে ফোনের ফ্রন্ট/ব্যাক ক্যামেরা লাইভ দেখুন"
                                    },
                                    style = TextStyle(fontSize = 10.sp, color = CyberTextSecondary)
                                )
                            }
                        }
                        Switch(
                            checked = isCameraStreamingToWeb,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        viewModel.setCameraStreamingToWeb(true)
                                    } else {
                                        cameraPermLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                } else {
                                    viewModel.setCameraStreamingToWeb(false)
                                }
                            },
                            modifier = Modifier.testTag("camera_web_stream_switch")
                        )
                    }

                    if (isCameraStreamingToWeb) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.toggleRemoteCameraLens() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("camera_flip_button")
                            ) {
                                Icon(Icons.Rounded.Cameraswitch, contentDescription = "Switch Lens", tint = CyberSecondary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (remoteCameraFacingBack) "BACK CAM" else "FRONT CAM",
                                    color = CyberTextPrimary,
                                    fontSize = 11.sp
                                )
                            }
                            OutlinedButton(
                                onClick = { viewModel.toggleRemoteCameraTorch() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("camera_torch_button")
                            ) {
                                Icon(
                                    imageVector = if (remoteCameraTorch) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                    contentDescription = "Toggle Flashlight",
                                    tint = if (remoteCameraTorch) CyberTertiary else CyberTextSecondary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (remoteCameraTorch) "TORCH ON" else "TORCH OFF",
                                    color = CyberTextPrimary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = CyberSurfaceVariant)

                    // Live Microphone Audio Stream Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (isMicStreamingToWeb) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                contentDescription = "Live Microphone Stream",
                                tint = if (isMicStreamingToWeb) CyberPrimary else CyberSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "LIVE MICROPHONE AUDIO (WEB)",
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black,
                                        color = CyberTextPrimary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                                Text(
                                    text = if (isMicStreamingToWeb) {
                                        "মাইক্রোফোন চালু • ওয়েবসাইটে 'Listen Mic' চাপলেই শোনা যাবে ($micStatusNote)"
                                    } else {
                                        "চালু করলে ওয়েবসাইট থেকে ফোনের চারপাশের শব্দ লাইভ শুনতে পারবেন"
                                    },
                                    style = TextStyle(fontSize = 10.sp, color = CyberTextSecondary)
                                )
                            }
                        }
                        Switch(
                            checked = isMicStreamingToWeb,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        viewModel.setMicStreamingToWeb(true)
                                    } else {
                                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                } else {
                                    viewModel.setMicStreamingToWeb(false)
                                }
                            },
                            modifier = Modifier.testTag("mic_web_stream_switch")
                        )
                    }

                    if (isMicStreamingToWeb) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "AUDIO INPUT LEVEL",
                                    style = TextStyle(
                                        fontSize = 9.sp,
                                        color = CyberPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                Text(
                                    text = "$micLevelPct%",
                                    style = TextStyle(
                                        fontSize = 9.sp,
                                        color = CyberPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (micLevelPct / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                color = CyberPrimary,
                                trackColor = CyberSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = CyberSurfaceVariant)

                    // Two-Way Intercom Speaker (Web Console -> Phone Speaker)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (isIntercomReceiveEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                                contentDescription = "Two-Way Intercom Speaker",
                                tint = if (isIntercomSpeakingToPhone) CyberPrimary else if (isIntercomReceiveEnabled) CyberSecondary else CyberTextMuted,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "TWO-WAY INTERCOM SPEAKER",
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black,
                                        color = CyberTextPrimary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                                Text(
                                    text = if (isIntercomSpeakingToPhone) {
                                        "📢 ওয়েবসাইট থেকে সরাসরি কথা বলা হচ্ছে..."
                                    } else if (isIntercomReceiveEnabled) {
                                        "ওয়েবসাইটের 'Talk to Phone' চাপলে ফোনের স্পিকারে শোনা যাবে"
                                    } else {
                                        "ইনকামিং ইন্টারকম মিউট করা আছে"
                                    },
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        color = if (isIntercomSpeakingToPhone) CyberPrimary else CyberTextSecondary
                                    )
                                )
                            }
                        }
                        Switch(
                            checked = isIntercomReceiveEnabled,
                            onCheckedChange = { viewModel.setIntercomReceiveEnabled(it) },
                            modifier = Modifier.testTag("intercom_allow_switch")
                        )
                    }

                    if (isIntercomSpeakingToPhone) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "🔊 INCOMING WEB VOICE",
                                    style = TextStyle(
                                        fontSize = 9.sp,
                                        color = CyberSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                Text(
                                    text = "$intercomSpeakerLevelPct%",
                                    style = TextStyle(
                                        fontSize = 9.sp,
                                        color = CyberSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (intercomSpeakerLevelPct / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                color = CyberSecondary,
                                trackColor = CyberSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    val rightColumnCards: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TelemetryChartsCard(
                activeDeviceLabel = viewModel.activeDeviceLabel,
                telemetryHistory = telemetryHistory,
                batteryLevelPct = batteryLevelPct,
                isCharging = isDeviceCharging,
                dischargeRatePctPerHr = batteryDischargeRate,
                downloadSpeedText = downloadSpeed,
                uploadSpeedText = uploadSpeed
            )

        // 4. SMS & Call Remote Bridge Permissions Card (Pulse-SMS Style)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(
                    1.dp,
                    if (isFullSmsSyncEnabled || isCallSyncEnabled) CyberPrimary.copy(alpha = 0.5f) else CyberSurfaceVariant
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "✉️ SMS & 📞 CALL REMOTE SYNC",
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            color = CyberPrimary,
                            fontFamily = FontFamily.Monospace
                        )
                    )

                    // SMS Inbox Sync Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SMS ইনবক্স ও ওয়েব রিপ্লাই সিঙ্ক",
                                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CyberTextPrimary)
                            )
                            Text(
                                text = if (isFullSmsSyncEnabled) "সিঙ্ক সক্রিয় (${recentDeviceSms.size}টি মেসেজ লোড)" else "চালু করলে ওয়েবসাইটে সব SMS দেখা ও পাঠানো যাবে",
                                style = TextStyle(fontSize = 10.sp, color = CyberTextSecondary)
                            )
                        }
                        Switch(
                            checked = isFullSmsSyncEnabled,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    val readOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
                                    val sendOk = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
                                    val recvOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
                                    if (readOk && sendOk && recvOk) {
                                        viewModel.setFullSmsSyncEnabled(true)
                                    } else {
                                        smsPermLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.READ_SMS,
                                                Manifest.permission.RECEIVE_SMS,
                                                Manifest.permission.SEND_SMS
                                            )
                                        )
                                    }
                                } else {
                                    viewModel.setFullSmsSyncEnabled(false)
                                }
                            },
                            modifier = Modifier.testTag("sms_web_sync_switch")
                        )
                    }

                    HorizontalDivider(color = CyberSurfaceVariant)

                    // Call State & Call Log Sync Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "কল হিস্ট্রি, লাইভ কল স্ট্যাটাস ও ডায়ালার",
                                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CyberTextPrimary)
                            )
                            Text(
                                text = if (isCallSyncEnabled) "স্ট্যাটাস: $liveCallState (${recentDeviceCalls.size}টি কল লগ)" else "চালু করলে ওয়েবসাইট থেকে কল লগ দেখা ও কল করা যাবে",
                                style = TextStyle(fontSize = 10.sp, color = CyberTextSecondary)
                            )
                        }
                        Switch(
                            checked = isCallSyncEnabled,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    val pOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
                                    val lOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
                                    val cOk = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                                    if (pOk && lOk && cOk) {
                                        viewModel.setCallSyncEnabled(true)
                                    } else {
                                        callPermLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.READ_PHONE_STATE,
                                                Manifest.permission.READ_CALL_LOG,
                                                Manifest.permission.CALL_PHONE
                                            )
                                        )
                                    }
                                } else {
                                    viewModel.setCallSyncEnabled(false)
                                }
                            },
                            modifier = Modifier.testTag("call_web_sync_switch")
                        )
                    }

                    if (isFullSmsSyncEnabled || isCallSyncEnabled) {
                        OutlinedButton(
                            onClick = {
                                viewModel.refreshSmsAndCalls()
                                Toast.makeText(context, "SMS ও কল লগ রিফ্রেশ হয়েছে", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("refresh_sms_calls_button")
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = "Refresh SMS and Calls", tint = CyberSecondary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("REFRESH SMS & CALL LOGS NOW", color = CyberTextPrimary, fontSize = 11.sp)
                        }
                    }
                }
            }

        // 5. Remote Siren & Banner Status Card (if active)
        if (isRemoteSirenActive || !remoteBannerMessage.isNullOrBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CyberError.copy(alpha = 0.14f)),
                    border = BorderStroke(1.dp, CyberError),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "🚨 ACTIVE REMOTE ALERT",
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                color = CyberError,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                        if (!remoteBannerMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = remoteBannerMessage ?: "",
                                style = TextStyle(fontSize = 13.sp, color = CyberTextPrimary)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isRemoteSirenActive) {
                                Button(
                                    onClick = { viewModel.stopRemoteSiren() },
                                    colors = ButtonDefaults.buttonColors(containerColor = CyberError),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("stop_remote_siren_button")
                                ) {
                                    Text("🔇 SILENCE ALARM", fontWeight = FontWeight.Bold)
                                }
                            }
                            if (!remoteBannerMessage.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { viewModel.clearRemoteBanner() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("clear_remote_banner_button")
                                ) {
                                    Text("Dismiss Banner", color = CyberTextPrimary)
                                }
                            }
                        }
                    }
                }
        }

        // 6. Usage Guide & Last Activity Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(1.dp, CyberSurfaceVariant),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "📖 কীভাবে ওয়েবসাইট থেকে ক্যামেরা, কল ও SMS ব্যবহার করবেন?",
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = CyberPrimary,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                    Text(
                        text = "১. 'START WEB PORTAL SERVER' চালু করুন (Cloud Relay: CONNECTED দেখাবে)।\n২. Vercel বা PWABuilder ওয়েবসাইটে গিয়ে 'Copy Quick Pair Code' ($cloudDeviceId:$pairingPin) পেস্ট করে Connect চাপুন (যেকোনো Wi-Fi বা 4G/5G থেকেই কানেক্ট হবে!)।\n৩. অফলাইনে একই Wi-Fi/Hotspot-এ থাকলে সরাসরি $serverUrl ব্রাউজারে খুলুন।",
                        style = TextStyle(fontSize = 11.sp, color = CyberTextSecondary, lineHeight = 16.sp)
                    )
                    if (!lastRemoteActivity.isNullOrBlank()) {
                        HorizontalDivider(color = CyberSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "Last Remote Event: $lastRemoteActivity",
                            style = TextStyle(
                                fontSize = 10.sp,
                                color = CyberSecondary,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 4.dp)
    ) {
        if (maxWidth >= 700.dp) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 16.dp)
                ) {
                    leftColumnCards()
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 16.dp)
                ) {
                    rightColumnCards()
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item { leftColumnCards() }
                item { rightColumnCards() }
            }
        }
    }
}
