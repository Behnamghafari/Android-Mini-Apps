package ir.behnamghafari.developerkeyboard

import org.junit.Assert.*
import org.junit.Test

class AutoPairingTest {
    @Test fun bracketsHaveExpectedClosers() {
        assertEquals(")", AutoPairing.closingFor("("))
        assertEquals("]", AutoPairing.closingFor("["))
        assertEquals("}", AutoPairing.closingFor("{"))
    }
    @Test fun quoteCharactersPair() {
        assertEquals("\"", AutoPairing.closingFor("\""))
        assertEquals("'", AutoPairing.closingFor("'"))
        assertEquals("`", AutoPairing.closingFor("`"))
    }
    @Test fun closingCharactersAreRecognized() {
        assertTrue(AutoPairing.isClosing(")"))
        assertTrue(AutoPairing.isClosing("}"))
        assertFalse(AutoPairing.isClosing("("))
    }
    @Test fun quotesDoNotPairInsideWords() {
        assertFalse(AutoPairing.shouldInsertPair("\"", "word", ""))
        assertFalse(AutoPairing.shouldInsertPair("'", "", "word"))
        assertTrue(AutoPairing.shouldInsertPair("\"", " ", ""))
    }
    @Test fun bracketsPairAroundExistingText() {
        assertTrue(AutoPairing.shouldInsertPair("(", "word", "next"))
    }
}
