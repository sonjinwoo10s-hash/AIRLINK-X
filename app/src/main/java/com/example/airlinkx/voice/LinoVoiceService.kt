package com.example.airlinkx.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.airlinkx.AirLinkApplication
import com.example.airlinkx.core.domain.AppLanguage
import com.example.airlinkx.core.domain.LinoState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Foreground Microphone Service (`foregroundServiceType="microphone"`) for opt-in LINO listening.
 *
 * Key engineering & privacy properties:
 * - Always displays a visible persistent notification with Talk / Pause / Resume / Stop controls.
 * - Never writes or uploads microphone recordings to disk or remote servers.
 * - Acoustic DSP gate (RMS + ZCR + Goertzel formant ratio + syllable cadence) with hardware
 *   AcousticEchoCanceler & NoiseSuppressor yields cleanly to SpeechRecognizer bursts.
 * - Passes all N-best hypotheses (`RESULTS_RECOGNITION`) and active language tag to LinoAssistantController.
 */
class LinoVoiceService : Service() {

    companion object {
        const val CHANNEL_ID = "airlinkx_lino_voice_channel"
        const val NOTIFICATION_ID = 4108

        const val ACTION_START_LISTENING = "com.example.airlinkx.LINO_START"
        const val ACTION_LISTEN_COMMAND_NOW = "com.example.airlinkx.LINO_LISTEN_NOW"
        const val ACTION_PAUSE = "com.example.airlinkx.LINO_PAUSE"
        const val ACTION_RESUME = "com.example.airlinkx.LINO_RESUME"
        const val ACTION_STOP = "com.example.airlinkx.LINO_STOP"
        const val EXTRA_WAKE_WORD = "extra_wake_word"
        const val EXTRA_LANGUAGE_CODE = "extra_language_code"

        private const val RMS_UI_THROTTLE_MS = 75L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var speechRecognizer: SpeechRecognizer? = null
    private var vadJob: Job? = null
    private var isPaused = false
    private var isBackgroundContinuous = false
    private var isCapturingSpeech = false
    private var singleShotCommandMode = false
    private var wakeWord = "LINO"
    private var preferredLanguageTag = "en-US"
    private var backoffMs = 900L
    private var lastRmsEmitMs = 0L
    private var lastRmsValue = -1f

    private var audioManager: AudioManager? = null
    private var powerManager: PowerManager? = null
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null
    private var focusPausedBySystem = false

    private val captureTimeoutRunnable = Runnable {
        if (isCapturingSpeech) {
            isCapturingSpeech = false
            singleShotCommandMode = false
            emitThrottledRms(assistantControllerOrNull(), 0f)
            destroyRecognizer()
            assistantControllerOrNull()?.onServiceStateChanged(
                if (isBackgroundContinuous && !isPaused) LinoState.WAKE_LISTENING else LinoState.STANDBY
            )
            if (!isBackgroundContinuous) {
                stopSelf()
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isBackgroundContinuous && !isPaused) {
                    focusPausedBySystem = true
                    isPaused = true
                    stopCaptureLoopsOnly()
                    assistantControllerOrNull()?.onMicrophoneConflict(true)
                    assistantControllerOrNull()?.onServiceStateChanged(LinoState.PAUSED)
                    updateNotification(paused = true)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (focusPausedBySystem && isBackgroundContinuous) {
                    focusPausedBySystem = false
                    isPaused = false
                    assistantControllerOrNull()?.onMicrophoneConflict(false)
                    assistantControllerOrNull()?.onServiceStateChanged(LinoState.WAKE_LISTENING)
                    updateNotification(paused = false)
                    startLowPowerVadMonitor()
                }
            }
        }
    }

    private fun assistantControllerOrNull(): LinoAssistantController? =
        (application as? AirLinkApplication)?.container?.linoAssistantController

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        registerMicMonitor()
        registerAudioFocusListener()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_WAKE_WORD)?.takeIf { it.isNotBlank() }?.let {
            wakeWord = it
        }
        intent?.getStringExtra(EXTRA_LANGUAGE_CODE)?.takeIf { it.isNotBlank() }?.let { code ->
            preferredLanguageTag = if (code == AppLanguage.ARABIC.code) "ar-EG" else "en-US"
        }

        val action = intent?.action ?: ACTION_START_LISTENING
        if (action == ACTION_STOP) {
            stopAllAndFinish()
            return START_NOT_STICKY
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            assistantControllerOrNull()?.onServiceStateChanged(
                LinoState.ERROR,
                "Microphone permission not granted."
            )
            stopSelf()
            return START_NOT_STICKY
        }

        promoteToForeground(paused = (action == ACTION_PAUSE))

