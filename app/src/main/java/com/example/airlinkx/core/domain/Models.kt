package com.example.airlinkx.core.domain

import kotlinx.serialization.Serializable

@Serializable
enum class AppLanguage(val code: String, val displayName: String) {
    ENGLISH("en", "English"),
    ARABIC("ar", "العربية")
}

@Serializable
enum class AppThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

@Serializable
enum class PowerMode {
    LOW_POWER,
    BALANCED,
    PERFORMANCE
}

@Serializable
enum class LinoVoiceStyle(
    val rateMultiplier: Float,
    val pitchMultiplier: Float
) {
    SYSTEM_DEFAULT(1.0f, 1.0f),
    FRIENDLY_MALE(1.02f, 0.90f),
    PROFESSIONAL_MALE(0.95f, 0.82f),
    NATURAL_FEMALE(1.0f, 1.10f),
    FRIENDLY_FEMALE(1.06f, 1.18f)
}

@Serializable
enum class GestureType(val isDynamic: Boolean = false) {
    NONE(false),
    OPEN_PALM(false),
    CLOSED_FIST(false),
    PINCH(false),
    TWO_FINGER(false),
    THREE_FINGER(false),
    SWIPE_LEFT(true),
    SWIPE_RIGHT(true),
    SWIPE_UP(true),
    SWIPE_DOWN(true),
    AIR_PRESS(true),
    GRAB(true),
    RELEASE(true),
    HOLD(true),
    MOVE(true),
    GRABSHOT_SEQUENCE(true),
    AIR_TRANSFER_SEQUENCE(true)
}

@Serializable
enum class GestureLifecycleState {
    IDLE,
    BEGINNING,
    HELD,
    CHANGING,
    ENDED,
    LOST
}

@Serializable
enum class PalmDirection {
    UNKNOWN,
    FACING_CAMERA,
    AWAY_FROM_CAMERA,
    LEFT,
    RIGHT,
    UP,
    DOWN
}

@Serializable
enum class HandednessType {
    UNKNOWN,
    LEFT,
    RIGHT
}

@Serializable
data class HandLandmarkPoint(
    val index: Int,
    val x: Float,
    val y: Float,
    val z: Float
)

@Serializable
data class FingerMetrics(
    val thumbExtended: Boolean = false,
    val indexExtended: Boolean = false,
    val middleExtended: Boolean = false,
    val ringExtended: Boolean = false,
    val pinkyExtended: Boolean = false,
    val pinchDistance: Float = 1f,
    val palmSpan: Float = 0f,
    val palmCenterX: Float = 0.5f,
    val palmCenterY: Float = 0.5f,
    val palmDirection: PalmDirection = PalmDirection.UNKNOWN
) {
    val extendedCount: Int
        get() = (if (thumbExtended) 1 else 0) +
            (if (indexExtended) 1 else 0) +
            (if (middleExtended) 1 else 0) +
            (if (ringExtended) 1 else 0) +
            (if (pinkyExtended) 1 else 0)
}

@Serializable
data class HandTrackingFrame(
    val timestampMs: Long,
    val landmarks: List<HandLandmarkPoint>,
    val handedness: HandednessType,
    val handConfidence: Float,
    val gesture: GestureType,
    val gestureConfidence: Float,
    val lifecycleState: GestureLifecycleState,
    val fingerMetrics: FingerMetrics,
    val velocityX: Float = 0f,
    val velocityY: Float = 0f,
    val scaleDelta: Float = 0f,
    val sequenceProgress: String = "",
    val pointerX: Float = 0.5f,
    val pointerY: Float = 0.5f,
    val isPinching: Boolean = false
)

@Serializable
data class VisionDiagnostics(
    val isCameraActive: Boolean = false,
    val modelReady: Boolean = false,
    val modelDownloading: Boolean = false,
    val modelDownloadProgress: Float = 0f,
    val modelError: String? = null,
    val fps: Float = 0f,
    val latencyMs: Long = 0L,
    val detectedHandCount: Int = 0,
    val trackingState: GestureLifecycleState = GestureLifecycleState.IDLE,
    val currentGesture: GestureType = GestureType.NONE,
    val confidence: Float = 0f,
    val handedness: HandednessType = HandednessType.UNKNOWN,
    val lastError: String? = null,
    val usingLowPowerThrottle: Boolean = false
)

@Serializable
enum class ActionCategory {
    MEDIA,
    NAVIGATION,
    SCREENSHOT,
    TRANSFER,
    POINTER,
    CUSTOM
}

