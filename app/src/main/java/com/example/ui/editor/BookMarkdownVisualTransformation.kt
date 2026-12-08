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

        return buildAnnotatedString {
            append(raw)

            for (line in lines) {
                if (line.startIndex >= line.endIndex) continue
                val start = line.startIndex
                val end = line.endIndex

                when (line.role) {
                    EditorLineRole.HEADING_1 -> {
                        addStyle(
                            SpanStyle(
                                fontSize = (editorBaseSp * 1.38f).roundToInt().sp,
                                fontWeight = FontWeight.Bold,
                                color = BookPalette.InkPrimary
                            ),
                            start,
                            end
                        )
                    }
                    EditorLineRole.HEADING_2 -> {
                        addStyle(
                            SpanStyle(
                                fontSize = (editorBaseSp * 1.18f).roundToInt().sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPalette.HeaderNavy
                            ),
                            start,
                            end
                        )
                    }
                    EditorLineRole.HEADING_3 -> {
                        addStyle(
                            SpanStyle(
                                fontSize = (editorBaseSp * 1.08f).roundToInt().sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPalette.SlateText
                            ),
                            start,
                            end
                        )
                    }
                    EditorLineRole.BLOCKQUOTE -> {
                        addStyle(
                            SpanStyle(
                                fontStyle = FontStyle.Italic,
                                color = BookPalette.MutedText
                            ),
                            start,
                            end
                        )
                    }
                    EditorLineRole.HORIZONTAL_RULE -> {
                        addStyle(
                            SpanStyle(
                                fontFamily = JetBrainsMonoFamily,
                                color = BookPalette.SubtleInk,
                                fontWeight = FontWeight.Bold
                            ),
                            start,
                            end
                        )
                    }
                    EditorLineRole.IMAGE_TAG -> {
                        addStyle(
                            SpanStyle(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = (editorBaseSp * 0.88f).roundToInt().sp,
                                fontWeight = FontWeight.Medium,
                                color = BookPalette.AccentEmeraldText,
                                background = BookPalette.AccentEmeraldSoft
                            ),
                            start,
                            end
                        )
                    }
                    EditorLineRole.TABLE_LINE -> {
                        addStyle(
                            SpanStyle(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = (editorBaseSp * 0.85f).roundToInt().sp,
                                color = BookPalette.HeaderNavy,
                                background = Color(0xFFF1F5F9)
                            ),
                            start,
                            end
                        )
                    }
                    EditorLineRole.LIST_ITEM -> {
                        addStyle(
                            SpanStyle(color = BookPalette.SlateText),
                            start,
                            end
                        )
                    }
                    EditorLineRole.NORMAL -> Unit
                }

                if (line.markerPrefixLength > 0 && start + line.markerPrefixLength <= end) {
                    addStyle(
                        SpanStyle(
                            color = BookPalette.SubtleInk,
                            fontWeight = FontWeight.Normal,
                            fontFamily = JetBrainsMonoFamily
                        ),
                        start,
                        start + line.markerPrefixLength
                    )
                }

                // Inline styling within normal/heading/list/quote lines
                if (line.role != EditorLineRole.IMAGE_TAG && line.role != EditorLineRole.TABLE_LINE) {
                    applyInlineStyles(raw, start, end)
                }
            }
        }
    }

    private fun AnnotatedString.Builder.applyInlineStyles(raw: String, lineStart: Int, lineEnd: Int) {
        val slice = raw.substring(lineStart, lineEnd)
        for (match in INLINE_TOKEN_REGEX.findAll(slice)) {
            val token = match.value
            val absStart = lineStart + match.range.first
            val absEnd = lineStart + match.range.last + 1
            when {
                token.startsWith("***") && token.endsWith("***") && token.length > 6 -> {
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic), absStart, absEnd)
                }
                (token.startsWith("**") && token.endsWith("**") && token.length > 4) ||
                    (token.startsWith("__") && token.endsWith("__") && token.length > 4) -> {
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold), absStart, absEnd)
                }
                (token.startsWith("*") && token.endsWith("*") && token.length > 2) ||
                    (token.startsWith("_") && token.endsWith("_") && token.length > 2) -> {
                    addStyle(SpanStyle(fontStyle = FontStyle.Italic), absStart, absEnd)
                }
                token.startsWith("`") && token.endsWith("`") && token.length > 2 -> {
                    addStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFamily,
                            background = Color(0xFFF1F5F9),
                            color = BookPalette.HeaderNavy
                        ),
                        absStart,
                        absEnd
                    )
                }
            }
        }
        for (imgMatch in INLINE_IMAGE_REGEX.findAll(slice)) {
            val absStart = lineStart + imgMatch.range.first
            val absEnd = lineStart + imgMatch.range.last + 1
            addStyle(
                SpanStyle(
                    fontFamily = JetBrainsMonoFamily,
                    color = BookPalette.AccentEmeraldText,
                    background = BookPalette.AccentEmeraldSoft
                ),
                absStart,
                absEnd
            )
        }
    }

    companion object {
        private val INLINE_TOKEN_REGEX =
            Regex("""(\*\*\*[^*]+\*\*\*|\*\*[^*]+\*\*|__[^_]+__|(?<!\*)\*[^*]+\*(?!\*)|(?<!_)_[^_]+_(?!_)|`[^`]+`)""")
        private val INLINE_IMAGE_REGEX =
            Regex("""\[(?:Insertar imagen|IMAGEN):\s*[^\]]+\]""", RegexOption.IGNORE_CASE)
    }
}
