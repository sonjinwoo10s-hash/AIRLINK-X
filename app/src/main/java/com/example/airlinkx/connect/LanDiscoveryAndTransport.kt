package com.example.airlinkx.connect

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

data class IncomingTransferConsentRequest(
    val handshake: TransferHandshake,
    val remoteAddress: String,
    val decision: CompletableDeferred<Boolean>
)

class LanDiscoveryAndTransport(
    private val context: Context,
    private val onTransferProgress: suspend (TransferItem) -> Unit,
    private val isPeerTrusted: suspend (String) -> Boolean
) {
    companion object {
        const val SERVICE_TYPE = "_airlinkx._tcp."
        private const val PROGRESS_EMIT_INTERVAL_MS = 200L
        private const val DISCOVERY_AUTO_STOP_MS = 30_000L
        private const val MAX_DISCOVERED_PEERS = 50
        private val EMPTY_BYTES = ByteArray(0)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val _discoveredPeers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DiscoveredPeer>> = _discoveredPeers.asStateFlow()

    private val _pendingConsent = MutableStateFlow<IncomingTransferConsentRequest?>(null)
    val pendingConsent: StateFlow<IncomingTransferConsentRequest?> = _pendingConsent.asStateFlow()

    private val _serverPort = MutableStateFlow(0)
    val serverPort: StateFlow<Int> = _serverPort.asStateFlow()

    private val _activeSession = MutableStateFlow<PairingSession?>(null)
    val activeSession: StateFlow<PairingSession?> = _activeSession.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var p2pServerSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var p2pAcceptJob: Job? = null
    private var discoveryTimeoutJob: Job? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var registeredServiceName: String = ""

    private val pauseFlags = ConcurrentHashMap<String, Boolean>()
    private val cancelFlags = ConcurrentHashMap<String, Boolean>()

    fun getLocalLanIp(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address && addr.isSiteLocalAddress) {
                        addr.hostAddress?.let { return it }
                    }
                }
            }
            "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }

    fun startServerAndAdvertise(): PairingSession {
        if (serverSocket == null || serverSocket?.isClosed == true) {
            val ss = ServerSocket(0)
            serverSocket = ss
            _serverPort.value = ss.localPort
            acceptJob?.cancel()
            acceptJob = scope.launch {
                while (isActive && !ss.isClosed) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    launch { handleIncomingClient(client) }
                }
            }
            registerNsdService(ss.localPort)
        }
        if (p2pServerSocket == null || p2pServerSocket?.isClosed == true) {
            runCatching {
                val p2pSs = ServerSocket(WifiDirectManager.P2P_TRANSFER_PORT)
                p2pServerSocket = p2pSs
                p2pAcceptJob?.cancel()
                p2pAcceptJob = scope.launch {
                    while (isActive && !p2pSs.isClosed) {
                        val client = runCatching { p2pSs.accept() }.getOrNull() ?: break
                        launch { handleIncomingClient(client) }
                    }
                }
            }
        }
        val session = SecurityManager.generatePairingSession(
            hostIp = getLocalLanIp(),
            port = _serverPort.value,
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
        )
        _activeSession.value = session
        return session
    }

    fun refreshPairingSession(): PairingSession {
        val port = if (_serverPort.value > 0) _serverPort.value else startServerAndAdvertise().port
        val session = SecurityManager.generatePairingSession(
            hostIp = getLocalLanIp(),
            port = port,
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
        )
        _activeSession.value = session
        return session
    }

    fun startDiscovery() {
        val mgr = nsdManager ?: return
        stopDiscovery()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType != SERVICE_TYPE && !serviceInfo.serviceType.contains("_airlinkx")) return
                if (serviceInfo.serviceName == registeredServiceName) return
                @Suppress("DEPRECATION")
                mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val host = info.host?.hostAddress ?: return
                        val peer = DiscoveredPeer(
                            id = "${host}:${info.port}",
                            displayName = info.serviceName.removePrefix("AirLinkX-"),
                            hostAddress = host,
                            port = info.port,
                            channel = TransportChannel.LAN_TCP,
                            lastSeenMs = System.currentTimeMillis()
                        )
                        val updated = (_discoveredPeers.value.filterNot { it.id == peer.id } + peer)
                            .sortedByDescending { it.lastSeenMs }
                            .take(MAX_DISCOVERED_PEERS)
                        _discoveredPeers.value = updated
                    }
                })
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _discoveredPeers.value = _discoveredPeers.value.filterNot {
                    it.displayName == serviceInfo.serviceName.removePrefix("AirLinkX-")
                }
            }
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        runCatching { mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
        discoveryTimeoutJob = scope.launch {
            delay(DISCOVERY_AUTO_STOP_MS)
            stopDiscovery()
        }
    }

    fun stopDiscovery() {
        discoveryTimeoutJob?.cancel()
        discoveryTimeoutJob = null
        discoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
    }

    private fun registerNsdService(port: Int) {
        val mgr = nsdManager ?: return
        registrationListener?.let { runCatching { mgr.unregisterService(it) } }
        val info = NsdServiceInfo().apply {
            serviceName = "AirLinkX-${Build.MODEL.take(16)}"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo) {
                registeredServiceName = nsdServiceInfo.serviceName
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(arg0: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching { mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun pauseTransfer(transferId: String) {
        pauseFlags[transferId] = true
    }

    fun cancelTransfer(transferId: String) {
        cancelFlags[transferId] = true
    }

    suspend fun sendFile(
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
            channel = peer.channel,
            peerName = peer.displayName,
            peerAddress = "${peer.hostAddress}:${peer.port}",
            localUriOrPath = staged.file?.absolutePath ?: staged.uri?.toString().orEmpty()
        )
        onTransferProgress(item)

        return try {
            runCatching {
                val expectedSha = ChunkedFileProtocol.computeSha256ForLocal(context, staged)
                item = item.copy(sha256Expected = expectedSha, status = TransferStatus.AWAITING_APPROVAL)
                onTransferProgress(item)

                val sessionKey = SecurityManager.deriveSessionAesKey(token)
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(peer.hostAddress, peer.port), 8000)
                    socket.soTimeout = 30000
                    val out = DataOutputStream(socket.getOutputStream().buffered(65536))
                    val input = DataInputStream(socket.getInputStream().buffered(65536))

                    // 1. Encrypted handshake
                    val handshake = TransferHandshake(
                        transferId = transferId,
                        token = token,
                        senderName = "${Build.MANUFACTURER} ${Build.MODEL}",
                        fileName = staged.fileName,
                        mimeType = staged.mimeType,
                        sizeBytes = staged.sizeBytes,
                        sha256 = expectedSha
                    )
                    ChunkedFileProtocol.writeEncryptedFrame(
                        out,
                        json.encodeToString(handshake).toByteArray(),
                        sessionKey
                    )

                    // 2. Read receiver consent ack
                    val ackBytes = ChunkedFileProtocol.readEncryptedFrame(input, sessionKey)
                    val ack = json.decodeFromString<TransferHandshakeAck>(ackBytes.decodeToString())
                    if (!ack.accepted) {
                        error(ack.reason.ifBlank { "Receiver rejected transfer" })
                    }

                    var offset = maxOf(resumeOffset, ack.resumeOffset).coerceIn(0L, staged.sizeBytes)
                    var lastTickMs = System.currentTimeMillis()
                    var lastEmitMs = lastTickMs
                    var bytesSinceTick = 0L
                    val chunkBuffer = ByteArray(ChunkedFileProtocol.CHUNK_SIZE_BYTES)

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

                            val read = reader.readNext(chunkBuffer)
                            if (read <= 0) break
                            ChunkedFileProtocol.writeEncryptedFrame(
                                out,
                                chunkBuffer,
                                read,
                                sessionKey,
                                flush = false
                            )
                            offset += read
                            bytesSinceTick += read

                            val now = System.currentTimeMillis()
                            val elapsed = (now - lastTickMs).coerceAtLeast(1L)
                            val speed = if (elapsed >= 250L) {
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
                            if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || offset >= staged.sizeBytes) {
                                lastEmitMs = now
                                onTransferProgress(item)
                            }
                        }
                    }

                    // Flush stream and send EOF sentinel empty frame
                    out.flush()
                    ChunkedFileProtocol.writeEncryptedFrame(out, EMPTY_BYTES, 0, sessionKey, flush = true)
                    item = item.copy(status = TransferStatus.VERIFYING, bytesTransferred = offset)
                    onTransferProgress(item)

                    // 3. Wait for receiver SHA-256 verification confirmation
                    val verifyBytes = ChunkedFileProtocol.readEncryptedFrame(input, sessionKey)
                    val verify = json.decodeFromString<TransferVerifyResult>(verifyBytes.decodeToString())
                    if (!verify.verified) {
                        error("Receiver integrity check failed: ${verify.message}")
                    }

                    item = item.copy(
                        status = TransferStatus.COMPLETED,
                        sha256Verified = verify.receiverSha256,
                        speedBytesPerSec = 0L,
                        etaSeconds = 0L
                    )
                    onTransferProgress(item)
                    item
                }
            }.onFailure { err ->
                if (item.status != TransferStatus.CANCELED && item.status != TransferStatus.PAUSED) {
                    item = item.copy(status = TransferStatus.FAILED, errorMessage = err.message ?: "Transfer error")
                    onTransferProgress(item)
                }
            }
        } finally {
            pauseFlags.remove(transferId)
            cancelFlags.remove(transferId)
        }
    }

    private suspend fun handleIncomingClient(socket: Socket) {
        val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
        val session = _activeSession.value ?: run {
            runCatching { socket.close() }
            return
        }
        val sessionKey = SecurityManager.deriveSessionAesKey(session.token)
        var currentItem: TransferItem? = null
        var stagingFile: java.io.File? = null

        try {
            socket.soTimeout = 30000
            val input = DataInputStream(socket.getInputStream().buffered(65536))
            val out = DataOutputStream(socket.getOutputStream().buffered(65536))

            val handshakeBytes = ChunkedFileProtocol.readEncryptedFrame(input, sessionKey)
            val handshake = json.decodeFromString<TransferHandshake>(handshakeBytes.decodeToString())

            val (validation, updatedSession) = SecurityManager.validatePairingAttempt(session, handshake.token)
            _activeSession.value = updatedSession
            if (validation !is SecurityManager.PairingValidationResult.Valid) {
                ChunkedFileProtocol.writeEncryptedFrame(
                    out,
                    json.encodeToString(TransferHandshakeAck(false, 0L, "Invalid or expired pairing token")).toByteArray(),
                    sessionKey
                )
                return
            }

            if (!ChunkedFileProtocol.hasEnoughStorage(context, handshake.sizeBytes)) {
                ChunkedFileProtocol.writeEncryptedFrame(
                    out,
                    json.encodeToString(TransferHandshakeAck(false, 0L, "Insufficient storage on receiver")).toByteArray(),
                    sessionKey
                )
                return
            }

            stagingFile = ChunkedFileProtocol.stagingFileFor(context, handshake.transferId)
            val existingOffset = if (stagingFile.exists() && stagingFile.length() < handshake.sizeBytes) {
                stagingFile.length()
            } else {
                0L
            }

            currentItem = TransferItem(
                id = handshake.transferId,
                fileName = SecurityManager.sanitizeFileName(handshake.fileName),
                mimeType = handshake.mimeType,
                sizeBytes = handshake.sizeBytes,
                bytesTransferred = existingOffset,
                sha256Expected = handshake.sha256,
                status = TransferStatus.AWAITING_APPROVAL,
                direction = TransferDirection.INCOMING,
                channel = TransportChannel.LAN_TCP,
                peerName = handshake.senderName,
                peerAddress = remoteIp
            )
            onTransferProgress(currentItem)

            val trusted = isPeerTrusted(remoteIp)
            val accepted = if (trusted) {
                true
            } else {
                val deferred = CompletableDeferred<Boolean>()
                _pendingConsent.value = IncomingTransferConsentRequest(handshake, remoteIp, deferred)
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
                var lastEmitMs = System.currentTimeMillis()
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
                    val now = System.currentTimeMillis()
                    if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || received >= handshake.sizeBytes) {
                        lastEmitMs = now
                        onTransferProgress(updated)
                    }
                }
            }

            val verifyingItem = currentItem!!.copy(status = TransferStatus.VERIFYING)
            currentItem = verifyingItem
            onTransferProgress(verifyingItem)

            val actualSha = SecurityManager.sha256(stagingFile)
            val matches = actualSha.equals(handshake.sha256, ignoreCase = true)
            if (!matches) {
                stagingFile.delete()
                ChunkedFileProtocol.writeEncryptedFrame(
                    out,
                    json.encodeToString(TransferVerifyResult(false, actualSha, "SHA-256 mismatch")).toByteArray(),
                    sessionKey
                )
                onTransferProgress(verifyingItem.copy(status = TransferStatus.FAILED, errorMessage = "SHA-256 mismatch"))
                return
            }

            val (destFile, isDuplicate) = ChunkedFileProtocol.resolveUniqueDestination(
                context,
                handshake.fileName,
                actualSha
            )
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
                onTransferProgress(it.copy(status = TransferStatus.FAILED, errorMessage = t.message ?: "Connection lost"))
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    fun resolveConsent(approved: Boolean) {
        _pendingConsent.value?.decision?.complete(approved)
        _pendingConsent.value = null
    }

    fun shutdown() {
        stopDiscovery()
        registrationListener?.let { runCatching { nsdManager?.unregisterService(it) } }
        registrationListener = null
        acceptJob?.cancel()
        acceptJob = null
        p2pAcceptJob?.cancel()
        p2pAcceptJob = null
        runCatching { serverSocket?.close() }
        runCatching { p2pServerSocket?.close() }
        serverSocket = null
        p2pServerSocket = null
        _serverPort.value = 0
        pauseFlags.clear()
        cancelFlags.clear()
        _pendingConsent.value?.decision?.complete(false)
        _pendingConsent.value = null
    }
}
