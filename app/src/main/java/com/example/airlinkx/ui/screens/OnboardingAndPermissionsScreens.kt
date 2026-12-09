package com.example.airlinkx.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.airlinkx.core.capabilities.DeviceCapabilityInspector
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.ui.components.GlassCard
import com.example.airlinkx.ui.components.SectionHeader
import com.example.airlinkx.ui.components.StatusPill
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy950
import com.example.ui.theme.Sky400

@Composable
fun OnboardingScreen(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onFinish: () -> Unit
) {
    val s = LocalAppStrings.current
    var page by remember { mutableIntStateOf(0) }

    val slides = listOf(
        Triple(Icons.Default.PanTool, s.onboardingTitle1, s.onboardingBody1),
        Triple(Icons.Default.Screenshot, s.onboardingTitle2, s.onboardingBody2),
        Triple(Icons.Default.SwapHoriz, s.onboardingTitle3, s.onboardingBody3)
    )

    val bgTop = MaterialTheme.colorScheme.background
    val bgMid = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(bgTop, bgMid, bgTop))
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = s.appBrand,
                    style = MaterialTheme.typography.titleLarge,
                    color = Cyan400,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = currentLanguage == lang,
                            onClick = { onSelectLanguage(lang) },
                            label = { Text(lang.displayName) },
                            leadingIcon = { Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("onboarding_lang_${lang.code}")
                        )
                    }
                }
            }

            GlassCard(
                accentBorder = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                val (icon, title, body) = slides[page]
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(Cyan400.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = Cyan400, modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    slides.indices.forEach { idx ->
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(if (idx == page) 28.dp else 10.dp)
                                .background(
                                    if (idx == page) Cyan400 else MaterialTheme.colorScheme.outline,
                                    CircleShape
                                )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onFinish,
                    modifier = Modifier.testTag("onboarding_skip_button")
                ) {
                    Text(s.btnSkip)
                }
                Button(
                    onClick = {
                        if (page < slides.lastIndex) page++ else onFinish()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                    modifier = Modifier.testTag("onboarding_next_button")
                ) {
                    Text(
                        text = if (page < slides.lastIndex) s.btnContinue else s.btnGetStarted,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun PermissionsSetupScreen(
    onRefreshCapabilities: () -> Unit,
    onContinueToDashboard: () -> Unit,
    linoBackgroundEnabled: Boolean = false,
    onToggleLinoBackground: (Boolean) -> Unit = {},
    onOpenBatterySettings: () -> Unit = {}
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val inspector = remember(context) { DeviceCapabilityInspector(context) }

    var refreshTick by remember { mutableIntStateOf(0) }
    var deniedFeedback by remember { mutableStateOf<String?>(null) }
    var lastRequestedPerm by remember { mutableStateOf("") }

    val singlePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshTick++
        onRefreshCapabilities()
        if (!granted) {
            deniedFeedback = if (lastRequestedPerm == Manifest.permission.RECORD_AUDIO) {
                s.micPermissionDeniedErr
            } else {
                s.cameraPermissionDeniedErr
            }
        } else {
            deniedFeedback = null
        }
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick++
        onRefreshCapabilities()
    }

    val cameraGranted = remember(refreshTick) { inspector.hasPermission(Manifest.permission.CAMERA) }
    val micGranted = remember(refreshTick) { inspector.hasPermission(Manifest.permission.RECORD_AUDIO) }
    val batteryIgnored = remember(refreshTick) { inspector.isIgnoringBatteryOptimizations() }
    val wifiPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.NEARBY_WIFI_DEVICES
    } else {
        Manifest.permission.ACCESS_FINE_LOCATION
    }
    val wifiGranted = remember(refreshTick) { inspector.hasPermission(wifiPerm) }
    val btPerms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
    } else {
        arrayOf(Manifest.permission.BLUETOOTH)
    }
    val btGranted = remember(refreshTick) { btPerms.all { inspector.hasPermission(it) } }
    val notifGranted = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            inspector.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else true
    }
    val accessEnabled = remember(refreshTick) { inspector.isAccessibilityServiceEnabled() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionHeader(
                title = s.permissionsTitle,
                subtitle = s.permissionsSubtitle,
                icon = Icons.Default.Security
            )

            if (deniedFeedback != null) {
                GlassCard(accentBorder = false) {
                    Text(
                        text = deniedFeedback!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("permission_error_banner")
                    )
                }
            }

            PermissionRowCard(
                icon = Icons.Default.CameraAlt,
                title = s.permCameraTitle,
                description = s.permCameraDesc,
                granted = cameraGranted,
                buttonLabel = s.grantPermission,
                testTag = "perm_camera_btn",
                onAction = {
                    lastRequestedPerm = Manifest.permission.CAMERA
                    singlePermLauncher.launch(Manifest.permission.CAMERA)
                }
            )

            PermissionRowCard(
                icon = Icons.Default.Mic,
                title = s.permMicTitle,
                description = s.permMicDesc,
                granted = micGranted,
                buttonLabel = s.grantPermission,
                testTag = "perm_mic_btn",
                onAction = {
                    lastRequestedPerm = Manifest.permission.RECORD_AUDIO
                    singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            )

            // Explicit listening master switch & battery optimization guidance
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.linoDisableListeningToggle, style = MaterialTheme.typography.titleMedium)
                        Text(s.linoPrivacyNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = linoBackgroundEnabled,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !micGranted) {
                                lastRequestedPerm = Manifest.permission.RECORD_AUDIO
                                singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                onToggleLinoBackground(wantEnable)
                            }
                        },
                        modifier = Modifier.testTag("perm_listening_master_switch")
                    )
                }
            }

            PermissionRowCard(
                icon = Icons.Default.BatteryChargingFull,
                title = "${s.permBatteryTitle} (${s.optional})",
                description = s.permBatteryDesc,
                granted = batteryIgnored,
                buttonLabel = s.openSettings,
                testTag = "perm_battery_btn",
                onAction = {
                    onOpenBatterySettings()
                    refreshTick++
                }
            )

            PermissionRowCard(
                icon = Icons.Default.Wifi,
                title = s.permWifiTitle,
                description = s.permWifiDesc,
                granted = wifiGranted,
                buttonLabel = s.grantPermission,
                testTag = "perm_wifi_btn",
                onAction = {
                    lastRequestedPerm = wifiPerm
                    singlePermLauncher.launch(wifiPerm)
                }
            )

            PermissionRowCard(
                icon = Icons.Default.Bluetooth,
                title = s.permBluetoothTitle,
                description = s.permBluetoothDesc,
                granted = btGranted,
                buttonLabel = s.grantPermission,
                testTag = "perm_bt_btn",
                onAction = { multiPermLauncher.launch(btPerms) }
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionRowCard(
                    icon = Icons.Default.Notifications,
                    title = s.permNotifTitle,
                    description = s.permNotifDesc,
                    granted = notifGranted,
                    buttonLabel = s.grantPermission,
                    testTag = "perm_notif_btn",
                    onAction = { singlePermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                )
            }

            PermissionRowCard(
                icon = Icons.Default.AccessibilityNew,
                title = "${s.permAccessTitle} (${s.optional})",
                description = s.permAccessDesc,
                granted = accessEnabled,
                buttonLabel = s.openSettings,
                testTag = "perm_access_btn",
                onAction = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            )

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.Screenshot, contentDescription = null, tint = Sky400)
                    Column(Modifier.weight(1f)) {
                        Text(s.permMediaProjTitle, style = MaterialTheme.typography.titleMedium)
                        Text(s.permMediaProjDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(label = "On-Demand", active = true, activeColor = Sky400)
                }
            }

            Button(
                onClick = onContinueToDashboard,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("permissions_continue_btn"),
                colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(s.btnContinue, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PermissionRowCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    val s = LocalAppStrings.current
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Cyan400, modifier = Modifier.size(26.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        label = if (granted) s.granted else s.denied,
                        active = granted,
                        activeColor = Emerald400
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!granted) {
                OutlinedButton(onClick = onAction, modifier = Modifier.testTag(testTag)) {
                    Text(buttonLabel)
                }
            }
        }
    }
}
