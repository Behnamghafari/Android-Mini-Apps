package ir.behnamghafari.developerkeyboard

/** Deterministic editor-friendly delimiter pairing rules. */
internal object AutoPairing {
    private val pairs = mapOf("(" to ")", "[" to "]", "{" to "}", "\"" to "\"", "'" to "'", "`" to "`")

    fun closingFor(opening: String): String? = pairs[opening]
    fun isClosing(value: String): Boolean = value in pairs.values

    fun shouldInsertPair(opening: String, beforeCursor: String, afterCursor: String): Boolean {
        if (opening !in setOf("\"", "'", "`")) return closingFor(opening) != null
        return beforeCursor.lastOrNull()?.isLetterOrDigit() != true &&
            afterCursor.firstOrNull()?.isLetterOrDigit() != true
    }
}
