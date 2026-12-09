package com.example.airlinkx

import android.app.Application
import android.content.ComponentCallbacks2
import com.example.airlinkx.action.ActionConflictResolver
import com.example.airlinkx.action.AirActionDispatcher
import com.example.airlinkx.connect.BluetoothTransferManager
import com.example.airlinkx.connect.BrowserReceiverServer
import com.example.airlinkx.connect.LanDiscoveryAndTransport
import com.example.airlinkx.connect.WifiDirectManager
import com.example.airlinkx.core.capabilities.DeviceCapabilityInspector
import com.example.airlinkx.core.settings.PreferencesRepository
import com.example.airlinkx.data.db.AirLinkDatabase
import com.example.airlinkx.data.db.GestureProfileRepository
import com.example.airlinkx.data.db.PairedDeviceRepository
import com.example.airlinkx.data.db.TransferRepository
import com.example.airlinkx.pointer.AirPointerController
import com.example.airlinkx.screen.ScreenshotEditor
import com.example.airlinkx.vision.AirVisionEngine
import com.example.airlinkx.vision.HandLandmarkerModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppContainer(val application: Application) {
    val database = AirLinkDatabase.getInstance(application)
    val preferencesRepository = PreferencesRepository(application)
    val profileRepository = GestureProfileRepository(database.gestureProfileDao())
    val transferRepository = TransferRepository(database.transferRecordDao())
    val pairedDeviceRepository = PairedDeviceRepository(database.pairedDeviceDao())
    val actionLogDao = database.actionLogDao()
    val screenshotDao = database.screenshotRecordDao()
    val voiceCommandDao = database.voiceCommandDao()
    val smartRoutineRepository = com.example.airlinkx.data.db.SmartRoutineRepository(database.smartRoutineDao())

    val capabilityInspector = DeviceCapabilityInspector(application)
    val modelManager = HandLandmarkerModelManager(application)
    val visionEngine = AirVisionEngine(application, modelManager)
    val conflictResolver = ActionConflictResolver()
    val actionDispatcher = AirActionDispatcher(application, actionLogDao)
    val pointerController = AirPointerController()
    val smartRoutineEngine = com.example.airlinkx.action.SmartRoutineEngine(
        context = application,
        repository = smartRoutineRepository,
        dispatcher = actionDispatcher
    )
    val companionRelayClient = com.example.airlinkx.connect.CompanionRelayClient()

    val linoAssistantController = com.example.airlinkx.voice.LinoAssistantController(
        context = application,
        prefsRepo = preferencesRepository,
        voiceCommandDao = voiceCommandDao,
        actionDispatcher = actionDispatcher,
        conflictResolver = conflictResolver,
        capabilityInspector = capabilityInspector
    )

    val browserReceiverServer = BrowserReceiverServer(application)
    val wifiDirectManager = WifiDirectManager(application)
    val bluetoothManager = BluetoothTransferManager(
        context = application,
        onTransferProgress = { item -> transferRepository.upsert(item) },
        isPeerTrusted = { addr ->
            val autoTrusted = preferencesRepository.preferencesFlow.first().autoAcceptTrustedDevices
            if (!autoTrusted) return@BluetoothTransferManager false
            pairedDeviceRepository.devicesFlow.first().any { it.hostAddress == addr && it.isTrusted }
        }
    )

    val lanTransport = LanDiscoveryAndTransport(
        context = application,
        onTransferProgress = { item -> transferRepository.upsert(item) },
        isPeerTrusted = { ip ->
            val autoTrusted = preferencesRepository.preferencesFlow.first().autoAcceptTrustedDevices
            if (!autoTrusted) return@LanDiscoveryAndTransport false
            pairedDeviceRepository.devicesFlow.first().any { it.hostAddress == ip && it.isTrusted }
        }
    )
}

class AirLinkApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.profileRepository.ensureSeeded()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            ScreenshotEditor.invalidatePreviewCache()
            container.visionEngine.trimMemory()
            container.lanTransport.stopDiscovery()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (!::container.isInitialized) return
        ScreenshotEditor.invalidatePreviewCache()
        container.visionEngine.trimMemory()
        container.lanTransport.stopDiscovery()
    }
}
