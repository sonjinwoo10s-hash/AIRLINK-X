package com.example.airlinkx.vision

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.example.airlinkx.core.security.SecurityManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

class HandLandmarkerModelManager(
    private val context: Context,
    private val primaryModelUrl: String = OFFICIAL_MODEL_URL,
    private val fallbackModelUrls: List<String> = listOf(PINNED_OFFICIAL_MODEL_URL),
    private val minValidSizeBytes: Long = DEFAULT_MIN_VALID_SIZE_BYTES,
    private val clientOverride: OkHttpClient? = null
) {

    companion object {
        const val MODEL_FILE_NAME = "hand_landmarker.task"
        const val MODEL_SHA_FILE_NAME = "hand_landmarker.task.sha256"
        const val OFFICIAL_MODEL_URL =
            "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task"
        const val PINNED_OFFICIAL_MODEL_URL =
            "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task"
        const val DEFAULT_MIN_VALID_SIZE_BYTES = 1_000_000L
        private const val PROGRESS_EMIT_INTERVAL_MS = 120L
        private const val MAX_SNIFF_BYTES = 512
        private const val EXPECTED_DETECTOR_ENTRY = "hand_detector.tflite"
        private const val EXPECTED_LANDMARKS_ENTRY = "hand_landmarks_detector.tflite"
    }

    enum class DownloadStatus {
        NOT_DOWNLOADED,
        DOWNLOADING,
        VERIFYING,
        READY,
        FAILED
    }

    enum class FailureReason {
        NONE,
        NETWORK_OR_HTTP,
        HTML_OR_ERROR_PAYLOAD,
        INCOMPLETE_DOWNLOAD,
        UNSUPPORTED_FORMAT,
        CHECKSUM_MISMATCH,
        INITIALIZATION_FAILED,
        UNKNOWN
    }

    sealed class ArchiveValidationResult {
        data class Valid(
            val entries: List<String>,
            val sizeBytes: Long
        ) : ArchiveValidationResult()

        data class Invalid(
            val reason: FailureReason,
            val message: String
        ) : ArchiveValidationResult()
    }

    sealed class ModelState {
        abstract val status: DownloadStatus

        data object Checking : ModelState() {
            override val status: DownloadStatus = DownloadStatus.NOT_DOWNLOADED
        }

        data class Ready(
            val source: String,
            val sizeBytes: Long,
            val sha256: String = ""
        ) : ModelState() {
            override val status: DownloadStatus = DownloadStatus.READY
        }

        data object Missing : ModelState() {
            override val status: DownloadStatus = DownloadStatus.NOT_DOWNLOADED
        }

        data class Downloading(
            val progress: Float,
            val bytesRead: Long = 0L,
            val totalBytes: Long = -1L
        ) : ModelState() {
            override val status: DownloadStatus = DownloadStatus.DOWNLOADING
        }

        data class Verifying(
            val stage: String = "Verifying MediaPipe .task archive..."
        ) : ModelState() {
            override val status: DownloadStatus = DownloadStatus.VERIFYING
        }

        data class Error(
            val message: String,
            val reason: FailureReason = FailureReason.UNKNOWN,
            val preservedValidModel: Boolean = false
        ) : ModelState() {
            override val status: DownloadStatus = DownloadStatus.FAILED
        }
    }

    private class ModelDownloadValidationException(
        val reason: FailureReason,
        override val message: String
    ) : Exception(message)

    private val _state = MutableStateFlow<ModelState>(ModelState.Checking)
    val state: StateFlow<ModelState> = _state.asStateFlow()

    private val downloadMutex = Mutex()
    private var activeDownload: CompletableDeferred<Result<File>>? = null

    private val client by lazy {
        clientOverride ?: OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .build()
    }

    fun localModelFile(): File = File(File(context.filesDir, "models"), MODEL_FILE_NAME)
    private fun localShaFile(): File = File(File(context.filesDir, "models"), MODEL_SHA_FILE_NAME)

    fun refreshStatus(force: Boolean = false): ModelState {
        val current = _state.value
        if (!force && (current is ModelState.Downloading || current is ModelState.Verifying || current is ModelState.Error)) {
            return current
        }

        val bundled = hasBundledAsset()
        if (bundled) {
            val s = ModelState.Ready("assets/$MODEL_FILE_NAME", 7_819_105L, "bundled-apk-asset")
            _state.value = s
            return s
        }

        val local = localModelFile()
        if (local.exists()) {
            val validation = validateTaskArchive(local)
            if (validation is ArchiveValidationResult.Valid) {
                val recordedSha = localShaFile().takeIf { it.exists() }?.readText()?.trim().orEmpty()
                val actualSha = SecurityManager.sha256(local)
                if (recordedSha.isNotBlank() && !recordedSha.equals(actualSha, ignoreCase = true)) {
                    local.delete()
                    localShaFile().delete()
                    val err = ModelState.Error(
                        message = "Cached model failed SHA-256 verification and was quarantined.",
                        reason = FailureReason.CHECKSUM_MISMATCH
                    )
                    _state.value = err
                    return err
                }
                if (recordedSha.isBlank()) {
                    runCatching { localShaFile().writeText(actualSha) }
                }
                val s = ModelState.Ready(local.absolutePath, local.length(), actualSha)
                _state.value = s
                return s
            } else if (validation is ArchiveValidationResult.Invalid) {
                local.delete()
                localShaFile().delete()
                if (!force && current is ModelState.Error) {
                    return current
                }
                val err = ModelState.Error(
                    message = "Removed corrupted cached model: ${validation.message}",
                    reason = validation.reason
                )
                _state.value = err
                return err
            }
        }

        // Preserve actionable error state across lifecycle resume unless a model now exists or caller forces reset
        if (!force && current is ModelState.Error) {
            return current
        }

        _state.value = ModelState.Missing
        return ModelState.Missing
    }

    fun hasBundledAsset(): Boolean {
        return runCatching {
            context.assets.open(MODEL_FILE_NAME).use { true }
        }.getOrDefault(false)
    }

    fun hasValidInstalledModel(): Boolean {
        if (hasBundledAsset()) return true
        val local = localModelFile()
        return local.exists() && validateTaskArchive(local) is ArchiveValidationResult.Valid
    }

    /**
     * Validates a MediaPipe `.task` bundle cleanly:
     * 1. Rejects HTML/XML/JSON/text error responses (even if saved with `.task`).
     * 2. Enforces minimum valid size and exact HTTP Content-Length match when known.
     * 3. Opens as random-access [ZipFile] — which handles both byte-0 `PK` ZIPs and Google's
     *    official zip-aligned MediaPipe `.task` files (2 zero padding bytes before `PK\x03\x04`).
     * 4. Confirms presence and `TFL3` FlatBuffer signature of `.tflite` HandLandmarker sub-models.
     */
    fun validateTaskArchive(
        file: File,
        expectedContentLength: Long = -1L
    ): ArchiveValidationResult {
        if (!file.exists()) {
            return ArchiveValidationResult.Invalid(
                FailureReason.INCOMPLETE_DOWNLOAD,
                "Model file does not exist."
            )
        }
        val length = file.length()
        if (length == 0L) {
            return ArchiveValidationResult.Invalid(
                FailureReason.INCOMPLETE_DOWNLOAD,
                "Downloaded file is empty (0 bytes)."
            )
        }

        val sniffBytes = runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(MAX_SNIFF_BYTES)
                val read = input.read(buf)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            }
        }.getOrNull() ?: return ArchiveValidationResult.Invalid(
            FailureReason.INCOMPLETE_DOWNLOAD,
            "Unable to read downloaded model file."
        )

        if (looksLikeTextOrErrorPayload(sniffBytes)) {
            return ArchiveValidationResult.Invalid(
                FailureReason.HTML_OR_ERROR_PAYLOAD,
                "Server returned an HTML/JSON/text error page instead of a MediaPipe .task model."
            )
        }

        if (expectedContentLength > 0L && length != expectedContentLength) {
            return ArchiveValidationResult.Invalid(
                FailureReason.INCOMPLETE_DOWNLOAD,
                "Incomplete download: received $length bytes of $expectedContentLength expected bytes."
            )
        }

        if (length < minValidSizeBytes) {
            return ArchiveValidationResult.Invalid(
                FailureReason.INCOMPLETE_DOWNLOAD,
                "Downloaded model appears truncated ($length bytes; minimum expected $minValidSizeBytes bytes)."
            )
        }

        return try {
            ZipFile(file).use { zip ->
                val fileEntries = zip.entries().asSequence()
                    .filter { !it.isDirectory }
                    .toList()
                if (fileEntries.isEmpty()) {
                    return ArchiveValidationResult.Invalid(
                        FailureReason.UNSUPPORTED_FORMAT,
                        "Archive contains no model entries."
                    )
                }

                val tfliteEntries = fileEntries.filter {
                    it.name.endsWith(".tflite", ignoreCase = true) && it.size > 0
                }
                if (tfliteEntries.isEmpty()) {
                    return ArchiveValidationResult.Invalid(
                        FailureReason.UNSUPPORTED_FORMAT,
                        "Unsupported model archive: no .tflite models found inside .task bundle."
                    )
                }

                val entryNames = tfliteEntries.map { it.name }
                val hasDetector = entryNames.any { it.endsWith(EXPECTED_DETECTOR_ENTRY, ignoreCase = true) }
                val hasLandmarks = entryNames.any { it.endsWith(EXPECTED_LANDMARKS_ENTRY, ignoreCase = true) }
                if (!hasDetector || !hasLandmarks) {
                    return ArchiveValidationResult.Invalid(
                        FailureReason.UNSUPPORTED_FORMAT,
                        "Incompatible MediaPipe model bundle: expected $EXPECTED_DETECTOR_ENTRY and $EXPECTED_LANDMARKS_ENTRY, found ${entryNames.joinToString()}."
                    )
                }

                // Verify TFLite FlatBuffer magic ("TFL3" at offset 4..7) & entry readability
                for (entry in tfliteEntries) {
                    val header = ByteArray(16)
                    val read = zip.getInputStream(entry).use { stream ->
                        var totalRead = 0
                        while (totalRead < header.size) {
                            val r = stream.read(header, totalRead, header.size - totalRead)
                            if (r <= 0) break
                            totalRead += r
                        }
                        totalRead
                    }
                    val hasTfl3Magic = read >= 8 &&
                        header[4] == 'T'.code.toByte() &&
                        header[5] == 'F'.code.toByte() &&
                        header[6] == 'L'.code.toByte() &&
                        header[7] == '3'.code.toByte()
                    if (!hasTfl3Magic) {
                        return ArchiveValidationResult.Invalid(
                            FailureReason.UNSUPPORTED_FORMAT,
                            "Invalid TensorFlow Lite payload signature in ${entry.name}."
                        )
                    }
                }

                ArchiveValidationResult.Valid(
                    entries = fileEntries.map { it.name },
                    sizeBytes = length
                )
            }
        } catch (t: Throwable) {
            ArchiveValidationResult.Invalid(
                FailureReason.UNSUPPORTED_FORMAT,
                "Unsupported model container format: could not open MediaPipe .task archive (${t.message ?: "invalid ZIP"})."
            )
        }
    }

    fun hasValidTaskArchiveHeader(file: File): Boolean {
        return validateTaskArchive(file) is ArchiveValidationResult.Valid
    }

    private fun looksLikeTextOrErrorPayload(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        val textPrefix = bytes.decodeToString()
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            .lowercase()
        return textPrefix.startsWith("<!doctype") ||
            textPrefix.startsWith("<html") ||
            textPrefix.startsWith("<head") ||
            textPrefix.startsWith("<?xml") ||
            textPrefix.startsWith("<error") ||
            textPrefix.startsWith("{") ||
            textPrefix.startsWith("[") ||
            textPrefix.startsWith("error:")
    }

    fun deleteLocalModel(): Boolean {
        val local = localModelFile()
        val sha = localShaFile()
        val removed = !local.exists() || local.delete()
        if (sha.exists()) sha.delete()
        refreshStatus(force = true)
        return removed
    }

    fun openModelFileDescriptor(): ParcelFileDescriptor? {
        if (hasBundledAsset()) return null
        val file = localModelFile()
        if (!file.exists()) return null
        val expectedSha = localShaFile().takeIf { it.exists() }?.readText()?.trim().orEmpty()
        if (expectedSha.isNotBlank() && !SecurityManager.sha256(file).equals(expectedSha, ignoreCase = true)) {
            deleteLocalModel()
            return null
        }
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull()
    }

    fun loadModelByteBuffer(): ByteBuffer? {
        if (hasBundledAsset()) {
            runCatching {
                context.assets.openFd(MODEL_FILE_NAME).use { afd ->
                    FileInputStream(afd.fileDescriptor).use { fis ->
                        return fis.channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
                    }
                }
            }
            return runCatching {
                context.assets.open(MODEL_FILE_NAME).use { input ->
                    val bytes = input.readBytes()
                    val direct = ByteBuffer.allocateDirect(bytes.size)
                    direct.put(bytes)
                    direct.flip()
                    direct
                }
            }.getOrNull()
        }
        val file = localModelFile()
        if (!file.exists() || validateTaskArchive(file) !is ArchiveValidationResult.Valid) return null
        val expectedSha = localShaFile().takeIf { it.exists() }?.readText()?.trim().orEmpty()
        if (expectedSha.isNotBlank() && !SecurityManager.sha256(file).equals(expectedSha, ignoreCase = true)) {
            deleteLocalModel()
            return null
        }
        return runCatching {
            FileInputStream(file).use { fis ->
                val channel = fis.channel
                channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
            }
        }.getOrNull()
    }

    fun reportInitializationFailure(cause: Throwable?): ModelState.Error {
        val message = "Model initialization failure: ${cause?.message ?: "MediaPipe HandLandmarker could not open the model."}"
        val err = ModelState.Error(
            message = message,
            reason = FailureReason.INITIALIZATION_FAILED,
            preservedValidModel = hasValidInstalledModel()
        )
        _state.value = err
        return err
    }

    suspend fun downloadOfficialModel(
        expectedSha256: String? = null,
        forceRedownload: Boolean = false
    ): Result<File> {
        val existingInFlight = downloadMutex.withLock { activeDownload }
        if (existingInFlight != null) {
            return existingInFlight.await()
        }

        val deferred = CompletableDeferred<Result<File>>()
        val startedHere = downloadMutex.withLock {
            val race = activeDownload
            if (race != null) {
                null
            } else {
                activeDownload = deferred
                deferred
            }
        }
        if (startedHere == null) {
            return downloadMutex.withLock { activeDownload }?.await()
                ?: Result.failure(IllegalStateException("Concurrent model download already finished"))
        }

        return try {
            val result = executeDownload(expectedSha256 = expectedSha256, forceRedownload = forceRedownload)
            deferred.complete(result)
            result
        } catch (t: Throwable) {
            val failure = Result.failure<File>(t)
            deferred.complete(failure)
            failure
        } finally {
            downloadMutex.withLock {
                if (activeDownload === deferred) {
                    activeDownload = null
                }
            }
        }
    }

    private suspend fun executeDownload(
        expectedSha256: String?,
        forceRedownload: Boolean
    ): Result<File> = withContext(Dispatchers.IO) {
        val targetFile = localModelFile()
        val shaFile = localShaFile()
        val hadValidExisting = targetFile.exists() && validateTaskArchive(targetFile) is ArchiveValidationResult.Valid

        if (!forceRedownload && hadValidExisting) {
            val recordedSha = shaFile.takeIf { it.exists() }?.readText()?.trim().orEmpty()
            val actualSha = SecurityManager.sha256(targetFile)
            val matchesExpected = expectedSha256.isNullOrBlank() || actualSha.equals(expectedSha256, ignoreCase = true)
            val matchesSidecar = recordedSha.isBlank() || recordedSha.equals(actualSha, ignoreCase = true)
            if (matchesExpected && matchesSidecar) {
                if (recordedSha.isBlank()) runCatching { shaFile.writeText(actualSha) }
                _state.value = ModelState.Ready(targetFile.absolutePath, targetFile.length(), actualSha)
                return@withContext Result.success(targetFile)
            }
        }

        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val tmpFile = File(dir, "$MODEL_FILE_NAME.tmp")
        tmpFile.delete()
        _state.value = ModelState.Downloading(progress = 0f, bytesRead = 0L, totalBytes = -1L)

        val candidateUrls = listOf(primaryModelUrl) + fallbackModelUrls.filter { it != primaryModelUrl }
        var lastException: ModelDownloadValidationException? = null

        for ((index, url) in candidateUrls.withIndex()) {
            try {
                var expectedLength = -1L
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/octet-stream, */*")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw ModelDownloadValidationException(
                            FailureReason.NETWORK_OR_HTTP,
                            "Invalid server response (HTTP ${response.code}): ${response.message.ifBlank { "request failed" }}"
                        )
                    }
                    val contentType = response.header("Content-Type")?.lowercase().orEmpty()
                    if (isHtmlOrErrorContentType(contentType)) {
                        throw ModelDownloadValidationException(
                            FailureReason.HTML_OR_ERROR_PAYLOAD,
                            "Server returned $contentType instead of a binary MediaPipe .task archive."
                        )
                    }

                    val body = response.body ?: throw ModelDownloadValidationException(
                        FailureReason.NETWORK_OR_HTTP,
                        "Empty response body from model server."
                    )
                    val total = body.contentLength()
                    expectedLength = total

                    var lastEmitMs = 0L
                    var lastPct = -1
                    body.byteStream().use { input ->
                        tmpFile.outputStream().buffered().use { output ->
                            val buf = ByteArray(32 * 1024)
                            var copied = 0L
                            var firstChunkSniffed = false
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                if (!firstChunkSniffed && read > 0) {
                                    firstChunkSniffed = true
                                    if (looksLikeTextOrErrorPayload(buf.copyOf(minOf(read, MAX_SNIFF_BYTES)))) {
                                        throw ModelDownloadValidationException(
                                            FailureReason.HTML_OR_ERROR_PAYLOAD,
                                            "Received HTML/JSON error payload instead of MediaPipe .task model."
                                        )
                                    }
                                }
                                output.write(buf, 0, read)
                                copied += read
                                val now = SystemClock.elapsedRealtime()
                                if (total > 0L) {
                                    val pct = ((copied * 100L) / total).toInt().coerceIn(0, 99)
                                    if (pct != lastPct && now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                                        lastPct = pct
                                        lastEmitMs = now
                                        _state.value = ModelState.Downloading(
                                            progress = (copied.toFloat() / total).coerceIn(0f, 0.99f),
                                            bytesRead = copied,
                                            totalBytes = total
                                        )
                                    }
                                } else if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                                    lastEmitMs = now
                                    _state.value = ModelState.Downloading(
                                        progress = -1f,
                                        bytesRead = copied,
                                        totalBytes = -1L
                                    )
                                }
                            }
                        }
                    }
                }

                _state.value = ModelState.Verifying("Checking downloaded file completeness & MediaPipe .task bundle...")
                when (val validation = validateTaskArchive(tmpFile, expectedContentLength = expectedLength)) {
                    is ArchiveValidationResult.Invalid -> {
                        throw ModelDownloadValidationException(validation.reason, validation.message)
                    }
                    is ArchiveValidationResult.Valid -> Unit
                }

                _state.value = ModelState.Verifying("Computing SHA-256 integrity digest...")
                val computedSha = SecurityManager.sha256(tmpFile)
                if (!expectedSha256.isNullOrBlank() && !computedSha.equals(expectedSha256, ignoreCase = true)) {
                    throw ModelDownloadValidationException(
                        FailureReason.CHECKSUM_MISMATCH,
                        "SHA-256 checksum mismatch for downloaded model."
                    )
                }

                // Atomic promotion only after full verification succeeds; existing working model remains untouched until here
                val backupFile = File(dir, "$MODEL_FILE_NAME.bak")
                if (targetFile.exists()) {
                    backupFile.delete()
                    if (!targetFile.renameTo(backupFile)) {
                        targetFile.copyTo(backupFile, overwrite = true)
                        targetFile.delete()
                    }
                }
                val promoted = tmpFile.renameTo(targetFile) || runCatching {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                    true
                }.getOrDefault(false)

                if (!promoted || !targetFile.exists()) {
                    if (backupFile.exists()) backupFile.renameTo(targetFile)
                    throw ModelDownloadValidationException(
                        FailureReason.UNKNOWN,
                        "Failed to finalize model file in app storage."
                    )
                }
                backupFile.delete()
                shaFile.writeText(computedSha)
                _state.value = ModelState.Ready(targetFile.absolutePath, targetFile.length(), computedSha)
                return@withContext Result.success(targetFile)
            } catch (e: ModelDownloadValidationException) {
                tmpFile.delete()
                lastException = e
                val shouldRetryNextUrl = index < candidateUrls.lastIndex &&
                    e.reason == FailureReason.NETWORK_OR_HTTP
                if (!shouldRetryNextUrl) break
            } catch (io: IOException) {
                tmpFile.delete()
                lastException = ModelDownloadValidationException(
                    FailureReason.NETWORK_OR_HTTP,
                    "Network error while downloading model: ${io.message ?: io.javaClass.simpleName}"
                )
                if (index >= candidateUrls.lastIndex) break
            } catch (t: Throwable) {
                tmpFile.delete()
                lastException = ModelDownloadValidationException(
                    FailureReason.UNKNOWN,
                    t.message ?: "Unexpected failure downloading model"
                )
                break
            }
        }

        tmpFile.delete()
        val err = lastException ?: ModelDownloadValidationException(
            FailureReason.UNKNOWN,
            "Model download failed"
        )
        _state.value = ModelState.Error(
            message = err.message,
            reason = err.reason,
            preservedValidModel = hadValidExisting
        )
        Result.failure(err)
    }

    private fun isHtmlOrErrorContentType(contentType: String): Boolean {
        if (contentType.isBlank()) return false
        return contentType.contains("text/html") ||
            contentType.contains("application/xhtml") ||
            contentType.contains("application/json") ||
            contentType.contains("text/plain") ||
            contentType.contains("application/xml") ||
            contentType.contains("text/xml")
    }
}
