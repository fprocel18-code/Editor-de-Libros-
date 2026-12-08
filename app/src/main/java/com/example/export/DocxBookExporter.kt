package com.example.export

import com.example.domain.BookTextProcessor
import com.example.model.BookBlock
import com.example.model.ChapterState
import com.example.model.TextSpan
import com.example.util.ImageUtils
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object DocxBookExporter {

    private data class MediaMeta(
        val rId: String,
        val fileName: String,
        val extension: String
    )

    fun export(
        outputFile: File,
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?
    ) {
        val nonEmptyChapters = chapters.filter { BookTextProcessor.trimmedLengthFast(it.textValue.text) > 0 }
        val mediaMetas = ArrayList<MediaMeta>()
        var mediaCounter = 1

        outputFile.parentFile?.mkdirs()
        val tempDocXml = File.createTempFile("docx_doc_", ".xml", outputFile.parentFile)

        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile), 32 * 1024)).use { zos ->
                fun registerAndWriteImage(dataUri: String): Triple<MediaMeta, Long, Long>? {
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
                    val rId = "rIdImg$mediaCounter"
                    val fileName = "image$mediaCounter.$ext"
                    mediaCounter++
                    val meta = MediaMeta(rId = rId, fileName = fileName, extension = ext)
                    mediaMetas.add(meta)

                    // Stream media bytes straight into the ZIP immediately instead of retaining in RAM
                    writeZipEntry(zos, "word/media/$fileName", finalBytes)

                    val scale = min(1.0, 450.0 / decoded.width.toDouble())
                    val emuW = (decoded.width * scale * 9525.0).roundToInt().toLong().coerceAtLeast(95250L)
                    val emuH = (decoded.height * scale * 9525.0).roundToInt().toLong().coerceAtLeast(95250L)
                    return Triple(meta, emuW, emuH)
                }

                // Stream word/document.xml to a buffered temp file chapter-by-chapter
                BufferedWriter(
                    OutputStreamWriter(FileOutputStream(tempDocXml), Charsets.UTF_8),
                    32 * 1024
                ).use { docWriter ->
                    docWriter.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                    docWriter.write("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """)
                    docWriter.write("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """)
                    docWriter.write("""xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """)
                    docWriter.write("""xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """)
                    docWriter.write("""xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""")
                    docWriter.write("<w:body>")

                    if (includeCover && !coverDataUri.isNullOrBlank()) {
                        val reg = registerAndWriteImage(coverDataUri)
                        if (reg != null) {
                            val (media, _, _) = reg
                            val coverW = 7562088L
                            val coverH = 10689336L
                            docWriter.write("<w:p><w:pPr><w:sectPr>")
                            docWriter.write("<w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
                            docWriter.write("<w:pgMar w:top=\"0\" w:right=\"0\" w:bottom=\"0\" w:left=\"0\" w:header=\"0\" w:footer=\"0\" w:gutter=\"0\"/>")
                            docWriter.write("</w:sectPr></w:pPr>")
                            docWriter.write(buildImageRunXml(media.rId, mediaCounter, coverW, coverH))
                            docWriter.write("</w:p>")
                        }
                    }

                    val chunkBuf = StringBuilder(8192)
                    for ((chapterIdx, chapter) in nonEmptyChapters.withIndex()) {
                        val blocks = BookTextProcessor.parseChapterBlocks(chapter.textValue.text, chapter.images)
                        chunkBuf.setLength(0)

                        for (block in blocks) {
                            when (block) {
                                is BookBlock.Heading -> {
                                    val (styleId, titleSize) = when (block.level) {
                                        1 -> "Heading1" to (fontSizePt + 12)
                                        2 -> "Heading2" to (fontSizePt + 6)
                                        else -> "Heading3" to (fontSizePt + 2)
                                    }
                                    chunkBuf.append("<w:p><w:pPr>")
                                    chunkBuf.append("<w:pStyle w:val=\"").append(styleId).append("\"/>")
                                    chunkBuf.append("<w:keepNext/>")
                                    chunkBuf.append("<w:spacing w:before=\"240\" w:after=\"120\"/>")
                                    chunkBuf.append("</w:pPr>")
                                    appendRunsXml(chunkBuf, block.spans, titleSize, forceBold = true)
                                    chunkBuf.append("</w:p>")
                                }

                                is BookBlock.Paragraph -> {
                                    chunkBuf.append("<w:p><w:pPr><w:spacing w:after=\"200\"/></w:pPr>")
                                    appendRunsXml(chunkBuf, block.spans, fontSizePt)
                                    chunkBuf.append("</w:p>")
                                }

                                is BookBlock.BulletListItem -> {
                                    val spans = listOf(TextSpan("•  ", bold = true)) + block.spans
                                    chunkBuf.append("<w:p><w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/><w:spacing w:after=\"100\"/></w:pPr>")
                                    appendRunsXml(chunkBuf, spans, fontSizePt)
                                    chunkBuf.append("</w:p>")
                                }

                                is BookBlock.OrderedListItem -> {
                                    val spans = listOf(TextSpan("${block.number}.  ", bold = true)) + block.spans
                                    chunkBuf.append("<w:p><w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/><w:spacing w:after=\"100\"/></w:pPr>")
                                    appendRunsXml(chunkBuf, spans, fontSizePt)
                                    chunkBuf.append("</w:p>")
                                }

                                is BookBlock.BlockQuote -> {
                                    chunkBuf.append("<w:p><w:pPr><w:ind w:left=\"720\"/><w:spacing w:after=\"160\"/></w:pPr>")
                                    appendRunsXml(chunkBuf, block.spans, fontSizePt, forceItalic = true)
                                    chunkBuf.append("</w:p>")
                                }

                                BookBlock.HorizontalRule -> {
                                    chunkBuf.append("<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"1\" w:color=\"CBD5E1\"/></w:pBdr><w:spacing w:after=\"160\"/></w:pPr></w:p>")
                                }

                                is BookBlock.ImageBlock -> {
                                    val reg = registerAndWriteImage(block.dataUri) ?: continue
                                    val (media, emuW, emuH) = reg
                                    chunkBuf.append("<w:p><w:pPr><w:jc w:val=\"center\"/><w:spacing w:before=\"200\" w:after=\"200\"/></w:pPr>")
                                    chunkBuf.append(buildImageRunXml(media.rId, mediaCounter + 1000, emuW, emuH))
                                    chunkBuf.append("</w:p>")
                                }

                                is BookBlock.TableBlock -> {
                                    appendTableXml(chunkBuf, block, (fontSizePt - 1).coerceIn(8, 16))
                                }
                            }

                            if (chunkBuf.length >= 16_384) {
                                docWriter.write(chunkBuf.toString())
                                chunkBuf.setLength(0)
                            }
                        }

                        if (chapterIdx < nonEmptyChapters.lastIndex) {
                            chunkBuf.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                        }
                        if (chunkBuf.isNotEmpty()) {
                            docWriter.write(chunkBuf.toString())
                            chunkBuf.setLength(0)
                        }
                    }

                    docWriter.write("<w:sectPr>")
                    docWriter.write("<w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
                    docWriter.write("<w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/>")
                    docWriter.write("</w:sectPr></w:body></w:document>")
                    docWriter.flush()
                }

                // Stream temp document.xml into ZIP
                zos.putNextEntry(ZipEntry("word/document.xml"))
                BufferedInputStream(FileInputStream(tempDocXml), 16 * 1024).use { bis ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = bis.read(buffer)
                        if (read <= 0) break
                        zos.write(buffer, 0, read)
                    }
                }
                zos.closeEntry()

                val hasPng = mediaMetas.any { it.extension == "png" }
                val hasJpg = mediaMetas.any { it.extension == "jpg" }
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
                    for (media in mediaMetas) {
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

                writeZipEntry(zos, "[Content_Types].xml", contentTypesXml.toByteArray(Charsets.UTF_8))
                writeZipEntry(zos, "_rels/.rels", rootRelsXml.toByteArray(Charsets.UTF_8))
                writeZipEntry(zos, "word/styles.xml", stylesXml.toByteArray(Charsets.UTF_8))
                writeZipEntry(zos, "word/_rels/document.xml.rels", docRelsXml.toByteArray(Charsets.UTF_8))
            }
        } finally {
            tempDocXml.delete()
        }
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun appendRunsXml(
        out: StringBuilder,
        spans: List<TextSpan>,
        sizePt: Int,
        forceBold: Boolean = false,
        forceItalic: Boolean = false
    ) {
        val halfPoints = sizePt * 2
        for (span in spans) {
            if (span.text.isEmpty()) continue
            out.append("<w:r><w:rPr>")
            out.append("<w:sz w:val=\"").append(halfPoints).append("\"/><w:szCs w:val=\"").append(halfPoints).append("\"/>")
            if (forceBold || span.bold) out.append("<w:b/>")
            if (forceItalic || span.italic) out.append("<w:i/>")
            if (span.code) out.append("""<w:rFonts w:ascii="Courier New" w:hAnsi="Courier New"/>""")
            out.append("</w:rPr>")
            out.append("""<w:t xml:space="preserve">""")
            appendEscapedXml(out, span.text)
            out.append("</w:t></w:r>")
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

    private fun appendTableXml(out: StringBuilder, table: BookBlock.TableBlock, fontSizePt: Int) {
        val colCount = max(table.headers.size, table.rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
        val totalWidthTwips = 9026
        val colWidthTwips = totalWidthTwips / colCount

        out.append("<w:tbl><w:tblPr>")
        out.append("<w:tblW w:w=\"").append(totalWidthTwips).append("\" w:type=\"dxa\"/>")
        out.append("<w:tblBorders>")
        out.append("<w:top w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"334155\"/>")
        out.append("<w:left w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"334155\"/>")
        out.append("<w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"334155\"/>")
        out.append("<w:right w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"334155\"/>")
        out.append("<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"334155\"/>")
        out.append("<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"334155\"/>")
        out.append("</w:tblBorders>")
        out.append("</w:tblPr>")
        out.append("<w:tblGrid>")
        repeat(colCount) { out.append("<w:gridCol w:w=\"").append(colWidthTwips).append("\"/>") }
        out.append("</w:tblGrid>")

        if (table.headers.isNotEmpty()) {
            out.append("<w:tr>")
            for (c in 0 until colCount) {
                val cellSpans = table.headers.getOrNull(c) ?: emptyList()
                out.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(colWidthTwips).append("\" w:type=\"dxa\"/><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F1F5F9\"/></w:tcPr>")
                out.append("<w:p><w:pPr><w:jc w:val=\"center\"/><w:spacing w:after=\"40\"/></w:pPr>")
                appendRunsXml(out, cellSpans, fontSizePt, forceBold = true)
                out.append("</w:p></w:tc>")
            }
            out.append("</w:tr>")
        }

        for (row in table.rows) {
            out.append("<w:tr>")
            for (c in 0 until colCount) {
                val cellSpans = row.getOrNull(c) ?: emptyList()
                out.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(colWidthTwips).append("\" w:type=\"dxa\"/></w:tcPr>")
                out.append("<w:p><w:pPr><w:spacing w:after=\"40\"/></w:pPr>")
                appendRunsXml(out, cellSpans, fontSizePt)
                out.append("</w:p></w:tc>")
            }
            out.append("</w:tr>")
        }
        out.append("</w:tbl>")
        out.append("<w:p><w:pPr><w:spacing w:after=\"120\"/></w:pPr></w:p>")
    }

    private fun appendEscapedXml(out: StringBuilder, input: String) {
        for (i in 0 until input.length) {
            when (val ch = input[i]) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> out.append(ch)
            }
        }
    }
}
