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
    val coverDataUri: String?,
    val fontSizePt: Int
)

@Immutable
data class ChapterState(
    val id: String = UUID.randomUUID().toString(),
    val customTitle: String = "",
    val textValue: TextFieldValue = TextFieldValue(""),
    val images: Map<String, String> = emptyMap(),
    val markerA: Int? = null,
    val markerB: Int? = null
) {
    val uniqueImageThumbnails: List<Pair<String, String>>
        get() {
            val seenData = HashSet<String>()
            val result = ArrayList<Pair<String, String>>()
            for ((key, dataUri) in images) {
                if (seenData.add(dataUri)) {
                    result.add(key to dataUri)
                }
            }
            return result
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
