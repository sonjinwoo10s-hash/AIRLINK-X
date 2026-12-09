package com.example.airlinkx.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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
import com.example.airlinkx.core.domain.LinoState
import com.example.airlinkx.core.domain.LinoUiState
import com.example.airlinkx.core.domain.LinoVoiceStyle
import com.example.airlinkx.core.domain.SmartRoutineConfig
import com.example.airlinkx.core.domain.TransferItem
import com.example.airlinkx.core.domain.TransferStatus
import com.example.airlinkx.core.domain.UserPreferencesState
import com.example.airlinkx.core.domain.VisionDiagnostics
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.data.db.ActionLogEntity
import com.example.airlinkx.data.db.GestureProfileEntity
import com.example.airlinkx.data.db.VoiceCommandEntity
import com.example.airlinkx.ui.components.GlassCard
import com.example.airlinkx.ui.components.HandLandmarkOverlay
import com.example.airlinkx.ui.components.SectionHeader
import com.example.airlinkx.ui.components.StatusPill
import com.example.airlinkx.ui.components.formatBytes
import com.example.airlinkx.vision.AirVisionEngine
import com.example.airlinkx.vision.HandLandmarkerModelManager
import kotlin.math.sin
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
    onToggleLanguage: () -> Unit,
    linoState: LinoUiState = LinoUiState(),
    recentVoiceCommands: List<VoiceCommandEntity> = emptyList(),
    onTalkToLino: () -> Unit = {},
    onToggleLinoBackground: (Boolean) -> Unit = {},
    onPauseLino: () -> Unit = {},
    onResumeLino: () -> Unit = {},
    onDisableLino: () -> Unit = {},
    onSubmitLinoCommand: (String) -> Unit = {},
    onResolveLinoConfirm: (Boolean) -> Unit = {},
    onRefreshCapabilities: () -> Unit = {},
    onQuickVolume: (Boolean) -> Unit = {},
    onQuickMediaToggle: () -> Unit = {},
    onQuickWifiPanel: () -> Unit = {},
    onQuickCamera: () -> Unit = {},
    onQuickLock: () -> Unit = {},
    onQuickScreenshot: () -> Unit = {},
    smartRoutines: List<SmartRoutineConfig> = emptyList(),
    pendingRoutine: SmartRoutineConfig? = null,
    onResolveRoutineConfirm: (Boolean) -> Unit = {},
    onSelectVoiceStyle: (LinoVoiceStyle) -> Unit = {},
    onPreviewVoice: () -> Unit = {}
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

            // Central LINO Voice Assistant Card
            LinoAssistantHeroCard(
                prefs = prefs,
                linoState = linoState,
                recentVoiceCommands = recentVoiceCommands,
                onTalkToLino = onTalkToLino,
                onToggleBackground = onToggleLinoBackground,
                onPause = onPauseLino,
                onResume = onResumeLino,
                onDisable = onDisableLino,
                onSubmitCommand = onSubmitLinoCommand,
                onResolveConfirm = onResolveLinoConfirm,
                onRefreshMicPerm = onRefreshCapabilities,
                onSelectVoiceStyle = onSelectVoiceStyle,
                onPreviewVoice = onPreviewVoice
            )

            // Pending Smart Routine Confirmation Card
            pendingRoutine?.let { routine ->
                GlassCard(accentBorder = true) {
                    SectionHeader(
                        title = "${s.routinesTitle}: ${routine.name}",
                        subtitle = "${routine.triggerType.name} → ${routine.actionSequence.joinToString(" → ") { s.actionLabel(it) }}",
                        icon = Icons.Default.AutoAwesome
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onResolveRoutineConfirm(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald400, contentColor = Navy950),
                            modifier = Modifier.testTag("dash_routine_confirm_yes")
                        ) { Text(s.approve, fontWeight = FontWeight.Bold) }
                        OutlinedButton(
                            onClick = { onResolveRoutineConfirm(false) },
                            modifier = Modifier.testTag("dash_routine_confirm_no")
                        ) { Text(s.cancel) }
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

            // Quick Controls (Unified Device + Navigation Tiles)
            GlassCard {
                SectionHeader(title = s.quickControls, icon = Icons.Default.Bolt)
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickTileButton("Vol +", Icons.Default.VolumeUp, "quick_vol_up") { onQuickVolume(true) }
                    QuickTileButton("Vol -", Icons.Default.VolumeDown, "quick_vol_down") { onQuickVolume(false) }
                    QuickTileButton("Play/Pause", Icons.Default.PlayArrow, "quick_media_toggle") { onQuickMediaToggle() }
                    QuickTileButton(s.captureScreenshot, Icons.Default.Screenshot, "quick_capture_now") { onQuickScreenshot() }
                    QuickTileButton("Wi-Fi Panel", Icons.Default.Wifi, "quick_wifi") { onQuickWifiPanel() }
                    QuickTileButton("Camera", Icons.Default.CameraAlt, "quick_device_cam") { onQuickCamera() }
                    QuickTileButton("Lock", Icons.Default.Lock, "quick_lock") { onQuickLock() }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickTileButton(s.studioTitle, Icons.Default.CameraAlt, "quick_studio") { onNavigate("studio") }
                    QuickTileButton(s.gestureConfigTitle, Icons.Default.Tune, "quick_config") { onNavigate("gesture_config") }
                    QuickTileButton(s.airControlTitle, Icons.Default.Gesture, "quick_control") { onNavigate("air_control") }
                    QuickTileButton(s.screenshotWorkspaceTitle, Icons.Default.Screenshot, "quick_screen") { onNavigate("screen") }
                    QuickTileButton(s.fileManagerTitle, Icons.Default.SwapHoriz, "quick_files") { onNavigate("files") }
                    QuickTileButton("${s.routinesTitle} (${smartRoutines.count { it.enabled }})", Icons.Default.AutoAwesome, "quick_routines") { onNavigate("routines") }
                    QuickTileButton(s.qrPairingTitle, Icons.Default.QrCode2, "quick_qr") { onNavigate("qr_pairing") }
                    QuickTileButton(s.browserReceiverTitle, Icons.Default.Devices, "quick_browser") { onNavigate("browser_receiver") }
                    QuickTileButton(s.privacyCenterTitle, Icons.Default.PrivacyTip, "quick_privacy") { onNavigate("privacy") }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinoAssistantHeroCard(
    prefs: UserPreferencesState,
    linoState: LinoUiState,
    recentVoiceCommands: List<VoiceCommandEntity>,
    onTalkToLino: () -> Unit,
    onToggleBackground: (Boolean) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDisable: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onResolveConfirm: (Boolean) -> Unit,
    onRefreshMicPerm: () -> Unit,
    onSelectVoiceStyle: (LinoVoiceStyle) -> Unit = {},
    onPreviewVoice: () -> Unit = {}
) {
    val s = LocalAppStrings.current
    var commandText by remember { mutableStateOf("") }
    var pendingMode by remember { mutableStateOf("talk") }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        onRefreshMicPerm()
        if (granted) {
            if (pendingMode == "bg") onToggleBackground(true) else onTalkToLino()
        }
    }

    val isActiveListening = linoState.state == LinoState.WAKE_LISTENING ||
        linoState.state == LinoState.COMMAND_LISTENING ||
        linoState.state == LinoState.SPEAKING

    val statusColor = when (linoState.state) {
        LinoState.COMMAND_LISTENING, LinoState.SPEAKING -> Emerald400
        LinoState.WAKE_LISTENING -> Cyan400
        LinoState.AWAITING_CONFIRMATION, LinoState.PAUSED -> Amber400
        LinoState.ERROR -> Rose400
        else -> Sky400
    }

    GlassCard(accentBorder = isActiveListening || linoState.pendingConfirmation != null) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("dash_lino_card")) {
            SectionHeader(
                title = s.linoTitle,
                subtitle = s.linoSubtitle,
                icon = Icons.Default.GraphicEq,
                trailing = {
                    StatusPill(
                        label = s.linoStateLabel(linoState.state),
                        active = isActiveListening,
                        activeColor = statusColor,
                        inactiveColor = statusColor
                    )
                }
            )

            // Animated Voice Waveform Visualizer
            LinoWaveformBar(
                rms = linoState.audioLevelRms,
                state = linoState.state
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${s.linoWakeWordLabel}: \"${prefs.linoWakeWord}\" / \"لينو\" • ${if (linoState.onDeviceRecognizerAvailable) "On-Device Speech" else "System/Text"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Sky400,
                    modifier = Modifier.weight(1f)
                )
                if (linoState.micInUseByOtherApp) {
                    StatusPill(label = "Mic Busy", active = false, inactiveColor = Amber400)
                }
            }

            // Interactive Voice Control Buttons
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (!linoState.micPermissionGranted) {
                            pendingMode = "talk"
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            onTalkToLino()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                    modifier = Modifier.testTag("dash_lino_talk_btn")
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.linoTalkNow, fontWeight = FontWeight.Bold)
                }

                if (!linoState.backgroundEnabled) {
                    OutlinedButton(
                        onClick = {
                            if (!linoState.micPermissionGranted) {
                                pendingMode = "bg"
                                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                onToggleBackground(true)
                            }
                        },
                        modifier = Modifier.testTag("dash_lino_bg_btn")
                    ) {
                        Text(s.linoEnable)
                    }
                } else {
                    if (linoState.isPaused) {
                        OutlinedButton(onClick = onResume, modifier = Modifier.testTag("dash_lino_resume_btn")) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.resume)
                        }
                    } else {
                        OutlinedButton(onClick = onPause, modifier = Modifier.testTag("dash_lino_pause_btn")) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.pause)
                        }
                    }
                    OutlinedButton(onClick = onDisable, modifier = Modifier.testTag("dash_lino_disable_btn")) {
                        Icon(Icons.Default.MicOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.linoDisable)
                    }
                }
            }

            // Sensitive Confirmation Prompt Card
            linoState.pendingConfirmation?.let { pending ->
                val prompt = if (prefs.language == AppLanguage.ARABIC) pending.promptAr else pending.promptEn
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Amber400.copy(alpha = 0.14f))
                        .padding(12.dp)
                        .testTag("dash_lino_confirm_card"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(s.linoConfirmTitle, style = MaterialTheme.typography.titleSmall, color = Amber400)
                    Text(prompt, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onResolveConfirm(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald400, contentColor = Navy950),
                            modifier = Modifier.testTag("dash_lino_confirm_yes")
                        ) { Text(s.approve, fontWeight = FontWeight.Bold) }
                        OutlinedButton(
                            onClick = { onResolveConfirm(false) },
                            modifier = Modifier.testTag("dash_lino_confirm_no")
                        ) { Text(s.cancel) }
                    }
                }
            }

            // Quick Voice Persona Selector & Preview
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LinoVoiceStyle.entries.forEach { style ->
                    FilterChip(
                        selected = prefs.linoVoiceStyle == style,
                        onClick = { onSelectVoiceStyle(style) },
                        label = { Text(s.voiceStyleLabel(style), style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("dash_voice_style_${style.name}")
                    )
                }
                OutlinedButton(
                    onClick = onPreviewVoice,
                    modifier = Modifier.testTag("dash_voice_preview_btn")
                ) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.previewVoice, style = MaterialTheme.typography.labelSmall)
                }
            }

            // Transcript & Response Feedback
            if (linoState.lastTranscript.isNotBlank() || linoState.lastResponse.isNotBlank() || linoState.lastError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                        .padding(10.dp)
                        .testTag("dash_lino_response"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (linoState.lastTranscript.isNotBlank()) {
                        Text("\"${linoState.lastTranscript}\"", style = MaterialTheme.typography.labelLarge, color = Cyan400)
                    }
                    if (linoState.lastResponse.isNotBlank()) {
                        Text(linoState.lastResponse, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (linoState.lastError != null) {
                        Text(linoState.lastError, style = MaterialTheme.typography.labelSmall, color = Rose400)
                    }
                }
            }

            // Text Command Fallback & Bilingual Command Input Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = commandText,
                    onValueChange = { commandText = it },
                    placeholder = { Text(s.linoCommandHint, maxLines = 1) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("dash_lino_input")
                )
                Button(
                    onClick = {
                        if (commandText.isNotBlank()) {
                            onSubmitCommand(commandText)
                            commandText = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                    modifier = Modifier.height(52.dp).testTag("dash_lino_send_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = s.linoSendCommand, modifier = Modifier.size(18.dp))
                }
            }

            if (recentVoiceCommands.isNotEmpty()) {
                Text(
                    text = recentVoiceCommands.take(2).joinToString(" • ") { "${it.intent} (${if (it.succeeded) "OK" else "Prompt"})" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(s.linoPrivacyNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LinoWaveformBar(rms: Float, state: LinoState) {
    val isActiveWave = state == LinoState.WAKE_LISTENING ||
        state == LinoState.COMMAND_LISTENING ||
        state == LinoState.SPEAKING ||
        state == LinoState.PROCESSING

    val phase = if (isActiveWave) {
        val transition = rememberInfiniteTransition(label = "lino_wave")
        val animatedPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
            label = "lino_wave_phase"
        )
        animatedPhase
    } else {
        0f
    }

    val activeColor = when (state) {
        LinoState.COMMAND_LISTENING -> Emerald400
        LinoState.SPEAKING -> Sky400
        LinoState.WAKE_LISTENING -> Cyan400
        LinoState.AWAITING_CONFIRMATION -> Amber400
        LinoState.ERROR -> Rose400
        else -> Navy850.copy(alpha = 0.9f)
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
    ) {
        val barCount = 24
        val spacing = size.width / (barCount * 2f + 1f)
        val baseAmplitude = when (state) {
            LinoState.COMMAND_LISTENING -> maxOf(0.45f, rms)
            LinoState.SPEAKING -> 0.58f
            LinoState.WAKE_LISTENING -> maxOf(0.24f, rms)
            LinoState.PROCESSING -> 0.35f
            else -> 0.10f
        }

        for (i in 0 until barCount) {
            val wave = if (state == LinoState.STANDBY || state == LinoState.PAUSED) {
                0.15f
            } else {
                0.5f + 0.5f * sin(phase + i * 0.45f)
            }
            val barHeight = (size.height * 0.78f * baseAmplitude * (0.4f + 0.6f * wave)).coerceIn(4f, size.height * 0.85f)
            val x = spacing + i * spacing * 2f
            val y = (size.height - barHeight) / 2f
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(x, y),
                size = Size(spacing, barHeight),
                cornerRadius = CornerRadius(spacing / 2f, spacing / 2f)
            )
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
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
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

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    visionEngine.stopCamera()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (cameraEnabled && hasCamPermission) {
                        previewViewRef?.let { visionEngine.startCamera(lifecycleOwner, it, useFrontCamera) }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            visionEngine.stopCamera()
            previewViewRef = null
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
