package ir.behnamghafari.developerkeyboard

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Private, device-local vocabulary learned from words explicitly followed by Space.
 * Nothing is uploaded or synchronized.
 */
class PersonalLexicon(private val preferences: SharedPreferences) {
    data class Entry(
        val word: String,
        val language: String,
        val uses: Int,
        val lastUsed: Long
    )

    fun learn(rawWord: String, language: String, now: Long = System.currentTimeMillis()): Boolean {
        val word = normalize(rawWord) ?: return false
        val entries = readEntries().associateBy { key(it.word, it.language) }.toMutableMap()
        val id = key(word, language)
        val old = entries[id]
        entries[id] = Entry(word, language, (old?.uses ?: 0) + 1, now)
        writeEntries(entries.values)
        return true
    }

    fun suggestions(prefix: String, language: String, limit: Int = 3): List<String> {
        val normalized = normalizePrefix(prefix)
        if (normalized.isEmpty()) return emptyList()
        return rank(readEntries(), language, normalized, limit).map { it.word }
    }

    fun allEntries(): List<Entry> = readEntries()

    private fun readEntries(): List<Entry> {
        return try {
            val array = JSONArray(preferences.getString(KEY_ENTRIES, "[]"))
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val word = normalize(item.optString("word")) ?: continue
                    val language = item.optString("language", "en")
                    add(Entry(word, language, item.optInt("uses", 1).coerceAtLeast(1), item.optLong("lastUsed")))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeEntries(entries: Collection<Entry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(JSONObject().put("word", entry.word)
                .put("language", entry.language)
                .put("uses", entry.uses)
                .put("lastUsed", entry.lastUsed))
        }
        preferences.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    companion object {
        private const val KEY_ENTRIES = "learned_words_v1"

        fun normalize(raw: String): String? {
            val word = raw.trim().trimEnd('.', ',', '!', '?', ':', ';', ')', ']', '}', '"', '\'')
            if (word.length !in 2..40 || word.any { it.isWhitespace() }) return null
            if (word.none { it.isLetter() } || word.any { !(it.isLetter() || it == '_' || it == '-') }) return null
            return word.lowercase()
        }

        fun normalizePrefix(raw: String): String =
            raw.trim().lowercase().takeIf { it.length >= 2 && it.all { c -> c.isLetter() || c == '_' || c == '-' } }.orEmpty()

        fun rank(entries: List<Entry>, language: String, prefix: String, limit: Int): List<Entry> {
            if (limit <= 0) return emptyList()
            return entries.asSequence()
                .filter { it.language == language && it.word.startsWith(prefix, ignoreCase = true) && !it.word.equals(prefix, true) }
                .distinctBy { it.word.lowercase() }
                .sortedWith(compareByDescending<Entry> { it.uses }.thenByDescending { it.lastUsed }.thenBy { it.word })
                .take(limit)
                .toList()
        }

        private fun key(word: String, language: String) = "$language:$word"
    }

    private fun key(word: String, language: String) = "$language:$word"
}
