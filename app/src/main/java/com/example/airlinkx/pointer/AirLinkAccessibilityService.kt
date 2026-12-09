package com.example.airlinkx.pointer

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * Optional, user-activated AccessibilityService that enables system-level Air Scroll,
 * Swipe, Back, Tap, Long Press, and Drag outside AirLink X where Android permits.
 * Does NOT retrieve window text or sensitive content.
 */
class AirLinkAccessibilityService : AccessibilityService() {

    enum class SwipeDirection { LEFT, RIGHT, UP, DOWN }

    companion object {
        private const val TAG = "AirLinkAccessibility"

        @Volatile
        var instance: AirLinkAccessibilityService? = null
            private set

        @Volatile
        var lastDispatchSucceeded: Boolean = true
            private set

        fun isRunning(): Boolean = instance != null
    }

    private val gestureCallback = object : GestureResultCallback() {
        override fun onCompleted(gestureDescription: GestureDescription?) {
            lastDispatchSucceeded = true
        }

        override fun onCancelled(gestureDescription: GestureDescription?) {
            lastDispatchSucceeded = false
            Log.w(TAG, "Accessibility gesture cancelled by system or user touch")
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally unused: canRetrieveWindowContent="false"
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun performGlobalBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun dispatchScroll(up: Boolean): Boolean =
        dispatchSwipe(if (up) SwipeDirection.UP else SwipeDirection.DOWN)

    fun dispatchSwipe(direction: SwipeDirection): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val cy = dm.heightPixels * 0.5f
        val path = Path()
        when (direction) {
            SwipeDirection.UP -> {
                path.moveTo(cx, dm.heightPixels * 0.32f)
                path.lineTo(cx, dm.heightPixels * 0.72f)
            }
            SwipeDirection.DOWN -> {
                path.moveTo(cx, dm.heightPixels * 0.68f)
                path.lineTo(cx, dm.heightPixels * 0.28f)
            }
            SwipeDirection.LEFT -> {
                path.moveTo(dm.widthPixels * 0.78f, cy)
                path.lineTo(dm.widthPixels * 0.22f, cy)
            }
            SwipeDirection.RIGHT -> {
                path.moveTo(dm.widthPixels * 0.22f, cy)
                path.lineTo(dm.widthPixels * 0.78f, cy)
            }
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 220L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), gestureCallback, null)
    }

    fun dispatchTap(normalizedX: Float, normalizedY: Float): Boolean {
        val dm = resources.displayMetrics
        val x = (normalizedX.coerceIn(0.02f, 0.98f)) * dm.widthPixels
        val y = (normalizedY.coerceIn(0.02f, 0.98f)) * dm.heightPixels
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), gestureCallback, null)
    }

    fun dispatchLongPress(normalizedX: Float, normalizedY: Float): Boolean {
        val dm = resources.displayMetrics
        val x = (normalizedX.coerceIn(0.02f, 0.98f)) * dm.widthPixels
        val y = (normalizedY.coerceIn(0.02f, 0.98f)) * dm.heightPixels
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 650L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), gestureCallback, null)
    }

    fun dispatchDrag(
        startNormalizedX: Float,
        startNormalizedY: Float,
        endNormalizedX: Float,
        endNormalizedY: Float
    ): Boolean {
        val dm = resources.displayMetrics
        val sx = (startNormalizedX.coerceIn(0.02f, 0.98f)) * dm.widthPixels
        val sy = (startNormalizedY.coerceIn(0.02f, 0.98f)) * dm.heightPixels
        val ex = (endNormalizedX.coerceIn(0.02f, 0.98f)) * dm.widthPixels
        val ey = (endNormalizedY.coerceIn(0.02f, 0.98f)) * dm.heightPixels
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 380L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), gestureCallback, null)
    }

    fun lockDeviceIfSupported(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }
    }
}
