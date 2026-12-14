package ir.behnamghafari.developerkeyboard

import java.util.Locale

/**
 * Small offline-first correction layer for common Persian and English typos.
 * It never reads editor contents or performs network requests; callers pass only
 * the current word and receive candidate replacements.
 */
object SpellCorrection {
    private val persianCorrections = mapOf(
        "امرز" to "امروز",
        "امرزو" to "امروز",
        "امروزز" to "امروز",
        "میخام" to "می‌خوام",
        "میخوام" to "می‌خوام",
        "میخواهم" to "می‌خواهم",
        "نمیدونم" to "نمی‌دونم",
        "نمیدانم" to "نمی‌دانم",
        "میتونم" to "می‌تونم",
        "میتونی" to "می‌تونی",
        "میتوانم" to "می‌توانم",
        "میتوانی" to "می‌توانی",
        "میشود" to "می‌شود",
        "میشه" to "می‌شه",
        "نمیشه" to "نمی‌شه",
        "راجب" to "راجع",
        "مسعله" to "مسئله",
        "مساله" to "مسئله",
        "تاثیر" to "تأثیر",
        "تاسف" to "تأسف",
        "لطفا" to "لطفاً",
        "حتما" to "حتماً",
        "واقعا" to "واقعاً",
        "اصلا" to "اصلاً",
        "مثلا" to "مثلاً",
        "احتمالا" to "احتمالاً",
        "قطعا" to "قطعاً",
        "ظاهرا" to "ظاهراً",
        "عملا" to "عملاً",
        "انشالله" to "ان‌شاءالله",
        "بهرحال" to "به‌هرحال",
        "اینطوری" to "این‌طوری",
        "اونطوری" to "اون‌طوری",
        "میباشد" to "می‌باشد",
        "میخواستم" to "می‌خواستم",
        "نمیخواهم" to "نمی‌خواهم",
        "نمیخوام" to "نمی‌خوام"
    )

    private val persianWords = """
        امروز دیروز فردا اکنون الان بعد قبل همیشه هرگز شاید حتماً لطفاً واقعاً اصلاً مثلاً
        سلام خداحافظ ممنون متشکرم سپاس خواهش بله خیر آره نه من تو شما ایشان ما آنها این آن
        خانه مدرسه دانشگاه کتاب دفتر گوشی تلفن رایانه کامپیوتر برنامه برنامه‌نویس برنامه‌نویسی
        اندروید ویندوز لینوکس اینترنت شبکه داده اطلاعات فایل پوشه تصویر عکس فیلم موسیقی صدا
        متن نوشته کلمه جمله زبان فارسی انگلیسی ترجمه مترجم فرهنگ لغت املا املایی اصلاح درست
        غلط پیشنهاد هوشمند کیبورد صفحه کلید دکمه تنظیمات ابزار کاربردی سریع ساده زیبا بهتر
        عالی خوب بد بزرگ کوچک جدید قدیمی مهم لازم ممکن ناممکن درستکار اشتباه مسئله مشکل پاسخ
        سوال پرسش جواب نتیجه دلیل علت مثال نمونه روش راهکار پروژه نسخه تست آزمایش ساخت انتشار
        توسعه تغییر ویژگی قابلیت کاربر دستگاه گوشی موبایل تبلت سیستم عامل حافظه فضای ذخیره
        امنیت حریم خصوصی رمز عبور حساب کاربری ورود خروج باز بسته روشن خاموش فعال غیرفعال
        می‌خواهم می‌خواستم می‌توانم می‌توانی می‌تواند می‌توانیم می‌توانید می‌توانند می‌شود
        نمی‌شود نمی‌دانم نمی‌خواهم نمی‌توانم می‌خوام نمی‌خوام می‌دونم می‌تونی می‌تونم
        هستم هستی هست هستند بودم بودی بودند باشد باشند شده انجام انجام‌دادن کردن کردنش
        رفت آمد دید گفت نوشت خواند ساخت ساختن گرفتن دادن گذاشت برداشت استفاده استفاده‌کردن
        دوست علاقه دارم داری دارد داریم دارید دارند خواهم خواهی خواهد خواهیم خواهید خواهند
        برای درباره راجع مورد نسبت کنار داخل بیرون بالا پایین جلو عقب بین روی زیر بدون همراه
        زیرا چون اما اگر پس بنابراین همچنین البته تقریباً مخصوصاً جداگانه همزمان خودکار دستی
        آفلاین آنلاین محلی سرور ارسال دریافت اتصال ارتباط قطع وصل دانلود بارگذاری ذخیره حذف
        اضافه ویرایش انتخاب جستجو پیدا نمایش مخفی نگهداری پشتیبان بازیابی
    """.trimIndent().split(Regex("\\s+")).toSet()

