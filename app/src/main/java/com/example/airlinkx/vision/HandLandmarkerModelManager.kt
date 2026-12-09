package com.example.airlinkx.vision

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.TimeUnit

class HandLandmarkerModelManager(private val context: Context) {

    companion object {
        const val MODEL_FILE_NAME = "hand_landmarker.task"
        const val OFFICIAL_MODEL_URL =
            "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task"
        private const val MIN_VALID_SIZE_BYTES = 1_000_000L
        private const val PROGRESS_EMIT_INTERVAL_MS = 120L
    }

    sealed class ModelState {
        data object Checking : ModelState()
        data class Ready(val source: String, val sizeBytes: Long) : ModelState()
        data object Missing : ModelState()
        data class Downloading(val progress: Float) : ModelState()
        data class Error(val message: String) : ModelState()
    }

    private val _state = MutableStateFlow<ModelState>(ModelState.Checking)
    val state: StateFlow<ModelState> = _state.asStateFlow()

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private fun localModelFile(): File = File(File(context.filesDir, "models"), MODEL_FILE_NAME)

    fun refreshStatus(): ModelState {
        val bundled = hasBundledAsset()
        if (bundled) {
            val s = ModelState.Ready("assets/$MODEL_FILE_NAME", 7_500_000L)
            _state.value = s
            return s
        }
        val local = localModelFile()
        if (local.exists() && local.length() >= MIN_VALID_SIZE_BYTES) {
            val s = ModelState.Ready(local.absolutePath, local.length())
            _state.value = s
            return s
        }
        _state.value = ModelState.Missing
        return ModelState.Missing
    }

    fun hasBundledAsset(): Boolean {
        return runCatching {
            context.assets.open(MODEL_FILE_NAME).use { true }
        }.getOrDefault(false)
    }

    fun loadModelByteBuffer(): ByteBuffer? {
        if (hasBundledAsset()) {
            // Prefer memory-mapped AssetFileDescriptor if stored uncompressed; otherwise stream in 32KB chunks
            runCatching {
                context.assets.openFd(MODEL_FILE_NAME).use { afd ->
                    FileInputStream(afd.fileDescriptor).use { fis ->
                        return fis.channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
                    }
                }
            }
            return runCatching {
                context.assets.open(MODEL_FILE_NAME).use { input ->
                    val size = input.available().coerceAtLeast(1)
                    val direct = ByteBuffer.allocateDirect(size)
                    val buf = ByteArray(32 * 1024)
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        if (read > 0) direct.put(buf, 0, read)
                    }
                    direct.flip()
                    direct
                }
            }.getOrNull()
        }
        val file = localModelFile()
        if (!file.exists() || file.length() < MIN_VALID_SIZE_BYTES) return null
        return runCatching {
            FileInputStream(file).use { fis ->
                val channel = fis.channel
                channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
            }
        }.getOrNull()
    }

    suspend fun downloadOfficialModel(): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val tmpFile = File(dir, "$MODEL_FILE_NAME.tmp")
        val targetFile = localModelFile()
        _state.value = ModelState.Downloading(0f)

        return@withContext runCatching {
            val request = Request.Builder().url(OFFICIAL_MODEL_URL).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
                val body = response.body ?: error("Empty response body")
                val total = body.contentLength()
                var lastEmitMs = 0L
                var lastPct = -1
                body.byteStream().use { input ->
                    tmpFile.outputStream().buffered().use { output ->
                        val buf = ByteArray(32 * 1024)
                        var copied = 0L
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            output.write(buf, 0, read)
                            copied += read
                            if (total > 0) {
                                val pct = ((copied * 100L) / total).toInt().coerceIn(0, 99)
                                val now = SystemClock.elapsedRealtime()
                                if (pct != lastPct && now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                                    lastPct = pct
                                    lastEmitMs = now
                                    _state.value = ModelState.Downloading((copied.toFloat() / total).coerceIn(0f, 0.99f))
                                }
                            }
                        }
                    }
                }
            }
            if (tmpFile.length() < MIN_VALID_SIZE_BYTES) {
                tmpFile.delete()
                error("Downloaded model file appears incomplete (${tmpFile.length()} bytes)")
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            _state.value = ModelState.Ready(targetFile.absolutePath, targetFile.length())
            targetFile
        }.onFailure { err ->
            tmpFile.delete()
            _state.value = ModelState.Error(err.message ?: "Model download failed")
        }
    }
}
