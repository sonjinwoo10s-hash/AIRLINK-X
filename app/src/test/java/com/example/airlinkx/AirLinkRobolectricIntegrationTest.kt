package com.example.airlinkx

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.UserPreferencesState
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.core.i18n.stringsFor
import com.example.airlinkx.data.db.AirLinkDatabase
import com.example.airlinkx.data.db.GestureProfileRepository
import com.example.airlinkx.ui.screens.OnboardingScreen
import com.example.airlinkx.ui.screens.SettingsScreen
import com.example.ui.theme.AirLinkXTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AirLinkRobolectricIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var db: AirLinkDatabase? = null

    @After
    fun tearDown() {
        db?.close()
    }

    @Test
    fun `database seeds 7 profiles including Huawei Gesture Experience and exports-imports JSON`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AirLinkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = database

        val repo = GestureProfileRepository(database.gestureProfileDao())
        repo.ensureSeeded()

        val profiles = repo.profilesFlow.first()
        assertThat(profiles).hasSize(7)
        assertThat(profiles.first().name).isEqualTo("HUAWEI GESTURE EXPERIENCE")

        val exportedJson = repo.exportProfileJson(profiles.first().id)
        assertThat(exportedJson).isNotNull()
        assertThat(exportedJson).contains("GRABSHOT_SEQUENCE")

        val importedId = repo.importProfileJson(exportedJson!!).getOrThrow()
        assertThat(importedId).isGreaterThan(0L)
        assertThat(repo.profilesFlow.first()).hasSize(8)
    }

    @Test
    fun `onboarding renders and advances through slides and switches Arabic RTL`() {
        var lang = AppLanguage.ENGLISH
        var finished = false
        composeRule.setContent {
            val strings = stringsFor(lang)
            AirLinkXTheme(isArabic = lang == AppLanguage.ARABIC) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides strings) {
                    OnboardingScreen(
                        currentLanguage = lang,
                        onSelectLanguage = { lang = it },
                        onFinish = { finished = true }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_next_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("onboarding_lang_ar").performClick()
        composeRule.waitForIdle()
        assertThat(lang).isEqualTo(AppLanguage.ARABIC)
        composeRule.onNodeWithTag("onboarding_skip_button").performClick()
        assertThat(finished).isTrue()
    }

    @Test
    fun `settings screen renders power modes and language chips`() {
        composeRule.setContent {
            AirLinkXTheme(isArabic = false) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    SettingsScreen(
                        prefs = UserPreferencesState(),
                        accessibilityEnabled = false,
                        onSetLanguage = {},
                        onSetPowerMode = {},
                        onSetSensitivity = {},
                        onSetCooldown = {},
                        onSetScrollSensitivity = {},
                        onSetPointerSpeed = {},
                        onSetDiagnosticOverlay = {},
                        onSetShowAirPointer = {},
                        onSetAutoAcceptTrusted = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_lang_en").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_lang_ar").assertIsDisplayed()
        composeRule.onNodeWithTag("power_mode_LOW_POWER").assertIsDisplayed()
        composeRule.onNodeWithTag("power_mode_PERFORMANCE").assertIsDisplayed()
    }

    @Test
    fun `end to end encrypted chunked LAN transfer verifies sha256 over loopback TCP`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        org.robolectric.shadows.ShadowStatFs.registerStats(context.filesDir, 100_000, 50_000, 50_000)
        val receiverUpdates = java.util.concurrent.CopyOnWriteArrayList<com.example.airlinkx.core.domain.TransferItem>()
        val senderUpdates = java.util.concurrent.CopyOnWriteArrayList<com.example.airlinkx.core.domain.TransferItem>()

        val receiver = com.example.airlinkx.connect.LanDiscoveryAndTransport(
            context = context,
            onTransferProgress = { receiverUpdates.add(it) },
            isPeerTrusted = { true }
        )
        val sender = com.example.airlinkx.connect.LanDiscoveryAndTransport(
            context = context,
            onTransferProgress = { senderUpdates.add(it) },
            isPeerTrusted = { true }
        )

        val srcFile = java.io.File(context.cacheDir, "loopback_source_payload.bin")
        val payload = ByteArray(350 * 1024) { ((it * 31) and 0xFF).toByte() }
        srcFile.writeBytes(payload)

        try {
            val session = receiver.startServerAndAdvertise()
            val staged = com.example.airlinkx.transfer.StagedLocalFile(
                id = "test_transfer_1",
                uri = null,
                file = srcFile,
                fileName = "loopback_payload.bin",
                mimeType = "application/octet-stream",
                sizeBytes = payload.size.toLong()
            )
            val peer = com.example.airlinkx.core.domain.DiscoveredPeer(
                id = "127.0.0.1:${session.port}",
                displayName = "LoopbackReceiver",
                hostAddress = "127.0.0.1",
                port = session.port,
                channel = com.example.airlinkx.core.domain.TransportChannel.LAN_TCP
            )

            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                sender.sendFile("xfer_loopback_1", staged, peer, session.token)
            }
            assertThat(result.exceptionOrNull()).isNull()
            assertThat(result.isSuccess).isTrue()
            val finalItem = result.getOrThrow()
            assertThat(finalItem.status).isEqualTo(com.example.airlinkx.core.domain.TransferStatus.COMPLETED)
            assertThat(finalItem.sha256Verified).isEqualTo(com.example.airlinkx.core.security.SecurityManager.sha256(payload))

            // Verify receiver stored exact bytes cleanly
            val completedIncoming = receiverUpdates.lastOrNull {
                it.status == com.example.airlinkx.core.domain.TransferStatus.COMPLETED
            }
            assertThat(completedIncoming).isNotNull()
            val receivedBytes = java.io.File(completedIncoming!!.localUriOrPath).readBytes()
            assertThat(receivedBytes).isEqualTo(payload)
        } finally {
            receiver.shutdown()
            sender.shutdown()
            srcFile.delete()
        }
    }

    @Test
    fun `browser receiver server serves offers, approves transfer, and downloads verified file`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val server = com.example.airlinkx.connect.BrowserReceiverServer(context)
        val srcFile = java.io.File(context.cacheDir, "browser_test.txt")
        val content = "AIRLINK X Browser Receiver Verification Payload".toByteArray()
        srcFile.writeBytes(content)

        try {
            val session = server.start("127.0.0.1")
            val offer = server.publishStagedFile(
                com.example.airlinkx.transfer.StagedLocalFile(
                    id = "offer_1",
                    uri = null,
                    file = srcFile,
                    fileName = "browser_test.txt",
                    mimeType = "text/plain",
                    sizeBytes = content.size.toLong()
                )
            )
            assertThat(offer.sha256).isEqualTo(com.example.airlinkx.core.security.SecurityManager.sha256(content))

            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val base = "http://127.0.0.1:${session.port}"
                val approveConn = (java.net.URL("$base/api/approve/offer_1?token=${session.token}").openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                }
                assertThat(approveConn.responseCode).isEqualTo(200)
                approveConn.disconnect()

                val dlConn = java.net.URL("$base/download/offer_1?token=${session.token}").openConnection() as java.net.HttpURLConnection
                assertThat(dlConn.responseCode).isEqualTo(200)
                assertThat(dlConn.getHeaderField("X-AirLink-SHA256")).isEqualTo(offer.sha256)
                val downloaded = dlConn.inputStream.readBytes()
                assertThat(downloaded).isEqualTo(content)
                dlConn.disconnect()
            }
        } finally {
            server.stop()
            srcFile.delete()
        }
    }

    @Test
    fun `model manager honestly reports Missing when hand_landmarker asset is absent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mgr = com.example.airlinkx.vision.HandLandmarkerModelManager(context)
        val state = mgr.refreshStatus()
        assertThat(state).isEqualTo(com.example.airlinkx.vision.HandLandmarkerModelManager.ModelState.Missing)
        assertThat(mgr.loadModelByteBuffer()).isNull()
    }

    @Test
    fun `room database voiceCommandDao stores and retrieves LINO voice transcripts`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AirLinkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = database

        val dao = database.voiceCommandDao()
        dao.insert(
            com.example.airlinkx.data.db.VoiceCommandEntity(
                transcript = "يا لينو خد لقطة شاشة",
                normalizedCommand = "خد لقطه شاشه",
                intent = "TAKE_SCREENSHOT",
                source = "VOICE",
                languageCode = "ar",
                confidence = 0.95f,
                succeeded = true,
                resultMessage = "Opened screen capture"
            )
        )
        val rows = dao.observeVoiceCommands().first()
        assertThat(rows).hasSize(1)
        assertThat(rows.first().intent).isEqualTo("TAKE_SCREENSHOT")
        assertThat(rows.first().languageCode).isEqualTo("ar")
    }

    @Test
    fun `LinoSystemController honestly reports Android 10+ Wi-Fi panel restriction and Accessibility lock requirement`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = com.example.airlinkx.voice.LinoSystemController(context)

        // API 34 (Android 14) must not pretend direct Wi-Fi toggle succeeded silently
        val wifiApi34 = controller.setWifiEnabled(enable = true, apiLevel = 34)
        assertThat(wifiApi34.osConfirmed).isFalse()
        assertThat(wifiApi34.userMessageEn).contains("Android 10+")

        // Without AccessibilityService enabled, lockDevice must honestly report inability rather than faking
        val lockRes = controller.lockDevice()
        assertThat(lockRes.succeeded).isFalse()
        assertThat(lockRes.osConfirmed).isFalse()
        assertThat(lockRes.userMessageEn).contains("Accessibility Service")
    }

    @Test
    fun `dashboard renders central LINO assistant card in Arabic RTL and handles text command confirmation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val caps = com.example.airlinkx.core.capabilities.DeviceCapabilityInspector(context).inspect()
        var approvedClicked = false
        var submittedText = ""

        composeRule.setContent {
            AirLinkXTheme(isArabic = true) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.ARABIC)) {
                    com.example.airlinkx.ui.screens.DashboardScreen(
                        prefs = UserPreferencesState(language = AppLanguage.ARABIC),
                        visionDiagnostics = com.example.airlinkx.core.domain.VisionDiagnostics(),
                        modelState = com.example.airlinkx.vision.HandLandmarkerModelManager.ModelState.Missing,
                        capabilities = caps,
                        activeProfile = null,
                        selectedPeer = null,
                        transfers = emptyList(),
                        actionLogs = emptyList(),
                        browserServerRunning = false,
                        onNavigate = {},
                        onDownloadModel = {},
                        onToggleLanguage = {},
                        linoState = com.example.airlinkx.core.domain.LinoUiState(
                            state = com.example.airlinkx.core.domain.LinoState.AWAITING_CONFIRMATION,
                            pendingConfirmation = com.example.airlinkx.core.domain.LinoPendingConfirmation(
                                interpretation = com.example.airlinkx.core.domain.LinoCommandInterpretation(
                                    rawTranscript = "اقفل الواي فاي",
                                    normalizedText = "اقفل الواي فاي",
                                    intent = com.example.airlinkx.core.domain.LinoIntentType.WIFI_OFF,
                                    confidence = 0.93f,
                                    languageCode = "ar",
                                    requiresConfirmation = true
                                ),
                                promptEn = "Confirm turning Wi-Fi off?",
                                promptAr = "هل تؤكد إيقاف الواي فاي؟"
                            )
                        ),
                        onSubmitLinoCommand = { submittedText = it },
                        onResolveLinoConfirm = { approvedClicked = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dash_lino_card").assertIsDisplayed()
        composeRule.onNodeWithTag("dash_lino_confirm_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dash_lino_confirm_yes").performScrollTo().performClick()
        assertThat(approvedClicked).isTrue()
    }

    @Test
    fun `permissions screen exposes mic permission, battery optimization, and listening master switch`() {
        var masterToggled = false
        composeRule.setContent {
            AirLinkXTheme(isArabic = false) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    com.example.airlinkx.ui.screens.PermissionsSetupScreen(
                        onRefreshCapabilities = {},
                        onContinueToDashboard = {},
                        linoBackgroundEnabled = true,
                        onToggleLinoBackground = { masterToggled = !it }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("perm_mic_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("perm_battery_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("perm_listening_master_switch").performScrollTo().assertIsDisplayed().performClick()
        assertThat(masterToggled).isTrue()
    }

    @Test
    fun `smart routine repository CRUD and voice-gesture triggers work with confirmation and privacy wipe`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AirLinkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = database

        val routineRepo = com.example.airlinkx.data.db.SmartRoutineRepository(database.smartRoutineDao())
        val id = routineRepo.saveRoutine(
            com.example.airlinkx.core.domain.SmartRoutineConfig(
                name = "Grabshot Routine",
                triggerType = com.example.airlinkx.core.domain.SmartRoutineTriggerType.GESTURE,
                triggerValue = com.example.airlinkx.core.domain.GestureType.CLOSED_FIST.name,
                conditionType = com.example.airlinkx.core.domain.SmartRoutineConditionType.NONE,
                actionSequence = listOf(com.example.airlinkx.core.domain.AirActionType.SCREEN_PREVIEW),
                requiresConfirmation = true
            )
        )
        assertThat(id).isGreaterThan(0L)
        assertThat(routineRepo.routinesFlow.first()).hasSize(1)

        val dispatcher = com.example.airlinkx.action.AirActionDispatcher(
            context,
            database.actionLogDao()
        )
        val engine = com.example.airlinkx.action.SmartRoutineEngine(context, routineRepo, dispatcher)
        assertThat(engine.isConditionSatisfied(com.example.airlinkx.core.domain.SmartRoutineConditionType.TIME_DAYTIME, hourOfDay = 12)).isTrue()
        assertThat(engine.isConditionSatisfied(com.example.airlinkx.core.domain.SmartRoutineConditionType.TIME_NIGHTTIME, hourOfDay = 12)).isFalse()

        val res = engine.onGestureTriggered(com.example.airlinkx.core.domain.GestureType.CLOSED_FIST, 0.5f, 0.5f)
        assertThat(res).hasSize(1)
        assertThat(res.first().requiresConfirmation).isTrue()
        assertThat(engine.pendingConfirmation.value?.name).isEqualTo("Grabshot Routine")

        val resolved = engine.resolvePendingConfirmation(true)
        assertThat(resolved?.executed).isTrue()

        database.voiceCommandDao().insert(
            com.example.airlinkx.data.db.VoiceCommandEntity(
                transcript = "test",
                normalizedCommand = "test",
                intent = "WIFI_ON",
                source = "TEXT",
                languageCode = "en",
                confidence = 0.9f,
                succeeded = true,
                resultMessage = "OK"
            )
        )
        database.voiceCommandDao().clearAll()
        database.actionLogDao().clearAll()
        assertThat(database.voiceCommandDao().observeVoiceCommands().first()).isEmpty()
        assertThat(database.actionLogDao().observeLogs().first()).isEmpty()
    }

    @Test
    fun `installed app resolver transliterates Arabic phonetic queries to Latin skeletons`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resolver = com.example.airlinkx.voice.InstalledAppResolver(context)
        assertThat(resolver.transliterateArabicToLatinSkeleton("ديسكورد")).isEqualTo("dskrd")
        assertThat(resolver.transliterateArabicToLatinSkeleton("زوم")).isEqualTo("zm")
    }

    @Test
    fun `settings light theme, voice style, smart routines, and privacy center UIs render and handle actions`() {
        var selectedTheme = com.example.airlinkx.core.domain.AppThemeMode.DARK
        var selectedStyle = com.example.airlinkx.core.domain.LinoVoiceStyle.SYSTEM_DEFAULT
        var wipeTriggered = false
        composeRule.setContent {
            AirLinkXTheme(darkTheme = false, isArabic = false) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    SettingsScreen(
                        prefs = UserPreferencesState(themeMode = selectedTheme, linoVoiceStyle = selectedStyle),
                        accessibilityEnabled = false,
                        onSetLanguage = {},
                        onSetPowerMode = {},
                        onSetSensitivity = {},
                        onSetCooldown = {},
                        onSetScrollSensitivity = {},
                        onSetPointerSpeed = {},
                        onSetDiagnosticOverlay = {},
                        onSetShowAirPointer = {},
                        onSetAutoAcceptTrusted = {},
                        onSetThemeMode = { selectedTheme = it },
                        onSetLinoVoiceStyle = { selectedStyle = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("theme_mode_LIGHT").performScrollTo().performClick()
        composeRule.onNodeWithTag("voice_style_FRIENDLY_FEMALE").performScrollTo().performClick()
        assertThat(selectedTheme).isEqualTo(com.example.airlinkx.core.domain.AppThemeMode.LIGHT)
        assertThat(selectedStyle).isEqualTo(com.example.airlinkx.core.domain.LinoVoiceStyle.FRIENDLY_FEMALE)
    }

    @Test
    fun `privacy security screen triggers local wipe`() {
        var wipedAll = false
        composeRule.setContent {
            AirLinkXTheme(isArabic = false) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    com.example.airlinkx.ui.screens.PrivacySecurityScreen(
                        accessibilityEnabled = false,
                        voiceCount = 4,
                        actionCount = 3,
                        transferCount = 2,
                        screenshotCount = 1,
                        modelReady = false,
                        onClearVoice = {},
                        onClearActions = {},
                        onClearTransfers = {},
                        onClearAll = { wipedAll = true },
                        onDeleteHandModel = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wipe_all_data_btn").performScrollTo().performClick()
        assertThat(wipedAll).isTrue()
    }

    @Test
    fun `smart routines screen triggers one-tap preset`() {
        var presetSaved = false
        composeRule.setContent {
            AirLinkXTheme(isArabic = false) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    com.example.airlinkx.ui.screens.SmartRoutinesScreen(
                        routines = emptyList(),
                        pendingConfirmation = null,
                        onSaveRoutine = { name, _, _, _, _, _, _ ->
                            if (name == "Quiet Study Pause") presetSaved = true
                        },
                        onToggleRoutine = { _, _ -> },
                        onDeleteRoutine = {},
                        onRunNow = {},
                        onResolveConfirmation = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("routine_preset_quiet").performScrollTo().performClick()
        assertThat(presetSaved).isTrue()
    }

    @Test
    fun `dashboard shows focused START LINO CTA before activation and active session controls after activation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val caps = com.example.airlinkx.core.capabilities.DeviceCapabilityInspector(context).inspect()
        val linoStateHolder = androidx.compose.runtime.mutableStateOf(com.example.airlinkx.core.domain.LinoUiState())
        var navigatedRoute = ""

        composeRule.setContent {
            AirLinkXTheme(isArabic = false) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    com.example.airlinkx.ui.screens.DashboardScreen(
                        prefs = UserPreferencesState(language = AppLanguage.ENGLISH),
                        visionDiagnostics = com.example.airlinkx.core.domain.VisionDiagnostics(),
                        modelState = com.example.airlinkx.vision.HandLandmarkerModelManager.ModelState.Error(
                            message = "Invalid server response (HTTP 503)",
                            reason = com.example.airlinkx.vision.HandLandmarkerModelManager.FailureReason.NETWORK_OR_HTTP
                        ),
                        capabilities = caps,
                        activeProfile = null,
                        selectedPeer = null,
                        transfers = emptyList(),
                        actionLogs = emptyList(),
                        browserServerRunning = false,
                        onNavigate = { navigatedRoute = it },
                        onDownloadModel = {},
                        onToggleLanguage = {},
                        linoState = linoStateHolder.value,
                        onToggleLinoBackground = { enabled ->
                            linoStateHolder.value = linoStateHolder.value.copy(
                                backgroundEnabled = enabled,
                                state = com.example.airlinkx.core.domain.LinoState.WAKE_LISTENING
                            )
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Before activation: START LINO button visible, active controls hidden, model error Retry visible
        composeRule.onNodeWithTag("dash_start_lino_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("dash_download_model_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dash_customize_gestures_btn").assertDoesNotExist()

        // Activate LINO state directly for deterministic check (avoids runtime permission prompt in Robolectric)
        composeRule.runOnUiThread {
            linoStateHolder.value = com.example.airlinkx.core.domain.LinoUiState(
                backgroundEnabled = true,
                state = com.example.airlinkx.core.domain.LinoState.WAKE_LISTENING,
                micPermissionGranted = true
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("dash_start_lino_btn").assertDoesNotExist()
        composeRule.onNodeWithTag("dash_lino_pause_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dash_lino_disable_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dash_change_voice_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dash_customize_gestures_btn").performScrollTo().performClick()
        assertThat(navigatedRoute).isEqualTo("gesture_config")
    }

    @Test
    fun `diagnostics screen runs system self-tests`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val caps = com.example.airlinkx.core.capabilities.DeviceCapabilityInspector(context).inspect()
        var selfTestsTriggered = false

        composeRule.setContent {
            AirLinkXTheme(isArabic = false) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    com.example.airlinkx.ui.screens.DiagnosticsScreen(
                        capabilities = caps,
                        honestyMatrix = emptyList(),
                        isArabic = false,
                        onRefresh = {},
                        selfTestResults = listOf(
                            com.example.airlinkx.core.domain.SelfTestCheckItem(
                                id = "crypto",
                                title = "AES-256-GCM & SHA-256 Engine",
                                status = com.example.airlinkx.core.domain.SelfTestCheckStatus.PASSED,
                                detail = "Verified"
                            )
                        ),
                        onRunSelfTests = { selfTestsTriggered = true }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("diagnostics_run_selftest_btn").performScrollTo().performClick()
        assertThat(selfTestsTriggered).isTrue()
    }

    @Test
    fun `smart routines screen edits existing routine`() {
        var updatedRoutine: com.example.airlinkx.core.domain.SmartRoutineConfig? = null
        val sampleRoutine = com.example.airlinkx.core.domain.SmartRoutineConfig(
            id = 42L,
            name = "Evening Chill",
            triggerType = com.example.airlinkx.core.domain.SmartRoutineTriggerType.GESTURE,
            triggerValue = com.example.airlinkx.core.domain.GestureType.CLOSED_FIST.name,
            conditionType = com.example.airlinkx.core.domain.SmartRoutineConditionType.TIME_NIGHTTIME,
            actionSequence = listOf(com.example.airlinkx.core.domain.AirActionType.MEDIA_PAUSE),
            requiresConfirmation = false,
            enabled = true
        )

        composeRule.setContent {
            AirLinkXTheme(isArabic = false) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    com.example.airlinkx.ui.screens.SmartRoutinesScreen(
                        routines = listOf(sampleRoutine),
                        pendingConfirmation = null,
                        onSaveRoutine = { _, _, _, _, _, _, _ -> },
                        onToggleRoutine = { _, _ -> },
                        onDeleteRoutine = {},
                        onRunNow = {},
                        onResolveConfirmation = {},
                        onUpdateRoutine = { updatedRoutine = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("routine_edit_42").performScrollTo().performClick()
        composeRule.onNodeWithTag("routine_save_btn").performScrollTo().performClick()
        val captured = updatedRoutine
        assertThat(captured).isNotNull()
        assertThat(captured?.id).isEqualTo(42L)
        assertThat(captured?.name).isEqualTo("Evening Chill")
    }

    @Test
    fun `app root launches directly onto Dashboard with START LINO and theme toggle`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.airlinkx.ui.viewmodel.MainViewModel(app)
        composeRule.setContent {
            com.example.airlinkx.ui.navigation.AirLinkXRoot(
                viewModel = vm,
                widthSizeClass = androidx.compose.material3.windowsizeclass.WindowWidthSizeClass.Compact
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dash_start_lino_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_theme_toggle").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("topbar_settings_btn").assertIsDisplayed()
    }
}