    private val englishCorrections = mapOf(
        "teh" to "the",
        "adn" to "and",
        " recieve" to "receive",
        "recieve" to "receive",
        "seperate" to "separate",
        "definately" to "definitely",
        "occured" to "occurred",
        "untill" to "until",
        "becuase" to "because",
        "thier" to "their",
        "freind" to "friend",
        "wierd" to "weird",
        "acheive" to "achieve",
        "adress" to "address",
        "langauge" to "language",
        " goverment" to "government",
        "enviroment" to "environment",
        "beleive" to "believe",
        "begining" to "beginning",
        "writting" to "writing",
        "alot" to "a lot"
    )

    private val englishWords = """
        the and for with from this that have will your you are was were they them their there
        then than when where what which who how why not but can could should would about after
        before because between through thought though people person friend family today tomorrow
        yesterday hello thanks thank please welcome good great better best small large simple
        quick fast slow write writing read reading word words sentence language english persian
        keyboard android application app program programmer programming code function class object
        variable value string number boolean list map file folder image photo video music sound
        text note notes settings option feature button screen display input output search find
        create update delete save load build test testing release version project source privacy
        security password account device system memory storage network internet online offline
        correct correction spelling spell checker suggestion dictionary example sample result
        error problem solution answer question reason method process user developer application
        beautiful useful important different available possible impossible always never sometimes
        maybe certainly really absolutely separate definitely receive believe achieve address
        environment government occurred until beginning writing computer software hardware
    """.trimIndent().split(Regex("\\s+")).toSet()

    fun suggestions(rawWord: String, language: String, limit: Int = 3): List<String> {
        if (limit <= 0 || rawWord.length !in 3..40) return emptyList()
        val normalized = normalize(rawWord)
        val corrections = if (language == "fa") persianCorrections else englishCorrections
        val direct = corrections[normalized]
        if (direct != null) return listOf(preserveCase(rawWord, direct)).take(limit)

        val dictionary = when (language) {
            "fa" -> persianWords
            "en" -> englishWords
            else -> emptySet()
        }
        if (dictionary.isEmpty() || normalized in dictionary) return emptyList()
        val maxDistance = if (normalized.length >= 7) 2 else 1
        return dictionary.asSequence()
            .map { candidate -> candidate to damerauLevenshtein(normalized, normalize(candidate)) }
            .filter { it.second in 1..maxDistance }
            .sortedWith(compareBy<Pair<String, Int>> { it.second }.thenBy { it.first })
            .take(limit)
            .map { preserveCase(rawWord, it.first) }
            .toList()
    }

    internal fun normalize(word: String): String = word
        .lowercase(Locale.ROOT)
        .replace('ي', 'ی')
        .replace('ك', 'ک')
        .replace("ـ", "")
        .replace("\u200c", "")

    private fun preserveCase(original: String, replacement: String): String {
        if (original.firstOrNull()?.isUpperCase() == true) {
            return replacement.replaceFirstChar { it.uppercase(Locale.ROOT) }
        }
        return replacement
    }

    /** Optimal-string-alignment distance: one adjacent transposition costs one edit. */
    internal fun damerauLevenshtein(left: String, right: String): Int {
        if (left == right) return 0
        if (left.isEmpty()) return right.length
        if (right.isEmpty()) return left.length
        val matrix = Array(left.length + 1) { IntArray(right.length + 1) }
        for (i in 0..left.length) matrix[i][0] = i
        for (j in 0..right.length) matrix[0][j] = j
        for (i in 1..left.length) {
            for (j in 1..right.length) {
                val cost = if (left[i - 1] == right[j - 1]) 0 else 1
                matrix[i][j] = minOf(
                    matrix[i - 1][j] + 1,
                    matrix[i][j - 1] + 1,
                    matrix[i - 1][j - 1] + cost
                )
                if (i > 1 && j > 1 && left[i - 1] == right[j - 2] && left[i - 2] == right[j - 1]) {
                    matrix[i][j] = minOf(matrix[i][j], matrix[i - 2][j - 2] + 1)
                }
            }
        }
        return matrix[left.length][right.length]
    }
}