@Serializable
enum class AirActionType(val category: ActionCategory) {
    NONE(ActionCategory.CUSTOM),
    MEDIA_PLAY(ActionCategory.MEDIA),
    MEDIA_PAUSE(ActionCategory.MEDIA),
    MEDIA_TOGGLE_PLAY_PAUSE(ActionCategory.MEDIA),
    MEDIA_NEXT_TRACK(ActionCategory.MEDIA),
    MEDIA_PREVIOUS_TRACK(ActionCategory.MEDIA),
    MEDIA_VOLUME_UP(ActionCategory.MEDIA),
    MEDIA_VOLUME_DOWN(ActionCategory.MEDIA),
    NAV_BACK(ActionCategory.NAVIGATION),
    NAV_SCROLL_UP(ActionCategory.NAVIGATION),
    NAV_SCROLL_DOWN(ActionCategory.NAVIGATION),
    NAV_SCROLL_LEFT(ActionCategory.NAVIGATION),
    NAV_SCROLL_RIGHT(ActionCategory.NAVIGATION),
    NAV_NEXT_PAGE(ActionCategory.NAVIGATION),
    NAV_PREVIOUS_PAGE(ActionCategory.NAVIGATION),
    SCREEN_START_CAPTURE(ActionCategory.SCREENSHOT),
    SCREEN_PREVIEW(ActionCategory.SCREENSHOT),
    SCREEN_SAVE_LATEST(ActionCategory.SCREENSHOT),
    SCREEN_SHARE_LATEST(ActionCategory.SCREENSHOT),
    SCREEN_CANCEL_CAPTURE(ActionCategory.SCREENSHOT),
    TRANSFER_GRAB_CONTENT(ActionCategory.TRANSFER),
    TRANSFER_SELECT_RECEIVER(ActionCategory.TRANSFER),
    TRANSFER_START(ActionCategory.TRANSFER),
    TRANSFER_PAUSE(ActionCategory.TRANSFER),
    TRANSFER_RESUME(ActionCategory.TRANSFER),
    TRANSFER_CANCEL(ActionCategory.TRANSFER),
    POINTER_MOVE(ActionCategory.POINTER),
    POINTER_CLICK(ActionCategory.POINTER),
    POINTER_LONG_PRESS(ActionCategory.POINTER),
    POINTER_DRAG_DROP(ActionCategory.POINTER),
    CUSTOM_LAUNCH_APP(ActionCategory.CUSTOM),
    CUSTOM_INTERNAL_COMMAND(ActionCategory.CUSTOM),
    CUSTOM_MULTI_SEQUENCE(ActionCategory.CUSTOM)
}

@Serializable
enum class ProfileType {
    HUAWEI_COMPATIBILITY,
    SCREENSHOT_CONTROL,
    FILE_TRANSFER,
    MEDIA_CONTROL,
    PRESENTATION_CONTROL,
    ACCESSIBILITY_CONTROL,
    CUSTOM
}

@Serializable
data class GestureRuleConfig(
    val id: Long = 0,
    val profileId: Long = 1,
    val gesture: GestureType,
    val primaryAction: AirActionType,
    val secondaryAction: AirActionType = AirActionType.NONE,
    val holdAction: AirActionType = AirActionType.NONE,
    val releaseAction: AirActionType = AirActionType.NONE,
    val doubleTriggerEnabled: Boolean = false,
    val cooldownMs: Long = 900L,
    val sensitivity: Float = 0.72f,
    val requiresConfirmation: Boolean = false,
    val enabled: Boolean = true,
    val customPackageName: String = "",
    val customCommand: String = ""
)

@Serializable
data class GestureProfileBundle(
    val id: Long = 0,
    val name: String,
    val type: ProfileType,
    val description: String,
    val isBuiltIn: Boolean = false,
    val rules: List<GestureRuleConfig> = emptyList()
)

@Serializable
enum class TransportChannel {
    LAN_TCP,
    BROWSER_HTTP,
    WIFI_DIRECT,
    BLUETOOTH,
    WEBRTC_RELAY
}

@Serializable
enum class TransferStatus {
    QUEUED,
    AWAITING_APPROVAL,
    TRANSFERRING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELED
}

@Serializable
enum class TransferDirection {
    OUTGOING,
    INCOMING
}

