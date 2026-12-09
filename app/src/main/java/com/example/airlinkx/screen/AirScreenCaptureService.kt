package com.example.airlinkx.screen

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class AirScreenCaptureService : Service() {

    companion object {
        const val ACTION_CAPTURE_SCREENSHOT = "com.example.airlinkx.ACTION_CAPTURE_SCREENSHOT"
        const val ACTION_START_RECORDING = "com.example.airlinkx.ACTION_START_RECORDING"
        const val ACTION_STOP_CAPTURE = "com.example.airlinkx.ACTION_STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data_intent"
        private const val CHANNEL_ID = "airlink_screen_channel"
        private const val NOTIFICATION_ID = 4101

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private val _lastCaptureEvent = MutableStateFlow<CaptureEvent?>(null)
        val lastCaptureEvent: StateFlow<CaptureEvent?> = _lastCaptureEvent.asStateFlow()

        fun clearEvent() {
            _lastCaptureEvent.value = null
        }
    }

    sealed class CaptureEvent {
        data class ScreenshotCaptured(val file: File, val width: Int, val height: Int) : CaptureEvent()
        data class RecordingSaved(val file: File) : CaptureEvent()
        data class Error(val message: String) : CaptureEvent()
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var mediaRecorder: MediaRecorder? = null
    private var currentRecordingFile: File? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    @Volatile
    private var isStopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        workerThread = HandlerThread("AirScreenCaptureWorker").apply { start() }
        workerHandler = workerThread?.looper?.let { Handler(it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_CAPTURE -> {
                stopAllAndSelf()
                return START_NOT_STICKY
            }
            ACTION_CAPTURE_SCREENSHOT, ACTION_START_RECORDING -> {
                isStopping = false
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val dataIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA)
                }

                if (resultCode != Activity.RESULT_OK || dataIntent == null) {
                    _lastCaptureEvent.value = CaptureEvent.Error("Screen capture authorization was not granted.")
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForegroundCompat()
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjection = mpm.getMediaProjection(resultCode, dataIntent)?.also { mp ->
                    mp.registerCallback(object : MediaProjection.Callback() {
                        override fun onStop() {
                            mainHandler.post { stopAllAndSelf() }
                        }
                    }, mainHandler)
                }

                val mp = mediaProjection
                if (mp == null) {
                    _lastCaptureEvent.value = CaptureEvent.Error("MediaProjection session could not be initialized.")
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (intent.action == ACTION_CAPTURE_SCREENSHOT) {
                    captureSingleScreenshot(mp)
                } else {
                    startScreenRecording(mp)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_screen_capture),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
        val stopIntent = Intent(this, AirScreenCaptureService::class.java).apply { action = ACTION_STOP_CAPTURE }
        val stopPending = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_screen_title))
            .setContentText(getString(R.string.notification_screen_body))
            .setOngoing(true)
            .addAction(0, getString(R.string.action_stop), stopPending)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun displayMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), resources.configuration.densityDpi)
        } else {
            @Suppress("DEPRECATION")
            val dm = android.util.DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }
            Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi)
        }
    }

    private fun captureSingleScreenshot(mp: MediaProjection) {
        val (w, h, dpi) = displayMetrics()
        val width = w.coerceAtLeast(320)
        val height = h.coerceAtLeast(240)
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        var captured = false
        val bgHandler = workerHandler ?: mainHandler

        reader.setOnImageAvailableListener({ r ->
            if (captured) return@setOnImageAvailableListener
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            captured = true
            var fullBitmap: Bitmap? = null
            var outputBitmap: Bitmap? = null
            try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * width
                val paddedWidth = width + rowPadding / pixelStride
                fullBitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
                fullBitmap.copyPixelsFromBuffer(buffer)

                outputBitmap = if (rowPadding == 0) {
                    fullBitmap
                } else {
                    Bitmap.createBitmap(fullBitmap, 0, 0, width, height).also {
                        fullBitmap.recycle()
                        fullBitmap = null
                    }
                }

                val outDir = File(filesDir, "screenshots").apply { mkdirs() }
                val outFile = File(outDir, "airshot_${System.currentTimeMillis()}.png")
                outFile.outputStream().buffered(32768).use { os ->
                    outputBitmap?.compress(Bitmap.CompressFormat.PNG, 100, os)
                }
                _lastCaptureEvent.value = CaptureEvent.ScreenshotCaptured(outFile, width, height)
            } catch (t: Throwable) {
                _lastCaptureEvent.value = CaptureEvent.Error(t.message ?: "Screenshot decode failed")
            } finally {
                outputBitmap?.recycle()
                fullBitmap?.recycle()
                image.close()
                mainHandler.post { stopAllAndSelf() }
            }
        }, bgHandler)

        virtualDisplay = mp.createVirtualDisplay(
            "AirLinkX_Grabshot",
            width,
            height,
            dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            bgHandler
        )
    }

    private fun startScreenRecording(mp: MediaProjection) {
        runCatching {
            val (rawW, rawH, dpi) = displayMetrics()
            // Ensure even dimensions for H.264 encoder
            val width = (rawW.coerceAtMost(1280) / 2) * 2
            val height = (rawH.coerceAtMost(1280) / 2) * 2

            val outDir = File(filesDir, "screenshots").apply { mkdirs() }
            val outFile = File(outDir, "airrecord_${System.currentTimeMillis()}.mp4")
            currentRecordingFile = outFile

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(outFile.absolutePath)
                setVideoSize(width, height)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setVideoEncodingBitRate(4_500_000)
                setVideoFrameRate(30)
                prepare()
            }
            mediaRecorder = recorder
            virtualDisplay = mp.createVirtualDisplay(
                "AirLinkX_Record",
                width,
                height,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface,
                null,
                workerHandler ?: mainHandler
            )
            recorder.start()
            _isRecording.value = true
        }.onFailure { err ->
            _lastCaptureEvent.value = CaptureEvent.Error(err.message ?: "Screen recording failed")
            stopAllAndSelf()
        }
    }

    private fun stopAllAndSelf() {
        if (isStopping) return
        isStopping = true
        if (_isRecording.value) {
            runCatching { mediaRecorder?.stop() }
            currentRecordingFile?.takeIf { it.exists() && it.length() > 0 }?.let { file ->
                _lastCaptureEvent.value = CaptureEvent.RecordingSaved(file)
            }
        }
        _isRecording.value = false
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopAllAndSelf()
        mainHandler.removeCallbacksAndMessages(null)
        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null
        super.onDestroy()
    }
}
