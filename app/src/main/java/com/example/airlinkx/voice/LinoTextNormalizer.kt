package com.example.airlinkx.voice

import java.util.Locale
import kotlin.math.min

/**
 * Pure Kotlin Arabic & English text normalization and fuzzy matching helpers.
 * Handles Arabic diacritics (tashkeel), alef/hamza variants, teh marbuta,
 * alef maksura, tatweel, and punctuation stripping without external dependencies.
 */
object LinoTextNormalizer {

    private val arabicDiacritics = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val punctuationRegex = Regex("[\\p{Punct}،؛؟!.,\"'«»()\\[\\]{}]")
    private val multiSpaceRegex = Regex("\\s+")
    private val arabicCharRegex = Regex("[\\u0600-\\u06FF]")

    fun detectLanguageCode(text: String): String {
        return if (arabicCharRegex.containsMatchIn(text)) "ar" else "en"
    }

    fun normalize(input: String): String {
        if (input.isBlank()) return ""
        val lowered = input.lowercase(Locale.ROOT)
            .replace(arabicDiacritics, "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
            .replace('-', ' ')
            .replace(punctuationRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
        return lowered
    }

    fun tokenize(normalized: String): List<String> =
        normalized.split(' ').filter { it.isNotBlank() }

    fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)

        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }
}
