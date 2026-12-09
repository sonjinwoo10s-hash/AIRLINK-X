package com.example.airlinkx.connect

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.airlinkx.core.domain.DiscoveredPeer
import com.example.airlinkx.core.domain.PairingSession
import com.example.airlinkx.core.domain.TransferDirection
import com.example.airlinkx.core.domain.TransferItem
import com.example.airlinkx.core.domain.TransferStatus
import com.example.airlinkx.core.domain.TransportChannel
import com.example.airlinkx.core.security.SecurityManager
import com.example.airlinkx.transfer.ChunkedFileProtocol
import com.example.airlinkx.transfer.StagedLocalFile
import com.example.airlinkx.transfer.TransferHandshake
import com.example.airlinkx.transfer.TransferHandshakeAck
import com.example.airlinkx.transfer.TransferVerifyResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

data class WifiDirectConnectionState(
    val groupFormed: Boolean = false,
    val isGroupOwner: Boolean = false,
    val groupOwnerAddress: String? = null
)

class WifiDirectManager(private val context: Context) {

    companion object {
        const val P2P_TRANSFER_PORT = 49495
    }

    private val _peers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val peers: StateFlow<List<DiscoveredPeer>> = _peers.asStateFlow()

    private val _status = MutableStateFlow("Idle")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _connectionState = MutableStateFlow(WifiDirectConnectionState())
    val connectionState: StateFlow<WifiDirectConnectionState> = _connectionState.asStateFlow()

