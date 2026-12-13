package ir.behnamghafari.developerkeyboard

import android.inputmethodservice.InputMethodService
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout

class DeveloperKeyboardService : InputMethodService() {
    private var isEnglish = true
    private var shift = false
    private var control = false

    override fun onCreateInputView(): View = buildKeyboard()

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        shift = false
        control = false
    }

    private fun buildKeyboard(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(3, 5, 3, 5)
            setBackgroundColor(Color.rgb(27, 30, 36))
        }
        addRow(root, listOf("`", "~", "!", "@", "#", "$", "%", "^", "&", "*", "(", ")"))
        addRow(root, listOf("-", "_", "=", "+", "[", "]", "{", "}", "\\", "|", ";", ":", "'", "\"", ",", ".", "/", "?"))

        val rows = if (isEnglish) listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m")
        ) else listOf(
            listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"),
            listOf("ش", "س", "ی", "ب", "ل", "ا", "ت", "ن", "م", "ک", "گ"),
            listOf("ظ", "ط", "ز", "ر", "ذ", "د", "پ", "و")
        )
        rows.forEach { addRow(root, it) }
        addRow(root, listOf("Ctrl", "Shift", "Tab", "🌐", "←", "→", "⌫", "Enter"))
        addRow(root, listOf("123", "Alt", "Space", ".,", "Done"))
        return root
    }

    private fun addRow(root: LinearLayout, keys: List<String>) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        keys.forEach { key ->
            val button = Button(this).apply {
                text = when (key) {
                    "Ctrl" -> if (control) "CTRL•" else "Ctrl"
                    "Shift" -> if (shift) "SHIFT•" else "Shift"
                    else -> key
                }
                isAllCaps = false
                textSize = if (key.length > 2) 11f else 15f
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 0, 0, 0)
                minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    if (key in listOf("Ctrl", "Shift", "🌐", "Enter", "⌫")) Color.rgb(75, 91, 115) else Color.rgb(52, 57, 67)
                )
                setOnClickListener { handleKey(key) }
            }
            row.addView(button, LinearLayout.LayoutParams(0, (42 * resources.displayMetrics.density).toInt(), 1f).apply { setMargins(2, 2, 2, 2) })
        }
        root.addView(row)
    }

    private fun handleKey(key: String) {
        val connection = currentInputConnection ?: return
        when (key) {
            "🌐" -> { isEnglish = !isEnglish; setInputView(buildKeyboard()) }
            "Ctrl" -> { control = !control; setInputView(buildKeyboard()) }
            "Shift" -> { shift = !shift; setInputView(buildKeyboard()) }
            "Space" -> connection.commitText(" ", 1)
            "Tab" -> connection.commitText("    ", 1)
            "Enter", "Done" -> connection.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
            "⌫" -> connection.deleteSurroundingText(1, 0)
            "←" -> connection.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT))
            "→" -> connection.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_RIGHT))
            else -> {
                val output = if (shift && key.length == 1) key.uppercase() else key
                if (control && key.length == 1 && key[0].isLetter()) {
                    val code = key.lowercase()[0] - 'a' + 1
                    connection.commitText(code.toChar().toString(), 1)
                } else connection.commitText(output, 1)
                shift = false
                control = false
            }
        }
    }
}
