package com.example.airlinkx.vision

import com.example.airlinkx.core.domain.FingerMetrics
import com.example.airlinkx.core.domain.HandLandmarkPoint
import com.example.airlinkx.core.domain.PalmDirection
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure geometry, finger extension, palm orientation, and exponential smoothing utilities
 * operating on MediaPipe's 21 hand landmarks.
 *
 * Landmark indices:
 * 0: WRIST
 * 1..4: THUMB (CMC, MCP, IP, TIP)
 * 5..8: INDEX (MCP, PIP, DIP, TIP)
 * 9..12: MIDDLE (MCP, PIP, DIP, TIP)
 * 13..16: RING (MCP, PIP, DIP, TIP)
 * 17..20: PINKY (MCP, PIP, DIP, TIP)
 */
object GestureMath {

    fun distance2D(a: HandLandmarkPoint, b: HandLandmarkPoint): Float =
        hypot(a.x - b.x, a.y - b.y)

    fun distance3D(a: HandLandmarkPoint, b: HandLandmarkPoint): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun computeFingerMetrics(landmarks: List<HandLandmarkPoint>): FingerMetrics {
        if (landmarks.size < 21) return FingerMetrics()
        val wrist = landmarks[0]
        val indexMcp = landmarks[5]
        val middleMcp = landmarks[9]
        val pinkyMcp = landmarks[17]

        val palmSpan = distance2D(wrist, middleMcp).coerceAtLeast(0.02f)

        // Finger extension: tip is measurably farther from wrist than PIP joint
        val indexExt = distance2D(wrist, landmarks[8]) > distance2D(wrist, landmarks[6]) * 1.12f
        val middleExt = distance2D(wrist, landmarks[12]) > distance2D(wrist, landmarks[10]) * 1.12f
        val ringExt = distance2D(wrist, landmarks[16]) > distance2D(wrist, landmarks[14]) * 1.10f
        val pinkyExt = distance2D(wrist, landmarks[20]) > distance2D(wrist, landmarks[18]) * 1.10f

        // Thumb extension: tip far from pinky MCP and farther from index MCP than thumb IP
        val thumbTipToPinkyMcp = distance2D(landmarks[4], pinkyMcp)
        val thumbIpToPinkyMcp = distance2D(landmarks[3], pinkyMcp)
        val thumbExt = thumbTipToPinkyMcp > thumbIpToPinkyMcp * 1.14f &&
            distance2D(landmarks[4], indexMcp) > palmSpan * 0.42f

        val rawPinch = distance2D(landmarks[4], landmarks[8])
        val normalizedPinch = (rawPinch / palmSpan).coerceIn(0f, 3f)

        val palmCenterX = (wrist.x + indexMcp.x + middleMcp.x + pinkyMcp.x) / 4f
        val palmCenterY = (wrist.y + indexMcp.y + middleMcp.y + pinkyMcp.y) / 4f

        val palmDir = estimatePalmDirection(wrist, indexMcp, middleMcp, pinkyMcp)

        return FingerMetrics(
            thumbExtended = thumbExt,
            indexExtended = indexExt,
            middleExtended = middleExt,
            ringExtended = ringExt,
            pinkyExtended = pinkyExt,
            pinchDistance = normalizedPinch,
            palmSpan = palmSpan,
            palmCenterX = palmCenterX,
            palmCenterY = palmCenterY,
            palmDirection = palmDir
        )
    }

    private fun estimatePalmDirection(
        wrist: HandLandmarkPoint,
        indexMcp: HandLandmarkPoint,
        middleMcp: HandLandmarkPoint,
        pinkyMcp: HandLandmarkPoint
    ): PalmDirection {
        val dx = middleMcp.x - wrist.x
        val dy = middleMcp.y - wrist.y
        val avgZDiff = ((indexMcp.z + pinkyMcp.z) * 0.5f) - wrist.z
        return when {
            abs(dx) > abs(dy) * 1.35f -> if (dx > 0) PalmDirection.RIGHT else PalmDirection.LEFT
            dy > 0.12f -> PalmDirection.DOWN
            avgZDiff < -0.02f -> PalmDirection.FACING_CAMERA
            avgZDiff > 0.04f -> PalmDirection.AWAY_FROM_CAMERA
            else -> PalmDirection.UP
        }
    }
}

class LandmarkSmoother(private val alpha: Float = 0.42f) {
    private var previous: List<HandLandmarkPoint>? = null

    fun smooth(current: List<HandLandmarkPoint>, mirrorX: Boolean = false): List<HandLandmarkPoint> {
        val prev = previous
        if (prev == null || prev.size != current.size) {
            val initial = if (!mirrorX) {
                current
            } else {
                ArrayList<HandLandmarkPoint>(current.size).apply {
                    for (i in current.indices) {
                        val pt = current[i]
                        add(pt.copy(x = (1f - pt.x).coerceIn(0f, 1f)))
                    }
                }
            }
            previous = initial
            return initial
        }
        val smoothed = ArrayList<HandLandmarkPoint>(current.size)
        for (i in current.indices) {
            val pt = current[i]
            val targetX = if (mirrorX) (1f - pt.x).coerceIn(0f, 1f) else pt.x
            val p = prev[i]
            smoothed.add(
                HandLandmarkPoint(
                    index = pt.index,
                    x = p.x + alpha * (targetX - p.x),
                    y = p.y + alpha * (pt.y - p.y),
                    z = p.z + alpha * (pt.z - p.z)
                )
            )
        }
        previous = smoothed
        return smoothed
    }

    fun reset() {
        previous = null
    }
}
