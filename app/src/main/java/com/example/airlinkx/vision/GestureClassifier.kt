package com.example.airlinkx.vision

import com.example.airlinkx.core.domain.FingerMetrics
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.HandLandmarkPoint

data class StaticPoseClassification(
    val gesture: GestureType,
    val confidence: Float,
    val metrics: FingerMetrics
)

/**
 * Classifies static hand poses (Open Palm, Closed Fist, Pinch, Two-Finger, Three-Finger)
 * using normalized anatomical ratios independent of hand distance from camera.
 */
object GestureClassifier {

    fun classifyStaticPose(
        landmarks: List<HandLandmarkPoint>,
        handConfidence: Float = 1.0f
    ): StaticPoseClassification {
        if (landmarks.size < 21) {
            return StaticPoseClassification(GestureType.NONE, 0f, FingerMetrics())
        }
        val m = GestureMath.computeFingerMetrics(landmarks)
        val nonThumbExtended = (if (m.indexExtended) 1 else 0) +
            (if (m.middleExtended) 1 else 0) +
            (if (m.ringExtended) 1 else 0) +
            (if (m.pinkyExtended) 1 else 0)

        // 1. Pinch: thumb & index tips close relative to palm span, while at least one finger is not curled into a fist
        if (m.pinchDistance < 0.36f && (m.indexExtended || m.middleExtended || m.ringExtended || m.pinkyExtended)) {
            val pinchScore = ((0.36f - m.pinchDistance) / 0.36f).coerceIn(0f, 1f)
            val conf = (0.68f + 0.30f * pinchScore) * handConfidence
            return StaticPoseClassification(GestureType.PINCH, conf.coerceIn(0f, 0.99f), m)
        }

        // 2. Open Palm: all 4 fingers + thumb (or 4 main fingers clearly extended)
        if (nonThumbExtended == 4 && m.thumbExtended) {
            return StaticPoseClassification(GestureType.OPEN_PALM, (0.94f * handConfidence).coerceIn(0f, 0.99f), m)
        }
        if (nonThumbExtended == 4) {
            return StaticPoseClassification(GestureType.OPEN_PALM, (0.83f * handConfidence).coerceIn(0f, 0.99f), m)
        }

        // 3. Closed Fist: no non-thumb fingers extended and thumb tucked
        if (nonThumbExtended == 0 && !m.thumbExtended) {
            return StaticPoseClassification(GestureType.CLOSED_FIST, (0.93f * handConfidence).coerceIn(0f, 0.99f), m)
        }
        if (nonThumbExtended == 0) {
            return StaticPoseClassification(GestureType.CLOSED_FIST, (0.80f * handConfidence).coerceIn(0f, 0.99f), m)
        }

        // 4. Two-Finger (Peace / Scroll pointer): Index + Middle extended, Ring + Pinky curled
        if (m.indexExtended && m.middleExtended && !m.ringExtended && !m.pinkyExtended) {
            return StaticPoseClassification(GestureType.TWO_FINGER, (0.90f * handConfidence).coerceIn(0f, 0.99f), m)
        }

        // 5. Three-Finger: Index + Middle + Ring extended, Pinky curled
        if (m.indexExtended && m.middleExtended && m.ringExtended && !m.pinkyExtended) {
            return StaticPoseClassification(GestureType.THREE_FINGER, (0.88f * handConfidence).coerceIn(0f, 0.99f), m)
        }

        return StaticPoseClassification(GestureType.NONE, (0.35f * handConfidence).coerceIn(0f, 1f), m)
    }
}
