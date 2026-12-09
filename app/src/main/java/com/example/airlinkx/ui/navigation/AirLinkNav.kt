package com.example.airlinkx.ui.navigation

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.airlinkx.action.WorkspaceCommand
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.AppThemeMode
import com.example.airlinkx.core.domain.UserPreferencesState
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.core.i18n.stringsFor
import com.example.airlinkx.screen.ScreenshotEditor
import com.example.airlinkx.ui.components.GlassCard
import com.example.airlinkx.ui.components.SectionHeader
import com.example.airlinkx.ui.components.formatBytes
import com.example.airlinkx.ui.screens.AboutScreen
import com.example.airlinkx.ui.screens.AirControlScreen
import com.example.airlinkx.ui.screens.BrowserReceiverSetupScreen
import com.example.airlinkx.ui.screens.ConnectedDevicesScreen
import com.example.airlinkx.ui.screens.DashboardScreen
import com.example.airlinkx.ui.screens.DeviceDiscoveryScreen
import com.example.airlinkx.ui.screens.DiagnosticsScreen
import com.example.airlinkx.ui.screens.FileManagerScreen
import com.example.airlinkx.ui.screens.GestureConfigurationScreen
import com.example.airlinkx.ui.screens.HistoryScreen
import com.example.airlinkx.ui.screens.LiveGestureStudioScreen
import com.example.airlinkx.ui.screens.OnboardingScreen
import com.example.airlinkx.ui.screens.PermissionsSetupScreen
import com.example.airlinkx.ui.screens.PrivacySecurityScreen
import com.example.airlinkx.ui.screens.ProfilesScreen
import com.example.airlinkx.ui.screens.QrPairingScreen
import com.example.airlinkx.ui.screens.ScreenshotWorkspaceScreen
import com.example.airlinkx.ui.screens.SettingsScreen
import com.example.airlinkx.ui.screens.SmartRoutinesScreen
import com.example.airlinkx.ui.screens.TransferCenterScreen
import com.example.airlinkx.ui.viewmodel.MainViewModel
import com.example.airlinkx.ui.viewmodel.ScreenCaptureIntentRequest
import com.example.airlinkx.vision.HandLandmarkerModelManager
import com.example.ui.theme.AirLinkXTheme
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Navy950
import kotlinx.serialization.Serializable

sealed interface AirRoute {
    @Serializable data object Onboarding : AirRoute
    @Serializable data object Permissions : AirRoute
    @Serializable data object Dashboard : AirRoute
    @Serializable data object Studio : AirRoute
    @Serializable data object GestureConfig : AirRoute
    @Serializable data object AirControl : AirRoute
    @Serializable data object ScreenWorkspace : AirRoute
    @Serializable data object FileManager : AirRoute
    @Serializable data object TransferCenter : AirRoute
    @Serializable data object DeviceDiscovery : AirRoute
    @Serializable data object QrPairing : AirRoute
    @Serializable data object ConnectedDevices : AirRoute
    @Serializable data object BrowserReceiver : AirRoute
    @Serializable data object SmartRoutines : AirRoute
    @Serializable data object PrivacyCenter : AirRoute
    @Serializable data object History : AirRoute
    @Serializable data object Profiles : AirRoute
    @Serializable data object Settings : AirRoute
    @Serializable data object Diagnostics : AirRoute
    @Serializable data object About : AirRoute
    @Serializable data object MoreHub : AirRoute
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AirLinkXRoot(
    viewModel: MainViewModel,
    widthSizeClass: WindowWidthSizeClass
) {
    // Only lightweight global chrome state is collected at the root so high-frequency
    // 30fps hand tracking, pointer updates, and LINO waveform ticks never recompose Scaffold/NavHost.
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val toastBanner by viewModel.toastBanner.collectAsStateWithLifecycle()
    val globalPendingConsent by viewModel.pendingIncomingConsent.collectAsStateWithLifecycle()

    val isArabic = prefs.language == AppLanguage.ARABIC
    val strings = remember(prefs.language) { stringsFor(prefs.language) }
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    val snackbarHostState = remember { SnackbarHostState() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var pendingForRecording by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCapabilities()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.onMediaProjectionResult(pendingForRecording, result.resultCode, result.data)
        } else {
            viewModel.showBanner("Screen capture permission declined by user.")
        }
    }

