package com.example.airlinkx.connect

import android.content.Context
import android.os.Build
import com.example.airlinkx.core.domain.PairingSession
import com.example.airlinkx.core.security.SecurityManager
import com.example.airlinkx.transfer.ChunkedFileProtocol
import com.example.airlinkx.transfer.StagedLocalFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class BrowserTransferOffer(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val status: String // PENDING_APPROVAL, APPROVED, REJECTED, DOWNLOADED
)

data class BrowserServerState(
    val isRunning: Boolean = false,
    val url: String = "",
    val pinCode: String = "",
    val token: String = "",
    val expiresAtMs: Long = 0L,
    val connectedBrowsersCount: Int = 0,
    val offers: List<BrowserTransferOffer> = emptyList(),
    val lastError: String? = null
)

/**
 * Embedded LAN HTTP/1.1 Browser Receiver server so Windows, macOS, Linux, Android, and iOS browsers
 * can pair, approve incoming transfers, verify SHA-256 checksums, and download files without any app install.
 */
class BrowserReceiverServer(private val context: Context) {

    companion object {
        private const val MAX_HEADER_LINES = 64
        private const val MAX_STAGED_OFFERS = 64
        private const val MAX_SEEN_CLIENTS = 128
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow(BrowserServerState())
    val state: StateFlow<BrowserServerState> = _state.asStateFlow()

    private val stagedItems = ConcurrentHashMap<String, StagedLocalFile>()
    private val offerMap = ConcurrentHashMap<String, BrowserTransferOffer>()
    private val seenClients = ConcurrentHashMap.newKeySet<String>()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var activeSession: PairingSession? = null

    @Volatile
    private var cachedHtmlDeviceName: String? = null
    @Volatile
    private var cachedHtmlBytes: ByteArray? = null

    fun start(lanIp: String): PairingSession {
        stop()
        val ss = ServerSocket(0)
        serverSocket = ss
        val session = SecurityManager.generatePairingSession(
            hostIp = lanIp,
            port = ss.localPort,
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
        )
        activeSession = session
        val url = "http://$lanIp:${ss.localPort}/?token=${session.token}"
        _state.value = BrowserServerState(
            isRunning = true,
            url = url,
            pinCode = session.pinCode,
            token = session.token,
            expiresAtMs = session.expiresAtMs,
            offers = offerMap.values.toList()
        )
        acceptJob = scope.launch {
            while (isActive && !ss.isClosed) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                launch { handleHttpRequest(client) }
            }
        }
        return session
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        seenClients.clear()
        _state.value = _state.value.copy(isRunning = false, connectedBrowsersCount = 0)
    }

    fun publishStagedFile(staged: StagedLocalFile): BrowserTransferOffer {
        if (offerMap.size >= MAX_STAGED_OFFERS) {
            val oldestKey = offerMap.keys.firstOrNull()
            if (oldestKey != null) {
                offerMap.remove(oldestKey)
                stagedItems.remove(oldestKey)
            }
        }
        val sha = ChunkedFileProtocol.computeSha256ForLocal(context, staged)
        val offer = BrowserTransferOffer(
            id = staged.id,
            fileName = staged.fileName,
            mimeType = staged.mimeType,
            sizeBytes = staged.sizeBytes,
            sha256 = sha,
            status = "PENDING_APPROVAL"
        )
        stagedItems[staged.id] = staged
        offerMap[staged.id] = offer
        _state.value = _state.value.copy(offers = offerMap.values.toList())
        return offer
    }

    fun unpublishStagedFile(stagedId: String) {
        val removedOffer = offerMap.remove(stagedId)
        stagedItems.remove(stagedId)
        if (removedOffer != null) {
            _state.value = _state.value.copy(offers = offerMap.values.toList())
        }
    }

    private fun getCachedHtmlBytes(deviceName: String): ByteArray {
        val existing = cachedHtmlBytes
        if (existing != null && cachedHtmlDeviceName == deviceName) {
            return existing
        }
        val bytes = buildReceiverWebHtml(deviceName).toByteArray(Charsets.UTF_8)
        cachedHtmlDeviceName = deviceName
        cachedHtmlBytes = bytes
        return bytes
    }

