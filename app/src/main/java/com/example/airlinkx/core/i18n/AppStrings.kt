package com.example.airlinkx.core.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import com.example.airlinkx.core.domain.ActionCategory
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.AppThemeMode
import com.example.airlinkx.core.domain.CapabilityLevel
import com.example.airlinkx.core.domain.FeatureHonestyStatus
import com.example.airlinkx.core.domain.GestureLifecycleState
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.LinoState
import com.example.airlinkx.core.domain.LinoVoiceStyle
import com.example.airlinkx.core.domain.TransferStatus
import com.example.airlinkx.core.domain.TransportChannel

data class AppStrings(
    val language: AppLanguage,
    val appBrand: String,
    val tagline: String,
    val navDashboard: String,
    val navStudio: String,
    val navControl: String,
    val navScreen: String,
    val navTransfer: String,
    val navConnect: String,
    val navMore: String,
    val onboardingTitle1: String,
    val onboardingBody1: String,
    val onboardingTitle2: String,
    val onboardingBody2: String,
    val onboardingTitle3: String,
    val onboardingBody3: String,
    val btnContinue: String,
    val btnSkip: String,
    val btnGetStarted: String,
    val permissionsTitle: String,
    val permissionsSubtitle: String,
    val permCameraTitle: String,
    val permCameraDesc: String,
    val permWifiTitle: String,
    val permWifiDesc: String,
    val permBluetoothTitle: String,
    val permBluetoothDesc: String,
    val permNotifTitle: String,
    val permNotifDesc: String,
    val permAccessTitle: String,
    val permAccessDesc: String,
    val permMediaProjTitle: String,
    val permMediaProjDesc: String,
    val granted: String,
    val denied: String,
    val optional: String,
    val grantPermission: String,
    val openSettings: String,
    val airVisionStatus: String,
    val cameraActive: String,
    val cameraStandby: String,
    val startAirVision: String,
    val stopAirVision: String,
    val downloadModel: String,
    val modelMissingTitle: String,
    val modelMissingDesc: String,
    val connectionStatus: String,
    val gestureStatus: String,
    val transferActivity: String,
    val recentActions: String,
    val quickControls: String,
    val deviceCapabilities: String,
    val huaweiModeBanner: String,
    val huaweiBoundaryNote: String,
    val studioTitle: String,
    val diagnosticOverlay: String,
    val fpsLabel: String,
    val latencyLabel: String,
    val confidenceLabel: String,
    val trackingStateLabel: String,
    val handednessLabel: String,
    val sequenceLabel: String,
    val gestureConfigTitle: String,
    val airControlTitle: String,
    val airPointerActive: String,
    val pinchToClickHint: String,
    val scrollTestFeedTitle: String,
    val mediaDeckTitle: String,
    val screenshotWorkspaceTitle: String,
    val captureScreenshot: String,
    val startRecording: String,
    val stopRecording: String,
    val recordingActive: String,
    val crop: String,
    val rotate: String,
    val annotate: String,
    val save: String,
    val share: String,
    val delete: String,
    val cancel: String,
    val fileManagerTitle: String,
    val pickFiles: String,
    val pickFolder: String,
    val sendSelected: String,
    val grabForTransfer: String,
    val transferCenterTitle: String,
    val incomingApprovalTitle: String,
    val approve: String,
    val reject: String,
    val pause: String,
    val resume: String,
    val retry: String,
    val deviceDiscoveryTitle: String,
    val scanLan: String,
    val scanWifiDirect: String,
    val scanBluetooth: String,
    val manualConnect: String,
    val qrPairingTitle: String,
    val generateQr: String,
    val scanQr: String,
    val enterPinFallback: String,
    val connectedDevicesTitle: String,
    val trustedDevice: String,
    val disconnect: String,
    val browserReceiverTitle: String,
    val startBrowserServer: String,
    val stopBrowserServer: String,
    val browserServerRunning: String,
    val browserServerStopped: String,
    val historyTitle: String,
    val profilesTitle: String,
    val duplicate: String,
    val resetDefaults: String,
    val exportJson: String,
    val importJson: String,
    val settingsTitle: String,
    val languageSetting: String,
    val powerModeSetting: String,
    val sensitivitySetting: String,
    val cooldownSetting: String,
    val scrollSensitivitySetting: String,
    val pointerSpeedSetting: String,
    val diagnosticsTitle: String,
    val aboutTitle: String,
    val noItemsYet: String,
    val cameraPermissionDeniedErr: String,
    val storageInsufficientErr: String,
    val verificationFailedErr: String,
    val pairingExpiredErr: String,
    val permMicTitle: String,
    val permMicDesc: String,
    val micPermissionDeniedErr: String,
    val permBatteryTitle: String,
    val permBatteryDesc: String,
    val linoTitle: String,
    val linoSubtitle: String,
    val linoWakeWordLabel: String,
    val linoBackgroundListening: String,
    val linoTalkNow: String,
    val linoDisable: String,
    val linoEnable: String,
    val linoCommandHint: String,
    val linoSendCommand: String,
    val linoVoiceHistoryTab: String,
    val linoConfirmTitle: String,
    val linoTtsReplies: String,
    val linoConfirmSensitive: String,
    val linoResumeOnBoot: String,
    val linoConfidenceLabel: String,
    val linoPrivacyNote: String,
    val linoDisableListeningToggle: String,
    val linoBatteryOptimized: String,
    val linoBatteryUnrestricted: String,
    val themeModeSetting: String,
    val linoVoiceStyleSetting: String,
    val linoTtsRateLabel: String,
    val linoTtsPitchLabel: String,
    val previewVoice: String,
    val routinesTitle: String,
    val createRoutine: String,
    val runNow: String,
    val privacyCenterTitle: String,
    val wipeAllLocalData: String,
    val companionRelayTitle: String,
    val connectRelay: String,
    val sendNote: String,
    val startLinoBtn: String,
    val changeVoiceBtn: String,
    val customizeGesturesBtn: String,
    val modelDownloadingTitle: String,
    val modelVerifyingTitle: String,
    val modelFailedTitle: String,
    val runSelfTests: String
) {
    fun themeModeLabel(mode: AppThemeMode): String = when (language) {
        AppLanguage.ENGLISH -> when (mode) {
            AppThemeMode.SYSTEM -> "System"
            AppThemeMode.DARK -> "Dark"
            AppThemeMode.LIGHT -> "Light"
        }
        AppLanguage.ARABIC -> when (mode) {
            AppThemeMode.SYSTEM -> "تلقائي"
            AppThemeMode.DARK -> "داكن"
            AppThemeMode.LIGHT -> "فاتح"
        }
    }

    fun voiceStyleLabel(style: LinoVoiceStyle): String = when (language) {
        AppLanguage.ENGLISH -> when (style) {
            LinoVoiceStyle.SYSTEM_DEFAULT -> "Default"
            LinoVoiceStyle.FRIENDLY_MALE -> "Friendly Male"
            LinoVoiceStyle.PROFESSIONAL_MALE -> "Pro Male"
            LinoVoiceStyle.NATURAL_FEMALE -> "Natural Female"
            LinoVoiceStyle.FRIENDLY_FEMALE -> "Warm Female"
        }
        AppLanguage.ARABIC -> when (style) {
            LinoVoiceStyle.SYSTEM_DEFAULT -> "افتراضي"
            LinoVoiceStyle.FRIENDLY_MALE -> "رجالي ودود"
            LinoVoiceStyle.PROFESSIONAL_MALE -> "رجالي رسمي"
            LinoVoiceStyle.NATURAL_FEMALE -> "نسائي طبيعي"
            LinoVoiceStyle.FRIENDLY_FEMALE -> "نسائي دافئ"
        }
    }
    fun linoStateLabel(state: LinoState): String = when (language) {
        AppLanguage.ENGLISH -> when (state) {
            LinoState.STANDBY -> "Standby"
            LinoState.WAKE_LISTENING -> "Wake Listening"
            LinoState.COMMAND_LISTENING -> "Listening..."
            LinoState.PROCESSING -> "Processing"
            LinoState.SPEAKING -> "Speaking"
            LinoState.AWAITING_CONFIRMATION -> "Confirm Action"
            LinoState.PAUSED -> "Paused"
            LinoState.ERROR -> "Attention"
        }
        AppLanguage.ARABIC -> when (state) {
            LinoState.STANDBY -> "في الانتظار"
            LinoState.WAKE_LISTENING -> "استماع لكلمة التنبيه"
            LinoState.COMMAND_LISTENING -> "يستمع للأمر..."
            LinoState.PROCESSING -> "جاري المعالجة"
            LinoState.SPEAKING -> "يتحدث"
            LinoState.AWAITING_CONFIRMATION -> "بانتظار التأكيد"
            LinoState.PAUSED -> "متوقف مؤقتاً"
            LinoState.ERROR -> "تنبيه"
        }
    }
    fun gestureLabel(g: GestureType): String = when (language) {
        AppLanguage.ENGLISH -> when (g) {
            GestureType.NONE -> "None"
            GestureType.OPEN_PALM -> "Open Palm"
            GestureType.CLOSED_FIST -> "Closed Fist"
            GestureType.PINCH -> "Pinch"
            GestureType.TWO_FINGER -> "Two-Finger"
            GestureType.THREE_FINGER -> "Three-Finger"
            GestureType.SWIPE_LEFT -> "Swipe Left"
            GestureType.SWIPE_RIGHT -> "Swipe Right"
            GestureType.SWIPE_UP -> "Swipe Up"
            GestureType.SWIPE_DOWN -> "Swipe Down"
            GestureType.AIR_PRESS -> "Air Press"
            GestureType.GRAB -> "Grab"
            GestureType.RELEASE -> "Release"
            GestureType.HOLD -> "Hold"
            GestureType.MOVE -> "Move"
            GestureType.GRABSHOT_SEQUENCE -> "Grabshot (Palm → Fist)"
            GestureType.AIR_TRANSFER_SEQUENCE -> "Air Transfer (Palm → Fist → Move → Palm)"
        }
        AppLanguage.ARABIC -> when (g) {
            GestureType.NONE -> "لا يوجد"
            GestureType.OPEN_PALM -> "كف مفتوح"
            GestureType.CLOSED_FIST -> "قبضة مغلقة"
            GestureType.PINCH -> "قرصة (إبهام وسبابة)"
            GestureType.TWO_FINGER -> "إصبعان"
            GestureType.THREE_FINGER -> "ثلاثة أصابع"
            GestureType.SWIPE_LEFT -> "سحب لليسار"
            GestureType.SWIPE_RIGHT -> "سحب لليمين"
            GestureType.SWIPE_UP -> "سحب للأعلى"
            GestureType.SWIPE_DOWN -> "سحب للأسفل"
            GestureType.AIR_PRESS -> "ضغط هوائي"
            GestureType.GRAB -> "التقاط (قبض)"
            GestureType.RELEASE -> "إفلات (فتح)"
            GestureType.HOLD -> "تثبيت"
            GestureType.MOVE -> "تحريك"
            GestureType.GRABSHOT_SEQUENCE -> "لقطة قبضة (كف ← قبضة)"
            GestureType.AIR_TRANSFER_SEQUENCE -> "نقل هوائي (كف ← قبضة ← تحريك ← كف)"
        }
    }

    fun actionLabel(a: AirActionType): String = when (language) {
        AppLanguage.ENGLISH -> when (a) {
            AirActionType.NONE -> "None"
            AirActionType.MEDIA_PLAY -> "Media Play"
            AirActionType.MEDIA_PAUSE -> "Media Pause"
            AirActionType.MEDIA_TOGGLE_PLAY_PAUSE -> "Toggle Play / Pause"
            AirActionType.MEDIA_NEXT_TRACK -> "Next Track"
            AirActionType.MEDIA_PREVIOUS_TRACK -> "Previous Track"
            AirActionType.MEDIA_VOLUME_UP -> "Volume Up"
            AirActionType.MEDIA_VOLUME_DOWN -> "Volume Down"
            AirActionType.NAV_BACK -> "In-App Back"
            AirActionType.NAV_SCROLL_UP -> "Air Scroll Up"
            AirActionType.NAV_SCROLL_DOWN -> "Air Scroll Down"
            AirActionType.NAV_SCROLL_LEFT -> "Air Scroll Left"
            AirActionType.NAV_SCROLL_RIGHT -> "Air Scroll Right"
            AirActionType.NAV_NEXT_PAGE -> "Next Page"
            AirActionType.NAV_PREVIOUS_PAGE -> "Previous Page"
            AirActionType.SCREEN_START_CAPTURE -> "Start Screenshot Workflow"
            AirActionType.SCREEN_PREVIEW -> "Open Screenshot Preview"
            AirActionType.SCREEN_SAVE_LATEST -> "Save Latest Screenshot"
            AirActionType.SCREEN_SHARE_LATEST -> "Share Latest Screenshot"
            AirActionType.SCREEN_CANCEL_CAPTURE -> "Cancel Capture"
            AirActionType.TRANSFER_GRAB_CONTENT -> "Grab Selected Content"
            AirActionType.TRANSFER_SELECT_RECEIVER -> "Select Receiver"
            AirActionType.TRANSFER_START -> "Start Secure Transfer"
            AirActionType.TRANSFER_PAUSE -> "Pause Transfer"
            AirActionType.TRANSFER_RESUME -> "Resume Transfer"
            AirActionType.TRANSFER_CANCEL -> "Cancel Transfer"
            AirActionType.POINTER_MOVE -> "Move Air Pointer"
            AirActionType.POINTER_CLICK -> "Air Pointer Click"
            AirActionType.POINTER_LONG_PRESS -> "Air Pointer Long Press"
            AirActionType.POINTER_DRAG_DROP -> "Air Pointer Drag & Drop"
            AirActionType.CUSTOM_LAUNCH_APP -> "Launch Selected App"
            AirActionType.CUSTOM_INTERNAL_COMMAND -> "Run Internal Command"
            AirActionType.CUSTOM_MULTI_SEQUENCE -> "Run Multi-Action Sequence"
        }
        AppLanguage.ARABIC -> when (a) {
            AirActionType.NONE -> "بدون إجراء"
            AirActionType.MEDIA_PLAY -> "تشغيل الوسائط"
            AirActionType.MEDIA_PAUSE -> "إيقاف الوسائط"
            AirActionType.MEDIA_TOGGLE_PLAY_PAUSE -> "تبديل التشغيل / الإيقاف"
            AirActionType.MEDIA_NEXT_TRACK -> "المقطع التالي"
            AirActionType.MEDIA_PREVIOUS_TRACK -> "المقطع السابق"
            AirActionType.MEDIA_VOLUME_UP -> "رفع الصوت"
            AirActionType.MEDIA_VOLUME_DOWN -> "خفض الصوت"
            AirActionType.NAV_BACK -> "رجوع داخل التطبيق"
            AirActionType.NAV_SCROLL_UP -> "تمرير للأعلى"
            AirActionType.NAV_SCROLL_DOWN -> "تمرير للأسفل"
            AirActionType.NAV_SCROLL_LEFT -> "تمرير لليسار"
            AirActionType.NAV_SCROLL_RIGHT -> "تمرير لليمين"
            AirActionType.NAV_NEXT_PAGE -> "الصفحة التالية"
            AirActionType.NAV_PREVIOUS_PAGE -> "الصفحة السابقة"
            AirActionType.SCREEN_START_CAPTURE -> "بدء لقطة الشاشة"
            AirActionType.SCREEN_PREVIEW -> "معاينة اللقطة"
            AirActionType.SCREEN_SAVE_LATEST -> "حفظ أحدث لقطة"
            AirActionType.SCREEN_SHARE_LATEST -> "مشاركة أحدث لقطة"
            AirActionType.SCREEN_CANCEL_CAPTURE -> "إلغاء الالتقاط"
            AirActionType.TRANSFER_GRAB_CONTENT -> "التقاط المحتوى للنقل"
            AirActionType.TRANSFER_SELECT_RECEIVER -> "اختيار المستلم"
            AirActionType.TRANSFER_START -> "بدء النقل الآمن"
            AirActionType.TRANSFER_PAUSE -> "إيقاف النقل مؤقتاً"
            AirActionType.TRANSFER_RESUME -> "استئناف النقل"
            AirActionType.TRANSFER_CANCEL -> "إلغاء النقل"
            AirActionType.POINTER_MOVE -> "تحريك المؤشر الهوائي"
            AirActionType.POINTER_CLICK -> "نقر بالمؤشر الهوائي"
            AirActionType.POINTER_LONG_PRESS -> "ضغط مطول بالمؤشر"
            AirActionType.POINTER_DRAG_DROP -> "سحب وإفلات بالمؤشر"
            AirActionType.CUSTOM_LAUNCH_APP -> "فتح تطبيق محدد"
            AirActionType.CUSTOM_INTERNAL_COMMAND -> "تنفيذ أمر داخلي"
            AirActionType.CUSTOM_MULTI_SEQUENCE -> "تشغيل تسلسل إجراءات"
        }
    }

    fun categoryLabel(c: ActionCategory): String = when (language) {
        AppLanguage.ENGLISH -> c.name.lowercase().replaceFirstChar { it.uppercase() }
        AppLanguage.ARABIC -> when (c) {
            ActionCategory.MEDIA -> "الوسائط"
            ActionCategory.NAVIGATION -> "التنقل"
            ActionCategory.SCREENSHOT -> "لقطة الشاشة"
            ActionCategory.TRANSFER -> "النقل"
            ActionCategory.POINTER -> "المؤشر"
            ActionCategory.CUSTOM -> "مخصص"
        }
    }

    fun lifecycleLabel(s: GestureLifecycleState): String = when (language) {
        AppLanguage.ENGLISH -> s.name
        AppLanguage.ARABIC -> when (s) {
            GestureLifecycleState.IDLE -> "خامل"
            GestureLifecycleState.BEGINNING -> "بدء الإيماءة"
            GestureLifecycleState.HELD -> "تثبيت مستمر"
            GestureLifecycleState.CHANGING -> "تغيّر الإيماءة"
            GestureLifecycleState.ENDED -> "انتهاء"
            GestureLifecycleState.LOST -> "فُقدت اليد"
        }
    }

    fun transferStatusLabel(s: TransferStatus): String = when (language) {
        AppLanguage.ENGLISH -> when (s) {
            TransferStatus.QUEUED -> "Queued"
            TransferStatus.AWAITING_APPROVAL -> "Awaiting Consent"
            TransferStatus.TRANSFERRING -> "Transferring"
            TransferStatus.PAUSED -> "Paused"
            TransferStatus.VERIFYING -> "Verifying SHA-256"
            TransferStatus.COMPLETED -> "Verified & Completed"
            TransferStatus.FAILED -> "Failed"
            TransferStatus.CANCELED -> "Canceled"
        }
        AppLanguage.ARABIC -> when (s) {
            TransferStatus.QUEUED -> "في الانتظار"
            TransferStatus.AWAITING_APPROVAL -> "بانتظار الموافقة"
            TransferStatus.TRANSFERRING -> "جاري النقل"
            TransferStatus.PAUSED -> "متوقف مؤقتاً"
            TransferStatus.VERIFYING -> "التحقق من SHA-256"
            TransferStatus.COMPLETED -> "مكتمل ومُتحقق منه"
            TransferStatus.FAILED -> "فشل"
            TransferStatus.CANCELED -> "ملغى"
        }
    }

    fun channelLabel(c: TransportChannel): String = when (language) {
        AppLanguage.ENGLISH -> when (c) {
            TransportChannel.LAN_TCP -> "LAN Encrypted TCP"
            TransportChannel.BROWSER_HTTP -> "Browser Receiver (HTTP)"
            TransportChannel.WIFI_DIRECT -> "Wi-Fi Direct P2P"
            TransportChannel.BLUETOOTH -> "Bluetooth (Low Speed)"
            TransportChannel.WEBRTC_RELAY -> "WebRTC / Companion Relay"
        }
        AppLanguage.ARABIC -> when (c) {
            TransportChannel.LAN_TCP -> "شبكة محلية مشفرة TCP"
            TransportChannel.BROWSER_HTTP -> "مستقبل المتصفح (HTTP)"
            TransportChannel.WIFI_DIRECT -> "Wi-Fi Direct مباشر"
            TransportChannel.BLUETOOTH -> "بلوتوث (سرعة منخفضة)"
            TransportChannel.WEBRTC_RELAY -> "WebRTC / خادم التوجيه"
        }
    }

    fun capabilityLevelLabel(l: CapabilityLevel): String = when (language) {
        AppLanguage.ENGLISH -> when (l) {
            CapabilityLevel.SUPPORTED -> "Supported"
            CapabilityLevel.PARTIALLY_SUPPORTED -> "Partial"
            CapabilityLevel.UNAVAILABLE -> "Unavailable"
        }
        AppLanguage.ARABIC -> when (l) {
            CapabilityLevel.SUPPORTED -> "مدعوم"
            CapabilityLevel.PARTIALLY_SUPPORTED -> "مدعوم جزئياً"
            CapabilityLevel.UNAVAILABLE -> "غير متاح"
        }
    }

    fun honestyStatusLabel(s: FeatureHonestyStatus): String = when (language) {
        AppLanguage.ENGLISH -> when (s) {
            FeatureHonestyStatus.IMPLEMENTED_AND_TESTED -> "Implemented & Tested"
            FeatureHonestyStatus.IMPLEMENTED_PHYSICAL_DEVICE_TEST_REQUIRED -> "Implemented — Physical Device Test Required"
            FeatureHonestyStatus.IMPLEMENTED_WITH_PLATFORM_LIMITATIONS -> "Implemented with Platform Limitations"
            FeatureHonestyStatus.NOT_SUPPORTED_BY_AVAILABLE_PLATFORM -> "Not Supported by Platform"
            FeatureHonestyStatus.NOT_IMPLEMENTED -> "Not Implemented"
        }
        AppLanguage.ARABIC -> when (s) {
            FeatureHonestyStatus.IMPLEMENTED_AND_TESTED -> "مُنفذ ومُختبر"
            FeatureHonestyStatus.IMPLEMENTED_PHYSICAL_DEVICE_TEST_REQUIRED -> "مُنفذ — يتطلب اختبار جهاز حقيقي"
            FeatureHonestyStatus.IMPLEMENTED_WITH_PLATFORM_LIMITATIONS -> "مُنفذ مع قيود النظام"
            FeatureHonestyStatus.NOT_SUPPORTED_BY_AVAILABLE_PLATFORM -> "غير مدعوم من النظام"
            FeatureHonestyStatus.NOT_IMPLEMENTED -> "غير مُنفذ"
        }
    }
}

