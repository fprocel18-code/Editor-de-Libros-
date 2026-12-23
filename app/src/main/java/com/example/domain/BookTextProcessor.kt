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
    private val sanitizeFileNameRegex = Regex("""[/\\?%*:|"<>]""")
    private val linePrefixCleanRegex = Regex("""^(?:#{1,6}\s*|[-*+]\s+|\d+\.\s+|>\s*)""")
    private val inlineTokenRegex =
        Regex("""(\*\*\*[^*]+\*\*\*|\*\*[^*]+\*\*|__[^_]+__|(?<!\*)\*[^*]+\*(?!\*)|(?<!_)_[^_]+_(?!_)|`[^`]+`)""")
    private val inlineImageTokenSplitRegex = Regex("""(?=\[\[BOOK_IMG:)|(?<=]])""")
    private val linkedExternalMarkdownImageRegex =
        Regex("""\[\s*!\s*\[(?:[^\]\r\n]|\r?\n(?!\r?\n)){0,500}\]\s*\(\s*https?://[^)\s]+\s*\)\s*\]\s*\(\s*https?://[^)\s]+\s*\)""")
    private val externalMarkdownImageRegex =
        Regex("""!\s*\[(?:[^\]\r\n]|\r?\n(?!\r?\n)){0,500}\]\s*\(\s*https?://[^)\s]+\s*\)""")
    private val citeTagRegex =
        Regex("""[ \t]*<\s*(?:cite|image_group)\b[^>]{0,600}(?:/>|>[\s\S]{0,600}?<\s*/\s*(?:cite|image_group)\s*>)""", RegexOption.IGNORE_CASE)
    private val puaCiteChipRegex =
        Regex("""[ \t]*[\uE200-\uE20F][^\uE200-\uE20F]{0,300}[\uE200-\uE20F]""")
    private val bareOpenAiImageUrlRegex =
        Regex("""[ \t]*\(?\s*https?://images\.openai\.com/[^\s)<>]+\s*\)?""", RegexOption.IGNORE_CASE)
    private val whitespaceOnlyLineRegex = Regex("""(?m)^[ \t]+$""")
    private val multiBlankLinesRegex = Regex("""\n{3,}""")

    fun sanitizeBookFileName(title: String): String {
        val trimmed = title.trim()
        val base = trimmed.ifEmpty { "Mi_Libro_Generado" }
        return base.replace(sanitizeFileNameRegex, "-")
    }

    /**
     * Zero-allocation equivalent of [CharSequence.trim].length.
     */
    fun trimmedLengthFast(text: CharSequence): Int {
        var start = 0
        var end = text.length - 1
        while (start <= end && text[start].isWhitespace()) start++
        while (end >= start && text[end].isWhitespace()) end--
        return (end - start + 1).coerceAtLeast(0)
    }

    /**
     * Zero-allocation word counter replacing String.trim().split(Regex("\\s+")).size.
     */
    fun countWordsFast(text: CharSequence): Int {
        val len = text.length
        var words = 0
        var inWord = false
        for (i in 0 until len) {
            if (text[i].isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                words++
            }
        }
        return words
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
            val trimmedLength = trimmedLengthFast(chapter.textValue.text)
            if (trimmedLength > 0) {
                estimatedPages += ceil(trimmedLength / charsPerPage).toInt()
            }
        }
        return if (estimatedPages > 0) estimatedPages else 1
    }

    fun calculateEstimatedPagesFromTrimmedLengths(
        trimmedLengths: Iterable<Int>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?
    ): Int {
        val safeFont = fontSizePt.coerceIn(8, 32)
        val charsPerPage = 500000.0 / (safeFont * safeFont)
        var estimatedPages = if (includeCover && !coverDataUri.isNullOrBlank()) 1 else 0
        for (len in trimmedLengths) {
            if (len > 0) {
                estimatedPages += ceil(len / charsPerPage).toInt()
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
        if (!text.contains("({") && !promptRegex.containsMatchIn(text)) return text to cursorPosition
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
            if (original.isEmpty() || !original.contains(findText, ignoreCase = !matchCase)) {
                chapter
            } else {
                var chapterMatches = 0
                val replaced = regex.replace(original) {
                    chapterMatches++
                    Regex.escapeReplacement(replaceText)
                }
                if (chapterMatches > 0) {
                    totalReplacements += chapterMatches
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

    fun cleanVisualJunkInText(text: String): Pair<String, Int> {
        if (text.isEmpty()) return text to 0
        val hasCandidate = text.contains("http", ignoreCase = true) ||
            text.contains("<cite", ignoreCase = true) ||
            text.contains("<image_group", ignoreCase = true) ||
            text.any { it in '\uE200'..'\uE20F' }
        if (!hasCandidate) return text to 0

        var removedCount = 0
        var working = text

        fun stripPattern(regex: Regex) {
            if (!regex.containsMatchIn(working)) return
            working = regex.replace(working) {
                removedCount++
                ""
            }
        }

        stripPattern(linkedExternalMarkdownImageRegex)
        stripPattern(externalMarkdownImageRegex)
        stripPattern(citeTagRegex)
        stripPattern(puaCiteChipRegex)
        stripPattern(bareOpenAiImageUrlRegex)

        if (removedCount == 0) return text to 0

        working = working.replace("\r\n", "\n")
        working = whitespaceOnlyLineRegex.replace(working, "")
        working = multiBlankLinesRegex.replace(working, "\n\n")
        if (text.isNotEmpty() && !text[0].isWhitespace()) {
            working = working.trimStart('\n')
        }
        return working to removedCount
    }

    fun cleanVisualJunkInChapters(
        chapters: List<ChapterState>
    ): Pair<List<ChapterState>, Int> {
        var totalRemoved = 0
        val updated = chapters.map { chapter ->
            val original = chapter.textValue.text
            val (cleaned, removedHere) = cleanVisualJunkInText(original)
            if (removedHere > 0 && cleaned != original) {
                totalRemoved += removedHere
                val safeSelection = chapter.textValue.selection.let { sel ->
                    TextRange(
                        sel.start.coerceAtMost(cleaned.length),
                        sel.end.coerceAtMost(cleaned.length)
                    )
                }
                chapter.copy(
                    textValue = chapter.textValue.copy(
                        text = cleaned,
                        selection = safeSelection
                    )
                )
            } else {
                chapter
            }
        }
        return updated to totalRemoved
    }

    /**
     * Lazily scans from the start of [rawText] without allocating or formatting the entire chapter.
     * Stops as soon as the first heading (explicit `#` or auto-detected title/subtitle) is found.
     */
    fun extractFirstHeadingTitle(rawText: String, fallback: String): String {
        val headingResult = extractFirstHeadingTitleWithEndOffset(rawText)
        return headingResult?.first ?: fallback
    }

    private fun extractFirstHeadingTitleWithEndOffset(rawText: String): Pair<String, Int>? {
        val len = rawText.length
        if (len == 0) return null

        var offset = 0
        var isFirstNonEmptyLine = true
        var prevLineEmpty = true
        var inAsciiTable = false

        while (offset <= len) {
            val nl = rawText.indexOf('\n', offset)
            val lineEnd = if (nl < 0) len else nl
            val trimmed = trimRange(rawText, offset, lineEnd)

            if (trimmed.isEmpty()) {
                prevLineEmpty = true
                if (nl < 0) break
                offset = nl + 1
                continue
            }

            if (inAsciiTable) {
                if (trimmed.startsWith("+-") || trimmed.startsWith("+=")) {
                    val nextLineTrimmed = if (nl >= 0) {
                        val nextNl = rawText.indexOf('\n', nl + 1)
                        val nextEnd = if (nextNl < 0) len else nextNl
                        trimRange(rawText, nl + 1, nextEnd)
                    } else {
                        ""
                    }
                    if (!nextLineTrimmed.startsWith("|") &&
                        !nextLineTrimmed.startsWith("+-") &&
                        !nextLineTrimmed.startsWith("+=")
                    ) {
                        inAsciiTable = false
                    }
                }
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                if (nl < 0) break
                offset = nl + 1
                continue
            }

            if (trimmed.startsWith("+-") && trimmed.endsWith("+") && trimmed.contains("---")) {
                inAsciiTable = true
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                if (nl < 0) break
                offset = nl + 1
                continue
            }

            val explicitHeading = if (trimmed.startsWith("#")) headingRegex.matchEntire(trimmed) else null
            if (explicitHeading != null) {
                val clean = stripInlineMarkdownFast(explicitHeading.groupValues[2].trim())
                if (clean.isNotEmpty()) return clean to lineEnd
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                if (nl < 0) break
                offset = nl + 1
                continue
            }

            if (isSkippableNonHeadingTrimmed(trimmed)) {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                if (nl < 0) break
                offset = nl + 1
                continue
            }

            if (isFirstNonEmptyLine) {
                val clean = stripInlineMarkdownFast(trimmed)
                if (clean.isNotEmpty()) return clean to lineEnd
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                if (nl < 0) break
                offset = nl + 1
                continue
            }

            val isShort = trimmed.length < 100
            val noTrailingPunct = !endsWithHeadingStopPunctuation(trimmed)
            if (prevLineEmpty && isShort && noTrailingPunct) {
                val clean = stripInlineMarkdownFast(trimmed)
                if (clean.isNotEmpty()) return clean to lineEnd
            }

            prevLineEmpty = false
            if (nl < 0) break
            offset = nl + 1
        }
        return null
    }

    fun resolveAutoChapterTitle(
        previousText: String,
        newText: String,
        currentCustomTitle: String
    ): String {
        val isPasteOrMajorChange = (newText.length - previousText.length) >= 6 || previousText.isBlank()
        // Fast O(1) path for routine typing deep inside an existing chapter
        if (!isPasteOrMajorChange && currentCustomTitle.isNotBlank() && previousText.isNotEmpty()) {
            val prevHeading = extractFirstHeadingTitleWithEndOffset(previousText)
            if (prevHeading != null) {
                val endOffset = prevHeading.second
                if (newText.length > endOffset &&
                    previousText.regionMatches(0, newText, 0, (endOffset + 1).coerceAtMost(previousText.length))
                ) {
                    return currentCustomTitle
                }
            }
        }

        val oldDetected = extractFirstHeadingTitle(previousText, "")
        val newDetected = extractFirstHeadingTitle(newText, "")
        val wasAutoSynced = currentCustomTitle.isBlank() || currentCustomTitle == oldDetected
        return when {
            newDetected.isNotEmpty() && (wasAutoSynced || isPasteOrMajorChange) -> newDetected
            newDetected.isEmpty() && currentCustomTitle == oldDetected -> ""
            else -> currentCustomTitle
        }
    }

    fun parseChapterBlocks(
        rawText: String,
        imagesMap: Map<String, String>
    ): List<BookBlock> {
        val textWithImages = if (imagesMap.isEmpty()) rawText else replaceImageTagsWithTokens(rawText, imagesMap)
        val (textWithAsciiTables, asciiTables) = if (textWithImages.contains("+-")) {
            extractAsciiTablesAsTokens(textWithImages)
        } else {
            textWithImages to emptyList()
        }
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
            if (trimmed.startsWith("[[BOOK_IMG:")) {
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
            }

            // Pre-parsed ASCII grid table token
            if (trimmed.startsWith("[[BOOK_TABLE:")) {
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
            if (trimmed.startsWith('#')) {
                val hMatch = headingRegex.matchEntire(trimmed)
                if (hMatch != null) {
                    flushParagraph()
                    val level = hMatch.groupValues[1].length.coerceIn(1, 6)
                    blocks.add(BookBlock.Heading(level, parseInlineMarkdown(hMatch.groupValues[2].trim())))
                    i++
                    continue
                }
            }

            // Horizontal rule
            if ((trimmed.startsWith('-') || trimmed.startsWith('_') || trimmed.startsWith('*')) &&
                hrRegex.matches(trimmed)
            ) {
                flushParagraph()
                blocks.add(BookBlock.HorizontalRule)
                i++
                continue
            }

            // Bullet list
            if (trimmed[0] == '-' || trimmed[0] == '*' || trimmed[0] == '+') {
                val bMatch = bulletRegex.matchEntire(trimmed)
                if (bMatch != null) {
                    flushParagraph()
                    blocks.add(BookBlock.BulletListItem(parseInlineMarkdown(bMatch.groupValues[1].trim())))
                    i++
                    continue
                }
            }

            // Ordered list
            if (trimmed[0].isDigit()) {
                val oMatch = orderedRegex.matchEntire(trimmed)
                if (oMatch != null) {
                    flushParagraph()
                    val num = oMatch.groupValues[1].toIntOrNull() ?: 1
                    blocks.add(BookBlock.OrderedListItem(num, parseInlineMarkdown(oMatch.groupValues[2].trim())))
                    i++
                    continue
                }
            }

            // Blockquote
            if (trimmed[0] == '>') {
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
            }

            // Check if line contains embedded image token inline
            if (trimmed.contains("[[BOOK_IMG:")) {
                flushParagraph()
                val parts = trimmed.split(inlineImageTokenSplitRegex)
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
        if (!text.contains('[')) return text
        var result = if (text.contains("IMAGEN:", ignoreCase = true)) {
            imageIdTagRegex.replace(text) { match ->
                val cleanId = match.groupValues[1].trim()
                if (imagesMap.containsKey(cleanId)) {
                    "\n[[BOOK_IMG:$cleanId]]\n"
                } else {
                    match.value
                }
            }
        } else {
            text
        }

        if (result.contains("imagen:", ignoreCase = true)) {
            val extensions = arrayOf("", ".jpg", ".jpeg", ".png", ".webp")
            result = imageAnyTagRegex.replace(result) { match ->
                val cleanQuery = match.groupValues[1].trim().lowercase()
                if (imagesMap.containsKey(cleanQuery)) {
                    "\n[[BOOK_IMG:$cleanQuery]]\n"
                } else {
                    var found: String? = null
                    for (ext in extensions) {
                        val trial = cleanQuery + ext
                        if (imagesMap.containsKey(trial)) {
                            found = trial
                            break
                        }
                    }
                    if (found != null) "\n[[BOOK_IMG:$found]]\n" else match.value
                }
            }
        }
        return result
    }

    private fun extractAsciiTablesAsTokens(text: String): Pair<String, List<BookBlock.TableBlock>> {
        val lines = text.split('\n')
        val out = ArrayList<String>(lines.size)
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

    private fun applyAutoFormatLines(text: String): String {
        val len = text.length
        if (len == 0) return text
        val sb = StringBuilder(len + 64)
        var offset = 0
        var isFirstNonEmptyLine = true
        var prevLineEmpty = true

        while (offset <= len) {
            val nl = text.indexOf('\n', offset)
            val lineEnd = if (nl < 0) len else nl
            val trimmed = trimRange(text, offset, lineEnd)

            if (trimmed.isEmpty()) {
                sb.append(text, offset, lineEnd)
                prevLineEmpty = true
            } else if (isSkippableNonHeadingTrimmed(trimmed)) {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                sb.append(text, offset, lineEnd)
            } else if (isFirstNonEmptyLine) {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                if (!trimmed.startsWith("#")) {
                    sb.append("# ").append(trimmed)
                } else {
                    sb.append(text, offset, lineEnd)
                }
            } else if (!trimmed.startsWith("#")) {
                val isShort = trimmed.length < 100
                val noEndsWithPunctuation = !endsWithHeadingStopPunctuation(trimmed)
                if (prevLineEmpty && isShort && noEndsWithPunctuation) {
                    sb.append("## ").append(trimmed)
                } else {
                    sb.append(text, offset, lineEnd)
                }
                prevLineEmpty = false
            } else {
                prevLineEmpty = false
                sb.append(text, offset, lineEnd)
            }

            if (nl < 0) break
            sb.append('\n')
            offset = nl + 1
        }
        return sb.toString()
    }

    enum class EditorLineRole {
        NORMAL,
        HEADING_1,
        HEADING_2,
        HEADING_3,
        LIST_ITEM,
        BLOCKQUOTE,
        HORIZONTAL_RULE,
        IMAGE_TAG,
        TABLE_LINE
    }

    data class EditorLineClassification(
        val startIndex: Int,
        val endIndex: Int,
        val role: EditorLineRole,
        val markerPrefixLength: Int = 0
    )

    fun classifyLinesForEditor(rawText: String): List<EditorLineClassification> {
        if (rawText.isEmpty()) return emptyList()
        return classifyLinesInWindow(rawText, 0, rawText.length)
    }

    /**
     * Classifies lines intersecting [[windowStart], [windowEnd]] with zero full-document `split('\n')` allocations.
     */
    fun classifyLinesInWindow(
        rawText: CharSequence,
        windowStart: Int,
        windowEnd: Int
    ): List<EditorLineClassification> {
        val len = rawText.length
        if (len == 0) return emptyList()
        val safeWinStart = windowStart.coerceIn(0, len)
        val safeWinEnd = windowEnd.coerceIn(safeWinStart, len)

        // Snap scanStart back to the start of the line before safeWinStart so prevLineEmpty is exact
        var scanStart = if (safeWinStart == 0) 0 else {
            val prevNl = rawText.lastIndexOf('\n', safeWinStart - 1)
            if (prevNl < 0) 0 else prevNl + 1
        }
        var isFirstNonEmptyLine = true
        var prevLineEmpty = true

        if (scanStart > 0) {
            // Scan if there was any non-empty line before scanStart (stops at very first non-empty char!)
            var checkIdx = 0
            while (checkIdx < scanStart) {
                if (!rawText[checkIdx].isWhitespace()) {
                    isFirstNonEmptyLine = false
                    break
                }
                checkIdx++
            }
            // Check previous line emptiness immediately preceding scanStart
            val prevLineStart = rawText.lastIndexOf('\n', (scanStart - 2).coerceAtLeast(0)).let {
                if (scanStart <= 1 || it < 0) 0 else it + 1
            }
            prevLineEmpty = isWhitespaceRange(rawText, prevLineStart, scanStart - 1)
            // Back up one line if inside a potential ASCII table
            if (!prevLineEmpty) {
                scanStart = prevLineStart
                val beforePrevStart = rawText.lastIndexOf('\n', (scanStart - 2).coerceAtLeast(0)).let {
                    if (scanStart <= 1 || it < 0) 0 else it + 1
                }
                prevLineEmpty = if (scanStart == 0) true else isWhitespaceRange(rawText, beforePrevStart, scanStart - 1)
            }
        }

        val estimatedLines = ((safeWinEnd - scanStart) / 36).coerceIn(16, 4096)
        val result = ArrayList<EditorLineClassification>(estimatedLines)
        var offset = scanStart
        var inAsciiTable = false

        while (offset <= len) {
            val nl = rawText.indexOf('\n', offset)
            val lineEnd = if (nl < 0) len else nl
            val lineStart = offset

            if (lineStart > safeWinEnd) break

            val trimmed = trimRange(rawText, lineStart, lineEnd)
            val roleObj: EditorLineClassification

            if (trimmed.isEmpty()) {
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.NORMAL)
                prevLineEmpty = true
            } else if (inAsciiTable) {
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.TABLE_LINE)
                if (trimmed.startsWith("+-") || trimmed.startsWith("+=")) {
                    val nextLineTrimmed = if (nl >= 0) {
                        val nextNl = rawText.indexOf('\n', nl + 1)
                        val nextEnd = if (nextNl < 0) len else nextNl
                        trimRange(rawText, nl + 1, nextEnd)
                    } else {
                        ""
                    }
                    if (!nextLineTrimmed.startsWith("|") &&
                        !nextLineTrimmed.startsWith("+-") &&
                        !nextLineTrimmed.startsWith("+=")
                    ) {
                        inAsciiTable = false
                    }
                }
                isFirstNonEmptyLine = false
                prevLineEmpty = false
            } else if (trimmed.startsWith("+-") && trimmed.endsWith("+") && trimmed.contains("---")) {
                inAsciiTable = true
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.TABLE_LINE)
            } else if (trimmed.startsWith("[IMAGEN:", ignoreCase = true) ||
                trimmed.startsWith("[Insertar imagen:", ignoreCase = true)
            ) {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.IMAGE_TAG)
            } else if ((trimmed[0] == '-' || trimmed[0] == '_' || trimmed[0] == '*') && hrRegex.matches(trimmed)) {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.HORIZONTAL_RULE)
            } else if (trimmed.contains('|') || (trimmed[0] == '-' && dashLineRegex.containsMatchIn(trimmed))) {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.TABLE_LINE)
            } else if (trimmed[0] == '#') {
                val explicitHeading = headingRegex.matchEntire(trimmed)
                if (explicitHeading != null) {
                    isFirstNonEmptyLine = false
                    prevLineEmpty = false
                    val level = explicitHeading.groupValues[1].length
                    val role = when (level) {
                        1 -> EditorLineRole.HEADING_1
                        2 -> EditorLineRole.HEADING_2
                        else -> EditorLineRole.HEADING_3
                    }
                    var leadingSpaces = 0
                    while (lineStart + leadingSpaces < lineEnd && rawText[lineStart + leadingSpaces] != '#') {
                        leadingSpaces++
                    }
                    val hashesEnd = leadingSpaces + explicitHeading.groupValues[1].length
                    val prefixLen = if (lineStart + hashesEnd < lineEnd && rawText[lineStart + hashesEnd] == ' ') {
                        hashesEnd + 1
                    } else {
                        hashesEnd
                    }
                    roleObj = EditorLineClassification(lineStart, lineEnd, role, prefixLen)
                } else {
                    isFirstNonEmptyLine = false
                    prevLineEmpty = false
                    roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.NORMAL)
                }
            } else if (((trimmed[0] == '-' || trimmed[0] == '*' || trimmed[0] == '+') && bulletRegex.matches(trimmed)) ||
                (trimmed[0].isDigit() && orderedRegex.matches(trimmed))
            ) {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.LIST_ITEM)
            } else if (trimmed[0] == '>' && blockquoteRegex.matches(trimmed)) {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.BLOCKQUOTE)
            } else if (trimmed[0] == '<') {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.NORMAL)
            } else if (isFirstNonEmptyLine) {
                isFirstNonEmptyLine = false
                prevLineEmpty = false
                roleObj = EditorLineClassification(lineStart, lineEnd, EditorLineRole.HEADING_1)
            } else {
                val isShort = trimmed.length < 100
                val noEndsWithPunctuation = !endsWithHeadingStopPunctuation(trimmed)
                val role = if (prevLineEmpty && isShort && noEndsWithPunctuation) {
                    EditorLineRole.HEADING_2
                } else {
                    EditorLineRole.NORMAL
                }
                prevLineEmpty = false
                roleObj = EditorLineClassification(lineStart, lineEnd, role)
            }

            if (lineEnd >= safeWinStart) {
                result.add(roleObj)
            }

            if (nl < 0) break
            offset = nl + 1
        }

        return result
    }

    fun applyLinePrefixToCurrentLine(
        value: TextFieldValue,
        prefix: String
    ): TextFieldValue {
        val text = value.text
        val cursor = value.selection.start.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)).let { idx ->
            if (cursor == 0 || idx < 0) 0 else idx + 1
        }
        val lineEnd = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val cleanLine = line.replace(linePrefixCleanRegex, "")

        val alreadyHasSamePrefix = prefix.isNotEmpty() && line.startsWith(prefix)
        val replacement = if (alreadyHasSamePrefix) cleanLine else "$prefix$cleanLine"
        val newText = text.substring(0, lineStart) + replacement + text.substring(lineEnd)
        val delta = replacement.length - line.length
        val newCursor = (cursor + delta).coerceIn(lineStart, lineStart + replacement.length)
        return TextFieldValue(newText, TextRange(newCursor))
    }

    fun wrapSelectionWithMarkers(
        value: TextFieldValue,
        openMarker: String,
        closeMarker: String = openMarker,
        placeholder: String = "texto"
    ): TextFieldValue {
        val text = value.text
        val start = min(value.selection.start, value.selection.end).coerceIn(0, text.length)
        val end = maxOf(value.selection.start, value.selection.end).coerceIn(0, text.length)
        return if (start == end) {
            val inserted = "$openMarker$placeholder$closeMarker"
            val newText = text.substring(0, start) + inserted + text.substring(end)
            TextFieldValue(
                text = newText,
                selection = TextRange(start + openMarker.length, start + openMarker.length + placeholder.length)
            )
        } else {
            val selected = text.substring(start, end)
            val alreadyWrapped = selected.startsWith(openMarker) &&
                selected.endsWith(closeMarker) &&
                selected.length >= openMarker.length + closeMarker.length
            if (alreadyWrapped) {
                val unwrapped = selected.substring(openMarker.length, selected.length - closeMarker.length)
                val newText = text.substring(0, start) + unwrapped + text.substring(end)
                TextFieldValue(newText, TextRange(start, start + unwrapped.length))
            } else {
                val wrapped = "$openMarker$selected$closeMarker"
                val newText = text.substring(0, start) + wrapped + text.substring(end)
                TextFieldValue(newText, TextRange(start + openMarker.length, start + openMarker.length + selected.length))
            }
        }
    }

    fun insertBlockSnippetAtCursor(
        value: TextFieldValue,
        snippet: String
    ): TextFieldValue {
        val text = value.text
        val start = min(value.selection.start, value.selection.end).coerceIn(0, text.length)
        val end = maxOf(value.selection.start, value.selection.end).coerceIn(0, text.length)
        val prefixBreak = if (start > 0 && text[start - 1] != '\n') "\n\n" else if (start > 1 && text[start - 2] != '\n') "\n" else ""
        val suffixBreak = if (end < text.length && text[end] != '\n') "\n\n" else "\n"
        val fullInsert = "$prefixBreak$snippet$suffixBreak"
        val newText = text.substring(0, start) + fullInsert + text.substring(end)
        val cursor = (start + fullInsert.length).coerceIn(0, newText.length)
        return TextFieldValue(newText, TextRange(cursor))
    }

    fun applyAutoFormatToFullText(rawText: String): String {
        return applyAutoFormatLines(rawText)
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
        if (!hasInlineDelimiter(input)) return listOf(TextSpan(input))

        val spans = ArrayList<TextSpan>()
        var lastIndex = 0

        for (match in inlineTokenRegex.findAll(input)) {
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
                    spans.add(TextSpan(token.substring(1, token.length - 1), italic = true))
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

    private fun stripInlineMarkdownFast(input: String): String {
        if (!hasInlineDelimiter(input)) return input
        return buildString(input.length) {
            for (span in parseInlineMarkdown(input)) {
                append(span.text)
            }
        }
    }

    fun hasInlineDelimiter(text: CharSequence): Boolean {
        for (i in 0 until text.length) {
            val c = text[i]
            if (c == '*' || c == '_' || c == '`') return true
        }
        return false
    }

    private fun isSkippableNonHeadingTrimmed(trimmed: String): Boolean {
        if (trimmed.contains('|')) return true
        val first = trimmed[0]
        if (first == '<') return true
        if ((first == '-' || first == '_' || first == '*') && hrRegex.matches(trimmed)) return true
        if ((first == '|' || first == '-') && dashLineRegex.containsMatchIn(trimmed)) return true
        if (first == '[') {
            if (trimmed.startsWith("[IMAGEN:", ignoreCase = true) ||
                trimmed.startsWith("[Insertar imagen:", ignoreCase = true) ||
                trimmed.startsWith("[[BOOK_IMG:") ||
                trimmed.startsWith("[[BOOK_TABLE:")
            ) {
                return true
            }
        }
        if ((first == '-' || first == '*' || first == '+') && bulletRegex.matches(trimmed)) return true
        if (first.isDigit() && orderedRegex.matches(trimmed)) return true
        if (first == '>' && blockquoteRegex.matches(trimmed)) return true
        return false
    }

    private fun endsWithHeadingStopPunctuation(trimmed: String): Boolean {
        if (trimmed.isEmpty()) return false
        val last = trimmed[trimmed.length - 1]
        return last == '.' || last == ':' || last == ';' || last == '?' || last == '!'
    }

    private fun trimRange(source: CharSequence, start: Int, end: Int): String {
        var s = start
        var e = end - 1
        while (s <= e && source[s].isWhitespace()) s++
        while (e >= s && source[e].isWhitespace()) e--
        return if (s > e) "" else source.subSequence(s, e + 1).toString()
    }

    private fun isWhitespaceRange(source: CharSequence, start: Int, end: Int): Boolean {
        for (i in start until end) {
            if (!source[i].isWhitespace()) return false
        }
        return true
    }
}
