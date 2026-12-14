package ir.behnamghafari.developerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationDirectionTest {
    @Test
    fun persianTextTranslatesToEnglish() {
        assertEquals("en", translationTargetLanguage("سلام دنیا"))
    }

    @Test
    fun englishTextTranslatesToPersian() {
        assertEquals("fa", translationTargetLanguage("Hello world"))
    }

    @Test
    fun mixedTextWithPersianTranslatesToEnglish() {
        assertEquals("en", translationTargetLanguage("Hello سلام"))
    }
}
