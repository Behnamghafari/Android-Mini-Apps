package ir.behnamghafari.developerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class WritingAssistantTest {
    @Test fun polishesWhitespaceAndPunctuation() {
        assertEquals("سلام، دنیا!", WritingAssistant.transform("سلام   ، دنیا  !", WritingAssistant.Mode.POLISH))
    }
    @Test fun formalizesCommonPersianPhrases() {
        assertEquals("می‌خواهم یک کتاب را.", WritingAssistant.transform("میخوام یه کتاب رو.", WritingAssistant.Mode.FORMAL))
    }
    @Test fun friendlyToneUsesConversationalPhrasing() {
        assertEquals("می‌خوام می‌شه", WritingAssistant.transform("می‌خواهم می‌شود", WritingAssistant.Mode.FRIENDLY))
    }
    @Test fun shortensKnownFillerPhrases() {
        assertEquals("این متن است.", WritingAssistant.transform("در واقع این متن است.", WritingAssistant.Mode.SHORTEN))
    }
    @Test fun blankTextRemainsBlank() {
        assertEquals("  ", WritingAssistant.transform("  ", WritingAssistant.Mode.FORMAL))
    }
}
