package com.example.airlinkx

import com.example.airlinkx.action.ActionConflictResolver
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.GestureLifecycleState
import com.example.airlinkx.core.domain.GestureRuleConfig
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.HandLandmarkPoint
import com.example.airlinkx.core.domain.HandednessType
import com.example.airlinkx.vision.ConfirmedGestureEvent
import com.example.airlinkx.vision.GestureClassifier
import com.example.airlinkx.vision.TemporalGestureEngine
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GestureEngineUnitTest {

    private fun makeHandLandmarks(
        thumbOpen: Boolean = true,
        indexOpen: Boolean = true,
        middleOpen: Boolean = true,
        ringOpen: Boolean = true,
        pinkyOpen: Boolean = true,
        pinch: Boolean = false,
        centerX: Float = 0.5f,
        centerY: Float = 0.5f,
        scale: Float = 1.0f
    ): List<HandLandmarkPoint> {
        val pts = MutableList(21) { HandLandmarkPoint(it, centerX, centerY, 0f) }
        val s = 0.14f * scale
        // Wrist
        pts[0] = HandLandmarkPoint(0, centerX, centerY + s, 0f)
        // Thumb (1..4)
        pts[1] = HandLandmarkPoint(1, centerX - 0.5f * s, centerY + 0.6f * s, 0f)
        pts[2] = HandLandmarkPoint(2, centerX - 0.8f * s, centerY + 0.2f * s, 0f)
        pts[3] = HandLandmarkPoint(3, centerX - (if (thumbOpen) 1.05f else 0.45f) * s, centerY - 0.1f * s, 0f)
        pts[4] = HandLandmarkPoint(4, centerX - (if (thumbOpen) 1.35f else 0.20f) * s, centerY - 0.3f * s, 0f)

        fun finger(mcpIdx: Int, xOff: Float, open: Boolean) {
            pts[mcpIdx] = HandLandmarkPoint(mcpIdx, centerX + xOff * s, centerY - 0.1f * s, 0f)
            pts[mcpIdx + 1] = HandLandmarkPoint(mcpIdx + 1, centerX + xOff * s, centerY - 0.5f * s, 0f)
            pts[mcpIdx + 2] = HandLandmarkPoint(mcpIdx + 2, centerX + xOff * s, centerY - (if (open) 0.85f else 0.25f) * s, 0f)
            pts[mcpIdx + 3] = HandLandmarkPoint(mcpIdx + 3, centerX + xOff * s, centerY - (if (open) 1.20f else 0.05f) * s, 0f)
        }
        finger(5, -0.45f, indexOpen)
        finger(9, -0.15f, middleOpen)
        finger(13, 0.15f, ringOpen)
        finger(17, 0.45f, pinkyOpen)

        if (pinch) {
            pts[4] = HandLandmarkPoint(4, centerX - 0.38f * s, centerY - 0.95f * s, 0f)
            pts[8] = HandLandmarkPoint(8, centerX - 0.35f * s, centerY - 0.98f * s, 0f)
        }
        return pts
    }

    @Test
    fun `static classifier distinguishes open palm, fist, pinch, two and three fingers`() {
        val palm = GestureClassifier.classifyStaticPose(makeHandLandmarks(true, true, true, true, true))
        assertThat(palm.gesture).isEqualTo(GestureType.OPEN_PALM)
        assertThat(palm.confidence).isGreaterThan(0.85f)

        val fist = GestureClassifier.classifyStaticPose(makeHandLandmarks(false, false, false, false, false))
        assertThat(fist.gesture).isEqualTo(GestureType.CLOSED_FIST)

        val twoFinger = GestureClassifier.classifyStaticPose(makeHandLandmarks(false, true, true, false, false))
        assertThat(twoFinger.gesture).isEqualTo(GestureType.TWO_FINGER)

        val threeFinger = GestureClassifier.classifyStaticPose(makeHandLandmarks(false, true, true, true, false))
        assertThat(threeFinger.gesture).isEqualTo(GestureType.THREE_FINGER)

        val pinch = GestureClassifier.classifyStaticPose(makeHandLandmarks(true, true, true, false, false, pinch = true))
        assertThat(pinch.gesture).isEqualTo(GestureType.PINCH)
    }

    @Test
    fun `temporal engine suppresses single unreliable frame and confirms multi-frame grabshot`() {
        val engine = TemporalGestureEngine(confirmationFrames = 3)
        val palm = makeHandLandmarks(true, true, true, true, true)
        val fist = makeHandLandmarks(false, false, false, false, false)

        // Single stray fist frame should NOT confirm fist
        val (_, singleFistEvents) = engine.processLandmarks(fist, HandednessType.RIGHT, 0.95f, 100L, mirrorXForFrontCamera = false)
        assertThat(singleFistEvents.any { it.gesture == GestureType.CLOSED_FIST }).isFalse()

        // Confirm Open Palm across 3+ frames and hold >= 160ms
        var ts = 200L
        repeat(4) {
            engine.processLandmarks(palm, HandednessType.RIGHT, 0.95f, ts, mirrorXForFrontCamera = false)
            ts += 80L
        }

        // Transition to Fist across 3+ frames and hold >= 320ms -> triggers GRABSHOT_SEQUENCE
        val triggered = mutableListOf<GestureType>()
        repeat(6) {
            val (_, events) = engine.processLandmarks(fist, HandednessType.RIGHT, 0.95f, ts, mirrorXForFrontCamera = false)
            triggered.addAll(events.map { it.gesture })
            ts += 100L
        }
        assertThat(triggered).contains(GestureType.GRABSHOT_SEQUENCE)
    }

    @Test
    fun `temporal engine detects air transfer sequence palm-fist-move-palm`() {
        val engine = TemporalGestureEngine(confirmationFrames = 2)
        val palm = makeHandLandmarks(true, true, true, true, true, centerX = 0.3f)
        val fistStart = makeHandLandmarks(false, false, false, false, false, centerX = 0.3f)
        val fistMoved = makeHandLandmarks(false, false, false, false, false, centerX = 0.65f)
        val palmEnd = makeHandLandmarks(true, true, true, true, true, centerX = 0.68f)

        var ts = 100L
        repeat(4) {
            engine.processLandmarks(palm, HandednessType.RIGHT, 0.95f, ts, mirrorXForFrontCamera = false)
            ts += 70L
        }
        repeat(2) {
            engine.processLandmarks(fistStart, HandednessType.RIGHT, 0.95f, ts, mirrorXForFrontCamera = false)
            ts += 60L
        }
        repeat(3) {
            engine.processLandmarks(fistMoved, HandednessType.RIGHT, 0.95f, ts, mirrorXForFrontCamera = false)
            ts += 60L
        }
        val triggered = mutableListOf<GestureType>()
        repeat(3) {
            val (_, events) = engine.processLandmarks(palmEnd, HandednessType.RIGHT, 0.95f, ts, mirrorXForFrontCamera = false)
            triggered.addAll(events.map { it.gesture })
            ts += 60L
        }
        assertThat(triggered).contains(GestureType.AIR_TRANSFER_SEQUENCE)
    }

    @Test
    fun `conflict resolver enforces cooldowns and excludes incompatible screenshot plus transfer actions`() {
        val resolver = ActionConflictResolver()
        val rules = listOf(
            GestureRuleConfig(
                profileId = 1,
                gesture = GestureType.GRABSHOT_SEQUENCE,
                primaryAction = AirActionType.SCREEN_START_CAPTURE,
                secondaryAction = AirActionType.TRANSFER_START, // incompatible category!
                cooldownMs = 1500L,
                sensitivity = 0.7f
            )
        )
        val evt = ConfirmedGestureEvent(GestureType.GRABSHOT_SEQUENCE, 0.92f, GestureLifecycleState.BEGINNING, 1000L, 0.5f, 0.5f)
        val first = resolver.resolve(evt, rules)
        assertThat(first).hasSize(1)
        assertThat(first.first().action).isEqualTo(AirActionType.SCREEN_START_CAPTURE)

        // Within cooldown: suppressed
        val second = resolver.resolve(evt.copy(timestampMs = 1500L), rules)
        assertThat(second).isEmpty()

        // After cooldown: allowed again
        val third = resolver.resolve(evt.copy(timestampMs = 3000L), rules)
        assertThat(third).hasSize(1)
    }

    @Test
    fun `conflict resolver handles double recognition and hold-release lifecycle`() {
        val resolver = ActionConflictResolver()
        val doubleRule = GestureRuleConfig(
            profileId = 1,
            gesture = GestureType.PINCH,
            primaryAction = AirActionType.POINTER_CLICK,
            holdAction = AirActionType.POINTER_DRAG_DROP,
            releaseAction = AirActionType.CUSTOM_INTERNAL_COMMAND,
            doubleTriggerEnabled = true,
            cooldownMs = 300L
        )
        val rules = listOf(doubleRule)
        // First beginning tap waits for second tap
        assertThat(resolver.resolve(ConfirmedGestureEvent(GestureType.PINCH, 0.9f, GestureLifecycleState.BEGINNING, 100L, 0.5f, 0.5f), rules)).isEmpty()
        // Second tap within 900ms triggers primaryAction
        val secondTap = resolver.resolve(ConfirmedGestureEvent(GestureType.PINCH, 0.9f, GestureLifecycleState.BEGINNING, 500L, 0.5f, 0.5f), rules)
        assertThat(secondTap.map { it.action }).containsExactly(AirActionType.POINTER_CLICK)
        // Hold after cooldown triggers holdAction
        val held = resolver.resolve(ConfirmedGestureEvent(GestureType.PINCH, 0.9f, GestureLifecycleState.HELD, 900L, 0.5f, 0.5f), rules)
        assertThat(held.map { it.action }).containsExactly(AirActionType.POINTER_DRAG_DROP)
        // Ended after cooldown triggers releaseAction
        val ended = resolver.resolve(ConfirmedGestureEvent(GestureType.PINCH, 0.9f, GestureLifecycleState.ENDED, 1300L, 0.5f, 0.5f), rules)
        assertThat(ended.map { it.action }).containsExactly(AirActionType.CUSTOM_INTERNAL_COMMAND)
    }

    @Test
    fun `temporal engine detects swipe right and hand loss recovery`() {
        val engine = TemporalGestureEngine(confirmationFrames = 2, handLossGraceMs = 300L)
        val p1 = makeHandLandmarks(centerX = 0.25f)
        val p2 = makeHandLandmarks(centerX = 0.28f)
        val p3 = makeHandLandmarks(centerX = 0.65f)

        engine.processLandmarks(p1, HandednessType.RIGHT, 0.95f, 100L, mirrorXForFrontCamera = false)
        engine.processLandmarks(p2, HandednessType.RIGHT, 0.95f, 160L, mirrorXForFrontCamera = false)
        val (_, swipeEvents) = engine.processLandmarks(p3, HandednessType.RIGHT, 0.95f, 220L, mirrorXForFrontCamera = false)
        assertThat(swipeEvents.map { it.gesture }).contains(GestureType.SWIPE_RIGHT)

        assertThat(engine.onHandLost(350L)).isNull()
        val lost = engine.onHandLost(700L)
        assertThat(lost?.lifecycleState).isEqualTo(GestureLifecycleState.LOST)
    }

    @Test
    fun `air pointer controller supports calibration, short pinch click, and drag toggle`() {
        val pointer = com.example.airlinkx.pointer.AirPointerController()
        pointer.calibrateCenter(0.5f, 0.5f)
        pointer.updateFromHand(0.5f, 0.5f, pinching = true, timestampMs = 100L)
        assertThat(pointer.state.value.isPinching).isTrue()
        assertThat(pointer.state.value.isDragging).isFalse()

        // Short release -> triggers click timestamp without drag
        pointer.updateFromHand(0.52f, 0.50f, pinching = false, timestampMs = 250L)
        assertThat(pointer.state.value.lastClickTimestampMs).isEqualTo(250L)
        assertThat(pointer.state.value.isDragging).isFalse()

        // Long pinch (>450ms) enters drag mode
        pointer.updateFromHand(0.55f, 0.55f, pinching = true, timestampMs = 400L)
        pointer.updateFromHand(0.60f, 0.60f, pinching = true, timestampMs = 950L)
        assertThat(pointer.state.value.isDragging).isTrue()
        pointer.updateFromHand(0.62f, 0.60f, pinching = false, timestampMs = 1100L)
        assertThat(pointer.state.value.isDragging).isFalse()
    }
}
