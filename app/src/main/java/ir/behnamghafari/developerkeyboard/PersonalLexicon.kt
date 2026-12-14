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

    fun learnNext(previousWord: String, nextWord: String, language: String) {
        val previous = normalize(previousWord) ?: return
        val next = normalize(nextWord) ?: return
        val key = "$language:$previous"
        val transitions = readTransitions().toMutableMap()
        val words = transitions[key].orEmpty().toMutableMap()
        words[next] = (words[next] ?: 0) + 1
        transitions[key] = words
        writeTransitions(transitions)
    }

    fun suggestionsAfter(previousWord: String, language: String, limit: Int = 3): List<String> {
        val previous = normalize(previousWord) ?: return emptyList()
        return readTransitions()["$language:$previous"].orEmpty().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit).map { it.key }
    }

    fun allEntries(): List<Entry> = readEntries()

    private fun readTransitions(): Map<String, Map<String, Int>> = try {
        val root = JSONObject(preferences.getString(KEY_TRANSITIONS, "{}"))
        buildMap {
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val words = root.optJSONObject(key) ?: continue
                val values = mutableMapOf<String, Int>()
                val wordKeys = words.keys()
                while (wordKeys.hasNext()) {
                    val word = wordKeys.next()
                    values[word] = words.optInt(word, 0).coerceAtLeast(0)
                }
                put(key, values)
            }
        }
    } catch (_: Exception) { emptyMap() }

    private fun writeTransitions(transitions: Map<String, Map<String, Int>>) {
        val root = JSONObject()
        transitions.forEach { (key, words) ->
            val values = JSONObject()
            words.forEach { (word, count) -> values.put(word, count) }
            root.put(key, values)
        }
        preferences.edit().putString(KEY_TRANSITIONS, root.toString()).apply()
    }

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
        private const val KEY_TRANSITIONS = "learned_word_transitions_v1"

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
