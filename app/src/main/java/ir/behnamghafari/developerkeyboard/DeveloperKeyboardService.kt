package ir.behnamghafari.developerkeyboard

import android.graphics.Color
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout

class DeveloperKeyboardService : InputMethodService() {
    private var isEnglish = true
    private var shift = false
    private var control = false
    private var alt = false

    private val symbolPairs = listOf(
        "`" to "~", "1" to "!", "2" to "@", "3" to "#", "4" to "\\$",
        "5" to "%", "6" to "^", "7" to "&", "8" to "*", "9" to "(",
        "0" to ")", "-" to "_", "=" to "+", "[" to "{", "]" to "}",
        "\\" to "|", ";" to ":", "'" to "\"", "," to "<", "." to ">", "/" to "?"
    )

    override fun onCreateInputView(): View = buildKeyboard()

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        shift = false
        control = false
        alt = false
    }

    private fun buildKeyboard(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(3, 4, 3, 4)
            setBackgroundColor(Color.rgb(27, 30, 36))
        }

        addRow(root, symbolPairs.take(11).map { if (shift) it.second else it.first }, compact = true)
        addRow(root, symbolPairs.drop(11).map { if (shift) it.second else it.first }, compact = true)

        val letterRows = if (isEnglish) listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m")
        ) else listOf(
            listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"),
            listOf("ش", "س", "ی", "ب", "ل", "ا", "ت", "ن", "م", "ک", "گ"),
            listOf("ظ", "ط", "ز", "ر", "ذ", "د", "پ", "و")
        )
        letterRows.forEach { row ->
            addRow(root, row.map { if (shift && isEnglish) it.uppercase() else it })
        }
        addRow(root, listOf("Ctrl", "Shift", "Alt", "Tab", "🌐", "←", "→", "⌫"))
        addRow(root, listOf("Esc", "Home", "End", "Space", "Enter"))
        return root
    }

    private fun addRow(root: LinearLayout, keys: List<String>, compact: Boolean = false) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        keys.forEach { key ->
            val modifier = key in listOf("Ctrl", "Shift", "Alt", "🌐", "⌫", "Enter")
            val button = Button(this).apply {
                text = when (key) {
                    "Ctrl" -> if (control) "CTRL·" else "Ctrl"
                    "Shift" -> if (shift) "SHIFT·" else "Shift"
                    "Alt" -> if (alt) "ALT·" else "Alt"
                    else -> key
                }
                isAllCaps = false
                textSize = if (compact) 11f else if (key.length > 3) 10f else 14f
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 0, 0, 0)
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    if (modifier) Color.rgb(75, 91, 115) else Color.rgb(52, 57, 67)
                )
                setOnClickListener { handleKey(key) }
            }
            val heightDp = if (compact) 30 else 40
            row.addView(button, LinearLayout.LayoutParams(0, (heightDp * resources.displayMetrics.density).toInt(), 1f).apply {
                setMargins(1, 2, 1, 2)
            })
        }
        root.addView(row)
    }

    private fun sendModifiedKey(keyCode: Int, extraMeta: Int = 0) {
        val connection = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val meta = extraMeta or
            (if (control) KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else 0) or
            (if (alt) KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON else 0) or
            (if (shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0)
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
    }

    private fun handleKey(key: String) {
        val connection = currentInputConnection ?: return
        when (key) {
            "🌐" -> {
                isEnglish = !isEnglish
                control = false
                alt = false
                setInputView(buildKeyboard())
            }
            "Ctrl" -> { control = !control; setInputView(buildKeyboard()) }
            "Shift" -> { shift = !shift; setInputView(buildKeyboard()) }
            "Alt" -> { alt = !alt; setInputView(buildKeyboard()) }
            "Space" -> { connection.commitText(" ", 1); clearOneShotModifiers() }
            "Tab" -> {
                if (control || alt) sendModifiedKey(KeyEvent.KEYCODE_TAB)
                else connection.commitText("    ", 1)
                clearOneShotModifiers()
            }
            "Enter" -> {
                val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
                if (action != null && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                    connection.performEditorAction(action)
                } else sendModifiedKey(KeyEvent.KEYCODE_ENTER)
                clearOneShotModifiers()
            }
            "⌫" -> {
                if (control) connection.deleteSurroundingText(32, 0)
                else connection.deleteSurroundingTextInCodePoints(1, 0)
                clearOneShotModifiers()
            }
            "←" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_LEFT); clearOneShotModifiers() }
            "→" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_RIGHT); clearOneShotModifiers() }
            "Home" -> { sendModifiedKey(KeyEvent.KEYCODE_MOVE_HOME); clearOneShotModifiers() }
            "End" -> { sendModifiedKey(KeyEvent.KEYCODE_MOVE_END); clearOneShotModifiers() }
            "Esc" -> { sendModifiedKey(KeyEvent.KEYCODE_ESCAPE); clearOneShotModifiers() }
            else -> {
                if (control && key.length == 1 && key[0].isLetter()) {
                    val keyCode = KeyEvent.keyCodeFromString("KEYCODE_${key.uppercase()}")
                    if (keyCode != KeyEvent.KEYCODE_UNKNOWN) sendModifiedKey(keyCode)
                } else {
                    val output = if (shift && key.length == 1 && isEnglish) key.uppercase() else key
                    connection.commitText(output, 1)
                }
                clearOneShotModifiers()
            }
        }
    }

    private fun clearOneShotModifiers() {
        val changed = shift || control || alt
        shift = false
        control = false
        alt = false
        if (changed) setInputView(buildKeyboard())
    }
}
