package com.example.export

import com.example.domain.BookTextProcessor
import com.example.model.BookBlock
import com.example.model.ChapterState
import com.example.model.TextSpan
import com.example.util.ImageUtils
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object DocxBookExporter {

    private data class MediaEntry(
        val rId: String,
        val fileName: String,
        val extension: String,
        val mimeType: String,
        val bytes: ByteArray
    )

    fun export(
        outputFile: File,
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?
    ) {
        val nonEmptyChapters = chapters.filter { it.textValue.text.trim().isNotEmpty() }
        val mediaEntries = ArrayList<MediaEntry>()
        var mediaCounter = 1

        fun registerImage(dataUri: String): Pair<MediaEntry, Pair<Long, Long>>? {
            val decoded = ImageUtils.decodeDataUri(dataUri) ?: return null
            val ext = when {
                decoded.mimeType.contains("png") -> "png"
                decoded.mimeType.contains("webp") -> "png"
                else -> "jpg"
            }
            val finalBytes = if (decoded.mimeType.contains("webp")) {
                val bmp = ImageUtils.decodeDataUriToBitmap(dataUri) ?: return null
                val baos = java.io.ByteArrayOutputStream()
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, baos)
                bmp.recycle()
                baos.toByteArray()
            } else {
                decoded.bytes
            }
            val rId = "rIdImg${mediaCounter}"
            val fileName = "image${mediaCounter}.$ext"
            mediaCounter++
            val entry = MediaEntry(
                rId = rId,
                fileName = fileName,
                extension = ext,
                mimeType = if (ext == "png") "image/png" else "image/jpeg",
                bytes = finalBytes
            )
            mediaEntries.add(entry)
            val scale = min(1.0, 450.0 / decoded.width.toDouble())
            val emuW = (decoded.width * scale * 9525.0).roundToInt().toLong().coerceAtLeast(95250L)
            val emuH = (decoded.height * scale * 9525.0).roundToInt().toLong().coerceAtLeast(95250L)
            return entry to (emuW to emuH)
        }

        val bodyXml = StringBuilder()

        // Optional cover section matching 8.27in x 11.69in (11906 x 16838 twips)
        if (includeCover && !coverDataUri.isNullOrBlank()) {
            val reg = registerImage(coverDataUri)
            if (reg != null) {
                val (media, _) = reg
                // Full-page A4 EMUs: 8.27in * 914400 = 7562088, 11.69in * 914400 = 10689336
                val coverW = 7562088L
                val coverH = 10689336L
                bodyXml.append("<w:p><w:pPr><w:sectPr>")
                bodyXml.append("<w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
                bodyXml.append("<w:pgMar w:top=\"0\" w:right=\"0\" w:bottom=\"0\" w:left=\"0\" w:header=\"0\" w:footer=\"0\" w:gutter=\"0\"/>")
                bodyXml.append("</w:sectPr></w:pPr>")
                bodyXml.append(buildImageRunXml(media.rId, mediaCounter, coverW, coverH))
                bodyXml.append("</w:p>")
            }
        }

        for ((chapterIdx, chapter) in nonEmptyChapters.withIndex()) {
            val blocks = BookTextProcessor.parseChapterBlocks(chapter.textValue.text, chapter.images)
            for (block in blocks) {
                when (block) {
                    is BookBlock.Heading -> {
                        val (styleId, titleSize) = when (block.level) {
                            1 -> "Heading1" to (fontSizePt + 12)
                            2 -> "Heading2" to (fontSizePt + 6)
                            else -> "Heading3" to (fontSizePt + 2)
                        }
                        bodyXml.append("<w:p><w:pPr>")
                        bodyXml.append("<w:pStyle w:val=\"$styleId\"/>")
                        bodyXml.append("<w:keepNext/>")
                        bodyXml.append("<w:spacing w:before=\"240\" w:after=\"120\"/>")
                        bodyXml.append("</w:pPr>")
                        bodyXml.append(buildRunsXml(block.spans, titleSize, forceBold = true))
                        bodyXml.append("</w:p>")
                    }

                    is BookBlock.Paragraph -> {
                        bodyXml.append("<w:p><w:pPr><w:spacing w:after=\"200\"/></w:pPr>")
                        bodyXml.append(buildRunsXml(block.spans, fontSizePt))
                        bodyXml.append("</w:p>")
                    }

                    is BookBlock.BulletListItem -> {
                        val spans = listOf(TextSpan("•  ", bold = true)) + block.spans
                        bodyXml.append("<w:p><w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/><w:spacing w:after=\"100\"/></w:pPr>")
                        bodyXml.append(buildRunsXml(spans, fontSizePt))
                        bodyXml.append("</w:p>")
                    }

                    is BookBlock.OrderedListItem -> {
                        val spans = listOf(TextSpan("${block.number}.  ", bold = true)) + block.spans
                        bodyXml.append("<w:p><w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/><w:spacing w:after=\"100\"/></w:pPr>")
                        bodyXml.append(buildRunsXml(spans, fontSizePt))
                        bodyXml.append("</w:p>")
                    }

                    is BookBlock.BlockQuote -> {
                        bodyXml.append("<w:p><w:pPr><w:ind w:left=\"720\"/><w:spacing w:after=\"160\"/></w:pPr>")
                        bodyXml.append(buildRunsXml(block.spans, fontSizePt, forceItalic = true))
                        bodyXml.append("</w:p>")
                    }

                    BookBlock.HorizontalRule -> {
                        bodyXml.append("<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"1\" w:color=\"CBD5E1\"/></w:pBdr><w:spacing w:after=\"160\"/></w:pPr></w:p>")
                    }

                    is BookBlock.ImageBlock -> {
                        val reg = registerImage(block.dataUri) ?: continue
                        val (media, dims) = reg
                        bodyXml.append("<w:p><w:pPr><w:jc w:val=\"center\"/><w:spacing w:before=\"200\" w:after=\"200\"/></w:pPr>")
                        bodyXml.append(buildImageRunXml(media.rId, mediaCounter + 1000, dims.first, dims.second))
                        bodyXml.append("</w:p>")
                    }

                    is BookBlock.TableBlock -> {
                        bodyXml.append(buildTableXml(block, (fontSizePt - 1).coerceIn(8, 16)))
                    }
                }
            }
            if (chapterIdx < nonEmptyChapters.lastIndex) {
                bodyXml.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            }
        }

        // Final section properties (A4, 1 inch = 1440 twips margins)
        bodyXml.append("<w:sectPr>")
        bodyXml.append("<w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
        bodyXml.append("<w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/>")
        bodyXml.append("</w:sectPr>")

        val documentXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """)
            append("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """)
            append("""xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """)
            append("""xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """)
            append("""xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""")
            append("<w:body>")
            append(bodyXml)
            append("</w:body></w:document>")
        }

        val hasPng = mediaEntries.any { it.extension == "png" }
        val hasJpg = mediaEntries.any { it.extension == "jpg" }
        val contentTypesXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
            append("""<Default Extension="xml" ContentType="application/xml"/>""")
            if (hasPng) append("""<Default Extension="png" ContentType="image/png"/>""")
            if (hasJpg) append("""<Default Extension="jpg" ContentType="image/jpeg"/>""")
            append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
            append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
            append("</Types>")
        }

        val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val docRelsXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            append("""<Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
            for (media in mediaEntries) {
                append("""<Relationship Id="${media.rId}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/${media.fileName}"/>""")
            }
            append("</Relationships>")
        }

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:basedOn w:val="Normal"/>
    <w:rPr><w:b/><w:color w:val="1A365D"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:rPr><w:b/><w:color w:val="2D3748"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading3">
    <w:name w:val="heading 3"/>
    <w:basedOn w:val="Normal"/>
    <w:rPr><w:b/><w:color w:val="2D3748"/></w:rPr>
  </w:style>
</w:styles>"""

        outputFile.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
            writeZipEntry(zos, "[Content_Types].xml", contentTypesXml.toByteArray(Charsets.UTF_8))
            writeZipEntry(zos, "_rels/.rels", rootRelsXml.toByteArray(Charsets.UTF_8))
            writeZipEntry(zos, "word/styles.xml", stylesXml.toByteArray(Charsets.UTF_8))
            writeZipEntry(zos, "word/_rels/document.xml.rels", docRelsXml.toByteArray(Charsets.UTF_8))
            writeZipEntry(zos, "word/document.xml", documentXml.toByteArray(Charsets.UTF_8))
            for (media in mediaEntries) {
                writeZipEntry(zos, "word/media/${media.fileName}", media.bytes)
            }
        }
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun buildRunsXml(
        spans: List<TextSpan>,
        sizePt: Int,
        forceBold: Boolean = false,
        forceItalic: Boolean = false
    ): String {
        val halfPoints = sizePt * 2
        return buildString {
            for (span in spans) {
                if (span.text.isEmpty()) continue
                append("<w:r><w:rPr>")
                append("<w:sz w:val=\"$halfPoints\"/><w:szCs w:val=\"$halfPoints\"/>")
                if (forceBold || span.bold) append("<w:b/>")
                if (forceItalic || span.italic) append("<w:i/>")
                if (span.code) append("""<w:rFonts w:ascii="Courier New" w:hAnsi="Courier New"/>""")
                append("</w:rPr>")
                append("""<w:t xml:space="preserve">${escapeXml(span.text)}</w:t>""")
                append("</w:r>")
            }
        }
    }

    private fun buildImageRunXml(rId: String, docPrId: Int, widthEmu: Long, heightEmu: Long): String {
        return """<w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">
<wp:extent cx="$widthEmu" cy="$heightEmu"/>
<wp:docPr id="$docPrId" name="Image $docPrId"/>
<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
<pic:pic><pic:nvPicPr><pic:cNvPr id="$docPrId" name="Image $docPrId"/><pic:cNvPicPr/></pic:nvPicPr>
<pic:blipFill><a:blip r:embed="$rId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>
<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$widthEmu" cy="$heightEmu"/></a:xfrm>
<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>
</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r>"""
    }

    private fun buildTableXml(table: BookBlock.TableBlock, fontSizePt: Int): String {
        val colCount = max(table.headers.size, table.rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
        val totalWidthTwips = 9026 // ~6.27 inches printable width on A4 with 1in margins
        val colWidthTwips = totalWidthTwips / colCount

        return buildString {
            append("<w:tbl><w:tblPr>")
            append("<w:tblW w:w=\"$totalWidthTwips\" w:type=\"dxa\"/>")
            append("<w:tblBorders>")
            append("<w:top w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"334155\"/>")
            append("<w:left w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"334155\"/>")
            append("<w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"334155\"/>")
            append("<w:right w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"334155\"/>")
            append("<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"334155\"/>")
            append("<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"334155\"/>")
            append("</w:tblBorders>")
            append("</w:tblPr>")
            append("<w:tblGrid>")
            repeat(colCount) { append("<w:gridCol w:w=\"$colWidthTwips\"/>") }
            append("</w:tblGrid>")

            if (table.headers.isNotEmpty()) {
                append("<w:tr>")
                for (c in 0 until colCount) {
                    val cellSpans = table.headers.getOrNull(c) ?: emptyList()
                    append("<w:tc><w:tcPr><w:tcW w:w=\"$colWidthTwips\" w:type=\"dxa\"/><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F1F5F9\"/></w:tcPr>")
                    append("<w:p><w:pPr><w:jc w:val=\"center\"/><w:spacing w:after=\"40\"/></w:pPr>")
                    append(buildRunsXml(cellSpans, fontSizePt, forceBold = true))
                    append("</w:p></w:tc>")
                }
                append("</w:tr>")
            }

            for (row in table.rows) {
                append("<w:tr>")
                for (c in 0 until colCount) {
                    val cellSpans = row.getOrNull(c) ?: emptyList()
                    append("<w:tc><w:tcPr><w:tcW w:w=\"$colWidthTwips\" w:type=\"dxa\"/></w:tcPr>")
                    append("<w:p><w:pPr><w:spacing w:after=\"40\"/></w:pPr>")
                    append(buildRunsXml(cellSpans, fontSizePt))
                    append("</w:p></w:tc>")
                }
                append("</w:tr>")
            }
            append("</w:tbl>")
            append("<w:p><w:pPr><w:spacing w:after=\"120\"/></w:pPr></w:p>")
        }
    }

    private fun escapeXml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
