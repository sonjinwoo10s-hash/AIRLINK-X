package com.example.airlinkx.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.airlinkx.AirLinkApplication
import com.example.airlinkx.action.ResolvedActionInvocation
import com.example.airlinkx.action.WorkspaceCommand
import com.example.airlinkx.connect.BrowserServerState
import com.example.airlinkx.connect.CompanionRelayState
import com.example.airlinkx.connect.IncomingTransferConsentRequest
import com.example.airlinkx.connect.QrCodeEngine
import com.example.airlinkx.connect.WifiDirectManager
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.AppThemeMode
import com.example.airlinkx.core.domain.DeviceCapabilitiesReport
import com.example.airlinkx.core.domain.DiscoveredPeer
import com.example.airlinkx.core.domain.FeatureStatusEntry
import com.example.airlinkx.core.domain.GestureRuleConfig
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.HandTrackingFrame
import com.example.airlinkx.core.domain.LinoActionOutcome
import com.example.airlinkx.core.domain.LinoUiState
import com.example.airlinkx.core.domain.LinoVoiceStyle
import com.example.airlinkx.core.domain.PairingSession
import com.example.airlinkx.core.domain.PowerMode
import com.example.airlinkx.core.domain.SelfTestCheckItem
import com.example.airlinkx.core.domain.SelfTestCheckStatus
import com.example.airlinkx.core.domain.SmartRoutineConditionType
import com.example.airlinkx.core.domain.SmartRoutineConfig
import com.example.airlinkx.core.domain.SmartRoutineTriggerType
import com.example.airlinkx.core.domain.TransferItem
import com.example.airlinkx.core.domain.TransferStatus
import com.example.airlinkx.core.domain.TransportChannel
import com.example.airlinkx.core.domain.UserPreferencesState
import com.example.airlinkx.core.domain.VisionDiagnostics
import com.example.airlinkx.core.security.SecurityManager
import com.example.airlinkx.data.db.ActionLogEntity
import com.example.airlinkx.data.db.GestureProfileEntity
import com.example.airlinkx.data.db.ScreenshotRecordEntity
import com.example.airlinkx.data.db.VoiceCommandEntity
import com.example.airlinkx.pointer.AirPointerState
import com.example.airlinkx.screen.AirScreenCaptureService
import com.example.airlinkx.screen.AnnotationStroke
import com.example.airlinkx.screen.ScreenshotEditor
import com.example.airlinkx.transfer.AirTransferForegroundService
import com.example.airlinkx.transfer.ChunkedFileProtocol
import com.example.airlinkx.transfer.StagedLocalFile
import com.example.airlinkx.vision.HandLandmarkerModelManager
import com.example.airlinkx.voice.LinoAssistantController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed class ScreenCaptureIntentRequest {
    data object ForScreenshot : ScreenCaptureIntentRequest()
    data object ForRecording : ScreenCaptureIntentRequest()
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as AirLinkApplication).container
    private val prefsRepo = container.preferencesRepository
    private val profileRepo = container.profileRepository
    private val transferRepo = container.transferRepository
    private val pairedRepo = container.pairedDeviceRepository
    private val visionEngine = container.visionEngine
    private val dispatcher = container.actionDispatcher
    private val conflictResolver = container.conflictResolver

    val preferences: StateFlow<UserPreferencesState> = prefsRepo.preferencesFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        UserPreferencesState()
    )

    val profiles: StateFlow<List<GestureProfileEntity>> = profileRepo.profilesFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val activeRules: StateFlow<List<GestureRuleConfig>> = preferences
        .flatMapLatest { pref -> profileRepo.observeRules(pref.activeProfileId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transfers: StateFlow<List<TransferItem>> = transferRepo.transfersFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val pairedDevices: StateFlow<List<DiscoveredPeer>> = pairedRepo.devicesFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val actionLogs: StateFlow<List<ActionLogEntity>> = container.actionLogDao.observeLogs().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val screenshots: StateFlow<List<ScreenshotRecordEntity>> = container.screenshotDao.observeScreenshots().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val voiceCommands: StateFlow<List<VoiceCommandEntity>> = container.voiceCommandDao.observeVoiceCommands().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val smartRoutines: StateFlow<List<SmartRoutineConfig>> = container.smartRoutineRepository.routinesFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )
    val pendingRoutineConfirmation: StateFlow<SmartRoutineConfig?> = container.smartRoutineEngine.pendingConfirmation

    val linoState: StateFlow<LinoUiState> = container.linoAssistantController.uiState

    private val _linoNavigationRequests = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val linoNavigationRequests: SharedFlow<String> = _linoNavigationRequests.asSharedFlow()

    private val _shareScreenshotRequests = MutableSharedFlow<File>(extraBufferCapacity = 4)
    val shareScreenshotRequests: SharedFlow<File> = _shareScreenshotRequests.asSharedFlow()

    val visionDiagnostics: StateFlow<VisionDiagnostics> = visionEngine.diagnostics
    val latestHandFrame: StateFlow<HandTrackingFrame?> = visionEngine.latestFrame
    val modelState: StateFlow<HandLandmarkerModelManager.ModelState> = visionEngine.modelManager.state
    val pointerState: StateFlow<AirPointerState> = container.pointerController.state

    val discoveredLanPeers: StateFlow<List<DiscoveredPeer>> = container.lanTransport.discoveredPeers
    val wifiDirectPeers: StateFlow<List<DiscoveredPeer>> = container.wifiDirectManager.peers
    val wifiDirectStatus: StateFlow<String> = container.wifiDirectManager.status
    val bluetoothDevices: StateFlow<List<DiscoveredPeer>> = container.bluetoothManager.devices
    val bluetoothStatus: StateFlow<String> = container.bluetoothManager.status
    val activePairingSession: StateFlow<PairingSession?> = container.lanTransport.activeSession
    val pendingIncomingConsent: StateFlow<IncomingTransferConsentRequest?> = combine(
        container.lanTransport.pendingConsent,
        container.bluetoothManager.pendingConsent
    ) { lanReq, btReq -> lanReq ?: btReq }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val browserServerState: StateFlow<BrowserServerState> = container.browserReceiverServer.state
    val companionRelayState: StateFlow<CompanionRelayState> = container.companionRelayClient.state
    val isScreenRecording: StateFlow<Boolean> = AirScreenCaptureService.isRecording

    val workspaceCommands: SharedFlow<WorkspaceCommand> = dispatcher.commands

    // Lightweight initial shell; full hardware inspection runs off the Main thread in init{}
    private val _capabilities = MutableStateFlow(
        DeviceCapabilitiesReport(
            deviceManufacturer = Build.MANUFACTURER,
            deviceModel = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT.toString(),
            apiLevel = Build.VERSION.SDK_INT,
            harmonyOsInfo = null,
            frontCameraAvailable = false,
            cameraResolutions = emptyList(),
            cameraFpsRanges = emptyList(),
            networkInterfaces = emptyList(),
            wifiDirectSupported = false,
            wifiAwareSupported = false,
            bluetoothSupported = false,
            bleSupported = false,
            videoCodecs = emptyList(),
            availableStorageBytes = 0L,
            totalStorageBytes = 0L,
            screenWidthPx = 0,
            screenHeightPx = 0,
            densityDpi = 0,
            items = emptyList()
        )
    )
    val capabilities: StateFlow<DeviceCapabilitiesReport> = _capabilities.asStateFlow()

    val honestyMatrix: List<FeatureStatusEntry> = container.capabilityInspector.buildHonestyMatrix()

    private val _stagedFiles = MutableStateFlow<List<StagedLocalFile>>(emptyList())
    val stagedFiles: StateFlow<List<StagedLocalFile>> = _stagedFiles.asStateFlow()

    private val _selectedPeer = MutableStateFlow<DiscoveredPeer?>(null)
    val selectedPeer: StateFlow<DiscoveredPeer?> = _selectedPeer.asStateFlow()

    private val _screenCaptureRequest = MutableSharedFlow<ScreenCaptureIntentRequest>(extraBufferCapacity = 4)
    val screenCaptureRequest: SharedFlow<ScreenCaptureIntentRequest> = _screenCaptureRequest.asSharedFlow()

    private val _toastBanner = MutableStateFlow<String?>(null)
    val toastBanner: StateFlow<String?> = _toastBanner.asStateFlow()

    private val _mediaDeckStatus = MutableStateFlow("Idle — Ready for Air Press / Swipe")
    val mediaDeckStatus: StateFlow<String> = _mediaDeckStatus.asStateFlow()

    private val _accessibilityEnabled = MutableStateFlow(false)
    val accessibilityEnabled: StateFlow<Boolean> = _accessibilityEnabled.asStateFlow()

    private val _selfTestResults = MutableStateFlow<List<SelfTestCheckItem>>(emptyList())
    val selfTestResults: StateFlow<List<SelfTestCheckItem>> = _selfTestResults.asStateFlow()

    private val _isRunningSelfTests = MutableStateFlow(false)
    val isRunningSelfTests: StateFlow<Boolean> = _isRunningSelfTests.asStateFlow()

    private val stagedLookup = ConcurrentHashMap<String, StagedLocalFile>()

    init {
        container.linoAssistantController.workspaceBridge = object : LinoAssistantController.AppWorkspaceBridge {
            override fun onSendLatestToDeviceTarget(targetKeyword: String): LinoActionOutcome {
                val matchedPeer = if (targetKeyword.isNotBlank()) {
                    pairedDevices.value.firstOrNull {
                        it.displayName.contains(targetKeyword, ignoreCase = true) ||
                            it.devicePlatform.contains(targetKeyword, ignoreCase = true)
                    } ?: discoveredLanPeers.value.firstOrNull {
                        it.displayName.contains(targetKeyword, ignoreCase = true) ||
                            it.devicePlatform.contains(targetKeyword, ignoreCase = true)
                    }
                } else null

                if (matchedPeer != null) {
                    _selectedPeer.value = matchedPeer
                }

                // If no staged file yet, auto-stage latest screenshot if available
                if (_stagedFiles.value.isEmpty()) {
                    screenshots.value.firstOrNull { !it.isVideoRecording }?.let { shot ->
                        val f = File(shot.filePath)
                        if (f.exists()) {
                            stageLocalFile(f, "image/png")
                        }
                    }
                }

                val peer = _selectedPeer.value
                val files = _stagedFiles.value
                if (files.isEmpty()) {
                    return LinoActionOutcome(
                        succeeded = false,
                        osConfirmed = false,
                        userMessageEn = "No image or file is staged yet. Take a screenshot or pick a file in File Manager first.",
                        userMessageAr = "لا توجد صورة أو ملف جاهز بعد. التقط شاشة أو اختر ملفاً أولاً."
                    )
                }
                if (peer == null) {
                    if (container.browserReceiverServer.state.value.isRunning) {
                        return LinoActionOutcome(
                            succeeded = true,
                            osConfirmed = true,
                            userMessageEn = "Published ${files.size} file(s) to Browser Receiver for your ${targetKeyword.ifBlank { "device" }}.",
                            userMessageAr = "تم نشر ${files.size} ملف عبر مستقبل المتصفح لجهازك."
                        )
                    }
                    return LinoActionOutcome(
                        succeeded = false,
                        osConfirmed = false,
                        userMessageEn = "No paired ${targetKeyword.ifBlank { "target" }} device found. Open Air Connect to pair via QR.",
                        userMessageAr = "لم يتم العور على جهاز مقترن. افتح الاتصال لإقران الجهاز أولاً."
                    )
                }
                sendAllStagedFiles()
                return LinoActionOutcome(
                    succeeded = true,
                    osConfirmed = true,
                    userMessageEn = "Started encrypted transfer of ${files.size} file(s) to ${peer.displayName}.",
                    userMessageAr = "بدأ النقل المشفر لـ ${files.size} ملف إلى ${peer.displayName}."
                )
            }

            override fun onStartTransferWorkflow(): LinoActionOutcome {
                val files = _stagedFiles.value
                val peer = _selectedPeer.value
                if (files.isEmpty() || peer == null) {
                    _linoNavigationRequests.tryEmit("transfer")
                    return LinoActionOutcome(
                        succeeded = false,
                        osConfirmed = false,
                        userMessageEn = "Opened Transfer Center. Stage files and select a paired receiver to start.",
                        userMessageAr = "تم فتح مركز النقل. جهّز الملفات واختر جهاز المستلم للبدء."
                    )
                }
                sendAllStagedFiles()
                return LinoActionOutcome(
                    succeeded = true,
                    osConfirmed = true,
                    userMessageEn = "Transfer started to ${peer.displayName}.",
                    userMessageAr = "بدأ نقل الملفات إلى ${peer.displayName}."
                )
            }

            override fun onOpenInternalRoute(routeKey: String): Boolean {
                return _linoNavigationRequests.tryEmit(routeKey)
            }

            override fun onVoicePhraseTriggered(rawTranscript: String, normalizedCommand: String) {
                viewModelScope.launch(Dispatchers.IO) {
                    val results = container.smartRoutineEngine.onVoicePhraseTriggered(normalizedCommand.ifBlank { rawTranscript })
                    results.firstOrNull { it.requiresConfirmation || it.executed }?.let { res ->
                        showBanner(res.message)
                    }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            profileRepo.ensureSeeded()
            _capabilities.value = container.capabilityInspector.inspect()
            _accessibilityEnabled.value = container.capabilityInspector.isAccessibilityServiceEnabled()
            visionEngine.modelManager.refreshStatus()
            container.lanTransport.startServerAndAdvertise()
            container.bluetoothManager.startIncomingServer { container.lanTransport.activeSession.value }
        }
        viewModelScope.launch {
            preferences.collect { pref ->
                visionEngine.updateSettings(pref.gestureSensitivity, pref.gestureCooldownMs, pref.powerMode)
                container.pointerController.setSpeed(pref.pointerSpeed)
                container.pointerController.setVisible(pref.showAirPointer)
            }
        }
        viewModelScope.launch {
            visionEngine.latestFrame.collect { frame ->
                if (frame != null && preferences.value.showAirPointer) {
                    container.pointerController.updateFromHand(
                        frame.pointerX,
                        frame.pointerY,
                        frame.isPinching,
                        frame.timestampMs
                    )
                }
            }
        }
        viewModelScope.launch {
            visionEngine.confirmedEvents.collect { event ->
                val rules = activeRules.value
                val pref = preferences.value
                val activeProfileName = profiles.value.firstOrNull { it.id == pref.activeProfileId }?.name ?: "Active"
                val invocations = withContext(Dispatchers.Default) {
                    conflictResolver.resolve(event, rules)
                }
                for (inv in invocations) {
                    withContext(Dispatchers.IO) {
                        dispatcher.dispatch(
                            invocation = inv,
                            profileName = activeProfileName,
                            pointerX = event.pointerX,
                            pointerY = event.pointerY,
                            scrollMultiplier = pref.scrollSensitivity
                        )
                    }
                }
                withContext(Dispatchers.IO) {
                    val routineResults = container.smartRoutineEngine.onGestureTriggered(
                        event.gesture,
                        event.pointerX,
                        event.pointerY
                    )
                    routineResults.firstOrNull { it.executed || it.requiresConfirmation }?.let { res ->
                        showBanner(res.message)
                    }
                }
            }
        }
        viewModelScope.launch {
            dispatcher.commands.collect { cmd ->
                when (cmd) {
                    is WorkspaceCommand.RequestScreenshot -> _screenCaptureRequest.emit(ScreenCaptureIntentRequest.ForScreenshot)
                    is WorkspaceCommand.PreviewLatestScreenshot -> {
                        val latest = screenshots.value.firstOrNull { !it.isVideoRecording }
                        if (latest != null) {
                            _linoNavigationRequests.tryEmit("screen")
                            showBanner("Previewing ${latest.fileName}")
                        } else {
                            showBanner("No captured screenshot available to preview")
                        }
                    }
                    is WorkspaceCommand.SaveLatestScreenshot -> {
                        val latest = screenshots.value.firstOrNull { !it.isVideoRecording }
                        if (latest != null) {
                            saveScreenshotToGallery(latest)
                        } else {
                            showBanner("No screenshot captured yet")
                        }
                    }
                    is WorkspaceCommand.ShareLatestScreenshot -> {
                        val latest = screenshots.value.firstOrNull { !it.isVideoRecording }
                        val file = latest?.let { File(it.filePath) }?.takeIf { it.exists() }
                        if (file != null) {
                            _shareScreenshotRequests.emit(file)
                        } else {
                            showBanner("Capture a screenshot before sharing")
                        }
                    }
                    is WorkspaceCommand.CancelScreenshot -> {
                        if (isScreenRecording.value) {
                            triggerRecordingRequest()
                        } else {
                            showBanner("Screenshot action canceled")
                        }
                    }
                    is WorkspaceCommand.MediaStateChanged -> _mediaDeckStatus.value = cmd.statusText
                    is WorkspaceCommand.GrabTransferContent -> {
                        if (_stagedFiles.value.isNotEmpty()) {
                            showBanner("Staged ${_stagedFiles.value.size} file(s) for Air Transfer")
                        } else {
                            showBanner("Select a file in File Manager first to stage for Air Transfer")
                        }
                    }
                    is WorkspaceCommand.SelectTransferReceiver -> {
                        _linoNavigationRequests.tryEmit("discovery")
                        showBanner("Select a receiver device for Air Transfer")
                    }
                    is WorkspaceCommand.StartTransfer -> sendAllStagedFiles()
                    is WorkspaceCommand.PauseTransfer -> transfers.value.firstOrNull { it.status == TransferStatus.TRANSFERRING }?.let {
                        pauseTransfer(it.id)
                    }
                    is WorkspaceCommand.ResumeTransfer -> transfers.value.firstOrNull {
                        it.status == TransferStatus.PAUSED || it.status == TransferStatus.FAILED
                    }?.let {
                        retryOrResumeTransfer(it)
                    }
                    is WorkspaceCommand.CancelTransfer -> transfers.value.firstOrNull { it.status == TransferStatus.TRANSFERRING || it.status == TransferStatus.PAUSED }?.let {
                        cancelTransfer(it.id)
                    }
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            AirScreenCaptureService.lastCaptureEvent.collect { evt ->
                when (evt) {
                    is AirScreenCaptureService.CaptureEvent.ScreenshotCaptured -> {
                        withContext(Dispatchers.IO) {
                            container.screenshotDao.insert(
                                ScreenshotRecordEntity(
                                    fileName = evt.file.name,
                                    filePath = evt.file.absolutePath,
                                    widthPx = evt.width,
                                    heightPx = evt.height,
                                    isVideoRecording = false
                                )
                            )
                        }
                        showBanner("Screenshot captured: ${evt.file.name}")
                        AirScreenCaptureService.clearEvent()
                    }
                    is AirScreenCaptureService.CaptureEvent.RecordingSaved -> {
                        withContext(Dispatchers.IO) {
                            container.screenshotDao.insert(
                                ScreenshotRecordEntity(
                                    fileName = evt.file.name,
                                    filePath = evt.file.absolutePath,
                                    widthPx = 0,
                                    heightPx = 0,
                                    isVideoRecording = true
                                )
                            )
                        }
                        showBanner("Screen recording saved: ${evt.file.name}")
                        AirScreenCaptureService.clearEvent()
                    }
                    is AirScreenCaptureService.CaptureEvent.Error -> {
                        showBanner(evt.message)
                        AirScreenCaptureService.clearEvent()
                    }
                    null -> Unit
                }
            }
        }
    }

    fun getVisionEngine() = visionEngine

    fun refreshCapabilities() {
        viewModelScope.launch(Dispatchers.IO) {
            _capabilities.value = container.capabilityInspector.inspect()
            _accessibilityEnabled.value = container.capabilityInspector.isAccessibilityServiceEnabled()
            container.linoAssistantController.refreshEnvironmentFlags()
            visionEngine.modelManager.refreshStatus()
            container.bluetoothManager.startIncomingServer { container.lanTransport.activeSession.value }
        }
    }

    fun runSystemSelfTests() {
        if (_isRunningSelfTests.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isRunningSelfTests.value = true
            try {
                val results = mutableListOf<SelfTestCheckItem>()
                val caps = container.capabilityInspector.inspect()
                _capabilities.value = caps

                // 1. Cryptographic Engine & Integrity Self-Test
                val cryptoStart = System.currentTimeMillis()
                val cryptoItem = runCatching {
                    val sample = "AIRLINKX_CRYPTO_SELF_TEST_PAYLOAD".toByteArray()
                    val key = SecurityManager.deriveSessionAesKey("self_test_session_secret")
                    val enc = SecurityManager.encryptAesGcm(sample, key)
                    val dec = SecurityManager.decryptAesGcm(enc, key)
                    val shaOk = SecurityManager.sha256(sample) == SecurityManager.sha256(dec)
                    if (dec.contentEquals(sample) && shaOk) {
                        SelfTestCheckItem(
                            id = "crypto",
                            title = "AES-256-GCM & SHA-256 Engine",
                            status = SelfTestCheckStatus.PASSED,
                            detail = "Authenticated encryption roundtrip and SHA-256 digest matched.",
                            durationMs = System.currentTimeMillis() - cryptoStart
                        )
                    } else {
                        SelfTestCheckItem(
                            id = "crypto",
                            title = "AES-256-GCM & SHA-256 Engine",
                            status = SelfTestCheckStatus.FAILED,
                            detail = "Decrypted payload mismatch.",
                            durationMs = System.currentTimeMillis() - cryptoStart
                        )
                    }
                }.getOrElse { err ->
                    SelfTestCheckItem(
                        id = "crypto",
                        title = "AES-256-GCM & SHA-256 Engine",
                        status = SelfTestCheckStatus.FAILED,
                        detail = err.message ?: "Crypto self-test failed",
                        durationMs = System.currentTimeMillis() - cryptoStart
                    )
                }
                results += cryptoItem

                // 2. MediaPipe .task Model Availability & Archive Validation
                val modelStart = System.currentTimeMillis()
                val mState = visionEngine.modelManager.refreshStatus()
                val modelCheck = when (mState) {
                    is HandLandmarkerModelManager.ModelState.Ready -> SelfTestCheckItem(
                        id = "model_archive",
                        title = "Hand Landmarker (.task) Bundle",
                        status = SelfTestCheckStatus.PASSED,
                        detail = "Verified (${mState.sizeBytes / 1024} KB • SHA ${mState.sha256.take(12)}).",
                        durationMs = System.currentTimeMillis() - modelStart
                    )
                    is HandLandmarkerModelManager.ModelState.Error -> SelfTestCheckItem(
                        id = "model_archive",
                        title = "Hand Landmarker (.task) Bundle",
                        status = SelfTestCheckStatus.FAILED,
                        detail = "${mState.reason.name}: ${mState.message}",
                        durationMs = System.currentTimeMillis() - modelStart
                    )
                    else -> SelfTestCheckItem(
                        id = "model_archive",
                        title = "Hand Landmarker (.task) Bundle",
                        status = SelfTestCheckStatus.WARNING,
                        detail = "Model not downloaded yet. Tap Download in Studio or Model section.",
                        durationMs = System.currentTimeMillis() - modelStart
                    )
                }
                results += modelCheck

                // 3. MediaPipe HandLandmarker Runtime Initialization
                val initStart = System.currentTimeMillis()
                val initOk = if (mState is HandLandmarkerModelManager.ModelState.Ready) {
                    visionEngine.initializeLandmarkerIfReady()
                } else false
                val diag = visionEngine.diagnostics.value
                results += SelfTestCheckItem(
                    id = "mediapipe_init",
                    title = "MediaPipe HandLandmarker Runtime",
                    status = when {
                        initOk -> SelfTestCheckStatus.PASSED
                        mState !is HandLandmarkerModelManager.ModelState.Ready -> SelfTestCheckStatus.SKIPPED_HARDWARE_REQUIRED
                        else -> SelfTestCheckStatus.FAILED
                    },
                    detail = when {
                        initOk -> "HandLandmarker initialized and ready for VIDEO frames."
                        mState !is HandLandmarkerModelManager.ModelState.Ready -> "Requires verified hand_landmarker.task model first."
                        else -> diag.modelError ?: "HandLandmarker failed to initialize."
                    },
                    durationMs = System.currentTimeMillis() - initStart
                )

                // 4. CameraX Front Camera Availability
                val camGranted = container.capabilityInspector.hasPermission(android.Manifest.permission.CAMERA)
                results += SelfTestCheckItem(
                    id = "camera",
                    title = "Front Camera (Air Vision)",
                    status = when {
                        !caps.frontCameraAvailable -> SelfTestCheckStatus.SKIPPED_HARDWARE_REQUIRED
                        camGranted -> SelfTestCheckStatus.PASSED
                        else -> SelfTestCheckStatus.WARNING
                    },
                    detail = when {
                        !caps.frontCameraAvailable -> "No front camera exposed by CameraManager in this environment."
                        camGranted -> "Front camera detected & CAMERA permission granted (${caps.cameraResolutions.firstOrNull() ?: "auto"})."
                        else -> "Front camera detected; awaiting CAMERA runtime permission."
                    }
                )

                // 5. LINO Bilingual NLU, Mic & TTS Check
                val nluStart = System.currentTimeMillis()
                val nluEngine = com.example.airlinkx.voice.LinoNluEngine(
                    installedAppResolver = container.linoAssistantController.appResolver
                )
                val enParse = nluEngine.interpret("Turn Wi-Fi on", customWakeWord = preferences.value.linoWakeWord)
                val arParse = nluEngine.interpret("افتح الكاميرا", customWakeWord = preferences.value.linoWakeWord)
                val linoUi = linoState.value
                val nluOk = enParse.intent == com.example.airlinkx.core.domain.LinoIntentType.WIFI_ON &&
                    arParse.intent == com.example.airlinkx.core.domain.LinoIntentType.OPEN_CAMERA
                results += SelfTestCheckItem(
                    id = "lino_nlu_tts",
                    title = "LINO NLU, Mic & TTS",
                    status = when {
                        !nluOk -> SelfTestCheckStatus.FAILED
                        linoUi.micPermissionGranted && linoUi.recognizerAvailable -> SelfTestCheckStatus.PASSED
                        else -> SelfTestCheckStatus.WARNING
                    },
                    detail = buildString {
                        append(if (nluOk) "Bilingual NLU OK" else "NLU parse failure")
                        append(" • Mic: ${if (linoUi.micPermissionGranted) "Granted" else "Not granted"}")
                        append(" • SpeechRecognizer: ${if (linoUi.recognizerAvailable) "Ready" else "Unavailable"}")
                        append(" • TTS voices: ${linoUi.availableVoices.size}")
                    },
                    durationMs = System.currentTimeMillis() - nluStart
                )

                // 6. Accessibility & System Control
                val accEnabled = container.capabilityInspector.isAccessibilityServiceEnabled()
                results += SelfTestCheckItem(
                    id = "accessibility",
                    title = "Cross-App Accessibility Control",
                    status = if (accEnabled) SelfTestCheckStatus.PASSED else SelfTestCheckStatus.WARNING,
                    detail = if (accEnabled) {
                        "AirLinkAccessibilityService connected for external scroll/back/tap dispatch."
                    } else {
                        "Not enabled (optional). In-app Air Pointer & Air Scroll remain functional."
                    }
                )

                // 7. Air Transfer, Browser Receiver & Companion Relay
                val relay = companionRelayState.value
                val lanIp = container.lanTransport.getLocalLanIp()
                results += SelfTestCheckItem(
                    id = "transfer_network",
                    title = "Air Transfer, Browser Receiver & Relay",
                    status = if (caps.networkInterfaces.isNotEmpty() || lanIp != "127.0.0.1") {
                        SelfTestCheckStatus.PASSED
                    } else {
                        SelfTestCheckStatus.WARNING
                    },
                    detail = "LAN IP: $lanIp • Wi-Fi Direct: ${caps.wifiDirectSupported} • BT: ${caps.bluetoothSupported} • Companion Relay: ${relay.status.name}"
                )

                // 8. Storage & Huawei MatePad / HarmonyOS Compatibility
                val freeMb = caps.availableStorageBytes / (1024L * 1024L)
                results += SelfTestCheckItem(
                    id = "storage_huawei",
                    title = "Storage & HarmonyOS/MatePad Environment",
                    status = if (freeMb > 50) SelfTestCheckStatus.PASSED else SelfTestCheckStatus.WARNING,
                    detail = "${freeMb} MB free • ${caps.harmonyOsInfo ?: "Standard Android ${caps.androidVersion}"} • Unrestrict battery: ${linoUi.batteryOptimizationIgnored}"
                )

                _selfTestResults.value = results
                showBanner("Completed ${results.size} system diagnostic checks")
            } finally {
                _isRunningSelfTests.value = false
            }
        }
    }

    fun showBanner(msg: String) {
        _toastBanner.value = msg
    }

    fun clearBanner() {
        _toastBanner.value = null
    }

    fun setLanguage(lang: AppLanguage) = viewModelScope.launch { prefsRepo.setLanguage(lang) }
    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun completeOnboarding() = viewModelScope.launch { prefsRepo.setOnboardingCompleted(true) }
    fun setActiveProfile(id: Long) = viewModelScope.launch {
        conflictResolver.reset()
        prefsRepo.setActiveProfileId(id)
    }
    fun setPowerMode(mode: PowerMode) = viewModelScope.launch { prefsRepo.setPowerMode(mode) }
    fun setGestureSensitivity(v: Float) = viewModelScope.launch { prefsRepo.setGestureSensitivity(v) }
    fun setGestureCooldown(ms: Long) = viewModelScope.launch { prefsRepo.setGestureCooldownMs(ms) }
    fun setScrollSensitivity(v: Float) = viewModelScope.launch { prefsRepo.setScrollSensitivity(v) }
    fun setPointerSpeed(v: Float) = viewModelScope.launch { prefsRepo.setPointerSpeed(v) }
    fun setDiagnosticOverlay(b: Boolean) = viewModelScope.launch { prefsRepo.setDiagnosticOverlay(b) }
    fun setShowAirPointer(b: Boolean) = viewModelScope.launch { prefsRepo.setShowAirPointer(b) }
    fun setAutoAcceptTrusted(b: Boolean) = viewModelScope.launch { prefsRepo.setAutoAcceptTrusted(b) }

    // LINO Voice Assistant Actions & Preferences
    fun setLinoWakeWord(word: String) = viewModelScope.launch { prefsRepo.setLinoWakeWord(word) }
    fun setLinoTtsEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setLinoTtsEnabled(enabled) }
    fun setLinoVoiceStyle(style: LinoVoiceStyle, preview: Boolean = false) {
        container.linoAssistantController.setVoiceStyle(style, preview)
    }
    fun setLinoTtsVoiceName(voiceName: String) = viewModelScope.launch { prefsRepo.setLinoTtsVoiceName(voiceName) }
    fun setLinoTtsSpeechRate(rate: Float) = viewModelScope.launch { prefsRepo.setLinoTtsSpeechRate(rate) }
    fun setLinoTtsPitch(pitch: Float) = viewModelScope.launch { prefsRepo.setLinoTtsPitch(pitch) }
    fun previewLinoVoice(voiceName: String? = null) {
        container.linoAssistantController.previewTtsVoice(voiceName)
    }
    fun setLinoConfirmSensitive(enabled: Boolean) = viewModelScope.launch { prefsRepo.setLinoConfirmSensitive(enabled) }
    fun setLinoResumeOnBoot(enabled: Boolean) = viewModelScope.launch { prefsRepo.setLinoResumeOnBoot(enabled) }
    fun setLinoConfidenceThreshold(value: Float) = viewModelScope.launch { prefsRepo.setLinoConfidenceThreshold(value) }
    fun setLinoBackgroundEnabled(enabled: Boolean) {
        if (enabled) container.linoAssistantController.enableBackgroundListening()
        else container.linoAssistantController.disableListening()
    }
    fun talkToLino() = container.linoAssistantController.requestSingleCommandListen()
    fun pauseLino() = container.linoAssistantController.pauseListening()
    fun resumeLino() = container.linoAssistantController.resumeListening()
    fun disableLino() = container.linoAssistantController.disableListening()
    fun submitLinoTextCommand(text: String) = container.linoAssistantController.processUtterance(text, source = "TEXT")
    fun resolveLinoConfirmation(approved: Boolean) = container.linoAssistantController.resolvePendingConfirmation(approved)
    fun openBatteryOptimizationSettings() {
        container.linoAssistantController.systemController.openBatteryOptimizationSettings()
    }
    fun runQuickDeviceVolume(up: Boolean) = container.linoAssistantController.processUtterance(
        if (up) "Increase volume" else "Decrease volume",
        source = "QUICK_CONTROL"
    )
    fun runQuickMediaToggle() = container.linoAssistantController.processUtterance("Pause the video", source = "QUICK_CONTROL")
    fun runQuickWifiPanel() = container.linoAssistantController.processUtterance("Turn Wi-Fi on", source = "QUICK_CONTROL")
    fun runQuickCamera() = container.linoAssistantController.processUtterance("Open camera", source = "QUICK_CONTROL")
    fun runQuickLockDevice() = container.linoAssistantController.processUtterance("Lock screen", source = "QUICK_CONTROL")

    fun triggerAirAction(action: AirActionType, detailLabel: String = action.name) {
        viewModelScope.launch(Dispatchers.IO) {
            val activeProfileName = profiles.value.firstOrNull { it.id == preferences.value.activeProfileId }?.name ?: "Manual"
            val rule = GestureRuleConfig(
                gesture = GestureType.AIR_PRESS,
                primaryAction = action,
                customCommand = detailLabel
            )
            dispatcher.dispatch(
                invocation = ResolvedActionInvocation(
                    rule = rule,
                    action = action,
                    gesture = GestureType.AIR_PRESS,
                    requiresConfirmation = false
                ),
                profileName = activeProfileName,
                pointerX = pointerState.value.x,
                pointerY = pointerState.value.y,
                scrollMultiplier = preferences.value.scrollSensitivity
            )
        }
    }

    // Smart Routines Management
    fun saveSmartRoutine(
        name: String,
        triggerType: SmartRoutineTriggerType,
        triggerValue: String,
        conditionType: SmartRoutineConditionType,
        actionSequence: List<AirActionType>,
        actionParameter: String = "",
        requiresConfirmation: Boolean = false
    ) = viewModelScope.launch(Dispatchers.IO) {
        val cleanName = name.trim().ifBlank { "Routine ${System.currentTimeMillis() % 1000}" }
        container.smartRoutineRepository.saveRoutine(
            SmartRoutineConfig(
                name = cleanName,
                triggerType = triggerType,
                triggerValue = triggerValue.trim(),
                conditionType = conditionType,
                actionSequence = actionSequence,
                actionParameter = actionParameter.trim(),
                requiresConfirmation = requiresConfirmation,
                enabled = true
            )
        )
        showBanner("Saved routine: $cleanName")
    }

    fun updateSmartRoutine(routine: SmartRoutineConfig) = viewModelScope.launch(Dispatchers.IO) {
        val cleanName = routine.name.trim().ifBlank { "Routine ${routine.id}" }
        container.smartRoutineRepository.saveRoutine(
            routine.copy(
                name = cleanName,
                triggerValue = routine.triggerValue.trim(),
                actionParameter = routine.actionParameter.trim()
            )
        )
        showBanner("Updated routine: $cleanName")
    }

    fun toggleSmartRoutine(id: Long, enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        container.smartRoutineRepository.setEnabled(id, enabled)
    }

    fun deleteSmartRoutine(id: Long) = viewModelScope.launch(Dispatchers.IO) {
        container.smartRoutineRepository.deleteRoutine(id)
    }

    fun runSmartRoutineNow(routine: SmartRoutineConfig) = viewModelScope.launch(Dispatchers.IO) {
        val result = container.smartRoutineEngine.executeRoutineNow(routine)
        showBanner(result.message)
    }

    fun resolveRoutineConfirmation(approved: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        container.smartRoutineEngine.resolvePendingConfirmation(approved)?.let { res ->
            showBanner(res.message)
        }
    }

    // Privacy & Local Data Management
    fun clearVoiceHistory() = viewModelScope.launch(Dispatchers.IO) {
        container.voiceCommandDao.clearAll()
        showBanner("Voice command history cleared")
    }

    fun clearActionLogs() = viewModelScope.launch(Dispatchers.IO) {
        container.actionLogDao.clearAll()
        showBanner("Action logs cleared")
    }

    fun clearTransferHistory() = viewModelScope.launch(Dispatchers.IO) {
        transferRepo.clearAll()
        showBanner("Transfer history cleared")
    }

    fun clearAllLocalData() = viewModelScope.launch(Dispatchers.IO) {
        container.voiceCommandDao.clearAll()
        container.actionLogDao.clearAll()
        transferRepo.clearAll()
        container.screenshotDao.clearAll()
        val app = getApplication<Application>()
        runCatching { File(app.filesDir, "screenshots").deleteRecursively() }
        runCatching { File(app.filesDir, "transfer_staging").deleteRecursively() }
        runCatching { File(app.filesDir, "AirLinkX_Received").deleteRecursively() }
        ScreenshotEditor.invalidatePreviewCache()
        _stagedFiles.value = emptyList()
        stagedLookup.clear()
        showBanner("All local logs, screenshots & staged cache wiped")
    }

    fun deleteHandModel() = viewModelScope.launch(Dispatchers.IO) {
        visionEngine.stopCamera()
        visionEngine.resetLandmarker()
        visionEngine.modelManager.deleteLocalModel()
        showBanner("Cached hand model deleted")
    }

    fun downloadHandModel(forceRedownload: Boolean = false) = viewModelScope.launch(Dispatchers.IO) {
        val result = visionEngine.modelManager.downloadOfficialModel(forceRedownload = forceRedownload)
        if (result.isSuccess) {
            val initOk = visionEngine.initializeLandmarkerIfReady()
            if (initOk) {
                showBanner("Hand Landmarker model verified & ready.")
            } else {
                showBanner(visionDiagnostics.value.modelError ?: "Model downloaded; initialization requires device MediaPipe runtime.")
            }
        } else {
            showBanner(result.exceptionOrNull()?.message ?: "Model download failed")
        }
    }

    fun saveRule(rule: GestureRuleConfig) = viewModelScope.launch(Dispatchers.IO) {
        profileRepo.saveRule(rule)
        showBanner("Saved rule for ${rule.gesture.name}")
    }

    fun duplicateProfile(id: Long, name: String) = viewModelScope.launch(Dispatchers.IO) {
        val newId = profileRepo.duplicateProfile(id, name)
        if (newId > 0) {
            prefsRepo.setActiveProfileId(newId)
            showBanner("Created profile: $name")
        }
    }

    fun resetProfile(id: Long) = viewModelScope.launch(Dispatchers.IO) {
        profileRepo.resetBuiltInProfile(id)
        showBanner("Profile reset to defaults")
    }

    fun deleteProfile(id: Long) = viewModelScope.launch(Dispatchers.IO) {
        profileRepo.deleteCustomProfile(id)
    }

    suspend fun exportActiveProfileJson(): String? = withContext(Dispatchers.IO) {
        profileRepo.exportProfileJson(preferences.value.activeProfileId)
    }

    fun importProfileJson(raw: String) = viewModelScope.launch(Dispatchers.IO) {
        profileRepo.importProfileJson(raw)
            .onSuccess { newId ->
                prefsRepo.setActiveProfileId(newId)
                showBanner("Profile imported successfully")
            }
            .onFailure { err -> showBanner("Import failed: ${err.message}") }
    }

    fun triggerScreenshotRequest() {
        viewModelScope.launch { _screenCaptureRequest.emit(ScreenCaptureIntentRequest.ForScreenshot) }
    }

    fun triggerRecordingRequest() {
        if (isScreenRecording.value) {
            val ctx = getApplication<Application>()
            ctx.startService(Intent(ctx, AirScreenCaptureService::class.java).apply {
                action = AirScreenCaptureService.ACTION_STOP_CAPTURE
            })
        } else {
            viewModelScope.launch { _screenCaptureRequest.emit(ScreenCaptureIntentRequest.ForRecording) }
        }
    }

    fun onMediaProjectionResult(forRecording: Boolean, resultCode: Int, data: Intent?) {
        val ctx = getApplication<Application>()
        val serviceIntent = Intent(ctx, AirScreenCaptureService::class.java).apply {
            action = if (forRecording) AirScreenCaptureService.ACTION_START_RECORDING else AirScreenCaptureService.ACTION_CAPTURE_SCREENSHOT
            putExtra(AirScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(AirScreenCaptureService.EXTRA_DATA, data)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(serviceIntent)
        } else {
            ctx.startService(serviceIntent)
        }
    }

    fun rotateScreenshot(record: ScreenshotRecordEntity) = viewModelScope.launch(Dispatchers.IO) {
        ScreenshotEditor.rotate90(File(record.filePath))
            .onSuccess { showBanner("Rotated 90°") }
            .onFailure { showBanner(it.message ?: "Rotate failed") }
    }

    fun cropScreenshotCenter(record: ScreenshotRecordEntity) = viewModelScope.launch(Dispatchers.IO) {
        ScreenshotEditor.cropCenterFraction(File(record.filePath), 0.1f, 0.1f, 0.9f, 0.9f)
            .onSuccess { showBanner("Cropped screenshot") }
            .onFailure { showBanner(it.message ?: "Crop failed") }
    }

    fun annotateScreenshot(record: ScreenshotRecordEntity, strokes: List<AnnotationStroke>) = viewModelScope.launch(Dispatchers.IO) {
        ScreenshotEditor.applyAnnotations(File(record.filePath), strokes)
            .onSuccess { showBanner("Saved annotations") }
            .onFailure { showBanner(it.message ?: "Annotate failed") }
    }

    fun saveScreenshotToGallery(record: ScreenshotRecordEntity) = viewModelScope.launch(Dispatchers.IO) {
        ScreenshotEditor.saveToGallery(getApplication(), File(record.filePath))
            .onSuccess { showBanner("Saved to Pictures/AirLinkX") }
            .onFailure { showBanner(it.message ?: "Save failed") }
    }

    fun deleteScreenshot(record: ScreenshotRecordEntity) = viewModelScope.launch(Dispatchers.IO) {
        runCatching { File(record.filePath).delete() }
        ScreenshotEditor.invalidatePreviewCache()
        container.screenshotDao.deleteById(record.id)
    }

    private fun trimStagedLookupIfNeeded() {
        if (stagedLookup.size > 100) {
            val activeIds = _stagedFiles.value.map { it.id }.toSet()
            stagedLookup.keys.filter { it !in activeIds }.take(stagedLookup.size - 64).forEach {
                stagedLookup.remove(it)
            }
        }
    }

    fun addPickedUris(uris: List<Uri>) = viewModelScope.launch(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        val added = uris.map { ChunkedFileProtocol.inspectUri(ctx, it) }
        added.forEach { stagedLookup[it.id] = it }
        trimStagedLookupIfNeeded()
        _stagedFiles.value = (_stagedFiles.value + added).distinctBy { it.uri?.toString() ?: it.file?.absolutePath }
        if (container.browserReceiverServer.state.value.isRunning) {
            added.forEach { container.browserReceiverServer.publishStagedFile(it) }
            val url = container.browserReceiverServer.state.value.url
            if (url.isNotBlank()) {
                container.companionRelayClient.announceBrowserOffer(url, _stagedFiles.value.size)
            }
        }
        showBanner("Staged ${added.size} file(s)")
    }

    fun stageLocalFile(file: File, mimeType: String = "application/octet-stream") {
        viewModelScope.launch(Dispatchers.IO) {
            val staged = StagedLocalFile(
                id = "file_${file.name}_${System.currentTimeMillis()}",
                uri = null,
                file = file,
                fileName = file.name,
                mimeType = mimeType,
                sizeBytes = file.length()
            )
            stagedLookup[staged.id] = staged
            trimStagedLookupIfNeeded()
            _stagedFiles.value = (_stagedFiles.value + staged).distinctBy { it.uri?.toString() ?: it.file?.absolutePath }
            if (container.browserReceiverServer.state.value.isRunning) {
                container.browserReceiverServer.publishStagedFile(staged)
                val url = container.browserReceiverServer.state.value.url
                if (url.isNotBlank()) {
                    container.companionRelayClient.announceBrowserOffer(url, _stagedFiles.value.size)
                }
            }
        }
    }

    fun removeStagedFile(id: String) {
        _stagedFiles.value = _stagedFiles.value.filterNot { it.id == id }
        stagedLookup.remove(id)
        container.browserReceiverServer.unpublishStagedFile(id)
    }

    fun selectPeer(peer: DiscoveredPeer) {
        _selectedPeer.value = peer
        viewModelScope.launch(Dispatchers.IO) {
            pairedRepo.saveDevice(peer)
            val results = container.smartRoutineEngine.onDeviceConnected(peer.displayName)
            results.firstOrNull { it.executed || it.requiresConfirmation }?.let { showBanner(it.message) }
        }
    }

    fun connectWifiDirectPeer(peer: DiscoveredPeer) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = container.wifiDirectManager.connectToPeer(peer.hostAddress)
            res.onSuccess { connState ->
                val targetIp = if (!connState.isGroupOwner && !connState.groupOwnerAddress.isNullOrBlank()) {
                    connState.groupOwnerAddress
                } else peer.hostAddress
                val updatedPeer = peer.copy(
                    hostAddress = targetIp,
                    port = WifiDirectManager.P2P_TRANSFER_PORT,
                    isConnected = true
                )
                selectPeer(updatedPeer)
                showBanner("Wi-Fi Direct connected (${connState.groupOwnerAddress ?: peer.displayName})")
            }.onFailure { err ->
                showBanner(err.message ?: "Wi-Fi Direct connection failed")
            }
        }
    }

    fun disconnectWifiDirect() {
        container.wifiDirectManager.disconnectGroup()
        showBanner("Wi-Fi Direct disconnected")
    }

    fun connectManualPeer(hostIp: String, port: Int, pinOrToken: String, name: String = "LAN Device") {
        val peer = DiscoveredPeer(
            id = "${hostIp.trim()}:$port",
            displayName = name.ifBlank { hostIp.trim() },
            hostAddress = hostIp.trim(),
            port = port,
            channel = TransportChannel.LAN_TCP,
            isConnected = true
        )
        selectPeer(peer)
        viewModelScope.launch(Dispatchers.IO) {
            showBanner("Paired target: ${peer.displayName} (${peer.hostAddress}:$port)")
        }
        manualTokenOverride = pinOrToken.trim()
    }

    private var manualTokenOverride: String? = null

    fun applyQrScan(rawText: String) {
        QrCodeEngine.decodePayload(rawText)
            .onSuccess { payload ->
                if (System.currentTimeMillis() > payload.expiresAtMs) {
                    showBanner("QR pairing session expired. Ask receiver to refresh QR.")
                    return@onSuccess
                }
                val peer = DiscoveredPeer(
                    id = "${payload.hostIp}:${payload.port}",
                    displayName = payload.deviceName,
                    hostAddress = payload.hostIp,
                    port = payload.port,
                    channel = TransportChannel.LAN_TCP,
                    isConnected = true
                )
                manualTokenOverride = payload.token
                selectPeer(peer)
                showBanner("Paired via QR: ${payload.deviceName}")
            }
            .onFailure {
                showBanner("Invalid AirLink X QR code")
            }
    }

    fun refreshPairingQr(): PairingSession = container.lanTransport.refreshPairingSession()

    fun scanLanPeers() {
        container.lanTransport.startDiscovery()
        showBanner("Scanning LAN via NSD (_airlinkx._tcp)...")
    }

    fun scanWifiDirectPeers() = container.wifiDirectManager.startPeerScan()
    fun scanBluetoothDevices() {
        container.bluetoothManager.refreshBondedDevices(startDiscoveryScan = true)
        container.bluetoothManager.startIncomingServer { container.lanTransport.activeSession.value }
    }

    fun startBrowserReceiver() {
        viewModelScope.launch(Dispatchers.IO) {
            val ip = container.lanTransport.getLocalLanIp()
            container.browserReceiverServer.start(ip)
            _stagedFiles.value.forEach { container.browserReceiverServer.publishStagedFile(it) }
            val url = container.browserReceiverServer.state.value.url
            if (url.isNotBlank()) {
                container.companionRelayClient.announceBrowserOffer(url, _stagedFiles.value.size)
            }
            showBanner("Browser Receiver live on http://$ip")
        }
    }

    fun stopBrowserReceiver() {
        container.browserReceiverServer.stop()
    }

    fun connectCompanionRelay(serverUrl: String, roomId: String, sharedSecret: String) {
        container.companionRelayClient.connect(serverUrl, roomId, sharedSecret)
        showBanner("Connecting to Companion Relay...")
    }

    fun disconnectCompanionRelay() {
        container.companionRelayClient.disconnect()
        showBanner("Companion Relay disconnected")
    }

    fun sendCompanionRelayNote(content: String) {
        if (!container.companionRelayClient.sendRelayNote(content)) {
            showBanner("Join a Companion Relay room first")
        }
    }

    private suspend fun dispatchSingleFileOverChannel(
        transferId: String,
        staged: StagedLocalFile,
        peer: DiscoveredPeer,
        token: String,
        resumeOffset: Long = 0L
    ) {
        when (peer.channel) {
            TransportChannel.BLUETOOTH -> {
                container.bluetoothManager.sendFileOverRfcomm(transferId, staged, peer, token, resumeOffset)
                    .onFailure { err -> showBanner(err.message ?: "Bluetooth transfer failed") }
            }
            TransportChannel.WIFI_DIRECT -> {
                val p2pConn = container.wifiDirectManager.connectToPeer(peer.hostAddress)
                p2pConn.onSuccess { conn ->
                    val goIp = conn.groupOwnerAddress
                    val targetHost = if (!conn.isGroupOwner && !goIp.isNullOrBlank()) {
                        goIp
                    } else if (peer.hostAddress.contains('.')) {
                        peer.hostAddress
                    } else ""
                    if (targetHost.isBlank()) {
                        showBanner("Wi-Fi Direct Group Owner active (${goIp ?: "192.168.49.1"}). Select peer IP from LAN scan or pair via QR on the receiver.")
                    } else {
                        val routedPeer = peer.copy(
                            hostAddress = targetHost,
                            port = if (peer.port > 0) peer.port else WifiDirectManager.P2P_TRANSFER_PORT
                        )
                        container.lanTransport.sendFile(transferId, staged, routedPeer, token, resumeOffset)
                    }
                }.onFailure { err ->
                    showBanner(err.message ?: "Wi-Fi Direct peer unreachable")
                }
            }
            else -> {
                container.lanTransport.sendFile(transferId, staged, peer, token, resumeOffset)
            }
        }
    }

    fun sendAllStagedFiles() {
        val peer = _selectedPeer.value
        val files = _stagedFiles.value
        if (files.isEmpty()) {
            showBanner("No files selected in File Manager")
            return
        }
        if (peer == null) {
            showBanner("Select a receiver device in Air Connect first")
            return
        }
        val token = manualTokenOverride ?: container.lanTransport.activeSession.value?.token.orEmpty()
        if (token.isBlank()) {
            showBanner("Pair with receiver via QR or manual PIN first")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            AirTransferForegroundService.startOrUpdate(getApplication(), "Sending ${files.size} file(s) to ${peer.displayName}")
            try {
                files.forEach { staged ->
                    val transferId = UUID.randomUUID().toString()
                    stagedLookup[transferId] = staged
                    trimStagedLookupIfNeeded()
                    dispatchSingleFileOverChannel(transferId, staged, peer, token)
                }
            } finally {
                AirTransferForegroundService.stop(getApplication())
            }
        }
    }

    fun pauseTransfer(id: String) {
        container.lanTransport.pauseTransfer(id)
        container.bluetoothManager.pauseTransfer(id)
    }

    fun cancelTransfer(id: String) {
        container.lanTransport.cancelTransfer(id)
        container.bluetoothManager.cancelTransfer(id)
    }

    fun retryOrResumeTransfer(item: TransferItem) {
        val staged = stagedLookup[item.id] ?: run {
            showBanner("Original source reference unavailable; re-pick file to retry.")
            return
        }
        val peer = _selectedPeer.value ?: DiscoveredPeer(
            id = item.peerAddress,
            displayName = item.peerName,
            hostAddress = item.peerAddress.substringBefore(':'),
            port = item.peerAddress.substringAfter(':').toIntOrNull() ?: 0,
            channel = item.channel
        )
        val token = manualTokenOverride ?: container.lanTransport.activeSession.value?.token.orEmpty()
        viewModelScope.launch(Dispatchers.IO) {
            dispatchSingleFileOverChannel(item.id, staged, peer, token, resumeOffset = item.bytesTransferred)
        }
    }

    fun resolveIncomingConsent(approved: Boolean) {
        if (container.lanTransport.pendingConsent.value != null) {
            container.lanTransport.resolveConsent(approved)
        } else if (container.bluetoothManager.pendingConsent.value != null) {
            container.bluetoothManager.resolveConsent(approved)
        }
    }

    fun setDeviceTrusted(id: String, trusted: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        pairedRepo.setTrusted(id, trusted)
    }

    fun removePairedDevice(id: String) = viewModelScope.launch(Dispatchers.IO) {
        pairedRepo.removeDevice(id)
    }

    fun calibratePointerCenter() {
        val frame = latestHandFrame.value
        if (frame != null) {
            container.pointerController.calibrateCenter(frame.pointerX, frame.pointerY)
            showBanner("Air Pointer calibrated to current hand position")
        } else {
            container.pointerController.calibrateCenter(0.5f, 0.5f)
            showBanner("Air Pointer centered")
        }
    }

    fun logCustomTestAction(gesture: GestureType, action: AirActionType, detail: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val activeProfileName = profiles.value.firstOrNull { it.id == preferences.value.activeProfileId }?.name ?: "Profile"
            dispatcher.logManualEvent(gesture, action, activeProfileName, detail, true)
        }
    }

    override fun onCleared() {
        visionEngine.stopCamera()
        container.lanTransport.stopDiscovery()
        container.browserReceiverServer.stop()
        container.companionRelayClient.disconnect()
        container.wifiDirectManager.release()
        container.bluetoothManager.release()
        super.onCleared()
    }
}