    private fun handleHttpRequest(socket: Socket) {
        try {
            socket.soTimeout = 10000
            val clientIp = socket.inetAddress?.hostAddress ?: "browser"
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8), 8192)
            val requestLine = reader.readLine() ?: return
            if (requestLine.length > 4096) return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val fullTarget = parts[1]
            // Drain bounded headers to prevent unbounded memory consumption
            var headerLines = 0
            while (headerLines < MAX_HEADER_LINES) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                headerLines++
            }

            val path = fullTarget.substringBefore('?')
            val query = fullTarget.substringAfter('?', "")
            val params = if (query.isEmpty()) {
                emptyMap()
            } else {
                query.split("&").mapNotNull { kv ->
                    val idx = kv.indexOf('=')
                    if (idx > 0) {
                        URLDecoder.decode(kv.substring(0, idx), "UTF-8") to URLDecoder.decode(kv.substring(idx + 1), "UTF-8")
                    } else null
                }.toMap()
            }

            val providedToken = params["token"].orEmpty()
            val session = activeSession

            val out = BufferedOutputStream(socket.getOutputStream(), 65536)

            if (path == "/" || path == "/index.html") {
                val htmlBytes = getCachedHtmlBytes(session?.deviceName ?: "AirLink X")
                writeHttpResponse(out, 200, "text/html; charset=utf-8", htmlBytes)
                return
            }

            if (session == null) {
                writeHttpResponse(out, 403, "application/json", """{"error":"Server session inactive"}""".toByteArray())
                return
            }
            val (validation, updated) = SecurityManager.validatePairingAttempt(session, providedToken)
            activeSession = updated
            if (validation !is SecurityManager.PairingValidationResult.Valid) {
                writeHttpResponse(out, 401, "application/json", """{"error":"Invalid or expired token/PIN"}""".toByteArray())
                return
            }

            if (seenClients.size < MAX_SEEN_CLIENTS && seenClients.add(clientIp)) {
                _state.value = _state.value.copy(connectedBrowsersCount = seenClients.size)
            }

            when {
                method == "GET" && path == "/api/offers" -> {
                    val body = json.encodeToString(offerMap.values.toList())
                    writeHttpResponse(out, 200, "application/json; charset=utf-8", body.toByteArray())
                }
                method == "POST" && path.startsWith("/api/approve/") -> {
                    val id = path.removePrefix("/api/approve/")
                    offerMap[id]?.let { existing ->
                        offerMap[id] = existing.copy(status = "APPROVED")
                        _state.value = _state.value.copy(offers = offerMap.values.toList())
                    }
                    writeHttpResponse(out, 200, "application/json", """{"ok":true}""".toByteArray())
                }
                method == "POST" && path.startsWith("/api/reject/") -> {
                    val id = path.removePrefix("/api/reject/")
                    offerMap[id]?.let { existing ->
                        offerMap[id] = existing.copy(status = "REJECTED")
                        _state.value = _state.value.copy(offers = offerMap.values.toList())
                    }
                    writeHttpResponse(out, 200, "application/json", """{"ok":true}""".toByteArray())
                }
                method == "GET" && path.startsWith("/download/") -> {
                    val id = path.removePrefix("/download/")
                    val offer = offerMap[id]
                    val staged = stagedItems[id]
                    if (offer == null || staged == null || offer.status == "PENDING_APPROVAL" || offer.status == "REJECTED") {
                        writeHttpResponse(out, 403, "application/json", """{"error":"Transfer not approved"}""".toByteArray())
                        return
                    }
                    streamFileDownload(out, staged, offer)
                    offerMap[id] = offer.copy(status = "DOWNLOADED")
                    _state.value = _state.value.copy(offers = offerMap.values.toList())
                }
                else -> {
                    writeHttpResponse(out, 404, "application/json", """{"error":"Not found"}""".toByteArray())
                }
            }
        } catch (_: Throwable) {
            // Safe socket teardown
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun streamFileDownload(out: BufferedOutputStream, staged: StagedLocalFile, offer: BrowserTransferOffer) {
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: ${staged.mimeType}\r\n")
            append("Content-Length: ${staged.sizeBytes}\r\n")
            append("Content-Disposition: attachment; filename=\"${staged.fileName}\"\r\n")
            append("X-AirLink-SHA256: ${offer.sha256}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))

        val inputStream = staged.file?.inputStream()
            ?: staged.uri?.let { context.contentResolver.openInputStream(it) }
        inputStream?.use { raw ->
            val buf = BufferedInputStream(raw, 65536)
            val chunk = ByteArray(65536)
            var read: Int
            while (buf.read(chunk).also { read = it } != -1) {
                if (read > 0) out.write(chunk, 0, read)
            }
        }
        out.flush()
    }

    private fun writeHttpResponse(out: BufferedOutputStream, status: Int, contentType: String, body: ByteArray) {
        val reason = when (status) {
            200 -> "OK"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            else -> "Not Found"
        }
        val headers = "HTTP/1.1 $status $reason\r\nContent-Type: $contentType\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    private fun buildReceiverWebHtml(deviceName: String): String = """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>AIRLINK X — Browser Receiver</title>
<style>
  body { margin:0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background:#060D1B; color:#F8FAFC; }
  .wrap { max-width:720px; margin:0 auto; padding:24px; }
  .card { background:#0B162C; border:1px solid #1E3A5F; border-radius:16px; padding:20px; margin-bottom:16px; }
  .brand { color:#22D3EE; font-weight:700; letter-spacing:1px; font-size:13px; }
  h1 { margin:6px 0 4px; font-size:22px; }
  .muted { color:#94A3B8; font-size:13px; }
  input, button { padding:11px 14px; border-radius:10px; border:1px solid #1E3A5F; font-size:14px; }
  input { background:#060D1B; color:#F8FAFC; width:200px; }
  button { background:#22D3EE; color:#060D1B; font-weight:700; cursor:pointer; border:none; }
  button.sec { background:#172A4A; color:#E2E8F0; border:1px solid #2A4B7C; }
  .row { display:flex; gap:10px; align-items:center; flex-wrap:wrap; margin-top:10px; }
  .hash { font-family:monospace; font-size:11px; color:#38BDF8; word-break:break-all; }
</style>
</head>
<body>
<div class="wrap">
  <div class="card">
    <div class="brand">AIRLINK X • UNIVERSAL BROWSER RECEIVER</div>
    <h1>Connected Sender: $deviceName</h1>
    <div class="muted">Cross-platform LAN receiver (Windows / macOS / Linux / Android / iOS). Approve files below and verify SHA-256.</div>
    <div class="row">
      <input id="tok" placeholder="Enter 6-digit PIN or Token" />
      <button onclick="saveToken()">Pair / Refresh</button>
    </div>
    <div id="err" class="muted" style="color:#FB7185;margin-top:8px;"></div>
  </div>
  <div id="offers"></div>
</div>
<script>
  const urlParams = new URLSearchParams(location.search);
  if (urlParams.get('token')) document.getElementById('tok').value = urlParams.get('token');
  function tok() { return encodeURIComponent(document.getElementById('tok').value.trim()); }
  function saveToken() { poll(); }
  async function act(id, action) {
    await fetch('/api/' + action + '/' + encodeURIComponent(id) + '?token=' + tok(), { method: 'POST' });
    poll();
  }
  function esc(s) { return String(s).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }
  async function poll() {
    if (!document.getElementById('tok').value.trim()) return;
    try {
      const r = await fetch('/api/offers?token=' + tok());
      if (!r.ok) { document.getElementById('err').textContent = 'Invalid or expired PIN/token.'; return; }
      document.getElementById('err').textContent = '';
      const list = await r.json();
      const box = document.getElementById('offers');
      if (!list.length) { box.innerHTML = '<div class="card muted">No files staged yet on sender.</div>'; return; }
      box.innerHTML = list.map(o =>
        '<div class="card">' +
        '<div><strong>' + esc(o.fileName) + '</strong> (' + (o.sizeBytes/1024).toFixed(1) + ' KB) — <span>' + esc(o.status) + '</span></div>' +
        '<div class="hash">SHA-256: ' + esc(o.sha256) + '</div>' +
        '<div class="row">' +
        (o.status === 'PENDING_APPROVAL'
          ? '<button onclick="act(\'' + esc(o.id) + '\',\'approve\')">Approve</button><button class="sec" onclick="act(\'' + esc(o.id) + '\',\'reject\')">Reject</button>'
          : (o.status === 'APPROVED' || o.status === 'DOWNLOADED'
              ? '<a href="/download/' + encodeURIComponent(o.id) + '?token=' + tok() + '"><button>Download Verified File</button></a>'
              : '<span class="muted">Rejected</span>')) +
        '</div></div>'
      ).join('');
    } catch (e) { document.getElementById('err').textContent = e.message; }
  }
  setInterval(poll, 2000);
  poll();
</script>
</body>
</html>
    """.trimIndent()
}