    LaunchedEffect(Unit) {
        viewModel.screenCaptureRequest.collect { req ->
            pendingForRecording = req is ScreenCaptureIntentRequest.ForRecording
            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
        }
    }

    LaunchedEffect(Unit) {
        viewModel.shareScreenshotRequests.collect { file ->
            runCatching {
                val shareIntent = ScreenshotEditor.createShareIntent(context, file, "image/png")
                context.startActivity(Intent.createChooser(shareIntent, strings.share).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { err ->
                viewModel.showBanner(err.message ?: "Unable to share screenshot")
            }
        }
    }

    LaunchedEffect(toastBanner) {
        toastBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val darkTheme = when (prefs.themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    AirLinkXTheme(darkTheme = darkTheme, isArabic = isArabic) {
        CompositionLocalProvider(
            LocalAppStrings provides strings,
            LocalLayoutDirection provides layoutDirection
        ) {
            val navController = rememberNavController()
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentDest = backStackEntry?.destination

            LaunchedEffect(Unit) {
                viewModel.workspaceCommands.collect { cmd ->
                    if (cmd is WorkspaceCommand.NavigateBack) {
                        navController.popBackStack()
                    }
                }
            }

            fun navigateRoute(key: String) {
                val target: AirRoute = when (key) {
                    "onboarding" -> AirRoute.Onboarding
                    "permissions" -> AirRoute.Permissions
                    "dashboard" -> AirRoute.Dashboard
                    "studio" -> AirRoute.Studio
                    "gesture_config" -> AirRoute.GestureConfig
                    "air_control" -> AirRoute.AirControl
                    "screen" -> AirRoute.ScreenWorkspace
                    "files" -> AirRoute.FileManager
                    "transfer" -> AirRoute.TransferCenter
                    "discovery" -> AirRoute.DeviceDiscovery
                    "qr_pairing" -> AirRoute.QrPairing
                    "connected" -> AirRoute.ConnectedDevices
                    "browser_receiver" -> AirRoute.BrowserReceiver
                    "routines" -> AirRoute.SmartRoutines
                    "privacy" -> AirRoute.PrivacyCenter
                    "history" -> AirRoute.History
                    "profiles" -> AirRoute.Profiles
                    "settings" -> AirRoute.Settings
                    "diagnostics" -> AirRoute.Diagnostics
                    "about" -> AirRoute.About
                    else -> AirRoute.MoreHub
                }
                navController.navigate(target) {
                    launchSingleTop = true
                }
            }

            LaunchedEffect(Unit) {
                viewModel.linoNavigationRequests.collect { routeKey ->
                    navigateRoute(routeKey)
                }
            }

            val topLevelItems = remember(strings) {
                listOf(
                    Triple(AirRoute.Dashboard, strings.navDashboard, Icons.Default.Dashboard),
                    Triple(AirRoute.Studio, strings.navStudio, Icons.Default.CameraAlt),
                    Triple(AirRoute.AirControl, strings.navControl, Icons.Default.Gesture),
                    Triple(AirRoute.TransferCenter, strings.navTransfer, Icons.Default.SwapHoriz),
                    Triple(AirRoute.MoreHub, strings.navMore, Icons.Default.Apps)
                )
            }

            val showChrome = currentDest?.hasRoute(AirRoute.Onboarding::class) != true
            val useRail = widthSizeClass != WindowWidthSizeClass.Compact

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    if (showChrome) {
                        val canPop = navController.previousBackStackEntry != null &&
                            topLevelItems.none { currentDest?.hasRoute(it.first::class) == true }
                        TopAppBar(
                            title = { Text(strings.appBrand, color = MaterialTheme.colorScheme.primary) },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                            navigationIcon = {
                                if (canPop) {
                                    IconButton(onClick = { navController.popBackStack() }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                    }
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = {
                                        viewModel.setThemeMode(
                                            if (darkTheme) AppThemeMode.LIGHT else AppThemeMode.DARK
                                        )
                                    },
                                    modifier = Modifier.testTag("topbar_theme_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (darkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = strings.themeModeSetting,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = { navigateRoute("settings") },
                                    modifier = Modifier.testTag("topbar_settings_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = strings.settingsTitle
                                    )
                                }
                            }
                        )
                    }
                },
                bottomBar = {
                    if (showChrome && !useRail) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            topLevelItems.forEach { (route, label, icon) ->
                                val selected = currentDest?.hasRoute(route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(route) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.testTag("nav_${label}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showChrome && useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            topLevelItems.forEach { (route, label, icon) ->
                                val selected = currentDest?.hasRoute(route::class) == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(route) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.testTag("rail_${label}")
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        NavHost(navController = navController, startDestination = AirRoute.Dashboard) {
                            composable<AirRoute.Onboarding> {
                                OnboardingScreen(
                                    currentLanguage = prefs.language,
                                    onSelectLanguage = viewModel::setLanguage,
                                    onFinish = {
                                        viewModel.completeOnboarding()
                                        navController.navigate(AirRoute.Permissions) {
                                            popUpTo(AirRoute.Onboarding) { inclusive = true }
                                        }
                                    }
                                )
                            }
                            composable<AirRoute.Permissions> {
                                PermissionsSetupScreen(
                                    onRefreshCapabilities = viewModel::refreshCapabilities,
                                    onContinueToDashboard = {
                                        navController.navigate(AirRoute.Dashboard) {
                                            popUpTo(AirRoute.Permissions) { inclusive = true }
                                        }
                                    },
                                    linoBackgroundEnabled = prefs.linoBackgroundEnabled,
                                    onToggleLinoBackground = viewModel::setLinoBackgroundEnabled,
                                    onOpenBatterySettings = viewModel::openBatteryOptimizationSettings
                                )
                            }
                            composable<AirRoute.Dashboard> {
                                DashboardRoute(viewModel = viewModel, prefs = prefs, onNavigate = ::navigateRoute)
                            }
                            composable<AirRoute.Studio> {
                                StudioRoute(
                                    viewModel = viewModel,
                                    showOverlay = prefs.showDiagnosticOverlay,
                                    onOpenConfig = { navigateRoute("gesture_config") }
                                )
                            }
                            composable<AirRoute.GestureConfig> {
                                val rules by viewModel.activeRules.collectAsStateWithLifecycle()
                                GestureConfigurationScreen(
                                    activeProfileId = prefs.activeProfileId,
                                    rules = rules,
                                    onSaveRule = viewModel::saveRule
                                )
                            }
                            composable<AirRoute.AirControl> {
                                AirControlRoute(viewModel = viewModel)
                            }
                            composable<AirRoute.ScreenWorkspace> {
                                val screenshots by viewModel.screenshots.collectAsStateWithLifecycle()
                                val isRecording by viewModel.isScreenRecording.collectAsStateWithLifecycle()
                                ScreenshotWorkspaceScreen(
                                    screenshots = screenshots,
                                    isRecording = isRecording,
                                    onCaptureScreenshot = viewModel::triggerScreenshotRequest,
                                    onToggleRecording = viewModel::triggerRecordingRequest,
                                    onRotate = viewModel::rotateScreenshot,
                                    onCropCenter = viewModel::cropScreenshotCenter,
                                    onAnnotate = viewModel::annotateScreenshot,
                                    onSaveToGallery = viewModel::saveScreenshotToGallery,
                                    onDelete = viewModel::deleteScreenshot,
                                    onStageForTransfer = { file ->
                                        viewModel.stageLocalFile(file, "image/png")
                                        navigateRoute("transfer")
                                    }
                                )
                            }
                            composable<AirRoute.FileManager> {
                                val stagedFiles by viewModel.stagedFiles.collectAsStateWithLifecycle()
                                val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
                                val selectedPeer by viewModel.selectedPeer.collectAsStateWithLifecycle()
                                FileManagerScreen(
                                    stagedFiles = stagedFiles,
                                    availableStorageBytes = capabilities.availableStorageBytes,
                                    selectedPeer = selectedPeer,
                                    onAddPickedUris = viewModel::addPickedUris,
                                    onRemoveStaged = viewModel::removeStagedFile,
                                    onSendAll = {
                                        viewModel.sendAllStagedFiles()
                                        navigateRoute("transfer")
                                    },
                                    onStageLocalFile = { f -> viewModel.stageLocalFile(f) }
                                )
                            }
                            composable<AirRoute.TransferCenter> {
                                val transfers by viewModel.transfers.collectAsStateWithLifecycle()
                                val pendingConsent by viewModel.pendingIncomingConsent.collectAsStateWithLifecycle()
                                TransferCenterScreen(
                                    transfers = transfers,
                                    pendingConsent = pendingConsent,
                                    onResolveConsent = viewModel::resolveIncomingConsent,
                                    onPause = viewModel::pauseTransfer,
                                    onResumeOrRetry = viewModel::retryOrResumeTransfer,
                                    onCancel = viewModel::cancelTransfer,
                                    onSendStaged = viewModel::sendAllStagedFiles
                                )
                            }
                            composable<AirRoute.DeviceDiscovery> {
                                val lanPeers by viewModel.discoveredLanPeers.collectAsStateWithLifecycle()
                                val wifiDirectPeers by viewModel.wifiDirectPeers.collectAsStateWithLifecycle()
                                val wifiDirectStatus by viewModel.wifiDirectStatus.collectAsStateWithLifecycle()
                                val bluetoothPeers by viewModel.bluetoothDevices.collectAsStateWithLifecycle()
                                val bluetoothStatus by viewModel.bluetoothStatus.collectAsStateWithLifecycle()
                                val selectedPeer by viewModel.selectedPeer.collectAsStateWithLifecycle()
                                DeviceDiscoveryScreen(
                                    lanPeers = lanPeers,
                                    wifiDirectPeers = wifiDirectPeers,
                                    wifiDirectStatus = wifiDirectStatus,
                                    bluetoothPeers = bluetoothPeers,
                                    bluetoothStatus = bluetoothStatus,
                                    selectedPeer = selectedPeer,
                                    onScanLan = viewModel::scanLanPeers,
                                    onScanWifiDirect = viewModel::scanWifiDirectPeers,
                                    onScanBluetooth = viewModel::scanBluetoothDevices,
                                    onSelectPeer = viewModel::selectPeer,
                                    onManualConnect = viewModel::connectManualPeer,
                                    onConnectWifiDirect = viewModel::connectWifiDirectPeer,
                                    onDisconnectWifiDirect = viewModel::disconnectWifiDirect
                                )
                            }
                            composable<AirRoute.QrPairing> {
                                val activeSession by viewModel.activePairingSession.collectAsStateWithLifecycle()
                                QrPairingScreen(
                                    activeSession = activeSession,
                                    onRefreshQr = viewModel::refreshPairingQr,
                                    onQrScanned = viewModel::applyQrScan,
                                    onManualPair = viewModel::connectManualPeer
                                )
                            }
                            composable<AirRoute.ConnectedDevices> {
                                val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()
                                val selectedPeer by viewModel.selectedPeer.collectAsStateWithLifecycle()
                                ConnectedDevicesScreen(
                                    pairedDevices = pairedDevices,
                                    selectedPeer = selectedPeer,
                                    onSelectPeer = viewModel::selectPeer,
                                    onToggleTrust = viewModel::setDeviceTrusted,
                                    onRemove = viewModel::removePairedDevice
                                )
                            }
                            composable<AirRoute.BrowserReceiver> {
                                val browserState by viewModel.browserServerState.collectAsStateWithLifecycle()
                                val relayState by viewModel.companionRelayState.collectAsStateWithLifecycle()
                                BrowserReceiverSetupScreen(
                                    serverState = browserState,
                                    onStartServer = viewModel::startBrowserReceiver,
                                    onStopServer = viewModel::stopBrowserReceiver,
                                    relayState = relayState,
                                    onConnectRelay = viewModel::connectCompanionRelay,
                                    onDisconnectRelay = viewModel::disconnectCompanionRelay,
                                    onSendRelayNote = viewModel::sendCompanionRelayNote
                                )
                            }
                            composable<AirRoute.SmartRoutines> {
                                val routines by viewModel.smartRoutines.collectAsStateWithLifecycle()
                                val pendingConfirm by viewModel.pendingRoutineConfirmation.collectAsStateWithLifecycle()
                                SmartRoutinesScreen(
                                    routines = routines,
                                    pendingConfirmation = pendingConfirm,
                                    onSaveRoutine = viewModel::saveSmartRoutine,
                                    onToggleRoutine = viewModel::toggleSmartRoutine,
                                    onDeleteRoutine = viewModel::deleteSmartRoutine,
                                    onRunNow = viewModel::runSmartRoutineNow,
                                    onResolveConfirmation = viewModel::resolveRoutineConfirmation,
                                    onUpdateRoutine = viewModel::updateSmartRoutine
                                )
                            }
                            composable<AirRoute.PrivacyCenter> {
                                val accessibilityEnabled by viewModel.accessibilityEnabled.collectAsStateWithLifecycle()
                                val voiceCommands by viewModel.voiceCommands.collectAsStateWithLifecycle()
                                val actionLogs by viewModel.actionLogs.collectAsStateWithLifecycle()
                                val transfers by viewModel.transfers.collectAsStateWithLifecycle()
                                val screenshots by viewModel.screenshots.collectAsStateWithLifecycle()
                                val modelState by viewModel.modelState.collectAsStateWithLifecycle()
                                PrivacySecurityScreen(
                                    accessibilityEnabled = accessibilityEnabled,
                                    voiceCount = voiceCommands.size,
                                    actionCount = actionLogs.size,
                                    transferCount = transfers.size,
                                    screenshotCount = screenshots.size,
                                    modelReady = modelState is HandLandmarkerModelManager.ModelState.Ready,
                                    onClearVoice = viewModel::clearVoiceHistory,
                                    onClearActions = viewModel::clearActionLogs,
                                    onClearTransfers = viewModel::clearTransferHistory,
                                    onClearAll = viewModel::clearAllLocalData,
                                    onDeleteHandModel = viewModel::deleteHandModel
                                )
                            }
                            composable<AirRoute.History> {
                                val transfers by viewModel.transfers.collectAsStateWithLifecycle()
                                val actionLogs by viewModel.actionLogs.collectAsStateWithLifecycle()
                                val voiceCommands by viewModel.voiceCommands.collectAsStateWithLifecycle()
                                HistoryScreen(transfers = transfers, actionLogs = actionLogs, voiceCommands = voiceCommands)
                            }
                            composable<AirRoute.Profiles> {
                                val profiles by viewModel.profiles.collectAsStateWithLifecycle()
                                ProfilesScreen(
                                    profiles = profiles,
                                    activeProfileId = prefs.activeProfileId,
                                    onSelectProfile = viewModel::setActiveProfile,
                                    onDuplicateProfile = viewModel::duplicateProfile,
                                    onResetProfile = viewModel::resetProfile,
                                    onExportJson = viewModel::exportActiveProfileJson,
                                    onImportJson = viewModel::importProfileJson
                                )
                            }
                            composable<AirRoute.Settings> {
                                val accessibilityEnabled by viewModel.accessibilityEnabled.collectAsStateWithLifecycle()
                                val linoState by viewModel.linoState.collectAsStateWithLifecycle()
                                SettingsScreen(
                                    prefs = prefs,
                                    accessibilityEnabled = accessibilityEnabled,
                                    onSetLanguage = viewModel::setLanguage,
                                    onSetPowerMode = viewModel::setPowerMode,
                                    onSetSensitivity = viewModel::setGestureSensitivity,
                                    onSetCooldown = viewModel::setGestureCooldown,
                                    onSetScrollSensitivity = viewModel::setScrollSensitivity,
                                    onSetPointerSpeed = viewModel::setPointerSpeed,
                                    onSetDiagnosticOverlay = viewModel::setDiagnosticOverlay,
                                    onSetShowAirPointer = viewModel::setShowAirPointer,
                                    onSetAutoAcceptTrusted = viewModel::setAutoAcceptTrusted,
                                    onSetLinoBackgroundEnabled = viewModel::setLinoBackgroundEnabled,
                                    onSetLinoWakeWord = viewModel::setLinoWakeWord,
                                    onSetLinoTtsEnabled = viewModel::setLinoTtsEnabled,
                                    onSetLinoConfirmSensitive = viewModel::setLinoConfirmSensitive,
                                    onSetLinoResumeOnBoot = viewModel::setLinoResumeOnBoot,
                                    onSetLinoConfidenceThreshold = viewModel::setLinoConfidenceThreshold,
                                    onSetThemeMode = viewModel::setThemeMode,
                                    linoUiState = linoState,
                                    onSetLinoVoiceStyle = { style -> viewModel.setLinoVoiceStyle(style, preview = false) },
                                    onSetLinoTtsVoiceName = viewModel::setLinoTtsVoiceName,
                                    onSetLinoTtsSpeechRate = viewModel::setLinoTtsSpeechRate,
                                    onSetLinoTtsPitch = viewModel::setLinoTtsPitch,
                                    onPreviewLinoVoice = { viewModel.previewLinoVoice(null) },
                                    onOpenPrivacyCenter = { navigateRoute("privacy") },
                                    onOpenDiagnostics = { navigateRoute("diagnostics") }
                                )
                            }
                            composable<AirRoute.Diagnostics> {
                                val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
                                val modelState by viewModel.modelState.collectAsStateWithLifecycle()
                                val visionDiag by viewModel.visionDiagnostics.collectAsStateWithLifecycle()
                                val selfTests by viewModel.selfTestResults.collectAsStateWithLifecycle()
                                val runningSelfTests by viewModel.isRunningSelfTests.collectAsStateWithLifecycle()
                                DiagnosticsScreen(
                                    capabilities = capabilities,
                                    honestyMatrix = viewModel.honestyMatrix,
                                    isArabic = isArabic,
                                    onRefresh = viewModel::refreshCapabilities,
                                    modelState = modelState,
                                    visionDiagnostics = visionDiag,
                                    selfTestResults = selfTests,
                                    isRunningSelfTests = runningSelfTests,
                                    onRunSelfTests = viewModel::runSystemSelfTests
                                )
                            }
                            composable<AirRoute.About> {
                                AboutScreen()
                            }
                            composable<AirRoute.MoreHub> {
                                MoreHubScreen(onNavigate = ::navigateRoute)
                            }
                        }
                    }
                }
            }

            if (globalPendingConsent != null && currentDest?.hasRoute(AirRoute.TransferCenter::class) != true) {
                val consent = globalPendingConsent!!
                AlertDialog(
                    onDismissRequest = { viewModel.resolveIncomingConsent(false) },
                    title = { Text(strings.incomingApprovalTitle, color = Cyan400) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${consent.handshake.senderName} (${consent.remoteAddress})")
                            Text("${consent.handshake.fileName} • ${formatBytes(consent.handshake.sizeBytes)}")
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { viewModel.resolveIncomingConsent(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald400, contentColor = Navy950),
                            modifier = Modifier.testTag("global_consent_approve_btn")
                        ) { Text(strings.approve) }
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = { viewModel.resolveIncomingConsent(false) },
                            modifier = Modifier.testTag("global_consent_reject_btn")
                        ) { Text(strings.reject) }
                    }
                )
            }
        }
    }
}

@Composable
private fun DashboardRoute(
    viewModel: MainViewModel,
    prefs: UserPreferencesState,
    onNavigate: (String) -> Unit
) {
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val diagnostics by viewModel.visionDiagnostics.collectAsStateWithLifecycle()
    val modelState by viewModel.modelState.collectAsStateWithLifecycle()
    val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
    val selectedPeer by viewModel.selectedPeer.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val actionLogs by viewModel.actionLogs.collectAsStateWithLifecycle()
    val browserState by viewModel.browserServerState.collectAsStateWithLifecycle()
    val linoState by viewModel.linoState.collectAsStateWithLifecycle()
    val voiceCommands by viewModel.voiceCommands.collectAsStateWithLifecycle()
    val smartRoutines by viewModel.smartRoutines.collectAsStateWithLifecycle()
    val pendingRoutine by viewModel.pendingRoutineConfirmation.collectAsStateWithLifecycle()
    val activeProfile = remember(profiles, prefs.activeProfileId) {
        profiles.firstOrNull { it.id == prefs.activeProfileId }
    }

    DashboardScreen(
        prefs = prefs,
        visionDiagnostics = diagnostics,
        modelState = modelState,
        capabilities = capabilities,
        activeProfile = activeProfile,
        selectedPeer = selectedPeer,
        transfers = transfers,
        actionLogs = actionLogs,
        browserServerRunning = browserState.isRunning,
        onNavigate = onNavigate,
        onDownloadModel = viewModel::downloadHandModel,
        onToggleLanguage = {
            val next = if (prefs.language == AppLanguage.ENGLISH) AppLanguage.ARABIC else AppLanguage.ENGLISH
            viewModel.setLanguage(next)
        },
        linoState = linoState,
        recentVoiceCommands = voiceCommands,
        onTalkToLino = viewModel::talkToLino,
        onToggleLinoBackground = viewModel::setLinoBackgroundEnabled,
        onPauseLino = viewModel::pauseLino,
        onResumeLino = viewModel::resumeLino,
        onDisableLino = viewModel::disableLino,
        onSubmitLinoCommand = viewModel::submitLinoTextCommand,
        onResolveLinoConfirm = viewModel::resolveLinoConfirmation,
        onRefreshCapabilities = viewModel::refreshCapabilities,
        onQuickVolume = viewModel::runQuickDeviceVolume,
        onQuickMediaToggle = viewModel::runQuickMediaToggle,
        onQuickWifiPanel = viewModel::runQuickWifiPanel,
        onQuickCamera = viewModel::runQuickCamera,
        onQuickLock = viewModel::runQuickLockDevice,
        onQuickScreenshot = viewModel::triggerScreenshotRequest,
        smartRoutines = smartRoutines,
        pendingRoutine = pendingRoutine,
        onResolveRoutineConfirm = viewModel::resolveRoutineConfirmation,
        onSelectVoiceStyle = { style -> viewModel.setLinoVoiceStyle(style, preview = false) },
        onPreviewVoice = { viewModel.previewLinoVoice(null) }
    )
}

@Composable
private fun StudioRoute(
    viewModel: MainViewModel,
    showOverlay: Boolean,
    onOpenConfig: () -> Unit
) {
    val diagnostics by viewModel.visionDiagnostics.collectAsStateWithLifecycle()
    val latestFrame by viewModel.latestHandFrame.collectAsStateWithLifecycle()
    val modelState by viewModel.modelState.collectAsStateWithLifecycle()

    LiveGestureStudioScreen(
        visionEngine = viewModel.getVisionEngine(),
        diagnostics = diagnostics,
        latestFrame = latestFrame,
        modelState = modelState,
        showOverlay = showOverlay,
        onToggleOverlay = viewModel::setDiagnosticOverlay,
        onDownloadModel = viewModel::downloadHandModel,
        onOpenConfig = onOpenConfig
    )
}

@Composable
private fun AirControlRoute(viewModel: MainViewModel) {
    val pointerState by viewModel.pointerState.collectAsStateWithLifecycle()
    val mediaDeckStatus by viewModel.mediaDeckStatus.collectAsStateWithLifecycle()

    AirControlScreen(
        pointerState = pointerState,
        mediaDeckStatus = mediaDeckStatus,
        workspaceCommands = viewModel.workspaceCommands,
        onCalibratePointer = viewModel::calibratePointerCenter,
        onTriggerGrabshot = viewModel::triggerScreenshotRequest,
        onManualMediaAction = { action, label ->
            viewModel.triggerAirAction(action, "Manual trigger: $label")
        }
    )
}

@Composable
private fun MoreHubScreen(onNavigate: (String) -> Unit) {
    val s = LocalAppStrings.current
    val entries: List<Triple<String, String, ImageVector>> = listOf(
        Triple("screen", s.screenshotWorkspaceTitle, Icons.Default.Screenshot),
        Triple("discovery", s.deviceDiscoveryTitle, Icons.Default.WifiFind),
        Triple("routines", s.routinesTitle, Icons.Default.AutoAwesome),
        Triple("gesture_config", s.gestureConfigTitle, Icons.Default.Tune),
        Triple("files", s.fileManagerTitle, Icons.Default.FolderOpen),
        Triple("qr_pairing", s.qrPairingTitle, Icons.Default.QrCode2),
        Triple("connected", s.connectedDevicesTitle, Icons.Default.Devices),
        Triple("browser_receiver", s.browserReceiverTitle, Icons.Default.Language),
        Triple("profiles", s.profilesTitle, Icons.Default.Layers),
        Triple("history", s.historyTitle, Icons.Default.History),
        Triple("privacy", s.privacyCenterTitle, Icons.Default.PrivacyTip),
        Triple("permissions", s.permissionsTitle, Icons.Default.Security),
        Triple("settings", s.settingsTitle, Icons.Default.Settings),
        Triple("diagnostics", s.diagnosticsTitle, Icons.Default.Memory),
        Triple("onboarding", s.onboardingTitle1, Icons.Default.Apps),
        Triple("about", s.aboutTitle, Icons.Default.Info)
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 860.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(title = s.navMore, icon = Icons.Default.Apps)
            entries.forEach { (route, label, icon) ->
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigate(route) }
                        .testTag("more_$route")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, contentDescription = null, tint = Cyan400)
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}
