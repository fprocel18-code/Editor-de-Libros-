package com.example.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import com.example.domain.BookTextProcessor
import com.example.model.BookBlock
import com.example.model.ChapterState
import com.example.model.TextSpan
import com.example.util.ImageUtils
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

object PdfBookExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_LEFT = 50f
    private const val MARGIN_RIGHT = 50f
    private const val MARGIN_TOP = 60f
    private const val MARGIN_BOTTOM = 60f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN_LEFT - MARGIN_RIGHT
    private const val MAX_Y = PAGE_HEIGHT - MARGIN_BOTTOM

    fun export(
        outputFile: File,
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?
    ) {
        val nonEmptyChapters = chapters.filter { BookTextProcessor.trimmedLengthFast(it.textValue.text) > 0 }
        val document = PdfDocument()
        var pageNumber = 1

        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        val basePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = fontSizePt.toFloat()
            typeface = Typeface.SERIF
        }
        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val quotePaint = TextPaint(basePaint).apply {
            color = Color.parseColor("#475569")
        }
        val quoteBarPaint = Paint().apply {
            color = Color.parseColor("#94A3B8")
            strokeWidth = 2.5f
        }
        val hrPaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }

        val tableFontSize = (fontSizePt - 1f).coerceIn(8f, 14f)
        val tableHeaderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = tableFontSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tableBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = tableFontSize
            typeface = Typeface.SANS_SERIF
        }
        val tableBorderPaint = Paint().apply {
            color = Color.parseColor("#334155")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val tableHeaderBgPaint = Paint().apply {
            color = Color.parseColor("#F1F5F9")
            style = Paint.Style.FILL
        }

        val h1Color = Color.parseColor("#1A365D")
        val h2Color = Color.parseColor("#2D3748")

        try {
            if (includeCover && !coverDataUri.isNullOrBlank()) {
                val coverBitmap = ImageUtils.decodeDataUriToBoundedBitmap(coverDataUri, maxDimension = 1800)
                if (coverBitmap != null) {
                    val coverPageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber++).create()
                    val coverPage = document.startPage(coverPageInfo)
                    val dest = RectF(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat())
                    coverPage.canvas.drawBitmap(coverBitmap, null, dest, bitmapPaint)
                    document.finishPage(coverPage)
                    coverBitmap.recycle()
                }
            }

            var currentPage: PdfDocument.Page? = null
            var canvas: Canvas? = null
            var cursorY = MARGIN_TOP

            fun startNewPage() {
                currentPage?.let { document.finishPage(it) }
                val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber++).create()
                val page = document.startPage(info)
                currentPage = page
                canvas = page.canvas
                cursorY = MARGIN_TOP
            }

            fun ensureSpace(neededHeight: Float) {
                if (currentPage == null) {
                    startNewPage()
                } else if (cursorY + neededHeight > MAX_Y && cursorY > MARGIN_TOP + 1f) {
                    startNewPage()
                }
            }

            for ((chapterIndex, chapter) in nonEmptyChapters.withIndex()) {
                startNewPage()
                val blocks = BookTextProcessor.parseChapterBlocks(chapter.textValue.text, chapter.images)

                for (block in blocks) {
                    when (block) {
                        is BookBlock.Heading -> {
                            val (sizeDelta, colorInt, spaceBefore, spaceAfter) = when (block.level) {
                                1 -> HeadingStyle(12f, h1Color, 15f, 10f)
                                2 -> HeadingStyle(6f, h2Color, 12f, 6f)
                                else -> HeadingStyle(2f, h2Color, 10f, 4f)
                            }
                            headingPaint.color = colorInt
                            headingPaint.textSize = fontSizePt + sizeDelta

                            val layout = buildStaticLayout(
                                spansToSpannable(block.spans, forceBold = true),
                                headingPaint,
                                CONTENT_WIDTH.toInt(),
                                1.15f
                            )
                            val needed = spaceBefore + layout.height + spaceAfter + fontSizePt * 2f
                            ensureSpace(needed.coerceAtMost(MAX_Y - MARGIN_TOP))
                            cursorY += spaceBefore
                            canvas?.let { c ->
                                c.save()
                                c.translate(MARGIN_LEFT, cursorY)
                                layout.draw(c)
                                c.restore()
                            }
                            cursorY += layout.height + spaceAfter
                        }

                        is BookBlock.Paragraph -> {
                            val layout = buildStaticLayout(
                                spansToSpannable(block.spans),
                                basePaint,
                                CONTENT_WIDTH.toInt(),
                                1.15f
                            )
                            val spacingAfter = (fontSizePt - 2f).coerceAtLeast(6f)
                            drawPaginatedLayout(
                                layout = layout,
                                xOffset = MARGIN_LEFT,
                                getCursorY = { cursorY },
                                setCursorY = { cursorY = it },
                                getCanvas = { canvas },
                                startNewPage = ::startNewPage
                            )
                            cursorY += spacingAfter
                        }

                        is BookBlock.BulletListItem -> {
                            val bulletPrefix = listOf(TextSpan("•  ", bold = true)) + block.spans
                            val indent = 16f
                            val layout = buildStaticLayout(
                                spansToSpannable(bulletPrefix),
                                basePaint,
                                (CONTENT_WIDTH - indent).toInt(),
                                1.15f
                            )
                            drawPaginatedLayout(
                                layout = layout,
                                xOffset = MARGIN_LEFT + indent,
                                getCursorY = { cursorY },
                                setCursorY = { cursorY = it },
                                getCanvas = { canvas },
                                startNewPage = ::startNewPage
                            )
                            cursorY += 4f
                        }

                        is BookBlock.OrderedListItem -> {
                            val prefix = listOf(TextSpan("${block.number}.  ", bold = true)) + block.spans
                            val indent = 16f
                            val layout = buildStaticLayout(
                                spansToSpannable(prefix),
                                basePaint,
                                (CONTENT_WIDTH - indent).toInt(),
                                1.15f
                            )
                            drawPaginatedLayout(
                                layout = layout,
                                xOffset = MARGIN_LEFT + indent,
                                getCursorY = { cursorY },
                                setCursorY = { cursorY = it },
                                getCanvas = { canvas },
                                startNewPage = ::startNewPage
                            )
                            cursorY += 4f
                        }

                        is BookBlock.BlockQuote -> {
                            val indent = 18f
                            val layout = buildStaticLayout(
                                spansToSpannable(block.spans, forceItalic = true),
                                quotePaint,
                                (CONTENT_WIDTH - indent).toInt(),
                                1.15f
                            )
                            ensureSpace(layout.height + 10f)
                            canvas?.let { c ->
                                c.drawLine(
                                    MARGIN_LEFT + 6f,
                                    cursorY,
                                    MARGIN_LEFT + 6f,
                                    cursorY + layout.height,
                                    quoteBarPaint
                                )
                                c.save()
                                c.translate(MARGIN_LEFT + indent, cursorY)
                                layout.draw(c)
                                c.restore()
                            }
                            cursorY += layout.height + 8f
                        }

                        BookBlock.HorizontalRule -> {
                            ensureSpace(16f)
                            cursorY += 6f
                            canvas?.let { c ->
                                c.drawLine(MARGIN_LEFT, cursorY, PAGE_WIDTH - MARGIN_RIGHT, cursorY, hrPaint)
                            }
                            cursorY += 10f
                        }

                        is BookBlock.ImageBlock -> {
                            val bitmap = ImageUtils.decodeDataUriToBoundedBitmap(block.dataUri, maxDimension = 1600) ?: continue
                            val maxAvailHeight = MAX_Y - MARGIN_TOP - 20f
                            val scale = min(
                                CONTENT_WIDTH / bitmap.width.toFloat(),
                                maxAvailHeight / bitmap.height.toFloat()
                            ).coerceAtMost(1.5f)
                            val drawW = bitmap.width * scale
                            val drawH = bitmap.height * scale
                            ensureSpace(drawH + 20f)
                            cursorY += 8f
                            val left = MARGIN_LEFT + (CONTENT_WIDTH - drawW) / 2f
                            canvas?.drawBitmap(
                                bitmap,
                                null,
                                RectF(left, cursorY, left + drawW, cursorY + drawH),
                                bitmapPaint
                            )
                            bitmap.recycle()
                            cursorY += drawH + 12f
                        }

                        is BookBlock.TableBlock -> {
                            drawTable(
                                table = block,
                                headerTextPaint = tableHeaderPaint,
                                bodyTextPaint = tableBodyPaint,
                                borderPaint = tableBorderPaint,
                                headerBgPaint = tableHeaderBgPaint,
                                getCursorY = { cursorY },
                                setCursorY = { cursorY = it },
                                getCanvas = { canvas },
                                startNewPage = ::startNewPage
                            )
                        }
                    }
                }

                if (chapterIndex < nonEmptyChapters.lastIndex) {
                    currentPage?.let { document.finishPage(it) }
                    currentPage = null
                    canvas = null
                }
            }

            currentPage?.let { document.finishPage(it) }

            outputFile.parentFile?.mkdirs()
            BufferedOutputStream(FileOutputStream(outputFile), 32 * 1024).use { bos ->
                document.writeTo(bos)
                bos.flush()
            }
        } finally {
            document.close()
        }
    }

    private fun drawPaginatedLayout(
        layout: StaticLayout,
        xOffset: Float,
        getCursorY: () -> Float,
        setCursorY: (Float) -> Unit,
        getCanvas: () -> Canvas?,
        startNewPage: () -> Unit
    ) {
        var lineIndex = 0
        while (lineIndex < layout.lineCount) {
            val lineTop = layout.getLineTop(lineIndex)
            val lineBottom = layout.getLineBottom(lineIndex)
            val lineHeight = (lineBottom - lineTop).toFloat()

            if (getCursorY() + lineHeight > MAX_Y && getCursorY() > MARGIN_TOP + 1f) {
                startNewPage()
            }

            var endLine = lineIndex
            while (endLine + 1 < layout.lineCount) {
                val nextBottom = layout.getLineBottom(endLine + 1) - lineTop
                if (getCursorY() + nextBottom <= MAX_Y) {
                    endLine++
                } else {
                    break
                }
            }

            val sliceHeight = (layout.getLineBottom(endLine) - lineTop).toFloat()
            getCanvas()?.let { c ->
                c.save()
                c.clipRect(xOffset, getCursorY(), PAGE_WIDTH - MARGIN_RIGHT, getCursorY() + sliceHeight)
                c.translate(xOffset, getCursorY() - lineTop)
                layout.draw(c)
                c.restore()
            }
            setCursorY(getCursorY() + sliceHeight)
            lineIndex = endLine + 1
        }
    }

    private fun drawTable(
        table: BookBlock.TableBlock,
        headerTextPaint: TextPaint,
        bodyTextPaint: TextPaint,
        borderPaint: Paint,
        headerBgPaint: Paint,
        getCursorY: () -> Float,
        setCursorY: (Float) -> Unit,
        getCanvas: () -> Canvas?,
        startNewPage: () -> Unit
    ) {
        val colCount = max(
            table.headers.size,
            table.rows.maxOfOrNull { it.size } ?: 0
        ).coerceAtLeast(1)
        val colWidth = CONTENT_WIDTH / colCount
        val cellPad = 6f
        val innerWidth = (colWidth - cellPad * 2).toInt().coerceAtLeast(24)

        fun drawRow(cells: List<List<TextSpan>>, isHeader: Boolean) {
            val layouts = (0 until colCount).map { colIdx ->
                val spans = cells.getOrNull(colIdx) ?: emptyList()
                buildStaticLayout(
                    spansToSpannable(spans, forceBold = isHeader),
                    if (isHeader) headerTextPaint else bodyTextPaint,
                    innerWidth,
                    1.15f
                )
            }
            val rowHeight = (layouts.maxOfOrNull { it.height } ?: 12) + cellPad * 2
            if (getCursorY() + rowHeight > MAX_Y && getCursorY() > MARGIN_TOP + 1f) {
                startNewPage()
            }
            val top = getCursorY()
            getCanvas()?.let { c ->
                for (colIdx in 0 until colCount) {
                    val left = MARGIN_LEFT + colIdx * colWidth
                    val rect = RectF(left, top, left + colWidth, top + rowHeight)
                    if (isHeader) {
                        c.drawRect(rect, headerBgPaint)
                    }
                    c.drawRect(rect, borderPaint)
                    c.save()
                    c.translate(left + cellPad, top + cellPad)
                    layouts[colIdx].draw(c)
                    c.restore()
                }
            }
            setCursorY(top + rowHeight)
        }

        setCursorY(getCursorY() + 6f)
        if (table.headers.isNotEmpty()) {
            drawRow(table.headers, isHeader = true)
        }
        for (row in table.rows) {
            drawRow(row, isHeader = false)
        }
        setCursorY(getCursorY() + 10f)
    }

    private fun buildStaticLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        lineSpacingMult: Float
    ): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(10))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, lineSpacingMult)
            .setIncludePad(false)
            .build()
    }

    private fun spansToSpannable(
        spans: List<TextSpan>,
        forceBold: Boolean = false,
        forceItalic: Boolean = false
    ): SpannableStringBuilder {
        val builder = SpannableStringBuilder()
        for (span in spans) {
            val start = builder.length
            builder.append(span.text)
            val end = builder.length
            val isBold = forceBold || span.bold
            val isItalic = forceItalic || span.italic
            if (isBold && isItalic) {
                builder.setSpan(StyleSpan(Typeface.BOLD_ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else if (isBold) {
                builder.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else if (isItalic) {
                builder.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (span.code) {
                builder.setSpan(TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return builder
    }

    private data class HeadingStyle(
        val sizeDelta: Float,
        val colorInt: Int,
        val spaceBefore: Float,
        val spaceAfter: Float
    )
}
