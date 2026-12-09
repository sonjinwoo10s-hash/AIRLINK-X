package com.example.airlinkx.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.airlinkx.core.domain.ActionCategory
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.AppThemeMode
import com.example.airlinkx.core.domain.CapabilityLevel
import com.example.airlinkx.core.domain.DeviceCapabilitiesReport
import com.example.airlinkx.core.domain.FeatureHonestyStatus
import com.example.airlinkx.core.domain.FeatureStatusEntry
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.LinoUiState
import com.example.airlinkx.core.domain.LinoVoiceStyle
import com.example.airlinkx.core.domain.PowerMode
import com.example.airlinkx.core.domain.SelfTestCheckItem
import com.example.airlinkx.core.domain.SelfTestCheckStatus
import com.example.airlinkx.core.domain.SmartRoutineConditionType
import com.example.airlinkx.core.domain.SmartRoutineConfig
import com.example.airlinkx.core.domain.SmartRoutineTriggerType
import com.example.airlinkx.core.domain.TransferItem
import com.example.airlinkx.core.domain.TransferStatus
import com.example.airlinkx.core.domain.UserPreferencesState
import com.example.airlinkx.core.domain.VisionDiagnostics
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.data.db.ActionLogEntity
import com.example.airlinkx.data.db.GestureProfileEntity
import com.example.airlinkx.data.db.VoiceCommandEntity
import com.example.airlinkx.ui.components.GlassCard
import com.example.airlinkx.ui.components.SectionHeader
import com.example.airlinkx.ui.components.StatusPill
import com.example.airlinkx.ui.components.formatBytes
import com.example.airlinkx.vision.HandLandmarkerModelManager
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
    onSetLinoConfidenceThreshold: (Float) -> Unit = {},
    onSetThemeMode: (AppThemeMode) -> Unit = {},
    linoUiState: LinoUiState = LinoUiState(),
    onSetLinoVoiceStyle: (LinoVoiceStyle) -> Unit = {},
    onSetLinoTtsVoiceName: (String) -> Unit = {},
    onSetLinoTtsSpeechRate: (Float) -> Unit = {},
    onSetLinoTtsPitch: (Float) -> Unit = {},
    onPreviewLinoVoice: () -> Unit = {},
    onOpenPrivacyCenter: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {}
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var wakeWordDraft by remember(prefs.linoWakeWord) { mutableStateOf(prefs.linoWakeWord) }
    var voiceMenuExpanded by remember { mutableStateOf(false) }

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
                Spacer(Modifier.height(12.dp))
                Text(s.themeModeSetting, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(s.themeModeLabel(mode)) },
                            modifier = Modifier.testTag("theme_mode_${mode.name}")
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

                Spacer(Modifier.height(8.dp))
                Text(s.linoVoiceStyleSetting, style = MaterialTheme.typography.titleSmall, color = Cyan400)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinoVoiceStyle.entries.forEach { style ->
                        FilterChip(
                            selected = prefs.linoVoiceStyle == style,
                            onClick = { onSetLinoVoiceStyle(style) },
                            label = { Text(s.voiceStyleLabel(style)) },
                            modifier = Modifier.testTag("voice_style_${style.name}")
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("${s.linoTtsRateLabel}: ${"%.2f".format(prefs.linoTtsSpeechRate)}x")
                Slider(
                    value = prefs.linoTtsSpeechRate,
                    onValueChange = onSetLinoTtsSpeechRate,
                    valueRange = 0.6f..1.6f
                )

                Text("${s.linoTtsPitchLabel}: ${"%.2f".format(prefs.linoTtsPitch)}x")
                Slider(
                    value = prefs.linoTtsPitch,
                    onValueChange = onSetLinoTtsPitch,
                    valueRange = 0.7f..1.4f
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (linoUiState.availableVoices.isNotEmpty()) {
                        Box(Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { voiceMenuExpanded = true },
                                modifier = Modifier.fillMaxWidth().testTag("settings_tts_voice_picker")
                            ) {
                                Text(
                                    text = prefs.linoTtsVoiceName.ifBlank { "System Voice (${linoUiState.availableVoices.size})" },
                                    maxLines = 1
                                )
                            }
                            DropdownMenu(expanded = voiceMenuExpanded, onDismissRequest = { voiceMenuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("System Default") },
                                    onClick = {
                                        onSetLinoTtsVoiceName("")
                                        voiceMenuExpanded = false
                                    }
                                )
                                linoUiState.availableVoices.take(15).forEach { voice ->
                                    DropdownMenuItem(
                                        text = { Text("${voice.displayName} (${voice.localeTag})") },
                                        onClick = {
                                            onSetLinoTtsVoiceName(voice.name)
                                            voiceMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = onPreviewLinoVoice, modifier = Modifier.testTag("settings_preview_voice_btn")) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.previewVoice)
                    }
                }
            }

            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Privacy & Developer Diagnostics", style = MaterialTheme.typography.titleMedium, color = Cyan400)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(s.privacyCenterTitle, style = MaterialTheme.typography.bodyLarge)
                            Text("Inspect permissions & wipe local voice/action/transfer logs", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(onClick = onOpenPrivacyCenter, modifier = Modifier.testTag("settings_open_privacy_btn")) {
                            Text(s.privacyCenterTitle)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(s.diagnosticsTitle, style = MaterialTheme.typography.bodyLarge)
                            Text("Hardware inspection, feature honesty & live self-tests", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(onClick = onOpenDiagnostics, modifier = Modifier.testTag("settings_open_diagnostics_btn")) {
                            Text(s.runSelfTests)
                        }
                    }
                }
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
    onRefresh: () -> Unit,
    modelState: HandLandmarkerModelManager.ModelState = HandLandmarkerModelManager.ModelState.Checking,
    visionDiagnostics: VisionDiagnostics = VisionDiagnostics(),
    selfTestResults: List<SelfTestCheckItem> = emptyList(),
    isRunningSelfTests: Boolean = false,
    onRunSelfTests: () -> Unit = {}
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

            // Interactive System Self-Test Runner
            GlassCard(accentBorder = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.runSelfTests, style = MaterialTheme.typography.titleMedium, color = Cyan400)
                        Text(
                            text = "Verifies AES-256-GCM/SHA-256, MediaPipe .task archive, Camera/Mic/NLU/TTS, and network readiness.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = onRunSelfTests,
                        enabled = !isRunningSelfTests,
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                        modifier = Modifier.testTag("diagnostics_run_selftest_btn")
                    ) {
                        Text(if (isRunningSelfTests) "Running..." else s.runSelfTests, fontWeight = FontWeight.Bold)
                    }
                }
                if (isRunningSelfTests) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (selfTestResults.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    selfTestResults.forEach { item ->
                        val (pillLabel, active, pillColor) = when (item.status) {
                            SelfTestCheckStatus.PASSED -> Triple("PASSED", true, Emerald400)
                            SelfTestCheckStatus.WARNING -> Triple("WARN", false, Amber400)
                            SelfTestCheckStatus.FAILED -> Triple("FAILED", false, Rose400)
                            SelfTestCheckStatus.SKIPPED_HARDWARE_REQUIRED -> Triple("HW REQ", false, Sky400)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${item.detail}${if (item.durationMs > 0) " (${item.durationMs}ms)" else ""}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                label = pillLabel,
                                active = active,
                                activeColor = pillColor,
                                inactiveColor = pillColor
                            )
                        }
                    }
                }
            }

            GlassCard(accentBorder = true) {
                Text("Device Hardware Inspection", style = MaterialTheme.typography.titleMedium, color = Cyan400)
                Spacer(Modifier.height(6.dp))
                Text("Device: ${capabilities.deviceManufacturer} ${capabilities.deviceModel}")
                Text("OS: Android ${capabilities.androidVersion} (API ${capabilities.apiLevel})")
                Text("HarmonyOS/Magic Prop: ${capabilities.harmonyOsInfo ?: "Not reported / Standard Android"}")
                Text("Hand Model State: ${modelState.status.name} • Runtime Error: ${visionDiagnostics.modelError ?: "None"}")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartRoutinesScreen(
    routines: List<SmartRoutineConfig>,
    pendingConfirmation: SmartRoutineConfig?,
    onSaveRoutine: (
        name: String,
        triggerType: SmartRoutineTriggerType,
        triggerValue: String,
        conditionType: SmartRoutineConditionType,
        actionSequence: List<AirActionType>,
        actionParameter: String,
        requiresConfirmation: Boolean
    ) -> Unit,
    onToggleRoutine: (Long, Boolean) -> Unit,
    onDeleteRoutine: (Long) -> Unit,
    onRunNow: (SmartRoutineConfig) -> Unit,
    onResolveConfirmation: (Boolean) -> Unit,
    onUpdateRoutine: (SmartRoutineConfig) -> Unit = {}
) {
    val s = LocalAppStrings.current
    var editingRoutineId by remember { mutableStateOf<Long?>(null) }
    var nameDraft by remember { mutableStateOf("") }
    var triggerType by remember { mutableStateOf(SmartRoutineTriggerType.GESTURE) }
    var triggerValue by remember { mutableStateOf(GestureType.OPEN_PALM.name) }
    var conditionType by remember { mutableStateOf(SmartRoutineConditionType.NONE) }
    var primaryAction by remember { mutableStateOf(AirActionType.SCREEN_START_CAPTURE) }
    var secondaryAction by remember { mutableStateOf(AirActionType.NONE) }
    var actionParameterDraft by remember { mutableStateOf("") }
    var requiresConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 940.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.routinesTitle, icon = Icons.Default.AutoAwesome)

            pendingConfirmation?.let { pending ->
                GlassCard(accentBorder = true) {
                    Text("Confirm Routine: ${pending.name}", style = MaterialTheme.typography.titleMedium, color = Amber400)
                    Spacer(Modifier.height(6.dp))
                    Text(pending.actionSequence.joinToString(" → ") { s.actionLabel(it) }, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onResolveConfirmation(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald400, contentColor = Navy950),
                            modifier = Modifier.testTag("routine_confirm_yes")
                        ) { Text(s.approve, fontWeight = FontWeight.Bold) }
                        OutlinedButton(onClick = { onResolveConfirmation(false) }) { Text(s.cancel) }
                    }
                }
            }

            // Starter Quick Templates
            GlassCard {
                Text("1-Tap Starter Templates", style = MaterialTheme.typography.titleMedium, color = Cyan400)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onSaveRoutine(
                                "Quiet Study Pause",
                                SmartRoutineTriggerType.GESTURE,
                                GestureType.CLOSED_FIST.name,
                                SmartRoutineConditionType.NONE,
                                listOf(AirActionType.MEDIA_PAUSE, AirActionType.MEDIA_VOLUME_DOWN),
                                "",
                                false
                            )
                        },
                        modifier = Modifier.testTag("routine_preset_quiet")
                    ) { Text("Fist → Pause & Vol Down") }
                    OutlinedButton(
                        onClick = {
                            onSaveRoutine(
                                "Voice Grabshot & Preview",
                                SmartRoutineTriggerType.VOICE_PHRASE,
                                "capture studio",
                                SmartRoutineConditionType.NONE,
                                listOf(AirActionType.SCREEN_START_CAPTURE),
                                "",
                                false
                            )
                        },
                        modifier = Modifier.testTag("routine_preset_capture")
                    ) { Text("\"capture studio\" → Screenshot") }
                    OutlinedButton(
                        onClick = {
                            onSaveRoutine(
                                "Auto Transfer on Peer",
                                SmartRoutineTriggerType.DEVICE_CONNECTED,
                                "",
                                SmartRoutineConditionType.WIFI_CONNECTED,
                                listOf(AirActionType.TRANSFER_START),
                                "",
                                true
                            )
                        },
                        modifier = Modifier.testTag("routine_preset_peer")
                    ) { Text("Peer Connected → Transfer") }
                }
            }

            // Active Routines List
            GlassCard {
                Text("Configured Routines (${routines.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (routines.isEmpty()) {
                    Text(s.noItemsYet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    routines.forEach { routine ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(routine.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${routine.triggerType.name} (${routine.triggerValue.ifBlank { "Any" }}) • ${routine.actionSequence.joinToString(" + ") { s.actionLabel(it) }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Sky400
                                )
                            }
                            OutlinedButton(onClick = { onRunNow(routine) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = s.runNow, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.runNow)
                            }
                            IconButton(
                                onClick = {
                                    editingRoutineId = routine.id
                                    nameDraft = routine.name
                                    triggerType = routine.triggerType
                                    triggerValue = routine.triggerValue
                                    conditionType = routine.conditionType
                                    primaryAction = routine.actionSequence.firstOrNull() ?: AirActionType.SCREEN_START_CAPTURE
                                    secondaryAction = routine.actionSequence.getOrNull(1) ?: AirActionType.NONE
                                    actionParameterDraft = routine.actionParameter
                                    requiresConfirm = routine.requiresConfirmation
                                },
                                modifier = Modifier.testTag("routine_edit_${routine.id}")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Routine", tint = Cyan400)
                            }
                            Switch(checked = routine.enabled, onCheckedChange = { onToggleRoutine(routine.id, it) })
                            IconButton(onClick = { onDeleteRoutine(routine.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = s.delete, tint = Rose400)
                            }
                        }
                    }
                }
            }

            // Custom Routine Builder & Editor
            GlassCard(accentBorder = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (editingRoutineId != null) "Edit Routine #$editingRoutineId" else "Build Custom Routine",
                        style = MaterialTheme.typography.titleMedium,
                        color = Cyan400
                    )
                    if (editingRoutineId != null) {
                        OutlinedButton(onClick = {
                            editingRoutineId = null
                            nameDraft = ""
                            actionParameterDraft = ""
                        }) { Text(s.cancel) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Routine Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("routine_name_input")
                )
                Spacer(Modifier.height(8.dp))
                Text("Trigger Type", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        SmartRoutineTriggerType.GESTURE,
                        SmartRoutineTriggerType.VOICE_PHRASE,
                        SmartRoutineTriggerType.DEVICE_CONNECTED,
                        SmartRoutineTriggerType.MANUAL
                    ).forEach { tt ->
                        FilterChip(
                            selected = triggerType == tt,
                            onClick = {
                                triggerType = tt
                                if (tt == SmartRoutineTriggerType.GESTURE && triggerValue.isBlank()) {
                                    triggerValue = GestureType.OPEN_PALM.name
                                }
                            },
                            label = { Text(tt.name.replace('_', ' ')) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (triggerType == SmartRoutineTriggerType.GESTURE) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            GestureType.OPEN_PALM,
                            GestureType.CLOSED_FIST,
                            GestureType.PINCH,
                            GestureType.TWO_FINGER,
                            GestureType.SWIPE_UP,
                            GestureType.SWIPE_DOWN,
                            GestureType.GRABSHOT_SEQUENCE
                        ).forEach { g ->
                            FilterChip(
                                selected = triggerValue == g.name,
                                onClick = { triggerValue = g.name },
                                label = { Text(s.gestureLabel(g), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                } else if (triggerType != SmartRoutineTriggerType.MANUAL) {
                    OutlinedTextField(
                        value = triggerValue,
                        onValueChange = { triggerValue = it },
                        label = {
                            Text(if (triggerType == SmartRoutineTriggerType.VOICE_PHRASE) "Trigger Voice Phrase" else "Peer Keyword (blank = any)")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("routine_trigger_value_input")
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text("Condition", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmartRoutineConditionType.entries.forEach { cond ->
                        FilterChip(
                            selected = conditionType == cond,
                            onClick = { conditionType = cond },
                            label = { Text(cond.name.replace('_', ' '), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                RoutineActionDropdown(
                    label = "Primary Action",
                    selected = primaryAction,
                    tag = "routine_primary_action_btn",
                    onSelected = { primaryAction = it }
                )
                Spacer(Modifier.height(8.dp))
                RoutineActionDropdown(
                    label = "Secondary Action (Optional)",
                    selected = secondaryAction,
                    tag = "routine_secondary_action_btn",
                    onSelected = { secondaryAction = it }
                )

                if (primaryAction == AirActionType.CUSTOM_LAUNCH_APP ||
                    primaryAction == AirActionType.CUSTOM_INTERNAL_COMMAND ||
                    secondaryAction == AirActionType.CUSTOM_LAUNCH_APP ||
                    secondaryAction == AirActionType.CUSTOM_INTERNAL_COMMAND ||
                    actionParameterDraft.isNotBlank()
                ) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = actionParameterDraft,
                        onValueChange = { actionParameterDraft = it },
                        label = { Text("Action Parameter (Package Name or Internal Command)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("routine_param_input")
                    )
                }

                Spacer(Modifier.height(8.dp))
                SettingSwitchRow("Require Confirmation Before Run", requiresConfirm) { requiresConfirm = it }

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val seq = listOfNotNull(
                            primaryAction.takeIf { it != AirActionType.NONE },
                            secondaryAction.takeIf { it != AirActionType.NONE }
                        )
                        val existingId = editingRoutineId
                        if (existingId != null) {
                            onUpdateRoutine(
                                SmartRoutineConfig(
                                    id = existingId,
                                    name = nameDraft,
                                    triggerType = triggerType,
                                    triggerValue = triggerValue,
                                    conditionType = conditionType,
                                    actionSequence = seq,
                                    actionParameter = actionParameterDraft,
                                    requiresConfirmation = requiresConfirm,
                                    enabled = true
                                )
                            )
                            editingRoutineId = null
                        } else {
                            onSaveRoutine(nameDraft, triggerType, triggerValue, conditionType, seq, actionParameterDraft, requiresConfirm)
                        }
                        nameDraft = ""
                        actionParameterDraft = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("routine_save_btn")
                ) {
                    Text(if (editingRoutineId != null) s.save else s.createRoutine, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun RoutineActionDropdown(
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
            DropdownMenuItem(
                text = { Text(s.actionLabel(AirActionType.NONE)) },
                onClick = {
                    onSelected(AirActionType.NONE)
                    expanded = false
                }
            )
            ActionCategory.entries.forEach { cat ->
                AirActionType.entries.filter { it.category == cat && it != AirActionType.NONE }.forEach { action ->
                    DropdownMenuItem(
                        text = { Text("[${s.categoryLabel(cat)}] ${s.actionLabel(action)}") },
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

@Composable
fun PrivacySecurityScreen(
    accessibilityEnabled: Boolean,
    voiceCount: Int,
    actionCount: Int,
    transferCount: Int,
    screenshotCount: Int,
    modelReady: Boolean,
    onClearVoice: () -> Unit,
    onClearActions: () -> Unit,
    onClearTransfers: () -> Unit,
    onClearAll: () -> Unit,
    onDeleteHandModel: () -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val camGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.privacyCenterTitle, icon = Icons.Default.PrivacyTip)

            GlassCard(accentBorder = true) {
                Text("Sensor & Encryption Safeguards", style = MaterialTheme.typography.titleMedium, color = Cyan400)
                Spacer(Modifier.height(8.dp))
                PrivacyStatusRow("Camera Access (User-Initiated Only)", camGranted)
                PrivacyStatusRow("Microphone Access (No Audio Stored)", micGranted)
                PrivacyStatusRow("Optional Accessibility Dispatch", accessibilityEnabled)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "• Voice transcripts are normalized locally; raw microphone audio is never saved or uploaded.\n" +
                        "• File transfers enforce per-session EC/AES-256-GCM framing & SHA-256 integrity verification.\n" +
                        "• Media selection uses the zero-permission Android Photo Picker / SAF.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            GlassCard {
                Text("Stored Local Database Records", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                PrivacyCountRow("LINO Voice Command Logs", voiceCount, "Clear", onClearVoice, "clear_voice_btn")
                PrivacyCountRow("Air Gesture Action Logs", actionCount, "Clear", onClearActions, "clear_actions_btn")
                PrivacyCountRow("Transfer History Entries", transferCount, "Clear", onClearTransfers, "clear_transfers_btn")
                PrivacyCountRow("Screenshot Records ($screenshotCount)", screenshotCount, null, {}, "")

                if (modelReady) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onDeleteHandModel, modifier = Modifier.testTag("delete_model_btn")) {
                        Text("Remove Downloaded MediaPipe Hand Model (~7.5 MB)")
                    }
                }

                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onClearAll,
                    colors = ButtonDefaults.buttonColors(containerColor = Rose400, contentColor = Navy950),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("wipe_all_data_btn")
                ) {
                    Text(s.wipeAllLocalData, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PrivacyStatusRow(label: String, granted: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        StatusPill(label = if (granted) "Active" else "Standby", active = granted, activeColor = Emerald400)
    }
}

@Composable
private fun PrivacyCountRow(
    label: String,
    count: Int,
    buttonLabel: String?,
    onAction: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("$label: $count", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (buttonLabel != null) {
            OutlinedButton(onClick = onAction, modifier = Modifier.testTag(tag)) {
                Text(buttonLabel)
            }
        }
    }
}
