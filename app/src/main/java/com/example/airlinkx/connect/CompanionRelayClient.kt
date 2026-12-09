package com.example.airlinkx.connect

import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

enum class CompanionRelayStatus {
    DISCONNECTED,
    CONNECTING,
    JOINED,
    ERROR
}

@Serializable
data class CompanionRelayMessage(
    val type: String,
    val sender: String = "",
    val content: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class CompanionRelayState(
    val status: CompanionRelayStatus = CompanionRelayStatus.DISCONNECTED,
    val serverUrl: String = "",
    val roomId: String = "",
    val peerCount: Int = 0,
    val lastError: String? = null,
    val messages: List<CompanionRelayMessage> = emptyList()
)

/**
 * WebSocket client integrating directly with `companion-server/src/index.js`:
 * - Sends `{ "type": "join", "room": "<roomId>", "secret": "<sharedSecret>" }`
 * - Handles `{ "type": "joined", "room": "...", "peerCount": N }` and `{ "type": "error", "code": "...", "message": "..." }`
 * - Relays JSON offers/signals/messages to all other peers in the room and reconnects gracefully with backoff.
 */
class CompanionRelayClient {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    private val _state = MutableStateFlow(CompanionRelayState())
    val state: StateFlow<CompanionRelayState> = _state.asStateFlow()

    private var webSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var shouldStayConnected = false
    private var backoffMs = 1500L
    private var configuredUrl = ""
    private var configuredRoom = ""
    private var configuredSecret = ""

    fun normalizeWebSocketUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        return when {
            trimmed.startsWith("ws://", ignoreCase = true) || trimmed.startsWith("wss://", ignoreCase = true) -> trimmed
            trimmed.startsWith("https://", ignoreCase = true) -> "wss://" + trimmed.removePrefix("https://")
            trimmed.startsWith("http://", ignoreCase = true) -> "ws://" + trimmed.removePrefix("http://")
            else -> "ws://$trimmed"
        }
    }

    fun buildJoinPayload(room: String, secret: String): String {
        val safeRoom = room.trim().take(64)
        val safeSecret = secret.trim()
        return buildJsonObject {
            put("type", "join")
            put("room", safeRoom)
            if (safeSecret.isNotBlank()) {
                put("secret", safeSecret)
            }
        }.toString()
    }

    fun connect(serverUrl: String, roomId: String, sharedSecret: String = "") {
        val normalizedUrl = normalizeWebSocketUrl(serverUrl)
        val cleanRoom = roomId.trim().take(64)
        if (normalizedUrl.isBlank() || cleanRoom.isBlank()) {
            _state.value = _state.value.copy(
                status = CompanionRelayStatus.ERROR,
                lastError = "Server URL and Room ID are required"
            )
            return
        }
        configuredUrl = normalizedUrl
        configuredRoom = cleanRoom
        configuredSecret = sharedSecret.trim()
        shouldStayConnected = true
        backoffMs = 1500L
        reconnectJob?.cancel()
        openSocket()
    }

    private fun openSocket() {
        webSocket?.close(1000, "Reconnecting")
        _state.value = _state.value.copy(
            status = CompanionRelayStatus.CONNECTING,
            serverUrl = configuredUrl,
            roomId = configuredRoom,
            lastError = null
        )

        val request = runCatching { Request.Builder().url(configuredUrl).build() }.getOrElse { err ->
            _state.value = _state.value.copy(
                status = CompanionRelayStatus.ERROR,
                lastError = err.message ?: "Invalid WebSocket URL"
            )
            return
        }

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                backoffMs = 1500L
                ws.send(buildJoinPayload(configuredRoom, configuredSecret))
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleIncomingJson(text)
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                _state.value = _state.value.copy(
                    status = CompanionRelayStatus.ERROR,
                    lastError = t.message ?: "Companion connection failed"
                )
                scheduleReconnect()
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (code == 4001) {
                    shouldStayConnected = false
                    _state.value = _state.value.copy(
                        status = CompanionRelayStatus.ERROR,
                        lastError = "Unauthorized: Invalid companion shared secret"
                    )
                    return
                }
                if (shouldStayConnected) {
                    scheduleReconnect()
                } else {
                    _state.value = _state.value.copy(status = CompanionRelayStatus.DISCONNECTED, peerCount = 0)
                }
            }
        })
    }

    internal fun handleIncomingJson(rawText: String) {
        val obj = runCatching { json.parseToJsonElement(rawText).jsonObject }.getOrNull() ?: return
        val type = obj["type"]?.jsonPrimitive?.content ?: return
        when (type) {
            "joined" -> {
                val count = obj["peerCount"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1
                _state.value = _state.value.copy(
                    status = CompanionRelayStatus.JOINED,
                    peerCount = count,
                    lastError = null
                )
            }
            "error" -> {
                val msg = obj["message"]?.jsonPrimitive?.content ?: "Relay server error"
                val code = obj["code"]?.jsonPrimitive?.content.orEmpty()
                if (code == "UNAUTHORIZED") {
                    shouldStayConnected = false
                }
                _state.value = _state.value.copy(
                    status = CompanionRelayStatus.ERROR,
                    lastError = msg
                )
            }
            else -> {
                val sender = obj["sender"]?.jsonPrimitive?.content ?: "Peer"
                val content = obj["content"]?.jsonPrimitive?.content
                    ?: obj["fileName"]?.jsonPrimitive?.content
                    ?: rawText
                val msg = CompanionRelayMessage(type = type, sender = sender, content = content)
                _state.value = _state.value.copy(
                    messages = (_state.value.messages + msg).takeLast(50)
                )
            }
        }
    }

    fun sendRelayNote(content: String): Boolean {
        val ws = webSocket ?: return false
        if (_state.value.status != CompanionRelayStatus.JOINED || content.isBlank()) return false
        val safeSender = "${Build.MANUFACTURER} ${Build.MODEL}"
        val cleanContent = content.trim()
        val payload = buildJsonObject {
            put("type", "message")
            put("sender", safeSender)
            put("content", cleanContent)
        }.toString()
        val sent = ws.send(payload)
        if (sent) {
            _state.value = _state.value.copy(
                messages = (_state.value.messages + CompanionRelayMessage("self", "Me", cleanContent)).takeLast(50)
            )
        }
        return sent
    }

    fun announceBrowserOffer(browserUrl: String, fileCount: Int): Boolean {
        val ws = webSocket ?: return false
        if (_state.value.status != CompanionRelayStatus.JOINED) return false
        val safeSender = "${Build.MANUFACTURER} ${Build.MODEL}"
        val payload = buildJsonObject {
            put("type", "offer")
            put("sender", safeSender)
            put("content", "$fileCount file(s) ready at $browserUrl")
        }.toString()
        return ws.send(payload)
    }

    private fun scheduleReconnect() {
        if (!shouldStayConnected) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(16_000L)
            if (shouldStayConnected) {
                openSocket()
            }
        }
    }

    fun disconnect() {
        shouldStayConnected = false
        reconnectJob?.cancel()
        reconnectJob = null
        runCatching { webSocket?.close(1000, "User disconnected") }
        webSocket = null
        _state.value = _state.value.copy(
            status = CompanionRelayStatus.DISCONNECTED,
            peerCount = 0,
            lastError = null
        )
    }
}
