package com.example

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.domain.BookTextProcessor
import com.example.domain.BookTextProcessor.EditorLineRole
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
    fun nonMarkdownPaste_recognizesTitleAndSubtitlesWhileKeepingParagraphsNormal() {
        val longParagraphWithoutPeriod =
            "Este es un párrafo bastante extenso que supera los cien caracteres y deliberadamente no termina con un punto final para verificar que siga siendo párrafo"
        val raw = listOf(
            "El Despertar del Bosque",
            "",
            "Primera Parte",
            "Este renglón corto sigue inmediatamente al subtítulo sin línea vacía y tampoco lleva punto",
            "",
            "Esta línea breve termina en punto.",
            "",
            longParagraphWithoutPeriod,
            "",
            "¿Es esto una pregunta?"
        ).joinToString("\n")

        val roles = BookTextProcessor.classifyLinesForEditor(raw)
        val nonEmptyRoles = roles.filter { it.startIndex < it.endIndex }.map { it.role }

        assertEquals(EditorLineRole.HEADING_1, nonEmptyRoles[0]) // El Despertar del Bosque
        assertEquals(EditorLineRole.HEADING_2, nonEmptyRoles[1]) // Primera Parte
        assertEquals(EditorLineRole.NORMAL, nonEmptyRoles[2])    // Follows non-empty line -> normal
        assertEquals(EditorLineRole.NORMAL, nonEmptyRoles[3])    // Ends with '.' -> normal
        assertEquals(EditorLineRole.NORMAL, nonEmptyRoles[4])    // >= 100 chars without period -> normal
        assertEquals(EditorLineRole.NORMAL, nonEmptyRoles[5])    // Ends with '?' -> normal

        val blocks = BookTextProcessor.parseChapterBlocks(raw, emptyMap())
        assertEquals(1, blocks.filterIsInstance<BookBlock.Heading>().count { it.level == 1 })
        assertEquals(1, blocks.filterIsInstance<BookBlock.Heading>().count { it.level == 2 })
        assertEquals(4, blocks.filterIsInstance<BookBlock.Paragraph>().size)
    }

    @Test
    fun markdownPasteAndManualHeadingCorrections_preserveExplicitHierarchyAndLists() {
        val raw = """
            # Título Markdown
            ## Subtítulo Markdown
            ### Tercero

            - Elemento de lista uno
            1. Elemento numerado uno
            > Cita textual

            ---
        """.trimIndent()

        val roles = BookTextProcessor.classifyLinesForEditor(raw).filter { it.startIndex < it.endIndex }
        assertEquals(EditorLineRole.HEADING_1, roles[0].role)
        assertEquals(EditorLineRole.HEADING_2, roles[1].role)
        assertEquals(EditorLineRole.HEADING_3, roles[2].role)
        assertEquals(EditorLineRole.LIST_ITEM, roles[3].role)
        assertEquals(EditorLineRole.LIST_ITEM, roles[4].role)
        assertEquals(EditorLineRole.BLOCKQUOTE, roles[5].role)
        assertEquals(EditorLineRole.HORIZONTAL_RULE, roles[6].role)

        val blocks = BookTextProcessor.parseChapterBlocks(raw, emptyMap())
        assertTrue(blocks.any { it is BookBlock.BulletListItem })
        assertTrue(blocks.any { it is BookBlock.OrderedListItem })
        assertTrue(blocks.any { it is BookBlock.BlockQuote })
        assertTrue(blocks.any { it is BookBlock.HorizontalRule })

        // Manual prefix correction on current line
        val edited = BookTextProcessor.applyLinePrefixToCurrentLine(
            TextFieldValue("Mi línea", TextRange(3)),
            "## "
        )
        assertEquals("## Mi línea", edited.text)
        val backToNormal = BookTextProcessor.applyLinePrefixToCurrentLine(edited, "")
        assertEquals("Mi línea", backToNormal.text)
    }

    @Test
    fun inlineWrapAndLongDocumentClassification_workReliably() {
        val wrapped = BookTextProcessor.wrapSelectionWithMarkers(
            TextFieldValue("Hola mundo", TextRange(5, 10)),
            "**"
        )
        assertEquals("Hola **mundo**", wrapped.text)

        val longDoc = buildString {
            appendLine("Título Principal")
            repeat(80) { idx ->
                appendLine()
                appendLine("Sección $idx")
                appendLine("Este es un párrafo normal de prueba número $idx con contenido suficiente para simular un capítulo extenso.")
            }
        }
        val classified = BookTextProcessor.classifyLinesForEditor(longDoc)
        assertTrue(classified.size > 200)
        val headingsH2 = classified.count { it.role == EditorLineRole.HEADING_2 }
        assertEquals(80, headingsH2)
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

    @Test
    fun autoChapterName_assignsDetectedPastedTitleImmediately() {
        val pastedPlain = "El Despertar del Guardián\n\nTodo comenzó aquella madrugada..."
        assertEquals(
            "El Despertar del Guardián",
            BookTextProcessor.resolveAutoChapterTitle("", pastedPlain, "")
        )

        val pastedBoldMarkdown = "**Capítulo 3: El Cruce**\n\nCaminaron bajo la lluvia."
        assertEquals(
            "Capítulo 3: El Cruce",
            BookTextProcessor.resolveAutoChapterTitle("", pastedBoldMarkdown, "Nombre temporal")
        )

        val editedTitle = "El Despertar II\n\nTodo comenzó aquella madrugada..."
        assertEquals(
            "El Despertar II",
            BookTextProcessor.resolveAutoChapterTitle(pastedPlain, editedTitle, "El Despertar del Guardián")
        )
    }

    @Test
    fun cleanVisualJunk_stripsExternalChatImagesAndCiteTagsWithoutTouchingLocalImagesOrProse() {
        val raw = """
            ![Oxyrhynchus Papyrus 1735](https://images.openai.com/static-rsc-4/2kdogsK0CGhpjE0wmtqWm9ikN2?purpose=fullsize)

            ![Codex Sinaiticus (א) and the Alexandrian Text](https://images.openai.com/static-rsc-4/gylXYpznSZU5DEkt84?purpose=fullsize)

            ![Memorandum (P.Duk.inv. 321)](https://images.openai.com/static-rsc-4/oHxbkxts5I3QE4GKjunAUP?purpose=fullsize)

            Los papiros como testimonios lingüísticos

            [Insertar imagen: mapa_griego.jpg]

            La distinción morfológica permanece intacta.<Cite refs="turn932785search0","turn932785search50"/>
            Continuamos con el análisis gramatical.

            [IMAGEN: id_42]
        """.trimIndent()

        val (cleaned, count) = BookTextProcessor.cleanVisualJunkInText(raw)
        assertEquals(4, count)
        assertTrue(!cleaned.contains("images.openai.com"))
        assertTrue(!cleaned.contains("<Cite"))
        assertTrue(cleaned.contains("Los papiros como testimonios lingüísticos"))
        assertTrue(cleaned.contains("[Insertar imagen: mapa_griego.jpg]"))
        assertTrue(cleaned.contains("[IMAGEN: id_42]"))
        assertTrue(cleaned.contains("La distinción morfológica permanece intacta.\nContinuamos con el análisis gramatical."))
    }
}
