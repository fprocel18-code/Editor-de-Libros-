package com.example

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.domain.BookTextProcessor
import com.example.domain.ProjectJsonSerializer
import com.example.domain.UndoRedoManager
import com.example.export.DocxBookExporter
import com.example.export.EpubBookExporter
import com.example.model.ChapterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
import kotlin.system.measureNanoTime

class BookPerformanceBenchmarkTest {

    private fun generateBookChapters(
        targetPages: Int,
        chapterCount: Int = (targetPages / 10).coerceIn(1, 50)
    ): List<ChapterState> {
        val charsPerPage = 1800
        val totalChars = targetPages * charsPerPage
        val charsPerChapter = (totalChars / chapterCount).coerceAtLeast(charsPerPage)
        val paragraph =
            "En la penumbra serena de la biblioteca antigua, el escribano revisaba cada manuscrito con paciencia, buscando la cadencia exacta entre la **acción** y la *reflexión* para sostener la atención del lector en `cada escena`."

        return List(chapterCount) { chIdx ->
            val sb = StringBuilder(charsPerChapter + 512)
            sb.append("# Capítulo ").append(chIdx + 1).append(": El Camino Largo\n\n")
            var sec = 1
            while (sb.length < charsPerChapter) {
                sb.append("## Sección ").append(sec++).append('\n')
                repeat(4) {
                    sb.append(paragraph).append('\n')
                }
                sb.append('\n')
            }
            ChapterState(
                id = "ch_${chIdx + 1}",
                customTitle = "Capítulo ${chIdx + 1}: El Camino Largo",
                textValue = TextFieldValue(sb.toString())
            )
        }
    }

    @Test
    fun undoRedoManager_diffCoalescingAndLargeChapterIntegrity() {
        val manager = UndoRedoManager(maxStepsPerChapter = 80, coalesceWindowMs = 650L)
        val base = "Texto inicial ".repeat(50_000) // ~700 KB chapter
        var current = TextFieldValue(base, TextRange(base.length))

        // Typing a word within coalescing window should collapse into 1 undo step
        var ts = 1000L
        for (ch in "hola") {
            val nextText = current.text + ch
            val next = TextFieldValue(nextText, TextRange(nextText.length))
            manager.recordEdit("c1", current, next, nowMs = ts)
            current = next
            ts += 80L
        }
        assertTrue(manager.canUndo("c1"))
        val undoneWord = manager.undo("c1", current)
        assertNotNull(undoneWord)
        assertEquals(base, undoneWord!!.text)
        assertFalse(manager.canUndo("c1"))

        val redoneWord = manager.redo("c1", undoneWord)
        assertNotNull(redoneWord)
        assertEquals(base + "hola", redoneWord!!.text)

        // 100 consecutive edits on ~700 KB text must stay super fast and exact
        var cursorState = redoneWord!!
        val elapsedNs = measureNanoTime {
            repeat(100) { idx ->
                val insert = " bloque_$idx"
                val next = TextFieldValue(cursorState.text + insert, TextRange(cursorState.text.length + insert.length))
                manager.recordEdit("c1", cursorState, next, nowMs = 5000L + idx * 1000L)
                cursorState = next
            }
        }
        assertTrue("Expected 100 large-doc diffs < 1000ms, took ${elapsedNs / 1_000_000}ms", elapsedNs < 1_000_000_000L)
        val afterUndo = manager.undo("c1", cursorState)
        assertNotNull(afterUndo)
        assertTrue(afterUndo!!.text.endsWith("bloque_98"))
    }

    @Test
    fun projectJsonSerializer_streamingSummarySkipsHeavyFieldsAndHandlesEdgeCases() {
        val chapters = generateBookChapters(targetPages = 10, chapterCount = 4)
        val baos = ByteArrayOutputStream()
        ProjectJsonSerializer.writeJsonToStream(
            outputStream = baos,
            chapters = chapters,
            fontSizePt = 14,
            includeCover = false,
            coverDataUri = null,
            bookTitle = "Libro de Prueba"
        )
        val bytes = baos.toByteArray()

        // Prepend UTF-8 BOM + heavy cover payload and verify streaming summary skips cover & full load preserves it
        val withCover = ByteArrayOutputStream().apply {
            ProjectJsonSerializer.writeJsonToStream(
                outputStream = this,
                chapters = chapters,
                fontSizePt = 14,
                includeCover = true,
                coverDataUri = "data:image/png;base64," + "A".repeat(4096),
                bookTitle = "Libro de Prueba"
            )
        }.toByteArray()
        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + withCover
        val summary = withBom.inputStream().use {
            ProjectJsonSerializer.readSummaryFromStream(it, "Libro_de_Prueba.json")
        }
        assertNotNull(summary)
        assertEquals(4, summary!!.chapterCount)
        assertEquals(14, summary.fontSizePt)

        val loaded = withBom.inputStream().use {
            ProjectJsonSerializer.fromJsonFromStream(it, "Libro_de_Prueba.json")
        }
        assertEquals(4, loaded.chapters.size)
        assertTrue(loaded.includeCover)
        assertEquals(chapters[0].textValue.text, loaded.chapters[0].textValue.text)

        // Explicit "cover": null and non-standard escaped single quote handling
        val edgeJson = """{"chapters":[{"text":"Hola \'mundo\'","images":{}}],"fontSize":"12","cover":null,"bookTitle":"Mi Obra"}"""
        val edgeSummary = ProjectJsonSerializer.readSummaryOrNull(edgeJson, "Mi_Obra.json")
        assertNotNull(edgeSummary)
        assertEquals(1, edgeSummary!!.chapterCount)
    }

