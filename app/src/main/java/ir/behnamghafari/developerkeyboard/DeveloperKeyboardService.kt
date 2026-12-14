package ir.behnamghafari.developerkeyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import android.view.MotionEvent
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONException
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import android.text.InputType
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SpellCheckerSession.SpellCheckerSessionListener
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import android.os.Handler
import android.os.Looper
import java.util.Locale
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout

class DeveloperKeyboardService : InputMethodService() {
    private var isEnglish = true
    private var shift = false
    private var control = false
    private var alt = false
    private var numberMode = false
    private var extraSymbols = false
    private var mouseMode = false
    private var clipboardMode = false
    private var translatorMode = false
    private var translationSource = ""
    private var translationSourceWasSelected = false
    private var translationReplaceLength = 0
    private var translationResult = ""
    private var translating = false
    private var spellRequestSequence = 0
    private val pendingSpellWords = mutableMapOf<Int, String>()
    private var mouseCursorX = Float.NaN
    private var mouseCursorY = Float.NaN
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var clipboardPrefs: SharedPreferences
    private lateinit var personalLexicon: PersonalLexicon
    private val clipboardHistory = mutableListOf<String>()
    private val pinnedClips = linkedSetOf<String>()
    private var spellSession: SpellCheckerSession? = null
    private var activeSpellWord = ""
    private var spellSuggestions = emptyList<String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val spellListener = object : SpellCheckerSessionListener {
        override fun onGetSuggestions(results: Array<SuggestionsInfo>) {
            if (results.isEmpty()) return
            val info = results[0]
            val requestedWord = pendingSpellWords.remove(info.sequence) ?: return
            val systemSuggestions = (0 until info.suggestionsCount).mapNotNull { info.getSuggestionAt(it) }
            val learnedSuggestions = personalLexicon.suggestions(requestedWord, if (isEnglish) "en" else "fa")
            val suggestions = (systemSuggestions + learnedSuggestions)
                .filter { it.isNotBlank() && !it.equals(requestedWord, ignoreCase = true) }
                .distinct().take(3)
            mainHandler.post {
                if (requestedWord != activeSpellWord || mouseMode || clipboardMode || translatorMode) return@post
                val current = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
                    .takeLastWhile { it.isLetter() }
                if (!current.equals(requestedWord, ignoreCase = true)) return@post
                spellSuggestions = suggestions
                setInputView(buildKeyboard())
            }
        }
        override fun onGetSentenceSuggestions(results: Array<android.view.textservice.SentenceSuggestionsInfo>) = Unit
    }
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener { captureClipboard() }

    // Two always-visible coding rows; the optional third row holds punctuation.
    private val primarySymbolRows = listOf(
        listOf("!", "@", "#", "\$", "%", "^", "&", "*", "(", ")"),
        listOf("`", "~", "-", "_", "=", "+", "[", "]", "{", "}"),
    )
    private val extraSymbolRow = listOf("\\", "|", ";", ":", "'", "\"", ",", ".", "/", "?", "<", ">")

    private val numberRow = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    private val shiftedSymbols = mapOf(
        "`" to "~", "1" to "!", "2" to "@", "3" to "#", "4" to "$",
        "5" to "%", "6" to "^", "7" to "&", "8" to "*", "9" to "(",
        "0" to ")", "-" to "_", "=" to "+", "[" to "{", "]" to "}",
        "\\" to "|", ";" to ":", "'" to "\"", "," to "<", "." to ">", "/" to "?"
    )

    override fun onCreate() {
        super.onCreate()
        clipboardManager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboardPrefs = getSharedPreferences("keyboard_clipboard", MODE_PRIVATE)
        personalLexicon = PersonalLexicon(getSharedPreferences("personal_lexicon", MODE_PRIVATE))
        loadClipboard()
        clipboardManager.addPrimaryClipChangedListener(clipboardListener)
        refreshSpellChecker()
    }

