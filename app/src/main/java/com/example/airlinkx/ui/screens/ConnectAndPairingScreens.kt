package com.example.airlinkx.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.airlinkx.connect.BrowserServerState
import com.example.airlinkx.connect.CompanionRelayState
import com.example.airlinkx.connect.CompanionRelayStatus
import com.example.airlinkx.connect.QrCodeEngine
import com.example.airlinkx.core.domain.DiscoveredPeer
import com.example.airlinkx.core.domain.PairingSession
import com.example.airlinkx.core.domain.TransportChannel
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.ui.components.GlassCard
import com.example.airlinkx.ui.components.SectionHeader
import com.example.airlinkx.ui.components.StatusPill
import com.example.airlinkx.ui.components.formatBytes
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Navy950
import com.example.ui.theme.Rose400
import com.example.ui.theme.Sky400
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceDiscoveryScreen(
    lanPeers: List<DiscoveredPeer>,
    wifiDirectPeers: List<DiscoveredPeer>,
    wifiDirectStatus: String,
    bluetoothPeers: List<DiscoveredPeer>,
    bluetoothStatus: String,
    selectedPeer: DiscoveredPeer?,
    onScanLan: () -> Unit,
    onScanWifiDirect: () -> Unit,
    onScanBluetooth: () -> Unit,
    onSelectPeer: (DiscoveredPeer) -> Unit,
    onManualConnect: (String, Int, String, String) -> Unit,
    onConnectWifiDirect: (DiscoveredPeer) -> Unit = {},
    onDisconnectWifiDirect: () -> Unit = {}
) {
    val s = LocalAppStrings.current
    var manualIp by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("") }
    var manualPin by remember { mutableStateOf("") }
    var manualName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 980.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.deviceDiscoveryTitle, icon = Icons.Default.WifiFind)

            GlassCard(accentBorder = true) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onScanLan,
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                        modifier = Modifier.testTag("scan_lan_btn")
                    ) {
                        Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.scanLan, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onScanWifiDirect, modifier = Modifier.testTag("scan_wifidirect_btn")) {
                        Icon(Icons.Default.WifiFind, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.scanWifiDirect)
                    }
                    OutlinedButton(onClick = onScanBluetooth, modifier = Modifier.testTag("scan_bt_btn")) {
                        Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.scanBluetooth)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Wi-Fi Direct: $wifiDirectStatus", style = MaterialTheme.typography.labelSmall, color = Sky400)
                        Text("Bluetooth: $bluetoothStatus", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (wifiDirectStatus.contains("Group", ignoreCase = true) || wifiDirectStatus.contains("Connected", ignoreCase = true)) {
                        OutlinedButton(onClick = onDisconnectWifiDirect, modifier = Modifier.testTag("disconnect_wifidirect_btn")) {
                            Text(s.disconnect)
                        }
                    }
                }
            }

            // Discovered Peers List
            val allPeers = remember(lanPeers, wifiDirectPeers, bluetoothPeers) {
                (lanPeers + wifiDirectPeers + bluetoothPeers).distinctBy { it.id }
            }
            GlassCard {
                Text("Discovered Peers (${allPeers.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (allPeers.isEmpty()) {
                    Text(s.noItemsYet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    allPeers.forEach { peer ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(peer.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text("${peer.hostAddress}:${peer.port} • ${s.channelLabel(peer.channel)}", style = MaterialTheme.typography.labelSmall, color = Sky400)
                            }
                            if (peer.channel == TransportChannel.WIFI_DIRECT && !peer.isConnected) {
                                OutlinedButton(onClick = { onConnectWifiDirect(peer) }) {
                                    Text("Connect")
                                }
                            }
                            Button(
                                onClick = { onSelectPeer(peer) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selectedPeer?.id == peer.id) Emerald400 else Cyan400,
                                    contentColor = Navy950
                                )
                            ) {
                                Text(if (selectedPeer?.id == peer.id) "Selected" else "Select", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Manual IP Fallback
            GlassCard {
                Text(s.manualConnect, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        label = { Text("Host IP (e.g. 192.168.1.42)") },
                        modifier = Modifier.weight(1.4f).testTag("manual_ip_input")
                    )
                    OutlinedTextField(
                        value = manualPort,
                        onValueChange = { manualPort = it },
                        label = { Text("Port") },
                        modifier = Modifier.weight(0.7f).testTag("manual_port_input")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualPin,
                        onValueChange = { manualPin = it },
                        label = { Text("6-Digit PIN or Token") },
                        modifier = Modifier.weight(1f).testTag("manual_pin_input")
                    )
                    OutlinedTextField(
                        value = manualName,
                        onValueChange = { manualName = it },
                        label = { Text("Device Name") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val port = manualPort.toIntOrNull() ?: 0
                        if (manualIp.isNotBlank() && port in 1..65535 && manualPin.isNotBlank()) {
                            onManualConnect(manualIp, port, manualPin, manualName)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                    modifier = Modifier.testTag("manual_connect_submit_btn")
                ) {
                    Text(s.manualConnect, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun QrPairingScreen(
    activeSession: PairingSession?,
    onRefreshQr: () -> PairingSession,
    onQrScanned: (String) -> Unit,
    onManualPair: (String, Int, String, String) -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var tabIndex by remember { mutableIntStateOf(0) }
    var hasCamPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val camPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamPerm = granted
    }
    var scannedRaw by remember { mutableStateOf("") }
    var qrPreviewView by remember { mutableStateOf<PreviewView?>(null) }

    LaunchedEffect(activeSession == null) {
        if (activeSession == null) {
            withContext(Dispatchers.IO) { onRefreshQr() }
        }
    }

    // Bind & cleanly unbind CameraX QR scanner only while Scan tab is active & lifecycle is resumed
    DisposableEffect(tabIndex, hasCamPerm, lifecycleOwner, qrPreviewView) {
        val pv = qrPreviewView
        if (tabIndex != 1 || !hasCamPerm || pv == null) {
            onDispose { }
        } else {
            val executor = Executors.newSingleThreadExecutor { r ->
                Thread(r, "AirLinkX-QRScanner").apply { isDaemon = true }
            }
            val mainExecutor = ContextCompat.getMainExecutor(context)
            var cameraProvider: ProcessCameraProvider? = null
            var isDisposed = false

            fun bindCamera() {
                if (isDisposed) return
                val future = ProcessCameraProvider.getInstance(context)
                future.addListener({
                    if (isDisposed) return@addListener
                    runCatching {
                        val provider = future.get()
                        cameraProvider = provider
                        val preview = Preview.Builder().build().also { it.surfaceProvider = pv.surfaceProvider }
                        val resolutionSelector = ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(640, 480),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                )
                            )
                            .build()
                        val analysis = ImageAnalysis.Builder()
                            .setResolutionSelector(resolutionSelector)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        var lastDecodeMs = 0L
                        analysis.setAnalyzer(executor) { img ->
                            try {
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastDecodeMs >= 180L) {
                                    lastDecodeMs = now
                                    val text = QrCodeEngine.decodeFromImageProxy(img)
                                    if (!text.isNullOrBlank()) {
                                        mainExecutor.execute {
                                            if (!isDisposed && text != scannedRaw) {
                                                scannedRaw = text
                                                onQrScanned(text)
                                            }
                                        }
                                    }
                                }
                            } finally {
                                img.close()
                            }
                        }
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                    }
                }, mainExecutor)
            }

            bindCamera()

            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                        runCatching { cameraProvider?.unbindAll() }
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        bindCamera()
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)

            onDispose {
                isDisposed = true
                lifecycleOwner.lifecycle.removeObserver(observer)
                runCatching { cameraProvider?.unbindAll() }
                cameraProvider = null
                executor.shutdownNow()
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
        Column(modifier = Modifier.widthIn(max = 820.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.qrPairingTitle, icon = Icons.Default.QrCode2)

            TabRow(selectedTabIndex = tabIndex) {
                Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text(s.generateQr) })
                Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text(s.scanQr) })
            }

            if (tabIndex == 0) {
                val session = activeSession
                val qrPayload = remember(session) { session?.let { QrCodeEngine.encodePayload(it) } }
                val qrBitmap by produceState<ImageBitmap?>(initialValue = null, qrPayload) {
                    value = if (qrPayload != null) {
                        withContext(Dispatchers.Default) {
                            QrCodeEngine.generateQrBitmap(qrPayload, 440).asImageBitmap()
                        }
                    } else null
                }

                GlassCard(accentBorder = true) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(244.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(androidx.compose.ui.graphics.Color.White)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = qrBitmap
                            if (bmp != null) {
                                Image(bitmap = bmp, contentDescription = "AirLink X Pairing QR", modifier = Modifier.size(220.dp))
                            } else {
                                CircularProgressIndicator(color = Cyan400)
                            }
                        }
                        if (session != null) {
                            Text("PIN: ${session.pinCode}", style = MaterialTheme.typography.displaySmall, color = Cyan400)
                            Text("LAN Endpoint: ${session.hostIp}:${session.port}", style = MaterialTheme.typography.labelSmall, color = Sky400)
                            Text(
                                text = if (session.isExpired()) s.pairingExpiredErr else "Session token active (5-min expiry, rate-limited).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (session.isExpired()) Rose400 else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = { onRefreshQr() }, modifier = Modifier.testTag("refresh_qr_btn")) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rotate Pairing Token")
                        }
                    }
                }
            } else {
                GlassCard {
                    if (!hasCamPerm) {
                        Text(s.cameraPermissionDeniedErr, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { camPermLauncher.launch(Manifest.permission.CAMERA) }) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(s.grantPermission)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 3f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Navy950)
                        ) {
                            AndroidView(
                                factory = { ctx -> PreviewView(ctx).also { qrPreviewView = it } },
                                onRelease = { qrPreviewView = null },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = scannedRaw,
                        onValueChange = { scannedRaw = it },
                        label = { Text("Paste QR JSON Payload (Fallback)") },
                        modifier = Modifier.fillMaxWidth().testTag("qr_payload_fallback_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { if (scannedRaw.isNotBlank()) onQrScanned(scannedRaw) },
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950)
                    ) {
                        Text("Pair with Payload", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ConnectedDevicesScreen(
    pairedDevices: List<DiscoveredPeer>,
    selectedPeer: DiscoveredPeer?,
    onSelectPeer: (DiscoveredPeer) -> Unit,
    onToggleTrust: (String, Boolean) -> Unit,
    onRemove: (String) -> Unit
) {
    val s = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(title = s.connectedDevicesTitle, icon = Icons.Default.Devices)

            if (pairedDevices.isEmpty()) {
                GlassCard {
                    Text(s.noItemsYet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                pairedDevices.forEach { dev ->
                    GlassCard(accentBorder = selectedPeer?.id == dev.id) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(dev.displayName, style = MaterialTheme.typography.titleMedium)
                                Text("${dev.hostAddress}:${dev.port} • ${s.channelLabel(dev.channel)}", style = MaterialTheme.typography.labelSmall, color = Sky400)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onSelectPeer(dev) }) {
                                    Text(if (selectedPeer?.id == dev.id) "Active" else "Use")
                                }
                                IconButton(onClick = { onRemove(dev.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = s.disconnect, tint = Rose400)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.trustedDevice, style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = dev.isTrusted, onCheckedChange = { onToggleTrust(dev.id, it) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BrowserReceiverSetupScreen(
    serverState: BrowserServerState,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    relayState: CompanionRelayState = CompanionRelayState(),
    onConnectRelay: (String, String, String) -> Unit = { _, _, _ -> },
    onDisconnectRelay: () -> Unit = {},
    onSendRelayNote: (String) -> Unit = {}
) {
    val s = LocalAppStrings.current
    var relayUrl by remember(relayState.serverUrl) {
        mutableStateOf(relayState.serverUrl.ifBlank { "ws://192.168.1.100:8080" })
    }
    var relayRoom by remember(relayState.roomId) {
        mutableStateOf(relayState.roomId.ifBlank { "airlink-room-1" })
    }
    var relaySecret by remember { mutableStateOf("") }
    var relayNote by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(
                title = s.browserReceiverTitle,
                subtitle = "Windows • macOS • Linux • Android • iOS/iPadOS Browsers (Same Wi-Fi / Hotspot)",
                icon = Icons.Default.Language,
                trailing = {
                    StatusPill(
                        label = if (serverState.isRunning) s.browserServerRunning else s.browserServerStopped,
                        active = serverState.isRunning,
                        activeColor = Emerald400
                    )
                }
            )

            GlassCard(accentBorder = serverState.isRunning) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = if (serverState.isRunning) onStopServer else onStartServer,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (serverState.isRunning) Rose400 else Cyan400,
                            contentColor = Navy950
                        ),
                        modifier = Modifier.testTag("toggle_browser_server_btn")
                    ) {
                        Text(if (serverState.isRunning) s.stopBrowserServer else s.startBrowserServer, fontWeight = FontWeight.Bold)
                    }
                }

                if (serverState.isRunning && serverState.url.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    val qrBmp by produceState<ImageBitmap?>(initialValue = null, serverState.url) {
                        value = withContext(Dispatchers.Default) {
                            QrCodeEngine.generateQrBitmap(serverState.url, 380).asImageBitmap()
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(166.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(androidx.compose.ui.graphics.Color.White)
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = qrBmp
                            if (bmp != null) {
                                Image(bitmap = bmp, contentDescription = "Browser Receiver QR", modifier = Modifier.size(150.dp))
                            } else {
                                CircularProgressIndicator(color = Cyan400, modifier = Modifier.size(28.dp))
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Open in any desktop or mobile browser:", style = MaterialTheme.typography.titleMedium)
                            Text(serverState.url, style = MaterialTheme.typography.labelSmall, color = Cyan400)
                            Text("PIN: ${serverState.pinCode}", style = MaterialTheme.typography.titleLarge, color = Emerald400)
                            Text("Connected Browsers: ${serverState.connectedBrowsersCount}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            GlassCard {
                Text("Published Browser Offers (${serverState.offers.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (serverState.offers.isEmpty()) {
                    Text("Stage files in File Manager to make them downloadable from any paired browser.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    serverState.offers.forEach { offer ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${offer.fileName} (${formatBytes(offer.sizeBytes)})", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            StatusPill(label = offer.status, active = offer.status == "APPROVED" || offer.status == "DOWNLOADED", activeColor = Emerald400)
                        }
                    }
                }
            }

            // Cross-Network Companion WebSocket Relay Client
            val relayJoined = relayState.status == CompanionRelayStatus.JOINED
            GlassCard(accentBorder = relayJoined) {
                SectionHeader(
                    title = s.companionRelayTitle,
                    subtitle = "Connects to companion-server/src/index.js over WebSocket (ws/wss)",
                    icon = Icons.Default.WifiFind,
                    trailing = {
                        StatusPill(
                            label = if (relayJoined) "Joined (${relayState.peerCount} peers)" else relayState.status.name,
                            active = relayJoined,
                            activeColor = Emerald400,
                            inactiveColor = if (relayState.status == CompanionRelayStatus.ERROR) Rose400 else Sky400
                        )
                    }
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = relayUrl,
                    onValueChange = { relayUrl = it },
                    label = { Text("Companion WebSocket URL (ws:// or wss://)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("relay_url_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = relayRoom,
                        onValueChange = { relayRoom = it },
                        label = { Text("Room ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("relay_room_input")
                    )
                    OutlinedTextField(
                        value = relaySecret,
                        onValueChange = { relaySecret = it },
                        label = { Text("Shared Secret (optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("relay_secret_input")
                    )
                }
                if (relayState.lastError != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(relayState.lastError, style = MaterialTheme.typography.labelSmall, color = Rose400)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (relayJoined || relayState.status == CompanionRelayStatus.CONNECTING) {
                                onDisconnectRelay()
                            } else {
                                onConnectRelay(relayUrl, relayRoom, relaySecret)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (relayJoined) Rose400 else Cyan400,
                            contentColor = Navy950
                        ),
                        modifier = Modifier.testTag("relay_connect_btn")
                    ) {
                        Text(if (relayJoined) s.disconnect else s.connectRelay, fontWeight = FontWeight.Bold)
                    }
                }

                if (relayJoined) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = relayNote,
                            onValueChange = { relayNote = it },
                            label = { Text("Relay Message / Link Note") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("relay_note_input")
                        )
                        Button(
                            onClick = {
                                if (relayNote.isNotBlank()) {
                                    onSendRelayNote(relayNote)
                                    relayNote = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                            modifier = Modifier.testTag("relay_send_note_btn")
                        ) { Text(s.sendNote, fontWeight = FontWeight.Bold) }
                    }
                }

                if (relayState.messages.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    relayState.messages.takeLast(5).forEach { msg ->
                        Text(
                            text = "[${msg.type}] ${msg.sender}: ${msg.content}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Sky400
                        )
                    }
                }
            }
        }
    }
}
