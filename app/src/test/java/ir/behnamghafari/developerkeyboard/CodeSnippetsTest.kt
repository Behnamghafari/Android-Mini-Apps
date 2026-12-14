package ir.behnamghafari.developerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeSnippetsTest {
    @Test
    fun categoriesExposeExpectedGroups() {
        assertEquals(listOf("نمادها", "عمومی", "Kotlin", "JavaScript", "HTML"), CodeSnippets.categories)
        CodeSnippets.categories.forEach { category ->
            assertTrue(CodeSnippets.inCategory(category).isNotEmpty())
        }
    }

    @Test
    fun commonProgrammingOperatorsAreAvailable() {
        val symbols = CodeSnippets.inCategory("نمادها").map { it.text }
        listOf("=>", "===", "!==", "?.", "!!", "::", "->", "&&", "||", "+=", "??").forEach {
            assertTrue("Missing operator: $it", it in symbols)
        }
    }

    @Test
    fun templatesContainUsefulStarterCode() {
        assertTrue(CodeSnippets.inCategory("Kotlin").any { it.text.startsWith("fun main()") })
        assertTrue(CodeSnippets.inCategory("JavaScript").any { it.text.startsWith("const name = () =>") })
        assertTrue(CodeSnippets.inCategory("HTML").any { it.text.contains("<!DOCTYPE html>") && it.text.contains("<body>") })
    }
}
