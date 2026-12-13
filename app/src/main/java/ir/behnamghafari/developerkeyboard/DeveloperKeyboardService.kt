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
    private var numberMode = false
    private var extraSymbols = false

    private val primarySymbols = listOf(
        listOf("@", "#", "\\$", "%", "&", "-", "+", "(", ")", "/"),
        listOf("*", "\"", "'", ":", ";", "!", "?", "_", "`", "\\")
    )
    private val extraSymbolRows = listOf(
        listOf("{", "}", "[", "]", "<", ">", "=", "~", "^", "|"),
        listOf("\\", "`", "€", "£", "¥", "¢", "§", "©", "®", "°")
    )
    private val numberRow = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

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
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(3), dp(2), dp(3))
            setBackgroundColor(Color.rgb(27, 30, 36))
        }

        val symbolRows = when {
            extraSymbols -> extraSymbolRows
            numberMode -> listOf(numberRow, primarySymbols[0])
            else -> primarySymbols
        }
        symbolRows.forEach { addKeyRow(root, it, height = 40, symbol = true) }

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
            addKeyRow(root, row.map { if (shift && isEnglish) it.uppercase() else it }, height = 43)
        }

        addKeyRow(root, listOf("Ctrl", "Shift", "Alt", "Tab", "Home", "End", "Esc"), height = 36, utility = true)
        val modeLabel = if (numberMode || extraSymbols) "ABC" else "123"
        val symbolLabel = if (extraSymbols) "123" else "#+="
        addKeyRow(root, listOf(modeLabel, symbolLabel, "🌐", "Space", "⌫", "↵"), height = 43, bottom = true)
        return root
    }

    private fun addKeyRow(
        root: LinearLayout,
        keys: List<String>,
        height: Int,
        symbol: Boolean = false,
        utility: Boolean = false,
        bottom: Boolean = false
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        keys.forEach { key ->
            val button = createButton(key, symbol, utility, bottom)
            val weight = when {
                key == "Space" -> 2.6f
                key in listOf("Ctrl", "Shift", "Alt", "Tab", "Home", "End", "Esc") -> 1.15f
                key in listOf("⌫", "↵", "🌐", "123", "ABC", "#+=", "=<") -> 1.25f
                else -> 1f
            }
            row.addView(button, LinearLayout.LayoutParams(0, dp(height), weight).apply {
                setMargins(dp(1), dp(2), dp(1), dp(2))
            })
        }
        root.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(height + 4)
        ))
    }

    private fun createButton(key: String, symbol: Boolean, utility: Boolean, bottom: Boolean): Button {
        val isModifier = key in listOf("Ctrl", "Shift", "Alt", "Tab", "Home", "End", "Esc", "⌫", "↵", "🌐")
        return Button(this).apply {
            text = when (key) {
                "Ctrl" -> if (control) "CTRL" else "Ctrl"
                "Shift" -> if (shift) "SHIFT" else "Shift"
                "Alt" -> if (alt) "ALT" else "Alt"
                "Space" -> "فارسی / English"
                else -> key
            }
            isAllCaps = false
            textSize = when {
                symbol -> 17f
                bottom && key == "Space" -> 10f
                utility -> 10f
                key.length > 3 -> 10f
                else -> 15f
            }
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, 0)
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                when {
                    isModifier -> Color.rgb(67, 78, 96)
                    bottom && key in listOf("123", "ABC", "#+=") -> Color.rgb(78, 88, 108)
                    else -> Color.rgb(52, 57, 67)
                }
            )
            setOnClickListener { handleKey(key) }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
            "123", "ABC" -> {
                numberMode = !numberMode
                extraSymbols = false
                setInputView(buildKeyboard())
            }
            "#+=" -> {
                extraSymbols = !extraSymbols
                numberMode = false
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
            // Always send a literal Enter key. Never invoke the editor action or IME picker.
            "↵" -> { sendModifiedKey(KeyEvent.KEYCODE_ENTER); clearOneShotModifiers() }
            "⌫" -> {
                if (control) connection.deleteSurroundingText(32, 0)
                else connection.deleteSurroundingTextInCodePoints(1, 0)
                clearOneShotModifiers()
            }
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
