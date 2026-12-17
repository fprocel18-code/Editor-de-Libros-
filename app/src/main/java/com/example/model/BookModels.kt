package com.example.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.input.TextFieldValue
import java.io.File
import java.util.UUID

enum class AppWorkspace {
    LIBRARY,
    BOOK_ORGANIZATION,
    CHAPTER_EDITOR
}

enum class SaveStatus {
    SAVED,
    SAVING,
    UNSAVED,
    DRAFT_ONLY
}

enum class LibrarySortOption {
    RECENT,
    NAME_ASC,
    CHAPTERS_DESC
}

enum class LibraryViewMode {
    GRID,
    LIST
}

enum class PromptAutomationMode {
    NONE,
    DELETE,
    REPLACE
}

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF"),
    DOCX(
        "docx",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "Word (DOCX)"
    ),
    EPUB("epub", "application/epub+zip", "EPUB (eBook)")
}

@Immutable
data class BookLibraryItem(
    val documentUriString: String,
    val fileName: String,
    val displayTitle: String,
    val chapterCount: Int,
    val lastModifiedMillis: Long,
    val fontSizePt: Int
)

@Immutable
data class ChapterState(
    val id: String = UUID.randomUUID().toString(),
    val customTitle: String = "",
    val textValue: TextFieldValue = TextFieldValue(""),
    val images: Map<String, String> = emptyMap(),
    val markerA: Int? = null,
    val markerB: Int? = null,
    val cachedWordCount: Int = -1,
    val cachedResolvedTitle: String? = null
) {
    /**
     * Counts unique images using an O(1) structural signature instead of hashing full
     * multi-hundred-KB Base64 strings repeatedly on the UI thread.
     */
    val uniqueImageCount: Int
        get() {
            if (images.isEmpty()) return 0
            if (images.size == 1) return 1
            val seen = HashSet<String>(images.size)
            for (dataUri in images.values) {
                seen.add(fastDataUriSignature(dataUri))
            }
            return seen.size
        }

    val uniqueImageThumbnails: List<Pair<String, String>>
        get() {
            if (images.isEmpty()) return emptyList()
            val seenSig = HashSet<String>(images.size)
            val result = ArrayList<Pair<String, String>>(images.size)
            for ((key, dataUri) in images) {
                if (seenSig.add(fastDataUriSignature(dataUri))) {
                    result.add(key to dataUri)
                }
            }
            return result
        }

    companion object {
        private fun fastDataUriSignature(dataUri: String): String {
            val len = dataUri.length
            if (len <= 64) return dataUri
            val mid = len / 2
            return buildString(48) {
                append(len)
                append(':')
                append(dataUri, 0, 16)
                append(':')
                append(dataUri, mid, (mid + 12).coerceAtMost(len))
                append(':')
                append(dataUri, len - 16, len)
            }
        }
    }
}

@Immutable
data class ExportResult(
    val file: File,
    val fileName: String,
    val mimeType: String,
    val format: ExportFormat
)

data class TextSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false
)

sealed class BookBlock {
    data class Heading(val level: Int, val spans: List<TextSpan>) : BookBlock()
    data class Paragraph(val spans: List<TextSpan>) : BookBlock()
    data class BulletListItem(val spans: List<TextSpan>) : BookBlock()
    data class OrderedListItem(val number: Int, val spans: List<TextSpan>) : BookBlock()
    data class BlockQuote(val spans: List<TextSpan>) : BookBlock()
    data object HorizontalRule : BookBlock()
    data class ImageBlock(val dataUri: String) : BookBlock()
    data class TableBlock(
        val headers: List<List<TextSpan>>,
        val rows: List<List<List<TextSpan>>>
    ) : BookBlock()
}
