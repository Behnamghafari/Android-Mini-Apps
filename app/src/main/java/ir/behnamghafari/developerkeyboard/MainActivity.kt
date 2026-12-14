package ir.behnamghafari.developerkeyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
        }
        content.addView(TextView(this).apply {
            text = "کیبورد برنامه‌نویس\nفارسی و English؛ مناسب نوشتن و کدنویسی"
            textSize = 21f
            setPadding(0, 0, 0, 20)
        })
        content.addView(TextView(this).apply {
            text = "برای شروع، کیبورد را در تنظیمات فعال کن و سپس آن را از فهرست کیبوردها انتخاب کن.\n\n" +
                "کلیپ‌بورد و موارد سنجاق‌شده روی همین دستگاه ذخیره می‌شوند. ترجمه فقط با انتخاب دکمه ترجمه و ارسال متن به سرویس آنلاین Google انجام می‌شود."
            textSize = 14f
            setPadding(0, 0, 0, 18)
        })
        content.addView(Button(this).apply {
            text = "۱. فعال‌سازی کیبورد"
            setOnClickListener { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        })
        content.addView(Button(this).apply {
            text = "۲. انتخاب کیبورد"
            setOnClickListener {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            }
        })
        setContentView(content)
    }
}
