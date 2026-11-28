package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import com.example.ui.viewmodel.LifelineViewModel

@Composable
fun RemoteControlScreen(viewModel: LifelineViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val isWebPortalRunning by viewModel.isWebPortalRunning.collectAsStateWithLifecycle()
    val serverUrl by viewModel.remoteServerUrl.collectAsStateWithLifecycle()
    val pairingPin by viewModel.remotePairingPin.collectAsStateWithLifecycle()
    val isScreenSharingActive by viewModel.isScreenSharingActive.collectAsStateWithLifecycle()
    val isCameraStreamingToWeb by viewModel.isCameraStreamingToWeb.collectAsStateWithLifecycle()
    val remoteCameraFacingBack by viewModel.remoteCameraFacingBack.collectAsStateWithLifecycle()
    val remoteCameraTorch by viewModel.remoteCameraTorch.collectAsStateWithLifecycle()
    val isFullSmsSyncEnabled by viewModel.isFullSmsSyncEnabled.collectAsStateWithLifecycle()
    val isCallSyncEnabled by viewModel.isCallSyncEnabled.collectAsStateWithLifecycle()
    val liveCallState by viewModel.liveCallState.collectAsStateWithLifecycle()
    val recentDeviceSms by viewModel.recentDeviceSms.collectAsStateWithLifecycle()
    val recentDeviceCalls by viewModel.recentDeviceCalls.collectAsStateWithLifecycle()
    val isRemoteSirenActive by viewModel.isRemoteSirenActive.collectAsStateWithLifecycle()
    val remoteBannerMessage by viewModel.remoteBannerMessage.collectAsStateWithLifecycle()
    val lastRemoteActivity by viewModel.lastRemoteActivity.collectAsStateWithLifecycle()
    val connectedWebClients by viewModel.connectedWebClients.collectAsStateWithLifecycle()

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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // 1. Web Remote Portal Header & Server Control Card
        item {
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

                    // Server URL Box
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
                                text = "LOCAL WEB CONSOLE URL",
                                style = TextStyle(
                                    fontSize = 9.sp,
                                    color = CyberTextMuted,
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                            Text(
                                text = serverUrl,
                                style = TextStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CyberSecondary,
                                    fontFamily = FontFamily.Monospace
                                ),
                                modifier = Modifier.testTag("remote_server_url_text")
                            )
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
                                    tint = CyberPrimary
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
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (connectedWebClients.isEmpty()) {
                                "🖥️ কানেক্টেড ব্রাউজার/ডিভাইস: ০ (একাধিক ডিভাইস থেকে একসাথে যুক্ত হতে পারবেন)"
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
        }

        // 2. 6-Digit Pairing PIN Security Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CyberSurface),
                border = BorderStroke(1.dp, CyberTertiary.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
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
                            text = "ওয়েবসাইটে লগইন করতে এই ৬-ডিজিটের পিন ব্যবহার করুন",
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
            }
        }

        // 3. Live Screen Share (MediaProjection) + Live Camera Feed Card
        item {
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
                                    text = "ওয়েবসাইট থেকে ফোনের ফ্রন্ট/ব্যাক ক্যামেরা লাইভ দেখুন",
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
                }
            }
        }

        // 4. SMS & Call Remote Bridge Permissions Card (Pulse-SMS Style)
        item {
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
        }

        // 5. Remote Siren & Banner Status Card (if active)
        if (isRemoteSirenActive || !remoteBannerMessage.isNullOrBlank()) {
            item {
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
        }

        // 6. Usage Guide & Last Activity Card
        item {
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
                        text = "১. 'START WEB PORTAL SERVER' চালু করুন।\n২. প্রয়োজন অনুযায়ী Screen Share, Live Camera, SMS Sync বা Call Sync সুইচ অন করুন।\n৩. ব্রাউজারে $serverUrl (বা GitHub Pages ওয়েবসাইট) খুলে ৬-ডিজিট PIN দিয়ে Connect করুন।",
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
}
