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

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }
}
