package com.example.airlinkx

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
}