val EnglishStrings = AppStrings(
    language = AppLanguage.ENGLISH,
    appBrand = "AIRLINK X",
    tagline = "Air Gesture Engine & Universal Encrypted Transfer",
    navDashboard = "Dashboard",
    navStudio = "Studio",
    navControl = "Control",
    navScreen = "Screen",
    navTransfer = "Transfer",
    navConnect = "Connect",
    navMore = "More",
    onboardingTitle1 = "Real-Time Air Vision",
    onboardingBody1 = "21-point hand landmark tracking via CameraX & MediaPipe with temporal confirmation, smoothing, and zero fake frames.",
    onboardingTitle2 = "Huawei-Style Gesture Workflows",
    onboardingBody2 = "Dedicated Huawei Gesture Experience profile for Grabshot, Air Scroll, Air Press, and Air Transfer sequences using lawful Android APIs.",
    onboardingTitle3 = "Universal Encrypted Transfer",
    onboardingBody3 = "Chunked SHA-256 verified file transfer across LAN, Wi-Fi Direct, Bluetooth, or any browser without installing an app on the receiver.",
    btnContinue = "Continue",
    btnSkip = "Skip",
    btnGetStarted = "Enter AirLink X",
    permissionsTitle = "Permissions & System Access",
    permissionsSubtitle = "Camera runs only when you activate Air Vision or QR Scan. Every system authorization is explicit.",
    permCameraTitle = "Camera",
    permCameraDesc = "Required for live hand landmark tracking and QR code pairing.",
    permWifiTitle = "Nearby Wi-Fi Devices",
    permWifiDesc = "Required for LAN/NSD discovery and Wi-Fi Direct peer connection without location tracking.",
    permBluetoothTitle = "Bluetooth",
    permBluetoothDesc = "Used for nearby discovery and small metadata/file transfer where supported.",
    permNotifTitle = "Notifications",
    permNotifDesc = "Displays mandatory foreground service status during screen capture and file transfers.",
    permAccessTitle = "Optional Accessibility Service",
    permAccessDesc = "Enables Air Scroll and Air Pointer tap/swipe outside AirLink X where Android permits. Never reads screen content.",
    permMediaProjTitle = "Screen Capture Authorization",
    permMediaProjDesc = "Requested transparently via Android system dialog only when you trigger Grabshot or Screen Recording.",
    granted = "Granted",
    denied = "Not Granted",
    optional = "Optional",
    grantPermission = "Grant",
    openSettings = "Open System Settings",
    airVisionStatus = "AIR VISION Engine",
    cameraActive = "Camera Active",
    cameraStandby = "Camera Standby",
    startAirVision = "Enable Air Vision",
    stopAirVision = "Stop Camera",
    downloadModel = "Download Hand Model (~7.5 MB)",
    modelMissingTitle = "Hand Landmarker Model Required",
    modelMissingDesc = "MediaPipe hand_landmarker.task is not yet in assets or local storage. Download from official Google MediaPipe storage or place in app/src/main/assets/.",
    connectionStatus = "AIR CONNECT",
    gestureStatus = "Gesture Recognition",
    transferActivity = "AIR TRANSFER Queue",
    recentActions = "Recent Air Actions",
    quickControls = "Quick Controls",
    deviceCapabilities = "Hardware & Platform Readiness",
    huaweiModeBanner = "HUAWEI GESTURE EXPERIENCE Profile Active",
    huaweiBoundaryNote = "Uses AirLink X independent encrypted protocol and public Android APIs (not Huawei proprietary OS protocol).",
    studioTitle = "Live Gesture Studio",
    diagnosticOverlay = "Diagnostic Overlay",
    fpsLabel = "FPS",
    latencyLabel = "Latency",
    confidenceLabel = "Confidence",
    trackingStateLabel = "State",
    handednessLabel = "Hand",
    sequenceLabel = "Sequence",
    gestureConfigTitle = "Gesture Configuration",
    airControlTitle = "Air Control & Virtual Pointer",
    airPointerActive = "Air Pointer Active",
    pinchToClickHint = "Move palm to steer cursor • Pinch to click • Pinch & hold to drag",
    scrollTestFeedTitle = "Air Scroll Target Workspace",
    mediaDeckTitle = "Media Deck Control",
    screenshotWorkspaceTitle = "Air Screen Workspace",
    captureScreenshot = "Capture Screen",
    startRecording = "Start Recording",
    stopRecording = "Stop Recording",
    recordingActive = "Recording Active",
    crop = "Crop",
    rotate = "Rotate 90°",
    annotate = "Annotate",
    save = "Save",
    share = "Share",
    delete = "Delete",
    cancel = "Cancel",
    fileManagerTitle = "File Manager & Picker",
    pickFiles = "Pick Files (SAF)",
    pickFolder = "Pick Folder",
    sendSelected = "Send Selected",
    grabForTransfer = "Stage for Air Transfer",
    transferCenterTitle = "Air Transfer Center",
    incomingApprovalTitle = "Incoming Transfer Request",
    approve = "Approve",
    reject = "Reject",
    pause = "Pause",
    resume = "Resume",
    retry = "Retry",
    deviceDiscoveryTitle = "Device Discovery",
    scanLan = "Scan LAN (NSD)",
    scanWifiDirect = "Scan Wi-Fi Direct",
    scanBluetooth = "Scan Bluetooth",
    manualConnect = "Manual IP Connect",
    qrPairingTitle = "QR Pairing",
    generateQr = "Generate Pairing QR",
    scanQr = "Scan Receiver QR",
    enterPinFallback = "Manual PIN / IP Fallback",
    connectedDevicesTitle = "Connected & Paired Devices",
    trustedDevice = "Trusted Auto-Accept",
    disconnect = "Disconnect",
    browserReceiverTitle = "Universal Browser Receiver",
    startBrowserServer = "Start Browser Receiver",
    stopBrowserServer = "Stop Server",
    browserServerRunning = "Browser Receiver Live",
    browserServerStopped = "Server Stopped",
    historyTitle = "Activity & Transfer History",
    profilesTitle = "Gesture Profiles",
    duplicate = "Duplicate",
    resetDefaults = "Reset Defaults",
    exportJson = "Export JSON",
    importJson = "Import JSON",
    settingsTitle = "Settings",
    languageSetting = "Language / اللغة",
    powerModeSetting = "Thermal & Power Mode",
    sensitivitySetting = "Gesture Sensitivity",
    cooldownSetting = "Detection Cooldown (ms)",
    scrollSensitivitySetting = "Air Scroll Sensitivity",
    pointerSpeedSetting = "Air Pointer Speed",
    diagnosticsTitle = "Device Diagnostics & Honesty Matrix",
    aboutTitle = "About AirLink X",
    noItemsYet = "No records yet.",
    cameraPermissionDeniedErr = "Camera permission denied. Enable Camera access to run Air Vision or QR Scanner.",
    storageInsufficientErr = "Insufficient storage space available for this transfer.",
    verificationFailedErr = "SHA-256 integrity verification failed. Temporary file quarantined.",
    pairingExpiredErr = "Pairing session expired or locked after failed attempts. Generate a new QR.",
    permMicTitle = "Microphone (LINO Voice)",
    permMicDesc = "Required only when you tap Talk to LINO or enable opt-in wake-word listening. Audio is never uploaded or recorded continuously.",
    micPermissionDeniedErr = "Microphone permission is required for voice listening. You can still type commands to LINO anytime.",
    permBatteryTitle = "Battery Optimization Exemption",
    permBatteryDesc = "Helps Android keep opt-in LINO foreground listening reliable without aggressive background termination.",
    linoTitle = "LINO Voice & Air Assistant",
    linoSubtitle = "Bilingual Arabic & English voice + gesture unified control",
    linoWakeWordLabel = "Wake Word",
    linoBackgroundListening = "Always-Ready Wake Listening (Opt-In)",
    linoTalkNow = "Talk to LINO",
    linoDisable = "Disable",
    linoEnable = "Enable Listening",
    linoCommandHint = "Type or speak: \"Turn Wi-Fi on\", \"افتح الكاميرا\", \"ارسلها للتابلت\"...",
    linoSendCommand = "Run",
    linoVoiceHistoryTab = "LINO Voice",
    linoConfirmTitle = "LINO Confirmation Required",
    linoTtsReplies = "Spoken Voice Replies (TTS)",
    linoConfirmSensitive = "Confirm Sensitive Actions (Transfer / Lock / Wi-Fi)",
    linoResumeOnBoot = "Prompt to Resume LINO After Reboot",
    linoConfidenceLabel = "Voice NLU Confidence Threshold",
    linoPrivacyNote = "On-device processing preferred. Microphone indicator stays visible; no background audio is stored.",
    linoDisableListeningToggle = "Listening Master Switch",
    linoBatteryOptimized = "Battery Optimized (May Pause)",
    linoBatteryUnrestricted = "Unrestricted",
    themeModeSetting = "Appearance / Theme",
    linoVoiceStyleSetting = "LINO Voice Persona & Tone",
    linoTtsRateLabel = "Voice Speed",
    linoTtsPitchLabel = "Voice Pitch",
    previewVoice = "Preview Voice",
    routinesTitle = "Smart Automation Routines",
    createRoutine = "Save Routine",
    runNow = "Run Now",
    privacyCenterTitle = "Privacy & Security Center",
    wipeAllLocalData = "Wipe All Local Logs & History",
    companionRelayTitle = "Companion WebSocket Relay",
    connectRelay = "Join Room",
    sendNote = "Send Note",
    startLinoBtn = "START LINO",
    changeVoiceBtn = "Change Voice",
    customizeGesturesBtn = "Customize Gestures",
    modelDownloadingTitle = "Downloading Hand Landmarker Model...",
    modelVerifyingTitle = "Verifying MediaPipe .task Bundle...",
    modelFailedTitle = "Hand Landmarker Model Failed",
    runSelfTests = "Run System Self-Tests"
)

