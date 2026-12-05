package com.example.domain

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.model.BookBlock
import com.example.model.ChapterState
import com.example.model.PromptAutomationMode
import com.example.model.TextSpan
import kotlin.math.ceil
import kotlin.math.min

object BookTextProcessor {

    private val promptRegex = Regex("""\(\s*\{[\s\S]*?\}\s*\)""")
    private val imageIdTagRegex = Regex("""\[IMAGEN:\s*([^\]]+)\]""", RegexOption.IGNORE_CASE)
    private val imageAnyTagRegex = Regex("""\[(?:Insertar imagen|IMAGEN):\s*([^\]]+)\]""", RegexOption.IGNORE_CASE)
    private val imagePlaceholderTokenRegex = Regex("""^\[\[BOOK_IMG:(.+?)\]\]$""")
    private val asciiTableTokenRegex = Regex("""^\[\[BOOK_TABLE:(\d+)\]\]$""")
    private val dashLineRegex = Regex("""^\|?-{3,}""")
    private val trailingPunctuationRegex = Regex("""[.:;?!]$""")
    private val headingRegex = Regex("""^(#{1,6})\s*(.+)$""")
    private val bulletRegex = Regex("""^[-*+]\s+(.+)$""")
    private val orderedRegex = Regex("""^(\d+)\.\s+(.+)$""")
    private val blockquoteRegex = Regex("""^>\s?(.*)$""")
    private val hrRegex = Regex("""^(?:---+|___+|\*\*\*+)$""")

    fun sanitizeBookFileName(title: String): String {
        val trimmed = title.trim()
        val base = trimmed.ifEmpty { "Mi_Libro_Generado" }
        return base.replace(Regex("""[/\\?%*:|"<>]"""), "-")
    }

    fun calculateEstimatedPages(
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?
    ): Int {
        val safeFont = fontSizePt.coerceIn(8, 32)
        val charsPerPage = 500000.0 / (safeFont * safeFont)
        var estimatedPages = if (includeCover && !coverDataUri.isNullOrBlank()) 1 else 0
        for (chapter in chapters) {
            val trimmedLength = chapter.textValue.text.trim().length
            if (trimmedLength > 0) {
                estimatedPages += ceil(trimmedLength / charsPerPage).toInt()
            }
        }
        return if (estimatedPages > 0) estimatedPages else 1
    }

    fun processPromptsInText(
        text: String,
        cursorPosition: Int,
        mode: PromptAutomationMode
    ): Pair<String, Int> {
        if (mode == PromptAutomationMode.NONE) return text to cursorPosition
        if (!promptRegex.containsMatchIn(text)) return text to cursorPosition

        val newText = when (mode) {
            PromptAutomationMode.DELETE -> promptRegex.replace(text, "")
            PromptAutomationMode.REPLACE -> {
                var counter = 1
                promptRegex.replace(text) {
                    val tag = "[Insertar imagen: imagen ($counter)]"
                    counter++
                    tag
                }
            }
            PromptAutomationMode.NONE -> text
        }
        val newCursor = min(cursorPosition, newText.length).coerceAtLeast(0)
        return newText to newCursor
    }

    fun replaceAllInChapters(
        chapters: List<ChapterState>,
        findText: String,
        replaceText: String,
        matchCase: Boolean
    ): Pair<List<ChapterState>, Int> {
        if (findText.isEmpty()) return chapters to 0
        val options = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
        val regex = Regex(Regex.escape(findText), options)
        var totalReplacements = 0

        val updated = chapters.map { chapter ->
            val original = chapter.textValue.text
            if (original.isEmpty()) {
                chapter
            } else {
                val matches = regex.findAll(original).count()
                if (matches > 0) {
                    totalReplacements += matches
                    val replaced = regex.replace(original, Regex.escapeReplacement(replaceText))
                    val safeSelection = chapter.textValue.selection.let { sel ->
                        TextRange(
                            sel.start.coerceAtMost(replaced.length),
                            sel.end.coerceAtMost(replaced.length)
                        )
                    }
                    chapter.copy(
                        textValue = chapter.textValue.copy(
                            text = replaced,
                            selection = safeSelection
                        )
                    )
                } else {
                    chapter
                }
            }
        }
        return updated to totalReplacements
    }

    fun extractFirstHeadingTitle(rawText: String, fallback: String): String {
        val formatted = autoFormatTextOnly(rawText)
        for (line in formatted.lines()) {
            val match = headingRegex.matchEntire(line.trim())
            if (match != null) {
                val title = match.groupValues[2].trim()
                if (title.isNotEmpty()) return title
            }
        }
        return fallback
    }

