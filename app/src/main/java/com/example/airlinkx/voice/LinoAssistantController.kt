package com.example.airlinkx.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.KeyEvent
import com.example.airlinkx.action.ActionConflictResolver
import com.example.airlinkx.action.AirActionDispatcher
import com.example.airlinkx.action.WorkspaceCommand
import com.example.airlinkx.core.capabilities.DeviceCapabilityInspector
import com.example.airlinkx.core.domain.ActionCategory
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.ConversationContext
import com.example.airlinkx.core.domain.LinoActionOutcome
import com.example.airlinkx.core.domain.LinoCommandInterpretation
import com.example.airlinkx.core.domain.LinoIntentType
import com.example.airlinkx.core.domain.LinoPendingConfirmation
import com.example.airlinkx.core.domain.LinoState
import com.example.airlinkx.core.domain.LinoUiState
import com.example.airlinkx.core.domain.LinoVoiceStyle
import com.example.airlinkx.core.domain.UserPreferencesState
import com.example.airlinkx.core.settings.PreferencesRepository
import com.example.airlinkx.data.db.VoiceCommandDao
import com.example.airlinkx.data.db.VoiceCommandEntity
import com.example.airlinkx.pointer.AirLinkAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Central LINO coordinator linking NLU (with N-best reranking), TTS voice management,
 * OS controls, unified voice+gesture arbitration, conversation memory, and Room history.
 */