    override fun onDestroy() {
        try { clipboardManager.removePrimaryClipChangedListener(clipboardListener) } catch (_: Exception) { }
        spellSession?.close()
        spellSession = null
        super.onDestroy()
    }

    override fun onCreateInputView(): View = buildKeyboard()

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        shift = false
        control = false
        alt = false
        refreshSpellChecker()
    }

    private fun buildKeyboard(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setPadding(dp(7), dp(2), dp(7), 0)
            setBackgroundColor(Color.rgb(25, 28, 34))
        }

        if (mouseMode) addMousePad(root)
        if (clipboardMode) return buildClipboardKeyboard(root)
        if (translatorMode) addTranslatorPanel(root)
        if (spellSuggestions.isNotEmpty() && !translatorMode) addSuggestionRow(root)

        if (numberMode) addWeightedKeyRow(root, numberRow, height = 36, symbolRow = true)
        // Keep the coding symbols tucked away until #+= is enabled.
        if (extraSymbols) {
            primarySymbolRows.forEach { row -> addWeightedKeyRow(root, row, height = 36, symbolRow = true) }
            addWeightedKeyRow(root, extraSymbolRow, height = 36, symbolRow = true)
        }

        val letterRows = if (isEnglish) listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m")
        ) else listOf(
            listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "چ"),
            listOf("ش", "س", "ی", "ب", "ل", "ا", "ت", "ن", "م", "ک", "گ"),
            listOf("ظ", "ط", "ز", "ر", "ذ", "د", "پ", "و")
        )
        letterRows.forEach { row -> addWeightedKeyRow(root, row.map { if (shift && isEnglish) it.uppercase() else it }, height = 45) }

        addScrollableKeyRow(root, listOf("Undo", "Redo", "Mouse", "Clip", "ترجمه", "↵", "⌫", "Ctrl", "Shift", "Alt", "Tab", "Esc", "Home", "End", "←", "↑", "↓", "→"),
            height = 36, keyWidth = 46, utility = true)

        val numberLabel = if (numberMode) "ABC" else "123"
        val symbolLabel = if (extraSymbols) "#?=" else "#+="
        addWeightedKeyRow(root, listOf(numberLabel, symbolLabel, "🌐", "Space"), height = 46, bottom = true)

        // Lift app keys above Android's IME switcher and hide-keyboard controls.
        root.addView(View(this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        return root
    }
    private fun addWeightedKeyRow(
        root: LinearLayout,
        keys: List<String>,
        height: Int,
        bottom: Boolean = false,
        symbolRow: Boolean = false
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        keys.forEach { key ->
            val weight = when (key) {
                "Space" -> 3.4f
                "Ctrl", "Shift", "Alt", "Tab", "Home", "End", "Esc" -> 1.1f
                "⌫", "↵", "🌐", "123", "ABC", "#+=", "#?=" -> 1.2f
                else -> 1f
            }
            row.addView(
                createButton(key, symbol = symbolRow, utility = false, bottom = bottom),
                LinearLayout.LayoutParams(0, dp(height), weight).apply {
                    setMargins(dp(1), dp(1), dp(1), dp(1))
                }
            )
        }
        root.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(height + 2)
        ))
    }

    private fun addScrollableKeyRow(
        root: LinearLayout,
        keys: List<String>,
        height: Int,
        keyWidth: Int,
        symbol: Boolean = false,
        utility: Boolean = false
    ) {
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = false
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        keys.forEach { key ->
            row.addView(
                createButton(key, symbol, utility, bottom = false),
                LinearLayout.LayoutParams(dp(keyWidth), dp(height)).apply {
                    setMargins(dp(1), dp(1), dp(1), dp(1))
                }
            )
        }
        scroll.addView(row)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(height + 3)
        ))
    }

    private fun createButton(key: String, symbol: Boolean, utility: Boolean, bottom: Boolean): Button {
        val isModifier = key in listOf("Ctrl", "Shift", "Alt", "Tab", "Home", "End", "Esc", "⌫", "↵", "🌐", "←", "↑", "↓", "→")
        return Button(this).apply {
            text = when (key) {
                "Ctrl" -> if (control) "CTRL" else "Ctrl"
                "Shift" -> if (shift) "SHIFT" else "Shift"
                "Alt" -> if (alt) "ALT" else "Alt"
                "Space" -> "فاصله"
                else -> key
            }
            isAllCaps = false
            textSize = when {
                bottom && key == "Space" -> 11f
                symbol && key.length > 1 -> 15f
                symbol -> 18f
                utility -> 13f
                key.length > 3 -> 12f
                else -> 18f
            }
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, 0)
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            stateListAnimator = null
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(
                    when {
                        isModifier -> Color.rgb(65, 77, 96)
                        bottom && key in listOf("123", "ABC", "#+=", "#?=") -> Color.rgb(76, 91, 116)
                        else -> Color.rgb(48, 54, 65)
                    }
                )
            }
            if (!isEnglish && key in setOf("ا", "ز")) {
                var longPressed = false
                val longPressAction = Runnable {
                    longPressed = true
                    handleLongPressKey(key)
                }
                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            longPressed = false
                            mainHandler.postDelayed(longPressAction, 500L)
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            mainHandler.removeCallbacks(longPressAction)
                            if (!longPressed) handleKey(key)
                            true
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            mainHandler.removeCallbacks(longPressAction)
                            true
                        }
                        else -> true
                    }
                }
            } else {
                setOnClickListener { handleKey(key) }
            }
        }
    }

    private fun handleLongPressKey(key: String) {
        val output = when (key) {
            "ا" -> "آ"
            "ز" -> "ژ"
            else -> return
        }
        currentInputConnection?.commitText(output, 1)
        requestSpellCheck()
        clearOneShotModifiers()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun sendCaretKey(keyCode: Int) {
        val connection = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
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
            "Undo" -> { sendShortcut(KeyEvent.KEYCODE_Z); clearOneShotModifiers() }
            "Redo" -> { sendShortcut(KeyEvent.KEYCODE_Y); clearOneShotModifiers() }
            "Mouse" -> {
                clipboardMode = false
                translatorMode = false
                mouseMode = !mouseMode
                if (mouseMode && MouseAccessibilityService.instance == null) {
                    Toast.makeText(this, "برای استفاده از موس، سرویس دسترس‌پذیری کیبورد را فعال کن.", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                setInputView(buildKeyboard())
            }
            "Clip" -> {
                mouseMode = false
                translatorMode = false
                clipboardMode = true
                captureClipboard()
                setInputView(buildKeyboard())
            }
            "ترجمه" -> {
                if (isPasswordField()) {
                    Toast.makeText(this, "ترجمه در فیلدهای رمز عبور غیرفعال است.", Toast.LENGTH_SHORT).show()
                    return
                }
                mouseMode = false
                clipboardMode = false
                translatorMode = true
                val selected = currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
                val before = currentInputConnection?.getTextBeforeCursor(160, 0)?.toString().orEmpty()
                translationSourceWasSelected = selected.isNotBlank()
                translationSource = if (translationSourceWasSelected) selected else before.trimEnd().takeLast(160)
                translationReplaceLength = if (translationSourceWasSelected) 0 else translationSource.length
                translationResult = ""
                translating = false
                spellSuggestions = emptyList()
                setInputView(buildKeyboard())
            }
            "بازگشت" -> {
                mouseMode = false
                clipboardMode = false
                translatorMode = false
                setInputView(buildKeyboard())
            }
            "🌐" -> {
                isEnglish = !isEnglish
                control = false
                alt = false
                refreshSpellChecker()
                setInputView(buildKeyboard())
            }
            "123", "ABC" -> {
                numberMode = !numberMode
                setInputView(buildKeyboard())
            }
            "#+=", "#?=" -> {

                extraSymbols = !extraSymbols
                setInputView(buildKeyboard())
            }
            "Ctrl" -> { control = !control; setInputView(buildKeyboard()) }
            "Shift" -> { shift = !shift; setInputView(buildKeyboard()) }
            "Alt" -> { alt = !alt; setInputView(buildKeyboard()) }
            "Space" -> {
                if (!isPasswordField()) {
                    val before = connection.getTextBeforeCursor(80, 0)?.toString().orEmpty()
                    val word = before.takeLastWhile { it.isLetter() || it == '_' || it == '-' }
                    personalLexicon.learn(word, if (isEnglish) "en" else "fa")
                }
                connection.commitText(" ", 1)
                clearSpellSuggestions()
                clearOneShotModifiers()
            }
            "Tab" -> {
                if (control || alt) sendModifiedKey(KeyEvent.KEYCODE_TAB)
                else connection.commitText("    ", 1)
                clearOneShotModifiers()
            }
            "↵" -> { sendModifiedKey(KeyEvent.KEYCODE_ENTER); clearOneShotModifiers() }
            "⌫" -> {
                if (control) deletePreviousWord() else connection.deleteSurroundingTextInCodePoints(1, 0)
                clearOneShotModifiers()
            }
            "Home" -> { sendModifiedKey(KeyEvent.KEYCODE_MOVE_HOME); clearOneShotModifiers() }
            "End" -> { sendModifiedKey(KeyEvent.KEYCODE_MOVE_END); clearOneShotModifiers() }
            "Esc" -> { sendModifiedKey(KeyEvent.KEYCODE_ESCAPE); clearOneShotModifiers() }
            "←" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_LEFT); requestSpellCheck(); clearOneShotModifiers() }
            "→" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_RIGHT); requestSpellCheck(); clearOneShotModifiers() }
            "↑" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_UP); clearOneShotModifiers() }
            "↓" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_DOWN); clearOneShotModifiers() }
            else -> {
                if (control && key.length == 1 && key[0].isLetter()) {
                    val letter = key[0].uppercaseChar()
                    val keyCode = KeyEvent.KEYCODE_A + (letter - 'A')
                    val contextAction = when (letter) {
                        'A' -> android.R.id.selectAll
                        'C' -> android.R.id.copy
                        'X' -> android.R.id.cut
                        'V' -> android.R.id.paste
                        else -> 0
                    }
                    val handled = contextAction != 0 && connection.performContextMenuAction(contextAction)
                    if (!handled) sendModifiedKey(keyCode)
                } else {
                    val output = if (shift) {
                        shiftedSymbols[key] ?: if (isEnglish) key.uppercase() else key
                    } else key
                    connection.commitText(output, 1)
                    if (output.firstOrNull()?.isLetter() == true) requestSpellCheck()
                    else if (output.firstOrNull()?.isWhitespace() == true) {
                        spellSuggestions = emptyList()
                        activeSpellWord = ""
                    }
                }
                clearOneShotModifiers()
            }
        }
    }




    private fun isPasswordField(): Boolean {
        val inputType = currentInputEditorInfo?.inputType ?: return false
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return (inputClass == InputType.TYPE_CLASS_TEXT &&
            variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )) || (inputClass == InputType.TYPE_CLASS_NUMBER &&
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun refreshSpellChecker() {
        spellSession?.close()
        spellSession = null
        spellSuggestions = emptyList()
        activeSpellWord = ""
        pendingSpellWords.clear()
        spellRequestSequence++
        try {
            val manager = getSystemService(TEXT_SERVICES_MANAGER_SERVICE) as TextServicesManager
            val locale = if (isEnglish) Locale.ENGLISH else Locale("fa")
            spellSession = manager.newSpellCheckerSession(null, locale, spellListener, true)
        } catch (_: Exception) {
            spellSession = null
        }
    }

    private fun requestSpellCheck() {
        if (isPasswordField()) {
            spellSuggestions = emptyList()
            return
        }
        val connection = currentInputConnection ?: return
        val before = connection.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        val word = before.takeLastWhile { it.isLetter() }
        if (word.length < 2) { clearSpellSuggestions(); return }
        if (word == activeSpellWord) return
        activeSpellWord = word
        spellSuggestions = personalLexicon.suggestions(word, if (isEnglish) "en" else "fa")
        if (!mouseMode && !clipboardMode && !translatorMode) setInputView(buildKeyboard())
        val sequence = ++spellRequestSequence
        pendingSpellWords[sequence] = word
        pendingSpellWords.keys.filter { it < sequence - 8 }.forEach { pendingSpellWords.remove(it) }
        try {
            spellSession?.getSuggestions(TextInfo(word, 0, sequence), 3)
        } catch (_: Exception) { pendingSpellWords.remove(sequence) }
    }

    private fun addSuggestionRow(root: LinearLayout) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        spellSuggestions.forEach { suggestion ->
            row.addView(actionButton(suggestion, {
                val connection = currentInputConnection ?: return@actionButton
                val count = activeSpellWord.codePointCount(0, activeSpellWord.length)
                connection.deleteSurroundingTextInCodePoints(count, 0)
                connection.commitText(suggestion, 1)
                activeSpellWord = suggestion
                spellSuggestions = emptyList()
                setInputView(buildKeyboard())
            }), LinearLayout.LayoutParams(0, dp(30), 1f).apply {
                setMargins(dp(2), dp(1), dp(2), dp(1))
            })
        }
        root.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32)))
    }

    private fun sendShortcut(keyCode: Int) {
        val connection = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
    }

    private fun addMousePad(root: LinearLayout) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(2), dp(5), dp(3))
            background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(Color.rgb(34, 40, 50)) }
        }
        panel.addView(TextView(this).apply {
            text = "موس · انگشت را چپ و راست بکش تا نشانگر بین حروف حرکت کند"
            setTextColor(Color.WHITE); gravity = Gravity.CENTER; textSize = 10f
        }, LinearLayout.LayoutParams(-1, dp(20)))
        val surface = View(this).apply {
            background = GradientDrawable().apply { cornerRadius = dp(7).toFloat(); setColor(Color.rgb(47, 56, 70)) }
            contentDescription = "سطح حرکت موس؛ کشیدن برای جابه‌جایی نشانگر و ضربه برای کلیک"
        }
        var sx = 0f; var sy = 0f; var ex = 0f; var ey = 0f; var moved = false
        surface.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx=e.x; sy=e.y; ex=e.x; ey=e.y; moved=false; true }
                MotionEvent.ACTION_MOVE -> {
                    ex=e.x; ey=e.y
                    if (kotlin.math.abs(ex-sx)+kotlin.math.abs(ey-sy)>dp(5)) moved=true
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val service = MouseAccessibilityService.instance
                    if (service == null) Toast.makeText(this, "سرویس موس را در تنظیمات دسترس‌پذیری فعال کن.", Toast.LENGTH_LONG).show()
                    else {
                        val dm = resources.displayMetrics
                        if (mouseCursorX.isNaN() || mouseCursorY.isNaN()) {
                            mouseCursorX = dm.widthPixels / 2f; mouseCursorY = dm.heightPixels / 2f
                        }
                        val deltaX = ex - sx
                        val deltaY = ey - sy
                        if (moved && kotlin.math.abs(deltaX) > kotlin.math.abs(deltaY)) {
                            val steps = (kotlin.math.abs(deltaX) / dp(12)).toInt().coerceIn(1, 12)
                            val keyCode = if (deltaX < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                            repeat(steps) { sendCaretKey(keyCode) }
                            requestSpellCheck()
                        } else if (moved) {
                            val x1 = mouseCursorX; val y1 = mouseCursorY
                            val x2 = (x1 + deltaX*2.4f).coerceIn(2f, dm.widthPixels-2f)
                            val y2 = (y1 + deltaY*2.4f).coerceIn(2f, dm.heightPixels-2f)
                            mouseCursorX=x2; mouseCursorY=y2
                            service.performPointerGesture(x1, y1, mouseCursorX, mouseCursorY, true)
                        } else {
                            service.performClick(mouseCursorX, mouseCursorY)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
        panel.addView(surface, LinearLayout.LayoutParams(-1, dp(58)).apply { setMargins(dp(3), dp(1), dp(3), dp(1)) })
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun addNavigationButton(label: String, keyCode: Int, horizontal: Boolean = false) {
            val button = actionButton(label, {
                val hasSelection = currentInputConnection?.getSelectedText(0)?.isNotEmpty() == true
                if (horizontal && hasSelection) {
                    sendModifiedKey(keyCode, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
                } else {
                    sendCaretKey(keyCode)
                }
                if (horizontal) requestSpellCheck()
            })
            if (horizontal) {
                button.setOnLongClickListener {
                    val hasSelection = currentInputConnection?.getSelectedText(0)?.isNotEmpty() == true
                    val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or
                        (if (hasSelection) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0)
                    sendModifiedKey(keyCode, meta)
                    requestSpellCheck()
                    true
                }
            }
            controls.addView(button, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                setMargins(dp(2), dp(1), dp(2), dp(1))
            })
        }
        addNavigationButton("↑ خط", KeyEvent.KEYCODE_DPAD_UP)
        addNavigationButton("↓ خط", KeyEvent.KEYCODE_DPAD_DOWN)
        addNavigationButton("←", KeyEvent.KEYCODE_DPAD_LEFT, horizontal = true)
        addNavigationButton("→", KeyEvent.KEYCODE_DPAD_RIGHT, horizontal = true)
        panel.addView(controls, LinearLayout.LayoutParams(-1, dp(38)))
        root.addView(panel, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(2), 0, dp(3)) })
    }

    private fun addTranslatorPanel(root: LinearLayout) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(5), dp(7), dp(5))
            background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(Color.rgb(34, 40, 50)) }
        }
        panel.addView(TextView(this).apply {
            text = "مترجم فارسی ↔ انگلیسی"
            setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(25)))
        panel.addView(TextView(this).apply {
            text = if (translationSource.isBlank()) "متنی برای ترجمه پیدا نشد؛ متن را انتخاب کن و دوباره بزن." else translationSource
            setTextColor(Color.rgb(220, 226, 236)); textSize = 12f
            maxLines = 3; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(5), dp(3), dp(5), dp(3))
            background = GradientDrawable().apply { cornerRadius = dp(5).toFloat(); setColor(Color.rgb(47, 56, 70)) }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { setMargins(0, dp(3), 0, dp(3)) })
        panel.addView(TextView(this).apply {
            text = "با زدن دکمهٔ ترجمه، متن بالا برای ترجمه به سرویس آنلاین Google ارسال می‌شود."
            setTextColor(Color.rgb(185, 195, 210)); textSize = 10f; gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(28)))
        if (translationResult.isNotBlank()) {
            panel.addView(TextView(this).apply {
                text = translationResult; setTextColor(Color.WHITE); textSize = 13f
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(5), dp(3), dp(5), dp(3))
            }, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        actions.addView(actionButton(if (translating) "در حال ترجمه…" else "ارسال برای ترجمه آنلاین") {
            if (!translating && translationSource.isNotBlank()) translateOnline()
        }, LinearLayout.LayoutParams(0, dp(38), 2f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        actions.addView(actionButton("درج") {
            if (translationResult.isNotBlank() && !translationResult.startsWith("خطا:")) {
                currentInputConnection?.let { connection ->
                    connection.beginBatchEdit()
                    try {
                        if (!translationSourceWasSelected && translationReplaceLength > 0) {
                            connection.deleteSurroundingText(translationReplaceLength, 0)
                        }
                        connection.commitText(translationResult, 1)
                    } finally {
                        connection.endBatchEdit()
                    }
                }
                translationSource = ""
                translationSourceWasSelected = false
                translationReplaceLength = 0
                translatorMode = false
                setInputView(buildKeyboard())
            }
        }, LinearLayout.LayoutParams(0, dp(38), 0.8f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        actions.addView(actionButton("کپی") {
            if (translationResult.isNotBlank() && !translationResult.startsWith("خطا:")) {
                clipboardManager.setPrimaryClip(ClipData.newPlainText("ترجمه", translationResult))
                Toast.makeText(this, "ترجمه کپی شد", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, dp(38), 0.8f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        actions.addView(actionButton("بستن") {
            translatorMode = false; setInputView(buildKeyboard())
        }, LinearLayout.LayoutParams(0, dp(38), 0.8f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        panel.addView(actions)
        root.addView(panel, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(2), 0, dp(3)) })
    }

    private fun translateOnline() {
        if (translationSource.isBlank() || translating) return
        translating = true
        translationResult = ""
        setInputView(buildKeyboard())
        val source = translationSource
        val hasPersian = source.any { it.code in 0x0600..0x06FF }
        val targetLanguage = if (hasPersian) "en" else "fa"
        Thread {
            var translated = ""
            var error = ""
            var connection: HttpURLConnection? = null
            try {
                val query = URLEncoder.encode(source, "UTF-8")
                val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLanguage&dt=t&q=$query")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"; connectTimeout = 12000; readTimeout = 15000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                if (connection.responseCode !in 200..299) throw IllegalStateException("سرویس ترجمه پاسخ نداد (${connection.responseCode})")
                val payload = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val rootJson = JSONArray(payload)
                val segments = rootJson.optJSONArray(0) ?: JSONArray()
                val pieces = mutableListOf<String>()
                for (i in 0 until segments.length()) {
                    val segment = segments.optJSONArray(i)
                    val part = segment?.optString(0).orEmpty()
                    if (part.isNotBlank() && part != "null") pieces.add(part)
                }
                translated = pieces.joinToString("")
                if (translated.isBlank()) throw IllegalStateException("ترجمه‌ای دریافت نشد")
            } catch (e: Exception) {
                error = e.message ?: "اتصال به سرویس ترجمه برقرار نشد"
            } finally {
                connection?.disconnect()
            }
            mainHandler.post {
                translating = false
                translationResult = if (translated.isNotBlank()) translated else "خطا: $error"
                if (translatorMode) setInputView(buildKeyboard())
            }
        }.start()
    }

    private fun buildClipboardKeyboard(root: LinearLayout): View {
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(actionButton("بازگشت", { clipboardMode = false; setInputView(buildKeyboard()) }),
            LinearLayout.LayoutParams(0, dp(40), 1f))
        header.addView(actionButton("پاک‌کردن تاریخچه", {
            clipboardHistory.removeAll { it !in pinnedClips }
            persistClipboard()
            setInputView(buildKeyboard())
        }), LinearLayout.LayoutParams(0, dp(40), 2f))
        root.addView(header)
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        addClipboardSection(content, "تاریخچه کپی", clipboardHistory.filter { it !in pinnedClips })
        addClipboardSection(content, "موارد پین‌شده", pinnedClips.toList())
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(View(this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        return root
    }

    private fun addClipboardSection(parent: LinearLayout, title: String, items: List<String>) {
        parent.addView(TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(Color.rgb(180, 200, 225))
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(6), dp(8), dp(6), dp(4))
        })
        if (items.isEmpty()) {
            parent.addView(TextView(this).apply {
                text = "هنوز موردی وجود ندارد"
                textSize = 12f
                setTextColor(Color.LTGRAY)
                setPadding(dp(8), dp(5), dp(8), dp(8))
            })
        }
        items.forEach { item ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val preview = item.replace("\\n", " ↵ ").take(90)
            row.addView(actionButton(preview, {
                currentInputConnection?.commitText(item, 1)
                clipboardMode = false
                setInputView(buildKeyboard())
            }), LinearLayout.LayoutParams(0, dp(42), 1f).apply { setMargins(dp(1), dp(1), dp(1), dp(1)) })
            row.addView(actionButton(if (item in pinnedClips) "★" else "☆", {
                if (!pinnedClips.add(item)) pinnedClips.remove(item)
                persistClipboard()
                setInputView(buildKeyboard())
            }), LinearLayout.LayoutParams(dp(42), dp(42)))
            row.addView(actionButton("×", {
                clipboardHistory.remove(item)
                pinnedClips.remove(item)
                persistClipboard()
                setInputView(buildKeyboard())
            }), LinearLayout.LayoutParams(dp(38), dp(42)))
            parent.addView(row)
        }
    }

    private fun actionButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = if (label.length > 12) 10f else 12f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(dp(2), 0, dp(2), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(7).toFloat()
                setColor(Color.rgb(55, 66, 83))
            }
            setOnClickListener { action() }
        }

    private fun captureClipboard() {
        if (isPasswordField()) return
        try {
            val clip = clipboardManager.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(this)?.toString()?.trimEnd().orEmpty()
            if (text.isBlank()) return
            clipboardHistory.remove(text)
            clipboardHistory.add(0, text)
            while (clipboardHistory.size > 40) {
                val removable = clipboardHistory.indexOfLast { it !in pinnedClips }
                if (removable < 0) break
                clipboardHistory.removeAt(removable)
            }
            persistClipboard()
            if (clipboardMode) setInputView(buildKeyboard())
        } catch (_: SecurityException) {
            // Android restricts clipboard reads in some contexts; the keyboard remains usable.
        } catch (_: Exception) { }
    }

    private fun loadClipboard() {
        try {
            val history = JSONArray(clipboardPrefs.getString("history", "[]"))
            for (i in 0 until history.length()) history.optString(i).takeIf { it.isNotBlank() }?.let { clipboardHistory.add(it) }
            pinnedClips.addAll(clipboardPrefs.getStringSet("pinned", emptySet()).orEmpty())
        } catch (_: JSONException) { }
    }

    private fun persistClipboard() {
        val array = JSONArray()
        clipboardHistory.forEach { array.put(it) }
        clipboardPrefs.edit()
            .putString("history", array.toString())
            .putStringSet("pinned", pinnedClips.toSet())
            .apply()
    }

    private fun deletePreviousWord() {
        val connection = currentInputConnection ?: return
        val before = connection.getTextBeforeCursor(100, 0)?.toString()
        if (before.isNullOrEmpty()) {
            connection.deleteSurroundingTextInCodePoints(1, 0)
            return
        }
        val trimmed = before.trimEnd()
        val word = trimmed.takeLastWhile { !it.isWhitespace() }
        val count = if (word.isEmpty()) before.length else before.length - trimmed.length + word.length
        connection.deleteSurroundingText(count.coerceAtLeast(1), 0)
    }

    private fun clearSpellSuggestions() {
        val hadSuggestions = spellSuggestions.isNotEmpty()
        spellSuggestions = emptyList()
        activeSpellWord = ""
        pendingSpellWords.clear()
        if (hadSuggestions && !mouseMode && !clipboardMode && !translatorMode) setInputView(buildKeyboard())
    }

    private fun clearOneShotModifiers() {
        val changed = shift || control || alt
        shift = false
        control = false
        alt = false
        if (changed) setInputView(buildKeyboard())
    }
}
