package com.example.airlinkx.pointer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AirPointerState(
    val visible: Boolean = false,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val isPinching: Boolean = false,
    val isDragging: Boolean = false,
    val calibratedMinX: Float = 0.15f,
    val calibratedMaxX: Float = 0.85f,
    val calibratedMinY: Float = 0.15f,
    val calibratedMaxY: Float = 0.85f,
    val speedMultiplier: Float = 1.25f,
    val lastClickTimestampMs: Long = 0L
)

class AirPointerController {

    private val _state = MutableStateFlow(AirPointerState())
    val state: StateFlow<AirPointerState> = _state.asStateFlow()

    private var pinchStartMs: Long = 0L

    fun setVisible(visible: Boolean) {
        _state.value = _state.value.copy(visible = visible)
    }

    fun setSpeed(speed: Float) {
        _state.value = _state.value.copy(speedMultiplier = speed.coerceIn(0.5f, 3.0f))
    }

    fun calibrateCenter(rawX: Float, rawY: Float) {
        val halfSpan = 0.30f
        _state.value = _state.value.copy(
            calibratedMinX = (rawX - halfSpan).coerceIn(0.02f, 0.45f),
            calibratedMaxX = (rawX + halfSpan).coerceIn(0.55f, 0.98f),
            calibratedMinY = (rawY - halfSpan).coerceIn(0.02f, 0.45f),
            calibratedMaxY = (rawY + halfSpan).coerceIn(0.55f, 0.98f)
        )
    }

    fun updateFromHand(rawX: Float, rawY: Float, pinching: Boolean, timestampMs: Long) {
        val cur = _state.value
        val spanX = (cur.calibratedMaxX - cur.calibratedMinX).coerceAtLeast(0.15f)
        val spanY = (cur.calibratedMaxY - cur.calibratedMinY).coerceAtLeast(0.15f)
        val normX = ((rawX - cur.calibratedMinX) / spanX).coerceIn(0f, 1f)
        val normY = ((rawY - cur.calibratedMinY) / spanY).coerceIn(0f, 1f)

        val smoothedX = (cur.x + (normX - cur.x) * 0.35f * cur.speedMultiplier).coerceIn(0f, 1f)
        val smoothedY = (cur.y + (normY - cur.y) * 0.35f * cur.speedMultiplier).coerceIn(0f, 1f)

        var dragging = cur.isDragging
        var clickTs = cur.lastClickTimestampMs
        if (pinching && !cur.isPinching) {
            pinchStartMs = timestampMs
        } else if (pinching && timestampMs - pinchStartMs > 450L) {
            dragging = true
        } else if (!pinching && cur.isPinching) {
            if (!dragging) {
                clickTs = timestampMs
            }
            dragging = false
        }

        _state.value = cur.copy(
            visible = true,
            x = smoothedX,
            y = smoothedY,
            isPinching = pinching,
            isDragging = dragging,
            lastClickTimestampMs = clickTs
        )
    }
}