    fun parseChapterBlocks(
        rawText: String,
        imagesMap: Map<String, String>
    ): List<BookBlock> {
        val textWithImages = replaceImageTagsWithTokens(rawText, imagesMap)
        val (textWithAsciiTables, asciiTables) = extractAsciiTablesAsTokens(textWithImages)
        val mdText = applyAutoFormatLines(textWithAsciiTables)

        val blocks = ArrayList<BookBlock>()
        val lines = mdText.split('\n')
        var i = 0
        val paragraphBuffer = ArrayList<String>()

        fun flushParagraph() {
            if (paragraphBuffer.isNotEmpty()) {
                val joined = paragraphBuffer.joinToString(" ").trim()
                if (joined.isNotEmpty()) {
                    blocks.add(BookBlock.Paragraph(parseInlineMarkdown(joined)))
                }
                paragraphBuffer.clear()
            }
        }

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                flushParagraph()
                i++
                continue
            }

            // Image token on its own line
            val imgMatch = imagePlaceholderTokenRegex.matchEntire(trimmed)
            if (imgMatch != null) {
                flushParagraph()
                val key = imgMatch.groupValues[1]
                val dataUri = imagesMap[key]
                if (dataUri != null) {
                    blocks.add(BookBlock.ImageBlock(dataUri))
                }
                i++
                continue
            }

            // Pre-parsed ASCII grid table token
            val asciiTblMatch = asciiTableTokenRegex.matchEntire(trimmed)
            if (asciiTblMatch != null) {
                flushParagraph()
                val idx = asciiTblMatch.groupValues[1].toIntOrNull()
                if (idx != null && idx in asciiTables.indices) {
                    blocks.add(asciiTables[idx])
                }
                i++
                continue
            }

            // GFM Pipe table detection: current line has '|', next line is separator like |---|---
            if (trimmed.contains('|') && i + 1 < lines.size && isGfmTableSeparator(lines[i + 1].trim())) {
                flushParagraph()
                val headerCells = splitGfmRow(trimmed).map { parseInlineMarkdown(it) }
                i += 2 // skip header and separator
                val bodyRows = ArrayList<List<List<TextSpan>>>()
                while (i < lines.size) {
                    val rowLine = lines[i].trim()
                    if (rowLine.isEmpty() || !rowLine.contains('|')) break
                    bodyRows.add(splitGfmRow(rowLine).map { parseInlineMarkdown(it) })
                    i++
                }
                blocks.add(BookBlock.TableBlock(headerCells, bodyRows))
                continue
            }

            // Headings
            val hMatch = headingRegex.matchEntire(trimmed)
            if (hMatch != null) {
                flushParagraph()
                val level = hMatch.groupValues[1].length.coerceIn(1, 6)
                blocks.add(BookBlock.Heading(level, parseInlineMarkdown(hMatch.groupValues[2].trim())))
                i++
                continue
            }

            // Horizontal rule
            if (hrRegex.matches(trimmed)) {
                flushParagraph()
                blocks.add(BookBlock.HorizontalRule)
                i++
                continue
            }

            // Bullet list
            val bMatch = bulletRegex.matchEntire(trimmed)
            if (bMatch != null) {
                flushParagraph()
                blocks.add(BookBlock.BulletListItem(parseInlineMarkdown(bMatch.groupValues[1].trim())))
                i++
                continue
            }

            // Ordered list
            val oMatch = orderedRegex.matchEntire(trimmed)
            if (oMatch != null) {
                flushParagraph()
                val num = oMatch.groupValues[1].toIntOrNull() ?: 1
                blocks.add(BookBlock.OrderedListItem(num, parseInlineMarkdown(oMatch.groupValues[2].trim())))
                i++
                continue
            }

            // Blockquote
            val qMatch = blockquoteRegex.matchEntire(trimmed)
            if (qMatch != null) {
                flushParagraph()
                val quoteText = qMatch.groupValues[1].trim()
                if (quoteText.isNotEmpty()) {
                    blocks.add(BookBlock.BlockQuote(parseInlineMarkdown(quoteText)))
                }
                i++
                continue
            }

