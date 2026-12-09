package com.example.airlinkx.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.CapabilityLevel
import com.example.airlinkx.core.domain.DeviceCapabilitiesReport
import com.example.airlinkx.core.domain.FeatureHonestyStatus
import com.example.airlinkx.core.domain.FeatureStatusEntry
import com.example.airlinkx.core.domain.PowerMode
import com.example.airlinkx.core.domain.TransferItem
import com.example.airlinkx.core.domain.TransferStatus
import com.example.airlinkx.core.domain.UserPreferencesState
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.data.db.ActionLogEntity
import com.example.airlinkx.data.db.GestureProfileEntity
import com.example.airlinkx.data.db.VoiceCommandEntity
import com.example.airlinkx.ui.components.GlassCard
import com.example.airlinkx.ui.components.SectionHeader
import com.example.airlinkx.ui.components.StatusPill
import com.example.airlinkx.ui.components.formatBytes
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Navy950
import com.example.ui.theme.Rose400
import com.example.ui.theme.Sky400
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HistoryScreen(
    transfers: List<TransferItem>,
    actionLogs: List<ActionLogEntity>,
    voiceCommands: List<VoiceCommandEntity> = emptyList()
) {
    val s = LocalAppStrings.current
    var tab by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }

    val filteredTransfers = remember(transfers, search) {
        if (search.isBlank()) transfers else transfers.filter {
            it.fileName.contains(search, true) || it.peerName.contains(search, true)
        }
    }
    val filteredLogs = remember(actionLogs, search) {
        if (search.isBlank()) actionLogs else actionLogs.filter {
            it.gesture.contains(search, true) || it.action.contains(search, true)
        }
    }
    val filteredVoice = remember(voiceCommands, search) {
        if (search.isBlank()) voiceCommands else voiceCommands.filter {
            it.transcript.contains(search, true) || it.intent.contains(search, true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 940.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.historyTitle, icon = Icons.Default.History)
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Filter history...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Transfers (${transfers.size})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Air Actions (${actionLogs.size})") })
                Tab(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    text = { Text("${s.linoVoiceHistoryTab} (${voiceCommands.size})") },
                    modifier = Modifier.testTag("history_lino_tab")
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (tab) {
                    0 -> {
                        if (filteredTransfers.isEmpty()) {
                            item { GlassCard { Text(s.noItemsYet) } }
                        } else {
                            items(filteredTransfers, key = { it.id }) { t ->
                                GlassCard {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(t.fileName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                        StatusPill(
                                            label = s.transferStatusLabel(t.status),
                                            active = t.status == TransferStatus.COMPLETED,
                                            activeColor = Emerald400
                                        )
                                    }
                                    Text("${t.peerName} • ${formatBytes(t.sizeBytes)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    1 -> {
                        if (filteredLogs.isEmpty()) {
                            item { GlassCard { Text(s.noItemsYet) } }
                        } else {
                            items(filteredLogs, key = { it.id }) { log ->
                                GlassCard {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${log.gesture} → ${log.action}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                        StatusPill(label = if (log.succeeded) "OK" else "Failed", active = log.succeeded)
                                    }
                                    Text("${log.profileName} • ${log.detail}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    else -> {
                        if (filteredVoice.isEmpty()) {
                            item { GlassCard { Text(s.noItemsYet) } }
                        } else {
                            items(filteredVoice, key = { it.id }) { cmd ->
                                GlassCard {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("\"${cmd.transcript}\" → ${cmd.intent}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                        StatusPill(label = if (cmd.succeeded) "OK" else "Info", active = cmd.succeeded)
                                    }
                                    Text(
                                        "${cmd.source} • ${cmd.languageCode.uppercase()} (${(cmd.confidence * 100).toInt()}%) • ${cmd.resultMessage}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProfilesScreen(
    profiles: List<GestureProfileEntity>,
    activeProfileId: Long,
    onSelectProfile: (Long) -> Unit,
    onDuplicateProfile: (Long, String) -> Unit,
    onResetProfile: (Long) -> Unit,
    onExportJson: suspend () -> String?,
    onImportJson: (String) -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportPreview by remember { mutableStateOf("") }

    val createDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = onExportJson() ?: return@launch
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                }
            }
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                }
                if (raw.isNotBlank()) onImportJson(raw)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 940.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.profilesTitle, icon = Icons.Default.Layers)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { createDocLauncher.launch("airlinkx_profile.json") },
                    modifier = Modifier.testTag("export_profile_btn")
                ) {
                    Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.exportJson)
                }
                OutlinedButton(
                    onClick = { openDocLauncher.launch(arrayOf("application/json", "text/plain")) },
                    modifier = Modifier.testTag("import_profile_btn")
                ) {
                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.importJson)
                }
            }

            profiles.forEach { profile ->
                val isActive = profile.id == activeProfileId
                GlassCard(accentBorder = isActive) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleMedium, color = if (isActive) Cyan400 else MaterialTheme.colorScheme.onSurface)
                            Text(profile.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            onClick = { onSelectProfile(profile.id) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isActive) Emerald400 else Cyan400,
                                contentColor = Navy950
                            ),
                            modifier = Modifier.testTag("activate_profile_${profile.id}")
                        ) {
                            Text(if (isActive) "Active" else "Activate", fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onDuplicateProfile(profile.id, "${profile.name} Copy") }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.duplicate)
                        }
                        if (profile.isBuiltIn) {
                            OutlinedButton(onClick = { onResetProfile(profile.id) }) {
                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.resetDefaults)
                            }
                        }
                        OutlinedButton(onClick = {
                            scope.launch {
                                onSelectProfile(profile.id)
                                exportPreview = onExportJson().orEmpty()
                            }
                        }) {
                            Text("Preview JSON")
                        }
                    }
                }
            }

            if (exportPreview.isNotBlank()) {
                GlassCard {
                    Text("Profile JSON Preview", style = MaterialTheme.typography.titleMedium, color = Cyan400)
                    Spacer(Modifier.height(6.dp))
                    Text(exportPreview.take(800), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferencesState,
    accessibilityEnabled: Boolean,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetPowerMode: (PowerMode) -> Unit,
    onSetSensitivity: (Float) -> Unit,
    onSetCooldown: (Long) -> Unit,
    onSetScrollSensitivity: (Float) -> Unit,
    onSetPointerSpeed: (Float) -> Unit,
    onSetDiagnosticOverlay: (Boolean) -> Unit,
    onSetShowAirPointer: (Boolean) -> Unit,
    onSetAutoAcceptTrusted: (Boolean) -> Unit,
    onSetLinoBackgroundEnabled: (Boolean) -> Unit = {},
    onSetLinoWakeWord: (String) -> Unit = {},
    onSetLinoTtsEnabled: (Boolean) -> Unit = {},
    onSetLinoConfirmSensitive: (Boolean) -> Unit = {},
    onSetLinoResumeOnBoot: (Boolean) -> Unit = {},
    onSetLinoConfidenceThreshold: (Float) -> Unit = {}
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var wakeWordDraft by remember(prefs.linoWakeWord) { mutableStateOf(prefs.linoWakeWord) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.settingsTitle, icon = Icons.Default.Settings)

            GlassCard {
                Text(s.languageSetting, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = prefs.language == lang,
                            onClick = { onSetLanguage(lang) },
                            label = { Text(lang.displayName) },
                            modifier = Modifier.testTag("settings_lang_${lang.code}")
                        )
                    }
                }
            }

            GlassCard {
                Text(s.powerModeSetting, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PowerMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.powerMode == mode,
                            onClick = { onSetPowerMode(mode) },
                            label = { Text(mode.name.replace('_', ' ')) },
                            modifier = Modifier.testTag("power_mode_${mode.name}")
                        )
                    }
                }
            }

            GlassCard {
                Text("${s.sensitivitySetting}: ${(prefs.gestureSensitivity * 100).toInt()}%")
                Slider(value = prefs.gestureSensitivity, onValueChange = onSetSensitivity, valueRange = 0.4f..0.95f)

                Text("${s.cooldownSetting}: ${prefs.gestureCooldownMs} ms")
                Slider(value = prefs.gestureCooldownMs.toFloat(), onValueChange = { onSetCooldown(it.toLong()) }, valueRange = 250f..2500f)

                Text("${s.scrollSensitivitySetting}: ${"%.2f".format(prefs.scrollSensitivity)}x")
                Slider(value = prefs.scrollSensitivity, onValueChange = onSetScrollSensitivity, valueRange = 0.4f..2.5f)

                Text("${s.pointerSpeedSetting}: ${"%.2f".format(prefs.pointerSpeed)}x")
                Slider(value = prefs.pointerSpeed, onValueChange = onSetPointerSpeed, valueRange = 0.5f..3.0f)
            }

            GlassCard {
                SettingSwitchRow(s.diagnosticOverlay, prefs.showDiagnosticOverlay, onSetDiagnosticOverlay)
                SettingSwitchRow(s.airPointerActive, prefs.showAirPointer, onSetShowAirPointer)
                SettingSwitchRow("Auto-Accept Trusted Devices", prefs.autoAcceptTrustedDevices, onSetAutoAcceptTrusted)

                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.permAccessTitle, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = if (accessibilityEnabled) "Active for external gesture dispatch" else "Disabled (In-app pointer & scroll remain active)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Sky400
                        )
                    }
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) {
                        Text(s.openSettings)
                    }
                }
            }

            // LINO Voice Assistant Configuration
            GlassCard(accentBorder = true) {
                Text(s.linoTitle, style = MaterialTheme.typography.titleMedium, color = Cyan400)
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = wakeWordDraft,
                        onValueChange = { wakeWordDraft = it },
                        label = { Text("${s.linoWakeWordLabel} (LINO / لينو / Custom)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("settings_wake_word_input")
                    )
                    Button(
                        onClick = { onSetLinoWakeWord(wakeWordDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                        modifier = Modifier.testTag("settings_wake_word_save")
                    ) {
                        Text(s.save, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(10.dp))
                SettingSwitchRow(s.linoBackgroundListening, prefs.linoBackgroundEnabled, onSetLinoBackgroundEnabled)
                SettingSwitchRow(s.linoTtsReplies, prefs.linoTtsEnabled, onSetLinoTtsEnabled)
                SettingSwitchRow(s.linoConfirmSensitive, prefs.linoConfirmSensitive, onSetLinoConfirmSensitive)
                SettingSwitchRow(s.linoResumeOnBoot, prefs.linoResumeOnBoot, onSetLinoResumeOnBoot)

                Spacer(Modifier.height(6.dp))
                Text("${s.linoConfidenceLabel}: ${(prefs.linoConfidenceThreshold * 100).toInt()}%")
                Slider(
                    value = prefs.linoConfidenceThreshold,
                    onValueChange = onSetLinoConfidenceThreshold,
                    valueRange = 0.35f..0.85f
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun DiagnosticsScreen(
    capabilities: DeviceCapabilitiesReport,
    honestyMatrix: List<FeatureStatusEntry>,
    isArabic: Boolean,
    onRefresh: () -> Unit
) {
    val s = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 980.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(
                title = s.diagnosticsTitle,
                icon = Icons.Default.Memory,
                trailing = {
                    OutlinedButton(onClick = onRefresh) { Text("Refresh") }
                }
            )

            GlassCard(accentBorder = true) {
                Text("Device Hardware Inspection", style = MaterialTheme.typography.titleMedium, color = Cyan400)
                Spacer(Modifier.height(6.dp))
                Text("Device: ${capabilities.deviceManufacturer} ${capabilities.deviceModel}")
                Text("OS: Android ${capabilities.androidVersion} (API ${capabilities.apiLevel})")
                Text("HarmonyOS/Magic Prop: ${capabilities.harmonyOsInfo ?: "Not reported / Standard Android"}")
                Text("Front Camera: ${if (capabilities.frontCameraAvailable) "Available" else "Missing"} • Resolutions: ${capabilities.cameraResolutions.joinToString(", ").ifBlank { "N/A" }}")
                Text("FPS Ranges: ${capabilities.cameraFpsRanges.joinToString(", ").ifBlank { "N/A" }}")
                Text("Network Interfaces: ${capabilities.networkInterfaces.joinToString(", ").ifBlank { "None active" }}")
                Text("Wi-Fi Direct: ${capabilities.wifiDirectSupported} • Wi-Fi Aware: ${capabilities.wifiAwareSupported} • BT: ${capabilities.bluetoothSupported} • BLE: ${capabilities.bleSupported}")
                Text("Video Encoders: ${capabilities.videoCodecs.joinToString(", ").ifBlank { "None" }}")
                Text("Storage: ${formatBytes(capabilities.availableStorageBytes)} free / ${formatBytes(capabilities.totalStorageBytes)} total")
                Text("Display: ${capabilities.screenWidthPx}x${capabilities.screenHeightPx} @ ${capabilities.densityDpi}dpi")
            }

            GlassCard {
                Text("Capability Status", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                capabilities.items.forEach { cap ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(if (isArabic) cap.titleAr else cap.titleEn, style = MaterialTheme.typography.bodyLarge)
                            Text(if (isArabic) cap.detailAr else cap.detailEn, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(
                            label = s.capabilityLevelLabel(cap.level),
                            active = cap.level == CapabilityLevel.SUPPORTED,
                            activeColor = Emerald400,
                            inactiveColor = if (cap.level == CapabilityLevel.PARTIALLY_SUPPORTED) Amber400 else Rose400
                        )
                    }
                }
            }

            GlassCard {
                Text("Feature Honesty & Platform Limitations Matrix", style = MaterialTheme.typography.titleMedium, color = Sky400)
                Spacer(Modifier.height(8.dp))
                honestyMatrix.forEach { entry ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (isArabic) entry.featureNameAr else entry.featureNameEn, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            StatusPill(
                                label = s.honestyStatusLabel(entry.status),
                                active = entry.status == FeatureHonestyStatus.IMPLEMENTED_AND_TESTED,
                                activeColor = Emerald400,
                                inactiveColor = if (entry.status == FeatureHonestyStatus.NOT_SUPPORTED_BY_AVAILABLE_PLATFORM) Rose400 else Amber400
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(if (isArabic) entry.summaryAr else entry.summaryEn, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun AboutScreen() {
    val s = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 860.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.aboutTitle, icon = Icons.Default.Info)
            GlassCard(accentBorder = true) {
                Text("AIRLINK X • Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge, color = Cyan400)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Production-oriented Android Air Gesture & Universal Encrypted Transfer Platform built with Kotlin, Jetpack Compose, CameraX, MediaPipe Hand Landmarker, Room, DataStore, Android Keystore, NSD, Wi-Fi Direct, ZXing QR, and an embedded Browser Receiver.",
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            GlassCard {
                Text("Huawei Compatibility & Security Boundaries", style = MaterialTheme.typography.titleMedium, color = Sky400)
                Spacer(Modifier.height(6.dp))
                Text(
                    "• Huawei's proprietary OS-level Air Transfer protocol is closed and inaccessible to third-party apps. AirLink X uses an independent AES-256-GCM + SHA-256 verified transfer protocol between AirLink X devices or any modern web browser.\n" +
                        "• Camera access is strictly user-initiated and never runs hidden in the background.\n" +
                        "• Screen capture and recording always use explicit Android MediaProjection authorization with a visible foreground notification.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
