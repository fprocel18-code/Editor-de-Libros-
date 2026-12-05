package com.example

import androidx.compose.ui.text.input.TextFieldValue
import com.example.domain.BookTextProcessor
import com.example.model.BookBlock
import com.example.model.ChapterState
import com.example.model.PromptAutomationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookTextProcessorTest {

    @Test
    fun promptAutomation_replacesAndDeletesCorrectly() {
        val input = "Hola ({un prompt de imagen}) mundo ({otro prompt})"
        val (replaced, _) = BookTextProcessor.processPromptsInText(input, 0, PromptAutomationMode.REPLACE)
        assertEquals(
            "Hola [Insertar imagen: imagen (1)] mundo [Insertar imagen: imagen (2)]",
            replaced
        )

        val (deleted, _) = BookTextProcessor.processPromptsInText(input, 0, PromptAutomationMode.DELETE)
        assertEquals("Hola  mundo ", deleted)
    }

    @Test
    fun autoFormatAndAsciiTables_parseIntoStructuredBlocks() {
        val raw = """
            Capítulo Uno

            Subtítulo breve

            +-------+-------+
            | Col A | Col B |
            +=======+=======+
            | Dato1 | Dato2 |
            +-------+-------+

            Párrafo final con **negrita**.
        """.trimIndent()

        val blocks = BookTextProcessor.parseChapterBlocks(raw, emptyMap())
        assertTrue(blocks.any { it is BookBlock.Heading && it.level == 1 })
        assertTrue(blocks.any { it is BookBlock.Heading && it.level == 2 })
        val table = blocks.filterIsInstance<BookBlock.TableBlock>().firstOrNull()
        assertTrue(table != null && table.headers.size == 2 && table.rows.size == 1)
    }

    @Test
    fun findAndReplace_updatesChaptersAndCountsMatches() {
        val chapters = listOf(
            ChapterState(textValue = TextFieldValue("Hola Mundo, hola mundo")),
            ChapterState(textValue = TextFieldValue("Sin coincidencias"))
        )
        val (updatedCaseInsensitive, countCi) = BookTextProcessor.replaceAllInChapters(
            chapters = chapters,
            findText = "hola",
            replaceText = "Adiós",
            matchCase = false
        )
        assertEquals(2, countCi)
        assertEquals("Adiós Mundo, Adiós mundo", updatedCaseInsensitive[0].textValue.text)

        val (_, countCs) = BookTextProcessor.replaceAllInChapters(
            chapters = chapters,
            findText = "hola",
            replaceText = "Adiós",
            matchCase = true
        )
        assertEquals(1, countCs)
    }

    @Test
    fun pageEstimation_scalesWithFontAndCover() {
        val chapters = listOf(ChapterState(textValue = TextFieldValue("a".repeat(4000))))
        val withoutCover = BookTextProcessor.calculateEstimatedPages(chapters, 12, false, null)
        val withCover = BookTextProcessor.calculateEstimatedPages(chapters, 12, true, "data:image/png;base64,AA")
        assertEquals(withoutCover + 1, withCover)
        assertTrue(withCover >= 2)
    }
}
