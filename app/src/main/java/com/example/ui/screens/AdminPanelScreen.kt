package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.RemoteControlState
import com.example.ui.components.TelemetryChartsCard
import com.example.ui.theme.*
import com.example.ui.viewmodel.ConnectionState
import com.example.ui.viewmodel.LifelineViewModel

@Composable
fun AdminPanelScreen(
    viewModel: LifelineViewModel,
    onToggleConnect: () -> Unit,
    onNavigateTab: (String) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val activeProtocol by viewModel.activeProtocol.collectAsStateWithLifecycle()
    val downloadSpeed by viewModel.downloadSpeed.collectAsStateWithLifecycle()
    val uploadSpeed by viewModel.uploadSpeed.collectAsStateWithLifecycle()
    val killSwitchEnabled by viewModel.killSwitchEnabled.collectAsStateWithLifecycle()
    val isWebPortalRunning by viewModel.isWebPortalRunning.collectAsStateWithLifecycle()
    val remoteServerUrl by viewModel.remoteServerUrl.collectAsStateWithLifecycle()
    val cloudDeviceId by viewModel.cloudDeviceId.collectAsStateWithLifecycle()
    val remotePairingPin by viewModel.remotePairingPin.collectAsStateWithLifecycle()
    val isCloudRelayEnabled by viewModel.isCloudRelayEnabled.collectAsStateWithLifecycle()
    val cloudRelayStatus by viewModel.cloudRelayStatus.collectAsStateWithLifecycle()
    val cloudLatencyMs by RemoteControlState.cloudRelayLatencyMs.collectAsStateWithLifecycle()
    val isAlwaysOn24x7 by viewModel.isAlwaysOn24x7.collectAsStateWithLifecycle()
    val isBatteryUnrestricted by viewModel.isBatteryOptimizationIgnored.collectAsStateWithLifecycle()
    val isCameraStreaming by viewModel.isCameraStreamingToWeb.collectAsStateWithLifecycle()
    val isMicStreaming by viewModel.isMicStreamingToWeb.collectAsStateWithLifecycle()
    val isScreenSharing by viewModel.isScreenSharingActive.collectAsStateWithLifecycle()
    val isIntercomReceiveEnabled by viewModel.isIntercomReceiveEnabled.collectAsStateWithLifecycle()
    val isFullSmsSyncEnabled by viewModel.isFullSmsSyncEnabled.collectAsStateWithLifecycle()
    val isCallSyncEnabled by viewModel.isCallSyncEnabled.collectAsStateWithLifecycle()
    val isRemoteSirenActive by viewModel.isRemoteSirenActive.collectAsStateWithLifecycle()
    val remoteBannerMessage by viewModel.remoteBannerMessage.collectAsStateWithLifecycle()
    val lastRemoteActivity by viewModel.lastRemoteActivity.collectAsStateWithLifecycle()
    val connectedClients by viewModel.connectedWebClients.collectAsStateWithLifecycle()
    val isMeshAdvertising by viewModel.isMeshAdvertising.collectAsStateWithLifecycle()
    val discoveredBeacons by viewModel.discoveredMeshBeacons.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val telemetryHistory by viewModel.telemetryHistory.collectAsStateWithLifecycle()
    val batteryLevelPct by viewModel.batteryLevelPct.collectAsStateWithLifecycle()
    val isDeviceCharging by viewModel.isDeviceCharging.collectAsStateWithLifecycle()
    val batteryDischargeRate by viewModel.batteryDischargeRatePctPerHr.collectAsStateWithLifecycle()

    var revealPin by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CyberBackground)
    ) {
        // Admin Header Bar
        Surface(
            color = CyberSurface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, CyberSurfaceVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("admin_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Dashboard",
                            tint = CyberTextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column {
                        Text(
                            text = "ADMIN COMMAND CENTER",
                            style = TextStyle(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                color = CyberTertiary,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.8.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Device Governance • Access & Audit",
                            style = TextStyle(
                                fontSize = 10.sp,
                                color = CyberTextSecondary
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    color = if (cloudRelayStatus == "CONNECTED") CyberPrimary.copy(alpha = 0.16f) else CyberSurfaceVariant,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(
                        1.dp,
                        if (cloudRelayStatus == "CONNECTED") CyberPrimary.copy(alpha = 0.6f) else CyberTextMuted
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    when (cloudRelayStatus) {
                                        "CONNECTED" -> CyberPrimary
                                        "CONNECTING", "RECONNECTING" -> CyberTertiary
                                        else -> CyberError
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (cloudRelayStatus == "CONNECTED" && cloudLatencyMs != null) {
                                "WSS ${cloudLatencyMs}ms"
                            } else {
                                cloudRelayStatus
                            },
                            style = TextStyle(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (cloudRelayStatus == "CONNECTED") CyberPrimary else CyberTextPrimary
                            )
                        )
                    }
                }
            }
        }

        val credentialsCard: @Composable () -> Unit = {
            // 1. Hero Credentials & Active Sessions Card
            Card(
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(1.dp, CyberTertiary.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    CyberTertiary.copy(alpha = 0.08f),
                                    CyberSecondary.copy(alpha = 0.05f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = "Admin Credentials",
                                tint = CyberTertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "NODE IDENTITY & SESSION ACCESS",
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CyberTertiary,
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                        }
                        Surface(
                            color = CyberSecondary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "${connectedClients.size} VIEWER${if (connectedClients.size == 1) "" else "S"}",
                                style = TextStyle(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = CyberSecondary
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AdminInfoBox(
                            label = "CLOUD ID",
                            value = cloudDeviceId,
                            accent = CyberPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        AdminInfoBox(
                            label = "PAIRING PIN",
                            value = if (revealPin) remotePairingPin else "••••••",
                            accent = CyberTertiary,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { revealPin = !revealPin }
                        )
                    }

                    Text(
                        text = "LAN Endpoint: $remoteServerUrl",
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = CyberTextSecondary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { revealPin = !revealPin },
                            border = BorderStroke(1.dp, CyberTextMuted),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("admin_toggle_pin_visibility_button")
                        ) {
                            Icon(
                                imageVector = if (revealPin) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle PIN Visibility",
                                tint = CyberTextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (revealPin) "Hide" else "Show PIN",
                                fontSize = 11.sp,
                                color = CyberTextPrimary
                            )
                        }

                        Button(
                            onClick = {
                                val pair = "$cloudDeviceId:$remotePairingPin"
                                clipboard.setText(AnnotatedString(pair))
                                Toast.makeText(context, "Quick Pair Code copied", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberSecondary.copy(alpha = 0.2f),
                                contentColor = CyberSecondary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("admin_copy_pair_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy Pair Code",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy Pair", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                viewModel.regenerateRemotePin()
                                revealPin = true
                                Toast.makeText(context, "Pairing PIN rotated", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberTertiary.copy(alpha = 0.18f),
                                contentColor = CyberTertiary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("admin_rotate_pin_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Rotate PIN",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Rotate", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Active Web Clients
                    if (connectedClients.isEmpty()) {
                        Text(
                            text = "No active web admin consoles currently polling this node.",
                            style = TextStyle(fontSize = 11.sp, color = CyberTextMuted)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "ACTIVE CONSOLE SESSIONS",
                                style = TextStyle(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = CyberTextSecondary
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                connectedClients.take(4).forEach { client ->
                                    Surface(
                                        color = CyberPrimary.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, CyberPrimary.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = client,
                                            style = TextStyle(
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = CyberPrimary
                                            ),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val kpiOverviewGrid: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // 2. 4-Tile KPI Overview Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdminKpiTile(
                    title = "VPN TUNNEL",
                    value = if (connectionState == ConnectionState.CONNECTED) "ACTIVE" else connectionState.name,
                    subtitle = "$activeProtocol • ↓$downloadSpeed",
                    accent = if (connectionState == ConnectionState.CONNECTED) CyberPrimary else CyberTextSecondary,
                    icon = Icons.Rounded.VpnKey,
                    modifier = Modifier.weight(1f)
                )
                AdminKpiTile(
                    title = "KILL SWITCH",
                    value = if (killSwitchEnabled) "ARMED" else "STANDBY",
                    subtitle = if (killSwitchEnabled) "Leak Guard Locked" else "Normal Routing",
                    accent = if (killSwitchEnabled) CyberError else CyberSecondary,
                    icon = Icons.Rounded.Shield,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdminKpiTile(
                    title = "PORTAL SERVER",
                    value = if (isWebPortalRunning) "RUNNING" else "STOPPED",
                    subtitle = if (isAlwaysOn24x7) "24/7 Watchdog ON" else "Manual Mode",
                    accent = if (isWebPortalRunning) CyberPrimary else CyberTertiary,
                    icon = Icons.Rounded.Language,
                    modifier = Modifier.weight(1f)
                )
                AdminKpiTile(
                    title = "MESH & ALERTS",
                    value = if (isMeshAdvertising || isRemoteSirenActive) "ALERT ACTIVE" else "${discoveredBeacons.size} PEERS",
                    subtitle = if (isRemoteSirenActive) "Siren Ringing" else "Radar Nominal",
                    accent = if (isMeshAdvertising || isRemoteSirenActive) CyberError else CyberSecondary,
                    icon = Icons.Rounded.CellTower,
                    modifier = Modifier.weight(1f)
                )
            }
            }
        }

        val telemetryChartsSection: @Composable () -> Unit = {
            TelemetryChartsCard(
                activeDeviceLabel = viewModel.activeDeviceLabel,
                telemetryHistory = telemetryHistory,
                batteryLevelPct = batteryLevelPct,
                isCharging = isDeviceCharging,
                dischargeRatePctPerHr = batteryDischargeRate,
                downloadSpeedText = downloadSpeed,
                uploadSpeedText = uploadSpeed
            )
        }

        val governanceCard: @Composable () -> Unit = {
            // 3. Master Security & Service Governance Controls
            Card(
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(1.dp, CyberSurfaceVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "SECURITY & SERVICE GOVERNANCE",
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = CyberSecondary,
                            fontFamily = FontFamily.Monospace
                        )
                    )

                    Button(
                        onClick = onToggleConnect,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (connectionState == ConnectionState.CONNECTED) CyberError else CyberPrimary,
                            contentColor = if (connectionState == ConnectionState.CONNECTED) CyberTextPrimary else CyberBackground
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("admin_vpn_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (connectionState == ConnectionState.CONNECTED) Icons.Rounded.PowerSettingsNew else Icons.Rounded.RocketLaunch,
                            contentDescription = "Toggle VPN Tunnel"
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (connectionState == ConnectionState.CONNECTED) "SEVER / DISCONNECT VPN TUNNEL" else "ESTABLISH VPN TUNNEL",
                            fontWeight = FontWeight.Black,
                            fontSize = 12.sp
                        )
                    }

                    AdminSwitchRow(
                        title = "Emergency Kill Switch",
                        subtitle = "Block non-tunnel outbound traffic when VPN disconnects",
                        checked = killSwitchEnabled,
                        accent = CyberError,
                        testTag = "admin_kill_switch_switch",
                        onCheckedChange = { viewModel.setKillSwitchEnabled(it) }
                    )
                    AdminSwitchRow(
                        title = "Web Console Portal Server",
                        subtitle = "Enable LAN HTTP & Cloud WSS remote management",
                        checked = isWebPortalRunning,
                        accent = CyberPrimary,
                        testTag = "admin_portal_switch",
                        onCheckedChange = { if (it) viewModel.startWebPortal() else viewModel.stopWebPortal() }
                    )
                    AdminSwitchRow(
                        title = "Cloud E2E WSS Relay",
                        subtitle = "Allow remote access from Vercel / 4G-5G networks",
                        checked = isCloudRelayEnabled,
                        accent = CyberSecondary,
                        testTag = "admin_cloud_relay_switch",
                        onCheckedChange = { viewModel.setCloudRelayEnabled(it) }
                    )
                    AdminSwitchRow(
                        title = "24/7 Always-On Watchdog",
                        subtitle = "Auto-restart portal & locks after reboot or app swipe",
                        checked = isAlwaysOn24x7,
                        accent = CyberTertiary,
                        testTag = "admin_always_on_switch",
                        onCheckedChange = { viewModel.setAlwaysOn24x7(it) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.stopRemoteSiren()
                                viewModel.clearRemoteBanner()
                                Toast.makeText(context, "Alerts & banner cleared", Toast.LENGTH_SHORT).show()
                            },
                            border = BorderStroke(1.dp, CyberError.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("admin_silence_button")
                        ) {
                            Icon(Icons.Rounded.VolumeOff, contentDescription = "Silence Alerts", tint = CyberError, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear Alerts", fontSize = 11.sp, color = CyberError, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                val summary = buildString {
                                    appendLine("LIFELINE ADMIN SNAPSHOT")
                                    appendLine("Cloud ID: $cloudDeviceId | Relay: $cloudRelayStatus (${cloudLatencyMs ?: "--"}ms)")
                                    appendLine("VPN: ${connectionState.name} ($activeProtocol) | KillSwitch: $killSwitchEnabled")
                                    appendLine("Portal: $isWebPortalRunning | 24/7: $isAlwaysOn24x7 | BatteryUnrestricted: $isBatteryUnrestricted")
                                    appendLine("Viewers: ${connectedClients.joinToString(", ").ifBlank { "None" }}")
                                    appendLine("Camera: $isCameraStreaming | Mic: $isMicStreaming | Screen: $isScreenSharing")
                                }
                                clipboard.setText(AnnotatedString(summary))
                                Toast.makeText(context, "Admin diagnostics copied", Toast.LENGTH_SHORT).show()
                            },
                            border = BorderStroke(1.dp, CyberSecondary.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("admin_copy_diag_button")
                        ) {
                            Icon(Icons.Rounded.Assignment, contentDescription = "Copy Diagnostics", tint = CyberSecondary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy Report", fontSize = 11.sp, color = CyberSecondary, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (!isBatteryUnrestricted) {
                        OutlinedButton(
                            onClick = {
                                openBatterySettingsSafe(context)
                            },
                            border = BorderStroke(1.dp, CyberTertiary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("admin_battery_opt_button")
                        ) {
                            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = "Battery Optimization", tint = CyberTertiary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Grant Unrestricted 24/7 Battery Access", fontSize = 11.sp, color = CyberTertiary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        val capabilityMatrixCard: @Composable () -> Unit = {
            // 4. Remote Capability & Privacy Matrix
            Card(
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(1.dp, CyberSurfaceVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "REMOTE CAPABILITY & PRIVACY MATRIX",
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = CyberPrimary,
                            fontFamily = FontFamily.Monospace
                        )
                    )

                    AdminSwitchRow(
                        title = "Two-Way Intercom Speaker",
                        subtitle = "Allow authorized Web Console voice playback on speaker",
                        checked = isIntercomReceiveEnabled,
                        accent = CyberSecondary,
                        testTag = "admin_intercom_switch",
                        onCheckedChange = { viewModel.setIntercomReceiveEnabled(it) }
                    )
                    AdminSwitchRow(
                        title = "SMS Inbox Sync Bridge",
                        subtitle = "Sync device SMS inbox to authorized Web Console",
                        checked = isFullSmsSyncEnabled,
                        accent = CyberPrimary,
                        testTag = "admin_sms_sync_switch",
                        onCheckedChange = { viewModel.setFullSmsSyncEnabled(it) }
                    )
                    AdminSwitchRow(
                        title = "Call History Sync Bridge",
                        subtitle = "Sync call log & ring state to authorized Web Console",
                        checked = isCallSyncEnabled,
                        accent = CyberPrimary,
                        testTag = "admin_call_sync_switch",
                        onCheckedChange = { viewModel.setCallSyncEnabled(it) }
                    )

                    HorizontalDivider(color = CyberSurfaceVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusChipPill("CAM", isCameraStreaming, Modifier.weight(1f))
                        StatusChipPill("MIC", isMicStreaming, Modifier.weight(1f))
                        StatusChipPill("SCR", isScreenSharing, Modifier.weight(1f))
                        StatusChipPill("24/7", isBatteryUnrestricted, Modifier.weight(1f))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = {
                                onClose()
                                onNavigateTab("🌐 Remote")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Open Remote Setup →", color = CyberSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = {
                                onClose()
                                onNavigateTab("🚀 Tunnel")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Open Tunnel Control →", color = CyberPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        val auditTimelineCard: @Composable () -> Unit = {
            // 5. Live Audit & Activity Timeline
            Card(
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(1.dp, CyberSurfaceVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "ADMIN AUDIT & SECURITY TIMELINE",
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = CyberTertiary,
                            fontFamily = FontFamily.Monospace
                        )
                    )

                    if (!lastRemoteActivity.isNullOrBlank()) {
                        Surface(
                            color = CyberSecondary.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CyberSecondary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Last Remote Event: $lastRemoteActivity",
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = CyberSecondary
                                ),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (!remoteBannerMessage.isNullOrBlank()) {
                        Surface(
                            color = CyberError.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CyberError.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Active Alert Banner: $remoteBannerMessage",
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = CyberError
                                ),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (logs.isEmpty()) {
                        Text(
                            text = "No audit events recorded yet.",
                            style = TextStyle(fontSize = 12.sp, color = CyberTextMuted)
                        )
                    } else {
                        logs.take(12).forEach { entry ->
                            val levelColor = when (entry.level.uppercase()) {
                                "SUCCESS" -> CyberPrimary
                                "WARN" -> CyberTertiary
                                "ERROR" -> CyberError
                                else -> CyberSecondary
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(CyberBackground.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "[${entry.level}]",
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = levelColor
                                    )
                                )
                                Text(
                                    text = entry.message,
                                    style = TextStyle(
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = CyberTextPrimary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideLayout = maxWidth >= 700.dp
            if (isWideLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // LEFT COLUMN: Credentials, Governance & Capability Matrix
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        credentialsCard()
                        governanceCard()
                        capabilityMatrixCard()
                    }
                    // RIGHT COLUMN: Active Device KPIs, Telemetry Charts & Audit Timeline
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        kpiOverviewGrid()
                        telemetryChartsSection()
                        auditTimelineCard()
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    kpiOverviewGrid()
                    telemetryChartsSection()
                    credentialsCard()
                    governanceCard()
                    capabilityMatrixCard()
                    auditTimelineCard()
                }
            }
        }
    }
}

@Composable
private fun AdminInfoBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CyberBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CyberSurfaceVariant),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = TextStyle(
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    color = CyberTextSecondary
                )
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = accent
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AdminKpiTile(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CyberSurface),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = TextStyle(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = CyberTextSecondary
                    )
                )
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = value,
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = accent
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = TextStyle(
                    fontSize = 10.sp,
                    color = CyberTextMuted
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AdminSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CyberBackground.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = CyberTextPrimary
                )
            )
            Text(
                text = subtitle,
                style = TextStyle(
                    fontSize = 10.sp,
                    color = CyberTextSecondary
                )
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CyberBackground,
                checkedTrackColor = accent,
                uncheckedThumbColor = CyberTextSecondary,
                uncheckedTrackColor = CyberSurfaceVariant
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun StatusChipPill(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (active) CyberPrimary.copy(alpha = 0.14f) else CyberBackground,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (active) CyberPrimary.copy(alpha = 0.5f) else CyberSurfaceVariant),
        modifier = modifier
    ) {
        Text(
            text = if (active) "$label ✓" else "$label OFF",
            style = TextStyle(
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (active) CyberPrimary else CyberTextMuted
            ),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
        )
    }
}

private fun openBatterySettingsSafe(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {}
    }
}
