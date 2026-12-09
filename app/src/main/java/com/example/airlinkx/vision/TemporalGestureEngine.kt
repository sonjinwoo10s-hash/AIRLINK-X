package com.example.airlinkx.vision

import com.example.airlinkx.core.domain.GestureLifecycleState
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.HandLandmarkPoint
import com.example.airlinkx.core.domain.HandTrackingFrame
import com.example.airlinkx.core.domain.HandednessType
import kotlin.math.abs

data class ConfirmedGestureEvent(
    val gesture: GestureType,
    val confidence: Float,
    val lifecycleState: GestureLifecycleState,
    val timestampMs: Long,
    val pointerX: Float,
    val pointerY: Float,
    val deltaX: Float = 0f,
    val deltaY: Float = 0f
)

/**
 * Temporal gesture recognition & state machine:
 * - Multi-frame confirmation (prevents single-frame misfires)
 * - Gesture lifecycle (IDLE -> BEGINNING -> HELD -> CHANGING -> ENDED -> LOST)
 * - Swipe detection with direction locking
 * - Air Press (palm moving rapidly toward camera via palmSpan expansion)
 * - Grab / Release / Hold / Move
 * - Huawei-style Grabshot sequence: Stabilized Open Palm -> Closed Fist
 * - Huawei-style Air Transfer sequence: Stabilized Open Palm -> Closed Fist -> Directional Move -> Open Palm
 */
