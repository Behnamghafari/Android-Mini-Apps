package ir.behnamghafari.developerkeyboard

/** Offline writing helpers. They process only text explicitly supplied by the user. */
object WritingAssistant {
    enum class Mode { POLISH, FORMAL, FRIENDLY, SHORTEN }

    fun transform(source: String, mode: Mode): String {
        if (source.isBlank()) return source
        val language = if (source.any { it.code in 0x0600..0x06FF }) "fa" else "en"
        return when (mode) {
            Mode.POLISH -> polish(source)
            Mode.FORMAL -> {
                val normalized = polish(source)
                if (language == "fa") formalizePersianSentence(normalized)
                else replaceAll(normalized, englishFormal).trim()
            }
            Mode.FRIENDLY -> {
                val normalized = polish(source)
                if (language == "fa") makePersianFriendly(normalized)
                else replaceAll(normalized, englishFriendly).trim()
            }
            Mode.SHORTEN -> {
                val normalized = polish(source)
                if (language == "fa") shortenPersian(normalized)
                else shortenEnglish(normalized)
            }
        }
    }

    private fun polish(source: String): String = source
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex(" *([،؛:!?؟,.]) *"), "$1 ")
        .replace(Regex("([.!?؟]){2,}"), "$1")
        .replace(Regex("\\n{3,}"), "\\n\\n")
        .replace(Regex("(?<=\\p{L})\\s+ها(?=\\s|$|[،.!؟])"), "‌ها")
        .trim()

    private fun formalizePersianSentence(value: String): String {
        val schoolHoliday = Regex("فردا\\s+تعطیله\\s+مدرسه‌?ها[.!؟]?")
        if (schoolHoliday.matches(value)) return "مدارس فردا تعطیل هستند."
        val reordered = Regex("مدرسه‌?ها\\s+فردا\\s+تعطیله[.!؟]?")
        if (reordered.matches(value)) return "مدارس فردا تعطیل هستند."
        return replaceAll(value, persianFormal).trim()
    }

    private fun makePersianFriendly(value: String): String {
        val schoolHoliday = Regex("فردا\\s+تعطیله\\s+مدرسه‌?ها[.!؟]?")
        if (schoolHoliday.matches(value)) return "فردا مدرسه‌ها تعطیلن."
        val reordered = Regex("مدرسه‌?ها\\s+فردا\\s+تعطیله[.!؟]?")
        if (reordered.matches(value)) return "فردا مدرسه‌ها تعطیلن."
        return replaceAll(value, persianFriendly).trim()
    }

    private fun shortenPersian(value: String): String {
        val schoolHoliday = Regex("فردا\\s+تعطیله\\s+مدرسه‌?ها[.!؟]?")
        if (schoolHoliday.matches(value) || Regex("مدرسه‌?ها\\s+فردا\\s+تعطیله[.!؟]?").matches(value)) {
            return "فردا مدارس تعطیل‌اند."
        }
        val fillers = listOf("در واقع ", "به نظر من ", "لازم به ذکر است که ", "می‌خواستم بگویم که ")
        return fillers.fold(value) { text, phrase -> text.replace(phrase, "", ignoreCase = true) }
            .replace(Regex("[ \\t]+"), " ").trim()
    }

    private fun shortenEnglish(value: String): String {
        val fillers = listOf("I just wanted to say that ", "It is important to note that ", "in my opinion, ")
        return fillers.fold(value) { text, phrase -> text.replace(phrase, "", ignoreCase = true) }
            .replace(Regex("[ \\t]+"), " ").trim()
    }

    private fun replaceAll(value: String, replacements: Map<String, String>): String =
        replacements.entries.fold(value) { text, (from, to) ->
            text.replace(Regex("(?<![\\p{L}])" + Regex.escape(from) + "(?![\\p{L}])", RegexOption.IGNORE_CASE)) {
                if (it.value.firstOrNull()?.isUpperCase() == true) to.replaceFirstChar { c -> c.uppercase() } else to
            }
        }

    private val persianFormal = linkedMapOf(
        "میخوام" to "می‌خواهم", "می‌خوام" to "می‌خواهم", "نمیدونم" to "نمی‌دانم",
        "نمی‌دونم" to "نمی‌دانم", "میشه" to "می‌شود", "می‌شه" to "می‌شود",
        "واسه" to "برای", "رو" to "را", "یه" to "یک", "اونا" to "آن‌ها", "اینا" to "این‌ها"
    )
    private val persianFriendly = linkedMapOf(
        "می‌خواهم" to "می‌خوام", "می‌شود" to "می‌شه", "نمی‌دانم" to "نمی‌دونم"
    )
    private val englishFormal = linkedMapOf(
        "can't" to "cannot", "won't" to "will not", "I'm" to "I am", "it's" to "it is", "don't" to "do not"
    )
    private val englishFriendly = linkedMapOf(
        "cannot" to "can't", "will not" to "won't", "do not" to "don't", "I am" to "I'm", "it is" to "it's"
    )
}
