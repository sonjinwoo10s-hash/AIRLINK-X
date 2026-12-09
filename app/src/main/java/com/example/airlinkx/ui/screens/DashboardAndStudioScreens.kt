package com.example.airlinkx.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.airlinkx.core.domain.ActionCategory
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.CapabilityLevel
import com.example.airlinkx.core.domain.DeviceCapabilitiesReport
import com.example.airlinkx.core.domain.DiscoveredPeer
import com.example.airlinkx.core.domain.GestureRuleConfig
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.HandTrackingFrame
import com.example.airlinkx.core.domain.TransferItem
import com.example.airlinkx.core.domain.TransferStatus
import com.example.airlinkx.core.domain.UserPreferencesState
import com.example.airlinkx.core.domain.VisionDiagnostics
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.data.db.ActionLogEntity
import com.example.airlinkx.data.db.GestureProfileEntity
import com.example.airlinkx.ui.components.GlassCard
import com.example.airlinkx.ui.components.HandLandmarkOverlay
import com.example.airlinkx.ui.components.SectionHeader
import com.example.airlinkx.ui.components.StatusPill
import com.example.airlinkx.ui.components.formatBytes
import com.example.airlinkx.vision.AirVisionEngine
import com.example.airlinkx.vision.HandLandmarkerModelManager
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Navy850
import com.example.ui.theme.Navy950
import com.example.ui.theme.Rose400
import com.example.ui.theme.Sky400

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    prefs: UserPreferencesState,
    visionDiagnostics: VisionDiagnostics,
    modelState: HandLandmarkerModelManager.ModelState,
    capabilities: DeviceCapabilitiesReport,
    activeProfile: GestureProfileEntity?,
    selectedPeer: DiscoveredPeer?,
    transfers: List<TransferItem>,
    actionLogs: List<ActionLogEntity>,
    browserServerRunning: Boolean,
    onNavigate: (String) -> Unit,
    onDownloadModel: () -> Unit,
    onToggleLanguage: () -> Unit
) {
    val s = LocalAppStrings.current
    val activeTransfers = transfers.count { it.status == TransferStatus.TRANSFERRING || it.status == TransferStatus.QUEUED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 980.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Hero Banner
            GlassCard(accentBorder = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.appBrand, style = MaterialTheme.typography.displaySmall, color = Cyan400)
                        Text(s.tagline, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "${capabilities.deviceManufacturer} ${capabilities.deviceModel} • Android ${capabilities.androidVersion} (API ${capabilities.apiLevel})" +
                                (capabilities.harmonyOsInfo?.let { " • $it" } ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = Sky400
                        )
                    }
                    OutlinedButton(onClick = onToggleLanguage, modifier = Modifier.testTag("dashboard_lang_toggle")) {
                        Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (prefs.language == AppLanguage.ENGLISH) "العربية" else "EN")
                    }
                }
            }

            // Huawei Mode Banner + Compatibility Honesty
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.PanTool, contentDescription = null, tint = Cyan400)
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = activeProfile?.name ?: s.huaweiModeBanner,
                            style = MaterialTheme.typography.titleMedium,
                            color = Cyan400
                        )
                        Text(s.huaweiBoundaryNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { onNavigate("profiles") }, modifier = Modifier.testTag("dash_profiles_btn")) {
                        Text(s.profilesTitle)
                    }
                }
            }

            // Model Download Alert if Missing
            if (modelState is HandLandmarkerModelManager.ModelState.Missing || modelState is HandLandmarkerModelManager.ModelState.Error) {
                GlassCard {
                    SectionHeader(title = s.modelMissingTitle, subtitle = s.modelMissingDesc, icon = Icons.Default.CloudDownload)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onDownloadModel,
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                        modifier = Modifier.testTag("dash_download_model_btn")
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(s.downloadModel, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (modelState is HandLandmarkerModelManager.ModelState.Downloading) {
                GlassCard {
                    Text("Downloading Hand Landmarker model...", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { modelState.progress }, modifier = Modifier.fillMaxWidth())
                }
            }

            // Status Grid
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = 2
            ) {
                GlassCard(modifier = Modifier.weight(1f).widthIn(min = 260.dp)) {
                    SectionHeader(
                        title = s.airVisionStatus,
                        icon = Icons.Default.Visibility,
                        trailing = {
                            StatusPill(
                                label = if (visionDiagnostics.isCameraActive) s.cameraActive else s.cameraStandby,
                                active = visionDiagnostics.isCameraActive,
                                activeColor = Emerald400,
                                inactiveColor = Amber400
                            )
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${s.gestureStatus}: ${s.gestureLabel(visionDiagnostics.currentGesture)}",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = "${s.fpsLabel}: ${"%.1f".format(visionDiagnostics.fps)} • ${s.latencyLabel}: ${visionDiagnostics.latencyMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                GlassCard(modifier = Modifier.weight(1f).widthIn(min = 260.dp)) {
                    SectionHeader(
                        title = s.connectionStatus,
                        icon = Icons.Default.Devices,
                        trailing = {
                            StatusPill(
                                label = if (selectedPeer != null || browserServerRunning) "Ready" else "Standby",
                                active = selectedPeer != null || browserServerRunning,
                                activeColor = Cyan400,
                                inactiveColor = Amber400
                            )
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = selectedPeer?.let { "${it.displayName} (${it.hostAddress})" } ?: "No target peer selected",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = "${s.transferActivity}: $activeTransfers active • ${transfers.size} total",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Quick Controls
            GlassCard {
                SectionHeader(title = s.quickControls, icon = Icons.Default.Bolt)
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickTileButton(s.studioTitle, Icons.Default.CameraAlt, "quick_studio") { onNavigate("studio") }
                    QuickTileButton(s.gestureConfigTitle, Icons.Default.Tune, "quick_config") { onNavigate("gesture_config") }
                    QuickTileButton(s.airControlTitle, Icons.Default.Gesture, "quick_control") { onNavigate("air_control") }
                    QuickTileButton(s.screenshotWorkspaceTitle, Icons.Default.Screenshot, "quick_screen") { onNavigate("screen") }
                    QuickTileButton(s.fileManagerTitle, Icons.Default.SwapHoriz, "quick_files") { onNavigate("files") }
                    QuickTileButton(s.qrPairingTitle, Icons.Default.QrCode2, "quick_qr") { onNavigate("qr_pairing") }
                    QuickTileButton(s.browserReceiverTitle, Icons.Default.Devices, "quick_browser") { onNavigate("browser_receiver") }
                    QuickTileButton(s.diagnosticsTitle, Icons.Default.Memory, "quick_diag") { onNavigate("diagnostics") }
                    QuickTileButton(s.permissionsTitle, Icons.Default.Security, "quick_perms") { onNavigate("permissions") }
                    QuickTileButton(s.settingsTitle, Icons.Default.Settings, "quick_settings") { onNavigate("settings") }
                    QuickTileButton(s.historyTitle, Icons.Default.History, "quick_history") { onNavigate("history") }
                }
            }

            // Recent Actions + Hardware Readiness
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = 2
            ) {
                GlassCard(modifier = Modifier.weight(1f).widthIn(min = 260.dp)) {
                    SectionHeader(title = s.recentActions, icon = Icons.Default.History)
                    Spacer(Modifier.height(8.dp))
                    if (actionLogs.isEmpty()) {
                        Text(s.noItemsYet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        actionLogs.take(5).forEach { log ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${log.gesture} → ${log.action}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                StatusPill(label = if (log.succeeded) "OK" else "Fail", active = log.succeeded)
                            }
                        }
                    }
                }

                GlassCard(modifier = Modifier.weight(1f).widthIn(min = 260.dp)) {
                    SectionHeader(title = s.deviceCapabilities, icon = Icons.Default.Memory)
                    Spacer(Modifier.height(8.dp))
                    capabilities.items.take(5).forEach { cap ->
                        val title = if (prefs.language == AppLanguage.ARABIC) cap.titleAr else cap.titleEn
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            StatusPill(
                                label = s.capabilityLevelLabel(cap.level),
                                active = cap.level == CapabilityLevel.SUPPORTED,
                                activeColor = Emerald400,
                                inactiveColor = if (cap.level == CapabilityLevel.PARTIALLY_SUPPORTED) Amber400 else Rose400
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTileButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Navy850)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Cyan400, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun LiveGestureStudioScreen(
    visionEngine: AirVisionEngine,
    diagnostics: VisionDiagnostics,
    latestFrame: HandTrackingFrame?,
    modelState: HandLandmarkerModelManager.ModelState,
    showOverlay: Boolean,
    onToggleOverlay: (Boolean) -> Unit,
    onDownloadModel: () -> Unit,
    onOpenConfig: () -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCamPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraEnabled by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(true) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamPermission = granted
        if (granted) {
            cameraEnabled = true
            previewViewRef?.let { visionEngine.startCamera(lifecycleOwner, it, useFrontCamera) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            visionEngine.stopCamera()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 980.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionHeader(
                title = s.studioTitle,
                icon = Icons.Default.CameraAlt,
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s.diagnosticOverlay, style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = showOverlay, onCheckedChange = onToggleOverlay)
                    }
                }
            )

            if (modelState !is HandLandmarkerModelManager.ModelState.Ready) {
                GlassCard(accentBorder = true) {
                    Text(s.modelMissingTitle, style = MaterialTheme.typography.titleMedium, color = Amber400)
                    Spacer(Modifier.height(4.dp))
                    Text(s.modelMissingDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onDownloadModel,
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                        modifier = Modifier.testTag("studio_download_model_btn")
                    ) {
                        Text(s.downloadModel, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Camera Preview + Hand Landmarks Overlay
            GlassCard(accentBorder = cameraEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Navy950),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasCamPermission && cameraEnabled) {
                        AndroidView(
                            factory = { ctx ->
                                PreviewView(ctx).apply {
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
                                    previewViewRef = this
                                    visionEngine.startCamera(lifecycleOwner, this, useFrontCamera)
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (showOverlay) {
                            HandLandmarkOverlay(frame = latestFrame)
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.VideocamOff, contentDescription = null, tint = Cyan400, modifier = Modifier.size(44.dp))
                            Text(
                                text = if (!hasCamPermission) s.cameraPermissionDeniedErr else s.cameraStandby,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Live HUD Badge
                    if (showOverlay) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Navy950.copy(alpha = 0.78f))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "${s.gestureLabel(diagnostics.currentGesture)} (${(diagnostics.confidence * 100).toInt()}%)",
                                style = MaterialTheme.typography.titleMedium,
                                color = Cyan400
                            )
                            Text(
                                text = "${s.trackingStateLabel}: ${s.lifecycleLabel(diagnostics.trackingState)} • ${s.handednessLabel}: ${diagnostics.handedness.name}",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                text = "${s.fpsLabel}: ${"%.1f".format(diagnostics.fps)} • ${s.latencyLabel}: ${diagnostics.latencyMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = Sky400
                            )
                            if (latestFrame?.sequenceProgress?.isNotBlank() == true) {
                                Text(
                                    text = "${s.sequenceLabel}: ${latestFrame.sequenceProgress}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Emerald400
                                )
                            }
                            if (diagnostics.lastError != null) {
                                Text(
                                    text = "Error: ${diagnostics.lastError}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Rose400
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (!hasCamPermission) {
                                permLauncher.launch(Manifest.permission.CAMERA)
                            } else if (cameraEnabled) {
                                cameraEnabled = false
                                visionEngine.stopCamera()
                            } else {
                                cameraEnabled = true
                                previewViewRef?.let { visionEngine.startCamera(lifecycleOwner, it, useFrontCamera) }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (cameraEnabled) Rose400 else Cyan400,
                            contentColor = Navy950
                        ),
                        modifier = Modifier.weight(1f).testTag("studio_toggle_camera_btn")
                    ) {
                        Text(if (cameraEnabled) s.stopAirVision else s.startAirVision, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            useFrontCamera = !useFrontCamera
                            if (cameraEnabled) {
                                previewViewRef?.let { visionEngine.startCamera(lifecycleOwner, it, useFrontCamera) }
                            }
                        },
                        modifier = Modifier.testTag("studio_switch_lens_btn")
                    ) {
                        Text(if (useFrontCamera) "Front" else "Rear")
                    }
                    OutlinedButton(onClick = onOpenConfig, modifier = Modifier.testTag("studio_open_config_btn")) {
                        Text(s.gestureConfigTitle)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GestureConfigurationScreen(
    activeProfileId: Long,
    rules: List<GestureRuleConfig>,
    onSaveRule: (GestureRuleConfig) -> Unit
) {
    val s = LocalAppStrings.current
    var selectedGesture by remember { mutableStateOf(GestureType.GRABSHOT_SEQUENCE) }
    val existing = rules.firstOrNull { it.gesture == selectedGesture }

    var primaryAction by remember(selectedGesture, existing) { mutableStateOf(existing?.primaryAction ?: AirActionType.NONE) }
    var secondaryAction by remember(selectedGesture, existing) { mutableStateOf(existing?.secondaryAction ?: AirActionType.NONE) }
    var holdAction by remember(selectedGesture, existing) { mutableStateOf(existing?.holdAction ?: AirActionType.NONE) }
    var releaseAction by remember(selectedGesture, existing) { mutableStateOf(existing?.releaseAction ?: AirActionType.NONE) }
    var sensitivity by remember(selectedGesture, existing) { mutableFloatStateOf(existing?.sensitivity ?: 0.72f) }
    var cooldownMs by remember(selectedGesture, existing) { mutableLongStateOf(existing?.cooldownMs ?: 900L) }
    var doubleTrigger by remember(selectedGesture, existing) { mutableStateOf(existing?.doubleTriggerEnabled ?: false) }
    var requiresConfirm by remember(selectedGesture, existing) { mutableStateOf(existing?.requiresConfirmation ?: false) }
    var enabled by remember(selectedGesture, existing) { mutableStateOf(existing?.enabled ?: true) }
    var customPkg by remember(selectedGesture, existing) { mutableStateOf(existing?.customPackageName ?: "") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 920.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.gestureConfigTitle, icon = Icons.Default.Tune)

            GlassCard {
                Text("1. Select Gesture", style = MaterialTheme.typography.titleMedium, color = Cyan400)
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GestureType.entries.filter { it != GestureType.NONE }.forEach { gesture ->
                        FilterChip(
                            selected = selectedGesture == gesture,
                            onClick = { selectedGesture = gesture },
                            label = { Text(s.gestureLabel(gesture)) },
                            modifier = Modifier.testTag("config_gesture_${gesture.name}")
                        )
                    }
                }
            }

            GlassCard(accentBorder = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.gestureLabel(selectedGesture), style = MaterialTheme.typography.titleLarge, color = Cyan400)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Spacer(Modifier.height(12.dp))

                ActionSelectorRow("Primary Action", primaryAction, "primary_action_dd") { primaryAction = it }
                Spacer(Modifier.height(8.dp))
                ActionSelectorRow("Secondary Action (Conflict-Checked)", secondaryAction, "secondary_action_dd") { secondaryAction = it }
                Spacer(Modifier.height(8.dp))
                ActionSelectorRow("Hold Behavior", holdAction, "hold_action_dd") { holdAction = it }
                Spacer(Modifier.height(8.dp))
                ActionSelectorRow("Release Behavior", releaseAction, "release_action_dd") { releaseAction = it }

                if (primaryAction == AirActionType.CUSTOM_LAUNCH_APP) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customPkg,
                        onValueChange = { customPkg = it },
                        label = { Text("Target App Package Name (e.g. com.huawei.himovie)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text("${s.sensitivitySetting}: ${(sensitivity * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                Slider(value = sensitivity, onValueChange = { sensitivity = it }, valueRange = 0.4f..0.95f)

                Text("${s.cooldownSetting}: ${cooldownMs}ms", style = MaterialTheme.typography.bodyMedium)
                Slider(value = cooldownMs.toFloat(), onValueChange = { cooldownMs = it.toLong() }, valueRange = 250f..3000f)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Double-Recognition Guard", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = doubleTrigger, onCheckedChange = { doubleTrigger = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Require Explicit Confirmation", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = requiresConfirm, onCheckedChange = { requiresConfirm = it })
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        onSaveRule(
                            GestureRuleConfig(
                                id = existing?.id ?: 0L,
                                profileId = activeProfileId,
                                gesture = selectedGesture,
                                primaryAction = primaryAction,
                                secondaryAction = secondaryAction,
                                holdAction = holdAction,
                                releaseAction = releaseAction,
                                doubleTriggerEnabled = doubleTrigger,
                                cooldownMs = cooldownMs,
                                sensitivity = sensitivity,
                                requiresConfirmation = requiresConfirm,
                                enabled = enabled,
                                customPackageName = customPkg
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_gesture_rule_btn")
                ) {
                    Text(s.save, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ActionSelectorRow(
    label: String,
    selected: AirActionType,
    tag: String,
    onSelected: (AirActionType) -> Unit
) {
    val s = LocalAppStrings.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().testTag(tag)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s.actionLabel(selected), color = Cyan400)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ActionCategory.entries.forEach { category ->
                AirActionType.entries.filter { it.category == category }.forEach { action ->
                    DropdownMenuItem(
                        text = { Text("[${s.categoryLabel(category)}] ${s.actionLabel(action)}") },
                        onClick = {
                            onSelected(action)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
