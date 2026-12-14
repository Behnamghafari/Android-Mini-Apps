package ir.behnamghafari.developerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersonalLexiconTest {
    @Test fun normalizesPersianAndEnglishWords() {
        assertEquals("hello", PersonalLexicon.normalize(" Hello "))
        assertEquals("سلام", PersonalLexicon.normalize("سلام"))
    }

    @Test fun rejectsWhitespaceAndPunctuationOnlyValues() {
        assertNull(PersonalLexicon.normalize("two words"))
        assertNull(PersonalLexicon.normalize("..."))
    }

    @Test fun ranksFrequentPrefixMatchesAndKeepsLanguagesSeparate() {
        val entries = listOf(
            PersonalLexicon.Entry("keyboard", "en", 2, 10),
            PersonalLexicon.Entry("keymap", "en", 8, 5),
            PersonalLexicon.Entry("keynote", "en", 8, 12),
            PersonalLexicon.Entry("keyboard", "fa", 100, 99)
        )
        assertEquals(
            listOf("keynote", "keymap", "keyboard"),
            PersonalLexicon.rank(entries, "en", "key", 3).map { it.word }
        )
    }
}
