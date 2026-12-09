package com.example.airlinkx.voice

import kotlin.math.sqrt

data class WakeDetectionResult(
    val detected: Boolean,
    val matchedWakePhrase: String = "",
    val remainingCommand: String = "",
    val confidence: Float = 0f
)

/**
 * Local on-device wake-word detector supporting:
 * - Default wake words: "LINO" / "لينو" (+ common speech-to-text phonetic variants like leno, leeno, linou)
 * - Custom user-configured wake word (when enabled in Settings)
 * - Optional greeting prefixes ("Hey LINO", "OK LINO", "يا لينو", "مرحبا لينو")
 * - Direct extraction of any command spoken immediately after the wake word
 * - Ephemeral PCM RMS acoustic VAD helper (never writes or uploads audio)
 */
class LinoWakeWordDetector {

    private val defaultLatinAliases = setOf("lino", "leno", "leeno", "linoo", "linno", "reno")
    private val defaultArabicAliases = setOf("لينو", "لينوا", "الينو", "لين")
    private val greetingPrefixes = setOf(
        "hey", "ok", "okay", "hi", "hello", "yo",
        "يا", "اهلا", "مرحبا", "هاي", "لو سمحت"
    )

    fun detect(rawTranscript: String, customWakeWord: String = "LINO"): WakeDetectionResult {
        val normalized = LinoTextNormalizer.normalize(rawTranscript)
        if (normalized.isBlank()) return WakeDetectionResult(detected = false)

        val tokens = LinoTextNormalizer.tokenize(normalized)
        if (tokens.isEmpty()) return WakeDetectionResult(detected = false)

        val customNormalized = LinoTextNormalizer.normalize(customWakeWord)
        val customTokens = LinoTextNormalizer.tokenize(customNormalized)

        // Check multi-word custom wake phrase first if user set one (e.g. "Hey Jarvis" -> "hey jarvis")
        if (customTokens.size > 1) {
            for (i in 0..(tokens.size - customTokens.size)) {
                val window = tokens.subList(i, i + customTokens.size)
                if (window == customTokens && i <= 1) {
                    val remaining = tokens.drop(i + customTokens.size).joinToString(" ")
                    return WakeDetectionResult(
                        detected = true,
                        matchedWakePhrase = window.joinToString(" "),
                        remainingCommand = remaining,
                        confidence = 0.96f
                    )
                }
            }
        }

        // Check single-token wake word at start (or right after a greeting like "Hey LINO" / "يا لينو")
        val singleCustom = customTokens.singleOrNull()
        val scanLimit = minOf(tokens.size, 3)

        for (i in 0 until scanLimit) {
            if (i > 0 && tokens.take(i).any { it !in greetingPrefixes }) {
                break
            }
            val token = tokens[i]
            val matchScore = scoreSingleWakeToken(token, singleCustom)
            if (matchScore > 0f) {
                val remaining = tokens.drop(i + 1).joinToString(" ")
                val matchedPhrase = (tokens.take(i + 1)).joinToString(" ")
                return WakeDetectionResult(
                    detected = true,
                    matchedWakePhrase = matchedPhrase,
                    remainingCommand = remaining,
                    confidence = matchScore
                )
            }
        }

        return WakeDetectionResult(detected = false)
    }

    private fun scoreSingleWakeToken(token: String, customToken: String?): Float {
        if (customToken != null && customToken.isNotBlank()) {
            if (token == customToken) return 0.98f
            val customMaxDist = if (customToken.length >= 5) 2 else 1
            if (token.length >= 3 && LinoTextNormalizer.levenshteinDistance(token, customToken) <= customMaxDist) {
                return 0.84f
            }
        }
        if (token == "lino" || token == "لينو") return 0.98f
        if (token in defaultLatinAliases || token in defaultArabicAliases) return 0.88f

        if (token.length in 3..6) {
            val dLatin = LinoTextNormalizer.levenshteinDistance(token, "lino")
            if (dLatin <= 1) return 0.80f
            val dArabic = LinoTextNormalizer.levenshteinDistance(token, "لينو")
            if (dArabic <= 1) return 0.80f
        }
        return 0f
    }

    companion object {
        /**
         * Computes normalized acoustic RMS [0f..1f] on ephemeral 16-bit PCM frames for low-power VAD gating
         * and waveform UI visualization. Audio buffer is discarded immediately and never persisted.
         */
        fun computeAcousticRmsNormalized(samples: ShortArray, sampleCount: Int = samples.size): Float {
            if (samples.isEmpty() || sampleCount <= 0) return 0f
            val limit = minOf(samples.size, sampleCount)
            var sumSq = 0.0
            for (i in 0 until limit) {
                val norm = samples[i] / 32768.0
                sumSq += norm * norm
            }
            val rms = sqrt(sumSq / limit).toFloat()
            return (rms * 3.5f).coerceIn(0f, 1f)
        }
    }
}