class TemporalGestureEngine(
    private val confirmationFrames: Int = 3,
    private val sequenceTimeoutMs: Long = 3500L,
    private val handLossGraceMs: Long = 450L
) {
    private val smoother = LandmarkSmoother(alpha = 0.45f)

    private var sensitivityThreshold: Float = 0.70f
    private var defaultCooldownMs: Long = 800L

    private var candidatePose: GestureType = GestureType.NONE
    private var candidateFrameCount: Int = 0
    private var stablePose: GestureType = GestureType.NONE
    private var stablePoseStartMs: Long = 0L
    private var lifecycleState: GestureLifecycleState = GestureLifecycleState.IDLE
    private var lastHandSeenMs: Long = 0L

    private var prevCenterX: Float? = null
    private var prevCenterY: Float? = null
    private var prevPalmSpan: Float? = null
    private var prevTimestampMs: Long = 0L

    // Sequence tracking
    private enum class SeqStage {
        NONE,
        PALM_STABILIZED,
        FIST_GRABBED,
        FIST_MOVED_TOWARD_RECEIVER
    }

    private var seqStage: SeqStage = SeqStage.NONE
    private var seqStageTimeMs: Long = 0L
    private var grabAnchorX: Float = 0f
    private var grabAnchorY: Float = 0f

    private var lastDynamicTriggerMs: MutableMap<GestureType, Long> = mutableMapOf()
    private var pointerX = 0.5f
    private var pointerY = 0.5f

    fun configure(sensitivity: Float, cooldownMs: Long) {
        sensitivityThreshold = sensitivity.coerceIn(0.4f, 0.95f)
        defaultCooldownMs = cooldownMs.coerceIn(250L, 3000L)
    }

    fun reset() {
        smoother.reset()
        candidatePose = GestureType.NONE
        candidateFrameCount = 0
        stablePose = GestureType.NONE
        lifecycleState = GestureLifecycleState.IDLE
        seqStage = SeqStage.NONE
        prevCenterX = null
        prevCenterY = null
        prevPalmSpan = null
        lastDynamicTriggerMs.clear()
    }

    fun onHandLost(timestampMs: Long): ConfirmedGestureEvent? {
        if (lifecycleState == GestureLifecycleState.IDLE || lifecycleState == GestureLifecycleState.LOST) {
            return null
        }
        return if (timestampMs - lastHandSeenMs > handLossGraceMs) {
            lifecycleState = GestureLifecycleState.LOST
            val lost = ConfirmedGestureEvent(
                gesture = stablePose,
                confidence = 0f,
                lifecycleState = GestureLifecycleState.LOST,
                timestampMs = timestampMs,
                pointerX = pointerX,
                pointerY = pointerY
            )
            reset()
            lost
        } else {
            null
        }
    }

    fun processLandmarks(
        rawLandmarks: List<HandLandmarkPoint>,
        handedness: HandednessType,
        handConfidence: Float,
        timestampMs: Long,
        mirrorXForFrontCamera: Boolean = true
    ): Pair<HandTrackingFrame, List<ConfirmedGestureEvent>> {
        lastHandSeenMs = timestampMs
        val mirrored = if (mirrorXForFrontCamera) {
            rawLandmarks.map { it.copy(x = (1f - it.x).coerceIn(0f, 1f)) }
        } else {
            rawLandmarks
        }
        val landmarks = smoother.smooth(mirrored)
        val poseResult = GestureClassifier.classifyStaticPose(landmarks, handConfidence)
        val metrics = poseResult.metrics

        // Smooth pointer position using index MCP / palm center
        pointerX = (pointerX * 0.55f + metrics.palmCenterX * 0.45f).coerceIn(0f, 1f)
        pointerY = (pointerY * 0.55f + metrics.palmCenterY * 0.45f).coerceIn(0f, 1f)

        val dtSec = ((timestampMs - prevTimestampMs).coerceAtLeast(16L)) / 1000f
        val dx = prevCenterX?.let { metrics.palmCenterX - it } ?: 0f
        val dy = prevCenterY?.let { metrics.palmCenterY - it } ?: 0f
        val vx = dx / dtSec
        val vy = dy / dtSec
        val dSpan = prevPalmSpan?.let { (metrics.palmSpan - it) / it.coerceAtLeast(0.02f) } ?: 0f

        prevCenterX = metrics.palmCenterX
        prevCenterY = metrics.palmCenterY
        prevPalmSpan = metrics.palmSpan
        prevTimestampMs = timestampMs

        val events = mutableListOf<ConfirmedGestureEvent>()

        // Multi-frame confirmation for static pose
        val acceptedPose = if (poseResult.confidence >= sensitivityThreshold * 0.85f) {
            poseResult.gesture
        } else {
            GestureType.NONE
        }

        if (acceptedPose == candidatePose) {
            candidateFrameCount++
        } else {
            candidatePose = acceptedPose
            candidateFrameCount = 1
        }

        var activeGesture = stablePose
        if (candidateFrameCount >= confirmationFrames && acceptedPose != stablePose) {
            val prevStable = stablePose
            if (prevStable != GestureType.NONE) {
                lifecycleState = GestureLifecycleState.CHANGING
                events.add(
                    ConfirmedGestureEvent(
                        gesture = prevStable,
                        confidence = poseResult.confidence,
                        lifecycleState = GestureLifecycleState.ENDED,
                        timestampMs = timestampMs,
                        pointerX = pointerX,
                        pointerY = pointerY
                    )
                )
            }
            stablePose = acceptedPose
            stablePoseStartMs = timestampMs
            activeGesture = stablePose
            lifecycleState = if (stablePose == GestureType.NONE) GestureLifecycleState.IDLE else GestureLifecycleState.BEGINNING
            if (stablePose != GestureType.NONE) {
                events.add(
                    ConfirmedGestureEvent(
                        gesture = stablePose,
                        confidence = poseResult.confidence,
                        lifecycleState = GestureLifecycleState.BEGINNING,
                        timestampMs = timestampMs,
                        pointerX = pointerX,
                        pointerY = pointerY
                    )
                )
            }

            // Evaluate Grab / Release transitions
            if (prevStable == GestureType.OPEN_PALM && stablePose == GestureType.CLOSED_FIST) {
                events.add(
                    ConfirmedGestureEvent(GestureType.GRAB, poseResult.confidence, GestureLifecycleState.BEGINNING, timestampMs, pointerX, pointerY)
                )
            } else if (prevStable == GestureType.CLOSED_FIST && stablePose == GestureType.OPEN_PALM) {
                events.add(
                    ConfirmedGestureEvent(GestureType.RELEASE, poseResult.confidence, GestureLifecycleState.BEGINNING, timestampMs, pointerX, pointerY)
                )
            }
        } else if (stablePose != GestureType.NONE) {
            lifecycleState = GestureLifecycleState.HELD
            if (timestampMs - stablePoseStartMs >= 650L && canTrigger(GestureType.HOLD, timestampMs, 1400L)) {
                events.add(
                    ConfirmedGestureEvent(GestureType.HOLD, poseResult.confidence, GestureLifecycleState.HELD, timestampMs, pointerX, pointerY)
                )
            }
        }

        // Sequence timeout check
        if (seqStage != SeqStage.NONE && timestampMs - seqStageTimeMs > sequenceTimeoutMs) {
            seqStage = SeqStage.NONE
        }

        // Huawei-style Sequence State Machine (Grabshot & Air Transfer)
        var seqDesc = ""
        when (seqStage) {
            SeqStage.NONE -> {
                if (stablePose == GestureType.OPEN_PALM && timestampMs - stablePoseStartMs >= 140L) {
                    seqStage = SeqStage.PALM_STABILIZED
                    seqStageTimeMs = timestampMs
                    seqDesc = "Palm Ready"
                }
            }
            SeqStage.PALM_STABILIZED -> {
                seqDesc = "Palm Ready → Close Fist"
                if (stablePose == GestureType.CLOSED_FIST) {
                    seqStage = SeqStage.FIST_GRABBED
                    seqStageTimeMs = timestampMs
                    grabAnchorX = metrics.palmCenterX
                    grabAnchorY = metrics.palmCenterY
                    seqDesc = "Grabbed! Move or Hold for Grabshot"
                }
            }
            SeqStage.FIST_GRABBED -> {
                val movedDist = kotlin.math.hypot(metrics.palmCenterX - grabAnchorX, metrics.palmCenterY - grabAnchorY)
                if (movedDist > 0.16f && stablePose == GestureType.CLOSED_FIST) {
                    seqStage = SeqStage.FIST_MOVED_TOWARD_RECEIVER
                    seqStageTimeMs = timestampMs
                    seqDesc = "Transfer Aiming → Open Palm"
                } else if (stablePose == GestureType.CLOSED_FIST && timestampMs - seqStageTimeMs >= 280L) {
                    // Confirmed Grabshot if user holds fist stationary after open palm
                    if (canTrigger(GestureType.GRABSHOT_SEQUENCE, timestampMs, 1800L)) {
                        activeGesture = GestureType.GRABSHOT_SEQUENCE
                        events.add(
                            ConfirmedGestureEvent(
                                GestureType.GRABSHOT_SEQUENCE,
                                0.92f,
                                GestureLifecycleState.BEGINNING,
                                timestampMs,
                                pointerX,
                                pointerY
                            )
                        )
                        seqStage = SeqStage.NONE
                    }
                } else if (stablePose == GestureType.OPEN_PALM) {
                    // Opened too quickly without moving
                    seqStage = SeqStage.NONE
                }
            }
            SeqStage.FIST_MOVED_TOWARD_RECEIVER -> {
                seqDesc = "Release Open Palm to Send"
                if (stablePose == GestureType.OPEN_PALM) {
                    if (canTrigger(GestureType.AIR_TRANSFER_SEQUENCE, timestampMs, 2200L)) {
                        activeGesture = GestureType.AIR_TRANSFER_SEQUENCE
                        events.add(
                            ConfirmedGestureEvent(
                                GestureType.AIR_TRANSFER_SEQUENCE,
                                0.94f,
                                GestureLifecycleState.BEGINNING,
                                timestampMs,
                                pointerX,
                                pointerY
                            )
                        )
                    }
                    seqStage = SeqStage.NONE
                }
            }
        }

        // Dynamic Directional Swipes (with direction locking)
        val swipeThreshold = 0.72f * (1.35f - sensitivityThreshold * 0.5f)
        if (abs(vx) > swipeThreshold && abs(vx) > abs(vy) * 1.45f) {
            val swipe = if (vx > 0) GestureType.SWIPE_RIGHT else GestureType.SWIPE_LEFT
            if (canTrigger(swipe, timestampMs, defaultCooldownMs.coerceAtMost(750L))) {
                activeGesture = swipe
                events.add(ConfirmedGestureEvent(swipe, 0.87f, GestureLifecycleState.BEGINNING, timestampMs, pointerX, pointerY, dx, dy))
            }
        } else if (abs(vy) > swipeThreshold && abs(vy) > abs(vx) * 1.45f) {
            val swipe = if (vy > 0) GestureType.SWIPE_DOWN else GestureType.SWIPE_UP
            if (canTrigger(swipe, timestampMs, 350L)) {
                activeGesture = swipe
                events.add(ConfirmedGestureEvent(swipe, 0.88f, GestureLifecycleState.BEGINNING, timestampMs, pointerX, pointerY, dx, dy))
            }
        }

        // Air Press: Open Palm or Two-Finger expanding noticeably toward camera
        if ((stablePose == GestureType.OPEN_PALM || stablePose == GestureType.TWO_FINGER) && dSpan > 0.085f) {
            if (canTrigger(GestureType.AIR_PRESS, timestampMs, 1100L)) {
                activeGesture = GestureType.AIR_PRESS
                events.add(ConfirmedGestureEvent(GestureType.AIR_PRESS, 0.86f, GestureLifecycleState.BEGINNING, timestampMs, pointerX, pointerY))
            }
        }

        // Continuous MOVE event when hand translates smoothly
        if (abs(dx) > 0.012f || abs(dy) > 0.012f) {
            events.add(ConfirmedGestureEvent(GestureType.MOVE, poseResult.confidence, lifecycleState, timestampMs, pointerX, pointerY, dx, dy))
        }

        val frame = HandTrackingFrame(
            timestampMs = timestampMs,
            landmarks = landmarks,
            handedness = handedness,
            handConfidence = handConfidence,
            gesture = activeGesture,
            gestureConfidence = poseResult.confidence,
            lifecycleState = lifecycleState,
            fingerMetrics = metrics,
            velocityX = vx,
            velocityY = vy,
            scaleDelta = dSpan,
            sequenceProgress = seqDesc,
            pointerX = pointerX,
            pointerY = pointerY,
            isPinching = stablePose == GestureType.PINCH || metrics.pinchDistance < 0.36f
        )
        return frame to events
    }

    private fun canTrigger(gesture: GestureType, nowMs: Long, cooldownMs: Long): Boolean {
        val last = lastDynamicTriggerMs[gesture]
        return if (last == null || nowMs - last >= cooldownMs) {
            lastDynamicTriggerMs[gesture] = nowMs
            true
        } else {
            false
        }
    }
}
