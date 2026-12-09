package com.example.airlinkx

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.airlinkx.core.security.SecurityManager
import com.example.airlinkx.vision.AirVisionEngine
import com.example.airlinkx.vision.HandLandmarkerModelManager
import com.google.common.truth.Truth.assertThat
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HandLandmarkerModelManagerTest {

    private lateinit var context: Context
    private var server: HttpServer? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "models").deleteRecursively()
    }

    @After
    fun tearDown() {
        server?.stop(0)
        File(context.filesDir, "models").deleteRecursively()
    }

    /**
     * Builds a synthetic MediaPipe-compatible `.task` archive:
     * Official Google `.task` files are zip-aligned with 2 leading NUL bytes (`00 00 PK\x03\x04`)
     * before the local ZIP file header, containing `hand_detector.tflite` and
     * `hand_landmarks_detector.tflite` (each bearing FlatBuffer `TFL3` at bytes 4..7).
     */
    private fun buildOfficialStyleTaskBundle(leadingPaddingBytes: Int = 2): ByteArray {
        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                val detectorPayload = ByteArray(1024).apply {
                    this[4] = 'T'.code.toByte()
                    this[5] = 'F'.code.toByte()
                    this[6] = 'L'.code.toByte()
                    this[7] = '3'.code.toByte()
                }
                zos.putNextEntry(ZipEntry("hand_detector.tflite"))
                zos.write(detectorPayload)
                zos.closeEntry()

                val landmarkPayload = ByteArray(1024).apply {
                    this[4] = 'T'.code.toByte()
                    this[5] = 'F'.code.toByte()
                    this[6] = 'L'.code.toByte()
                    this[7] = '3'.code.toByte()
                }
                zos.putNextEntry(ZipEntry("hand_landmarks_detector.tflite"))
                zos.write(landmarkPayload)
                zos.closeEntry()
            }
            baos.toByteArray()
        }
        if (leadingPaddingBytes <= 0) return zipBytes
        return ByteArray(leadingPaddingBytes) + zipBytes
    }

    @Test
    fun `validateTaskArchive accepts 2-byte padded official MediaPipe task bundle and standard ZIP`() {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val paddedFile = File(dir, "padded.task").apply { writeBytes(buildOfficialStyleTaskBundle(leadingPaddingBytes = 2)) }
        val stdFile = File(dir, "standard.task").apply { writeBytes(buildOfficialStyleTaskBundle(leadingPaddingBytes = 0)) }

        val mgr = HandLandmarkerModelManager(context, minValidSizeBytes = 128L)
        val paddedResult = mgr.validateTaskArchive(paddedFile)
        val stdResult = mgr.validateTaskArchive(stdFile)

        assertThat(paddedResult).isInstanceOf(HandLandmarkerModelManager.ArchiveValidationResult.Valid::class.java)
        assertThat(stdResult).isInstanceOf(HandLandmarkerModelManager.ArchiveValidationResult.Valid::class.java)
        assertThat(mgr.hasValidTaskArchiveHeader(paddedFile)).isTrue()
    }

    @Test
    fun `downloads through HTTP redirect, verifies padded task bundle, writes sha256, and skips duplicate requests`() = runBlocking {
        val bundle = buildOfficialStyleTaskBundle(leadingPaddingBytes = 2)
        val expectedSha = SecurityManager.sha256(bundle)
        val downloadHits = AtomicInteger(0)

        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/latest/hand_landmarker.task") { ex ->
                ex.responseHeaders.add("Location", "/1/hand_landmarker.task")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            createContext("/1/hand_landmarker.task") { ex ->
                downloadHits.incrementAndGet()
                Thread.sleep(60)
                ex.responseHeaders.add("Content-Type", "application/octet-stream")
                ex.sendResponseHeaders(200, bundle.size.toLong())
                ex.responseBody.use { it.write(bundle) }
            }
            start()
        }
        server = http
        val url = "http://127.0.0.1:${http.address.port}/latest/hand_landmarker.task"

        val mgr = HandLandmarkerModelManager(
            context = context,
            primaryModelUrl = url,
            fallbackModelUrls = emptyList(),
            minValidSizeBytes = 128L
        )
        assertThat(mgr.refreshStatus()).isEqualTo(HandLandmarkerModelManager.ModelState.Missing)

        // Concurrent triggers should coalesce to a single HTTP download
        val results = listOf(
            async { mgr.downloadOfficialModel(expectedSha256 = expectedSha) },
            async { mgr.downloadOfficialModel(expectedSha256 = expectedSha) }
        ).awaitAll()

        assertThat(results.all { it.isSuccess }).isTrue()
        assertThat(downloadHits.get()).isEqualTo(1)
        val state = mgr.state.value as HandLandmarkerModelManager.ModelState.Ready
        assertThat(state.sha256).isEqualTo(expectedSha)
        assertThat(mgr.loadModelByteBuffer()).isNotNull()
        mgr.openModelFileDescriptor()?.use { pfd ->
            assertThat(pfd.statSize).isEqualTo(bundle.size.toLong())
        } ?: error("Expected valid ParcelFileDescriptor")

        // Subsequent non-forced call should reuse valid cached model
        val secondCall = mgr.downloadOfficialModel()
        assertThat(secondCall.isSuccess).isTrue()
        assertThat(downloadHits.get()).isEqualTo(1)
    }

    @Test
    fun `rejects HTML error page payload and preserves any pre-existing working model`() = runBlocking {
        val validBundle = buildOfficialStyleTaskBundle()
        val mgrDir = File(context.filesDir, "models").apply { mkdirs() }
        val existingModel = File(mgrDir, HandLandmarkerModelManager.MODEL_FILE_NAME).apply {
            writeBytes(validBundle)
        }
        File(mgrDir, HandLandmarkerModelManager.MODEL_SHA_FILE_NAME).writeText(SecurityManager.sha256(validBundle))

        val htmlError = "<!DOCTYPE html><html><body>403 Forbidden</body></html>".toByteArray()
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/bad.task") { ex ->
                // Purposely lie about Content-Type to verify content sniffing
                ex.responseHeaders.add("Content-Type", "application/octet-stream")
                ex.sendResponseHeaders(200, htmlError.size.toLong())
                ex.responseBody.use { it.write(htmlError) }
            }
            start()
        }
        server = http

        val mgr = HandLandmarkerModelManager(
            context = context,
            primaryModelUrl = "http://127.0.0.1:${http.address.port}/bad.task",
            fallbackModelUrls = emptyList(),
            minValidSizeBytes = 128L
        )

        val result = mgr.downloadOfficialModel(forceRedownload = true)
        assertThat(result.isFailure).isTrue()
        val errState = mgr.state.value as HandLandmarkerModelManager.ModelState.Error
        assertThat(errState.reason).isEqualTo(HandLandmarkerModelManager.FailureReason.HTML_OR_ERROR_PAYLOAD)
        assertThat(errState.preservedValidModel).isTrue()
        assertThat(existingModel.exists()).isTrue()
        assertThat(existingModel.readBytes()).isEqualTo(validBundle)

        // refreshStatus() preserves the actionable error unless forced, and force=true recovers to Ready
        assertThat(mgr.refreshStatus()).isEqualTo(errState)
        assertThat(mgr.refreshStatus(force = true)).isInstanceOf(HandLandmarkerModelManager.ModelState.Ready::class.java)
    }

    @Test
    fun `rejects truncated download and invalid ZIP bundle missing TFL3 hand models`() = runBlocking {
        val fakeZip = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("readme.txt"))
                zos.write("not a tflite model".repeat(20).toByteArray())
                zos.closeEntry()
            }
            baos.toByteArray()
        }
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/truncated.task") { ex ->
                val partial = buildOfficialStyleTaskBundle().copyOf(250)
                ex.responseHeaders.add("Content-Type", "application/octet-stream")
                ex.sendResponseHeaders(200, partial.size.toLong())
                ex.responseBody.use { it.write(partial) }
            }
            createContext("/fakezip.task") { ex ->
                ex.responseHeaders.add("Content-Type", "application/octet-stream")
                ex.sendResponseHeaders(200, fakeZip.size.toLong())
                ex.responseBody.use { it.write(fakeZip) }
            }
            start()
        }
        server = http
        val port = http.address.port

        val truncMgr = HandLandmarkerModelManager(
            context = context,
            primaryModelUrl = "http://127.0.0.1:$port/truncated.task",
            fallbackModelUrls = emptyList(),
            minValidSizeBytes = 1024L
        )
        assertThat(truncMgr.downloadOfficialModel().isFailure).isTrue()
        assertThat((truncMgr.state.value as HandLandmarkerModelManager.ModelState.Error).reason)
            .isEqualTo(HandLandmarkerModelManager.FailureReason.INCOMPLETE_DOWNLOAD)

        val fakeZipMgr = HandLandmarkerModelManager(
            context = context,
            primaryModelUrl = "http://127.0.0.1:$port/fakezip.task",
            fallbackModelUrls = emptyList(),
            minValidSizeBytes = 64L
        )
        assertThat(fakeZipMgr.downloadOfficialModel().isFailure).isTrue()
        assertThat((fakeZipMgr.state.value as HandLandmarkerModelManager.ModelState.Error).reason)
            .isEqualTo(HandLandmarkerModelManager.FailureReason.UNSUPPORTED_FORMAT)
    }

    @Test
    fun `HTTP 500 transitions to FAILED and retry against healthy endpoint recovers cleanly`() = runBlocking {
        val bundle = buildOfficialStyleTaskBundle()
        val failFirst = AtomicInteger(0)

        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/retry.task") { ex ->
                if (failFirst.incrementAndGet() == 1) {
                    val err = "Service Unavailable".toByteArray()
                    ex.sendResponseHeaders(500, err.size.toLong())
                    ex.responseBody.use { it.write(err) }
                } else {
                    ex.responseHeaders.add("Content-Type", "application/octet-stream")
                    ex.sendResponseHeaders(200, bundle.size.toLong())
                    ex.responseBody.use { it.write(bundle) }
                }
            }
            start()
        }
        server = http

        val mgr = HandLandmarkerModelManager(
            context = context,
            primaryModelUrl = "http://127.0.0.1:${http.address.port}/retry.task",
            fallbackModelUrls = emptyList(),
            minValidSizeBytes = 128L
        )

        val firstAttempt = mgr.downloadOfficialModel()
        assertThat(firstAttempt.isFailure).isTrue()
        assertThat((mgr.state.value as HandLandmarkerModelManager.ModelState.Error).reason)
            .isEqualTo(HandLandmarkerModelManager.FailureReason.NETWORK_OR_HTTP)

        val retryAttempt = mgr.downloadOfficialModel()
        assertThat(retryAttempt.isSuccess).isTrue()
        assertThat(mgr.state.value).isInstanceOf(HandLandmarkerModelManager.ModelState.Ready::class.java)
    }

    @Test
    fun `AirVisionEngine distinguishes missing model from initialization failure`() {
        val mgr = HandLandmarkerModelManager(context, minValidSizeBytes = 128L)
        val engine = AirVisionEngine(context, mgr)

        assertThat(engine.initializeLandmarkerIfReady()).isFalse()
        assertThat(engine.diagnostics.value.modelError).contains("not installed")

        val initErr = mgr.reportInitializationFailure(IllegalStateException("Native delegate unavailable"))
        assertThat(initErr.reason).isEqualTo(HandLandmarkerModelManager.FailureReason.INITIALIZATION_FAILED)
        assertThat(initErr.message).contains("Model initialization failure")
    }
}