    private var manager: WifiP2pManager? = null
    private var channel: WifiP2pManager.Channel? = null
    private var receiverRegistered = false
    private var pendingConnectionCallback: ((WifiDirectConnectionState) -> Unit)? = null

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            val mgr = manager ?: return
            val ch = channel ?: return
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    if (state != WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                        _status.value = "Wi-Fi is disabled. Enable Wi-Fi for Wi-Fi Direct."
                    }
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (!hasWifiP2pPermission()) return
                    mgr.requestPeers(ch) { peerList ->
                        val goIp = _connectionState.value.groupOwnerAddress
                        _peers.value = peerList.deviceList.map { dev: WifiP2pDevice ->
                            val isConn = dev.status == WifiP2pDevice.CONNECTED
                            DiscoveredPeer(
                                id = "p2p_${dev.deviceAddress}",
                                displayName = dev.deviceName.ifBlank { dev.deviceAddress },
                                hostAddress = if (isConn && !goIp.isNullOrBlank()) goIp else dev.deviceAddress,
                                port = if (isConn) P2P_TRANSFER_PORT else 0,
                                channel = TransportChannel.WIFI_DIRECT,
                                isConnected = isConn
                            )
                        }
                        _status.value = "Found ${_peers.value.size} Wi-Fi Direct peer(s)"
                    }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    if (!hasWifiP2pPermission()) return
                    mgr.requestConnectionInfo(ch) { info: WifiP2pInfo? ->
                        if (info == null) return@requestConnectionInfo
                        val connState = WifiDirectConnectionState(
                            groupFormed = info.groupFormed,
                            isGroupOwner = info.isGroupOwner,
                            groupOwnerAddress = info.groupOwnerAddress?.hostAddress
                        )
                        _connectionState.value = connState
                        if (connState.groupFormed && !connState.groupOwnerAddress.isNullOrBlank()) {
                            _status.value = if (connState.isGroupOwner) {
                                "Wi-Fi Direct Group Owner ready (${connState.groupOwnerAddress})"
                            } else {
                                "Connected to Wi-Fi Direct peer (${connState.groupOwnerAddress})"
                            }
                            // Update connected peer addresses cleanly to Group Owner IP for TCP transport
                            _peers.value = _peers.value.map { peer ->
                                if (peer.isConnected) {
                                    peer.copy(
                                        hostAddress = connState.groupOwnerAddress,
                                        port = P2P_TRANSFER_PORT
                                    )
                                } else peer
                            }
                        } else {
                            _status.value = "Wi-Fi Direct disconnected"
                        }
                        pendingConnectionCallback?.invoke(connState)
                        pendingConnectionCallback = null
                    }
                }
            }
        }
    }

    fun hasWifiP2pPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    private fun ensureInitialized(): Boolean {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) {
            _status.value = "Wi-Fi Direct hardware unavailable on this device. Use LAN / Browser Receiver."
            return false
        }
        if (!hasWifiP2pPermission()) {
            _status.value = "Nearby Wi-Fi permission required for Wi-Fi Direct."
            return false
        }
        val mgr = (context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager) ?: run {
            _status.value = "WifiP2pManager unavailable."
            return false
        }
        manager = mgr
        if (channel == null) {
            channel = mgr.initialize(context, Looper.getMainLooper()) {
                _status.value = "Wi-Fi Direct channel disconnected"
            }
        }
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            }
            ContextCompat.registerReceiver(context, p2pReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        return channel != null
    }

    @SuppressLint("MissingPermission")
    fun startPeerScan() {
        if (!ensureInitialized()) return
        val mgr = manager ?: return
        val ch = channel ?: return
        _status.value = "Scanning Wi-Fi Direct peers..."
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _status.value = "Wi-Fi Direct discovery active"
            }

            override fun onFailure(reason: Int) {
                _status.value = "Wi-Fi Direct scan failed (code $reason). Ensure Wi-Fi is enabled."
            }
        })
    }

    @SuppressLint("MissingPermission")
    suspend fun connectToPeer(macAddress: String, timeoutMs: Long = 15_000L): Result<WifiDirectConnectionState> {
        if (!ensureInitialized()) return Result.failure(IllegalStateException(_status.value))
        val mgr = manager ?: return Result.failure(IllegalStateException("WifiP2pManager unavailable"))
        val ch = channel ?: return Result.failure(IllegalStateException("WifiP2p channel unavailable"))

        // If already connected to a formed group with GO IP, return immediately
        val current = _connectionState.value
        if (current.groupFormed && !current.groupOwnerAddress.isNullOrBlank()) {
            return Result.success(current)
        }

        val resolved = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<WifiDirectConnectionState?> { cont ->
                pendingConnectionCallback = { state ->
                    if (cont.isActive && state.groupFormed && !state.groupOwnerAddress.isNullOrBlank()) {
                        cont.resume(state)
                    }
                }
                val config = WifiP2pConfig().apply {
                    deviceAddress = macAddress
                }
                _status.value = "Connecting to Wi-Fi Direct peer $macAddress..."
                mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        _status.value = "Wi-Fi Direct handshake initiated..."
                    }

                    override fun onFailure(reason: Int) {
                        _status.value = "Wi-Fi Direct connect failed (code $reason)"
                        if (cont.isActive) cont.resume(null)
                    }
                })
                cont.invokeOnCancellation {
                    pendingConnectionCallback = null
                }
            }
        }
        return if (resolved != null && resolved.groupFormed && !resolved.groupOwnerAddress.isNullOrBlank()) {
            Result.success(resolved)
        } else {
            Result.failure(IllegalStateException("Wi-Fi Direct peer did not form a group within ${timeoutMs / 1000}s"))
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectGroup() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!hasWifiP2pPermission()) return
        runCatching {
            mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _connectionState.value = WifiDirectConnectionState()
                    _status.value = "Wi-Fi Direct group closed"
                }

                override fun onFailure(reason: Int) {
                    _status.value = "Wi-Fi Direct disconnect code $reason"
                }
            })
        }
    }

    fun release() {
        pendingConnectionCallback = null
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(p2pReceiver) }
            receiverRegistered = false
        }
    }
}

