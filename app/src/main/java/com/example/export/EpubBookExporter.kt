package com.example.export

import com.example.domain.BookTextProcessor
import com.example.model.BookBlock
import com.example.model.ChapterState
import com.example.model.TextSpan
import com.example.util.ImageUtils
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object EpubBookExporter {

    private data class PendingChapterImage(
        val href: String,
        val bytes: ByteArray
    )

    fun export(
        outputFile: File,
        bookTitle: String,
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?
    ) {
        val nonEmptyChapters = chapters.filter { BookTextProcessor.trimmedLengthFast(it.textValue.text) > 0 }
        val realTitle = bookTitle.trim().ifEmpty { "Mi Libro" }
        val bookUuid = "urn:uuid:${UUID.randomUUID()}"

        var imgCounter = 1
        var coverMeta = ""
        var coverManifest = ""
        var coverSpine = ""

        val chapterManifest = StringBuilder(2048)
        val chapterSpine = StringBuilder(1024)
        val navPoints = StringBuilder(2048)
        var playOrder = 1

        val fontScaleEm = String.format(Locale.US, "%.2f", fontSizePt / 12.0)
        val styleCss = """
            body { font-family: sans-serif; font-size: ${fontScaleEm}em; line-height: 1.5; padding: 1em; }
            h1 { font-size: 1.8em; margin-bottom: 0.5em; text-align: center; color: #333; page-break-before: always; }
            h2 { font-size: 1.4em; margin-bottom: 0.5em; color: #444; }
            p { margin-bottom: 1em; text-align: justify; }
            ul, ol { margin-bottom: 1em; padding-left: 1.5em; }
            blockquote { border-left: 3px solid #94a3b8; padding-left: 1em; color: #475569; margin: 1em 0; }
            img { max-width: 100%; height: auto; display: block; margin: 1em auto; }
            table.book-table { width: 100%; border-collapse: collapse; margin: 1em 0; font-size: 0.9em; }
            table.book-table th, table.book-table td { border: 1px solid #334155; padding: 0.5em; text-align: left; vertical-align: top; }
            table.book-table th { background-color: #f1f5f9; font-weight: bold; text-align: center; }
        """.trimIndent()
        val containerXml = """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""

        outputFile.parentFile?.mkdirs()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile), 32 * 1024)).use { zos ->
            // mimetype MUST be first and STORED uncompressed per EPUB spec
            val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            val crc = CRC32().apply { update(mimeBytes) }
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                this.crc = crc.value
            }
            zos.putNextEntry(mimeEntry)
            zos.write(mimeBytes)
            zos.closeEntry()

            writeDeflated(zos, "META-INF/container.xml", containerXml.toByteArray(Charsets.UTF_8))
            writeDeflated(zos, "OEBPS/style.css", styleCss.toByteArray(Charsets.UTF_8))

            if (includeCover && !coverDataUri.isNullOrBlank()) {
                val decoded = ImageUtils.decodeDataUri(coverDataUri)
                if (decoded != null) {
                    val ext = if (decoded.mimeType.contains("png")) "png" else "jpg"
                    val mime = if (ext == "png") "image/png" else "image/jpeg"
                    val coverImgHref = "images/cover.$ext"
                    writeDeflated(zos, "OEBPS/$coverImgHref", decoded.bytes)
                    coverMeta = """<meta name="cover" content="cover-image"/>"""
                    coverManifest = """<item id="cover-image" href="$coverImgHref" media-type="$mime"/><item id="cover" href="cover.xhtml" media-type="application/xhtml+xml"/>"""
                    coverSpine = """<itemref idref="cover" linear="yes"/>"""
                    val coverXhtml = """<?xml version="1.0" encoding="utf-8"?><!DOCTYPE html><html xmlns="http://www.w3.org/1999/xhtml" xml:lang="es"><head><title>Portada</title><style type="text/css">body { margin: 0; padding: 0; text-align: center; } img { max-width: 100%; height: 100vh; object-fit: contain; }</style></head><body><img src="$coverImgHref" alt="Portada" /></body></html>"""
                    writeDeflated(zos, "OEBPS/cover.xhtml", coverXhtml.toByteArray(Charsets.UTF_8))
                }
            }

            // Stream chapters one by one directly into the ZIP so memory stays bounded to 1 chapter
            val bodyHtml = StringBuilder(8192)
            val chapterImages = ArrayList<PendingChapterImage>()

            for ((index, chapter) in nonEmptyChapters.withIndex()) {
                bodyHtml.setLength(0)
                chapterImages.clear()

                val rawText = chapter.textValue.text.trim()
                val blocks = BookTextProcessor.parseChapterBlocks(rawText, chapter.images)

                var inBulletList = false
                var inOrderedList = false

                fun closeLists() {
                    if (inBulletList) {
                        bodyHtml.append("</ul>\n")
                        inBulletList = false
                    }
                    if (inOrderedList) {
                        bodyHtml.append("</ol>\n")
                        inOrderedList = false
                    }
                }

                for (block in blocks) {
                    when (block) {
                        is BookBlock.Heading -> {
                            closeLists()
                            val tag = "h${block.level.coerceIn(1, 6)}"
                            bodyHtml.append('<').append(tag).append('>')
                            appendSpansXhtml(bodyHtml, block.spans)
                            bodyHtml.append("</").append(tag).append(">\n")
                        }
                        is BookBlock.Paragraph -> {
                            closeLists()
                            bodyHtml.append("<p>")
                            appendSpansXhtml(bodyHtml, block.spans)
                            bodyHtml.append("</p>\n")
                        }
                        is BookBlock.BulletListItem -> {
                            if (inOrderedList) {
                                bodyHtml.append("</ol>\n")
                                inOrderedList = false
                            }
                            if (!inBulletList) {
                                bodyHtml.append("<ul>\n")
                                inBulletList = true
                            }
                            bodyHtml.append("<li>")
                            appendSpansXhtml(bodyHtml, block.spans)
                            bodyHtml.append("</li>\n")
                        }
                        is BookBlock.OrderedListItem -> {
                            if (inBulletList) {
                                bodyHtml.append("</ul>\n")
                                inBulletList = false
                            }
                            if (!inOrderedList) {
                                bodyHtml.append("<ol>\n")
                                inOrderedList = true
                            }
                            bodyHtml.append("<li>")
                            appendSpansXhtml(bodyHtml, block.spans)
                            bodyHtml.append("</li>\n")
                        }
                        is BookBlock.BlockQuote -> {
                            closeLists()
                            bodyHtml.append("<blockquote><p>")
                            appendSpansXhtml(bodyHtml, block.spans)
                            bodyHtml.append("</p></blockquote>\n")
                        }
                        BookBlock.HorizontalRule -> {
                            closeLists()
                            bodyHtml.append("<hr/>\n")
                        }
                        is BookBlock.ImageBlock -> {
                            closeLists()
                            val decoded = ImageUtils.decodeDataUri(block.dataUri) ?: continue
                            val ext = if (decoded.mimeType.contains("png")) "png" else "jpg"
                            val mime = if (ext == "png") "image/png" else "image/jpeg"
                            val fileName = "img_content_${index}_${imgCounter}.$ext"
                            val href = "images/$fileName"
                            val id = "img_c_${index}_${imgCounter}"
                            chapterImages.add(PendingChapterImage(href, decoded.bytes))
                            chapterManifest.append("""<item id="$id" href="$href" media-type="$mime"/>""" + "\n")
                            bodyHtml.append("""<img src="$href" alt="Imagen $imgCounter"/>""" + "\n")
                            imgCounter++
                        }
                        is BookBlock.TableBlock -> {
                            closeLists()
                            appendTableXhtml(bodyHtml, block)
                        }
                    }
                }
                closeLists()

                val chapterId = "chapter_${index + 1}"
                val chapterTitle = chapter.customTitle.ifBlank {
                    BookTextProcessor.extractFirstHeadingTitle(rawText, "Capítulo ${index + 1}")
                }
                val escapedTitle = escapeXml(chapterTitle)
                navPoints.append("""<navPoint id="navPoint-$playOrder" playOrder="$playOrder"><navLabel><text>$escapedTitle</text></navLabel><content src="$chapterId.xhtml"/></navPoint>""")
                playOrder++

                chapterManifest.append("""<item id="$chapterId" href="$chapterId.xhtml" media-type="application/xhtml+xml"/>""" + "\n")
                chapterSpine.append("""<itemref idref="$chapterId"/>""" + "\n")

                val xhtml = """<?xml version="1.0" encoding="utf-8"?><!DOCTYPE html><html xmlns="http://www.w3.org/1999/xhtml" xml:lang="es"><head><title>$escapedTitle</title><link rel="stylesheet" type="text/css" href="style.css"/></head><body>$bodyHtml</body></html>"""
                writeDeflated(zos, "OEBPS/$chapterId.xhtml", xhtml.toByteArray(Charsets.UTF_8))

                for (img in chapterImages) {
                    writeDeflated(zos, "OEBPS/${img.href}", img.bytes)
                }
                chapterImages.clear()
            }

            val contentOpf = """<?xml version="1.0" encoding="UTF-8"?><package xmlns="http://www.idpf.org/2007/opf" unique-identifier="BookId" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>${escapeXml(realTitle)}</dc:title><dc:language>es</dc:language><dc:identifier id="BookId">$bookUuid</dc:identifier>$coverMeta</metadata><manifest><item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/><item id="style" href="style.css" media-type="text/css"/>$coverManifest$chapterManifest</manifest><spine toc="ncx">$coverSpine$chapterSpine</spine></package>"""
            val tocNcx = """<?xml version="1.0" encoding="UTF-8"?><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><head><meta name="dtb:uid" content="$bookUuid"/><meta name="dtb:depth" content="1"/><meta name="dtb:totalPageCount" content="0"/><meta name="dtb:maxPageNumber" content="0"/></head><docTitle><text>${escapeXml(realTitle)}</text></docTitle><navMap>$navPoints</navMap></ncx>"""

            writeDeflated(zos, "OEBPS/content.opf", contentOpf.toByteArray(Charsets.UTF_8))
            writeDeflated(zos, "OEBPS/toc.ncx", tocNcx.toByteArray(Charsets.UTF_8))
        }
    }

    private fun writeDeflated(zos: ZipOutputStream, path: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(path))
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun appendSpansXhtml(out: StringBuilder, spans: List<TextSpan>) {
        for (span in spans) {
            if (span.bold) out.append("<strong>")
            if (span.italic) out.append("<em>")
            if (span.code) out.append("<code>")
            appendEscapedXml(out, span.text)
            if (span.code) out.append("</code>")
            if (span.italic) out.append("</em>")
            if (span.bold) out.append("</strong>")
        }
    }

    private fun appendTableXhtml(out: StringBuilder, table: BookBlock.TableBlock) {
        out.append("<table class=\"book-table\">\n")
        if (table.headers.isNotEmpty()) {
            out.append("<thead><tr>")
            for (cell in table.headers) {
                out.append("<th>")
                appendSpansXhtml(out, cell)
                out.append("</th>")
            }
            out.append("</tr></thead>\n")
        }
        if (table.rows.isNotEmpty()) {
            out.append("<tbody>\n")
            for (row in table.rows) {
                out.append("<tr>")
                for (cell in row) {
                    out.append("<td>")
                    appendSpansXhtml(out, cell)
                    out.append("</td>")
                }
                out.append("</tr>\n")
            }
            out.append("</tbody>\n")
        }
        out.append("</table>\n")
    }

    private fun appendEscapedXml(out: StringBuilder, str: String) {
        for (i in 0 until str.length) {
            when (val ch = str[i]) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> out.append(ch)
            }
        }
    }

    private fun escapeXml(str: String): String {
        val sb = StringBuilder(str.length + 16)
        appendEscapedXml(sb, str)
        return sb.toString()
    }
}
