package com.example.airlinkx.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.airlinkx.core.domain.GestureLifecycleState
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.HandLandmarkPoint
import com.example.airlinkx.core.domain.HandTrackingFrame
import com.example.airlinkx.core.domain.HandednessType
import com.example.airlinkx.core.domain.PowerMode
import com.example.airlinkx.core.domain.VisionDiagnostics
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class AirVisionEngine(
    private val context: Context,
    val modelManager: HandLandmarkerModelManager
) {
    companion object {
        private const val DIAGNOSTICS_THROTTLE_MS = 250L
    }

    private val temporalEngine = TemporalGestureEngine()

    private val _diagnostics = MutableStateFlow(VisionDiagnostics())
    val diagnostics: StateFlow<VisionDiagnostics> = _diagnostics.asStateFlow()

    private val _latestFrame = MutableStateFlow<HandTrackingFrame?>(null)
    val latestFrame: StateFlow<HandTrackingFrame?> = _latestFrame.asStateFlow()

    private val _confirmedEvents = MutableSharedFlow<ConfirmedGestureEvent>(extraBufferCapacity = 32)
    val confirmedEvents: SharedFlow<ConfirmedGestureEvent> = _confirmedEvents.asSharedFlow()

    private var cameraExecutor: ExecutorService? = null
    @Volatile
    private var handLandmarker: HandLandmarker? = null
    private val initLock = Any()
    private val bufferLock = Any()
    private var cameraProvider: ProcessCameraProvider? = null
    private var lastProcessedTimeMs = 0L
    private var lastVideoTimestampMs = 0L
    private var lastDiagnosticsEmitMs = 0L
    private var frameCounter = 0
    private var fpsWindowStartMs = SystemClock.elapsedRealtime()
    private var currentFps = 0f

    @Volatile
    private var powerMode: PowerMode = PowerMode.BALANCED
    private val powerManager = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val batteryManager = context.applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private var lastAdaptiveCheckMs = 0L
    @Volatile
    private var adaptiveThrottleActive = false
    @Volatile
    private var adaptiveMinIntervalMs = 50L

    // Reusable per-frame buffers to prevent ~72 MB/sec Bitmap GC churn
    private var reusableRgbaBitmap: Bitmap? = null
    private var reusableRotatedBitmap: Bitmap? = null
    private var reusableCanvas: Canvas? = null
    private var reusablePackedBuffer: ByteBuffer? = null
    private val reusableMatrix = Matrix()
    private var lastRotationDegrees = -1

    fun updateSettings(sensitivity: Float, cooldownMs: Long, mode: PowerMode) {
        powerMode = mode
        temporalEngine.configure(sensitivity, cooldownMs)
        _diagnostics.value = _diagnostics.value.copy(
            usingLowPowerThrottle = mode == PowerMode.LOW_POWER
        )
    }

    fun initializeLandmarkerIfReady(): Boolean {
        if (handLandmarker != null) {
            _diagnostics.value = _diagnostics.value.copy(modelReady = true, modelError = null)
            return true
        }
        synchronized(initLock) {
            if (handLandmarker != null) {
                _diagnostics.value = _diagnostics.value.copy(modelReady = true, modelError = null)
                return true
            }
            val currentState = modelManager.state.value
            if (currentState is HandLandmarkerModelManager.ModelState.Downloading ||
                currentState is HandLandmarkerModelManager.ModelState.Verifying
            ) {
                _diagnostics.value = _diagnostics.value.copy(
                    modelReady = false,
                    modelDownloading = true,
                    modelError = null
                )
                return false
            }

            val state = modelManager.refreshStatus()
            if (state !is HandLandmarkerModelManager.ModelState.Ready) {
                val msg = when (state) {
                    is HandLandmarkerModelManager.ModelState.Error -> state.message
                    else -> "Model hand_landmarker.task not installed"
                }
                _diagnostics.value = _diagnostics.value.copy(
                    modelReady = false,
                    modelDownloading = false,
                    modelError = msg
                )
                return false
            }

            return try {
                val created = createHandLandmarkerFromState(state)
                handLandmarker = created
                _diagnostics.value = _diagnostics.value.copy(
                    modelReady = true,
                    modelDownloading = false,
                    modelError = null
                )
                true
            } catch (t: Throwable) {
                val initErr = "Model initialization failure: ${t.message ?: t.javaClass.simpleName}"
                _diagnostics.value = _diagnostics.value.copy(
                    modelReady = false,
                    modelDownloading = false,
                    modelError = initErr
                )
                false
            }
        }
    }

    private fun createHandLandmarkerFromState(
        state: HandLandmarkerModelManager.ModelState.Ready
    ): HandLandmarker {
        fun buildOptions(baseOptions: BaseOptions): HandLandmarker.HandLandmarkerOptions =
            HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.55f)
                .setMinHandPresenceConfidence(0.55f)
                .setMinTrackingConfidence(0.55f)
                .build()

        if (state.source.startsWith("assets/")) {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(HandLandmarkerModelManager.MODEL_FILE_NAME)
                .build()
            return HandLandmarker.createFromOptions(context, buildOptions(baseOptions))
        }

        modelManager.openModelFileDescriptor()?.use { pfd ->
            val baseOptions = BaseOptions.builder()
                .setModelAssetFileDescriptor(pfd.fd)
                .build()
            return HandLandmarker.createFromOptions(context, buildOptions(baseOptions))
        }

        val buffer = modelManager.loadModelByteBuffer()
            ?: error("Unable to open or map hand_landmarker.task")
        val baseOptions = BaseOptions.builder()
            .setModelAssetBuffer(buffer)
            .build()
        return HandLandmarker.createFromOptions(context, buildOptions(baseOptions))
    }

    fun reinitializeOnWorker() {
        val exec = synchronized(initLock) { cameraExecutor }
        if (exec != null && !exec.isShutdown) {
            exec.execute { initializeLandmarkerIfReady() }
        } else {
            initializeLandmarkerIfReady()
        }
    }

    fun startCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        useFrontCamera: Boolean = true
    ) {
        val executor = synchronized(initLock) {
            if (cameraExecutor == null || cameraExecutor?.isShutdown == true) {
                Executors.newSingleThreadExecutor { r ->
                    Thread(r, "AirVisionAnalyzer").apply { priority = Thread.NORM_PRIORITY }
                }.also { cameraExecutor = it }
            } else {
                cameraExecutor!!
            }
        }

        // Load/map MediaPipe model off the Main thread
        executor.execute { initializeLandmarkerIfReady() }

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val provider = future.get()
                cameraProvider = provider

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                    )
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()

                analysis.setAnalyzer(executor) { imageProxy ->
                    analyzeFrame(imageProxy, useFrontCamera)
                }

                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                _diagnostics.value = _diagnostics.value.copy(
                    isCameraActive = true,
                    lastError = null
                )
            }.onFailure { err ->
                _diagnostics.value = _diagnostics.value.copy(
                    isCameraActive = false,
                    lastError = err.message ?: "Camera start failed"
                )
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun stopCamera() {
        runCatching { cameraProvider?.unbindAll() }
        temporalEngine.reset()
        recycleFrameBuffers()
        _latestFrame.value = null
        _diagnostics.value = _diagnostics.value.copy(
            isCameraActive = false,
            fps = 0f,
            detectedHandCount = 0,
            trackingState = GestureLifecycleState.IDLE,
            currentGesture = GestureType.NONE
        )
    }

    fun trimMemory() {
        if (!_diagnostics.value.isCameraActive) {
            recycleFrameBuffers()
            _latestFrame.value = null
        }
    }

    fun resetLandmarker() {
        synchronized(initLock) {
            runCatching { handLandmarker?.close() }
            handLandmarker = null
            _diagnostics.value = _diagnostics.value.copy(modelReady = false, modelError = null)
        }
    }

    fun release() {
        stopCamera()
        synchronized(initLock) {
            runCatching { handLandmarker?.close() }
            handLandmarker = null
            runCatching { cameraExecutor?.shutdownNow() }
            cameraExecutor = null
        }
    }

    private fun refreshAdaptiveIntervalIfNeeded(nowMs: Long): Long {
        if (nowMs - lastAdaptiveCheckMs >= 3000L || lastAdaptiveCheckMs == 0L) {
            lastAdaptiveCheckMs = nowMs
            val thermalThrottled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val status = runCatching { powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE }
                    .getOrDefault(PowerManager.THERMAL_STATUS_NONE)
                status >= PowerManager.THERMAL_STATUS_MODERATE
            } else false

            val batteryPct = runCatching {
                batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
            }.getOrDefault(100)
            val isCharging = runCatching {
                batteryManager?.isCharging ?: false
            }.getOrDefault(false)
            val lowBattery = batteryPct in 1..15 && !isCharging

            adaptiveThrottleActive = powerMode == PowerMode.LOW_POWER || thermalThrottled || lowBattery
            adaptiveMinIntervalMs = when {
                thermalThrottled -> 125L // ~8 fps under moderate/severe thermal load
                lowBattery -> 100L       // ~10 fps under low battery
                powerMode == PowerMode.LOW_POWER -> 83L   // ~12 fps
                powerMode == PowerMode.BALANCED -> 50L    // ~20 fps
                else -> 33L                               // ~30 fps
            }
        }
        return adaptiveMinIntervalMs
    }

    private fun analyzeFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        val nowMs = SystemClock.elapsedRealtime()
        val minIntervalMs = refreshAdaptiveIntervalIfNeeded(nowMs)
        val landmarker = handLandmarker
        if (landmarker == null || nowMs - lastProcessedTimeMs < minIntervalMs) {
            imageProxy.close()
            return
        }
        lastProcessedTimeMs = nowMs

        var mpImage: com.google.mediapipe.framework.image.MPImage? = null
        try {
            val startTime = SystemClock.elapsedRealtime()
            val inputBitmap = synchronized(bufferLock) {
                copyImageProxyToReusableBitmap(imageProxy)
            }

            mpImage = BitmapImageBuilder(inputBitmap).build()
            val monotonicTs = maxOf(nowMs, lastVideoTimestampMs + 1L)
            lastVideoTimestampMs = monotonicTs

            val result = landmarker.detectForVideo(mpImage, monotonicTs)
            mpImage.close()
            mpImage = null

            val latency = SystemClock.elapsedRealtime() - startTime
            frameCounter++
            if (nowMs - fpsWindowStartMs >= 1000L) {
                currentFps = frameCounter * 1000f / (nowMs - fpsWindowStartMs).coerceAtLeast(1L)
                frameCounter = 0
                fpsWindowStartMs = nowMs
            }

            val hands = result.landmarks()
            if (hands.isEmpty()) {
                val lostEvent = temporalEngine.onHandLost(nowMs)
                if (lostEvent != null) _confirmedEvents.tryEmit(lostEvent)
                if (_latestFrame.value != null) _latestFrame.value = null
                emitDiagnosticsThrottled(
                    nowMs = nowMs,
                    fps = currentFps,
                    latency = latency,
                    handCount = 0,
                    trackingState = GestureLifecycleState.IDLE,
                    gesture = GestureType.NONE,
                    confidence = 0f,
                    handedness = _diagnostics.value.handedness
                )
            } else {
                val rawHand = hands.first()
                val primary = ArrayList<HandLandmarkPoint>(rawHand.size)
                for (index in rawHand.indices) {
                    val lm = rawHand[index]
                    primary.add(HandLandmarkPoint(index, lm.x(), lm.y(), lm.z()))
                }
                val handednessCategory = result.handednesses().firstOrNull()?.firstOrNull()
                val handedness = when (handednessCategory?.categoryName()?.lowercase()) {
                    "left" -> HandednessType.LEFT
                    "right" -> HandednessType.RIGHT
                    else -> HandednessType.UNKNOWN
                }
                val handScore = handednessCategory?.score() ?: 0.85f

                val (rawFrame, events) = temporalEngine.processLandmarks(
                    rawLandmarks = primary,
                    handedness = handedness,
                    handConfidence = handScore,
                    timestampMs = nowMs,
                    mirrorXForFrontCamera = isFrontCamera
                )
                val frame = if (hands.size > 1 && rawFrame.sequenceProgress.isBlank()) {
                    rawFrame.copy(sequenceProgress = "2 hands detected")
                } else {
                    rawFrame
                }
                _latestFrame.value = frame
                for (i in events.indices) {
                    _confirmedEvents.tryEmit(events[i])
                }
                emitDiagnosticsThrottled(
                    nowMs = nowMs,
                    fps = currentFps,
                    latency = latency,
                    handCount = hands.size,
                    trackingState = frame.lifecycleState,
                    gesture = frame.gesture,
                    confidence = frame.gestureConfidence,
                    handedness = handedness
                )
            }
        } catch (t: Throwable) {
            _diagnostics.value = _diagnostics.value.copy(
                lastError = t.message ?: "Frame analysis error"
            )
            lastDiagnosticsEmitMs = nowMs
        } finally {
            runCatching { mpImage?.close() }
            imageProxy.close()
        }
    }

    private fun emitDiagnosticsThrottled(
        nowMs: Long,
        fps: Float,
        latency: Long,
        handCount: Int,
        trackingState: GestureLifecycleState,
        gesture: GestureType,
        confidence: Float,
        handedness: HandednessType
    ) {
        val cur = _diagnostics.value
        val stateChanged = cur.detectedHandCount != handCount ||
            cur.trackingState != trackingState ||
            cur.currentGesture != gesture ||
            cur.lastError != null
        if (!stateChanged && nowMs - lastDiagnosticsEmitMs < DIAGNOSTICS_THROTTLE_MS) {
            return
        }
        lastDiagnosticsEmitMs = nowMs
        _diagnostics.value = cur.copy(
            fps = fps,
            latencyMs = latency,
            detectedHandCount = handCount,
            trackingState = trackingState,
            currentGesture = gesture,
            confidence = confidence,
            handedness = handedness,
            usingLowPowerThrottle = adaptiveThrottleActive,
            lastError = null
        )
    }

    private fun copyImageProxyToReusableBitmap(imageProxy: ImageProxy): Bitmap {
        val width = imageProxy.width
        val height = imageProxy.height
        val plane = imageProxy.planes[0]
        val srcBuf = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        var rgba = reusableRgbaBitmap
        if (rgba == null || rgba.isRecycled || rgba.width != width || rgba.height != height) {
            rgba?.recycle()
            rgba = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            reusableRgbaBitmap = rgba
        }

        srcBuf.rewind()
        val expectedRowBytes = width * 4
        if (pixelStride == 4 && rowStride == expectedRowBytes) {
            rgba.copyPixelsFromBuffer(srcBuf)
        } else {
            val requiredSize = expectedRowBytes * height
            var packed = reusablePackedBuffer
            if (packed == null || packed.capacity() < requiredSize) {
                packed = ByteBuffer.allocateDirect(requiredSize)
                reusablePackedBuffer = packed
            }
            packed.clear()
            val rowScratch = ByteArray(expectedRowBytes)
            for (row in 0 until height) {
                srcBuf.position(row * rowStride)
                srcBuf.get(rowScratch, 0, expectedRowBytes)
                packed.put(rowScratch)
            }
            packed.flip()
            rgba.copyPixelsFromBuffer(packed)
        }

        val rotation = imageProxy.imageInfo.rotationDegrees
        if (rotation == 0) {
            return rgba
        }

        val targetW = if (rotation == 90 || rotation == 270) height else width
        val targetH = if (rotation == 90 || rotation == 270) width else height
        var rotated = reusableRotatedBitmap
        var canvas = reusableCanvas
        if (rotated == null || rotated.isRecycled || rotated.width != targetW || rotated.height != targetH) {
            rotated?.recycle()
            rotated = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            reusableRotatedBitmap = rotated
            canvas = Canvas(rotated)
            reusableCanvas = canvas
            lastRotationDegrees = -1
        }
        if (lastRotationDegrees != rotation) {
            reusableMatrix.reset()
            reusableMatrix.postTranslate(-width / 2f, -height / 2f)
            reusableMatrix.postRotate(rotation.toFloat())
            reusableMatrix.postTranslate(targetW / 2f, targetH / 2f)
            lastRotationDegrees = rotation
        }
        canvas!!.drawBitmap(rgba, reusableMatrix, null)
        return rotated
    }

    private fun recycleFrameBuffers() {
        synchronized(bufferLock) {
            runCatching { reusableRgbaBitmap?.recycle() }
            reusableRgbaBitmap = null
            runCatching { reusableRotatedBitmap?.recycle() }
            reusableRotatedBitmap = null
            reusableCanvas = null
            reusablePackedBuffer = null
            lastRotationDegrees = -1
        }
    }
}
