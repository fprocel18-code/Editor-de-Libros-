package com.example.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp
import com.example.domain.BookTextProcessor
import com.example.domain.BookTextProcessor.EditorLineRole
import com.example.ui.theme.BookPalette
import com.example.ui.theme.JetBrainsMonoFamily
import kotlin.math.roundToInt

class BookMarkdownVisualTransformation(
    private val baseFontSizePt: Int
) : VisualTransformation {

    private var lastInputText: String? = null
    private var lastAnnotated: AnnotatedString? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val cached = if (raw == lastInputText) lastAnnotated else null
        val styled = cached ?: buildStyledText(raw).also {
            lastInputText = raw
            lastAnnotated = it
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }

    private fun buildStyledText(raw: String): AnnotatedString {
        if (raw.isEmpty()) return AnnotatedString("")
        val editorBaseSp = (baseFontSizePt + 3).coerceIn(14, 24).toFloat()
        val lines = BookTextProcessor.classifyLinesForEditor(raw)

        val h1Style = SpanStyle(
            fontSize = (editorBaseSp * 1.38f).roundToInt().sp,
            fontWeight = FontWeight.Bold,
            color = BookPalette.InkPrimary
        )
        val h2Style = SpanStyle(
            fontSize = (editorBaseSp * 1.18f).roundToInt().sp,
            fontWeight = FontWeight.SemiBold,
            color = BookPalette.HeaderNavy
        )
        val h3Style = SpanStyle(
            fontSize = (editorBaseSp * 1.08f).roundToInt().sp,
            fontWeight = FontWeight.SemiBold,
            color = BookPalette.SlateText
        )
        val quoteStyle = SpanStyle(
            fontStyle = FontStyle.Italic,
            color = BookPalette.MutedText
        )
        val hrStyle = SpanStyle(
            fontFamily = JetBrainsMonoFamily,
            color = BookPalette.SubtleInk,
            fontWeight = FontWeight.Bold
        )
        val imageTagStyle = SpanStyle(
            fontFamily = JetBrainsMonoFamily,
            fontSize = (editorBaseSp * 0.88f).roundToInt().sp,
            fontWeight = FontWeight.Medium,
            color = BookPalette.AccentEmeraldText,
            background = BookPalette.AccentEmeraldSoft
        )
        val tableStyle = SpanStyle(
            fontFamily = JetBrainsMonoFamily,
            fontSize = (editorBaseSp * 0.85f).roundToInt().sp,
            color = BookPalette.HeaderNavy,
            background = Color(0xFFF1F5F9)
        )
        val listStyle = SpanStyle(color = BookPalette.SlateText)
        val prefixStyle = SpanStyle(
            color = BookPalette.SubtleInk,
            fontWeight = FontWeight.Normal,
            fontFamily = JetBrainsMonoFamily
        )

        return buildAnnotatedString {
            append(raw)

            for (line in lines) {
                if (line.startIndex >= line.endIndex) continue
                val start = line.startIndex
                val end = line.endIndex

                when (line.role) {
                    EditorLineRole.HEADING_1 -> addStyle(h1Style, start, end)
                    EditorLineRole.HEADING_2 -> addStyle(h2Style, start, end)
                    EditorLineRole.HEADING_3 -> addStyle(h3Style, start, end)
                    EditorLineRole.BLOCKQUOTE -> addStyle(quoteStyle, start, end)
                    EditorLineRole.HORIZONTAL_RULE -> addStyle(hrStyle, start, end)
                    EditorLineRole.IMAGE_TAG -> addStyle(imageTagStyle, start, end)
                    EditorLineRole.TABLE_LINE -> addStyle(tableStyle, start, end)
                    EditorLineRole.LIST_ITEM -> addStyle(listStyle, start, end)
                    EditorLineRole.NORMAL -> Unit
                }

                if (line.markerPrefixLength > 0 && start + line.markerPrefixLength <= end) {
                    addStyle(prefixStyle, start, start + line.markerPrefixLength)
                }

                if (line.role != EditorLineRole.IMAGE_TAG && line.role != EditorLineRole.TABLE_LINE) {
                    applyInlineStyles(raw, start, end)
                }
            }
        }
    }

    private fun AnnotatedString.Builder.applyInlineStyles(raw: String, lineStart: Int, lineEnd: Int) {
        var hasDelim = false
        var hasBracket = false
        for (idx in lineStart until lineEnd) {
            when (raw[idx]) {
                '*', '_', '`' -> hasDelim = true
                '[' -> hasBracket = true
            }
            if (hasDelim && hasBracket) break
        }
        if (!hasDelim && !hasBracket) return

        val slice = raw.subSequence(lineStart, lineEnd)
        if (hasDelim) {
            for (match in INLINE_TOKEN_REGEX.findAll(slice)) {
                val absStart = lineStart + match.range.first
                val absEnd = lineStart + match.range.last + 1
                val len = absEnd - absStart
                val c0 = raw[absStart]
                val c1 = if (len > 1) raw[absStart + 1] else '\u0000'
                val c2 = if (len > 2) raw[absStart + 2] else '\u0000'
                when {
                    c0 == '*' && c1 == '*' && c2 == '*' && len > 6 -> {
                        addStyle(BOLD_ITALIC_STYLE, absStart, absEnd)
                    }
                    ((c0 == '*' && c1 == '*') || (c0 == '_' && c1 == '_')) && len > 4 -> {
                        addStyle(BOLD_STYLE, absStart, absEnd)
                    }
                    (c0 == '*' || c0 == '_') && len > 2 -> {
                        addStyle(ITALIC_STYLE, absStart, absEnd)
                    }
                    c0 == '`' && len > 2 -> {
                        addStyle(CODE_STYLE, absStart, absEnd)
                    }
                }
            }
        }
        if (hasBracket) {
            for (imgMatch in INLINE_IMAGE_REGEX.findAll(slice)) {
                val absStart = lineStart + imgMatch.range.first
                val absEnd = lineStart + imgMatch.range.last + 1
                addStyle(INLINE_IMG_STYLE, absStart, absEnd)
            }
        }
    }

    companion object {
        private val INLINE_TOKEN_REGEX =
            Regex("""(\*\*\*[^*]+\*\*\*|\*\*[^*]+\*\*|__[^_]+__|(?<!\*)\*[^*]+\*(?!\*)|(?<!_)_[^_]+_(?!_)|`[^`]+`)""")
        private val INLINE_IMAGE_REGEX =
            Regex("""\[(?:Insertar imagen|IMAGEN):\s*[^\]]+\]""", RegexOption.IGNORE_CASE)

        private val BOLD_ITALIC_STYLE = SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
        private val BOLD_STYLE = SpanStyle(fontWeight = FontWeight.Bold)
        private val ITALIC_STYLE = SpanStyle(fontStyle = FontStyle.Italic)
        private val CODE_STYLE = SpanStyle(
            fontFamily = JetBrainsMonoFamily,
            background = Color(0xFFF1F5F9),
            color = BookPalette.HeaderNavy
        )
        private val INLINE_IMG_STYLE = SpanStyle(
            fontFamily = JetBrainsMonoFamily,
            color = BookPalette.AccentEmeraldText,
            background = BookPalette.AccentEmeraldSoft
        )
    }
}
