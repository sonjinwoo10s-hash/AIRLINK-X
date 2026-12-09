package com.example.airlinkx.voice

import com.example.airlinkx.core.domain.ConversationContext
import com.example.airlinkx.core.domain.LinoCommandInterpretation
import com.example.airlinkx.core.domain.LinoIntentType
import kotlin.math.abs

/**
 * Bilingual Arabic (MSA + Egyptian, Gulf, Levantine dialects) and English Command NLU engine.
 * Supports multi-candidate N-best reranking + contextual speech correction + dynamic app resolution.
 * Works completely on-device without cloud latency or microphone recording upload.
 */
class LinoNluEngine(
    private val wakeWordDetector: LinoWakeWordDetector = LinoWakeWordDetector(),
    private val installedAppResolver: InstalledAppResolver? = null
) {

    /**
     * Evaluates N-best speech recognition hypotheses from SpeechRecognizer and selects the
     * highest-scoring valid interpretation while preferring contextual follow-ups and known apps.
     */
    fun interpretCandidates(
        candidates: List<String>,
        customWakeWord: String = "LINO",
        context: ConversationContext = ConversationContext(),
        nowMs: Long = System.currentTimeMillis(),
        awaitingConfirmation: Boolean = false,
        confidenceThreshold: Float = 0.55f
    ): LinoCommandInterpretation {
        val cleaned = candidates.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleaned.isEmpty()) {
            return LinoCommandInterpretation(
                rawTranscript = "",
                normalizedText = "",
                intent = LinoIntentType.UNKNOWN,
                confidence = 0f
            )
        }

        var best: LinoCommandInterpretation? = null
        var bestScore = -1f

        cleaned.forEachIndexed { index, raw ->
            val candidate = interpret(
                rawTranscript = raw,
                customWakeWord = customWakeWord,
                context = context,
                nowMs = nowMs,
                awaitingConfirmation = awaitingConfirmation,
                confidenceThreshold = confidenceThreshold
            )
            // Give subtle tie-breaker preference to higher ASR rank, while letting clear known intents beat noisy rank-0
            val rankBonus = (0.04f - index * 0.01f).coerceAtLeast(0f)
            val clarityBonus = if (candidate.intent != LinoIntentType.UNKNOWN && !candidate.needsClarification) 0.15f else 0f
            val totalScore = candidate.confidence + rankBonus + clarityBonus
            if (best == null || totalScore > bestScore) {
                best = candidate
                bestScore = totalScore
            }
        }
        return best!!
    }

    fun interpret(
        rawTranscript: String,
        customWakeWord: String = "LINO",
        context: ConversationContext = ConversationContext(),
        nowMs: Long = System.currentTimeMillis(),
        awaitingConfirmation: Boolean = false,
        confidenceThreshold: Float = 0.55f
    ): LinoCommandInterpretation {
        val lang = LinoTextNormalizer.detectLanguageCode(rawTranscript)
        val normalizedFull = applyPhoneticSpeechCorrections(LinoTextNormalizer.normalize(rawTranscript))
        if (normalizedFull.isBlank()) {
            return LinoCommandInterpretation(
                rawTranscript = rawTranscript,
                normalizedText = "",
                intent = LinoIntentType.UNKNOWN,
                confidence = 0f,
                languageCode = lang
            )
        }

        val wake = wakeWordDetector.detect(rawTranscript, customWakeWord)
        val commandText = applyPhoneticSpeechCorrections(
            if (wake.detected) wake.remainingCommand else normalizedFull
        )

        if (wake.detected && commandText.isBlank()) {
            return LinoCommandInterpretation(
                rawTranscript = rawTranscript,
                normalizedText = normalizedFull,
                intent = LinoIntentType.WAKE_ONLY,
                confidence = wake.confidence,
                languageCode = lang
            )
        }

        // Yes/No confirmation responses when awaiting confirmation
        if (awaitingConfirmation) {
            if (isYesConfirmation(commandText)) {
                return LinoCommandInterpretation(
                    rawTranscript = rawTranscript,
                    normalizedText = commandText,
                    intent = LinoIntentType.CONFIRM_YES,
                    confidence = 0.96f,
                    languageCode = lang
                )
            }
            if (isNoConfirmation(commandText)) {
                return LinoCommandInterpretation(
                    rawTranscript = rawTranscript,
                    normalizedText = commandText,
                    intent = LinoIntentType.CONFIRM_NO,
                    confidence = 0.96f,
                    languageCode = lang
                )
            }
        }

        // Conversational follow-up context ("again", "louder", "تاني", "أعلى", "to tablet")
        val contextActive = context.lastIntent != LinoIntentType.UNKNOWN && nowMs <= context.awaitingFollowUpUntilMs
        if (contextActive) {
            interpretFollowUp(rawTranscript, commandText, lang, context)?.let { return it }
        }

        // Reopen last launched app ("open the app i was using", "افتح التطبيق اللي كنت بستخدمه")
        if (containsAny(commandText, listOf(
                "open the app i was using", "reopen last app", "last app", "previous app",
                "افتح التطبيق اللي كنت بستخدمه", "افتح التطبيق السابق", "ارجع للتطبيق السابق", "التطبيق الي كنت فاتحه"
            ))
        ) {
            if (context.lastLaunchedTarget.isNotBlank()) {
                return buildResult(
                    rawTranscript,
                    commandText,
                    LinoIntentType.OPEN_APP,
                    0.91f,
                    lang,
                    targetParameter = context.lastLaunchedTarget
                ).copy(isFollowUp = true)
            }
            return LinoCommandInterpretation(
                rawTranscript = rawTranscript,
                normalizedText = commandText,
                intent = LinoIntentType.OPEN_APP,
                confidence = 0.62f,
                languageCode = lang,
                needsClarification = true,
                clarificationQuestionEn = "Which app would you like me to reopen?",
                clarificationQuestionAr = "ما اسم التطبيق الذي كنت تستخدمه وتريد فتحه؟"
            )
        }

        val matched = matchCoreIntent(rawTranscript, commandText, lang)

        if (matched.intent == LinoIntentType.UNKNOWN || matched.confidence < confidenceThreshold) {
            return matched.copy(
                needsClarification = true,
                clarificationQuestionEn = matched.clarificationQuestionEn.ifBlank {
                    "Sorry, I didn't catch that command clearly. Would you like me to open an app, take a screenshot, adjust volume, or send a file?"
                },
                clarificationQuestionAr = matched.clarificationQuestionAr.ifBlank {
                    "عذراً لم أفهم الأمر بوضوح. هل تريد فتح تطبيق، أم أخذ لقطة شاشة، أم التحكم بالصوت؟"
                }
            )
        }

        return matched
    }

    private fun applyPhoneticSpeechCorrections(text: String): String {
        if (text.isBlank()) return text
        return text
            .replace("you tube", "youtube")
            .replace("whats app", "whatsapp")
            .replace("واي فاي", "واي فاي")
            .replace("يوت يوب", "يوتيوب")
            .replace("يا تيوب", "يوتيوب")
            .replace("يو تيوب", "يوتيوب")
            .replace("واتس اب", "واتساب")
            .replace("انستقرام", "انستجرام")
            .replace("اسكرين شوت", "سكرين شوت")
            .replace("سكرينة", "سكرين شوت")
            .replace("سكرينه", "سكرين شوت")
            .replace("لقطه شاشه", "لقطه شاشه")
            .trim()
    }

    private fun interpretFollowUp(
        rawTranscript: String,
        cmd: String,
        lang: String,
        context: ConversationContext
    ): LinoCommandInterpretation? {
        val repeatTokens = listOf("again", "repeat", "do it again", "same", "more", "تاني", "مرة تانية", "مره ثانيه", "كمان", "عيدها", "كرر", "نفس الامر", "اكثر")
        if (repeatTokens.any { cmd == it || cmd.contains(it) }) {
            return LinoCommandInterpretation(
                rawTranscript = rawTranscript,
                normalizedText = cmd,
                intent = context.lastIntent,
                confidence = 0.86f,
                targetParameter = context.lastTargetParameter,
                languageCode = lang,
                requiresConfirmation = isSensitiveIntent(context.lastIntent),
                isFollowUp = true
            )
        }

        val louderTokens = listOf("louder", "higher", "up", "ارفع اكثر", "اعلي", "علي كمان", "زود كمان")
        if ((context.lastIntent == LinoIntentType.VOLUME_UP || context.lastIntent == LinoIntentType.VOLUME_DOWN) &&
            louderTokens.any { cmd.contains(it) }
        ) {
            return LinoCommandInterpretation(
                rawTranscript = rawTranscript,
                normalizedText = cmd,
                intent = LinoIntentType.VOLUME_UP,
                confidence = 0.88f,
                languageCode = lang,
                isFollowUp = true
            )
        }

        val quieterTokens = listOf("quieter", "softer", "lower", "وطي اكثر", "اخفض", "اقل")
        if ((context.lastIntent == LinoIntentType.VOLUME_UP || context.lastIntent == LinoIntentType.VOLUME_DOWN) &&
            quieterTokens.any { cmd.contains(it) }
        ) {
            return LinoCommandInterpretation(
                rawTranscript = rawTranscript,
                normalizedText = cmd,
                intent = LinoIntentType.VOLUME_DOWN,
                confidence = 0.88f,
                languageCode = lang,
                isFollowUp = true
            )
        }

        if (context.lastIntent == LinoIntentType.SEND_TO_DEVICE && context.lastTargetParameter.isBlank()) {
            val target = extractDeviceTarget(cmd)
            if (target.isNotBlank()) {
                return LinoCommandInterpretation(
                    rawTranscript = rawTranscript,
                    normalizedText = cmd,
                    intent = LinoIntentType.SEND_TO_DEVICE,
                    confidence = 0.90f,
                    targetParameter = target,
                    languageCode = lang,
                    requiresConfirmation = true,
                    isFollowUp = true
                )
            }
        }
        return null
    }

    private fun matchCoreIntent(rawTranscript: String, cmd: String, lang: String): LinoCommandInterpretation {
        // 1. Stop / Pause / Resume LINO listening controls
        if (containsAny(cmd, listOf(
                "stop listening", "turn off lino", "disable listening", "go to sleep", "sleep mode",
                "اوقف الاستماع", "وقف الاستماع", "اسكت", "نام يا لينو", "توقف عن الاستماع", "عطل لينو", "اقفل لينو"
            ))
        ) {
            return buildResult(rawTranscript, cmd, LinoIntentType.STOP_LISTENING, 0.96f, lang)
        }
        if (containsAny(cmd, listOf("pause listening", "hold on", "اوقف مؤقتا", "انتظر"))) {
            return buildResult(rawTranscript, cmd, LinoIntentType.PAUSE_LISTENING, 0.92f, lang)
        }
        if (containsAny(cmd, listOf("resume listening", "wake up", "كمل استماع", "استئناف الاستماع", "اصحي"))) {
            return buildResult(rawTranscript, cmd, LinoIntentType.RESUME_LISTENING, 0.92f, lang)
        }

        // 2. Wi-Fi On / Off
        val mentionsWifi = containsAny(cmd, listOf("wifi", "wi fi", "واي فاي", "الواي فاي", "وايفاي", "الوايفاي", "انترنت"))
        if (mentionsWifi) {
            val turnOff = containsAny(cmd, listOf("off", "disable", "disconnect", "close", "اقفل", "اطفي", "اطفئ", "ايقاف", "عطل", "فصل", "قفل", "سكر"))
            val turnOn = containsAny(cmd, listOf("on", "enable", "connect", "open", "turn on", "شغل", "افتح", "فعل", "وصل"))
            if (turnOff && !turnOn) {
                return buildResult(rawTranscript, cmd, LinoIntentType.WIFI_OFF, 0.93f, lang, requiresConfirmation = true)
            }
            if (turnOn && !turnOff) {
                return buildResult(rawTranscript, cmd, LinoIntentType.WIFI_ON, 0.93f, lang)
            }
            return LinoCommandInterpretation(
                rawTranscript = rawTranscript,
                normalizedText = cmd,
                intent = LinoIntentType.WIFI_ON,
                confidence = 0.62f,
                languageCode = lang,
                needsClarification = true,
                clarificationQuestionEn = "Do you want to turn Wi-Fi on or off?",
                clarificationQuestionAr = "هل تريد تشغيل الواي فاي أم إيقافه؟"
            )
        }

        // 3. Screenshot capture ("خد سكرينة", "take a screenshot")
        if (containsAny(cmd, listOf(
                "screenshot", "screen shot", "capture screen", "take a picture of screen", "grabshot",
                "لقطه شاشه", "لقطه للشاشه", "صور الشاشه", "التقط الشاشه", "سكرين شوت", "اسكرين", "خد سكرين", "اخذ سكرين"
            )) || cmd.contains("سكرين")
        ) {
            return buildResult(rawTranscript, cmd, LinoIntentType.TAKE_SCREENSHOT, 0.95f, lang)
        }

        // 4. Send image/file to device
        val targetDevice = extractDeviceTarget(cmd)
        val hasSendVerb = containsAny(cmd, listOf(
            "send this", "send image", "send photo", "send screenshot", "send file", "share to", "send to", "send",
            "ابعت", "ارسل", "ابعث", "ابعتها", "ارسلها", "شارك", "بعت"
        ))
        val mentionsGenericTarget = targetDevice.isNotBlank() ||
            containsAny(cmd, listOf("tablet", "pc", "laptop", "computer", "phone", "browser", "device", "جهاز", "هنا"))
        if (hasSendVerb && mentionsGenericTarget) {
            if (targetDevice.isBlank()) {
                return LinoCommandInterpretation(
                    rawTranscript = rawTranscript,
                    normalizedText = cmd,
                    intent = LinoIntentType.SEND_TO_DEVICE,
                    confidence = 0.66f,
                    languageCode = lang,
                    needsClarification = true,
                    clarificationQuestionEn = "Which paired device would you like to send this to?",
                    clarificationQuestionAr = "إلى أي جهاز مقترن تريد إرسال هذا الملف؟"
                )
            }
            return buildResult(
                rawTranscript, cmd, LinoIntentType.SEND_TO_DEVICE, 0.92f, lang,
                targetParameter = targetDevice, requiresConfirmation = true
            )
        }

        // 5. File transfer start
        if (containsAny(cmd, listOf(
                "start file transfer", "file transfer", "transfer file", "air transfer", "send staged", "transfer files",
                "ابدا النقل", "بدء النقل", "نقل الملفات", "انقل الملفات", "انقل الملف", "شغل النقل", "نقل هوائي"
            ))
        ) {
            return buildResult(rawTranscript, cmd, LinoIntentType.START_FILE_TRANSFER, 0.93f, lang, requiresConfirmation = true)
        }

        // 6. Volume Up / Down ("علي الصوت شوية", "وطي الصوت شوية")
        val mentionsVolume = containsAny(cmd, listOf("volume", "sound", "audio", "صوت", "الصوت"))
        if (mentionsVolume || containsAny(cmd, listOf("louder", "quieter", "ارفع الصوت", "علي الصوت", "وطي الصوت", "اخفض الصوت", "زود الصوت", "نقص الصوت"))) {
            val down = containsAny(cmd, listOf("down", "lower", "decrease", "quieter", "softer", "mute", "reduce", "وطي", "اخفض", "نقص", "قلل", "انزل", "واطي"))
            val up = containsAny(cmd, listOf("up", "raise", "increase", "louder", "higher", "max", "ارفع", "علي", "زود", "كبر", "اعلي", "عالي"))
            if (up && !down) return buildResult(rawTranscript, cmd, LinoIntentType.VOLUME_UP, 0.94f, lang)
            if (down && !up) return buildResult(rawTranscript, cmd, LinoIntentType.VOLUME_DOWN, 0.94f, lang)
        }

        // 7. Media Controls
        if (containsAny(cmd, listOf(
                "pause the video", "pause video", "pause music", "pause media", "pause",
                "وقف الفيديو", "اوقف الفيديو", "ايقاف الفيديو", "وقف المقطع", "اوقف التشغيل", "ستوب فيديو"
            ))
        ) {
            return buildResult(rawTranscript, cmd, LinoIntentType.MEDIA_PAUSE, 0.94f, lang)
        }
        if (containsAny(cmd, listOf(
                "play the video", "play video", "play music", "resume video", "resume playback",
                "شغل الفيديو", "شغل المقطع", "كمل الفيديو", "كمل", "تشغيل الوسائط", "استئناف التشغيل"
            ))
        ) {
            return buildResult(rawTranscript, cmd, LinoIntentType.MEDIA_PLAY, 0.92f, lang)
        }
        if (containsAny(cmd, listOf("next track", "next song", "next video", "التالي", "المقطع التالي", "الاغنيه التاليه", "الي بعده"))) {
            return buildResult(rawTranscript, cmd, LinoIntentType.MEDIA_NEXT, 0.91f, lang)
        }
        if (containsAny(cmd, listOf("previous track", "previous song", "last song", "السابق", "المقطع السابق", "الي قبله"))) {
            return buildResult(rawTranscript, cmd, LinoIntentType.MEDIA_PREVIOUS, 0.91f, lang)
        }

        // 8. Scroll Up / Down & Navigation Back ("انزل تحت", "اطلع فوق", "ارجع")
        if (containsAny(cmd, listOf(
                "scroll down", "swipe down", "page down", "move down",
                "مرر للاسفل", "انزل لتحت", "انزل تحت", "انزل", "تمرير للاسفل", "اسحب لتحت"
            ))
        ) {
            return buildResult(rawTranscript, cmd, LinoIntentType.SCROLL_DOWN, 0.94f, lang)
        }
        if (containsAny(cmd, listOf(
                "scroll up", "swipe up", "page up", "move up",
                "مرر للاعلي", "اطلع لفوق", "اطلع فوق", "اطلع", "تمرير للاعلي", "اسحب لفوق"
            ))
        ) {
            return buildResult(rawTranscript, cmd, LinoIntentType.SCROLL_UP, 0.94f, lang)
        }
        if (containsAny(cmd, listOf("go back", "navigate back", "back", "ارجع", "رجوع", "للخلف"))) {
            return buildResult(rawTranscript, cmd, LinoIntentType.NAVIGATE_BACK, 0.90f, lang)
        }

        // 9. Lock device
        if (containsAny(cmd, listOf("lock screen", "lock phone", "lock device", "اقفل الشاشه", "قفل الشاشه", "اقفل الجهاز"))) {
            return buildResult(rawTranscript, cmd, LinoIntentType.LOCK_DEVICE, 0.92f, lang, requiresConfirmation = true)
        }

        // 10. Open Camera / Open Installed App ("افتح يوتيوب", "شغل الواتس", "وديني لليوتيوب", "افتح <app>")
        if (containsAny(cmd, listOf("open camera", "launch camera", "start camera", "camera", "افتح الكاميرا", "شغل الكاميرا", "الكاميرا", "كاميرا"))) {
            return buildResult(rawTranscript, cmd, LinoIntentType.OPEN_CAMERA, 0.95f, lang)
        }

        val appTarget = extractOpenAppTarget(cmd)
        if (appTarget != null) {
            return buildResult(rawTranscript, cmd, LinoIntentType.OPEN_APP, 0.89f, lang, targetParameter = appTarget)
        }
        if (containsAny(cmd, listOf("open app", "launch app", "افتح تطبيق", "افتح البرنامج"))) {
            return LinoCommandInterpretation(
                rawTranscript = rawTranscript,
                normalizedText = cmd,
                intent = LinoIntentType.OPEN_APP,
                confidence = 0.60f,
                languageCode = lang,
                needsClarification = true,
                clarificationQuestionEn = "Which app would you like me to open?",
                clarificationQuestionAr = "ما اسم التطبيق الذي تريد فتحه؟"
            )
        }

        return LinoCommandInterpretation(
            rawTranscript = rawTranscript,
            normalizedText = cmd,
            intent = LinoIntentType.UNKNOWN,
            confidence = 0.20f,
            languageCode = lang
        )
    }

    private fun extractDeviceTarget(cmd: String): String {
        val deviceKeywords = mapOf(
            "tablet" to "tablet",
            "تابلت" to "tablet",
            "ايباد" to "tablet",
            "ipad" to "tablet",
            "laptop" to "laptop",
            "لابتوب" to "laptop",
            "pc" to "pc",
            "computer" to "pc",
            "كمبيوتر" to "pc",
            "browser" to "browser",
            "متصفح" to "browser",
            "phone" to "phone",
            "موبايل" to "phone",
            "جوال" to "phone",
            "تلفون" to "phone"
        )
        for ((k, canonical) in deviceKeywords) {
            if (cmd.contains(k)) return canonical
        }
        return ""
    }

    private fun extractOpenAppTarget(cmd: String): String? {
        val isOpenVerb = containsAny(cmd, listOf("open", "launch", "start", "go to", "switch to", "take me to", "افتح", "شغل", "وديني", "روح", "ادخل"))
        if (!isOpenVerb) return null

        val knownAliases = mapOf(
            "settings" to "settings",
            "الاعدادات" to "settings",
            "اعدادات" to "settings",
            "الضبط" to "settings",
            "gallery" to "gallery",
            "photos" to "gallery",
            "المعرض" to "gallery",
            "الصور" to "gallery",
            "جاليري" to "gallery",
            "browser" to "browser",
            "chrome" to "browser",
            "المتصفح" to "browser",
            "كروم" to "browser",
            "youtube" to "youtube",
            "يوتيوب" to "youtube",
            "اليوتيوب" to "youtube",
            "whatsapp" to "whatsapp",
            "واتس" to "whatsapp",
            "الواتس" to "whatsapp",
            "واتساب" to "whatsapp",
            "الواتساب" to "whatsapp",
            "telegram" to "telegram",
            "تليجرام" to "telegram",
            "instagram" to "instagram",
            "انستا" to "instagram",
            "انستجرام" to "instagram",
            "facebook" to "facebook",
            "فيسبوك" to "facebook",
            "فيس" to "facebook",
            "tiktok" to "tiktok",
            "تيكتوك" to "tiktok",
            "spotify" to "spotify",
            "سبوتيفاي" to "spotify",
            "maps" to "maps",
            "خرائط" to "maps",
            "files" to "files",
            "الملفات" to "files",
            "air control" to "air_control",
            "studio" to "studio"
        )
        for ((k, v) in knownAliases) {
            if (cmd.contains(k)) return v
        }

        // Dynamic fallback: extract remaining app name after verb and verify with InstalledAppResolver if available
        val query = extractRemainingQueryAfterOpenVerb(cmd)
        if (query.isBlank() || query in listOf("app", "تطبيق", "برنامج", "البرنامج")) return null
        val resolved = installedAppResolver?.resolveApp(query)
        return resolved?.packageName ?: query
    }

    private fun extractRemainingQueryAfterOpenVerb(cmd: String): String {
        val prefixes = listOf(
            "open ", "launch ", "start ", "go to ", "switch to ", "take me to ",
            "افتح ", "شغل ", "وديني على ", "وديني ", "روح ل", "ادخل علي ", "ادخل على "
        )
        var remainder = cmd
        for (p in prefixes) {
            if (remainder.startsWith(p)) {
                remainder = remainder.removePrefix(p).trim()
                break
            } else if (remainder.contains(" $p")) {
                remainder = remainder.substringAfter(" $p").trim()
                break
            }
        }
        if (remainder.startsWith("لل") && remainder.length > 4) {
            remainder = "ال" + remainder.removePrefix("لل")
        } else if (remainder.startsWith("ل") && remainder.length > 4) {
            remainder = remainder.removePrefix("ل")
        }
        return remainder.trim()
    }

    private fun isYesConfirmation(cmd: String): Boolean =
        containsAny(cmd, listOf("yes", "yeah", "yep", "confirm", "do it", "proceed", "ok", "okay", "sure", "نعم", "ايوه", "ايوة", "اوك", "تمام", "موافق", "اكيد", "نفذ"))

    private fun isNoConfirmation(cmd: String): Boolean =
        containsAny(cmd, listOf("no", "nope", "cancel", "abort", "dont", "stop", "لا", "لأ", "الغاء", "الغي", "توقف", "مش عايز", "بلاش"))

    private fun isSensitiveIntent(intent: LinoIntentType): Boolean = when (intent) {
        LinoIntentType.WIFI_OFF,
        LinoIntentType.SEND_TO_DEVICE,
        LinoIntentType.START_FILE_TRANSFER,
        LinoIntentType.LOCK_DEVICE -> true
        else -> false
    }

    private fun buildResult(
        rawTranscript: String,
        cmd: String,
        intent: LinoIntentType,
        confidence: Float,
        lang: String,
        targetParameter: String = "",
        requiresConfirmation: Boolean = false
    ) = LinoCommandInterpretation(
        rawTranscript = rawTranscript,
        normalizedText = cmd,
        intent = intent,
        confidence = confidence,
        targetParameter = targetParameter,
        languageCode = lang,
        requiresConfirmation = requiresConfirmation
    )

    private fun containsAny(text: String, phrases: List<String>): Boolean {
        val padded = " $text "
        return phrases.any { phrase ->
            if (phrase.contains(' ')) text.contains(phrase) else padded.contains(" $phrase ")
        }
    }
}