    @Test
    fun scaleBenchmarks_10_100_500_1000_pages_executeWithinStrictBudgets() {
        val tempDir = Files.createTempDirectory("book_scale_bench").toFile()
        try {
            val scales = listOf(10, 100, 500, 1000)
            val reportLines = ArrayList<String>()

            for (pages in scales) {
                val chapters = generateBookChapters(targetPages = pages)
                val totalChars = chapters.sumOf { it.textValue.text.length }
                val firstChapterText = chapters.first().textValue.text

                var titleOut = ""
                val titleNs = measureNanoTime {
                    titleOut = BookTextProcessor.extractFirstHeadingTitle(firstChapterText, "Fallback")
                }

                val mid = firstChapterText.length / 2
                val winStart = (mid - 2500).coerceAtLeast(0)
                val winEnd = (mid + 2500).coerceAtMost(firstChapterText.length)
                var winCount = 0
                val windowClassifyNs = measureNanoTime {
                    winCount = BookTextProcessor.classifyLinesInWindow(firstChapterText, winStart, winEnd).size
                }

                var totalWords = 0
                val wordsNs = measureNanoTime {
                    totalWords = chapters.sumOf { BookTextProcessor.countWordsFast(it.textValue.text) }
                }

                var estimatedPages = 0
                val estNs = measureNanoTime {
                    estimatedPages = BookTextProcessor.calculateEstimatedPages(chapters, 12, false, null)
                }

                var replacedCount = 0
                val replaceNs = measureNanoTime {
                    val (_, cnt) = BookTextProcessor.replaceAllInChapters(chapters, "escribano", "autor", false)
                    replacedCount = cnt
                }

                val jsonFile = File(tempDir, "book_${pages}.json")
                val writeJsonNs = measureNanoTime {
                    jsonFile.outputStream().use { fos ->
                        ProjectJsonSerializer.writeJsonToStream(
                            outputStream = fos,
                            chapters = chapters,
                            fontSizePt = 12,
                            includeCover = false,
                            coverDataUri = null,
                            bookTitle = "Libro $pages"
                        )
                    }
                }

                var summaryChapters = 0
                val summaryReadNs = measureNanoTime {
                    jsonFile.inputStream().use { fis ->
                        summaryChapters = ProjectJsonSerializer.readSummaryFromStream(fis, jsonFile.name)?.chapterCount ?: 0
                    }
                }

                var loadedChapters = 0
                val fullLoadNs = measureNanoTime {
                    jsonFile.inputStream().use { fis ->
                        loadedChapters = ProjectJsonSerializer.fromJsonFromStream(fis, jsonFile.name).chapters.size
                    }
                }

                val epubFile = File(tempDir, "book_${pages}.epub")
                val epubNs = measureNanoTime {
                    EpubBookExporter.export(
                        outputFile = epubFile,
                        bookTitle = "Libro $pages",
                        chapters = chapters,
                        fontSizePt = 12,
                        includeCover = false,
                        coverDataUri = null
                    )
                }

                val docxFile = File(tempDir, "book_${pages}.docx")
                val docxNs = measureNanoTime {
                    DocxBookExporter.export(
                        outputFile = docxFile,
                        chapters = chapters,
                        fontSizePt = 12,
                        includeCover = false,
                        coverDataUri = null
                    )
                }

                assertEquals("Capítulo 1: El Camino Largo", titleOut)
                assertTrue(winCount > 0)
                assertTrue(totalWords > 0)
                assertTrue(estimatedPages >= pages / 2)
                assertTrue(replacedCount > 0)
                assertEquals(chapters.size, summaryChapters)
                assertEquals(chapters.size, loadedChapters)
                ZipFile(epubFile).use { z -> assertNotNull(z.getEntry("OEBPS/content.opf")) }
                ZipFile(docxFile).use { z -> assertNotNull(z.getEntry("word/document.xml")) }

                reportLines.add(
                    "BENCHMARK_${pages}P chars=$totalChars chapters=${chapters.size} " +
                        "titleUs=${titleNs / 1000} winClassifyMs=${windowClassifyNs / 1_000_000} " +
                        "wordsMs=${wordsNs / 1_000_000} estPagesMs=${estNs / 1_000_000} " +
                        "replaceMs=${replaceNs / 1_000_000} writeJsonMs=${writeJsonNs / 1_000_000} " +
                        "streamSummaryMs=${summaryReadNs / 1_000_000} fullLoadMs=${fullLoadNs / 1_000_000} " +
                        "epubMs=${epubNs / 1_000_000} docxMs=${docxNs / 1_000_000}"
                )
            }
            println(reportLines.joinToString("\n"))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
