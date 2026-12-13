package ir.behnamghafari.developerkeyboard

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class MouseAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: MouseAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    fun performPointerGesture(x1: Float, y1: Float, x2: Float, y2: Float, drag: Boolean) {
        val path = Path().apply {
            moveTo(x1, y1)
            if (drag) lineTo(x2, y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, if (drag) 350L else 70L))
            .build()
        dispatchGesture(gesture, null, null)
    }

    fun performClick(x: Float, y: Float) = dispatchTap(x, y, 65L)

    fun performLongPress(x: Float, y: Float) {
        // A tiny segment makes this a sustained touch gesture rather than a zero-length tap.
        val path = Path().apply { moveTo(x, y); lineTo(x + 0.1f, y + 0.1f) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 900L))
            .build()
        dispatchGesture(gesture, null, null)
    }

    fun performDoubleClick(x: Float, y: Float) {
        val first = Path().apply { moveTo(x, y) }
        val second = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(first, 0, 55L))
            .addStroke(GestureDescription.StrokeDescription(second, 130L, 55L))
            .build()
        dispatchGesture(gesture, null, null)
    }

    fun performScroll(x: Float, y: Float, up: Boolean) {
        // One tap should move the page by a modest amount, not a full-screen swipe.
        val distance = 90f
        val maxY = resources.displayMetrics.heightPixels.toFloat() - 2f
        val startY = (if (up) y + distance else y - distance).coerceIn(2f, maxY)
        val endY = (if (up) y - distance else y + distance).coerceIn(2f, maxY)
        val path = Path().apply {
            moveTo(x, startY.coerceAtLeast(2f))
            lineTo(x, endY.coerceAtLeast(2f))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 320L))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun dispatchTap(x: Float, y: Float, duration: Long) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        dispatchGesture(gesture, null, null)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }
}