class BluetoothTransferManager(
    private val context: Context,
    private val onTransferProgress: suspend (TransferItem) -> Unit = {},
    private val isPeerTrusted: suspend (String) -> Boolean = { false }
) {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("8a2d5c10-4f88-4e2f-a8c1-9a10b22f1001")
        const val MAX_BLUETOOTH_FILE_BYTES = 25L * 1024L * 1024L
        private const val BT_CHUNK_BYTES = 16 * 1024
        private val EMPTY_BYTES = ByteArray(0)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val _devices = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val devices: StateFlow<List<DiscoveredPeer>> = _devices.asStateFlow()

    private val _status = MutableStateFlow("Bluetooth idle (RFCOMM encrypted transfer up to 25 MB)")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _pendingConsent = MutableStateFlow<IncomingTransferConsentRequest?>(null)
    val pendingConsent: StateFlow<IncomingTransferConsentRequest?> = _pendingConsent.asStateFlow()

    private val pauseFlags = ConcurrentHashMap<String, Boolean>()
    private val cancelFlags = ConcurrentHashMap<String, Boolean>()
    private var serverSocket: BluetoothServerSocket? = null
    private var acceptJob: Job? = null
    private var discoveryReceiverRegistered = false
    private val discoveredNearby = LinkedHashMap<String, DiscoveredPeer>()

    private val btDiscoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    if (!hasBluetoothPermissions()) return
                    val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (dev != null && !dev.address.isNullOrBlank()) {
                        val peer = DiscoveredPeer(
                            id = "bt_${dev.address}",
                            displayName = dev.name ?: dev.address,
                            hostAddress = dev.address,
                            port = 0,
                            channel = TransportChannel.BLUETOOTH,
                            isTrusted = dev.bondState == BluetoothDevice.BOND_BONDED
                        )
                        synchronized(discoveredNearby) {
                            discoveredNearby[peer.id] = peer
                        }
                        mergeAndEmitDevices()
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _status.value = "Bluetooth scan finished (${_devices.value.size} device(s))"
                }
            }
        }
    }

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    private fun mergeAndEmitDevices() {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = mgr?.adapter ?: return
        if (!hasBluetoothPermissions() || !adapter.isEnabled) return
        val bonded = adapter.bondedDevices.orEmpty().associate { dev ->
            val id = "bt_${dev.address}"
            id to DiscoveredPeer(
                id = id,
                displayName = dev.name ?: dev.address,
                hostAddress = dev.address,
                port = 0,
                channel = TransportChannel.BLUETOOTH,
                isTrusted = true
            )
        }
        val merged = LinkedHashMap<String, DiscoveredPeer>(bonded)
        synchronized(discoveredNearby) {
            discoveredNearby.forEach { (id, peer) ->
                if (!merged.containsKey(id)) merged[id] = peer
            }
        }
        _devices.value = merged.values.toList()
    }

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices(startDiscoveryScan: Boolean = true) {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = mgr?.adapter
        if (adapter == null) {
            _status.value = "Bluetooth hardware unavailable."
            return
        }
        if (!hasBluetoothPermissions()) {
            _status.value = "Bluetooth permission not granted."
            return
        }
        if (!adapter.isEnabled) {
            _status.value = "Bluetooth is turned off."
            return
        }
        mergeAndEmitDevices()
        if (startDiscoveryScan) {
            if (!discoveryReceiverRegistered) {
                val filter = IntentFilter().apply {
                    addAction(BluetoothDevice.ACTION_FOUND)
                    addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                }
                ContextCompat.registerReceiver(context, btDiscoveryReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
                discoveryReceiverRegistered = true
            }
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            val started = runCatching { adapter.startDiscovery() }.getOrDefault(false)
            _status.value = if (started) {
                "Scanning Bluetooth (${_devices.value.size} paired so far)..."
            } else {
                "Found ${_devices.value.size} paired Bluetooth device(s) (encrypted RFCOMM fallback)"
            }
        } else {
            _status.value = "Found ${_devices.value.size} paired Bluetooth device(s) (encrypted RFCOMM fallback)"
        }
    }

    @SuppressLint("MissingPermission")
    fun startIncomingServer(activeSessionProvider: () -> PairingSession?) {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = mgr.adapter ?: return
        if (!hasBluetoothPermissions() || !adapter.isEnabled) return
        if (acceptJob?.isActive == true) return

        acceptJob = scope.launch {
            val server = runCatching {
                adapter.listenUsingRfcommWithServiceRecord("AirLinkX_RFCOMM", SPP_UUID)
            }.getOrNull() ?: return@launch
            serverSocket = server
            _status.value = "Bluetooth RFCOMM server listening"
            while (isActive) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                launch { handleIncomingBluetoothClient(client, activeSessionProvider()) }
            }
        }
    }

    fun pauseTransfer(transferId: String) {
        pauseFlags[transferId] = true
    }

    fun cancelTransfer(transferId: String) {
        cancelFlags[transferId] = true
    }

    fun resolveConsent(approved: Boolean) {
        _pendingConsent.value?.decision?.complete(approved)
        _pendingConsent.value = null
    }

    @SuppressLint("MissingPermission")
    suspend fun sendFileOverRfcomm(
        transferId: String,
        staged: StagedLocalFile,
        peer: DiscoveredPeer,
        token: String,
        resumeOffset: Long = 0L
    ): Result<TransferItem> {
        pauseFlags[transferId] = false
        cancelFlags[transferId] = false

        var item = TransferItem(
            id = transferId,
            fileName = staged.fileName,
            mimeType = staged.mimeType,
            sizeBytes = staged.sizeBytes,
            bytesTransferred = resumeOffset,
            status = TransferStatus.QUEUED,
            direction = TransferDirection.OUTGOING,
            channel = TransportChannel.BLUETOOTH,
            peerName = peer.displayName,
            peerAddress = peer.hostAddress,
            localUriOrPath = staged.file?.absolutePath ?: staged.uri?.toString().orEmpty()
        )
        onTransferProgress(item)

        return try {
            runCatching {
                require(hasBluetoothPermissions()) { "Bluetooth permission required" }
                require(staged.sizeBytes <= MAX_BLUETOOTH_FILE_BYTES) {
                    "Bluetooth RFCOMM is limited to <=25 MB in AirLink X; use LAN/Wi-Fi Direct for larger files."
                }
                val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                    ?: error("BluetoothManager unavailable")
                val adapter = mgr.adapter ?: error("Bluetooth adapter unavailable")
                if (!adapter.isEnabled) error("Bluetooth is turned off")
                runCatching { adapter.cancelDiscovery() }

                val expectedSha = ChunkedFileProtocol.computeSha256ForLocal(context, staged)
                item = item.copy(sha256Expected = expectedSha, status = TransferStatus.AWAITING_APPROVAL)
                onTransferProgress(item)

                val sessionKey = SecurityManager.deriveSessionAesKey(token)
                val device = adapter.getRemoteDevice(peer.hostAddress)
                val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                socket.use { s ->
                    s.connect()
                    val out = DataOutputStream(s.outputStream.buffered(32768))
                    val input = DataInputStream(s.inputStream.buffered(32768))

                    val handshake = TransferHandshake(
                        transferId = transferId,
                        token = token,
                        senderName = "${Build.MANUFACTURER} ${Build.MODEL}",
                        fileName = staged.fileName,
                        mimeType = staged.mimeType,
                        sizeBytes = staged.sizeBytes,
                        sha256 = expectedSha
                    )
                    ChunkedFileProtocol.writeEncryptedFrame(out, json.encodeToString(handshake).toByteArray(), sessionKey)

                    val ackBytes = ChunkedFileProtocol.readEncryptedFrame(input, sessionKey)
                    val ack = json.decodeFromString<TransferHandshakeAck>(ackBytes.decodeToString())
                    if (!ack.accepted) {
                        error(ack.reason.ifBlank { "Bluetooth receiver declined transfer" })
                    }

                    var offset = maxOf(resumeOffset, ack.resumeOffset).coerceIn(0L, staged.sizeBytes)
                    val buffer = ByteArray(BT_CHUNK_BYTES)
                    var lastTickMs = System.currentTimeMillis()
                    var bytesSinceTick = 0L

                    ChunkedFileProtocol.SequentialChunkReader(context, staged, offset).use { reader ->
                        while (offset < staged.sizeBytes) {
                            if (cancelFlags[transferId] == true) {
                                item = item.copy(status = TransferStatus.CANCELED, bytesTransferred = offset)
                                onTransferProgress(item)
                                error("Canceled by user")
                            }
                            if (pauseFlags[transferId] == true) {
                                out.flush()
                                item = item.copy(status = TransferStatus.PAUSED, bytesTransferred = offset)
                                onTransferProgress(item)
                                return@runCatching item
                            }
                            val read = reader.readNext(buffer)
                            if (read <= 0) break
                            ChunkedFileProtocol.writeEncryptedFrame(out, buffer, read, sessionKey, flush = false)
                            offset += read
                            bytesSinceTick += read
                            val now = System.currentTimeMillis()
                            val elapsed = (now - lastTickMs).coerceAtLeast(1L)
                            val speed = if (elapsed >= 300L) {
                                (bytesSinceTick * 1000L / elapsed).also {
                                    lastTickMs = now
                                    bytesSinceTick = 0L
                                }
                            } else item.speedBytesPerSec
                            val eta = if (speed > 0) (staged.sizeBytes - offset) / speed else 0L
                            item = item.copy(
                                bytesTransferred = offset,
                                status = TransferStatus.TRANSFERRING,
                                speedBytesPerSec = speed,
                                etaSeconds = eta
                            )
                            onTransferProgress(item)
                        }
                    }

                    out.flush()
                    ChunkedFileProtocol.writeEncryptedFrame(out, EMPTY_BYTES, 0, sessionKey, flush = true)
                    item = item.copy(status = TransferStatus.VERIFYING, bytesTransferred = offset)
                    onTransferProgress(item)

                    val verifyBytes = ChunkedFileProtocol.readEncryptedFrame(input, sessionKey)
                    val verify = json.decodeFromString<TransferVerifyResult>(verifyBytes.decodeToString())
                    if (!verify.verified) error("Bluetooth SHA-256 verification failed")

                    item = item.copy(
                        status = TransferStatus.COMPLETED,
                        sha256Verified = verify.receiverSha256,
                        speedBytesPerSec = 0L,
                        etaSeconds = 0L
                    )
                    onTransferProgress(item)
                    _status.value = "Bluetooth transfer complete: ${staged.fileName}"
                    item
                }
            }.onFailure { err ->
                if (item.status != TransferStatus.CANCELED && item.status != TransferStatus.PAUSED) {
                    item = item.copy(status = TransferStatus.FAILED, errorMessage = err.message ?: "Bluetooth RFCOMM error")
                    onTransferProgress(item)
                    _status.value = item.errorMessage ?: "Bluetooth error"
                }
            }
        } finally {
            pauseFlags.remove(transferId)
            cancelFlags.remove(transferId)
        }
    }

    private suspend fun handleIncomingBluetoothClient(socket: BluetoothSocket, session: PairingSession?) {
        val remoteAddr = socket.remoteDevice?.address ?: "bt-unknown"
        val currentSession = session ?: run {
            runCatching { socket.close() }
            return
        }
        val sessionKey = SecurityManager.deriveSessionAesKey(currentSession.token)
        var currentItem: TransferItem? = null

        try {
            val input = DataInputStream(socket.inputStream.buffered(32768))
            val out = DataOutputStream(socket.outputStream.buffered(32768))

            val handshakeBytes = ChunkedFileProtocol.readEncryptedFrame(input, sessionKey)
            val handshake = json.decodeFromString<TransferHandshake>(handshakeBytes.decodeToString())

            if (!SecurityManager.constantTimeEquals(currentSession.token, handshake.token)) {
                ChunkedFileProtocol.writeEncryptedFrame(
                    out,
                    json.encodeToString(TransferHandshakeAck(false, 0L, "Invalid pairing token")).toByteArray(),
                    sessionKey
                )
                return
            }

            if (!ChunkedFileProtocol.hasEnoughStorage(context, handshake.sizeBytes)) {
                ChunkedFileProtocol.writeEncryptedFrame(
                    out,
                    json.encodeToString(TransferHandshakeAck(false, 0L, "Insufficient storage")).toByteArray(),
                    sessionKey
                )
                return
            }

            val stagingFile = ChunkedFileProtocol.stagingFileFor(context, handshake.transferId)
            val existingOffset = if (stagingFile.exists() && stagingFile.length() < handshake.sizeBytes) {
                stagingFile.length()
            } else 0L

            currentItem = TransferItem(
                id = handshake.transferId,
                fileName = SecurityManager.sanitizeFileName(handshake.fileName),
                mimeType = handshake.mimeType,
                sizeBytes = handshake.sizeBytes,
                bytesTransferred = existingOffset,
                sha256Expected = handshake.sha256,
                status = TransferStatus.AWAITING_APPROVAL,
                direction = TransferDirection.INCOMING,
                channel = TransportChannel.BLUETOOTH,
                peerName = handshake.senderName,
                peerAddress = remoteAddr
            )
            onTransferProgress(currentItem)

            val trusted = isPeerTrusted(remoteAddr)
            val accepted = if (trusted) {
                true
            } else {
                val deferred = CompletableDeferred<Boolean>()
                _pendingConsent.value = IncomingTransferConsentRequest(handshake, remoteAddr, deferred)
                deferred.await()
            }
            _pendingConsent.value = null

            if (!accepted) {
                ChunkedFileProtocol.writeEncryptedFrame(
                    out,
                    json.encodeToString(TransferHandshakeAck(false, 0L, "Declined by receiver")).toByteArray(),
                    sessionKey
                )
                onTransferProgress(currentItem.copy(status = TransferStatus.CANCELED))
                return
            }

            ChunkedFileProtocol.writeEncryptedFrame(
                out,
                json.encodeToString(TransferHandshakeAck(true, existingOffset, "OK")).toByteArray(),
                sessionKey
            )

            RandomAccessFile(stagingFile, "rw").use { raf ->
                raf.seek(existingOffset)
                var received = existingOffset
                while (true) {
                    val chunk = ChunkedFileProtocol.readEncryptedFrame(input, sessionKey)
                    if (chunk.isEmpty()) break
                    raf.write(chunk)
                    received += chunk.size
                    val updated = currentItem!!.copy(
                        bytesTransferred = received,
                        status = TransferStatus.TRANSFERRING
                    )
                    currentItem = updated
                    onTransferProgress(updated)
                }
            }

            val verifying = currentItem!!.copy(status = TransferStatus.VERIFYING)
            currentItem = verifying
            onTransferProgress(verifying)

            val actualSha = SecurityManager.sha256(stagingFile)
            if (!actualSha.equals(handshake.sha256, ignoreCase = true)) {
                stagingFile.delete()
                ChunkedFileProtocol.writeEncryptedFrame(
                    out,
                    json.encodeToString(TransferVerifyResult(false, actualSha, "SHA-256 mismatch")).toByteArray(),
                    sessionKey
                )
                onTransferProgress(verifying.copy(status = TransferStatus.FAILED, errorMessage = "SHA-256 mismatch"))
                return
            }

            val (destFile, isDuplicate) = ChunkedFileProtocol.resolveUniqueDestination(context, handshake.fileName, actualSha)
            if (!isDuplicate) {
                if (!stagingFile.renameTo(destFile)) {
                    stagingFile.copyTo(destFile, overwrite = true)
                    stagingFile.delete()
                }
            } else {
                stagingFile.delete()
            }

            ChunkedFileProtocol.writeEncryptedFrame(
                out,
                json.encodeToString(TransferVerifyResult(true, actualSha, "Verified")).toByteArray(),
                sessionKey
            )
            onTransferProgress(
                currentItem.copy(
                    status = TransferStatus.COMPLETED,
                    sha256Verified = actualSha,
                    localUriOrPath = destFile.absolutePath
                )
            )
        } catch (t: Throwable) {
            currentItem?.let {
                onTransferProgress(it.copy(status = TransferStatus.FAILED, errorMessage = t.message ?: "Bluetooth connection lost"))
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    @SuppressLint("MissingPermission")
    fun release() {
        if (discoveryReceiverRegistered) {
            runCatching { context.unregisterReceiver(btDiscoveryReceiver) }
            discoveryReceiverRegistered = false
        }
        if (hasBluetoothPermissions()) {
            val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            runCatching { mgr?.adapter?.cancelDiscovery() }
        }
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        pauseFlags.clear()
        cancelFlags.clear()
        _pendingConsent.value?.decision?.complete(false)
        _pendingConsent.value = null
    }
}
