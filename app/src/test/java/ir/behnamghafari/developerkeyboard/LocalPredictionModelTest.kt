package ir.behnamghafari.developerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPredictionModelTest {
    @Test
    fun suggestsPersianCompletion() {
        assertEquals("سلام", LocalPredictionModel.suggestions("سلا", "", false).first())
    }

    @Test
    fun predictsNextPersianWord() {
        assertEquals("خوبی؟", LocalPredictionModel.suggestions("", "سلام", false).first())
    }

    @Test
    fun correctsCommonEnglishTypo() {
        assertEquals("the", LocalPredictionModel.correction("teh", true))
    }

    @Test
    fun usesSystemSpellCheckerSuggestion() {
        assertEquals("receive", LocalPredictionModel.correction("recieve", true, listOf("receive")))
    }

    @Test
    fun doesNotInventCorrectionForUnknownWord() {
        assertTrue(LocalPredictionModel.correction("qzxw", true).isNullOrEmpty())
    }
}
