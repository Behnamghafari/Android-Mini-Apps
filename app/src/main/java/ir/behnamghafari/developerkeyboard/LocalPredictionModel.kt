package ir.behnamghafari.developerkeyboard

internal object LocalPredictionModel {
    private val persianWords = listOf(
        "سلام", "خوبی", "چطوری", "ممنون", "مرسی", "لطفا", "بله", "نه", "من", "شما",
        "هستم", "هستی", "امروز", "فردا", "برنامه", "کیبورد", "گوشی", "کار", "خانه",
        "دوست", "عزیز", "میخواهم", "میشه", "خوب", "عالی", "برای", "این", "آن", "به", "از", "در"
    )

    private val englishWords = listOf(
        "hello", "world", "there", "how", "are", "you", "good", "morning", "evening",
        "thanks", "thank", "please", "the", "and", "this", "that", "is", "it", "my",
        "I", "we", "can", "will", "have", "do", "am", "want", "keyboard", "phone",
        "app", "code", "function", "class", "return", "if", "else", "because", "receive",
        "address", "their", "definitely", "separate", "weird", "language"
    )

    private val persianNextWords = mapOf(
        "سلام" to listOf("خوبی؟", "دوست", "عزیز"),
        "من" to listOf("هم", "میخواهم", "هستم"),
        "حال" to listOf("شما", "تو", "چطوره؟"),
        "خوبی" to listOf("؟", "ممنون", "شما"),
        "لطفا" to listOf("کمک", "راهنمایی", "بگو"),
        "امروز" to listOf("خیلی", "میخواهم", "هوا")
    )

    private val englishNextWords = mapOf(
        "hello" to listOf("there", "how", "world"),
        "how" to listOf("are", "do", "is"),
        "I" to listOf("am", "have", "want"),
        "thank" to listOf("you"),
        "good" to listOf("morning", "evening", "job"),
        "can" to listOf("you", "I", "we")
    )

    private val persianCorrections = mapOf(
        "سلاام" to "سلام",
        "سللام" to "سلام",
        "چطورری" to "چطوری",
        "ممنوون" to "ممنون",
        "مرسیی" to "مرسی"
    )

    private val englishCorrections = mapOf(
        "teh" to "the",
        "recieve" to "receive",
        "adress" to "address",
        "becuase" to "because",
        "thier" to "their",
        "definately" to "definitely",
        "seperate" to "separate",
        "wierd" to "weird",
        "langauge" to "language"
    )

    fun suggestions(
        currentWord: String,
        previousWord: String,
        isEnglish: Boolean,
        spellCheckerSuggestions: List<String> = emptyList()
    ): List<String> {
        if (currentWord.isBlank()) {
            val next = if (isEnglish) englishNextWords[previousWord] else persianNextWords[normalizePersian(previousWord)]
            return next.orEmpty().distinct().take(3)
        }

        val system = spellCheckerSuggestions.filter { it.isNotBlank() && !it.equals(currentWord, true) }
        if (system.isNotEmpty()) return system.distinct().take(3)

        val dictionary = if (isEnglish) englishWords else persianWords
        val normalized = normalize(currentWord, isEnglish)
        val prefixMatches = dictionary.filter {
            normalize(it, isEnglish).startsWith(normalized) && !normalize(it, isEnglish).equals(normalized)
        }
        if (prefixMatches.isNotEmpty()) return prefixMatches.take(3)

        if (normalized.length < 4) return emptyList()
        return dictionary
            .map { it to distance(normalized, normalize(it, isEnglish)) }
            .filter { it.second in 1..1 }
            .sortedBy { it.second }
            .map { it.first }
            .take(3)
    }

    fun correction(
        word: String,
        isEnglish: Boolean,
        spellCheckerSuggestions: List<String> = emptyList()
    ): String? {
        val normalized = normalize(word, isEnglish)
        val known = if (isEnglish) englishCorrections[normalized] else persianCorrections[normalized]
        if (known != null) return known
        return spellCheckerSuggestions.firstOrNull()
    }

    private fun normalize(value: String, isEnglish: Boolean): String =
        if (isEnglish) value.lowercase() else normalizePersian(value)

    private fun normalizePersian(value: String): String =
        value.replace('ي', 'ی').replace('ك', 'ک').replace("‌", "")

    private fun distance(left: String, right: String): Int {
        if (left == right) return 0
        if (left.isEmpty()) return right.length
        if (right.isEmpty()) return left.length
        var previous = IntArray(right.length + 1) { it }
        for (i in left.indices) {
            val current = IntArray(right.length + 1)
            current[0] = i + 1
            for (j in right.indices) {
                val cost = if (left[i] == right[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + cost
                )
            }
            previous = current
        }
        return previous[right.length]
    }
}