            // Check if line contains embedded image token inline
            if (trimmed.contains("[[BOOK_IMG:")) {
                flushParagraph()
                val parts = trimmed.split(Regex("""(?=\[\[BOOK_IMG:)|(?<=]])"""))
                for (part in parts) {
                    val pTrim = part.trim()
                    if (pTrim.isEmpty()) continue
                    val m = imagePlaceholderTokenRegex.matchEntire(pTrim)
                    if (m != null) {
                        imagesMap[m.groupValues[1]]?.let { blocks.add(BookBlock.ImageBlock(it)) }
                    } else {
                        blocks.add(BookBlock.Paragraph(parseInlineMarkdown(pTrim)))
                    }
                }
                i++
                continue
            }

            paragraphBuffer.add(trimmed)
            i++
        }

        flushParagraph()
        return blocks
    }

    private fun replaceImageTagsWithTokens(
        text: String,
        imagesMap: Map<String, String>
    ): String {
        var result = imageIdTagRegex.replace(text) { match ->
            val cleanId = match.groupValues[1].trim()
            if (imagesMap.containsKey(cleanId)) {
                "\n[[BOOK_IMG:$cleanId]]\n"
            } else {
                match.value
            }
        }

        result = imageAnyTagRegex.replace(result) { match ->
            val cleanQuery = match.groupValues[1].trim().lowercase()
            if (imagesMap.containsKey(cleanQuery)) {
                "\n[[BOOK_IMG:$cleanQuery]]\n"
            } else {
                val extensions = listOf("", ".jpg", ".jpeg", ".png", ".webp")
                val found = extensions.firstNotNullOfOrNull { ext ->
                    val trial = cleanQuery + ext
                    if (imagesMap.containsKey(trial)) trial else null
                }
                if (found != null) "\n[[BOOK_IMG:$found]]\n" else match.value
            }
        }
        return result
    }

    private fun extractAsciiTablesAsTokens(text: String): Pair<String, List<BookBlock.TableBlock>> {
        val lines = text.split('\n')
        val out = ArrayList<String>()
        val tables = ArrayList<BookBlock.TableBlock>()
        var inTable = false
        val tableLines = ArrayList<String>()

        for (i in lines.indices) {
            val line = lines[i]
            val trimmed = line.trim()
            if (!inTable) {
                if (trimmed.startsWith("+-") && trimmed.endsWith("+") && trimmed.contains("---")) {
                    inTable = true
                    tableLines.add(trimmed)
                } else {
                    out.add(line)
                }
            } else {
                tableLines.add(trimmed)
                if (trimmed.startsWith("+-") || trimmed.startsWith("+=")) {
                    val nextLine = if (i + 1 < lines.size) lines[i + 1].trim() else ""
                    if (!nextLine.startsWith("|") && !nextLine.startsWith("+-") && !nextLine.startsWith("+=")) {
                        if (tableLines.any { it.contains("|") }) {
                            val tableBlock = convertAsciiGridToTableBlock(tableLines)
                            val tokenIdx = tables.size
                            tables.add(tableBlock)
                            out.add("[[BOOK_TABLE:$tokenIdx]]")
                        } else {
                            out.addAll(tableLines)
                        }
                        inTable = false
                        tableLines.clear()
                    }
                }
            }
        }
        if (tableLines.isNotEmpty()) {
            out.addAll(tableLines)
        }
        return out.joinToString("\n") to tables
    }

    private fun convertAsciiGridToTableBlock(lines: List<String>): BookBlock.TableBlock {
        var rowCells = ArrayList<String>()
        var isFirstRow = true
        var headers: List<List<TextSpan>> = emptyList()
        val bodyRows = ArrayList<List<List<TextSpan>>>()

        for (line in lines) {
            if (line.startsWith("+-") || line.startsWith("+=")) {
                if (rowCells.isNotEmpty()) {
                    val parsedRow = rowCells.map { parseInlineMarkdown(it.trim()) }
                    if (isFirstRow) {
                        headers = parsedRow
                        isFirstRow = false
                    } else {
                        bodyRows.add(parsedRow)
                    }
                    rowCells = ArrayList()
                }
            } else if (line.startsWith("|")) {
                val endIdx = if (line.endsWith("|")) line.length - 1 else line.length
                val inner = if (endIdx >= 1) line.substring(1, endIdx) else ""
                val parts = inner.split('|')
                if (rowCells.isEmpty()) {
                    rowCells = ArrayList(parts.map { it.trim() })
                } else {
                    for (idx in parts.indices) {
                        val partTrim = parts[idx].trim()
                        if (idx < rowCells.size) {
                            if (partTrim.isNotEmpty()) {
                                rowCells[idx] = if (rowCells[idx].isEmpty()) partTrim else "${rowCells[idx]} $partTrim"
                            }
                        } else {
                            rowCells.add(partTrim)
                        }
                    }
                }
            }
        }
        return BookBlock.TableBlock(headers, bodyRows)
    }

    private fun autoFormatTextOnly(rawText: String): String {
        val (withTables, _) = extractAsciiTablesAsTokens(rawText)
        return applyAutoFormatLines(withTables)
    }

    private fun applyAutoFormatLines(text: String): String {
        val lines = text.split('\n')
        var isFirstNonEmptyLine = true
        val formattedLines = ArrayList<String>(lines.size)

        for (i in lines.indices) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                formattedLines.add(line)
                continue
            }

            if (
                trimmed.contains("|") ||
                dashLineRegex.containsMatchIn(trimmed) ||
                trimmed.startsWith("<") ||
                trimmed.startsWith("[IMAGEN:", ignoreCase = true) ||
                trimmed.startsWith("[Insertar imagen:", ignoreCase = true) ||
                trimmed.startsWith("[[BOOK_IMG:") ||
                trimmed.startsWith("[[BOOK_TABLE:")
            ) {
                isFirstNonEmptyLine = false
                formattedLines.add(line)
                continue
            }

            if (isFirstNonEmptyLine) {
                isFirstNonEmptyLine = false
                if (!trimmed.startsWith("#")) {
                    formattedLines.add("# $trimmed")
                } else {
                    formattedLines.add(line)
                }
                continue
            }

            if (!trimmed.startsWith("#")) {
                val prevLineEmpty = (i == 0 || lines[i - 1].trim().isEmpty())
                val isShort = trimmed.isNotEmpty() && trimmed.length < 100
                val noEndsWithPunctuation = !trailingPunctuationRegex.containsMatchIn(trimmed)
                if (prevLineEmpty && isShort && noEndsWithPunctuation) {
                    formattedLines.add("## $trimmed")
                    continue
                }
            }

            formattedLines.add(line)
        }
        return formattedLines.joinToString("\n")
    }

    private fun isGfmTableSeparator(line: String): Boolean {
        if (!line.contains('-')) return false
        val stripped = line.trim('|').trim()
        if (stripped.isEmpty()) return false
        val cols = stripped.split('|')
        return cols.all { col ->
            val c = col.trim()
            c.isNotEmpty() && c.all { it == '-' || it == ':' } && c.count { it == '-' } >= 2
        }
    }

    private fun splitGfmRow(line: String): List<String> {
        var trimmed = line.trim()
        if (trimmed.startsWith("|")) trimmed = trimmed.substring(1)
        if (trimmed.endsWith("|")) trimmed = trimmed.substring(0, trimmed.length - 1)
        return trimmed.split('|').map { it.trim() }
    }

    fun parseInlineMarkdown(input: String): List<TextSpan> {
        if (input.isEmpty()) return emptyList()
        val spans = ArrayList<TextSpan>()
        val tokenRegex = Regex("""(\*\*\*[^*]+\*\*\*|\*\*[^*]+\*\*|__[^_]+__|(?<!\*)\*[^*]+\*(?!\*)|(?<!_)_[^_]+_(?!_)|`[^`]+`)""")
        var lastIndex = 0

        for (match in tokenRegex.findAll(input)) {
            if (match.range.first > lastIndex) {
                spans.add(TextSpan(input.substring(lastIndex, match.range.first)))
            }
            val token = match.value
            when {
                token.startsWith("***") && token.endsWith("***") && token.length > 6 -> {
                    spans.add(TextSpan(token.substring(3, token.length - 3), bold = true, italic = true))
                }
                token.startsWith("**") && token.endsWith("**") && token.length > 4 -> {
                    spans.add(TextSpan(token.substring(2, token.length - 2), bold = true))
                }
                token.startsWith("__") && token.endsWith("__") && token.length > 4 -> {
                    spans.add(TextSpan(token.substring(2, token.length - 2), bold = true))
                }
                token.startsWith("*") && token.endsWith("*") && token.length > 2 -> {
                    spans.add(TextSpan(token.substring(1, token.length - 1), italic = true))
                }
                token.startsWith("_") && token.endsWith("_") && token.length > 2 -> {
                    spans.add(TextSpan(token.substring(1, token.length - 2), italic = true))
                }
                token.startsWith("`") && token.endsWith("`") && token.length > 2 -> {
                    spans.add(TextSpan(token.substring(1, token.length - 1), code = true))
                }
                else -> spans.add(TextSpan(token))
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < input.length) {
            spans.add(TextSpan(input.substring(lastIndex)))
        }
        return spans
    }
}
