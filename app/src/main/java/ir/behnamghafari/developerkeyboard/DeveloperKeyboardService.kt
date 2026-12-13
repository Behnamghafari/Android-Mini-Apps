package ir.behnamghafari.developerkeyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.ClipboardManager
import android.view.MotionEvent
import android.widget.Toast
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.textservice.SuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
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
    private var mouseCursorX = Float.NaN
    private var mouseCursorY = Float.NaN
    private val clipboardHistory = mutableListOf<String>()
    private val pinnedClipboard = linkedSetOf<String>()

    private var spellCheckerSession: SpellCheckerSession? = null
    private var pendingSpellWord = ""
    private var spellSuggestionsWord = ""
    private var spellSuggestions: List<String> = emptyList()
    private var spellLooksLikeTypo = false
    private var spellRequestInFlight = false
    private var currentWord = ""
    private var previousWord = ""
    private var suggestionWords: List<String> = emptyList()
    private var suggestionButtons: List<Button> = emptyList()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val spellCheckerListener = object : SpellCheckerSession.SpellCheckerSessionListener {
        override fun onGetSuggestions(results: Array<SuggestionsInfo>) {
            val result = results.firstOrNull() ?: return
            val word = pendingSpellWord
            val values = (0 until result.suggestionsCount)
                .mapNotNull { result.getSuggestionAt(it) }
                .filter { it.isNotBlank() && !it.equals(word, ignoreCase = true) }
                .distinct()
                .take(5)
            val attributes = result.suggestionsAttributes
            mainHandler.post {
                spellRequestInFlight = false
                if (word != currentWord) {
                    pendingSpellWord = ""
                    updateSuggestions()
                    return@post
                }
                spellSuggestionsWord = word
                spellSuggestions = values
                spellLooksLikeTypo =
                    attributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO != 0 &&
                    attributes and SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY == 0
                refreshSuggestionWords()
            }
        }

        override fun onGetSentenceSuggestions(results: Array<android.view.textservice.SentenceSuggestionsInfo>) = Unit
    }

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
        loadClipboardData()
        val manager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        manager.addPrimaryClipChangedListener {
            val text = manager.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (text.isNotBlank()) {
                clipboardHistory.remove(text)
                clipboardHistory.add(0, text)
                while (clipboardHistory.size > 30) clipboardHistory.removeAt(clipboardHistory.lastIndex)
                saveClipboardData()
            }
        }
    }

    override fun onCreateInputView(): View = buildKeyboard()

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        shift = false
        control = false
        alt = false
        openSpellCheckerSession()
        updateSuggestions()
    }

    override fun onFinishInput() {
        spellCheckerSession?.close()
        spellCheckerSession = null
        pendingSpellWord = ""
        spellSuggestionsWord = ""
        spellSuggestions = emptyList()
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        updateSuggestions()
    }

    private fun openSpellCheckerSession() {
        spellCheckerSession?.close()
        spellCheckerSession = null
        val manager = getSystemService(TEXT_SERVICES_MANAGER_SERVICE) as? TextServicesManager ?: return
        val locale = if (isEnglish) Locale.forLanguageTag("en-US") else Locale.forLanguageTag("fa-IR")
        spellCheckerSession = runCatching {
            manager.newSpellCheckerSession(null, locale, spellCheckerListener, true)
        }.getOrNull()
        pendingSpellWord = ""
        spellSuggestionsWord = ""
        spellSuggestions = emptyList()
        spellLooksLikeTypo = false
        spellRequestInFlight = false
    }

    private fun isTextSuggestionAllowed(): Boolean {
        val inputType = currentInputEditorInfo?.inputType ?: return false
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_URI ||
            variation == InputType.TYPE_TEXT_VARIATION_FILTER
        ) return false
        return inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0
    }

    private fun updateSuggestions() {
        val before = currentInputConnection?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        val hasCurrent = before.isNotEmpty() && !before.last().isWhitespace()
        val tokens = before.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        fun lettersOnly(value: String) = value.takeLastWhile { it.isLetter() || it == '\'' || it == '‌' }
        currentWord = if (hasCurrent) lettersOnly(tokens.lastOrNull().orEmpty()) else ""
        previousWord = if (hasCurrent) {
            lettersOnly(tokens.dropLast(1).lastOrNull().orEmpty())
        } else {
            lettersOnly(tokens.lastOrNull().orEmpty())
        }

        if (currentWord.isNotBlank() && currentWord.any { it.isLetter() } &&
            isTextSuggestionAllowed() && currentWord != pendingSpellWord &&
            currentWord != spellSuggestionsWord && !spellRequestInFlight
        ) {
            val session = spellCheckerSession
            if (session != null) {
                pendingSpellWord = currentWord
                spellSuggestionsWord = ""
                spellSuggestions = emptyList()
                spellLooksLikeTypo = false
                spellRequestInFlight = true
                session.getSuggestions(TextInfo(currentWord), 5)
            }
        } else if (currentWord.isBlank() && !spellRequestInFlight) {
            pendingSpellWord = ""
            spellSuggestionsWord = ""
            spellSuggestions = emptyList()
            spellLooksLikeTypo = false
        }

        refreshSuggestionWords()
    }

    private fun refreshSuggestionWords() {
        if (!isTextSuggestionAllowed()) {
            suggestionWords = emptyList()
            renderSuggestionButtons()
            return
        }
        val system = if (currentWord == spellSuggestionsWord && spellLooksLikeTypo) spellSuggestions else emptyList()
        suggestionWords = LocalPredictionModel.suggestions(currentWord, previousWord, isEnglish, system)
        renderSuggestionButtons()
    }

    private fun renderSuggestionButtons() {
        suggestionButtons.forEachIndexed { index, button ->
            val value = suggestionWords.getOrNull(index)
            button.text = value.orEmpty()
            button.isEnabled = value != null
            button.alpha = if (value == null) 0.35f else 1f
        }
    }

    private fun addSuggestionRow(root: LinearLayout) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        suggestionButtons = (0 until 3).map { index ->
            Button(this).apply {
                isAllCaps = false
                textSize = 12f
                setTextColor(Color.WHITE)
                setPadding(0, 0, 0, 0)
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                stateListAnimator = null
                background = GradientDrawable().apply {
                    cornerRadius = dp(6).toFloat()
                    setColor(Color.rgb(38, 45, 56))
                }
                setOnClickListener {
                    suggestionWords.getOrNull(index)?.let { applySuggestion(it) }
                }
            }
        }
        suggestionButtons.forEach { button ->
            row.addView(button, LinearLayout.LayoutParams(0, dp(29), 1f).apply {
                setMargins(dp(2), dp(1), dp(2), dp(1))
            })
        }
        root.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(31)
        ))
        renderSuggestionButtons()
    }

    private fun applySuggestion(value: String) {
        val connection = currentInputConnection ?: return
        if (currentWord.isNotBlank()) {
            val count = currentWord.codePointCount(0, currentWord.length)
            connection.deleteSurroundingTextInCodePoints(count, 0)
            connection.commitText(value, 1)
        } else {
            connection.commitText("$value ", 1)
        }
        pendingSpellWord = ""
        spellSuggestionsWord = ""
        spellSuggestions = emptyList()
        updateSuggestions()
    }

    private fun commitSpaceWithCorrection() {
        val connection = currentInputConnection ?: return
        val word = currentWord
        if (word.isNotBlank() && isTextSuggestionAllowed()) {
            val system = if (word == spellSuggestionsWord && spellLooksLikeTypo) spellSuggestions else emptyList()
            val correction = LocalPredictionModel.correction(word, isEnglish, system)
            if (correction != null && !correction.equals(word, ignoreCase = true)) {
                connection.deleteSurroundingTextInCodePoints(word.codePointCount(0, word.length), 0)
                connection.commitText(correction, 1)
            }
        }
        connection.commitText(" ", 1)
        pendingSpellWord = ""
        spellSuggestionsWord = ""
        spellSuggestions = emptyList()
        spellLooksLikeTypo = false
        updateSuggestions()
    }

    private fun buildKeyboard(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setPadding(dp(7), dp(2), dp(7), 0)
            setBackgroundColor(Color.rgb(25, 28, 34))
        }

        addSuggestionRow(root)
        if (mouseMode) addMousePad(root)
        if (clipboardMode) addClipboardPanel(root)
        if (numberMode) addWeightedKeyRow(root, numberRow, height = 32, symbolRow = true)
        primarySymbolRows.forEach { row -> addWeightedKeyRow(root, row, height = 32, symbolRow = true) }
        if (extraSymbols) {
            addWeightedKeyRow(root, extraSymbolRow, height = 32, symbolRow = true)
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
        letterRows.forEach { row -> addWeightedKeyRow(root, row.map { if (shift && isEnglish) it.uppercase() else it }, height = 40) }

        addScrollableKeyRow(root, listOf("Undo", "Redo", "Clipboard", "Mouse", "Ctrl", "Shift", "Alt", "Tab", "Esc", "Home", "End", "←", "↑", "↓", "→"),
            height = 32, keyWidth = 49, utility = true)

        val numberLabel = if (numberMode) "ABC" else "123"
        val symbolLabel = if (extraSymbols) "#?=" else "#+="
        addWeightedKeyRow(root, listOf(numberLabel, symbolLabel, "🌐", "Space", "↵", "⌫"), height = 40, bottom = true)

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
                "Space" -> 1.8f
                "Ctrl", "Shift", "Alt", "Tab", "Home", "End", "Esc" -> 1.1f
                "⌫", "↵", "🌐", "123", "ABC", "#+=", "#?=" -> 1.15f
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
                symbol && key.length > 1 -> 13f
                symbol -> 15f
                utility -> 10f
                key.length > 3 -> 10f
                else -> 14f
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
            setOnClickListener { handleKey(key) }
            if (key == "ا") setOnLongClickListener {
                currentInputConnection?.commitText("آ", 1)
                updateSuggestions()
                true
            }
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
            "Mouse" -> { mouseMode = !mouseMode; setInputView(buildKeyboard()) }
            "Undo" -> { sendShortcut(KeyEvent.KEYCODE_Z); clearOneShotModifiers() }
            "Redo" -> { sendShortcut(KeyEvent.KEYCODE_Y); clearOneShotModifiers() }
            "Clipboard" -> { clipboardMode = !clipboardMode; setInputView(buildKeyboard()) }
            "🌐" -> {
                isEnglish = !isEnglish
                control = false
                alt = false
                openSpellCheckerSession()
                setInputView(buildKeyboard())
                updateSuggestions()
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
            "Space" -> { commitSpaceWithCorrection(); clearOneShotModifiers() }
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
            "←" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_LEFT); clearOneShotModifiers() }
            "→" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_RIGHT); clearOneShotModifiers() }
            "↑" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_UP); clearOneShotModifiers() }
            "↓" -> { sendModifiedKey(KeyEvent.KEYCODE_DPAD_DOWN); clearOneShotModifiers() }
            else -> {
                if (control && key.length == 1 && key[0].isLetter()) {
                    val keyCode = KeyEvent.keyCodeFromString("KEYCODE_${key.uppercase()}")
                    if (keyCode != KeyEvent.KEYCODE_UNKNOWN) sendModifiedKey(keyCode)
                } else {
                    val output = if (shift) (shiftedSymbols[key] ?: if (isEnglish) key.uppercase() else key) else key
                    connection.commitText(output, 1)
                    updateSuggestions()
                }
                clearOneShotModifiers()
            }
        }
    }

    private fun sendShortcut(code: Int) {
        val c = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        c.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
        c.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
    }

    private fun loadClipboardData() {
        val p = getSharedPreferences("keyboard_clipboard", MODE_PRIVATE)
        runCatching {
            val h = org.json.JSONArray(p.getString("history", "[]"))
            for (i in 0 until h.length()) clipboardHistory.add(h.getString(i))
            val pins = org.json.JSONArray(p.getString("pinned", "[]"))
            for (i in 0 until pins.length()) pinnedClipboard.add(pins.getString(i))
        }
    }

    private fun saveClipboardData() {
        val h = org.json.JSONArray(); clipboardHistory.forEach { h.put(it) }
        val p = org.json.JSONArray(); pinnedClipboard.forEach { p.put(it) }
        getSharedPreferences("keyboard_clipboard", MODE_PRIVATE).edit()
            .putString("history", h.toString()).putString("pinned", p.toString()).apply()
    }

    private fun addClipboardPanel(root: LinearLayout) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(3), dp(4), dp(3))
            background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(Color.rgb(34, 40, 50)) }
        }
        panel.addView(android.widget.TextView(this).apply {
            text = "کلیپ‌بورد · برای درج، متن را لمس کن"
            setTextColor(Color.WHITE); textSize = 11f; gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(-1, dp(22)))
        val items = (pinnedClipboard.toList() + clipboardHistory.filterNot { it in pinnedClipboard }).take(3)
        if (items.isEmpty()) {
            panel.addView(android.widget.TextView(this).apply {
                text = "هنوز متنی ذخیره نشده"; setTextColor(Color.LTGRAY); textSize = 11f; gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-1, dp(30)))
        } else items.forEach { item ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(Button(this).apply {
                text = item.replace("\\n", " ").take(42); isAllCaps = false; textSize = 10f
                setTextColor(Color.WHITE); setPadding(dp(4),0,dp(4),0); minHeight=0; minimumHeight=0
                background = GradientDrawable().apply { cornerRadius=dp(5).toFloat(); setColor(Color.rgb(48,54,65)) }
                setOnClickListener {
                    currentInputConnection?.commitText(item, 1)
                    clipboardMode = false
                    setInputView(buildKeyboard())
                }
            }, LinearLayout.LayoutParams(0, dp(27), 1f).apply { setMargins(dp(1),dp(1),dp(1),dp(1)) })
            row.addView(Button(this).apply {
                text = if (item in pinnedClipboard) "📌" else "پین"
                isAllCaps=false; textSize=9f; setTextColor(Color.WHITE); minWidth=0; minimumWidth=0
                minHeight=0; minimumHeight=0; setPadding(0,0,0,0)
                background=GradientDrawable().apply { cornerRadius=dp(5).toFloat(); setColor(Color.rgb(65,77,96)) }
                setOnClickListener {
                    if (item in pinnedClipboard) pinnedClipboard.remove(item) else pinnedClipboard.add(item)
                    saveClipboardData()
                    setInputView(buildKeyboard())
                }
            }, LinearLayout.LayoutParams(dp(48),dp(27)).apply { setMargins(dp(1),dp(1),dp(1),dp(1)) })
            panel.addView(row)
        }
        val actions = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text="حذف پین‌ها"; isAllCaps=false; textSize=9f; minHeight=0; minimumHeight=0; setPadding(0,0,0,0)
            setOnClickListener { pinnedClipboard.clear(); saveClipboardData(); setInputView(buildKeyboard()) }
        }, LinearLayout.LayoutParams(0,dp(25),1f))
        actions.addView(Button(this).apply {
            text="بستن"; isAllCaps=false; textSize=9f; minHeight=0; minimumHeight=0; setPadding(0,0,0,0)
            setOnClickListener { clipboardMode=false; setInputView(buildKeyboard()) }
        }, LinearLayout.LayoutParams(0,dp(25),1f))
        panel.addView(actions)
        root.addView(panel, LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0,dp(2),0,dp(3)) })
    }

    private fun addMousePad(root: LinearLayout) {
        val panel = LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(dp(5),dp(2),dp(5),dp(3))
            background=GradientDrawable().apply { cornerRadius=dp(8).toFloat(); setColor(Color.rgb(34,40,50)) }
        }
        panel.addView(android.widget.TextView(this).apply {
            text="موس · حرکت نسبی با کشیدن انگشت، کلیک با ضربه"
            setTextColor(Color.WHITE); gravity=Gravity.CENTER; textSize=10f
        }, LinearLayout.LayoutParams(-1,dp(20)))
        val surface=View(this).apply {
            background=GradientDrawable().apply { cornerRadius=dp(7).toFloat(); setColor(Color.rgb(47,56,70)) }
        }
        var sx=0f; var sy=0f; var ex=0f; var ey=0f; var moved=false
        surface.setOnTouchListener { _, e ->
            when(e.action) {
                MotionEvent.ACTION_DOWN -> { sx=e.x; sy=e.y; ex=e.x; ey=e.y; moved=false; true }
                MotionEvent.ACTION_MOVE -> { ex=e.x; ey=e.y; if(kotlin.math.abs(ex-sx)+kotlin.math.abs(ey-sy)>dp(5)) moved=true; true }
                MotionEvent.ACTION_UP -> {
                    val service=MouseAccessibilityService.instance
                    if(service==null) Toast.makeText(this,"سرویس موس را در تنظیمات دسترس‌پذیری فعال کنید",Toast.LENGTH_LONG).show()
                    else {
                        val dm=resources.displayMetrics
                        if(mouseCursorX.isNaN() || mouseCursorY.isNaN()) { mouseCursorX=dm.widthPixels/2f; mouseCursorY=dm.heightPixels/2f }
                        val x1=mouseCursorX; val y1=mouseCursorY
                        val x2=(x1+(ex-sx)*2.4f).coerceIn(2f,dm.widthPixels-2f)
                        val y2=(y1+(ey-sy)*2.4f).coerceIn(2f,dm.heightPixels-2f)
                        if(moved) { mouseCursorX=x2; mouseCursorY=y2 }
                        service.performPointerGesture(x1,y1,mouseCursorX,mouseCursorY,moved)
                    }
                    true
                }
                else -> true
            }
        }
        panel.addView(surface,LinearLayout.LayoutParams(-1,dp(58)).apply { setMargins(dp(3),dp(1),dp(3),dp(1)) })
        root.addView(panel,LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0,dp(2),0,dp(3)) })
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

    private fun clearOneShotModifiers() {
        val changed = shift || control || alt
        shift = false
        control = false
        alt = false
        if (changed) setInputView(buildKeyboard())
    }
}
