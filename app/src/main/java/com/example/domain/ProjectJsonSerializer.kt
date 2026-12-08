package com.example.domain

import androidx.compose.ui.text.input.TextFieldValue
import com.example.model.ChapterState
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.EOFException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.Reader
import java.io.StringWriter
import java.io.Writer

data class LoadedProject(
    val title: String?,
    val chapters: List<ChapterState>,
    val fontSizePt: Int,
    val includeCover: Boolean,
    val coverDataUri: String?
)

data class ProjectMetadataSummary(
    val title: String?,
    val chapterCount: Int,
    val fontSizePt: Int,
    val coverDataUri: String?
)

object ProjectJsonSerializer {

    fun toJson(
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?,
        bookTitle: String? = null
    ): String {
        val sw = StringWriter(4096)
        writeJsonToWriter(
            writer = sw,
            chapters = chapters,
            fontSizePt = fontSizePt,
            includeCover = includeCover,
            coverDataUri = coverDataUri,
            bookTitle = bookTitle
        )
        return sw.toString()
    }

    fun writeJsonToStream(
        outputStream: OutputStream,
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?,
        bookTitle: String? = null
    ) {
        val bw = BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8), 32 * 1024)
        writeJsonToWriter(
            writer = bw,
            chapters = chapters,
            fontSizePt = fontSizePt,
            includeCover = includeCover,
            coverDataUri = coverDataUri,
            bookTitle = bookTitle
        )
        bw.flush()
    }

    private fun writeJsonToWriter(
        writer: Writer,
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?,
        bookTitle: String?
    ) {
        writer.write("{\"chapters\":[")
        for (i in chapters.indices) {
            if (i > 0) writer.write(','.code)
            val chapter = chapters[i]
            writer.write("{\"text\":")
            writeJsonString(writer, chapter.textValue.text)
            if (chapter.customTitle.isNotBlank()) {
                writer.write(",\"title\":")
                writeJsonString(writer, chapter.customTitle.trim())
            }
            writer.write(",\"images\":{")
            var firstImg = true
            for ((k, v) in chapter.images) {
                if (!firstImg) writer.write(','.code)
                firstImg = false
                writeJsonString(writer, k)
                writer.write(':'.code)
                writeJsonString(writer, v)
            }
            writer.write("}}")
        }
        writer.write("],\"fontSize\":")
        writeJsonString(writer, fontSizePt.toString())
        if (includeCover && !coverDataUri.isNullOrBlank()) {
            writer.write(",\"cover\":")
            writeJsonString(writer, coverDataUri)
        }
        if (!bookTitle.isNullOrBlank()) {
            writer.write(",\"bookTitle\":")
            writeJsonString(writer, bookTitle.trim())
        }
        writer.write('}'.code)
        writer.flush()
    }

    fun fromJson(jsonString: String, fileName: String? = null): LoadedProject {
        return jsonString.byteInputStream(Charsets.UTF_8).use { stream ->
            fromJsonFromStream(stream, fileName)
        }
    }

    fun fromJsonFromStream(inputStream: InputStream, fileName: String? = null): LoadedProject {
        val bis = openBomStrippedStream(inputStream)
        val parsedChapters = ArrayList<ChapterState>()
        var fontSize = 12
        var cover: String? = null
        var storedBookTitle: String? = null

        BufferedReader(InputStreamReader(bis, Charsets.UTF_8), 32 * 1024).use { br ->
            val p = StreamingJsonScanner(br)
            p.expectObjectStart()
            var first = true
            while (!p.tryConsumeObjectEnd()) {
                if (!first) p.expectComma()
                first = false
                val key = p.readString()
                p.expectColon()
                when (key) {
                    "chapters" -> {
                        if (p.peekNonWhitespace() == '['.code) {
                            p.expectArrayStart()
                            var firstElem = true
                            while (!p.tryConsumeArrayEnd()) {
                                if (!firstElem) p.expectComma()
                                firstElem = false
                                when (p.peekNonWhitespace()) {
                                    '"'.code -> {
                                        val txt = p.readString()
                                        parsedChapters.add(ChapterState(textValue = TextFieldValue(txt)))
                                    }
                                    '{'.code -> {
                                        parsedChapters.add(readChapterObject(p))
                                    }
                                    else -> p.skipValue()
                                }
                            }
                        } else {
                            p.skipValue()
                        }
                    }
                    "fontSize" -> {
                        fontSize = readFontSize(p)
                    }
                    "cover" -> {
                        cover = readNullableString(p)
                    }
                    "bookTitle" -> {
                        storedBookTitle = readNullableString(p)
                    }
                    else -> p.skipValue()
                }
            }
        }

        if (parsedChapters.isEmpty()) {
            parsedChapters.add(ChapterState())
        }

        val fileBaseTitle = fileName
            ?.removeSuffix(".json")
            ?.removeSuffix(".JSON")
            ?.takeIf { it.isNotBlank() }

        return LoadedProject(
            title = fileBaseTitle ?: storedBookTitle,
            chapters = parsedChapters,
            fontSizePt = fontSize,
            includeCover = cover != null,
            coverDataUri = cover
        )
    }

    fun readSummaryOrNull(jsonString: String, fileName: String? = null): ProjectMetadataSummary? {
        if (jsonString.isBlank()) return null
        return jsonString.byteInputStream(Charsets.UTF_8).use { stream ->
            readSummaryFromStream(stream, fileName)
        }
    }

    /**
     * Zero-DOM streaming JSON scanner: extracts only bookTitle, fontSize, cover, and chapter count,
     * skipping chapter texts and embedded Base64 images without allocating Strings for them.
     */
    fun readSummaryFromStream(inputStream: InputStream, fileName: String? = null): ProjectMetadataSummary? {
        return try {
            val bis = openBomStrippedStream(inputStream)
            var hasChaptersArray = false
            var chapterCount = 0
            var fontSize = 12
            var cover: String? = null
            var storedBookTitle: String? = null

            BufferedReader(InputStreamReader(bis, Charsets.UTF_8), 16 * 1024).use { br ->
                val p = StreamingJsonScanner(br)
                if (p.peekNonWhitespace() != '{'.code) return null
                p.expectObjectStart()
                var first = true
                while (!p.tryConsumeObjectEnd()) {
                    if (!first) p.expectComma()
                    first = false
                    val key = p.readString()
                    p.expectColon()
                    when (key) {
                        "chapters" -> {
                            if (p.peekNonWhitespace() == '['.code) {
                                hasChaptersArray = true
                                p.expectArrayStart()
                                var firstElem = true
                                while (!p.tryConsumeArrayEnd()) {
                                    if (!firstElem) p.expectComma()
                                    firstElem = false
                                    p.skipValue()
                                    chapterCount++
                                }
                            } else {
                                p.skipValue()
                            }
                        }
                        "fontSize" -> {
                            fontSize = readFontSize(p)
                        }
                        "cover" -> {
                            cover = readNullableString(p)
                        }
                        "bookTitle" -> {
                            storedBookTitle = readNullableString(p)
                        }
                        else -> p.skipValue()
                    }
                }
            }

            if (!hasChaptersArray) return null
            val fileBaseTitle = fileName
                ?.removeSuffix(".json")
                ?.removeSuffix(".JSON")
                ?.takeIf { it.isNotBlank() }

            ProjectMetadataSummary(
                title = fileBaseTitle ?: storedBookTitle,
                chapterCount = chapterCount.coerceAtLeast(1),
                fontSizePt = fontSize,
                coverDataUri = cover
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun readChapterObject(p: StreamingJsonScanner): ChapterState {
        var text = ""
        var explicitTitle = ""
        val imagesMap = LinkedHashMap<String, String>()

        p.expectObjectStart()
        var first = true
        while (!p.tryConsumeObjectEnd()) {
            if (!first) p.expectComma()
            first = false
            val key = p.readString()
            p.expectColon()
            when (key) {
                "text" -> {
                    text = readNullableStringRaw(p) ?: ""
                }
                "title" -> {
                    explicitTitle = (readNullableStringRaw(p) ?: "").trim()
                }
                "images" -> {
                    if (p.peekNonWhitespace() == '{'.code) {
                        p.expectObjectStart()
                        var firstImg = true
                        while (!p.tryConsumeObjectEnd()) {
                            if (!firstImg) p.expectComma()
                            firstImg = false
                            val imgKey = p.readString()
                            p.expectColon()
                            val imgVal = readNullableStringRaw(p)
                            if (imgVal != null) {
                                imagesMap[imgKey] = imgVal
                            }
                        }
                    } else {
                        p.skipValue()
                    }
                }
                else -> p.skipValue()
            }
        }

        val resolvedTitle = explicitTitle.ifBlank {
            BookTextProcessor.extractFirstHeadingTitle(text, "")
        }
        return ChapterState(
            customTitle = resolvedTitle,
            textValue = TextFieldValue(text),
            images = imagesMap
        )
    }

    private fun readFontSize(p: StreamingJsonScanner): Int {
        return when (p.peekNonWhitespace()) {
            '"'.code -> (p.readString().toIntOrNull() ?: 12).coerceIn(8, 32)
            in '0'.code..'9'.code, '-'.code -> (p.readPrimitiveToken().toDoubleOrNull()?.toInt() ?: 12).coerceIn(8, 32)
            else -> {
                p.skipValue()
                12
            }
        }
    }

    private fun readNullableString(p: StreamingJsonScanner): String? {
        val raw = readNullableStringRaw(p)?.trim() ?: return null
        return raw.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun readNullableStringRaw(p: StreamingJsonScanner): String? {
        return if (p.peekNonWhitespace() == '"'.code) {
            p.readString()
        } else {
            p.skipValue()
            null
        }
    }

    private fun openBomStrippedStream(input: InputStream): BufferedInputStream {
        val bis = if (input is BufferedInputStream) input else BufferedInputStream(input, 16 * 1024)
        bis.mark(4)
        val b0 = bis.read()
        val b1 = bis.read()
        val b2 = bis.read()
        if (b0 != 0xEF || b1 != 0xBB || b2 != 0xBF) {
            bis.reset()
        }
        return bis
    }

    private fun writeJsonString(writer: Writer, value: String) {
        writer.write('"'.code)
        var start = 0
        val len = value.length
        for (i in 0 until len) {
            val ch = value[i]
            val esc: String? = when (ch) {
                '"' -> "\\\""
                '\\' -> "\\\\"
                '\b' -> "\\b"
                '\u000C' -> "\\f"
                '\n' -> "\\n"
                '\r' -> "\\r"
                '\t' -> "\\t"
                else -> if (ch.code < 0x20) String.format("\\u%04x", ch.code) else null
            }
            if (esc != null) {
                if (i > start) writer.write(value, start, i - start)
                writer.write(esc)
                start = i + 1
            }
        }
        if (start < len) writer.write(value, start, len - start)
        writer.write('"'.code)
    }

    private class StreamingJsonScanner(private val reader: Reader) {
        private var lookahead: Int = -2 // -2 = unread, -1 = EOF

        private fun nextChar(): Int {
            return if (lookahead != -2) {
                val c = lookahead
                lookahead = -2
                c
            } else {
                reader.read()
            }
        }

        private fun peekChar(): Int {
            if (lookahead == -2) {
                lookahead = reader.read()
            }
            return lookahead
        }

        fun peekNonWhitespace(): Int {
            while (true) {
                val c = peekChar()
                if (c == -1) return -1
                if (c != ' '.code && c != '\n'.code && c != '\r'.code && c != '\t'.code) {
                    return c
                }
                nextChar()
            }
        }

        fun expectObjectStart() {
            val c = peekNonWhitespace()
            if (c != '{'.code) throw IllegalArgumentException("Expected '{' but got $c")
            nextChar()
        }

        fun tryConsumeObjectEnd(): Boolean {
            if (peekNonWhitespace() == '}'.code) {
                nextChar()
                return true
            }
            return false
        }

        fun expectArrayStart() {
            val c = peekNonWhitespace()
            if (c != '['.code) throw IllegalArgumentException("Expected '[' but got $c")
            nextChar()
        }

        fun tryConsumeArrayEnd(): Boolean {
            if (peekNonWhitespace() == ']'.code) {
                nextChar()
                return true
            }
            return false
        }

        fun expectComma() {
            val c = peekNonWhitespace()
            if (c != ','.code) throw IllegalArgumentException("Expected ',' but got $c")
            nextChar()
        }

        fun expectColon() {
            val c = peekNonWhitespace()
            if (c != ':'.code) throw IllegalArgumentException("Expected ':' but got $c")
            nextChar()
        }

        fun readString(): String {
            val quote = peekNonWhitespace()
            if (quote != '"'.code) throw IllegalArgumentException("Expected '\"' but got $quote")
            nextChar()
            val sb = StringBuilder(64)
            while (true) {
                val c = nextChar()
                if (c == -1) throw EOFException("Unterminated JSON string")
                if (c == '"'.code) return sb.toString()
                if (c == '\\'.code) {
                    val esc = nextChar()
                    when (esc) {
                        '"'.code -> sb.append('"')
                        '\\'.code -> sb.append('\\')
                        '/'.code -> sb.append('/')
                        'b'.code -> sb.append('\b')
                        'f'.code -> sb.append('\u000C')
                        'n'.code -> sb.append('\n')
                        'r'.code -> sb.append('\r')
                        't'.code -> sb.append('\t')
                        'u'.code -> {
                            var code = 0
                            repeat(4) {
                                val h = nextChar()
                                val digit = when (h) {
                                    in '0'.code..'9'.code -> h - '0'.code
                                    in 'a'.code..'f'.code -> h - 'a'.code + 10
                                    in 'A'.code..'F'.code -> h - 'A'.code + 10
                                    else -> throw IllegalArgumentException("Invalid unicode escape")
                                }
                                code = (code shl 4) or digit
                            }
                            sb.append(code.toChar())
                        }
                        else -> throw IllegalArgumentException("Invalid escape '\\${esc.toChar()}'")
                    }
                } else {
                    sb.append(c.toChar())
                }
            }
        }

        fun readPrimitiveToken(): String {
            val first = peekNonWhitespace()
            if (first == -1) return ""
            val sb = StringBuilder(16)
            while (true) {
                val c = peekChar()
                if (c == -1 || c == ','.code || c == '}'.code || c == ']'.code ||
                    c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code
                ) {
                    break
                }
                sb.append(nextChar().toChar())
            }
            return sb.toString()
        }

        fun skipValue() {
            when (val c = peekNonWhitespace()) {
                '"'.code -> skipString()
                '{'.code -> {
                    expectObjectStart()
                    var first = true
                    while (!tryConsumeObjectEnd()) {
                        if (!first) expectComma()
                        first = false
                        skipString()
                        expectColon()
                        skipValue()
                    }
                }
                '['.code -> {
                    expectArrayStart()
                    var first = true
                    while (!tryConsumeArrayEnd()) {
                        if (!first) expectComma()
                        first = false
                        skipValue()
                    }
                }
                -1 -> throw EOFException("Unexpected EOF skipping JSON value")
                else -> readPrimitiveToken()
            }
        }

        private fun skipString() {
            val quote = peekNonWhitespace()
            if (quote != '"'.code) throw IllegalArgumentException("Expected '\"' while skipping string")
            nextChar()
            while (true) {
                val c = nextChar()
                if (c == -1) throw EOFException("Unterminated JSON string")
                if (c == '"'.code) return
                if (c == '\\'.code) {
                    val esc = nextChar()
                    if (esc == -1) throw EOFException("Unterminated escape")
                    if (esc == 'u'.code) {
                        repeat(4) {
                            if (nextChar() == -1) throw EOFException("Truncated unicode escape")
                        }
                    }
                }
            }
        }
    }
}
