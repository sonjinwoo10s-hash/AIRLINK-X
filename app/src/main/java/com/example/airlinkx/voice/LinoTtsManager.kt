package com.example.airlinkx.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.airlinkx.core.domain.LinoVoiceStyle
import com.example.airlinkx.core.domain.TtsVoiceInfo
import java.util.Locale
import java.util.UUID

/**
 * Bilingual Arabic/English Text-to-Speech manager with:
 * - Queued pre-init utterance execution + guaranteed state recovery on failure
 * - AudioFocusRequest ducking/playback management
 * - Natural voice discovery, selection (preferring offline neural/local voices), rate & pitch controls
 */
class LinoTtsManager(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit = {},
    private val onInitialized: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var audioFocusRequest: AudioFocusRequest? = null

    private var tts: TextToSpeech? = null
    @Volatile
    private var isInitialized = false
    @Volatile
    private var initFailed = false

    @Volatile
    private var pendingUtterance: Pair<String, String>? = null
    @Volatile
    private var selectedVoiceName: String = ""
    @Volatile
    private var voiceStyle: LinoVoiceStyle = LinoVoiceStyle.SYSTEM_DEFAULT
    @Volatile
    private var speechRate: Float = 1.0f
    @Volatile
    private var pitch: Float = 1.0f

    private val initTimeoutRunnable = Runnable {
        if (!isInitialized && !initFailed) {
            initFailed = true
            pendingUtterance = null
            onSpeakingChanged(false)
            onInitialized()
        }
    }

    private val speakTimeoutRunnable = Runnable {
        abandonAudioFocus()
        onSpeakingChanged(false)
    }

    init {
        mainHandler.postDelayed(initTimeoutRunnable, 3500L)
        val created = runCatching {
            tts = TextToSpeech(appContext) { status ->
                mainHandler.removeCallbacks(initTimeoutRunnable)
                isInitialized = (status == TextToSpeech.SUCCESS)
                initFailed = !isInitialized
                val engine = tts
                if (isInitialized && engine != null) {
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            onSpeakingChanged(true)
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.removeCallbacks(speakTimeoutRunnable)
                            abandonAudioFocus()
                            onSpeakingChanged(false)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.removeCallbacks(speakTimeoutRunnable)
                            abandonAudioFocus()
                            onSpeakingChanged(false)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.removeCallbacks(speakTimeoutRunnable)
                            abandonAudioFocus()
                            onSpeakingChanged(false)
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            mainHandler.removeCallbacks(speakTimeoutRunnable)
                            abandonAudioFocus()
                            onSpeakingChanged(false)
                        }
                    })
                    runCatching {
                        engine.setSpeechRate(effectiveSpeechRate())
                        engine.setPitch(effectivePitch())
                        if (selectedVoiceName.isNotBlank()) {
                            applyVoice(selectedVoiceName)
                        }
                    }
                    onInitialized()
                    pendingUtterance?.let { (queuedText, queuedLang) ->
                        pendingUtterance = null
                        speak(queuedText, queuedLang)
                    }
                } else {
                    pendingUtterance = null
                    onSpeakingChanged(false)
                    onInitialized()
                }
            }
        }
        if (created.isFailure) {
            mainHandler.removeCallbacks(initTimeoutRunnable)
            initFailed = true
            isInitialized = false
        }
    }

    fun isReady(): Boolean = isInitialized

    private fun effectiveSpeechRate(): Float =
        (speechRate * voiceStyle.rateMultiplier).coerceIn(0.6f, 1.8f)

    private fun effectivePitch(): Float =
        (pitch * voiceStyle.pitchMultiplier).coerceIn(0.6f, 1.6f)

    fun setVoiceStyle(style: LinoVoiceStyle) {
        voiceStyle = style
        runCatching {
            tts?.setSpeechRate(effectiveSpeechRate())
            tts?.setPitch(effectivePitch())
        }
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.6f, 1.8f)
        runCatching { tts?.setSpeechRate(effectiveSpeechRate()) }
    }

    fun setPitch(value: Float) {
        pitch = value.coerceIn(0.6f, 1.6f)
        runCatching { tts?.setPitch(effectivePitch()) }
    }

    fun setVoiceByName(voiceName: String) {
        selectedVoiceName = voiceName.trim()
        if (isInitialized && selectedVoiceName.isNotBlank()) {
            applyVoice(selectedVoiceName)
        }
    }

    fun availableVoices(): List<TtsVoiceInfo> {
        val engine = tts ?: return emptyList()
        if (!isInitialized) return emptyList()
        return runCatching {
            engine.voices
                ?.filter { v ->
                    val lang = v.locale?.language?.lowercase(Locale.US).orEmpty()
                    lang == "en" || lang == "ar"
                }
                ?.sortedWith(
                    compareBy<android.speech.tts.Voice>(
                        { it.isNetworkConnectionRequired },
                        { -it.quality },
                        { it.locale?.toLanguageTag().orEmpty() },
                        { it.name }
                    )
                )
                ?.map { v ->
                    val tag = v.locale?.toLanguageTag().orEmpty()
                    val offlineTag = if (v.isNetworkConnectionRequired) "Online" else "Offline"
                    val qualityTag = when {
                        v.quality >= android.speech.tts.Voice.QUALITY_VERY_HIGH -> "HD"
                        v.quality >= android.speech.tts.Voice.QUALITY_HIGH -> "High"
                        else -> "Standard"
                    }
                    TtsVoiceInfo(
                        name = v.name,
                        displayName = "${v.locale?.displayLanguage ?: tag} ($tag) • $qualityTag • $offlineTag",
                        localeTag = tag,
                        isNetworkRequired = v.isNetworkConnectionRequired,
                        quality = v.quality
                    )
                }
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    fun isOfflineVoiceAvailable(languageCode: String): Boolean {
        val engine = tts ?: return false
        if (!isInitialized) return false
        return runCatching {
            val voices = engine.voices
            if (!voices.isNullOrEmpty()) {
                voices.any {
                    it.locale?.language?.equals(languageCode, ignoreCase = true) == true &&
                        !it.isNetworkConnectionRequired
                }
            } else {
                val locale = if (languageCode == "ar") Locale("ar") else Locale.US
                engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE
            }
        }.getOrDefault(false)
    }

    fun previewVoice(voiceName: String?, languageCode: String = "en") {
        if (!voiceName.isNullOrBlank()) {
            setVoiceByName(voiceName)
        }
        val sample = if (languageCode == "ar") {
            "مرحباً، أنا لينو، مساعدك الصوتي الذكي في إير لينك إكس."
        } else {
            "Yes, sir. I'm listening and ready to help."
        }
        speak(sample, languageCode)
    }

    fun speak(text: String, languageCode: String = "en") {
        if (text.isBlank()) {
            onSpeakingChanged(false)
            return
        }
        if (initFailed) {
            onSpeakingChanged(false)
            return
        }
        if (!isInitialized) {
            // Queue latest response until async TTS engine initialization completes
            pendingUtterance = text to languageCode
            return
        }
        val engine = tts ?: run {
            onSpeakingChanged(false)
            return
        }

        val outcome = runCatching {
            requestAudioFocus()
            engine.setSpeechRate(effectiveSpeechRate())
            engine.setPitch(effectivePitch())

            val desiredLocale = if (languageCode == "ar") Locale("ar") else Locale.US
            val customVoice = if (selectedVoiceName.isNotBlank()) {
                engine.voices?.firstOrNull {
                    it.name == selectedVoiceName &&
                        it.locale?.language?.equals(desiredLocale.language, ignoreCase = true) == true
                }
            } else null

            if (customVoice != null) {
                engine.voice = customVoice
            } else {
                val bestVoice = pickBestVoice(engine, desiredLocale)
                if (bestVoice != null) {
                    engine.voice = bestVoice
                } else {
                    val availability = engine.isLanguageAvailable(desiredLocale)
                    engine.language = if (availability >= TextToSpeech.LANG_AVAILABLE) desiredLocale else Locale.US
                }
            }

            mainHandler.removeCallbacks(speakTimeoutRunnable)
            mainHandler.postDelayed(speakTimeoutRunnable, 12_000L)
            val id = "lino_${UUID.randomUUID()}"
            val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            if (result == TextToSpeech.ERROR) {
                mainHandler.removeCallbacks(speakTimeoutRunnable)
                abandonAudioFocus()
                onSpeakingChanged(false)
            }
        }
        if (outcome.isFailure) {
            mainHandler.removeCallbacks(speakTimeoutRunnable)
            abandonAudioFocus()
            onSpeakingChanged(false)
        }
    }

    fun stop() {
        mainHandler.removeCallbacks(speakTimeoutRunnable)
        pendingUtterance = null
        runCatching { tts?.stop() }
        abandonAudioFocus()
        onSpeakingChanged(false)
    }

    fun shutdown() {
        mainHandler.removeCallbacksAndMessages(null)
        pendingUtterance = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        abandonAudioFocus()
        tts = null
        isInitialized = false
    }

    private fun applyVoice(voiceName: String) {
        val engine = tts ?: return
        runCatching {
            val match = engine.voices?.firstOrNull { it.name == voiceName }
            if (match != null) {
                engine.voice = match
            }
        }
    }

    private fun pickBestVoice(engine: TextToSpeech, locale: Locale): android.speech.tts.Voice? {
        return runCatching {
            engine.voices
                ?.filter { it.locale?.language?.equals(locale.language, ignoreCase = true) == true }
                ?.sortedWith(
                    compareBy<android.speech.tts.Voice>(
                        { it.isNetworkConnectionRequired },
                        { -it.quality }
                    )
                )
                ?.firstOrNull()
        }.getOrNull()
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }
}
