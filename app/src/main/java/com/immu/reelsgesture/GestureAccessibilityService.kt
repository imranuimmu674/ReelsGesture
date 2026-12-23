package com.immu.reelsgesture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class GestureAccessibilityService : AccessibilityService() {

    companion object {
        var instance: GestureAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    fun swipeUp() {
        val m = resources.displayMetrics
        performSwipe(m.widthPixels * 0.5f, m.heightPixels * 0.78f, m.widthPixels * 0.5f, m.heightPixels * 0.22f, 220L)
    }

    fun swipeDown() {
        val m = resources.displayMetrics
        performSwipe(m.widthPixels * 0.5f, m.heightPixels * 0.22f, m.widthPixels * 0.5f, m.heightPixels * 0.78f, 220L)
    }

    fun swipeLeft() {
        val m = resources.displayMetrics
        performSwipe(m.widthPixels * 0.82f, m.heightPixels * 0.5f, m.widthPixels * 0.18f, m.heightPixels * 0.5f, 220L)
    }

    fun swipeRight() {
        val m = resources.displayMetrics
        performSwipe(m.widthPixels * 0.18f, m.heightPixels * 0.5f, m.widthPixels * 0.82f, m.heightPixels * 0.5f, 220L)
    }

    fun tapCenter() {
        val m = resources.displayMetrics
        val path = Path().apply { moveTo(m.widthPixels * 0.5f, m.heightPixels * 0.5f) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 80L)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun performSwipe(startX: Float, startY: Float, endX: Float, endY: Float, duration: Long) {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, duration)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }
}
