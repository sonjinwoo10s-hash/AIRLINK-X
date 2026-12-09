package com.example.airlinkx.voice

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

data class WakeDetectionResult(
    val detected: Boolean,
    val matchedWakePhrase: String = "",
    val remainingCommand: String = "",
    val confidence: Float = 0f
)

data class AcousticSpeechFrame(
    val rmsNormalized: Float,
    val zeroCrossingRate: Float,
    val voiceBandRatio: Float,
    val isSpeechCandidate: Boolean
)

/**
 * Local on-device wake-word detector supporting:
 * - Acoustic DSP voice-profile pre-filter (RMS energy + Zero-Crossing Rate + Goertzel formant band energy ratio
 *   + temporal syllable gate) to reject ambient hum, wind, and impulsive clicks offline before running SpeechRecognizer.
 * - Default wake words: "LINO" / "لينو" (+ phonetic variants) & custom user wake words.
 * - Greeting prefixes ("Hey LINO", "OK LINO", "يا لينو", "مرحبا لينو").
 * - Ephemeral RAM-only DSP analysis: audio frames are never persisted or uploaded.
 */
class LinoWakeWordDetector {

    private val defaultLatinAliases = setOf("lino", "leno", "leeno", "linoo", "linno", "reno", "nino")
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

        // Multi-word custom wake phrase (e.g. "Hey Jarvis")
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
                val matchedPhrase = tokens.take(i + 1).joinToString(" ")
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

    /**
     * Stateful multi-frame syllable onset + modulation tracker so steady fans/clicks do not wake SpeechRecognizer.
     */
    class AcousticWakeGate(
        private val minRmsThreshold: Float = 0.14f,
        private val requiredConsecutiveSpeechFrames: Int = 2
    ) {
        private var consecutiveSpeechFrames = 0
        private val recentRmsWindow = ArrayDeque<Float>(6)

        fun reset() {
            consecutiveSpeechFrames = 0
            recentRmsWindow.clear()
        }

        fun evaluateFrame(
            samples: ShortArray,
            sampleCount: Int = samples.size,
            sampleRateHz: Int = 16_000
        ): Pair<AcousticSpeechFrame, Boolean> {
            val analysis = analyzeAcousticFrame(samples, sampleCount, sampleRateHz, minRmsThreshold)
            recentRmsWindow.addLast(analysis.rmsNormalized)
            if (recentRmsWindow.size > 6) recentRmsWindow.removeFirst()

            if (analysis.isSpeechCandidate) {
                consecutiveSpeechFrames++
            } else {
                consecutiveSpeechFrames = 0
            }
            val minRms = recentRmsWindow.minOrNull() ?: 0f
            val maxRms = recentRmsWindow.maxOrNull() ?: 0f
            // Speech naturally exhibits envelope variation over time OR clear strong onset
            val hasSpeechEnvelope = (maxRms - minRms) >= 0.04f || analysis.voiceBandRatio >= 0.60f
            val shouldTriggerKws = consecutiveSpeechFrames >= requiredConsecutiveSpeechFrames && hasSpeechEnvelope
            return analysis to shouldTriggerKws
        }
    }

    companion object {
        private val SPEECH_FORMANT_FREQS = doubleArrayOf(320.0, 580.0, 950.0, 1450.0, 2200.0)
        private val NOISE_BAND_FREQS = doubleArrayOf(75.0, 5200.0, 6800.0)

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

        /**
         * Analyzes an ephemeral PCM frame using time-domain Zero-Crossing Rate + Hamming-windowed Goertzel spectral
         * power in human speech formant bands (320-2200 Hz) vs sub-bass/high-frequency noise bands.
         */
        fun analyzeAcousticFrame(
            samples: ShortArray,
            sampleCount: Int = samples.size,
            sampleRateHz: Int = 16_000,
            minRmsThreshold: Float = 0.14f
        ): AcousticSpeechFrame {
            val n = minOf(samples.size, sampleCount)
            if (n < 16) {
                return AcousticSpeechFrame(0f, 0f, 0f, false)
            }

            var sumSq = 0.0
            var zeroCrossings = 0
            var prevSample = samples[0].toInt()
            for (i in 0 until n) {
                val cur = samples[i].toInt()
                val norm = cur / 32768.0
                sumSq += norm * norm
                if ((cur >= 0 && prevSample < 0) || (cur < 0 && prevSample >= 0)) {
                    zeroCrossings++
                }
                prevSample = cur
            }
            val rms = (sqrt(sumSq / n).toFloat() * 3.5f).coerceIn(0f, 1f)
            val zcr = zeroCrossings.toFloat() / n.toFloat()

            // Skip spectral computation when background room is quiet
            if (rms < minRmsThreshold) {
                return AcousticSpeechFrame(rms, zcr, 0f, false)
            }

            var speechPower = 0.0
            for (freq in SPEECH_FORMANT_FREQS) {
                speechPower += goertzelPower(samples, n, sampleRateHz, freq)
            }
            var noisePower = 1e-6
            for (freq in NOISE_BAND_FREQS) {
                noisePower += goertzelPower(samples, n, sampleRateHz, freq)
            }

            val ratio = (speechPower / (speechPower + noisePower)).toFloat().coerceIn(0f, 1f)
            // Human speech formants have moderate ZCR (0.015..0.34) and dominant mid-band formant ratio (>= 0.52)
            val isSpeech = rms >= minRmsThreshold && zcr in 0.015f..0.38f && ratio >= 0.52f
            return AcousticSpeechFrame(
                rmsNormalized = rms,
                zeroCrossingRate = zcr,
                voiceBandRatio = ratio,
                isSpeechCandidate = isSpeech
            )
        }

        private fun goertzelPower(samples: ShortArray, n: Int, sampleRateHz: Int, targetFreqHz: Double): Double {
            val omega = (2.0 * PI * targetFreqHz) / sampleRateHz.toDouble()
            val coeff = 2.0 * cos(omega)
            var sPrev = 0.0
            var sPrev2 = 0.0
            for (i in 0 until n) {
                // Lightweight Hamming window to limit spectral leakage
                val w = 0.54 - 0.46 * cos((2.0 * PI * i) / (n - 1).coerceAtLeast(1))
                val x = (samples[i] / 32768.0) * w
                val s = x + coeff * sPrev - sPrev2
                sPrev2 = sPrev
                sPrev = s
            }
            return (sPrev2 * sPrev2 + sPrev * sPrev - coeff * sPrev * sPrev2).coerceAtLeast(0.0)
        }
    }
}
