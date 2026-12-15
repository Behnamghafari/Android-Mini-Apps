package ir.behnamghafari.developerkeyboard

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

class PersonalSnippetActivity : Activity() {
    companion object {
        const val EXTRA_TITLE = "snippet_title"
        const val EXTRA_TRIGGER = "snippet_trigger"
        const val EXTRA_TEMPLATE = "snippet_template"
        const val EXTRA_ORIGINAL_TRIGGER = "snippet_original_trigger"
    }

    private val prefs by lazy {
        createDeviceProtectedStorageContext().getSharedPreferences("keyboard_settings", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            setBackgroundColor(0xFFF2F4F7.toInt())
        }
        page.addView(TextView(this).apply {
            text = if (intent.hasExtra(EXTRA_ORIGINAL_TRIGGER)) "ویرایش میانبر شخصی" else "ساخت میانبر شخصی"
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(0xFF202124.toInt())
            setPadding(0, 0, 0, dp(14))
        }, LinearLayout.LayoutParams(-1, dp(52)))

        val title = field("نام میانبر؛ مثلاً تابع Kotlin", intent.getStringExtra(EXTRA_TITLE).orEmpty(), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val trigger = field("کلمه میانبر؛ مثلاً myfun", intent.getStringExtra(EXTRA_TRIGGER).orEmpty(), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val template = field("قالب کد؛ می‌توانی چندخطی بنویسی", intent.getStringExtra(EXTRA_TEMPLATE).orEmpty(), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply {
            minLines = 6
            maxLines = 12
            gravity = Gravity.TOP or Gravity.START
        }
        page.addView(label("نام نمایشی"))
        page.addView(title)
        page.addView(label("میانبر (فقط انگلیسی)"))
        page.addView(trigger)
        page.addView(label("متن یا قالب کد"))
        page.addView(template, LinearLayout.LayoutParams(-1, dp(170)).apply { setMargins(0, dp(4), 0, dp(8)) })

        page.addView(TextView(this).apply {
            text = "با نوشتن کلمهٔ میانبر و زدن فاصله، قالب به‌صورت خودکار جایگزین می‌شود."
            textSize = 12f
            setTextColor(0xFF5F6368.toInt())
            setPadding(0, dp(5), 0, dp(12))
        })

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text = "انصراف"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        actions.addView(Button(this).apply {
            text = "ذخیره"
            setOnClickListener { saveSnippet(title, trigger, template) }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        page.addView(actions)

        val scroll = ScrollView(this).apply { addView(page) }
        setContentView(scroll)
    }

    private fun field(hintText: String, value: String, type: Int) = EditText(this).apply {
        hint = hintText
        setText(value)
        inputType = type
        textSize = 15f
        setTextColor(0xFF202124.toInt())
        setHintTextColor(0xFF777777.toInt())
        setPadding(dp(12), dp(9), dp(12), dp(9))
        background = getDrawable(android.R.drawable.edit_text)
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 13f
        setTextColor(0xFF3C4043.toInt())
        setPadding(0, dp(8), 0, dp(2))
    }

    private fun saveSnippet(titleInput: EditText, triggerInput: EditText, templateInput: EditText) {
        val title = titleInput.text.toString().trim()
        val trigger = triggerInput.text.toString().trim()
        val template = templateInput.text.toString()
        val original = intent.getStringExtra(EXTRA_ORIGINAL_TRIGGER).orEmpty()
        when {
            title.isBlank() -> titleInput.error = "نام را وارد کن"
            !trigger.matches(Regex("[A-Za-z_][A-Za-z0-9_]{0,23}")) ->
                triggerInput.error = "فقط حروف انگلیسی، عدد و _؛ حداکثر ۲۴ نویسه"
            template.isBlank() -> templateInput.error = "قالب کد را وارد کن"
            else -> {
                val snippets = try {
                    JSONArray(prefs.getString("personal_code_snippets", "[]"))
                } catch (_: Exception) {
                    JSONArray()
                }
                for (i in 0 until snippets.length()) {
                    val item = snippets.optJSONObject(i) ?: continue
                    val savedTrigger = item.optString("trigger")
                    if (!savedTrigger.equals(original, true) && savedTrigger.equals(trigger, true)) {
                        triggerInput.error = "این میانبر قبلاً ثبت شده"
                        return
                    }
                }
                val updated = JSONArray()
                for (i in 0 until snippets.length()) {
                    val item = snippets.optJSONObject(i) ?: continue
                    if (original.isNotBlank() && item.optString("trigger").equals(original, true)) continue
                    updated.put(item)
                }
                updated.put(JSONObject().put("title", title).put("trigger", trigger).put("template", template))
                prefs.edit().putString("personal_code_snippets", updated.toString()).apply()
                Toast.makeText(this, "میانبر ذخیره شد", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