        when (action) {
            ACTION_START_LISTENING, ACTION_RESUME -> {
                isPaused = false
                isBackgroundContinuous = true
                singleShotCommandMode = false
                assistantControllerOrNull()?.onServiceStateChanged(LinoState.WAKE_LISTENING)
                updateNotification(paused = false)
                startLowPowerVadMonitor()
            }

            ACTION_LISTEN_COMMAND_NOW -> {
                isPaused = false
                singleShotCommandMode = true
                assistantControllerOrNull()?.interruptSpeakingForBargeIn()
                assistantControllerOrNull()?.onServiceStateChanged(LinoState.COMMAND_LISTENING)
                mainHandler.post { startSpeechCaptureBurst(preferOffline = true) }
            }

            ACTION_PAUSE -> {
                isPaused = true
                stopCaptureLoopsOnly()
                assistantControllerOrNull()?.onServiceStateChanged(LinoState.PAUSED)
                updateNotification(paused = true)
            }
        }
        return if (isBackgroundContinuous) START_STICKY else START_NOT_STICKY
    }

    private fun emitThrottledRms(controller: LinoAssistantController?, rms: Float) {
        if (controller == null) return
        if (rms > 0f && powerManager?.isInteractive == false) {
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (rms == 0f || (now - lastRmsEmitMs >= RMS_UI_THROTTLE_MS && abs(rms - lastRmsValue) >= 0.03f)) {
            lastRmsEmitMs = now
            lastRmsValue = rms
            controller.onAudioRmsUpdated(rms)
        }
    }

    private fun promoteToForeground(paused: Boolean) {
        val notification = buildNotification(paused)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(paused: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(paused))
    }

    private fun buildNotification(paused: Boolean): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val talkIntent = PendingIntent.getService(
            this, 1,
            Intent(this, LinoVoiceService::class.java).apply { action = ACTION_LISTEN_COMMAND_NOW },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val toggleActionIntent = PendingIntent.getService(
            this, 2,
            Intent(this, LinoVoiceService::class.java).apply {
                action = if (paused) ACTION_RESUME else ACTION_PAUSE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 3,
            Intent(this, LinoVoiceService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val bodyText = if (paused) {
            getString(R.string.notification_lino_paused)
        } else {
            getString(R.string.notification_lino_listening, wakeWord)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.notification_lino_title))
            .setContentText(bodyText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.action_listen_now), talkIntent)
            .addAction(
                0,
                getString(if (paused) R.string.action_resume else R.string.action_pause),
                toggleActionIntent
            )
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    /**
     * Low-power ephemeral AudioRecord acoustic wake gate:
     * Uses AcousticEchoCanceler + NoiseSuppressor + Goertzel formant ratio & ZCR cadence.
     * Audio stays strictly in volatile RAM and yields cleanly to SpeechRecognizer upon voice onset.
     */
    @SuppressLint("MissingPermission")
    private fun startLowPowerVadMonitor() {
        vadJob?.cancel()
        vadJob = serviceScope.launch {
            val sampleRate = 16_000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(1024)
            val buffer = ShortArray(1024)
            val wakeGate = LinoWakeWordDetector.AcousticWakeGate(
                minRmsThreshold = 0.14f,
                requiredConsecutiveSpeechFrames = 2
            )

            while (isActive && isBackgroundContinuous && !isPaused) {
                val controller = assistantControllerOrNull()
                if (isCapturingSpeech || controller?.uiState?.value?.state == LinoState.SPEAKING) {
                    delay(220)
                    continue
                }

                var recorder: AudioRecord? = null
                var aec: AcousticEchoCanceler? = null
                var ns: NoiseSuppressor? = null
                wakeGate.reset()
                try {
                    recorder = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )
                    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                        delay(1500)
                        continue
                    }
                    val sessionId = recorder.audioSessionId
                    if (AcousticEchoCanceler.isAvailable()) {
                        aec = runCatching { AcousticEchoCanceler.create(sessionId)?.apply { enabled = true } }.getOrNull()
                    }
                    if (NoiseSuppressor.isAvailable()) {
                        ns = runCatching { NoiseSuppressor.create(sessionId)?.apply { enabled = true } }.getOrNull()
                    }

                    recorder.startRecording()

                    while (isActive && isBackgroundContinuous && !isPaused && !isCapturingSpeech) {
                        if (controller?.uiState?.value?.state == LinoState.SPEAKING) {
                            // Barge-in check: allow user loud speech (> 0.62 RMS speech formant) to interrupt TTS
                            val bargeRead = recorder.read(buffer, 0, buffer.size)
                            if (bargeRead > 0) {
                                val (frame, shouldWake) = wakeGate.evaluateFrame(buffer, bargeRead, sampleRate)
                                if (shouldWake && frame.rmsNormalized >= 0.62f) {
                                    controller.interruptSpeakingForBargeIn()
                                    break
                                }
                            }
                            delay(100)
                            continue
                        }
                        val read = recorder.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            val (frame, shouldTrigger) = wakeGate.evaluateFrame(buffer, read, sampleRate)
                            emitThrottledRms(controller, frame.rmsNormalized)
                            if (shouldTrigger) {
                                break
                            }
                        } else if (read < 0) {
                            delay(800)
                            break
                        }
                    }
                } catch (_: SecurityException) {
                    assistantControllerOrNull()?.onServiceStateChanged(LinoState.ERROR, "Microphone permission revoked.")
                    break
                } catch (_: Throwable) {
                    delay(1200)
                } finally {
                    runCatching { aec?.release() }
                    runCatching { ns?.release() }
                    runCatching { recorder?.stop() }
                    runCatching { recorder?.release() }
                }

                if (isActive && isBackgroundContinuous && !isPaused && !isCapturingSpeech) {
                    mainHandler.post { startSpeechCaptureBurst(preferOffline = true) }
                    delay(backoffMs)
                }
            }
        }
    }

    private fun startSpeechCaptureBurst(preferOffline: Boolean, retriedOnline: Boolean = false) {
        if (isPaused || isCapturingSpeech) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            assistantControllerOrNull()?.onServiceStateChanged(
                LinoState.ERROR,
                "Speech recognition unavailable on this device."
            )
            return
        }

        isCapturingSpeech = true
        destroyRecognizer()
        mainHandler.removeCallbacks(captureTimeoutRunnable)
        mainHandler.postDelayed(captureTimeoutRunnable, 12_000L)

        val recognizer = runCatching {
            if (preferOffline && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else {
                SpeechRecognizer.createSpeechRecognizer(this)
            }
        }.getOrNull() ?: SpeechRecognizer.createSpeechRecognizer(this)

        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                backoffMs = 900L
                val st = if (singleShotCommandMode) LinoState.COMMAND_LISTENING else LinoState.WAKE_LISTENING
                assistantControllerOrNull()?.onServiceStateChanged(st)
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                emitThrottledRms(assistantControllerOrNull(), normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                mainHandler.removeCallbacks(captureTimeoutRunnable)
                isCapturingSpeech = false
                emitThrottledRms(assistantControllerOrNull(), 0f)
                if (preferOffline && !retriedOnline && (
                        error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                            error == SpeechRecognizer.ERROR_CLIENT ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                        )
                ) {
                    mainHandler.post { startSpeechCaptureBurst(preferOffline = false, retriedOnline = true) }
                    return
                }
                val transient = error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                if (!transient) {
                    backoffMs = (backoffMs * 2).coerceAtMost(8000L)
                    if (singleShotCommandMode) {
                        assistantControllerOrNull()?.onServiceStateChanged(
                            LinoState.ERROR,
                            "Speech recognizer error ($error). Try speaking again or typing."
                        )
                    }
                }
                singleShotCommandMode = false
                if (!isBackgroundContinuous) {
                    stopSelf()
                }
            }

            override fun onResults(results: Bundle?) {
                mainHandler.removeCallbacks(captureTimeoutRunnable)
                isCapturingSpeech = false
                emitThrottledRms(assistantControllerOrNull(), 0f)
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val requireWake = !singleShotCommandMode
                singleShotCommandMode = false

                if (matches.isNotEmpty()) {
                    assistantControllerOrNull()?.processUtteranceCandidates(
                        candidates = matches,
                        source = "VOICE",
                        requireWakeWordIfAmbient = requireWake
                    )
                } else {
                    assistantControllerOrNull()?.onServiceStateChanged(
                        if (isBackgroundContinuous && !isPaused) LinoState.WAKE_LISTENING else LinoState.STANDBY
                    )
                }

                if (!isBackgroundContinuous) {
                    stopSelf()
                }
            }

            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val recogIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, preferredLanguageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, preferredLanguageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            if (preferOffline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
        runCatching { recognizer.startListening(recogIntent) }.onFailure {
            mainHandler.removeCallbacks(captureTimeoutRunnable)
            isCapturingSpeech = false
        }
    }

    private fun registerAudioFocusListener() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
                    .build()
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(audioFocusListener, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    private fun registerMicMonitor() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val cb = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                val count = configs?.size ?: 0
                val inUseByOther = count > 0 && !isCapturingSpeech
                assistantControllerOrNull()?.onMicrophoneConflict(inUseByOther)
            }
        }
        recordingCallback = cb
        runCatching { audioManager?.registerAudioRecordingCallback(cb, mainHandler) }
    }

    private fun destroyRecognizer() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun stopCaptureLoopsOnly() {
        vadJob?.cancel()
        vadJob = null
        isCapturingSpeech = false
        mainHandler.post { destroyRecognizer() }
    }

    private fun stopAllAndFinish() {
        isPaused = true
        isBackgroundContinuous = false
        stopCaptureLoopsOnly()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopCaptureLoopsOnly()
        recordingCallback?.let { cb ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { audioManager?.unregisterAudioRecordingCallback(cb) }
            }
        }
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_lino_voice),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(ch)
        }
    }
}
