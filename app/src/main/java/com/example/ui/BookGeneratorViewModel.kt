package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.BookTextProcessor
import com.example.domain.ProjectJsonSerializer
import com.example.export.DocxBookExporter
import com.example.export.EpubBookExporter
import com.example.export.PdfBookExporter
import com.example.model.ChapterState
import com.example.model.ExportFormat
import com.example.model.ExportResult
import com.example.model.PromptAutomationMode
import com.example.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

@Immutable
data class BookUiState(
    val bookTitle: String = "",
    val includeCover: Boolean = false,
    val coverDataUri: String? = null,
    val fontSizePt: Int = 12,
    val estimatedPages: Int = 1,
    val findText: String = "",
    val replaceText: String = "",
    val matchCase: Boolean = false,
    val promptMode: PromptAutomationMode = PromptAutomationMode.NONE,
    val batchCountText: String = "5",
    val chapters: List<ChapterState> = listOf(ChapterState()),
    val fullscreenChapterId: String? = null,
    val pendingDeleteChapterId: String? = null,
    val exportingFormat: ExportFormat? = null,
    val lastExportResult: ExportResult? = null,
    val snackbarMessage: String? = null
)

class BookGeneratorViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(BookUiState())
    val uiState: StateFlow<BookUiState> = _uiState.asStateFlow()

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun dismissExportResult() {
        _uiState.update { it.copy(lastExportResult = null) }
    }

    fun updateBookTitle(title: String) {
        _uiState.update { it.copy(bookTitle = title) }
    }

    fun toggleIncludeCover(enabled: Boolean) {
        _uiState.update { state ->
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = state.chapters,
                fontSizePt = state.fontSizePt,
                includeCover = enabled,
                coverDataUri = state.coverDataUri
            )
            state.copy(includeCover = enabled, estimatedPages = pages)
        }
    }

    fun setCoverImageFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                ImageUtils.uriToDataUri(context, uri, maxDimension = 1280)
            }
            if (result != null) {
                _uiState.update { state ->
                    val dataUri = result.second
                    val pages = BookTextProcessor.calculateEstimatedPages(
                        chapters = state.chapters,
                        fontSizePt = state.fontSizePt,
                        includeCover = state.includeCover,
                        coverDataUri = dataUri
                    )
                    state.copy(coverDataUri = dataUri, estimatedPages = pages)
                }
            } else {
                _uiState.update { it.copy(snackbarMessage = "No se pudo cargar la imagen de portada.") }
            }
        }
    }

    fun updateFontSize(fontSize: Int) {
        val clamped = fontSize.coerceIn(8, 32)
        _uiState.update { state ->
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = state.chapters,
                fontSizePt = clamped,
                includeCover = state.includeCover,
                coverDataUri = state.coverDataUri
            )
            state.copy(fontSizePt = clamped, estimatedPages = pages)
        }
    }

    fun updateFindText(value: String) {
        _uiState.update { it.copy(findText = value) }
    }

    fun updateReplaceText(value: String) {
        _uiState.update { it.copy(replaceText = value) }
    }

    fun toggleMatchCase(enabled: Boolean) {
        _uiState.update { it.copy(matchCase = enabled) }
    }

    fun replaceAllInBook() {
        val current = _uiState.value
        if (current.findText.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Por favor, ingresa el texto que deseas buscar.") }
            return
        }
        val (updatedChapters, total) = BookTextProcessor.replaceAllInChapters(
            chapters = current.chapters,
            findText = current.findText,
            replaceText = current.replaceText,
            matchCase = current.matchCase
        )
        if (total > 0) {
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = updatedChapters,
                fontSizePt = current.fontSizePt,
                includeCover = current.includeCover,
                coverDataUri = current.coverDataUri
            )
            _uiState.update {
                it.copy(
                    chapters = updatedChapters,
                    estimatedPages = pages,
                    snackbarMessage = "¡Éxito! Se realizaron $total reemplazos en todo el libro."
                )
            }
        } else {
            _uiState.update { it.copy(snackbarMessage = "No se encontró el texto en ningún capítulo.") }
        }
    }

    fun toggleDeletePrompts(checked: Boolean) {
        val mode = if (checked) PromptAutomationMode.DELETE else PromptAutomationMode.NONE
        _uiState.update { it.copy(promptMode = mode) }
    }

    fun toggleReplacePrompts(checked: Boolean) {
        val mode = if (checked) PromptAutomationMode.REPLACE else PromptAutomationMode.NONE
        _uiState.update { it.copy(promptMode = mode) }
    }

    fun updateBatchCount(text: String) {
        val filtered = text.filter { it.isDigit() }.take(3)
        _uiState.update { it.copy(batchCountText = filtered) }
    }

    fun addMultipleChapters() {
        val count = _uiState.value.batchCountText.toIntOrNull()
        if (count == null || count <= 0) {
            _uiState.update { it.copy(snackbarMessage = "Por favor, ingresa un número válido de capítulos.") }
            return
        }
        val capped = count.coerceAtMost(100)
        _uiState.update { state ->
            val additions = List(capped) { ChapterState() }
            val updated = state.chapters + additions
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = updated,
                fontSizePt = state.fontSizePt,
                includeCover = state.includeCover,
                coverDataUri = state.coverDataUri
            )
            state.copy(chapters = updated, estimatedPages = pages)
        }
    }

    fun addChapterAtEnd() {
        _uiState.update { state ->
            val updated = state.chapters + ChapterState()
            state.copy(chapters = updated)
        }
    }

    fun addChapterAfter(chapterId: String) {
        _uiState.update { state ->
            val idx = state.chapters.indexOfFirst { it.id == chapterId }
            val mutable = state.chapters.toMutableList()
            if (idx >= 0) {
                mutable.add(idx + 1, ChapterState())
            } else {
                mutable.add(ChapterState())
            }
            state.copy(chapters = mutable)
        }
    }

    fun requestDeleteChapter(chapterId: String) {
        _uiState.update { it.copy(pendingDeleteChapterId = chapterId) }
    }

    fun dismissDeleteChapter() {
        _uiState.update { it.copy(pendingDeleteChapterId = null) }
    }

    fun confirmDeleteChapter() {
        _uiState.update { state ->
            val targetId = state.pendingDeleteChapterId ?: return@update state
            val remaining = state.chapters.filterNot { it.id == targetId }
            val finalChapters = remaining.ifEmpty { listOf(ChapterState()) }
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = finalChapters,
                fontSizePt = state.fontSizePt,
                includeCover = state.includeCover,
                coverDataUri = state.coverDataUri
            )
            val fullscreenId = if (state.fullscreenChapterId == targetId) null else state.fullscreenChapterId
            state.copy(
                chapters = finalChapters,
                pendingDeleteChapterId = null,
                fullscreenChapterId = fullscreenId,
                estimatedPages = pages
            )
        }
    }

    fun updateChapterText(chapterId: String, newValue: TextFieldValue) {
        _uiState.update { state ->
            val mode = state.promptMode
            var textDidChange = false
            val updatedChapters = state.chapters.map { chapter ->
                if (chapter.id != chapterId) {
                    chapter
                } else {
                    val textChanged = newValue.text != chapter.textValue.text
                    if (textChanged) textDidChange = true
                    if (textChanged && mode != PromptAutomationMode.NONE) {
                        val (processedText, newCursor) = BookTextProcessor.processPromptsInText(
                            text = newValue.text,
                            cursorPosition = newValue.selection.start,
                            mode = mode
                        )
                        val finalField = if (processedText != newValue.text) {
                            TextFieldValue(
                                text = processedText,
                                selection = TextRange(newCursor)
                            )
                        } else {
                            newValue
                        }
                        chapter.copy(textValue = finalField)
                    } else {
                        chapter.copy(textValue = newValue)
                    }
                }
            }
            val pages = if (textDidChange) {
                BookTextProcessor.calculateEstimatedPages(
                    chapters = updatedChapters,
                    fontSizePt = state.fontSizePt,
                    includeCover = state.includeCover,
                    coverDataUri = state.coverDataUri
                )
            } else {
                state.estimatedPages
            }
            state.copy(chapters = updatedChapters, estimatedPages = pages)
        }
    }

    fun insertSingleImageAtCursor(context: Context, chapterId: String, uri: Uri) {
        viewModelScope.launch {
            val encoded = withContext(Dispatchers.IO) {
                ImageUtils.uriToDataUri(context, uri)
            }
            if (encoded == null) {
                _uiState.update { it.copy(snackbarMessage = "No se pudo insertar la imagen.") }
                return@launch
            }
            val dataUri = encoded.second
            _uiState.update { state ->
                val imgId = "id_${System.currentTimeMillis()}"
                val imgTag = "\n[IMAGEN: $imgId]\n"
                val updatedChapters = state.chapters.map { chapter ->
                    if (chapter.id != chapterId) {
                        chapter
                    } else {
                        val currentText = chapter.textValue.text
                        val startPos = min(chapter.textValue.selection.start, chapter.textValue.selection.end)
                            .coerceIn(0, currentText.length)
                        val endPos = max(chapter.textValue.selection.start, chapter.textValue.selection.end)
                            .coerceIn(0, currentText.length)
                        val newText = currentText.substring(0, startPos) + imgTag + currentText.substring(endPos)
                        val cursor = startPos + imgTag.length
                        val newImages = chapter.images.toMutableMap().apply { put(imgId, dataUri) }
                        chapter.copy(
                            textValue = TextFieldValue(newText, TextRange(cursor)),
                            images = newImages
                        )
                    }
                }
                val pages = BookTextProcessor.calculateEstimatedPages(
                    chapters = updatedChapters,
                    fontSizePt = state.fontSizePt,
                    includeCover = state.includeCover,
                    coverDataUri = state.coverDataUri
                )
                state.copy(chapters = updatedChapters, estimatedPages = pages)
            }
        }
    }

    fun loadMultipleImagesIntoChapter(context: Context, chapterId: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val loadedPairs = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> ImageUtils.uriToDataUri(context, uri) }
            }
            if (loadedPairs.isEmpty()) {
                _uiState.update { it.copy(snackbarMessage = "No se pudieron cargar las imágenes.") }
                return@launch
            }
            _uiState.update { state ->
                val updatedChapters = state.chapters.map { chapter ->
                    if (chapter.id != chapterId) {
                        chapter
                    } else {
                        val newImages = chapter.images.toMutableMap()
                        for ((rawName, dataUri) in loadedPairs) {
                            val fullName = rawName.lowercase()
                            val dotIdx = fullName.lastIndexOf('.')
                            val nameWithoutExt = if (dotIdx > 0) fullName.substring(0, dotIdx) else fullName
                            newImages[fullName] = dataUri
                            newImages[nameWithoutExt] = dataUri
                        }
                        chapter.copy(images = newImages)
                    }
                }
                state.copy(
                    chapters = updatedChapters,
                    snackbarMessage = "${loadedPairs.size} imagen(es) cargada(s) en el capítulo."
                )
            }
        }
    }

    fun insertImageKeyTagAtCursor(chapterId: String, imageKey: String) {
        _uiState.update { state ->
            val tag = if (imageKey.startsWith("id_")) "\n[IMAGEN: $imageKey]\n" else "\n[Insertar imagen: $imageKey]\n"
            val updatedChapters = state.chapters.map { chapter ->
                if (chapter.id != chapterId) {
                    chapter
                } else {
                    val currentText = chapter.textValue.text
                    val startPos = min(chapter.textValue.selection.start, chapter.textValue.selection.end)
                        .coerceIn(0, currentText.length)
                    val endPos = max(chapter.textValue.selection.start, chapter.textValue.selection.end)
                        .coerceIn(0, currentText.length)
                    val newText = currentText.substring(0, startPos) + tag + currentText.substring(endPos)
                    chapter.copy(
                        textValue = TextFieldValue(newText, TextRange(startPos + tag.length))
                    )
                }
            }
            state.copy(chapters = updatedChapters)
        }
    }

    fun setMarker(chapterId: String, isMarkerA: Boolean) {
        _uiState.update { state ->
            val updatedChapters = state.chapters.map { chapter ->
                if (chapter.id != chapterId) {
                    chapter
                } else {
                    val pos = chapter.textValue.selection.start.coerceIn(0, chapter.textValue.text.length)
                    if (isMarkerA) chapter.copy(markerA = pos) else chapter.copy(markerB = pos)
                }
            }
            state.copy(chapters = updatedChapters)
        }
    }

    fun copyBetweenMarkers(context: Context, chapterId: String) {
        val chapter = _uiState.value.chapters.firstOrNull { it.id == chapterId } ?: return
        val a = chapter.markerA
        val b = chapter.markerB
        if (a == null || b == null) {
            _uiState.update {
                it.copy(snackbarMessage = "Por favor, establece tanto el Marcador A como el Marcador B antes de copiar.")
            }
            return
        }
        val text = chapter.textValue.text
        val start = min(a, b).coerceIn(0, text.length)
        val end = max(a, b).coerceIn(0, text.length)
        val selected = text.substring(start, end)
        if (selected.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = "El rango seleccionado entre los marcadores está vacío.")
            }
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Fragmento del capítulo", selected))
        _uiState.update { it.copy(snackbarMessage = "¡Texto copiado al portapapeles con éxito!") }
    }

    fun openFullscreen(chapterId: String) {
        _uiState.update { it.copy(fullscreenChapterId = chapterId) }
    }

    fun closeFullscreen() {
        _uiState.update { it.copy(fullscreenChapterId = null) }
    }

    fun getSuggestedFileName(extension: String): String {
        val base = BookTextProcessor.sanitizeBookFileName(_uiState.value.bookTitle)
        return "$base.$extension"
    }

    fun saveProjectToUri(context: Context, uri: Uri) {
        val current = _uiState.value
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val json = ProjectJsonSerializer.toJson(
                        chapters = current.chapters,
                        fontSizePt = current.fontSizePt,
                        includeCover = current.includeCover,
                        coverDataUri = current.coverDataUri
                    )
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(json.toByteArray(Charsets.UTF_8))
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            _uiState.update {
                it.copy(
                    snackbarMessage = if (ok) "Proyecto guardado correctamente." else "Error al guardar el proyecto."
                )
            }
        }
    }

    fun loadProjectFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    val fileName = ImageUtils.queryDisplayName(context, uri)
                    val content = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: return@withContext null
                    ProjectJsonSerializer.fromJson(content, fileName)
                } catch (_: Exception) {
                    null
                }
            }
            if (loaded == null) {
                _uiState.update {
                    it.copy(snackbarMessage = "Error: El archivo no es válido o está corrupto.")
                }
                return@launch
            }
            _uiState.update { state ->
                val pages = BookTextProcessor.calculateEstimatedPages(
                    chapters = loaded.chapters,
                    fontSizePt = loaded.fontSizePt,
                    includeCover = loaded.includeCover,
                    coverDataUri = loaded.coverDataUri
                )
                state.copy(
                    bookTitle = loaded.title ?: state.bookTitle,
                    chapters = loaded.chapters,
                    fontSizePt = loaded.fontSizePt,
                    includeCover = loaded.includeCover,
                    coverDataUri = loaded.coverDataUri,
                    estimatedPages = pages,
                    snackbarMessage = "Proyecto cargado correctamente."
                )
            }
        }
    }

    fun exportBook(context: Context, format: ExportFormat) {
        val current = _uiState.value
        val hasContent = current.chapters.any { it.textValue.text.trim().isNotEmpty() }
        if (!hasContent) {
            _uiState.update { it.copy(snackbarMessage = "El libro está vacío.") }
            return
        }

        _uiState.update { it.copy(exportingFormat = format) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val fileName = "${BookTextProcessor.sanitizeBookFileName(current.bookTitle)}.${format.extension}"
                    val outFile = File(exportsDir, fileName)
                    when (format) {
                        ExportFormat.PDF -> PdfBookExporter.export(
                            outputFile = outFile,
                            chapters = current.chapters,
                            fontSizePt = current.fontSizePt,
                            includeCover = current.includeCover,
                            coverDataUri = current.coverDataUri
                        )
                        ExportFormat.DOCX -> DocxBookExporter.export(
                            outputFile = outFile,
                            chapters = current.chapters,
                            fontSizePt = current.fontSizePt,
                            includeCover = current.includeCover,
                            coverDataUri = current.coverDataUri
                        )
                        ExportFormat.EPUB -> EpubBookExporter.export(
                            outputFile = outFile,
                            bookTitle = current.bookTitle,
                            chapters = current.chapters,
                            fontSizePt = current.fontSizePt,
                            includeCover = current.includeCover,
                            coverDataUri = current.coverDataUri
                        )
                    }
                    ExportResult(
                        file = outFile,
                        fileName = fileName,
                        mimeType = format.mimeType,
                        format = format
                    )
                } catch (_: Exception) {
                    null
                }
            }

            if (result != null) {
                _uiState.update {
                    it.copy(
                        exportingFormat = null,
                        lastExportResult = result
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        exportingFormat = null,
                        snackbarMessage = "Ocurrió un error al generar el archivo ${format.label}."
                    )
                }
            }
        }
    }

    fun writeExportToUri(context: Context, result: ExportResult, targetUri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(targetUri)?.use { os ->
                        result.file.inputStream().use { input ->
                            input.copyTo(os)
                        }
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            _uiState.update {
                it.copy(
                    lastExportResult = null,
                    snackbarMessage = if (ok) {
                        "Guardado: ${result.fileName}"
                    } else {
                        "No se pudo guardar el archivo."
                    }
                )
            }
        }
    }
}