val ArabicStrings = AppStrings(
    language = AppLanguage.ARABIC,
    appBrand = "AIRLINK X",
    tagline = "محرك الإيماءات الهوائية والنقل المشفر الشامل",
    navDashboard = "الرئيسية",
    navStudio = "الاستوديو",
    navControl = "التحكم",
    navScreen = "الشاشة",
    navTransfer = "النقل",
    navConnect = "الاتصال",
    navMore = "المزيد",
    onboardingTitle1 = "رؤية هوائية فورية",
    onboardingBody1 = "تتبع ٢١ نقطة لليد عبر CameraX و MediaPipe مع تأكيد متعدد الإطارات وتنعيم الحركة دون أي محاكاة وهمية.",
    onboardingTitle2 = "إيماءات متوافقة مع تجربة هواوي",
    onboardingBody2 = "ملف تجربة هواوي المخصص لالتقاط القبضة والتمرير الهوائي والضغط الهوائي وتسلسل النقل عبر واجهات أندرويد الرسمية.",
    onboardingTitle3 = "نقل مشفر شامل لكل الأجهزة",
    onboardingBody3 = "نقل مجزأ مع تحقق SHA-256 عبر الشبكة المحلية أو Wi-Fi Direct أو البلوتوث أو عبر أي متصفح دون تثبيت تطبيق على المستلم.",
    btnContinue = "متابعة",
    btnSkip = "تخطي",
    btnGetStarted = "ابدأ استخدام AirLink X",
    permissionsTitle = "الأذونات وصلاحيات النظام",
    permissionsSubtitle = "تعمل الكاميرا فقط عند تفعيل الرؤية الهوائية أو مسح QR، وتُطلب جميع الصلاحيات بشفافية تامة.",
    permCameraTitle = "الكاميرا",
    permCameraDesc = "مطلوبة لتتبع نقاط اليد الفوري ومسح رموز QR للإقران.",
    permWifiTitle = "الأجهزة القريبة عبر Wi-Fi",
    permWifiDesc = "مطلوبة لاكتشاف الأجهزة على الشبكة المحلية و Wi-Fi Direct دون تتبع الموقع.",
    permBluetoothTitle = "البلوتوث",
    permBluetoothDesc = "يُستخدم لاكتشاف الأجهزة القريبة ونقل الملفات الصغيرة عند دعم الجهاز.",
    permNotifTitle = "الإشعارات",
    permNotifDesc = "لعرض إشعار الخدمة الأمامية الإلزامي أثناء التقاط الشاشة ونقل الملفات.",
    permAccessTitle = "خدمة إمكانية الوصول (اختياري)",
    permAccessDesc = "تتيح التمرير والنقر الهوائي خارج التطبيق حيثما يسمح أندرويد. لا تقرأ محتوى الشاشة أبداً.",
    permMediaProjTitle = "إذن التقاط الشاشة",
    permMediaProjDesc = "يُطلب عبر نافذة النظام الرسمية فقط عند بدء لقطة القبضة أو تسجيل الشاشة.",
    granted = "ممنوح",
    denied = "غير ممنوح",
    optional = "اختياري",
    grantPermission = "منح الإذن",
    openSettings = "فتح إعدادات النظام",
    airVisionStatus = "محرك AIR VISION",
    cameraActive = "الكاميرا نشطة",
    cameraStandby = "الكاميرا متوقفة",
    startAirVision = "تفعيل الرؤية الهوائية",
    stopAirVision = "إيقاف الكاميرا",
    downloadModel = "تنزيل نموذج تتبع اليد (~7.5 MB)",
    modelMissingTitle = "نموذج تتبع اليد مطلوب",
    modelMissingDesc = "ملف hand_landmarker.task غير موجود بعد. نزّله من خادم MediaPipe الرسمي أو ضعه في app/src/main/assets/.",
    connectionStatus = "اتصال AIR CONNECT",
    gestureStatus = "التعرف على الإيماءات",
    transferActivity = "قائمة AIR TRANSFER",
    recentActions = "أحدث الإجراءات الهوائية",
    quickControls = "تحكم سريع",
    deviceCapabilities = "جاهزية العتاد والنظام",
    huaweiModeBanner = "ملف تجربة إيماءات هواوي مُفعّل",
    huaweiBoundaryNote = "يستخدم بروتوكول AirLink X المستقل المشفر وواجهات أندرويد العامة (وليس بروتوكول هواوي الاحتكاري).",
    studioTitle = "استوديو الإيماءات المباشر",
    diagnosticOverlay = "طبقة التشخيص",
    fpsLabel = "إطار/ث",
    latencyLabel = "الكمون",
    confidenceLabel = "الثقة",
    trackingStateLabel = "الحالة",
    handednessLabel = "اليد",
    sequenceLabel = "التسلسل",
    gestureConfigTitle = "تخصيص الإيماءات",
    airControlTitle = "التحكم الهوائي والمؤشر الافتراضي",
    airPointerActive = "المؤشر الهوائي نشط",
    pinchToClickHint = "حرّك الكف لتوجيه المؤشر • اقرص للنقر • اقرص وثبّت للسحب",
    scrollTestFeedTitle = "مساحة اختبار التمرير الهوائي",
    mediaDeckTitle = "لوحة التحكم بالوسائط",
    screenshotWorkspaceTitle = "مساحة عمل لقطات الشاشة",
    captureScreenshot = "التقاط الشاشة",
    startRecording = "بدء التسجيل",
    stopRecording = "إيقاف التسجيل",
    recordingActive = "التسجيل قيد التشغيل",
    crop = "قص",
    rotate = "تدوير 90°",
    annotate = "رسم توضيحي",
    save = "حفظ",
    share = "مشاركة",
    delete = "حذف",
    cancel = "إلغاء",
    fileManagerTitle = "مدير الملفات والاختيار",
    pickFiles = "اختيار ملفات (SAF)",
    pickFolder = "اختيار مجلد",
    sendSelected = "إرسال المحدد",
    grabForTransfer = "تجهيز للنقل الهوائي",
    transferCenterTitle = "مركز النقل السريع",
    incomingApprovalTitle = "طلب نقل وارد",
    approve = "موافقة",
    reject = "رفض",
    pause = "إيقاف مؤقت",
    resume = "استئناف",
    retry = "إعادة المحاولة",
    deviceDiscoveryTitle = "اكتشاف الأجهزة",
    scanLan = "بحث الشبكة المحلية",
    scanWifiDirect = "بحث Wi-Fi Direct",
    scanBluetooth = "بحث البلوتوث",
    manualConnect = "اتصال يدوي بالـ IP",
    qrPairingTitle = "الإقران عبر QR",
    generateQr = "توليد رمز QR للإقران",
    scanQr = "مسح رمز QR للمستلم",
    enterPinFallback = "إدخال PIN / IP يدوياً",
    connectedDevicesTitle = "الأجهزة المتصلة والمقترنة",
    trustedDevice = "جهاز موثوق (قبول تلقائي)",
    disconnect = "قطع الاتصال",
    browserReceiverTitle = "مستقبل المتصفح الشامل",
    startBrowserServer = "تشغيل مستقبل المتصفح",
    stopBrowserServer = "إيقاف الخادم",
    browserServerRunning = "مستقبل المتصفح يعمل",
    browserServerStopped = "الخادم متوقف",
    historyTitle = "سجل النقل والإجراءات",
    profilesTitle = "ملفات الإيماءات",
    duplicate = "تكرار",
    resetDefaults = "استعادة الافتراضي",
    exportJson = "تصدير JSON",
    importJson = "استيراد JSON",
    settingsTitle = "الإعدادات",
    languageSetting = "اللغة / Language",
    powerModeSetting = "وضع الطاقة والحرارة",
    sensitivitySetting = "حساسية الإيماءات",
    cooldownSetting = "فترة التهدئة (مللي ثانية)",
    scrollSensitivitySetting = "حساسية التمرير الهوائي",
    pointerSpeedSetting = "سرعة المؤشر الهوائي",
    diagnosticsTitle = "تشخيص الجهاز ومصفوفة الصدق",
    aboutTitle = "حول AirLink X",
    noItemsYet = "لا توجد سجلات بعد.",
    cameraPermissionDeniedErr = "تم رفض إذن الكاميرا. امنح الإذن لتشغيل الرؤية الهوائية أو مسح QR.",
    storageInsufficientErr = "المساحة التخزينية المتاحة غير كافية لهذا النقل.",
    verificationFailedErr = "فشل التحقق من سلامة SHA-256. تم عزل الملف المؤقت.",
    pairingExpiredErr = "انتهت صلاحية جلسة الإقران أو تم قفلها. أنشئ رمز QR جديداً.",
    permMicTitle = "الميكروفون (مساعد LINO الصوتي)",
    permMicDesc = "مطلوب فقط عند التحدث إلى LINO أو تفعيل الاستماع لكلمة التنبيه. لا يتم تسجيل أو رفع الصوت أبداً.",
    micPermissionDeniedErr = "إذن الميكروفون مطلوب للاستماع الصوتي. يمكنك دائماً كتابة الأوامر لـ LINO مباشرة.",
    permBatteryTitle = "استثناء تحسين البطارية",
    permBatteryDesc = "يساعد أندرويد على إبقاء خدمة LINO مستقرّة دون إيقافها تلقائياً في الخلفية.",
    linoTitle = "مساعد LINO الصوتي والتحكم الموحد",
    linoSubtitle = "تحكم ذكي موحد بالصوت (عربي / إنجليزي) والإيماءات الهوائية",
    linoWakeWordLabel = "كلمة التنبيه",
    linoBackgroundListening = "الاستماع المستمر لكلمة التنبيه (اختياري)",
    linoTalkNow = "تحدث إلى LINO",
    linoDisable = "تعطيل",
    linoEnable = "تفعيل الاستماع",
    linoCommandHint = "قل أو اكتب: \"افتح الكاميرا\"، \"ارفع الصوت\"، \"خذ لقطة شاشة\"...",
    linoSendCommand = "تنفيذ",
    linoVoiceHistoryTab = "أوامر LINO",
    linoConfirmTitle = "تأكيد إجراء LINO",
    linoTtsReplies = "الرد الصوتي الناطق (TTS)",
    linoConfirmSensitive = "تأكيد الإجراءات الحساسة (النقل / القفل / الواي فاي)",
    linoResumeOnBoot = "التنبيه لاستئناف LINO بعد إعادة التشغيل",
    linoConfidenceLabel = "حد الثقة لفهم الأوامر الصوتية",
    linoPrivacyNote = "تُفضّل المعالجة المحلية على الجهاز. مؤشر الميكروفون ظاهر دائماً ولا يتم حفظ أي تسجيلات.",
    linoDisableListeningToggle = "المفتاح الرئيسي للاستماع الصوتي",
    linoBatteryOptimized = "محسّن للبطارية (قد يتوقف)",
    linoBatteryUnrestricted = "غير مقيد",
    themeModeSetting = "المظهر / السمة",
    linoVoiceStyleSetting = "نبرة وشخصية صوت LINO",
    linoTtsRateLabel = "سرعة النطق",
    linoTtsPitchLabel = "طبقة الصوت",
    previewVoice = "معاينة الصوت",
    routinesTitle = "الروتينات الذكية والأتمتة",
    createRoutine = "حفظ الروتين",
    runNow = "تشغيل الآن",
    privacyCenterTitle = "مركز الخصوصية والأمان",
    wipeAllLocalData = "مسح كافة السجلات المحلية",
    companionRelayTitle = "خادم التوجيه Companion Relay",
    connectRelay = "انضمام للغرفة",
    sendNote = "إرسال رسالة",
    startLinoBtn = "بدء LINO",
    changeVoiceBtn = "تغيير الصوت",
    customizeGesturesBtn = "تخصيص الإيماءات",
    modelDownloadingTitle = "جاري تنزيل نموذج تتبع اليد...",
    modelVerifyingTitle = "جاري التحقق من ملف .task الرسمي...",
    modelFailedTitle = "تعذر تحميل نموذج تتبع اليد",
    runSelfTests = "تشغيل الفحص الذاتي للنظام"
)

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.ENGLISH -> EnglishStrings
    AppLanguage.ARABIC -> ArabicStrings
}

val LocalAppStrings = staticCompositionLocalOf { EnglishStrings }
