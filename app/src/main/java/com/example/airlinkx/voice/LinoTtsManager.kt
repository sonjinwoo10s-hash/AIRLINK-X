package com.example.airlinkx.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

/**
 * Bilingual Arabic/English Text-to-Speech manager with utterance lifecycle callbacks
 * so LINO pauses microphone wake detection while speaking.
 */
class LinoTtsManager(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit = {}
) {
    private var tts: TextToSpeech? = null
    @Volatile
    private var isInitialized = false

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                isInitialized = (status == TextToSpeech.SUCCESS)
                if (isInitialized) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            onSpeakingChanged(true)
                        }

                        override fun onDone(utteranceId: String?) {
                            onSpeakingChanged(false)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            onSpeakingChanged(false)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            onSpeakingChanged(false)
                        }
                    })
                }
            }
        }
    }

    fun speak(text: String, languageCode: String = "en") {
        if (!isInitialized || text.isBlank()) return
        val engine = tts ?: return
        val locale = if (languageCode == "ar") Locale("ar") else Locale.US
        runCatching {
            val availability = engine.isLanguageAvailable(locale)
            if (availability >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = locale
            } else {
                engine.language = Locale.US
            }
            val id = "lino_${UUID.randomUUID()}"
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        onSpeakingChanged(false)
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isInitialized = false
    }
}