@Serializable
data class TransferItem(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val bytesTransferred: Long = 0L,
    val sha256Expected: String = "",
    val sha256Verified: String = "",
    val status: TransferStatus = TransferStatus.QUEUED,
    val direction: TransferDirection = TransferDirection.OUTGOING,
    val channel: TransportChannel = TransportChannel.LAN_TCP,
    val peerName: String = "",
    val peerAddress: String = "",
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = 0L,
    val localUriOrPath: String = "",
    val errorMessage: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class DiscoveredPeer(
    val id: String,
    val displayName: String,
    val hostAddress: String,
    val port: Int,
    val channel: TransportChannel,
    val isTrusted: Boolean = false,
    val isConnected: Boolean = false,
    val lastSeenMs: Long = System.currentTimeMillis(),
    val devicePlatform: String = "Android"
)

@Serializable
data class PairingSession(
    val sessionId: String,
    val pinCode: String,
    val token: String,
    val hostIp: String,
    val port: Int,
    val createdAtMs: Long,
    val expiresAtMs: Long,
    val deviceName: String,
    val failedAttempts: Int = 0
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs > expiresAtMs
}

@Serializable
enum class CapabilityLevel {
    SUPPORTED,
    PARTIALLY_SUPPORTED,
    UNAVAILABLE
}

@Serializable
data class CapabilityItem(
    val key: String,
    val titleEn: String,
    val titleAr: String,
    val level: CapabilityLevel,
    val detailEn: String,
    val detailAr: String
)

@Serializable
data class DeviceCapabilitiesReport(
    val deviceManufacturer: String,
    val deviceModel: String,
    val androidVersion: String,
    val apiLevel: Int,
    val harmonyOsInfo: String?,
    val frontCameraAvailable: Boolean,
    val cameraResolutions: List<String>,
    val cameraFpsRanges: List<String>,
    val networkInterfaces: List<String>,
    val wifiDirectSupported: Boolean,
    val wifiAwareSupported: Boolean,
    val bluetoothSupported: Boolean,
    val bleSupported: Boolean,
    val videoCodecs: List<String>,
    val availableStorageBytes: Long,
    val totalStorageBytes: Long,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val densityDpi: Int,
    val items: List<CapabilityItem>
)

@Serializable
enum class FeatureHonestyStatus {
    IMPLEMENTED_AND_TESTED,
    IMPLEMENTED_PHYSICAL_DEVICE_TEST_REQUIRED,
    IMPLEMENTED_WITH_PLATFORM_LIMITATIONS,
    NOT_SUPPORTED_BY_AVAILABLE_PLATFORM,
    NOT_IMPLEMENTED
}

@Serializable
data class FeatureStatusEntry(
    val featureNameEn: String,
    val featureNameAr: String,
    val status: FeatureHonestyStatus,
    val summaryEn: String,
    val summaryAr: String
)

@Serializable
data class UserPreferencesState(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val onboardingCompleted: Boolean = false,
    val activeProfileId: Long = 1L,
    val powerMode: PowerMode = PowerMode.BALANCED,
    val gestureSensitivity: Float = 0.72f,
    val gestureCooldownMs: Long = 900L,
    val scrollSensitivity: Float = 1.0f,
    val pointerSpeed: Float = 1.25f,
    val showDiagnosticOverlay: Boolean = true,
    val showAirPointer: Boolean = true,
    val autoAcceptTrustedDevices: Boolean = false,
    val lowPowerFpsCap: Int = 12,
    val performanceFpsCap: Int = 30,
    val linoBackgroundEnabled: Boolean = false,
    val linoPaused: Boolean = false,
    val linoWakeWord: String = "LINO",
    val linoTtsEnabled: Boolean = true,
    val linoVoiceStyle: LinoVoiceStyle = LinoVoiceStyle.SYSTEM_DEFAULT,
    val linoTtsVoiceName: String = "",
    val linoTtsSpeechRate: Float = 1.0f,
    val linoTtsPitch: Float = 1.0f,
    val linoConfirmSensitive: Boolean = true,
    val linoResumeOnBoot: Boolean = false,
    val linoConfidenceThreshold: Float = 0.55f
)

@Serializable
data class TtsVoiceInfo(
    val name: String,
    val displayName: String,
    val localeTag: String,
    val isNetworkRequired: Boolean,
    val quality: Int
)

@Serializable
enum class SmartRoutineTriggerType {
    MANUAL,
    GESTURE,
    VOICE_PHRASE,
    APP_OPEN,
    DEVICE_CONNECTED,
    BATTERY_LOW
}

@Serializable
enum class SmartRoutineConditionType {
    NONE,
    WIFI_CONNECTED,
    CHARGING_ONLY,
    ACCESSIBILITY_ACTIVE,
    TIME_DAYTIME,
    TIME_NIGHTTIME
}

@Serializable
data class SmartRoutineConfig(
    val id: Long = 0,
    val name: String,
    val triggerType: SmartRoutineTriggerType,
    val triggerValue: String = "",
    val conditionType: SmartRoutineConditionType = SmartRoutineConditionType.NONE,
    val actionSequence: List<AirActionType> = emptyList(),
    val actionParameter: String = "",
    val requiresConfirmation: Boolean = false,
    val enabled: Boolean = true,
    val lastTriggeredMs: Long = 0L
)

@Serializable
enum class LinoState {
    STANDBY,
    WAKE_LISTENING,
    COMMAND_LISTENING,
    PROCESSING,
    SPEAKING,
    AWAITING_CONFIRMATION,
    PAUSED,
    ERROR
}

@Serializable
enum class LinoIntentType {
    UNKNOWN,
    WAKE_ONLY,
    WIFI_ON,
    WIFI_OFF,
    TAKE_SCREENSHOT,
    SEND_TO_DEVICE,
    VOLUME_UP,
    VOLUME_DOWN,
    OPEN_CAMERA,
    OPEN_APP,
    MEDIA_PLAY,
    MEDIA_PAUSE,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
    START_FILE_TRANSFER,
    SCROLL_DOWN,
    SCROLL_UP,
    NAVIGATE_BACK,
    LOCK_DEVICE,
    STOP_LISTENING,
    PAUSE_LISTENING,
    RESUME_LISTENING,
    REPEAT_LAST,
    CONFIRM_YES,
    CONFIRM_NO
}

@Serializable
data class LinoCommandInterpretation(
    val rawTranscript: String,
    val normalizedText: String,
    val intent: LinoIntentType,
    val confidence: Float,
    val targetParameter: String = "",
    val languageCode: String = "en",
    val requiresConfirmation: Boolean = false,
    val needsClarification: Boolean = false,
    val clarificationQuestionEn: String = "",
    val clarificationQuestionAr: String = "",
    val isFollowUp: Boolean = false
)

@Serializable
data class LinoPendingConfirmation(
    val interpretation: LinoCommandInterpretation,
    val promptEn: String,
    val promptAr: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class ConversationContext(
    val lastIntent: LinoIntentType = LinoIntentType.UNKNOWN,
    val lastTargetParameter: String = "",
    val lastLaunchedTarget: String = "",
    val lastLaunchedLabel: String = "",
    val lastLanguageCode: String = "en",
    val awaitingFollowUpUntilMs: Long = 0L,
    val lastSpokenSummary: String = ""
)

@Serializable
data class LinoActionOutcome(
    val succeeded: Boolean,
    val osConfirmed: Boolean,
    val userMessageEn: String,
    val userMessageAr: String,
    val requiresSystemSettingsFallback: Boolean = false
)

@Serializable
data class LinoUiState(
    val state: LinoState = LinoState.STANDBY,
    val wakeWord: String = "LINO",
    val backgroundEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val micPermissionGranted: Boolean = false,
    val micInUseByOtherApp: Boolean = false,
    val onDeviceRecognizerAvailable: Boolean = false,
    val recognizerAvailable: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val voiceStyle: LinoVoiceStyle = LinoVoiceStyle.SYSTEM_DEFAULT,
    val selectedVoiceName: String = "",
    val availableVoices: List<TtsVoiceInfo> = emptyList(),
    val offlineEnglishTtsAvailable: Boolean = false,
    val offlineArabicTtsAvailable: Boolean = false,
    val audioLevelRms: Float = 0f,
    val lastTranscript: String = "",
    val lastResponse: String = "",
    val lastError: String? = null,
    val pendingConfirmation: LinoPendingConfirmation? = null,
    val context: ConversationContext = ConversationContext()
)

@Serializable
enum class SelfTestCheckStatus {
    PASSED,
    WARNING,
    FAILED,
    SKIPPED_HARDWARE_REQUIRED
}

@Serializable
data class SelfTestCheckItem(
    val id: String,
    val title: String,
    val status: SelfTestCheckStatus,
    val detail: String,
    val durationMs: Long = 0L
)

