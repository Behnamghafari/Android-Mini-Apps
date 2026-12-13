package ir.behnamghafari.developerkeyboard

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

class PointerAccessibilityService : AccessibilityService() {
    private var windowManager: WindowManager? = null
    private var cursorView: CursorView? = null
    private var screenWidth = 1
    private var screenHeight = 1
    @Volatile private var pointerX = 0f
    @Volatile private var pointerY = 0f

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val size = Point()
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.getRealSize(size)
        screenWidth = max(1, size.x)
        screenHeight = max(1, size.y)
        pointerX = screenWidth * 0.5f
        pointerY = screenHeight * 0.45f
        val view = CursorView().apply { visibility = View.INVISIBLE }
        cursorView = view
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        try {
            windowManager?.addView(view, params)
            view.invalidate()
        } catch (_: Exception) {
            cursorView = null
        }
    }

    fun showPointer() {
        cursorView?.visibility = View.VISIBLE
        cursorView?.invalidate()
    }

    fun hidePointer() {
        cursorView?.visibility = View.INVISIBLE
    }

    fun moveBy(dx: Float, dy: Float) {
        pointerX = (pointerX + dx).coerceIn(2f, (screenWidth - 3).toFloat())
        pointerY = (pointerY + dy).coerceIn(2f, (screenHeight - 3).toFloat())
        cursorView?.invalidate()
    }

    fun click() = dispatchPointerGesture(pointerX, pointerY, 70L)
    fun doubleClick() {
        click()
        cursorView?.postDelayed({ click() }, 120L)
    }
    fun longClick() = dispatchPointerGesture(pointerX, pointerY, 650L)

    fun scroll(direction: Int) {
        val startY = pointerY
        val endY = (pointerY - direction * 180f).coerceIn(4f, (screenHeight - 4).toFloat())
        val path = Path().apply {
            moveTo(pointerX, startY)
            lineTo(pointerX, endY)
        }
        dispatchPath(path, 260L)
    }

    private fun dispatchPointerGesture(x: Float, y: Float, duration: Long) {
        val path = Path().apply { moveTo(x, y) }
        dispatchPath(path, duration)
    }

    private fun dispatchPath(path: Path, duration: Long) {
        if (Build.VERSION.SDK_INT < 24) return
        val stroke = GestureDescription.StrokeDescription(path, 0, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        try { cursorView?.let { windowManager?.removeView(it) } } catch (_: Exception) { }
        cursorView = null
        windowManager = null
        super.onDestroy()
    }

    private inner class CursorView : View(this@PointerAccessibilityService) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val x = pointerX
            val y = pointerY
            val arrow = Path().apply {
                moveTo(x, y)
                lineTo(x + 2f, y + 29f)
                lineTo(x + 9f, y + 22f)
                lineTo(x + 17f, y + 39f)
                lineTo(x + 23f, y + 36f)
                lineTo(x + 15f, y + 19f)
                lineTo(x + 26f, y + 18f)
                close()
            }
            canvas.drawPath(arrow, fill)
            canvas.drawPath(arrow, outline)
        }
    }

    companion object {
        @Volatile var instance: PointerAccessibilityService? = null
            private set
    }
}