class LinoAssistantController(
    private val context: Context,
    private val prefsRepo: PreferencesRepository,
    private val voiceCommandDao: VoiceCommandDao,
    private val actionDispatcher: AirActionDispatcher,
    private val conflictResolver: ActionConflictResolver,
    private val capabilityInspector: DeviceCapabilityInspector,
    val appResolver: InstalledAppResolver = InstalledAppResolver(context),
    val systemController: LinoSystemController = LinoSystemController(context, appResolver),
    private val nluEngine: LinoNluEngine = LinoNluEngine(installedAppResolver = appResolver)
) {

    interface AppWorkspaceBridge {
        fun onSendLatestToDeviceTarget(targetKeyword: String): LinoActionOutcome
        fun onStartTransferWorkflow(): LinoActionOutcome
        fun onOpenInternalRoute(routeKey: String): Boolean
        fun onVoicePhraseTriggered(rawTranscript: String, normalizedCommand: String) = Unit
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val wakeWordDetector = LinoWakeWordDetector()

    private val _uiState = MutableStateFlow(LinoUiState())
    val uiState: StateFlow<LinoUiState> = _uiState.asStateFlow()

    private val _recognizedTranscripts = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val recognizedTranscripts: SharedFlow<String> = _recognizedTranscripts.asSharedFlow()

    var workspaceBridge: AppWorkspaceBridge? = null
    private var currentPrefs: UserPreferencesState = UserPreferencesState()

    private val ttsManager = LinoTtsManager(
        context = context,
        onSpeakingChanged = { isSpeaking ->
            _uiState.update { current ->
                if (isSpeaking) {
                    current.copy(state = LinoState.SPEAKING)
                } else {
                    val nextState = when {
                        current.pendingConfirmation != null -> LinoState.AWAITING_CONFIRMATION
                        current.backgroundEnabled && current.isPaused -> LinoState.PAUSED
                        current.backgroundEnabled && current.micPermissionGranted -> LinoState.WAKE_LISTENING
                        else -> LinoState.STANDBY
                    }
                    current.copy(state = nextState)
                }
            }
        },
        onInitialized = {
            refreshTtsVoiceMetadata()
        }
    )

    init {
        scope.launch(Dispatchers.IO) { refreshEnvironmentFlags() }
        scope.launch {
            prefsRepo.preferencesFlow.collect { prefs ->
                currentPrefs = prefs
                ttsManager.setVoiceStyle(prefs.linoVoiceStyle)
                ttsManager.setVoiceByName(prefs.linoTtsVoiceName)
                ttsManager.setSpeechRate(prefs.linoTtsSpeechRate)
                ttsManager.setPitch(prefs.linoTtsPitch)
                refreshEnvironmentFlagsAsync()
                _uiState.update { cur ->
                    val nextState = when {
                        cur.state == LinoState.SPEAKING ||
                            cur.state == LinoState.PROCESSING ||
                            cur.state == LinoState.COMMAND_LISTENING -> cur.state
                        cur.pendingConfirmation != null -> LinoState.AWAITING_CONFIRMATION
                        !prefs.linoBackgroundEnabled -> LinoState.STANDBY
                        prefs.linoPaused -> LinoState.PAUSED
                        !cur.micPermissionGranted -> LinoState.ERROR
                        else -> LinoState.WAKE_LISTENING
                    }
                    cur.copy(
                        wakeWord = prefs.linoWakeWord,
                        backgroundEnabled = prefs.linoBackgroundEnabled,
                        isPaused = prefs.linoPaused,
                        voiceStyle = prefs.linoVoiceStyle,
                        selectedVoiceName = prefs.linoTtsVoiceName,
                        state = nextState
                    )
                }
            }
        }
    }

    private fun refreshEnvironmentFlagsAsync() {
        scope.launch(Dispatchers.IO) {
            refreshEnvironmentFlags()
        }
    }

    fun refreshEnvironmentFlags() {
        val micGranted = capabilityInspector.hasPermission(Manifest.permission.RECORD_AUDIO)
        val recogAvail = capabilityInspector.isSpeechRecognitionAvailable()
        val onDevice = capabilityInspector.isOnDeviceRecognitionAvailable()
        val batteryIgnored = capabilityInspector.isIgnoringBatteryOptimizations()
        _uiState.update {
            it.copy(
                micPermissionGranted = micGranted,
                recognizerAvailable = recogAvail,
                onDeviceRecognizerAvailable = onDevice,
                batteryOptimizationIgnored = batteryIgnored
            )
        }
        refreshTtsVoiceMetadata()
    }

    fun refreshTtsVoiceMetadata() {
        if (!ttsManager.isReady()) return
        val voices = ttsManager.availableVoices()
        val offlineEn = ttsManager.isOfflineVoiceAvailable("en")
        val offlineAr = ttsManager.isOfflineVoiceAvailable("ar")
        _uiState.update {
            it.copy(
                availableVoices = voices,
                offlineEnglishTtsAvailable = offlineEn,
                offlineArabicTtsAvailable = offlineAr
            )
        }
    }

    fun previewTtsVoice(voiceName: String?, languageCode: String = currentPrefs.language.code) {
        if (!voiceName.isNullOrBlank()) {
            scope.launch { prefsRepo.setLinoTtsVoiceName(voiceName) }
        }
        ttsManager.previewVoice(voiceName, languageCode)
    }

    fun setVoiceStyle(style: LinoVoiceStyle, preview: Boolean = false) {
        ttsManager.setVoiceStyle(style)
        scope.launch { prefsRepo.setLinoVoiceStyle(style) }
        _uiState.update { it.copy(voiceStyle = style) }
        if (preview) {
            ttsManager.previewVoice(currentPrefs.linoTtsVoiceName.ifBlank { null }, currentPrefs.language.code)
        }
    }

    fun interruptSpeakingForBargeIn() {
        ttsManager.stop()
    }

    fun onServiceStateChanged(state: LinoState, errorMessage: String? = null) {
        _uiState.update {
            it.copy(
                state = state,
                lastError = errorMessage ?: if (state != LinoState.ERROR) null else it.lastError
            )
        }
    }

    fun onAudioRmsUpdated(rms: Float) {
        val clamped = rms.coerceIn(0f, 1f)
        val currentRms = _uiState.value.audioLevelRms
        if (clamped == currentRms || (clamped > 0f && abs(clamped - currentRms) < 0.03f)) return
        _uiState.update { it.copy(audioLevelRms = clamped) }
    }

    fun onMicrophoneConflict(inUse: Boolean) {
        _uiState.update {
            it.copy(
                micInUseByOtherApp = inUse,
                lastError = if (inUse) "Microphone temporarily claimed by another app or call." else null
            )
        }
    }

    fun requestSingleCommandListen() {
        refreshEnvironmentFlags()
        if (!_uiState.value.micPermissionGranted) {
            setErrorResponse(
                en = "Microphone permission is required for voice capture. Grant it or type commands directly.",
                ar = "إذن الميكروفون مطلوب للاستماع الصوتي، أو يمكنك كتابة الأمر مباشرة."
            )
            return
        }
        if (!_uiState.value.recognizerAvailable) {
            setErrorResponse(
                en = "No Android speech recognition engine is installed. You can type commands below.",
                ar = "لا يوجد محرك تعرف صوتي مثبت على الجهاز. يمكنك كتابة الأوامر أدناه."
            )
            return
        }
        interruptSpeakingForBargeIn()
        _uiState.update { it.copy(state = LinoState.COMMAND_LISTENING, lastError = null) }
        sendVoiceServiceIntent(LinoVoiceService.ACTION_LISTEN_COMMAND_NOW)
    }

    fun enableBackgroundListening() {
        refreshEnvironmentFlags()
        if (!_uiState.value.micPermissionGranted) {
            setErrorResponse(
                en = "Grant Microphone permission before enabling background LINO listening.",
                ar = "يرجى منح إذن الميكروفون قبل تفعيل الاستماع في الخلفية."
            )
            return
        }
        scope.launch {
            prefsRepo.setLinoBackgroundEnabled(true)
            prefsRepo.setLinoPaused(false)
            sendVoiceServiceIntent(LinoVoiceService.ACTION_START_LISTENING)
        }
    }

    fun pauseListening() {
        ttsManager.stop()
        scope.launch {
            prefsRepo.setLinoPaused(true)
            if (currentPrefs.linoBackgroundEnabled) {
                sendVoiceServiceIntent(LinoVoiceService.ACTION_PAUSE)
            }
            _uiState.update { it.copy(state = LinoState.PAUSED, isPaused = true, audioLevelRms = 0f) }
        }
    }

    fun resumeListening() {
        refreshEnvironmentFlags()
        if (!_uiState.value.micPermissionGranted) {
            setErrorResponse(
                en = "Microphone permission missing. Cannot resume listening.",
                ar = "إذن الميكروفون مفقود. تعذر استئناف الاستماع."
            )
            return
        }
        scope.launch {
            prefsRepo.setLinoBackgroundEnabled(true)
            prefsRepo.setLinoPaused(false)
            sendVoiceServiceIntent(LinoVoiceService.ACTION_RESUME)
        }
    }

    fun disableListening() {
        ttsManager.stop()
        scope.launch {
            prefsRepo.setLinoBackgroundEnabled(false)
            prefsRepo.setLinoPaused(false)
            sendVoiceServiceIntent(LinoVoiceService.ACTION_STOP)
            _uiState.update {
                it.copy(
                    state = LinoState.STANDBY,
                    backgroundEnabled = false,
                    isPaused = false,
                    pendingConfirmation = null,
                    audioLevelRms = 0f
                )
            }
        }
    }

    fun processUtterance(
        rawTranscript: String,
        source: String = "VOICE",
        requireWakeWordIfAmbient: Boolean = false
    ) {
        processUtteranceCandidates(listOf(rawTranscript), source, requireWakeWordIfAmbient)
    }

    fun processUtteranceCandidates(
        candidates: List<String>,
        source: String = "VOICE",
        requireWakeWordIfAmbient: Boolean = false
    ) {
        val cleanedCandidates = candidates.map { it.trim() }.filter { it.isNotBlank() }
        if (cleanedCandidates.isEmpty()) return

        val topTranscript = cleanedCandidates.first()
        _recognizedTranscripts.tryEmit(topTranscript)
        _uiState.update { it.copy(state = LinoState.PROCESSING, lastTranscript = topTranscript, lastError = null) }

        val customWake = currentPrefs.linoWakeWord
        val threshold = currentPrefs.linoConfidenceThreshold
        val currentContext = _uiState.value.context
        val awaitingConfirm = _uiState.value.pendingConfirmation != null

        scope.launch {
            val interpretation = withContext(Dispatchers.Default) {
                val filtered = if (requireWakeWordIfAmbient && !awaitingConfirm) {
                    cleanedCandidates.filter { wakeWordDetector.detect(it, customWake).detected }
                } else {
                    cleanedCandidates
                }
                if (filtered.isEmpty()) {
                    return@withContext null
                }
                nluEngine.interpretCandidates(
                    candidates = filtered,
                    customWakeWord = customWake,
                    context = currentContext,
                    nowMs = System.currentTimeMillis(),
                    awaitingConfirmation = awaitingConfirm,
                    confidenceThreshold = threshold
                )
            }
            if (interpretation == null) {
                restoreRestingState()
                return@launch
            }
            _uiState.update { it.copy(lastTranscript = interpretation.rawTranscript) }
            workspaceBridge?.onVoicePhraseTriggered(interpretation.rawTranscript, interpretation.normalizedText)
            handleInterpretation(interpretation, source)
        }
    }

    fun resolvePendingConfirmation(approved: Boolean) {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update { it.copy(pendingConfirmation = null) }
        scope.launch {
            if (!approved) {
                val msg = if (pending.interpretation.languageCode == "ar") "تم إلغاء الإجراء." else "Action canceled."
                recordVoiceCommand(pending.interpretation, "UI_CONFIRM", false, msg)
                respond(msg, pending.interpretation.languageCode)
            } else {
                executeConfirmedIntent(pending.interpretation, "CONFIRMED")
            }
        }
    }

    private suspend fun handleInterpretation(interpretation: LinoCommandInterpretation, source: String) {
        val lang = interpretation.languageCode
        when (interpretation.intent) {
            LinoIntentType.WAKE_ONLY -> {
                val prompt = if (lang == "ar") "نعم يا سيدي، أنا أستمع." else "Yes, sir. I'm listening."
                _uiState.update {
                    it.copy(
                        context = it.context.copy(
                            lastLanguageCode = lang,
                            awaitingFollowUpUntilMs = System.currentTimeMillis() + 18_000L,
                            lastSpokenSummary = prompt
                        )
                    )
                }
                respond(prompt, lang)
                return
            }
            LinoIntentType.CONFIRM_YES -> {
                val pending = _uiState.value.pendingConfirmation
                if (pending != null) {
                    _uiState.update { it.copy(pendingConfirmation = null) }
                    executeConfirmedIntent(pending.interpretation, source)
                } else {
                    respond(if (lang == "ar") "لا يوجد إجراء ينتظر التأكيد." else "No pending action to confirm.", lang)
                }
                return
            }
            LinoIntentType.CONFIRM_NO -> {
                _uiState.update { it.copy(pendingConfirmation = null) }
                val msg = if (lang == "ar") "حسناً، تم الإلغاء." else "Okay, canceled."
                recordVoiceCommand(interpretation, source, false, msg)
                respond(msg, lang)
                return
            }
            else -> Unit
        }

        if (interpretation.needsClarification) {
            val q = if (lang == "ar") interpretation.clarificationQuestionAr else interpretation.clarificationQuestionEn
            _uiState.update {
                it.copy(
                    context = it.context.copy(
                        lastIntent = interpretation.intent,
                        lastLanguageCode = lang,
                        awaitingFollowUpUntilMs = System.currentTimeMillis() + 18_000L,
                        lastSpokenSummary = q
                    )
                )
            }
            recordVoiceCommand(interpretation, source, false, q)
            respond(q, lang)
            return
        }

        if (currentPrefs.linoConfirmSensitive && interpretation.requiresConfirmation) {
            val promptEn = buildConfirmationPromptEn(interpretation)
            val promptAr = buildConfirmationPromptAr(interpretation)
            val pending = LinoPendingConfirmation(interpretation, promptEn, promptAr)
            _uiState.update { it.copy(state = LinoState.AWAITING_CONFIRMATION, pendingConfirmation = pending) }
            respond(if (lang == "ar") promptAr else promptEn, lang)
            return
        }

        executeConfirmedIntent(interpretation, source)
    }

    private suspend fun executeConfirmedIntent(interpretation: LinoCommandInterpretation, source: String) {
        val lang = interpretation.languageCode
        val now = System.currentTimeMillis()

        val outcome: LinoActionOutcome = when (interpretation.intent) {
            LinoIntentType.WIFI_ON -> systemController.setWifiEnabled(true)
            LinoIntentType.WIFI_OFF -> systemController.setWifiEnabled(false)

            LinoIntentType.TAKE_SCREENSHOT -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.SCREENSHOT, now)
                actionDispatcher.dispatchUnifiedVoiceCommand(
                    AirActionType.SCREEN_START_CAPTURE,
                    WorkspaceCommand.RequestScreenshot,
                    "LINO requested MediaProjection screenshot",
                    succeeded = true
                )
                LinoActionOutcome(true, true, "Opened Android screen capture prompt.", "تم فتح تأكيد التقاط الشاشة.")
            }

            LinoIntentType.SEND_TO_DEVICE -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.TRANSFER, now)
                workspaceBridge?.onSendLatestToDeviceTarget(interpretation.targetParameter)
                    ?: LinoActionOutcome(false, false, "Stage a file and select a paired device first.", "جهّز ملفاً واختر جهازاً مقترناً أولاً.")
            }

            LinoIntentType.START_FILE_TRANSFER -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.TRANSFER, now)
                workspaceBridge?.onStartTransferWorkflow()
                    ?: LinoActionOutcome(false, false, "Transfer workflow unavailable.", "مسار النقل غير متاح.")
            }

            LinoIntentType.VOLUME_UP -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.MEDIA, now)
                systemController.adjustVolume(true).also { res ->
                    actionDispatcher.dispatchUnifiedVoiceCommand(AirActionType.MEDIA_VOLUME_UP, null, res.userMessageEn, res.succeeded)
                }
            }

            LinoIntentType.VOLUME_DOWN -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.MEDIA, now)
                systemController.adjustVolume(false).also { res ->
                    actionDispatcher.dispatchUnifiedVoiceCommand(AirActionType.MEDIA_VOLUME_DOWN, null, res.userMessageEn, res.succeeded)
                }
            }

            LinoIntentType.MEDIA_PLAY -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.MEDIA, now)
                systemController.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "Media play", "تشغيل الوسائط").also { res ->
                    actionDispatcher.dispatchUnifiedVoiceCommand(
                        AirActionType.MEDIA_PLAY,
                        WorkspaceCommand.MediaStateChanged("LINO: Playing media"),
                        res.userMessageEn,
                        res.succeeded
                    )
                }
            }

            LinoIntentType.MEDIA_PAUSE -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.MEDIA, now)
                systemController.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "Media pause", "إيقاف الوسائط").also { res ->
                    actionDispatcher.dispatchUnifiedVoiceCommand(
                        AirActionType.MEDIA_PAUSE,
                        WorkspaceCommand.MediaStateChanged("LINO: Paused media"),
                        res.userMessageEn,
                        res.succeeded
                    )
                }
            }

            LinoIntentType.MEDIA_NEXT -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.MEDIA, now)
                systemController.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Next track", "المقطع التالي")
            }

            LinoIntentType.MEDIA_PREVIOUS -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.MEDIA, now)
                systemController.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous track", "المقطع السابق")
            }

            LinoIntentType.SCROLL_DOWN -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.NAVIGATION, now)
                val external = AirLinkAccessibilityService.instance?.dispatchScroll(up = false) ?: false
                actionDispatcher.dispatchUnifiedVoiceCommand(
                    AirActionType.NAV_SCROLL_DOWN,
                    WorkspaceCommand.Scroll(0f, 380f * currentPrefs.scrollSensitivity),
                    if (external) "LINO Voice + Accessibility scroll down" else "LINO in-app scroll down",
                    succeeded = true
                )
                LinoActionOutcome(true, true, "Scrolled down.", "تم التمرير للأسفل.")
            }

            LinoIntentType.SCROLL_UP -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.NAVIGATION, now)
                val external = AirLinkAccessibilityService.instance?.dispatchScroll(up = true) ?: false
                actionDispatcher.dispatchUnifiedVoiceCommand(
                    AirActionType.NAV_SCROLL_UP,
                    WorkspaceCommand.Scroll(0f, -380f * currentPrefs.scrollSensitivity),
                    if (external) "LINO Voice + Accessibility scroll up" else "LINO in-app scroll up",
                    succeeded = true
                )
                LinoActionOutcome(true, true, "Scrolled up.", "تم التمرير للأعلى.")
            }

            LinoIntentType.NAVIGATE_BACK -> {
                conflictResolver.recordUnifiedCategoryTrigger(ActionCategory.NAVIGATION, now)
                val external = AirLinkAccessibilityService.instance?.performGlobalBack() ?: false
                actionDispatcher.dispatchUnifiedVoiceCommand(
                    AirActionType.NAV_BACK,
                    WorkspaceCommand.NavigateBack,
                    if (external) "LINO Back + Accessibility" else "LINO Navigate Back",
                    true
                )
                LinoActionOutcome(true, true, "Navigated back.", "تم الرجوع للخلف.")
            }

            LinoIntentType.OPEN_CAMERA -> systemController.openCamera()

            LinoIntentType.OPEN_APP -> when (interpretation.targetParameter) {
                "files", "air_control", "studio" -> {
                    val ok = workspaceBridge?.onOpenInternalRoute(interpretation.targetParameter) ?: false
                    LinoActionOutcome(ok, ok, "Opened ${interpretation.targetParameter}.", "تم فتح ${interpretation.targetParameter}.")
                }
                else -> systemController.openAppTarget(interpretation.targetParameter)
            }

            LinoIntentType.LOCK_DEVICE -> systemController.lockDevice()

            LinoIntentType.PAUSE_LISTENING -> {
                pauseListening()
                LinoActionOutcome(true, true, "LINO listening paused.", "تم إيقاف استماع LINO مؤقتاً.")
            }

            LinoIntentType.RESUME_LISTENING -> {
                resumeListening()
                LinoActionOutcome(true, true, "LINO listening resumed.", "تم استئناف استماع LINO.")
            }

            LinoIntentType.STOP_LISTENING -> {
                disableListening()
                LinoActionOutcome(true, true, "LINO stopped and released the microphone.", "تم إيقاف LINO وتحرير الميكروفون.")
            }

            else -> LinoActionOutcome(false, false, "Command not recognized.", "لم يتم التعرف على الأمر.")
        }

        val finalMessage = if (lang == "ar") outcome.userMessageAr else outcome.userMessageEn
        recordVoiceCommand(interpretation, source, outcome.succeeded, finalMessage)

        val updatedLaunchTarget = when {
            interpretation.intent == LinoIntentType.OPEN_APP && outcome.succeeded && interpretation.targetParameter.isNotBlank() ->
                interpretation.targetParameter
            interpretation.intent == LinoIntentType.OPEN_CAMERA && outcome.succeeded ->
                "camera"
            else -> _uiState.value.context.lastLaunchedTarget
        }
        val updatedLaunchLabel = when {
            interpretation.intent == LinoIntentType.OPEN_APP && outcome.succeeded && interpretation.targetParameter.isNotBlank() ->
                interpretation.targetParameter
            interpretation.intent == LinoIntentType.OPEN_CAMERA && outcome.succeeded ->
                "Camera"
            else -> _uiState.value.context.lastLaunchedLabel
        }

        _uiState.update {
            it.copy(
                context = ConversationContext(
                    lastIntent = interpretation.intent,
                    lastTargetParameter = interpretation.targetParameter,
                    lastLaunchedTarget = updatedLaunchTarget,
                    lastLaunchedLabel = updatedLaunchLabel,
                    lastLanguageCode = lang,
                    awaitingFollowUpUntilMs = now + 20_000L,
                    lastSpokenSummary = finalMessage
                )
            )
        }
        respond(finalMessage, lang)
    }

    private suspend fun recordVoiceCommand(
        interp: LinoCommandInterpretation,
        source: String,
        succeeded: Boolean,
        resultMsg: String
    ) {
        withContext(Dispatchers.IO) {
            voiceCommandDao.insert(
                VoiceCommandEntity(
                    transcript = interp.rawTranscript,
                    normalizedCommand = interp.normalizedText,
                    intent = interp.intent.name,
                    source = source,
                    languageCode = interp.languageCode,
                    confidence = interp.confidence,
                    succeeded = succeeded,
                    resultMessage = resultMsg
                )
            )
        }
    }

    private fun respond(text: String, languageCode: String) {
        _uiState.update { it.copy(lastResponse = text) }
        if (currentPrefs.linoTtsEnabled) {
            ttsManager.speak(text, languageCode)
        } else {
            restoreRestingState()
        }
    }

    private fun setErrorResponse(en: String, ar: String) {
        val msg = if (currentPrefs.language == AppLanguage.ARABIC) ar else en
        _uiState.update { it.copy(state = LinoState.ERROR, lastError = msg, lastResponse = msg) }
    }

    private fun restoreRestingState() {
        _uiState.update { cur ->
            val next = when {
                cur.pendingConfirmation != null -> LinoState.AWAITING_CONFIRMATION
                !cur.backgroundEnabled -> LinoState.STANDBY
                cur.isPaused -> LinoState.PAUSED
                !cur.micPermissionGranted -> LinoState.ERROR
                else -> LinoState.WAKE_LISTENING
            }
            cur.copy(state = next)
        }
    }

    private fun sendVoiceServiceIntent(action: String) {
        runCatching {
            val intent = Intent(context, LinoVoiceService::class.java).apply {
                this.action = action
                putExtra(LinoVoiceService.EXTRA_WAKE_WORD, currentPrefs.linoWakeWord)
                putExtra(LinoVoiceService.EXTRA_LANGUAGE_CODE, currentPrefs.language.code)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && action != LinoVoiceService.ACTION_STOP) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private fun buildConfirmationPromptEn(interp: LinoCommandInterpretation): String = when (interp.intent) {
        LinoIntentType.WIFI_OFF -> "Confirm turning Wi-Fi off? Say Yes or tap Confirm."
        LinoIntentType.SEND_TO_DEVICE -> "Send content to ${interp.targetParameter.ifBlank { "selected device" }}? Say Yes or tap Confirm."
        LinoIntentType.START_FILE_TRANSFER -> "Start encrypted file transfer now? Say Yes or tap Confirm."
        LinoIntentType.LOCK_DEVICE -> "Lock device screen now? Say Yes or tap Confirm."
        else -> "Confirm this action? Say Yes or tap Confirm."
    }

    private fun buildConfirmationPromptAr(interp: LinoCommandInterpretation): String = when (interp.intent) {
        LinoIntentType.WIFI_OFF -> "هل تؤكد إيقاف الواي فاي؟ قل نعم أو اضغط تأكيد."
        LinoIntentType.SEND_TO_DEVICE -> "هل تؤكد الإرسال إلى ${interp.targetParameter.ifBlank { "الجهاز المحدد" }}؟ قل نعم أو اضغط تأكيد."
        LinoIntentType.START_FILE_TRANSFER -> "هل تؤكد بدء نقل الملفات المشفر؟ قل نعم أو اضغط تأكيد."
        LinoIntentType.LOCK_DEVICE -> "هل تؤكد قفل الشاشة الآن؟ قل نعم أو اضغط تأكيد."
        else -> "هل تؤكد تنفيذ هذا الإجراء؟ قل نعم أو اضغط تأكيد."
    }

    fun shutdown() {
        ttsManager.shutdown()
    }
}
