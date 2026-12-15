package ir.behnamghafari.developerkeyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ClipboardManager
import android.content.SharedPreferences
import android.view.MotionEvent
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONException
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.os.Build
import android.os.UserManager
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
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
import android.widget.EditText
import android.widget.SeekBar
import android.text.Editable
import android.text.TextWatcher
import android.widget.HorizontalScrollView
import android.widget.LinearLayout

internal fun translationTargetLanguage(text: String): String =
    if (text.any { it.code in 0x0600..0x06FF }) "en" else "fa"

class DeveloperKeyboardService : InputMethodService() {
    private var isEnglish = true
    private var shift = false
    private var control = false
    private var alt = false
    private var numberMode = false
    private var extraSymbols = false
    private var numericExtraSymbols = false
    private var clipboardMode = false
    private var translatorMode = false
    private var translationInputText = ""
    private var translationOutputLength = 0
    private var translationLastCommitted = ""
    private var translationRequestSequence = 0
    private var translationDebounce: Runnable? = null
    private var translationEditor: EditText? = null
    private var translationStatusView: TextView? = null
    private var translating = false
    private var spellRequestSequence = 0
    private val pendingSpellWords = mutableMapOf<Int, String>()
    private var clipboardManager: ClipboardManager? = null
    private var clipboardPrefs: SharedPreferences? = null
    private val keyboardPrefs by lazy { createDeviceProtectedStorageContext().getSharedPreferences("keyboard_settings", MODE_PRIVATE) }
    private val clipboardTimestamps = mutableMapOf<String, Long>()
    private var clipboardSearchQuery = ""
    private var clipboardSearchEditor: EditText? = null
    private var settingsMode = false
    private var emojiMode = false
    private var codeMode = false
    private var codeCategory = "نمادها"
    private val personalCodeSnippets = mutableListOf<PersonalCodeSnippet>()
    private var emojiCategory = "اخیر"
    private var emojiQuery = ""
    private var personalLexicon: PersonalLexicon? = null
    private var unlockReceiverRegistered = false
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_UNLOCKED) initializeUnlockedResources()
        }
    }
    private val clipboardHistory = mutableListOf<String>()
    private val pinnedClips = linkedSetOf<String>()
    private var spellSession: SpellCheckerSession? = null
    private var activeSpellWord = ""
    private var spellSuggestions = emptyList<String>()
    private var suggestionsRowDismissed = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val spellListener = object : SpellCheckerSessionListener {
        override fun onGetSuggestions(results: Array<SuggestionsInfo>) {
            if (results.isEmpty()) return
            val info = results[0]
            val requestedWord = pendingSpellWords.remove(info.sequence) ?: return
            val systemSuggestions = (0 until info.suggestionsCount).mapNotNull { info.getSuggestionAt(it) }
            val language = if (isEnglish) "en" else "fa"
            val localCorrections = SpellCorrection.suggestions(requestedWord, language)
            val learnedSuggestions = personalLexicon?.suggestions(requestedWord, language).orEmpty()
            val dismissed = keyboardPrefs.getStringSet("dismissed_spell_suggestions_$language", emptySet()).orEmpty()
            val suggestions = (localCorrections + systemSuggestions + learnedSuggestions)
                .filter { it.isNotBlank() && !it.equals(requestedWord, ignoreCase = true) }
                .filterNot { candidate -> dismissed.any { it.equals(candidate, ignoreCase = true) } }
                .distinct().take(5)
            mainHandler.post {
                if (info.sequence != spellRequestSequence || requestedWord != activeSpellWord || clipboardMode || translatorMode) return@post
                val current = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
                    .takeLastWhile { it.isLetter() }
                if (!current.equals(requestedWord, ignoreCase = true)) return@post
                spellSuggestions = suggestions
                suggestionsRowDismissed = false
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
        if (isUserUnlocked()) {
            initializeUnlockedResources()
        } else {
            val filter = IntentFilter(Intent.ACTION_USER_UNLOCKED)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(unlockReceiver, filter)
            }
            unlockReceiverRegistered = true
        }
    }

    private fun isUserUnlocked(): Boolean {
        val userManager = getSystemService(UserManager::class.java)
        return userManager?.isUserUnlocked == true
    }

    @Synchronized
    private fun initializeUnlockedResources() {
        if (!isUserUnlocked() || clipboardManager != null) return
        clipboardManager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboardPrefs = getSharedPreferences("keyboard_clipboard", MODE_PRIVATE)
        personalLexicon = PersonalLexicon(getSharedPreferences("personal_lexicon", MODE_PRIVATE))
        loadPersonalCodeSnippets()
        loadClipboard()
        clipboardManager?.addPrimaryClipChangedListener(clipboardListener)
        refreshSpellChecker()
        if (unlockReceiverRegistered) {
            try { unregisterReceiver(unlockReceiver) } catch (_: Exception) { }
            unlockReceiverRegistered = false
        }
    }

    override fun onDestroy() {
        try { clipboardManager?.removePrimaryClipChangedListener(clipboardListener) } catch (_: Exception) { }
        if (unlockReceiverRegistered) {
            try { unregisterReceiver(unlockReceiver) } catch (_: Exception) { }
            unlockReceiverRegistered = false
        }
        spellSession?.close()
        spellSession = null
        translationDebounce?.let { mainHandler.removeCallbacks(it) }
        super.onDestroy()
    }

    override fun onCreateInputView(): View = buildKeyboard()

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (isUserUnlocked() && clipboardManager == null) initializeUnlockedResources()
        if (isUserUnlocked()) loadPersonalCodeSnippets()
        shift = false
        control = false
        alt = false
        refreshSpellChecker()
    }

    private fun buildKeyboard(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setPadding(dp(4), dp(3), dp(4), 0)
            setBackgroundColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.rgb(235, 237, 240) else Color.rgb(32, 33, 36))
        }

        if (clipboardMode) return buildClipboardKeyboard(root)
        if (settingsMode) return buildSettingsPanel(root)
        if (emojiMode) return buildEmojiPanel(root)
        if (codeMode) return buildCodePanel(root)
        if (numberMode) return buildNumericKeyboard(root)
        if (translatorMode) addTranslatorPanel(root)

        // Match Gboard: predictions take over the toolbar slot; tools return when there are no predictions.
        if (spellSuggestions.isNotEmpty() && !suggestionsRowDismissed) {
            addSuggestionRow(root)
        } else {
            addToolbarRowWithSuggestionToggle(
                root,
                listOf("Clip", "Ctrl", "Undo", "Redo", "ایموجی", "کد", "ترجمه", "تنظیمات", "Shift", "Alt", "Tab", "Esc", "Home", "End", "←", "↑", "↓", "→")
            )
        }

        if (extraSymbols) {
            // Programming-symbol mode replaces the number row with three symbol rows.
            primarySymbolRows.forEach { row ->
                addWeightedKeyRow(root, row, height = 36, symbolRow = true)
            }
            addWeightedKeyRow(root, extraSymbolRow, height = 36, symbolRow = true)
        } else {
            addWeightedKeyRow(root, if (isEnglish) numberRow else listOf("۱", "۲", "۳", "۴", "۵", "۶", "۷", "۸", "۹", "۰"), height = 36, symbolRow = true)
        }

        val keyHeight = keyboardPrefs.getInt("key_height", 46).coerceIn(36, 58)
        val letterRows = if (isEnglish) listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("Shift", "z", "x", "c", "v", "b", "n", "m", "⌫")
        ) else listOf(
            listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "چ"),
            listOf("ش", "س", "ی", "ب", "ل", "ا", "ت", "ن", "م", "ک", "گ"),
            listOf("Shift", "ظ", "ط", "ز", "ر", "ذ", "د", "پ", "و", "⌫")
        )
        letterRows.forEachIndexed { index, row ->
            val displayed = row.map { if (shift && isEnglish && it.length == 1) it.uppercase() else it }
            addWeightedKeyRow(root, displayed, height = if (index == 2) keyHeight - 1 else keyHeight)
        }

        val numberLabel = if (numberMode) "ABC" else "123"
        val symbolLabel = "</>"
        addWeightedKeyRow(
            root,
            listOf(numberLabel, symbolLabel, "🌐", "Space", ".", if (isEnglish) "?" else "؟", "↵"),
            height = 48,
            bottom = true
        )

        // Keep Android's own IME navigation strip visible below the keyboard.
        root.addView(View(this), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(30)
        ))
        return root
    }

    private fun buildNumericKeyboard(root: LinearLayout): View {
        val digits = if (isEnglish) "0123456789".map { it.toString() }
            else "۰۱۲۳۴۵۶۷۸۹".map { it.toString() }
        val rows = if (!numericExtraSymbols) listOf(
            listOf(digits[7], digits[8], digits[9], "÷"),
            listOf(digits[4], digits[5], digits[6], "×"),
            listOf(digits[1], digits[2], digits[3], "−"),
            listOf("(", digits[0], ")", "+"),
            listOf("%", ".", ",", "=")
        ) else listOf(
            listOf("√", "π", "^", "±"),
            listOf("€", "$", "£", "¥"),
            listOf(":", ";", "%", "‰"),
            listOf("[", "]", "{", "}"),
            listOf("#", "*", "/", "°")
        )
        rows.forEach { row -> addWeightedKeyRow(root, row, height = 43, symbolRow = true) }
        addWeightedKeyRow(
            root,
            listOf("ABC", if (numericExtraSymbols) "#?=" else "#+=", "🌐", "Space", "⌫", "↵"),
            height = 46,
            bottom = true
        )
        root.addView(View(this), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(30)
        ))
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
                "Space" -> 4.4f
                "" -> 3.0f
                "123", "ABC", "#+=", "#?=", "</>", "🌐", ",", ".", "،", "؟" -> 0.8f
                "Ctrl", "Shift", "Alt", "Tab", "Home", "End", "Esc", "⌫" -> 1.25f
                "↵" -> 1.55f
                else -> 1f
            }
            row.addView(
                if (key.isEmpty()) View(this) else createButton(key, symbol = symbolRow, utility = false, bottom = bottom),
                LinearLayout.LayoutParams(0, dp(height), weight).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
            )
        }
        val gap = keyboardPrefs.getInt("key_gap", 2).coerceIn(0, 5)
        for (index in 0 until row.childCount) {
            (row.getChildAt(index).layoutParams as? LinearLayout.LayoutParams)?.setMargins(dp(gap), dp(gap), dp(gap), dp(gap))
        }
        root.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(height + 2 + gap * 2)
        ))
    }

    private fun addScrollableKeyRowWithPinnedDelete(
        root: LinearLayout,
        keys: List<String>,
        height: Int,
        keyWidth: Int
    ) {
        // Keep the delete key anchored to the physical right edge. Only the
        // remaining utility keys participate in horizontal scrolling.
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = false
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val scrollContent = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        keys.forEach { key ->
            scrollContent.addView(
                createButton(key, symbol = false, utility = true, bottom = false),
                LinearLayout.LayoutParams(dp(keyWidth), dp(height)).apply {
                    setMargins(dp(2), dp(1), dp(2), dp(1))
                }
            )
        }
        scroll.addView(scrollContent)
        row.addView(scroll, LinearLayout.LayoutParams(0, dp(height + 2), 1f))
        row.addView(
            createButton("⌫", symbol = false, utility = true, bottom = false),
            LinearLayout.LayoutParams(dp(keyWidth + 22), dp(height)).apply {
                setMargins(dp(1), dp(1), dp(1), dp(1))
            }
        )
        root.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(height + 3)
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
                LinearLayout.LayoutParams(dp(when (key) { "⌫" -> keyWidth + 22; "↵" -> keyWidth + 14; else -> keyWidth }), dp(height)).apply {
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
        val lightTheme = keyboardPrefs.getBoolean("light_theme", false)
        val isModifier = key in listOf("Ctrl", "Shift", "Alt", "Tab", "Home", "End", "Esc", "⌫", "↵", "🌐", "←", "↑", "↓", "→")
        return Button(this).apply {
            text = when (key) {
                "Clip" -> "📋"
                "Undo" -> "↶"
                "Redo" -> "↷"
                "ترجمه" -> "文"
                "ایموجی" -> "😊"
                "کد" -> "{}"
                "تنظیمات" -> "⚙"
                "Ctrl" -> if (control) "CTRL" else "Ctrl"
                "Shift" -> "Shift"
                "Alt" -> if (alt) "ALT" else "Alt"
                "Tab" -> "Tab"
                "Home" -> "Home"
                "End" -> "End"
                "Space" -> if (isEnglish) "English" else "فارسی"
                "," -> "،"
                else -> key
            }
            isAllCaps = false
            textSize = when {
                bottom && key == "Space" -> 14f
                utility && key == "کد" -> 14f
                utility && key in listOf("Clip", "Undo", "Redo", "ایموجی", "ترجمه", "تنظیمات") -> 21f
                utility -> 12f
                symbol && key.length > 1 -> 15f
                symbol -> 17f
                key.length > 3 -> 12f
                else -> keyboardPrefs.getInt("key_text", 19).coerceIn(14, 24).toFloat()
            }
            setTextColor(if (lightTheme) Color.rgb(35, 38, 42) else if (utility) Color.rgb(218, 220, 224) else if (bottom && key == "↵") Color.rgb(32, 33, 36) else Color.WHITE)
            setTypeface(typeface, if (utility) Typeface.NORMAL else Typeface.BOLD)
            setPadding(0, 0, 0, 0)
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            stateListAnimator = null
            background = GradientDrawable().apply {
                cornerRadius = dp(if (utility) 22 else 7).toFloat()
                setColor(
                    when {
                        utility -> Color.TRANSPARENT
                        bottom && key == "↵" -> Color.rgb(168, 199, 250)
                        lightTheme && bottom && key == "Space" -> Color.rgb(210, 214, 220)
                        lightTheme && (isModifier || bottom) -> Color.rgb(190, 196, 204)
                        lightTheme -> Color.WHITE
                        bottom && key == "Space" -> Color.rgb(60, 64, 67)
                        bottom && key in listOf("123", "ABC", "#+=", "#?=", "🌐") -> Color.rgb(80, 83, 87)
                        isModifier -> Color.rgb(95, 99, 104)
                        else -> Color.rgb(60, 64, 67)
                    }
                )
            }
            // Toolbar actions use normal click handling so horizontal swipe gestures
            // can be intercepted by the parent HorizontalScrollView.
            if (utility) {
                setOnClickListener { handleKey(key) }
            } else if (key == "⌫" || key == "Space") {
                var repeating = false
                val repeatAction = object : Runnable {
                    override fun run() {
                        if (!repeating) return
                        handleKey(key)
                        mainHandler.postDelayed(this, repeatIntervalMs(key))
                    }
                }
                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            repeating = !hasActiveSelection()
                            handleKey(key)
                            // A selected range is a single delete operation. Do not
                            // continue auto-repeat and erase text after the selection.
                            if (repeating) mainHandler.postDelayed(repeatAction, repeatStartDelayMs())
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { repeating = false; mainHandler.removeCallbacks(repeatAction); true }
                        else -> true
                    }
                }
            } else if (!isEnglish && key in setOf("ا", "ز")) {
                var longPressed = false
                val longPressAction = Runnable {
                    longPressed = true
                    handleLongPressKey(key)
                }
                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            longPressed = false
                            mainHandler.postDelayed(longPressAction, longPressTimeoutMs())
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
                // Register ordinary keys on finger-down for immediate response.
                setOnTouchListener { view, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            view.isPressed = true
                            handleKey(key)
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            view.isPressed = false
                            true
                        }
                        else -> true
                    }
                }
            }
        }
    }

    private fun touchSensitivity(): Int =
        keyboardPrefs.getInt("touch_sensitivity", 3).coerceIn(1, 5)

    private fun longPressTimeoutMs(): Long =
        listOf(650L, 575L, 500L, 425L, 350L)[touchSensitivity() - 1]

    private fun repeatStartDelayMs(): Long =
        listOf(420L, 390L, 360L, 330L, 300L)[touchSensitivity() - 1]

    private fun repeatIntervalMs(key: String): Long {
        val sensitivity = touchSensitivity() - 1
        return if (key == "⌫") listOf(70L, 60L, 50L, 42L, 35L)[sensitivity]
        else listOf(160L, 145L, 130L, 115L, 100L)[sensitivity]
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
        if (clipboardMode && clipboardSearchEditor?.hasFocus() == true && key !in setOf("Clip", "بازگشت", "تنظیمات")) {
            handleClipboardSearchKey(key)
            return
        }
        if (translatorMode && key !in setOf(
                "Clip", "Undo", "Redo", "ایموجی", "کد", "ترجمه", "تنظیمات",
                "Ctrl", "Shift", "Alt", "Esc", "🌐", "123", "ABC", "#+=", "#?=", "</>"
            )) {
            handleTranslatorInputKey(key)
            return
        }
        when (key) {
            "Undo" -> { sendShortcut(KeyEvent.KEYCODE_Z); clearOneShotModifiers() }
            "Redo" -> { sendShortcut(KeyEvent.KEYCODE_Y); clearOneShotModifiers() }
            "Clip" -> {
                closeTranslator()
                clipboardMode = true
                captureClipboard()
                setInputView(buildKeyboard())
            }
            "تنظیمات" -> { settingsMode = true; setInputView(buildKeyboard()) }
            "ایموجی" -> { emojiMode = true; emojiCategory = "اخیر"; emojiQuery = ""; setInputView(buildKeyboard()) }
            "کد" -> {
                closeTranslator()
                clipboardMode = false
                settingsMode = false
                emojiMode = false
                codeMode = true
                codeCategory = "نمادها"
                setInputView(buildKeyboard())
            }
            "ترجمه" -> {
                if (translatorMode) {
                    closeTranslator()
                    return
                }
                if (isPasswordField()) {
                    Toast.makeText(this, "ترجمه در فیلدهای رمز عبور غیرفعال است.", Toast.LENGTH_SHORT).show()
                    return
                }
                clipboardMode = false
                translatorMode = true
                translationInputText = ""
                translationOutputLength = 0
                translationLastCommitted = ""
                translationRequestSequence++
                translating = false
                spellSuggestions = emptyList()
                setInputView(buildKeyboard())
            }
            "بازگشت" -> {
                clipboardMode = false
                clipboardSearchEditor = null
                closeTranslator()
                settingsMode = false
                emojiMode = false
                codeMode = false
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
            "</>" -> {
                extraSymbols = !extraSymbols
                setInputView(buildKeyboard())
            }
            "#+=", "#?=" -> {
                numericExtraSymbols = !numericExtraSymbols
                setInputView(buildKeyboard())
            }
            "Ctrl" -> { control = !control; setInputView(buildKeyboard()) }
            "Shift" -> { shift = !shift; setInputView(buildKeyboard()) }
            "Alt" -> { alt = !alt; setInputView(buildKeyboard()) }
            "Space" -> {
                val word = if (!isPasswordField()) {
                    connection.getTextBeforeCursor(80, 0)?.toString().orEmpty()
                        .takeLastWhile { it.isLetterOrDigit() || it == '_' || it == '-' }
                } else ""
                if (!isPasswordField()) {
                    val before = connection.getTextBeforeCursor(80, 0)?.toString().orEmpty()
                    val language = if (isEnglish) "en" else "fa"
                    personalLexicon?.learn(word, language)
                    val previous = before.dropLast(word.length).trimEnd().takeLastWhile { it.isLetter() }
                    if (previous.isNotBlank()) personalLexicon?.learnNext(previous, word, language)
                    val dismissed = keyboardPrefs.getStringSet("dismissed_spell_suggestions_$language", emptySet()).orEmpty()
                    spellSuggestions = personalLexicon?.suggestionsAfter(word, language).orEmpty()
                        .filterNot { candidate -> dismissed.any { it.equals(candidate, ignoreCase = true) } }
                    activeSpellWord = ""
                }
                val personalSnippet = if (!isPasswordField()) findPersonalCodeSnippet(word) else null
                if (personalSnippet != null && word.isNotBlank()) {
                    connection.deleteSurroundingText(word.length, 0)
                    connection.commitText(personalSnippet.template + " ", 1)
                    Toast.makeText(this, "میانبر ${personalSnippet.trigger} اجرا شد", Toast.LENGTH_SHORT).show()
                    clearSpellSuggestions()
                } else {
                    connection.commitText(" ", 1)
                    if (spellSuggestions.isNotEmpty()) setInputView(buildKeyboard()) else clearSpellSuggestions()
                }
                clearOneShotModifiers()
            }
            "Tab" -> {
                if (control || alt) sendModifiedKey(KeyEvent.KEYCODE_TAB)
                else connection.commitText("    ", 1)
                clearOneShotModifiers()
            }
            "↵" -> {
                val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
                if (action == EditorInfo.IME_ACTION_SEND) connection.commitText("\n", 1)
                else sendModifiedKey(KeyEvent.KEYCODE_ENTER)
                clearOneShotModifiers()
            }
            "⌫" -> {
                // Send the platform Backspace key so the target editor applies its
                // native selection-deletion behavior (including reversed selections).
                if (hasActiveSelection()) {
                    sendCaretKey(KeyEvent.KEYCODE_DEL)
                } else if (control) {
                    deletePreviousWord()
                } else {
                    sendCaretKey(KeyEvent.KEYCODE_DEL)
                }
                requestSpellCheck()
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
                    val beforeCursor = connection.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                    val afterCursor = connection.getTextAfterCursor(1, 0)?.toString().orEmpty()
                    val closing = AutoPairing.closingFor(output)
                    when {
                        closing != null && !hasActiveSelection() &&
                            AutoPairing.shouldInsertPair(output, beforeCursor, afterCursor) -> {
                            connection.commitText(output + closing, 1)
                            sendCaretKey(KeyEvent.KEYCODE_DPAD_LEFT)
                            clearSpellSuggestions()
                        }
                        AutoPairing.isClosing(output) && afterCursor.startsWith(output) -> {
                            sendCaretKey(KeyEvent.KEYCODE_DPAD_RIGHT)
                        }
                        else -> {
                            connection.commitText(output, 1)
                            if (output.firstOrNull()?.isLetter() == true) requestSpellCheck()
                            else if (output.firstOrNull()?.isWhitespace() == true) {
                                clearSpellSuggestions()
                            }
                        }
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
        val connection = currentInputConnection ?: run { clearSpellSuggestions(); return }
        val before = connection.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        val word = before.takeLastWhile { it.isLetter() }
        if (word.length < 2) { clearSpellSuggestions(); return }
        if (word == activeSpellWord) return
        activeSpellWord = word
        val language = if (isEnglish) "en" else "fa"
        val dismissed = keyboardPrefs.getStringSet("dismissed_spell_suggestions_$language", emptySet()).orEmpty()
        spellSuggestions = (SpellCorrection.suggestions(word, language) +
            personalLexicon?.suggestions(word, language).orEmpty())
            .filterNot { candidate -> dismissed.any { it.equals(candidate, ignoreCase = true) } }
            .distinct().take(3)
        if (!clipboardMode && !translatorMode) setInputView(buildKeyboard())
        val sequence = ++spellRequestSequence
        pendingSpellWords[sequence] = word
        pendingSpellWords.keys.filter { it < sequence - 8 }.forEach { pendingSpellWords.remove(it) }
        try {
            spellSession?.getSuggestions(TextInfo(word, 0, sequence), 5)
        } catch (_: Exception) { pendingSpellWords.remove(sequence) }
    }

    private fun sendShortcut(keyCode: Int) {
        val connection = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
    }

    private fun addToolbarRowWithSuggestionToggle(root: LinearLayout, keys: List<String>) {
        // Keep a compact prediction toggle beside the scrollable tools toolbar.
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        val predictionButton = actionButton("✨") {
            if (spellSuggestions.isNotEmpty()) {
                suggestionsRowDismissed = false
                setInputView(buildKeyboard())
            } else {
                requestSpellCheck()
            }
        }.apply {
            textSize = 18f
            contentDescription = "نمایش متن پیشنهادی"
        }
        row.addView(predictionButton, LinearLayout.LayoutParams(dp(36), dp(36)).apply {
            setMargins(dp(1), dp(1), dp(3), dp(1))
        })
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = false
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        keys.forEach { key ->
            content.addView(
                createButton(key, symbol = false, utility = true, bottom = false),
                LinearLayout.LayoutParams(dp(43), dp(39)).apply {
                    setMargins(dp(1), dp(1), dp(1), dp(1))
                }
            )
        }
        scroll.addView(content)
        row.addView(scroll, LinearLayout.LayoutParams(0, dp(41), 1f))
        root.addView(row, LinearLayout.LayoutParams(-1, dp(42)))
    }

    private fun addSuggestionRow(root: LinearLayout) {
        // Keep the tools shortcut at the physical left edge, regardless of locale direction.
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
        }
        val toolsButton = actionButton("▦") {
            suggestionsRowDismissed = true
            setInputView(buildKeyboard())
        }.apply {
            textSize = 21f
            contentDescription = "نمایش نوار ابزار"
        }
        row.addView(toolsButton, LinearLayout.LayoutParams(dp(36), dp(34)).apply {
            setMargins(dp(2), dp(1), dp(4), dp(1))
        })
        spellSuggestions.take(5).forEach { suggestion ->
            val suggestionButton = actionButton(suggestion) { replaceCurrentWord(suggestion) }
            suggestionButton.setOnLongClickListener {
                val language = if (isEnglish) "en" else "fa"
                val key = "dismissed_spell_suggestions_$language"
                val dismissed = keyboardPrefs.getStringSet(key, emptySet()).orEmpty().toMutableSet()
                dismissed.add(suggestion.lowercase(Locale.ROOT))
                keyboardPrefs.edit().putStringSet(key, dismissed).apply()
                spellSuggestions = spellSuggestions.filterNot { it.equals(suggestion, ignoreCase = true) }
                setInputView(buildKeyboard())
                Toast.makeText(this, "این پیشنهاد حذف شد", Toast.LENGTH_SHORT).show()
                true
            }
            row.addView(suggestionButton, LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                setMargins(dp(2), dp(1), dp(2), dp(1))
            })
        }
        root.addView(row, LinearLayout.LayoutParams(-1, dp(36)))
    }

    private fun replaceCurrentWord(word: String) {
        val connection = currentInputConnection ?: return
        val before = connection.getTextBeforeCursor(100, 0)?.toString().orEmpty()
        val after = connection.getTextAfterCursor(100, 0)?.toString().orEmpty()

        // A suggestion can be selected even when no part of its word is before
        // the cursor (for example, suggestions learned after a previous word).
        // In that case insert it instead of silently ignoring the tap.
        val currentBefore = before.takeLastWhile { it.isLetter() }
        val currentAfter = after.takeWhile { it.isLetter() }
        val previous = before.dropLast(currentBefore.length).trimEnd().takeLastWhile { it.isLetter() }
        val deleteBefore = currentBefore.codePointCount(0, currentBefore.length)
        val deleteAfter = currentAfter.codePointCount(0, currentAfter.length)
        val insertion = if (currentBefore.isEmpty() && currentAfter.isEmpty()) {
            "$word "
        } else {
            // Reuse whitespace already following the cursor; otherwise leave
            // a separator after the replacement word.
            if (after.drop(currentAfter.length).firstOrNull()?.isWhitespace() == true) word else "$word "
        }

        connection.beginBatchEdit()
        try {
            if (deleteBefore > 0 || deleteAfter > 0) {
                connection.deleteSurroundingTextInCodePoints(deleteBefore, deleteAfter)
            }
            connection.commitText(insertion, 1)
        } finally {
            connection.endBatchEdit()
        }

        val language = if (isEnglish) "en" else "fa"
        personalLexicon?.learn(word, language)
        if (previous.isNotBlank()) personalLexicon?.learnNext(previous, word, language)
        spellSuggestions = personalLexicon?.suggestionsAfter(word, language).orEmpty()
        activeSpellWord = ""
        setInputView(buildKeyboard())
    }


    private fun emojiCategories(): LinkedHashMap<String, List<String>> = linkedMapOf(
        "اخیر" to recentEmojis(),
        "صورت" to "😀 😃 😄 😁 😆 😅 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 🥲 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🫡 🤐 🤨 😐 😑 😶 🫥 😏 😒 🙄 😬 🤥 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🥳 🥸 😎 🤓 🧐 😕 🫤 😟 🙁 ☹️ 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱".split(" "),
        "قلب" to "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 🩷 🩵 🩶 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟".split(" "),
        "دست" to "👋 🤚 🖐️ ✋ 🖖 👌 🤌 🤏 ✌️ 🤞 🫰 🤟 🤘 🤙 👈 👉 👆 🖕 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💪 🦾".split(" "),
        "حیوان" to "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐻‍❄️ 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐒 🐔 🐧 🐦 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🪱 🦋 🐌 🐞 🐜 🕷️ 🦂 🐢 🐍 🦎 🐙 🦑 🦀 🐠 🐟 🐬 🐳 🦈 🐊".split(" "),
        "غذا" to "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🫐 🍈 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥑 🍆 🥦 🥬 🥒 🌶️ 🫑 🌽 🥕 🧄 🧅 🥔 🍠 🥐 🍞 🥖 🥨 🧀 🥚 🍳 🧈 🥞 🧇 🥓 🥩 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🌯 🥗 🍝 🍜 🍣 🍱 🍛 🍚 🍙 🍘 🍥 🥮 🍦 🍧 🍨 🍩 🍪 🎂 🍰 🧁 🍫 🍬 🍭 ☕ 🧋".split(" "),
        "طبیعت" to "🌍 🌎 🌏 🌕 🌖 🌗 🌘 🌑 🌒 🌓 🌔 🌙 ⭐ 🌟 ✨ ⚡ ☄️ 💥 🔥 🌈 ☀️ 🌤️ ⛅ 🌧️ ⛈️ ❄️ ☃️ 🌊 💧 🌱 🌿 ☘️ 🍀 🌵 🌴 🌳 🌲 🌷 🌹 🥀 🌺 🌸 🌼 🌻".split(" "),
        "فعالیت" to "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🥅 🏒 🏑 🥍 🏏 🏹 🎣 🤿 🥊 🥋 🎽 🛹 🛼 🛷 ⛸️ 🥌 🎿 ⛷️ 🏂 🏋️ 🤼 🤸 ⛹️ 🤺 🏇 🧘 🏄 🏊 🚴".split(" "),
        "اشیا" to "⌚ 📱 💻 ⌨️ 🖥️ 🖨️ 🖱️ 💽 💾 💿 📷 📸 🎥 📺 📻 🎙️ 🎧 🎤 🔋 🔌 💡 🔦 🕯️ 📚 📖 ✏️ 🖊️ 📝 📌 📎 🔒 🔑 🔨 ⚙️ 🧰 🧲 💰 💳 🎁 🎈 🎉 🎊 🏆 🥇 🧸 🪄".split(" "),
        "پرچم" to "🏁 🚩 🎌 🏴 🏳️ 🏳️‍🌈 🏳️‍⚧️ 🇮🇷 🇩🇪 🇺🇸 🇬🇧 🇫🇷 🇮🇹 🇪🇸 🇹🇷 🇯🇵 🇨🇦 🇦🇪 🇸🇦 🇮🇶 🇦🇫 🇵🇰 🇮🇳 🇧🇷 🇷🇺 🇺🇦".split(" ")
    )

    private fun recentEmojis(): List<String> =
        keyboardPrefs.getString("recent_emojis", "").orEmpty().split("|").filter { it.isNotBlank() }

    private fun rememberEmoji(emoji: String) {
        val recent = (listOf(emoji) + recentEmojis().filterNot { it == emoji }).take(36)
        keyboardPrefs.edit().putString("recent_emojis", recent.joinToString("|")).apply()
    }

    private fun buildEmojiPanel(root: LinearLayout): View {
        val light = keyboardPrefs.getBoolean("light_theme", false)
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(actionButton("بازگشت") {
            emojiMode = false
            emojiQuery = ""
            setInputView(buildKeyboard())
        }, LinearLayout.LayoutParams(0, dp(34), 1f))
        heading.addView(TextView(this).apply {
            text = "ایموجی‌ها"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(if (light) Color.DKGRAY else Color.WHITE)
        }, LinearLayout.LayoutParams(0, dp(34), 3f))
        heading.addView(actionButton("⌫") {
            currentInputConnection?.deleteSurroundingTextInCodePoints(1, 0)
        }, LinearLayout.LayoutParams(0, dp(34), 1f))
        root.addView(heading)

        val search = EditText(this).apply {
            hint = "جست‌وجوی ایموجی (مثلاً قلب)"
            textSize = 13f
            setSingleLine(true)
            setTextColor(if (light) Color.DKGRAY else Color.WHITE)
            setHintTextColor(if (light) Color.GRAY else Color.LTGRAY)
            setPadding(dp(10), 0, dp(10), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(9).toFloat()
                setColor(if (light) Color.WHITE else Color.rgb(55, 58, 62))
            }
            setText(emojiQuery)
        }
        root.addView(search, LinearLayout.LayoutParams(-1, dp(40)).apply {
            setMargins(dp(3), dp(3), dp(3), dp(4))
        })

        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val categoriesScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val categories = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        emojiCategories().keys.forEach { category ->
            categories.addView(actionButton(category) {
                emojiCategory = category
                populateEmojiGrid(grid, visibleEmojis(search.text.toString()))
            }, LinearLayout.LayoutParams(-2, dp(34)).apply {
                setMargins(dp(2), dp(1), dp(2), dp(3))
            })
        }
        categoriesScroll.addView(categories)
        root.addView(categoriesScroll)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        scroll.addView(grid)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        populateEmojiGrid(grid, visibleEmojis(emojiQuery))
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                emojiQuery = s?.toString().orEmpty()
                populateEmojiGrid(grid, visibleEmojis(emojiQuery))
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        root.addView(TextView(this).apply {
            text = "برای درج، روی ایموجی بزن"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(if (light) Color.GRAY else Color.LTGRAY)
        }, LinearLayout.LayoutParams(-1, dp(20)))
        return root
    }

    private fun visibleEmojis(query: String): List<String> {
        val categories = emojiCategories()
        if (query.isBlank()) return categories[emojiCategory].orEmpty()
        val normalized = query.trim().lowercase(Locale.ROOT)
        val terms = mapOf(
            "قلب" to listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "🩷", "🩵", "💔", "💕", "💖"),
            "خنده" to listOf("😀", "😃", "😄", "😁", "😆", "😂", "🤣", "😊", "😅"),
            "غمگین" to listOf("🙁", "☹️", "😢", "😭", "😞", "😔", "🥺"),
            "عشق" to listOf("🥰", "😍", "😘", "💕", "💗", "💘", "❤️"),
            "آتش" to listOf("🔥", "❤️‍🔥"),
            "خنده دار" to listOf("😂", "🤣", "😜", "🤪", "😹")
        )
        return terms.entries.firstOrNull { normalized.contains(it.key) }?.value
            ?: categories.values.flatten().distinct()
    }

    private fun populateEmojiGrid(container: LinearLayout, emojis: List<String>) {
        container.removeAllViews()
        if (emojis.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "هنوز ایموجی‌ای استفاده نشده"
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, dp(18))
                setTextColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.GRAY else Color.LTGRAY)
            })
            return
        }
        emojis.chunked(8).forEach { rowEmojis ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            rowEmojis.forEach { emoji ->
                val button = Button(this).apply {
                    text = emoji
                    textSize = 25f
                    isAllCaps = false
                    minWidth = 0
                    minimumWidth = 0
                    minHeight = 0
                    minimumHeight = 0
                    setPadding(0, 0, 0, 0)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.WHITE else Color.rgb(48, 51, 56))
                    }
                    setOnClickListener {
                        currentInputConnection?.commitText(emoji, 1)
                        rememberEmoji(emoji)
                        emojiCategory = "اخیر"
                    }
                }
                row.addView(button, LinearLayout.LayoutParams(0, dp(43), 1f).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                })
            }
            repeat(8 - rowEmojis.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(43), 1f))
            }
            container.addView(row)
        }
    }



    private fun buildCodePanel(root: LinearLayout): View {
        val light = keyboardPrefs.getBoolean("light_theme", false)
        val heading = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        heading.addView(actionButton("بازگشت") { codeMode = false; setInputView(buildKeyboard()) }, LinearLayout.LayoutParams(0, dp(34), 1f))
        heading.addView(TextView(this).apply { text = "میانبرها و قطعه‌کدها"; textSize = 14f; gravity = Gravity.CENTER; setTextColor(if (light) Color.DKGRAY else Color.WHITE) }, LinearLayout.LayoutParams(0, dp(34), 3f))
        heading.addView(actionButton("+ افزودن") { openPersonalSnippetEditor(null) }, LinearLayout.LayoutParams(0, dp(38), 1.2f))
        root.addView(heading)
        val categoriesScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        val categoriesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        (CodeSnippets.categories + "شخصی").forEach { category ->
            categoriesRow.addView(actionButton(category) { codeCategory = category; setInputView(buildKeyboard()) }, LinearLayout.LayoutParams(-2, dp(34)).apply { setMargins(dp(2), dp(2), dp(2), dp(3)) })
        }
        categoriesScroll.addView(categoriesRow); root.addView(categoriesScroll)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(2), dp(2), dp(2), dp(2)) }
        if (codeCategory == "شخصی") {
            if (personalCodeSnippets.isEmpty()) content.addView(TextView(this).apply {
                text = "هنوز میانبر شخصی نساختی. از «+ افزودن» یک میانبر بساز."; textSize = 12f; gravity = Gravity.CENTER
                setTextColor(if (light) Color.DKGRAY else Color.LTGRAY); setPadding(dp(8), dp(18), dp(8), dp(18))
            })
            personalCodeSnippets.forEach { snippet ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                row.addView(actionButton("${snippet.title} · ${snippet.trigger} · ${snippet.preview}") {
                    currentInputConnection?.commitText(snippet.template, 1); codeMode = false; setInputView(buildKeyboard())
                }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
                row.addView(actionButton("✎") { openPersonalSnippetEditor(snippet) }, LinearLayout.LayoutParams(dp(42), dp(42)))
                row.addView(actionButton("×") { personalCodeSnippets.remove(snippet); savePersonalCodeSnippets(); setInputView(buildKeyboard()) }, LinearLayout.LayoutParams(dp(38), dp(42)))
                content.addView(row)
            }
        } else {
            val items = CodeSnippets.inCategory(codeCategory)
            if (codeCategory == "نمادها") items.chunked(4).forEach { group ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                group.forEach { snippet -> row.addView(actionButton(snippet.title) {
                    currentInputConnection?.commitText(snippet.text, 1); codeMode = false; setInputView(buildKeyboard())
                }, LinearLayout.LayoutParams(0, dp(43), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }) }
                repeat(4 - group.size) { row.addView(View(this), LinearLayout.LayoutParams(0, dp(43), 1f)) }
                content.addView(row)
            } else items.forEach { snippet ->
                content.addView(actionButton("${snippet.title} · ${snippet.preview}") {
                    currentInputConnection?.commitText(snippet.text, 1); codeMode = false; setInputView(buildKeyboard())
                }, LinearLayout.LayoutParams(-1, dp(42)).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
            }
        }
        root.addView(ScrollView(this).apply { isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER; addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(TextView(this).apply {
            text = if (codeCategory == "شخصی") "با نوشتن کلمهٔ میانبر و زدن فاصله، قالب به‌صورت خودکار جایگزین می‌شود." else "با انتخاب هر مورد، متن آن در محل تایپ درج می‌شود."
            textSize = 10f; gravity = Gravity.CENTER; setTextColor(if (light) Color.GRAY else Color.LTGRAY)
        }, LinearLayout.LayoutParams(-1, dp(22)))
        root.addView(View(this), LinearLayout.LayoutParams(-1, dp(30)))
        return root
    }

    private fun loadPersonalCodeSnippets() {
        personalCodeSnippets.clear()
        try {
            val stored = JSONArray(keyboardPrefs.getString("personal_code_snippets", "[]"))
            for (i in 0 until stored.length()) {
                val item = stored.optJSONObject(i) ?: continue
                val trigger = item.optString("trigger").trim()
                val title = item.optString("title").trim()
                val template = item.optString("template")
                if (trigger.matches(Regex("[A-Za-z_][A-Za-z0-9_]{0,23}")) && title.isNotBlank() && template.isNotBlank())
                    personalCodeSnippets.add(PersonalCodeSnippet(title, trigger, template))
            }
        } catch (_: Exception) { }
    }

    private fun savePersonalCodeSnippets() {
        val array = JSONArray()
        personalCodeSnippets.forEach { item -> array.put(JSONObject().put("title", item.title).put("trigger", item.trigger).put("template", item.template)) }
        keyboardPrefs.edit().putString("personal_code_snippets", array.toString()).apply()
    }

    private fun findPersonalCodeSnippet(trigger: String): PersonalCodeSnippet? =
        personalCodeSnippets.firstOrNull { it.trigger.equals(trigger, ignoreCase = true) }

    private fun openPersonalSnippetEditor(existing: PersonalCodeSnippet?) {
        codeCategory = "شخصی"
        val intent = Intent(this, PersonalSnippetActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            existing?.let {
                putExtra(PersonalSnippetActivity.EXTRA_TITLE, it.title)
                putExtra(PersonalSnippetActivity.EXTRA_TRIGGER, it.trigger)
                putExtra(PersonalSnippetActivity.EXTRA_TEMPLATE, it.template)
                putExtra(PersonalSnippetActivity.EXTRA_ORIGINAL_TRIGGER, it.trigger)
            }
        }
        try {
            startActivity(intent)
        } catch (error: Exception) {
            Toast.makeText(this, "باز کردن فرم میانبر ممکن نشد: ${error.localizedMessage ?: "خطای نامشخص"}", Toast.LENGTH_LONG).show()
        }
    }


    private fun buildSettingsPanel(root: LinearLayout): View {
        val heading = TextView(this).apply {
            text = "تنظیمات کیبورد"; textSize = 17f; gravity = Gravity.CENTER
            setTextColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.DKGRAY else Color.WHITE); setPadding(0, dp(6), 0, dp(8))
        }
        root.addView(heading, LinearLayout.LayoutParams(-1, dp(38)))
        addSettingSeekBar(root, "ارتفاع کلیدها", "key_height", 36, 58, 46)
        addSettingSeekBar(root, "فاصله کلیدها", "key_gap", 0, 5, 2)
        addSettingSeekBar(root, "حساسیت لمس (۱ کم · ۵ زیاد)", "touch_sensitivity", 1, 5, 3)
        val touchHint = TextView(this).apply {
            text = "ثبت کلید فوری است؛ این گزینه سرعت نگه‌داشتن و تکرار کلیدها را تنظیم می‌کند."
            setTextColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.DKGRAY else Color.LTGRAY)
            textSize = 10f
            gravity = Gravity.CENTER
        }
        root.addView(touchHint, LinearLayout.LayoutParams(-1, dp(30)))
        addSettingSeekBar(root, "اندازه نوشته کلیدها", "key_text", 14, 24, 19)
        val themeButton = actionButton(if (keyboardPrefs.getBoolean("light_theme", false)) "تم تیره" else "تم روشن") {
            keyboardPrefs.edit().putBoolean("light_theme", !keyboardPrefs.getBoolean("light_theme", false)).apply()
            setInputView(buildKeyboard())
        }
        root.addView(themeButton, LinearLayout.LayoutParams(-1, dp(38)).apply { setMargins(dp(5), dp(3), dp(5), dp(3)) })
        val expiry = keyboardPrefs.getInt("clipboard_expiry_days", 30)
        root.addView(TextView(this).apply {
            text = "پاک‌سازی خودکار کلیپ‌بورد: ${if (expiry == 0) "خاموش" else "$expiry روز"}"
            setTextColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.DKGRAY else Color.LTGRAY); textSize = 12f; gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(28)))
        val expiryRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf(0 to "خاموش", 7 to "۷ روز", 30 to "۳۰ روز", 90 to "۹۰ روز").forEach { (days, label) ->
            expiryRow.addView(actionButton(label) {
                keyboardPrefs.edit().putInt("clipboard_expiry_days", days).apply()
                purgeExpiredClipboard(); setInputView(buildKeyboard())
            }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
        root.addView(expiryRow)
        root.addView(actionButton("بازگشت به کیبورد") { settingsMode = false; setInputView(buildKeyboard()) },
            LinearLayout.LayoutParams(-1, dp(40)).apply { setMargins(dp(5), dp(6), dp(5), dp(3)) })
        root.addView(View(this), LinearLayout.LayoutParams(-1, dp(24)))
        return root
    }

    private fun addSettingSeekBar(root: LinearLayout, label: String, key: String, min: Int, max: Int, default: Int) {
        val value = keyboardPrefs.getInt(key, default).coerceIn(min, max)
        val line = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(2), dp(8), dp(2)) }
        val caption = TextView(this).apply { text = "$label: $value"; setTextColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.DKGRAY else Color.WHITE); textSize = 12f }
        val seek = SeekBar(this).apply {
            this.max = max - min; progress = value - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val selected = min + progress
                    caption.text = "$label: $selected"
                    if (fromUser) keyboardPrefs.edit().putInt(key, selected).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) { setInputView(buildKeyboard()) }
            })
        }
        line.addView(caption); line.addView(seek)
        root.addView(line, LinearLayout.LayoutParams(-1, dp(58)))
    }

    private fun purgeExpiredClipboard() {
        val days = keyboardPrefs.getInt("clipboard_expiry_days", 30)
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L
        val expired = clipboardHistory.filter { it !in pinnedClips && (clipboardTimestamps[it] ?: 0L) < cutoff }
        clipboardHistory.removeAll(expired.toSet())
        expired.forEach { clipboardTimestamps.remove(it) }
        persistClipboard()
    }

    private fun addTranslatorPanel(root: LinearLayout) {
        val light = keyboardPrefs.getBoolean("light_theme", false)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(4), dp(7), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(9).toFloat()
                setColor(if (light) Color.rgb(224, 229, 236) else Color.rgb(34, 40, 50))
            }
        }
        panel.addView(TextView(this).apply {
            text = "ترجمه زنده فارسی ↔ انگلیسی"
            setTextColor(if (light) Color.DKGRAY else Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(25)))

        val editor = EditText(this).apply {
            hint = "اینجا فارسی یا انگلیسی بنویس…"
            textSize = 15f
            minLines = 2
            maxLines = 3
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setTextColor(if (light) Color.DKGRAY else Color.WHITE)
            setHintTextColor(if (light) Color.GRAY else Color.LTGRAY)
            setPadding(dp(9), dp(6), dp(9), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(if (light) Color.WHITE else Color.rgb(47, 56, 70))
            }
            showSoftInputOnFocus = false
            isFocusable = true
            isFocusableInTouchMode = true
            setText(translationInputText)
            setSelection(text?.length ?: 0)
        }
        translationEditor = editor
        editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                translationInputText = s?.toString().orEmpty()
                scheduleLiveTranslation(translationInputText)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        panel.addView(editor, LinearLayout.LayoutParams(-1, dp(66)).apply {
            setMargins(0, dp(3), 0, dp(3))
        })
        translationStatusView = TextView(this).apply {
            text = if (translationInputText.isBlank()) "با تایپ، ترجمه خودکار در محل اصلی نوشته می‌شود." else "در حال آماده‌سازی ترجمه…"
            setTextColor(if (light) Color.DKGRAY else Color.rgb(185, 195, 210))
            textSize = 10f
            gravity = Gravity.CENTER
        }
        panel.addView(translationStatusView, LinearLayout.LayoutParams(-1, dp(22)))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        actions.addView(actionButton("پاک‌کردن") {
            editor.setText("")
            editor.requestFocus()
        }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        actions.addView(actionButton("بستن") {
            closeTranslator()
            setInputView(buildKeyboard())
        }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        panel.addView(actions)
        root.addView(panel, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, dp(2), 0, dp(3))
        })
    }

    private fun handleTranslatorInputKey(key: String) {
        val editor = translationEditor ?: return
        val editable = editor.text ?: return
        var start = editor.selectionStart.coerceAtLeast(0)
        var end = editor.selectionEnd.coerceAtLeast(0)
        if (start > end) { val swap = start; start = end; end = swap }
        var cursor = start
        when (key) {
            "Space" -> { editable.replace(start, end, " "); cursor = start + 1 }
            "Tab" -> { editable.replace(start, end, "    "); cursor = start + 4 }
            "↵" -> { editable.replace(start, end, "\n"); cursor = start + 1 }
            "⌫" -> {
                if (start != end) editable.delete(start, end)
                else if (start > 0) {
                    val previous = Character.offsetByCodePoints(editable, start, -1)
                    editable.delete(previous, start)
                    cursor = previous
                }
            }
            "←" -> cursor = (start - 1).coerceAtLeast(0)
            "→" -> cursor = (end + 1).coerceAtMost(editable.length)
            "Home" -> cursor = editable.toString().lastIndexOf('\n', (start - 1).coerceAtLeast(0)).let { it + 1 }
            "End" -> cursor = editable.indexOf('\n', end).let { if (it < 0) editable.length else it }
            "↑", "↓", "Esc" -> Unit
            else -> {
                val output = if (shift) {
                    shiftedSymbols[key] ?: if (isEnglish) key.uppercase() else key
                } else key
                editable.replace(start, end, output)
                cursor = start + output.length
            }
        }
        editor.setSelection(cursor.coerceIn(0, editable.length))
        clearOneShotModifiers()
    }

    private fun closeTranslator() {
        translationDebounce?.let { mainHandler.removeCallbacks(it) }
        translationDebounce = null
        translationRequestSequence++
        translating = false
        translatorMode = false
        translationEditor = null
        translationStatusView = null
    }

    private fun scheduleLiveTranslation(source: String) {
        translationDebounce?.let { mainHandler.removeCallbacks(it) }
        val requestId = ++translationRequestSequence
        if (source.isBlank()) {
            translating = false
            val previous = translationLastCommitted
            if (previous.isNotBlank()) {
                val connection = currentInputConnection
                val before = try { connection?.getTextBeforeCursor(previous.length, 0)?.toString() } catch (_: Exception) { null }
                if (before == previous) {
                    connection?.beginBatchEdit()
                    try { connection?.deleteSurroundingText(previous.length, 0) } finally { connection?.endBatchEdit() }
                    translationOutputLength = 0
                    translationLastCommitted = ""
                }
            }
            translationStatusView?.text = "متن پاک شد."
            return
        }
        translationStatusView?.text = "در حال تایپ… ترجمه پس از مکث کوتاه انجام می‌شود."
        val task = Runnable {
            if (translatorMode && requestId == translationRequestSequence) translateOnline(source, requestId)
        }
        translationDebounce = task
        mainHandler.postDelayed(task, 750L)
    }

    private fun translateOnline(source: String, requestId: Int) {
        if (source.isBlank()) return
        translating = true
        translationStatusView?.text = "در حال ترجمه…"
        val targetLanguage = translationTargetLanguage(source)
        Thread {
            var translated = ""
            var error = ""
            var connection: HttpURLConnection? = null
            try {
                val query = URLEncoder.encode(source, "UTF-8")
                val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLanguage&dt=t&q=$query")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"; connectTimeout = 10000; readTimeout = 12000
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
                if (!translatorMode || requestId != translationRequestSequence) return@post
                translating = false
                if (translated.isNotBlank()) {
                    val input = currentInputConnection
                    val previous = translationLastCommitted
                    val before = try {
                        if (previous.isBlank()) "" else input?.getTextBeforeCursor(previous.length, 0)?.toString()
                    } catch (_: Exception) { null }
                    if (previous.isNotBlank() && before != previous) {
                        translationStatusView?.text = "محل تایپ تغییر کرده؛ برای جلوگیری از حذف متن، ترجمه درج نشد."
                        return@post
                    }
                    input?.beginBatchEdit()
                    try {
                        if (previous.isNotBlank()) input?.deleteSurroundingText(previous.length, 0)
                        input?.commitText(translated, 1)
                        translationLastCommitted = translated
                        translationOutputLength = translated.length
                        translationStatusView?.text = "ترجمه زنده درج شد ✓"
                    } finally {
                        input?.endBatchEdit()
                    }
                } else {
                    translationStatusView?.text = "خطا در ترجمه: $error"
                }
            }
        }.start()
    }

    private fun buildClipboardKeyboard(root: LinearLayout): View {
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(actionButton("بازگشت", { clipboardMode = false; clipboardSearchEditor = null; setInputView(buildKeyboard()) }),
            LinearLayout.LayoutParams(0, dp(40), 1f))
        header.addView(actionButton("پاک‌کردن تاریخچه", {
            clipboardHistory.removeAll { it !in pinnedClips }
            persistClipboard()
            setInputView(buildKeyboard())
        }), LinearLayout.LayoutParams(0, dp(40), 2f))
        header.addView(actionButton("تنظیمات", { clipboardMode = false; settingsMode = true; setInputView(buildKeyboard()) }),
            LinearLayout.LayoutParams(0, dp(40), 1f))
        root.addView(header)
        val search = EditText(this).apply {
            hint = "جستجو در کلیپ‌بورد"; textSize = 13f; setSingleLine(true)
            setTextColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.DKGRAY else Color.WHITE); setHintTextColor(Color.GRAY)
            setPadding(dp(10), 0, dp(10), 0)
            background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(Color.rgb(55, 60, 68)) }
            setText(clipboardSearchQuery)
        }
        clipboardSearchEditor = search
        search.showSoftInputOnFocus = false
        search.isFocusableInTouchMode = true
        root.addView(search, LinearLayout.LayoutParams(-1, dp(40)).apply { setMargins(dp(4), dp(3), dp(4), dp(4)) })
        search.requestFocus()
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun renderClipboard(query: String) {
            content.removeAllViews()
            val matches: (String) -> Boolean = { it.contains(query, ignoreCase = true) }
            addClipboardSection(content, "تاریخچه کپی", clipboardHistory.filter { it !in pinnedClips && matches(it) })
            addClipboardSection(content, "موارد پین‌شده", pinnedClips.filter(matches))
        }
        renderClipboard(clipboardSearchQuery)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { clipboardSearchQuery = s?.toString().orEmpty(); renderClipboard(clipboardSearchQuery) }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        addWeightedKeyRow(root, if (isEnglish) numberRow else listOf("۱","۲","۳","۴","۵","۶","۷","۸","۹","۰"), height = 29, symbolRow = true)
        val rows = if (isEnglish) listOf(listOf("q","w","e","r","t","y","u","i","o","p"),listOf("a","s","d","f","g","h","j","k","l"),listOf("Shift","z","x","c","v","b","n","m","⌫")) else listOf(listOf("ض","ص","ث","ق","ف","غ","ع","ه","خ","ح","ج","چ"),listOf("ش","س","ی","ب","ل","ا","ت","ن","م","ک","گ"),listOf("Shift","ظ","ط","ز","ر","ذ","د","پ","و","⌫"))
        rows.forEach { addWeightedKeyRow(root, it, height = 30) }
        addWeightedKeyRow(root, listOf(if (numberMode) "ABC" else "123", "🌐", "Space", "⌫", "↵"), height = 36, bottom = true)
        return root
    }

    private fun handleClipboardSearchKey(key: String) {
        val editor = clipboardSearchEditor ?: return
        val editable = editor.text ?: return
        var start = editor.selectionStart.coerceAtLeast(0)
        var end = editor.selectionEnd.coerceAtLeast(0)
        if (start > end) { val swap = start; start = end; end = swap }
        when (key) {
            "🌐" -> { isEnglish = !isEnglish; refreshSpellChecker(); setInputView(buildKeyboard()); return }
            "123", "ABC" -> { numberMode = !numberMode; setInputView(buildKeyboard()); return }
            "Shift" -> { shift = !shift; return }
            "Space" -> editable.replace(start, end, " ")
            "⌫" -> { if (start != end) editable.delete(start, end) else if (start > 0) { val p = Character.offsetByCodePoints(editable, start, -1); editable.delete(p, start); start = p } }
            "↵" -> editor.clearFocus()
            "Home" -> start = 0
            "End" -> start = editable.length
            "←" -> start = (start - 1).coerceAtLeast(0)
            "→" -> start = (end + 1).coerceAtMost(editable.length)
            else -> { val output = if (shift) shiftedSymbols[key] ?: if (isEnglish) key.uppercase() else key else key; editable.replace(start, end, output); start += output.length }
        }
        editor.setSelection(start.coerceIn(0, editable.length))
        if (shift) shift = false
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
            setTextColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.rgb(35, 38, 42) else Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(dp(2), 0, dp(2), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(7).toFloat()
                setColor(if (keyboardPrefs.getBoolean("light_theme", false)) Color.rgb(215, 220, 228) else Color.rgb(55, 66, 83))
            }
            setOnClickListener { action() }
        }

    private fun captureClipboard() {
        if (!isUserUnlocked() || isPasswordField()) return
        val manager = clipboardManager ?: return
        try {
            val clip = manager.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(this)?.toString()?.trimEnd().orEmpty()
            if (text.isBlank()) return
            clipboardHistory.remove(text)
            clipboardHistory.add(0, text)
            clipboardTimestamps[text] = System.currentTimeMillis()
            purgeExpiredClipboard()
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
        val prefs = clipboardPrefs ?: return
        try {
            val history = JSONArray(prefs.getString("history", "[]"))
            for (i in 0 until history.length()) history.optString(i).takeIf { it.isNotBlank() }?.let { clipboardHistory.add(it) }
            pinnedClips.addAll(prefs.getStringSet("pinned", emptySet()).orEmpty())
            val timestamps = JSONObject(prefs.getString("timestamps", "{}"))
            clipboardHistory.forEach { item -> clipboardTimestamps[item] = timestamps.optLong(item, System.currentTimeMillis()) }
            purgeExpiredClipboard()
        } catch (_: JSONException) { }
    }

    private fun persistClipboard() {
        val prefs = clipboardPrefs ?: return
        val array = JSONArray()
        clipboardHistory.forEach { array.put(it) }
        val timestamps = JSONObject()
        clipboardTimestamps.forEach { (item, time) -> timestamps.put(item, time) }
        prefs.edit()
            .putString("history", array.toString())
            .putString("timestamps", timestamps.toString())
            .putStringSet("pinned", pinnedClips.toSet())
            .apply()
    }

    private fun hasActiveSelection(): Boolean {
        if (translatorMode) {
            val editor = translationEditor ?: return false
            return editor.selectionStart >= 0 && editor.selectionEnd >= 0 &&
                editor.selectionStart != editor.selectionEnd
        }
        val connection = currentInputConnection ?: return false
        val extracted = try {
            connection.getExtractedText(ExtractedTextRequest(), 0)
        } catch (_: Exception) {
            null
        }
        if (extracted != null && extracted.selectionStart >= 0 && extracted.selectionEnd >= 0) {
            return extracted.selectionStart != extracted.selectionEnd
        }
        return try { !connection.getSelectedText(0).isNullOrEmpty() } catch (_: Exception) { false }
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
        spellRequestSequence++
        spellSuggestions = emptyList()
        activeSpellWord = ""
        pendingSpellWords.clear()
        if (hadSuggestions && !clipboardMode && !translatorMode) setInputView(buildKeyboard())
    }

    private fun clearOneShotModifiers() {
        val changed = shift || control || alt
        shift = false
        control = false
        alt = false
        if (changed) setInputView(buildKeyboard())
    }
}