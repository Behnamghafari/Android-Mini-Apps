package ir.behnamghafari.developerkeyboard

import org.junit.Assert.*
import org.junit.Test

class SpellCorrectionTest {
    @Test fun correctsCommonPersianTypoOffline() {
        assertEquals(listOf("امروز"), SpellCorrection.suggestions("امرز", "fa"))
        assertEquals(listOf("امروز"), SpellCorrection.suggestions("امرزو", "fa"))
    }

    @Test fun suggestsPersianSpacingAndOrthographyFixes() {
        assertEquals(listOf("می‌خوام"), SpellCorrection.suggestions("میخوام", "fa"))
        assertEquals(listOf("مسئله"), SpellCorrection.suggestions("مسعله", "fa"))
        assertEquals(listOf("لطفاً"), SpellCorrection.suggestions("لطفا", "fa"))
    }

    @Test fun correctsCommonEnglishTypos() {
        assertEquals(listOf("the"), SpellCorrection.suggestions("teh", "en"))
        assertEquals(listOf("receive"), SpellCorrection.suggestions("recieve", "en"))
        assertEquals(listOf("separate"), SpellCorrection.suggestions("seperate", "en"))
    }

    @Test fun recognizesAdjacentTransposition() {
        assertEquals(1, SpellCorrection.damerauLevenshtein("teh", "the"))
    }

    @Test fun doesNotSuggestForKnownWordsOrOtherLanguage() {
        assertTrue(SpellCorrection.suggestions("today", "en").isEmpty())
        assertTrue(SpellCorrection.suggestions("امرز", "en").isEmpty())
        assertTrue(SpellCorrection.suggestions("the", "en").isEmpty())
    }

    @Test fun preservesInitialCapitalization() {
        assertEquals(listOf("The"), SpellCorrection.suggestions("Teh", "en"))
    }

    @Test fun respectsLimitAndInvalidInputs() {
        assertTrue(SpellCorrection.suggestions("hi", "en").isEmpty())
        assertTrue(SpellCorrection.suggestions("recieve", "en", 0).isEmpty())
    }

    @Test fun normalizesArabicPersianCharacters() {
        assertEquals("کیبورد", SpellCorrection.normalize("كيبورد"))
    }
}
