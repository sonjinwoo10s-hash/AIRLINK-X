package com.example.airlinkx.pointer

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

/**
 * Optional, user-activated AccessibilityService that enables Air Scroll and Air Pointer tap
 * outside AirLink X where Android permits. Does NOT retrieve window text or sensitive content.
 */
class AirLinkAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AirLinkAccessibilityService? = null
            private set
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

    fun dispatchScroll(up: Boolean): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val startY = if (up) dm.heightPixels * 0.32f else dm.heightPixels * 0.68f
        val endY = if (up) dm.heightPixels * 0.72f else dm.heightPixels * 0.28f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 220L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun dispatchTap(normalizedX: Float, normalizedY: Float): Boolean {
        val dm = resources.displayMetrics
        val x = (normalizedX.coerceIn(0.02f, 0.98f)) * dm.widthPixels
        val y = (normalizedY.coerceIn(0.02f, 0.98f)) * dm.heightPixels
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun lockDeviceIfSupported(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }
    }
}
