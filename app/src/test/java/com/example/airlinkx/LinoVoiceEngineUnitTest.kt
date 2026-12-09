package com.example.airlinkx

import com.example.airlinkx.action.ActionConflictResolver
import com.example.airlinkx.core.domain.ActionCategory
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.ConversationContext
import com.example.airlinkx.core.domain.GestureLifecycleState
import com.example.airlinkx.core.domain.GestureRuleConfig
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.LinoIntentType
import com.example.airlinkx.vision.ConfirmedGestureEvent
import com.example.airlinkx.voice.LinoNluEngine
import com.example.airlinkx.voice.LinoWakeWordDetector
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LinoVoiceEngineUnitTest {

    private val wakeDetector = LinoWakeWordDetector()
    private val nlu = LinoNluEngine(wakeDetector)

    @Test
    fun `wake word detects English, Arabic, fuzzy variant, and custom wake words`() {
        val enWake = wakeDetector.detect("Hey LINO")
        assertThat(enWake.detected).isTrue()
        assertThat(enWake.remainingCommand).isEmpty()

        val arInline = wakeDetector.detect("يا لينو افتح الكاميرا")
        assertThat(arInline.detected).isTrue()
        assertThat(arInline.remainingCommand).isEqualTo("افتح الكاميرا")

        val fuzzy = wakeDetector.detect("Hey Leno turn Wi-Fi on")
        assertThat(fuzzy.detected).isTrue()
        assertThat(fuzzy.remainingCommand).isEqualTo("turn wi fi on")

        val custom = wakeDetector.detect("Hey Nova take a screenshot", customWakeWord = "Nova")
        assertThat(custom.detected).isTrue()
        assertThat(custom.remainingCommand).isEqualTo("take a screenshot")

        val unrelated = wakeDetector.detect("the weather outside is sunny today", customWakeWord = "LINO")
        assertThat(unrelated.detected).isFalse()
    }

    @Test
    fun `ephemeral PCM VAD RMS responds proportionally to signal amplitude`() {
        val silence = ShortArray(256) { 0 }
        val speech = ShortArray(256) { 12_000 }
        assertThat(LinoWakeWordDetector.computeAcousticRmsNormalized(silence)).isEqualTo(0f)
        assertThat(LinoWakeWordDetector.computeAcousticRmsNormalized(speech)).isGreaterThan(0.5f)
    }

    @Test
    fun `English commands resolve to accurate LINO intents with sensitive flags`() {
        assertThat(nlu.interpret("Turn Wi-Fi on.").intent).isEqualTo(LinoIntentType.WIFI_ON)

        val wifiOff = nlu.interpret("Turn Wi-Fi off.")
        assertThat(wifiOff.intent).isEqualTo(LinoIntentType.WIFI_OFF)
        assertThat(wifiOff.requiresConfirmation).isTrue()

        assertThat(nlu.interpret("Take a screenshot.").intent).isEqualTo(LinoIntentType.TAKE_SCREENSHOT)

        val sendImg = nlu.interpret("Send this image to my tablet.")
        assertThat(sendImg.intent).isEqualTo(LinoIntentType.SEND_TO_DEVICE)
        assertThat(sendImg.targetParameter).isEqualTo("tablet")
        assertThat(sendImg.requiresConfirmation).isTrue()

        assertThat(nlu.interpret("Increase volume.").intent).isEqualTo(LinoIntentType.VOLUME_UP)
        assertThat(nlu.interpret("Open camera.").intent).isEqualTo(LinoIntentType.OPEN_CAMERA)
        assertThat(nlu.interpret("Pause the video.").intent).isEqualTo(LinoIntentType.MEDIA_PAUSE)
        assertThat(nlu.interpret("Start file transfer.").intent).isEqualTo(LinoIntentType.START_FILE_TRANSFER)
        assertThat(nlu.interpret("Scroll down.").intent).isEqualTo(LinoIntentType.SCROLL_DOWN)
        assertThat(nlu.interpret("Stop listening.").intent).isEqualTo(LinoIntentType.STOP_LISTENING)
    }

    @Test
    fun `Arabic dialects and MSA commands resolve accurately`() {
        val r1 = nlu.interpret("يا لينو شغل الواي فاي")
        assertThat(r1.languageCode).isEqualTo("ar")
        assertThat(r1.intent).isEqualTo(LinoIntentType.WIFI_ON)

        val r2 = nlu.interpret("خذ لقطة شاشة")
        assertThat(r2.intent).isEqualTo(LinoIntentType.TAKE_SCREENSHOT)

        val r3 = nlu.interpret("ابعت الصورة دي للتابلت")
        assertThat(r3.intent).isEqualTo(LinoIntentType.SEND_TO_DEVICE)
        assertThat(r3.targetParameter).isEqualTo("tablet")

        assertThat(nlu.interpret("علّي الصوت شوية").intent).isEqualTo(LinoIntentType.VOLUME_UP)
        assertThat(nlu.interpret("وطّي الصوت").intent).isEqualTo(LinoIntentType.VOLUME_DOWN)
        assertThat(nlu.interpret("افتح الكاميرا").intent).isEqualTo(LinoIntentType.OPEN_CAMERA)
        assertThat(nlu.interpret("وقّف الفيديو").intent).isEqualTo(LinoIntentType.MEDIA_PAUSE)
        assertThat(nlu.interpret("انزل لتحت").intent).isEqualTo(LinoIntentType.SCROLL_DOWN)
        assertThat(nlu.interpret("اوقف الاستماع").intent).isEqualTo(LinoIntentType.STOP_LISTENING)
    }

    @Test
    fun `conversation follow-up context and yes-no confirmation work across turns`() {
        val now = 10_000L
        val ctx = ConversationContext(
            lastIntent = LinoIntentType.VOLUME_UP,
            lastLanguageCode = "en",
            awaitingFollowUpUntilMs = now + 15_000L
        )
        val followUp = nlu.interpret("louder", context = ctx, nowMs = now + 2_000L)
        assertThat(followUp.isFollowUp).isTrue()
        assertThat(followUp.intent).isEqualTo(LinoIntentType.VOLUME_UP)

        val repeatAr = nlu.interpret("تاني", context = ctx, nowMs = now + 3_000L)
        assertThat(repeatAr.isFollowUp).isTrue()
        assertThat(repeatAr.intent).isEqualTo(LinoIntentType.VOLUME_UP)

        val yesConfirm = nlu.interpret("أيوة تمام", awaitingConfirmation = true)
        assertThat(yesConfirm.intent).isEqualTo(LinoIntentType.CONFIRM_YES)

        val noConfirm = nlu.interpret("no cancel", awaitingConfirmation = true)
        assertThat(noConfirm.intent).isEqualTo(LinoIntentType.CONFIRM_NO)
    }

    @Test
    fun `ambiguous or below-threshold commands ask clarification questions`() {
        val ambiguousWifi = nlu.interpret("Wi-Fi")
        assertThat(ambiguousWifi.needsClarification).isTrue()
        assertThat(ambiguousWifi.clarificationQuestionEn).contains("on or off")

        val lowConfidence = nlu.interpret("random gibberish phrase")
        assertThat(lowConfidence.intent).isEqualTo(LinoIntentType.UNKNOWN)
        assertThat(lowConfidence.needsClarification).isTrue()
    }

    @Test
    fun `unified conflict resolver suppresses overlapping gesture right after voice action`() {
        val resolver = ActionConflictResolver()
        val now = 50_000L
        // Voice just triggered SCREENSHOT
        resolver.recordUnifiedCategoryTrigger(ActionCategory.SCREENSHOT, now)

        val rules = listOf(
            GestureRuleConfig(
                gesture = GestureType.GRABSHOT_SEQUENCE,
                primaryAction = AirActionType.SCREEN_START_CAPTURE,
                cooldownMs = 1500L
            ),
            GestureRuleConfig(
                gesture = GestureType.AIR_TRANSFER_SEQUENCE,
                primaryAction = AirActionType.TRANSFER_START,
                cooldownMs = 1500L
            )
        )

        // Overlapping gesture screenshot 200ms later is suppressed cleanly
        val shotInv = resolver.resolve(
            ConfirmedGestureEvent(GestureType.GRABSHOT_SEQUENCE, 0.9f, GestureLifecycleState.BEGINNING, now + 200L, 0.5f, 0.5f),
            rules
        )
        assertThat(shotInv).isEmpty()

        // Mutually exclusive Transfer right after Screenshot voice command is also suppressed
        val xferInv = resolver.resolve(
            ConfirmedGestureEvent(GestureType.AIR_TRANSFER_SEQUENCE, 0.9f, GestureLifecycleState.BEGINNING, now + 300L, 0.5f, 0.5f),
            rules
        )
        assertThat(xferInv).isEmpty()

        // Once cooldown passes, gestures fire normally again
        val laterInv = resolver.resolve(
            ConfirmedGestureEvent(GestureType.GRABSHOT_SEQUENCE, 0.9f, GestureLifecycleState.BEGINNING, now + 2000L, 0.5f, 0.5f),
            rules
        )
        assertThat(laterInv).hasSize(1)
    }

    @Test
    fun `NLU resolves transfer commands, Arabic resume, and last-used app recall`() {
        assertThat(nlu.interpret("كمل").intent).isEqualTo(LinoIntentType.MEDIA_PLAY)
        assertThat(nlu.interpret("انقل الملف").intent).isEqualTo(LinoIntentType.START_FILE_TRANSFER)
        assertThat(nlu.interpret("transfer file").intent).isEqualTo(LinoIntentType.START_FILE_TRANSFER)

        val ctx = ConversationContext(
            lastLaunchedTarget = "com.spotify.music",
            lastLaunchedLabel = "Spotify"
        )
        val recall = nlu.interpret("open the app i was using", context = ctx)
        assertThat(recall.intent).isEqualTo(LinoIntentType.OPEN_APP)
        assertThat(recall.targetParameter).isEqualTo("com.spotify.music")

        val styles = com.example.airlinkx.core.domain.LinoVoiceStyle.entries
        assertThat(styles).hasSize(5)
        assertThat(com.example.airlinkx.core.domain.LinoVoiceStyle.PROFESSIONAL_MALE.pitchMultiplier).isLessThan(1.0f)
        assertThat(com.example.airlinkx.core.domain.LinoVoiceStyle.FRIENDLY_FEMALE.pitchMultiplier).isGreaterThan(1.0f)
    }

    @Test
    fun `acoustic wake gate rejects steady low-frequency hum and accepts modulated speech-band signal`() {
        val gate = LinoWakeWordDetector.AcousticWakeGate(minRmsThreshold = 0.14f, requiredConsecutiveSpeechFrames = 2)
        // Steady 65 Hz hum
        val hum = ShortArray(320) { i ->
            (8_000.0 * kotlin.math.sin(2.0 * Math.PI * 65.0 * i / 16_000.0)).toInt().toShort()
        }
        repeat(4) {
            val (frame, trig) = gate.evaluateFrame(hum)
            assertThat(frame.isSpeechCandidate).isFalse()
            assertThat(trig).isFalse()
        }

        // Modulated 600 Hz + 1450 Hz formant speech-like burst after a quiet lead-in
        gate.reset()
        val quiet = ShortArray(320) { 100 }
        gate.evaluateFrame(quiet)
        val speechBurst = ShortArray(320) { i ->
            val v = 9_000.0 * kotlin.math.sin(2.0 * Math.PI * 580.0 * i / 16_000.0) +
                6_000.0 * kotlin.math.sin(2.0 * Math.PI * 1450.0 * i / 16_000.0)
            v.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        val (_, firstTrig) = gate.evaluateFrame(speechBurst)
        assertThat(firstTrig).isFalse()
        val (secondFrame, secondTrig) = gate.evaluateFrame(speechBurst)
        assertThat(secondFrame.isSpeechCandidate).isTrue()
        assertThat(secondTrig).isTrue()
    }
}
