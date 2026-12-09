package com.example.airlinkx.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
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
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class AirVisionEngine(
    private val context: Context,
    val modelManager: HandLandmarkerModelManager
) {
    private val temporalEngine = TemporalGestureEngine()

    private val _diagnostics = MutableStateFlow(VisionDiagnostics())
    val diagnostics: StateFlow<VisionDiagnostics> = _diagnostics.asStateFlow()

    private val _latestFrame = MutableStateFlow<HandTrackingFrame?>(null)
    val latestFrame: StateFlow<HandTrackingFrame?> = _latestFrame.asStateFlow()

    private val _confirmedEvents = MutableSharedFlow<ConfirmedGestureEvent>(extraBufferCapacity = 32)
    val confirmedEvents: SharedFlow<ConfirmedGestureEvent> = _confirmedEvents.asSharedFlow()

    private var cameraExecutor: ExecutorService? = null
    private var handLandmarker: HandLandmarker? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var lastProcessedTimeMs = 0L
    private var lastVideoTimestampMs = 0L
    private var frameCounter = 0
    private var fpsWindowStartMs = SystemClock.elapsedRealtime()
    private var currentFps = 0f

    private var powerMode: PowerMode = PowerMode.BALANCED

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
        val state = modelManager.refreshStatus()
        if (state !is HandLandmarkerModelManager.ModelState.Ready) {
            _diagnostics.value = _diagnostics.value.copy(
                modelReady = false,
                modelError = "Model hand_landmarker.task not installed"
            )
            return false
        }
        return runCatching {
            val buffer = modelManager.loadModelByteBuffer()
                ?: error("Unable to map hand_landmarker.task")
            val baseOptions = BaseOptions.builder()
                .setModelAssetBuffer(buffer)
                .build()
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.55f)
                .setMinHandPresenceConfidence(0.55f)
                .setMinTrackingConfidence(0.55f)
                .build()
            handLandmarker = HandLandmarker.createFromOptions(context, options)
            _diagnostics.value = _diagnostics.value.copy(modelReady = true, modelError = null)
            true
        }.getOrElse { err ->
            _diagnostics.value = _diagnostics.value.copy(
                modelReady = false,
                modelError = err.message ?: "HandLandmarker initialization failed"
            )
            false
        }
    }

    fun startCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        useFrontCamera: Boolean = true
    ) {
        initializeLandmarkerIfReady()
        if (cameraExecutor == null || cameraExecutor?.isShutdown == true) {
            cameraExecutor = Executors.newSingleThreadExecutor()
        }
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

                analysis.setAnalyzer(cameraExecutor!!) { imageProxy ->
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
        _latestFrame.value = null
        _diagnostics.value = _diagnostics.value.copy(
            isCameraActive = false,
            fps = 0f,
            detectedHandCount = 0,
            trackingState = GestureLifecycleState.IDLE,
            currentGesture = GestureType.NONE
        )
    }

    fun release() {
        stopCamera()
        runCatching { handLandmarker?.close() }
        handLandmarker = null
        runCatching { cameraExecutor?.shutdownNow() }
        cameraExecutor = null
    }

    private fun analyzeFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        val nowMs = SystemClock.elapsedRealtime()
        val minIntervalMs = when (powerMode) {
            PowerMode.LOW_POWER -> 83L   // ~12 fps
            PowerMode.BALANCED -> 50L    // ~20 fps
            PowerMode.PERFORMANCE -> 33L // ~30 fps
        }
        if (nowMs - lastProcessedTimeMs < minIntervalMs) {
            imageProxy.close()
            return
        }
        lastProcessedTimeMs = nowMs

        try {
            val landmarker = handLandmarker
            if (landmarker == null) {
                // Model missing: do not fabricate landmarks
                return
            }
            val startTime = SystemClock.elapsedRealtime()
            val rawBitmap = imageProxy.toBitmap()
            val rotatedBitmap = rotateBitmap(rawBitmap, imageProxy.imageInfo.rotationDegrees)
            if (rotatedBitmap !== rawBitmap) rawBitmap.recycle()

            val mpImage = BitmapImageBuilder(rotatedBitmap).build()
            val monotonicTs = maxOf(nowMs, lastVideoTimestampMs + 1L)
            lastVideoTimestampMs = monotonicTs

            val result = landmarker.detectForVideo(mpImage, monotonicTs)
            rotatedBitmap.recycle()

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
                _latestFrame.value = null
                _diagnostics.value = _diagnostics.value.copy(
                    fps = currentFps,
                    latencyMs = latency,
                    detectedHandCount = 0,
                    trackingState = GestureLifecycleState.IDLE,
                    currentGesture = GestureType.NONE,
                    confidence = 0f
                )
            } else {
                val primary = hands.first().mapIndexed { index, lm ->
                    HandLandmarkPoint(index, lm.x(), lm.y(), lm.z())
                }
                val handednessCategory = result.handednesses().firstOrNull()?.firstOrNull()
                val handedness = when (handednessCategory?.categoryName()?.lowercase()) {
                    "left" -> HandednessType.LEFT
                    "right" -> HandednessType.RIGHT
                    else -> HandednessType.UNKNOWN
                }
                val handScore = handednessCategory?.score() ?: 0.85f

                val (frame, events) = temporalEngine.processLandmarks(
                    rawLandmarks = primary,
                    handedness = handedness,
                    handConfidence = handScore,
                    timestampMs = nowMs,
                    mirrorXForFrontCamera = isFrontCamera
                )
                _latestFrame.value = frame
                events.forEach { _confirmedEvents.tryEmit(it) }
                _diagnostics.value = _diagnostics.value.copy(
                    fps = currentFps,
                    latencyMs = latency,
                    detectedHandCount = hands.size,
                    trackingState = frame.lifecycleState,
                    currentGesture = frame.gesture,
                    confidence = frame.gestureConfidence,
                    handedness = handedness,
                    lastError = null
                )
            }
        } catch (t: Throwable) {
            _diagnostics.value = _diagnostics.value.copy(
                lastError = t.message ?: "Frame analysis error"
            )
        } finally {
            imageProxy.close()
        }
    }

    private fun rotateBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return source
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
}
