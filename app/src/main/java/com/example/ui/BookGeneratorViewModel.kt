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
import com.example.data.LibraryLoadResult
import com.example.data.ProjectLibraryRepository
import com.example.domain.BookTextProcessor
import com.example.domain.LoadedProject
import com.example.domain.ProjectJsonSerializer
import com.example.export.DocxBookExporter
import com.example.export.EpubBookExporter
import com.example.export.PdfBookExporter
import com.example.model.AppWorkspace
import com.example.model.BookLibraryItem
import com.example.model.ChapterState
import com.example.model.ExportFormat
import com.example.model.ExportResult
import com.example.model.LibrarySortOption
import com.example.model.LibraryViewMode
import com.example.model.PromptAutomationMode
import com.example.model.SaveStatus
import com.example.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections
import kotlin.math.max
import kotlin.math.min

@Immutable
data class BookUiState(
    val workspace: AppWorkspace = AppWorkspace.LIBRARY,
    // Library workspace
    val isFolderLinked: Boolean = false,
    val folderPermissionLost: Boolean = false,
    val linkedFolderName: String? = null,
    val isLoadingLibrary: Boolean = false,
    val libraryBooks: List<BookLibraryItem> = emptyList(),
    val librarySearchQuery: String = "",
    val librarySortOption: LibrarySortOption = LibrarySortOption.RECENT,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.GRID,
    // Active book workspace
    val currentBookUriString: String? = null,
    val bookTitle: String = "",
    val includeCover: Boolean = false,
    val coverDataUri: String? = null,
    val fontSizePt: Int = 12,
    val estimatedPages: Int = 1,
    val saveStatus: SaveStatus = SaveStatus.DRAFT_ONLY,
    val findText: String = "",
    val replaceText: String = "",
    val matchCase: Boolean = false,
    val promptMode: PromptAutomationMode = PromptAutomationMode.NONE,
    val batchCountText: String = "5",
    val chapters: List<ChapterState> = listOf(ChapterState()),
    // Chapter editor workspace
    val activeChapterId: String? = null,
    val editorToolbarVisible: Boolean = true,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    // Dialogs & feedback
    val pendingDeleteChapterId: String? = null,
    val exportingFormat: ExportFormat? = null,
    val lastExportResult: ExportResult? = null,
    val snackbarMessage: String? = null
)

class BookGeneratorViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(BookUiState())
    val uiState: StateFlow<BookUiState> = _uiState.asStateFlow()

    private var repository: ProjectLibraryRepository? = null
    private var autoSaveJob: Job? = null
    private var libraryInitialized = false

    private val undoStacks = HashMap<String, ArrayDeque<TextFieldValue>>()
    private val redoStacks = HashMap<String, ArrayDeque<TextFieldValue>>()

    private fun repo(context: Context): ProjectLibraryRepository {
        return repository ?: ProjectLibraryRepository(context).also { repository = it }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun dismissExportResult() {
        _uiState.update { it.copy(lastExportResult = null) }
    }

    // --- LIBRARY WORKSPACE ---

    fun initializeLibrary(context: Context) {
        if (libraryInitialized) return
        libraryInitialized = true
        val savedViewMode = repo(context).getSavedViewMode()
        _uiState.update { it.copy(libraryViewMode = savedViewMode) }
        refreshLibrary(context)
    }

    fun refreshLibrary(context: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingLibrary = true) }
            when (val result = repo(context).loadLibrary()) {
                LibraryLoadResult.NotLinked -> {
                    _uiState.update {
                        it.copy(
                            isFolderLinked = false,
                            folderPermissionLost = false,
                            linkedFolderName = null,
                            libraryBooks = emptyList(),
                            isLoadingLibrary = false
                        )
                    }
                }
                is LibraryLoadResult.PermissionLost -> {
                    _uiState.update {
                        it.copy(
                            isFolderLinked = false,
                            folderPermissionLost = true,
                            linkedFolderName = result.folderName,
                            libraryBooks = emptyList(),
                            isLoadingLibrary = false
                        )
                    }
                }
                is LibraryLoadResult.Ready -> {
                    _uiState.update {
                        it.copy(
                            isFolderLinked = true,
                            folderPermissionLost = false,
                            linkedFolderName = result.folderName,
                            libraryBooks = result.books,
                            isLoadingLibrary = false
                        )
                    }
                }
            }
        }
    }

    fun linkFolder(context: Context, treeUri: Uri) {
        val ok = repo(context).linkFolder(treeUri)
        if (ok) {
            refreshLibrary(context)
            _uiState.update { it.copy(snackbarMessage = "Carpeta vinculada correctamente.") }
        } else {
            _uiState.update { it.copy(snackbarMessage = "No se pudo obtener permiso permanente de la carpeta.") }
        }
    }

    fun unlinkFolder(context: Context) {
        repo(context).unlinkFolder()
        _uiState.update {
            it.copy(
                isFolderLinked = false,
                folderPermissionLost = false,
                linkedFolderName = null,
                libraryBooks = emptyList(),
                snackbarMessage = "Carpeta desvinculada. Tus archivos siguen intactos."
            )
        }
    }

    fun updateLibrarySearchQuery(query: String) {
        _uiState.update { it.copy(librarySearchQuery = query) }
    }

    fun updateLibrarySortOption(option: LibrarySortOption) {
        _uiState.update { it.copy(librarySortOption = option) }
    }

    fun toggleLibraryViewMode(context: Context) {
        val next = if (_uiState.value.libraryViewMode == LibraryViewMode.GRID) {
            LibraryViewMode.LIST
        } else {
            LibraryViewMode.GRID
        }
        repo(context).saveViewMode(next)
        _uiState.update { it.copy(libraryViewMode = next) }
    }

    fun createNewBook(context: Context, rawTitle: String) {
        val cleanTitle = rawTitle.trim().ifEmpty { "Nuevo Libro" }
        val appContext = context.applicationContext
        viewModelScope.launch {
            val state = _uiState.value
            if (state.isFolderLinked) {
                val created = repo(appContext).createBookInLinkedFolder(cleanTitle)
                if (created != null) {
                    val (docUri, loaded) = created
                    openLoadedBook(loaded, docUri.toString())
                    refreshLibrary(appContext)
                    return@launch
                }
            }
            // Draft mode when no folder is linked yet
            openLoadedBook(
                LoadedProject(
                    title = cleanTitle,
                    chapters = listOf(ChapterState()),
                    fontSizePt = 12,
                    includeCover = false,
                    coverDataUri = null
                ),
                bookUriString = null
            )
        }
    }

    fun openBookFromLibrary(context: Context, item: BookLibraryItem) {
        val appContext = context.applicationContext
        val uri = Uri.parse(item.documentUriString)
        viewModelScope.launch {
            val loaded = repo(appContext).openProjectDocument(uri)
            if (loaded == null) {
                _uiState.update { it.copy(snackbarMessage = "No se pudo abrir el proyecto.") }
                return@launch
            }
            openLoadedBook(loaded, item.documentUriString)
        }
    }

    fun loadStandaloneProjectFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val loaded = repo(appContext).openProjectDocument(uri)
            if (loaded == null) {
                _uiState.update { it.copy(snackbarMessage = "Error: El archivo no es válido o está corrupto.") }
                return@launch
            }
            openLoadedBook(loaded, uri.toString())
        }
    }

    fun renameBookInLibrary(context: Context, item: BookLibraryItem, newTitle: String) {
        val cleanTitle = newTitle.trim()
        if (cleanTitle.isEmpty()) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            val oldUri = Uri.parse(item.documentUriString)
            val newUri = repo(appContext).renameBookDocument(oldUri, cleanTitle)
            if (newUri != null) {
                val loaded = repo(appContext).openProjectDocument(newUri)
                if (loaded != null) {
                    repo(appContext).saveProjectToDocument(
                        uri = newUri,
                        bookTitle = cleanTitle,
                        chapters = loaded.chapters,
                        fontSizePt = loaded.fontSizePt,
                        includeCover = loaded.includeCover,
                        coverDataUri = loaded.coverDataUri
                    )
                }
                if (_uiState.value.currentBookUriString == item.documentUriString) {
                    _uiState.update { it.copy(currentBookUriString = newUri.toString(), bookTitle = cleanTitle) }
                }
                refreshLibrary(appContext)
                _uiState.update { it.copy(snackbarMessage = "Libro renombrado.") }
            } else {
                _uiState.update { it.copy(snackbarMessage = "No se pudo renombrar el archivo.") }
            }
        }
    }

    fun duplicateBookInLibrary(context: Context, item: BookLibraryItem) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val created = repo(appContext).duplicateBookDocument(
                Uri.parse(item.documentUriString),
                item.displayTitle
            )
            if (created != null) {
                refreshLibrary(appContext)
                _uiState.update { it.copy(snackbarMessage = "Libro duplicado.") }
            } else {
                _uiState.update { it.copy(snackbarMessage = "No se pudo duplicar el libro.") }
            }
        }
    }

    fun deleteBookInLibrary(context: Context, item: BookLibraryItem) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val deleted = repo(appContext).deleteBookDocument(Uri.parse(item.documentUriString))
            if (deleted) {
                if (_uiState.value.currentBookUriString == item.documentUriString) {
                    _uiState.update { it.copy(currentBookUriString = null, saveStatus = SaveStatus.DRAFT_ONLY) }
                }
                refreshLibrary(appContext)
                _uiState.update { it.copy(snackbarMessage = "Libro eliminado.") }
            } else {
                _uiState.update { it.copy(snackbarMessage = "No se pudo eliminar el archivo.") }
            }
        }
    }

    private fun openLoadedBook(loaded: LoadedProject, bookUriString: String?) {
        undoStacks.clear()
        redoStacks.clear()
        val pages = BookTextProcessor.calculateEstimatedPages(
            chapters = loaded.chapters,
            fontSizePt = loaded.fontSizePt,
            includeCover = loaded.includeCover,
            coverDataUri = loaded.coverDataUri
        )
        _uiState.update {
            it.copy(
                workspace = AppWorkspace.BOOK_ORGANIZATION,
                currentBookUriString = bookUriString,
                bookTitle = loaded.title ?: "Sin título",
                chapters = loaded.chapters,
                fontSizePt = loaded.fontSizePt,
                includeCover = loaded.includeCover,
                coverDataUri = loaded.coverDataUri,
                estimatedPages = pages,
                saveStatus = if (bookUriString != null) SaveStatus.SAVED else SaveStatus.DRAFT_ONLY,
                activeChapterId = null,
                canUndo = false,
                canRedo = false
            )
        }
    }

    // --- BOOK ORGANIZATION WORKSPACE ---

    fun navigateBackToLibrary(context: Context) {
        autoSaveJob?.cancel()
        val current = _uiState.value
        val appContext = context.applicationContext
        viewModelScope.launch {
            if (current.currentBookUriString != null) {
                persistBookImmediate(appContext)
            }
            _uiState.update {
                it.copy(
                    workspace = AppWorkspace.LIBRARY,
                    activeChapterId = null
                )
            }
            if (current.isFolderLinked) {
                refreshLibrary(appContext)
            }
        }
    }

    fun renameActiveBook(context: Context, newTitle: String) {
        val cleanTitle = newTitle.trim()
        if (cleanTitle.isEmpty()) return
        val appContext = context.applicationContext
        val uriString = _uiState.value.currentBookUriString
        if (uriString == null) {
            _uiState.update { it.copy(bookTitle = cleanTitle) }
            scheduleAutoSave(appContext)
            return
        }
        viewModelScope.launch {
            val newUri = repo(appContext).renameBookDocument(Uri.parse(uriString), cleanTitle)
            _uiState.update {
                it.copy(
                    bookTitle = cleanTitle,
                    currentBookUriString = newUri?.toString() ?: uriString
                )
            }
            persistBookImmediate(appContext)
        }
    }

    fun duplicateActiveBook(context: Context) {
        val appContext = context.applicationContext
        val current = _uiState.value
        val uriString = current.currentBookUriString ?: run {
            _uiState.update { it.copy(snackbarMessage = "Guarda primero el libro o vincula una carpeta para duplicarlo.") }
            return
        }
        viewModelScope.launch {
            persistBookImmediate(appContext)
            val created = repo(appContext).duplicateBookDocument(
                Uri.parse(uriString),
                current.bookTitle.ifBlank { "Mi Libro" }
            )
            if (created != null) {
                refreshLibrary(appContext)
                _uiState.update { it.copy(snackbarMessage = "Copia creada en tu carpeta de libros.") }
            } else {
                _uiState.update { it.copy(snackbarMessage = "Usa 'Guardar copia' para guardar en otra ubicación.") }
            }
        }
    }

    fun toggleIncludeCover(context: Context, enabled: Boolean) {
        _uiState.update { state ->
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = state.chapters,
                fontSizePt = state.fontSizePt,
                includeCover = enabled,
                coverDataUri = state.coverDataUri
            )
            state.copy(includeCover = enabled, estimatedPages = pages)
        }
        scheduleAutoSave(context)
    }

    fun setCoverImageFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                ImageUtils.uriToDataUri(appContext, uri, maxDimension = 1280)
            }
            if (result != null) {
                _uiState.update { state ->
                    val dataUri = result.second
                    val pages = BookTextProcessor.calculateEstimatedPages(
                        chapters = state.chapters,
                        fontSizePt = state.fontSizePt,
                        includeCover = true,
                        coverDataUri = dataUri
                    )
                    state.copy(includeCover = true, coverDataUri = dataUri, estimatedPages = pages)
                }
                scheduleAutoSave(appContext)
            } else {
                _uiState.update { it.copy(snackbarMessage = "No se pudo cargar la imagen de portada.") }
            }
        }
    }

    fun removeCoverImage(context: Context) {
        _uiState.update { state ->
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = state.chapters,
                fontSizePt = state.fontSizePt,
                includeCover = false,
                coverDataUri = null
            )
            state.copy(includeCover = false, coverDataUri = null, estimatedPages = pages)
        }
        scheduleAutoSave(context)
    }

    fun updateFontSize(context: Context, fontSize: Int) {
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
        scheduleAutoSave(context)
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

    fun replaceAllInBook(context: Context) {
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
            val syncedChapters = updatedChapters.map { updated ->
                val prev = current.chapters.firstOrNull { it.id == updated.id }
                if (prev != null && updated.textValue.text != prev.textValue.text) {
                    pushUndoSnapshot(updated.id, prev.textValue)
                    val resolvedTitle = BookTextProcessor.resolveAutoChapterTitle(
                        previousText = prev.textValue.text,
                        newText = updated.textValue.text,
                        currentCustomTitle = updated.customTitle
                    )
                    updated.copy(customTitle = resolvedTitle)
                } else {
                    updated
                }
            }
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = syncedChapters,
                fontSizePt = current.fontSizePt,
                includeCover = current.includeCover,
                coverDataUri = current.coverDataUri
            )
            _uiState.update {
                it.copy(
                    chapters = syncedChapters,
                    estimatedPages = pages,
                    snackbarMessage = "¡Éxito! Se realizaron $total reemplazos en todo el libro."
                )
            }
            refreshUndoRedoFlags()
            scheduleAutoSave(context)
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

    fun addMultipleChapters(context: Context) {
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
            state.copy(
                chapters = updated,
                estimatedPages = pages,
                snackbarMessage = "Se añadieron $capped capítulos."
            )
        }
        scheduleAutoSave(context)
    }

    fun addChapterAtEnd(context: Context, customTitle: String = "", openImmediately: Boolean = false) {
        val newChapter = ChapterState(customTitle = customTitle.trim())
        _uiState.update { state ->
            val updated = state.chapters + newChapter
            state.copy(
                chapters = updated,
                workspace = if (openImmediately) AppWorkspace.CHAPTER_EDITOR else state.workspace,
                activeChapterId = if (openImmediately) newChapter.id else state.activeChapterId
            )
        }
        refreshUndoRedoFlags()
        scheduleAutoSave(context)
    }

    fun addChapterAfter(context: Context, chapterId: String) {
        _uiState.update { state ->
            val idx = state.chapters.indexOfFirst { it.id == chapterId }
            val mutable = state.chapters.toMutableList()
            if (idx >= 0) mutable.add(idx + 1, ChapterState()) else mutable.add(ChapterState())
            state.copy(chapters = mutable)
        }
        scheduleAutoSave(context)
    }

    fun renameChapter(context: Context, chapterId: String, newTitle: String) {
        _uiState.update { state ->
            state.copy(
                chapters = state.chapters.map { ch ->
                    if (ch.id == chapterId) ch.copy(customTitle = newTitle.trim()) else ch
                }
            )
        }
        scheduleAutoSave(context)
    }

    fun duplicateChapter(context: Context, chapterId: String) {
        _uiState.update { state ->
            val idx = state.chapters.indexOfFirst { it.id == chapterId }
            if (idx < 0) return@update state
            val original = state.chapters[idx]
            val copyTitle = if (original.customTitle.isNotBlank()) "${original.customTitle} (copia)" else ""
            val cloned = ChapterState(
                customTitle = copyTitle,
                textValue = TextFieldValue(original.textValue.text),
                images = LinkedHashMap(original.images)
            )
            val mutable = state.chapters.toMutableList()
            mutable.add(idx + 1, cloned)
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = mutable,
                fontSizePt = state.fontSizePt,
                includeCover = state.includeCover,
                coverDataUri = state.coverDataUri
            )
            state.copy(chapters = mutable, estimatedPages = pages)
        }
        scheduleAutoSave(context)
    }

    fun moveChapter(context: Context, chapterId: String, offset: Int) {
        _uiState.update { state ->
            val idx = state.chapters.indexOfFirst { it.id == chapterId }
            val target = idx + offset
            if (idx < 0 || target !in state.chapters.indices) return@update state
            val mutable = state.chapters.toMutableList()
            Collections.swap(mutable, idx, target)
            state.copy(chapters = mutable)
        }
        scheduleAutoSave(context)
    }

    fun requestDeleteChapter(chapterId: String) {
        _uiState.update { it.copy(pendingDeleteChapterId = chapterId) }
    }

    fun dismissDeleteChapter() {
        _uiState.update { it.copy(pendingDeleteChapterId = null) }
    }

    fun confirmDeleteChapter(context: Context) {
        _uiState.update { state ->
            val targetId = state.pendingDeleteChapterId ?: return@update state
            undoStacks.remove(targetId)
            redoStacks.remove(targetId)
            val remaining = state.chapters.filterNot { it.id == targetId }
            val finalChapters = remaining.ifEmpty { listOf(ChapterState()) }
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = finalChapters,
                fontSizePt = state.fontSizePt,
                includeCover = state.includeCover,
                coverDataUri = state.coverDataUri
            )
            val stayingInEditor = state.workspace == AppWorkspace.CHAPTER_EDITOR && state.activeChapterId != targetId
            state.copy(
                chapters = finalChapters,
                pendingDeleteChapterId = null,
                workspace = if (stayingInEditor) AppWorkspace.CHAPTER_EDITOR else AppWorkspace.BOOK_ORGANIZATION,
                activeChapterId = if (stayingInEditor) state.activeChapterId else null,
                estimatedPages = pages
            )
        }
        scheduleAutoSave(context)
    }

    // --- CHAPTER EDITOR WORKSPACE ---

    fun openChapterEditor(chapterId: String) {
        _uiState.update {
            it.copy(
                workspace = AppWorkspace.CHAPTER_EDITOR,
                activeChapterId = chapterId
            )
        }
        refreshUndoRedoFlags()
    }

    fun closeChapterEditor(context: Context) {
        autoSaveJob?.cancel()
        val appContext = context.applicationContext
        if (_uiState.value.currentBookUriString != null) {
            viewModelScope.launch { persistBookImmediate(appContext) }
        }
        _uiState.update {
            it.copy(
                workspace = AppWorkspace.BOOK_ORGANIZATION,
                activeChapterId = null
            )
        }
    }

    fun toggleEditorToolbar() {
        _uiState.update { it.copy(editorToolbarVisible = !it.editorToolbarVisible) }
    }

    fun updateChapterText(context: Context, chapterId: String, newValue: TextFieldValue) {
        var textDidChange = false
        _uiState.update { state ->
            val mode = state.promptMode
            val updatedChapters = state.chapters.map { chapter ->
                if (chapter.id != chapterId) {
                    chapter
                } else {
                    val previousValue = chapter.textValue
                    val textChanged = newValue.text != previousValue.text
                    if (textChanged) {
                        textDidChange = true
                        pushUndoSnapshot(chapterId, previousValue)
                    }
                    val finalField = if (textChanged && mode != PromptAutomationMode.NONE) {
                        val (processedText, newCursor) = BookTextProcessor.processPromptsInText(
                            text = newValue.text,
                            cursorPosition = newValue.selection.start,
                            mode = mode
                        )
                        if (processedText != newValue.text) {
                            TextFieldValue(text = processedText, selection = TextRange(newCursor))
                        } else {
                            newValue
                        }
                    } else {
                        newValue
                    }
                    val updatedTitle = if (textChanged) {
                        BookTextProcessor.resolveAutoChapterTitle(
                            previousText = previousValue.text,
                            newText = finalField.text,
                            currentCustomTitle = chapter.customTitle
                        )
                    } else {
                        chapter.customTitle
                    }
                    chapter.copy(
                        customTitle = updatedTitle,
                        textValue = finalField
                    )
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
        if (textDidChange) {
            refreshUndoRedoFlags()
            scheduleAutoSave(context)
        }
    }

    fun applyChapterTransform(
        context: Context,
        chapterId: String,
        transform: (TextFieldValue) -> TextFieldValue
    ) {
        val chapter = _uiState.value.chapters.firstOrNull { it.id == chapterId } ?: return
        val transformed = transform(chapter.textValue)
        updateChapterText(context, chapterId, transformed)
    }

    fun undoChapterEdit(context: Context, chapterId: String) {
        val stack = undoStacks[chapterId] ?: return
        if (stack.isEmpty()) return
        val currentChapter = _uiState.value.chapters.firstOrNull { it.id == chapterId } ?: return
        val previous = stack.removeLast()
        val redo = redoStacks.getOrPut(chapterId) { ArrayDeque() }
        redo.addLast(currentChapter.textValue)
        if (redo.size > MAX_UNDO_STEPS) redo.removeFirst()

        _uiState.update { state ->
            val updated = state.chapters.map {
                if (it.id == chapterId) {
                    val resolvedTitle = BookTextProcessor.resolveAutoChapterTitle(
                        previousText = it.textValue.text,
                        newText = previous.text,
                        currentCustomTitle = it.customTitle
                    )
                    it.copy(customTitle = resolvedTitle, textValue = previous)
                } else {
                    it
                }
            }
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = updated,
                fontSizePt = state.fontSizePt,
                includeCover = state.includeCover,
                coverDataUri = state.coverDataUri
            )
            state.copy(chapters = updated, estimatedPages = pages)
        }
        refreshUndoRedoFlags()
        scheduleAutoSave(context)
    }

    fun redoChapterEdit(context: Context, chapterId: String) {
        val redo = redoStacks[chapterId] ?: return
        if (redo.isEmpty()) return
        val currentChapter = _uiState.value.chapters.firstOrNull { it.id == chapterId } ?: return
        val next = redo.removeLast()
        val undo = undoStacks.getOrPut(chapterId) { ArrayDeque() }
        undo.addLast(currentChapter.textValue)
        if (undo.size > MAX_UNDO_STEPS) undo.removeFirst()

        _uiState.update { state ->
            val updated = state.chapters.map {
                if (it.id == chapterId) {
                    val resolvedTitle = BookTextProcessor.resolveAutoChapterTitle(
                        previousText = it.textValue.text,
                        newText = next.text,
                        currentCustomTitle = it.customTitle
                    )
                    it.copy(customTitle = resolvedTitle, textValue = next)
                } else {
                    it
                }
            }
            val pages = BookTextProcessor.calculateEstimatedPages(
                chapters = updated,
                fontSizePt = state.fontSizePt,
                includeCover = state.includeCover,
                coverDataUri = state.coverDataUri
            )
            state.copy(chapters = updated, estimatedPages = pages)
        }
        refreshUndoRedoFlags()
        scheduleAutoSave(context)
    }

    private fun pushUndoSnapshot(chapterId: String, previous: TextFieldValue) {
        val stack = undoStacks.getOrPut(chapterId) { ArrayDeque() }
        if (stack.lastOrNull()?.text != previous.text) {
            stack.addLast(previous)
            if (stack.size > MAX_UNDO_STEPS) stack.removeFirst()
        }
        redoStacks[chapterId]?.clear()
    }

    private fun refreshUndoRedoFlags() {
        val activeId = _uiState.value.activeChapterId
        val undoAvailable = activeId != null && (undoStacks[activeId]?.isNotEmpty() == true)
        val redoAvailable = activeId != null && (redoStacks[activeId]?.isNotEmpty() == true)
        _uiState.update { it.copy(canUndo = undoAvailable, canRedo = redoAvailable) }
    }

    fun insertSingleImageAtCursor(context: Context, chapterId: String, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val encoded = withContext(Dispatchers.IO) {
                ImageUtils.uriToDataUri(appContext, uri)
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
                        pushUndoSnapshot(chapterId, chapter.textValue)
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
            refreshUndoRedoFlags()
            scheduleAutoSave(appContext)
        }
    }

    fun loadMultipleImagesIntoChapter(context: Context, chapterId: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            val loadedPairs = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> ImageUtils.uriToDataUri(appContext, uri) }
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
            scheduleAutoSave(appContext)
        }
    }

    fun insertImageKeyTagAtCursor(context: Context, chapterId: String, imageKey: String) {
        _uiState.update { state ->
            val tag = if (imageKey.startsWith("id_")) "\n[IMAGEN: $imageKey]\n" else "\n[Insertar imagen: $imageKey]\n"
            val updatedChapters = state.chapters.map { chapter ->
                if (chapter.id != chapterId) {
                    chapter
                } else {
                    pushUndoSnapshot(chapterId, chapter.textValue)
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
        refreshUndoRedoFlags()
        scheduleAutoSave(context)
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

    // --- SAVING & EXPORTING ---

    fun getSuggestedFileName(extension: String): String {
        val base = BookTextProcessor.sanitizeBookFileName(_uiState.value.bookTitle)
        return "$base.$extension"
    }

    fun saveProjectCopyToUri(context: Context, uri: Uri) {
        val current = _uiState.value
        val appContext = context.applicationContext
        viewModelScope.launch {
            _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
            val ok = repo(appContext).saveProjectToDocument(
                uri = uri,
                bookTitle = current.bookTitle,
                chapters = current.chapters,
                fontSizePt = current.fontSizePt,
                includeCover = current.includeCover,
                coverDataUri = current.coverDataUri
            )
            _uiState.update {
                it.copy(
                    currentBookUriString = if (ok && it.currentBookUriString == null) uri.toString() else it.currentBookUriString,
                    saveStatus = if (ok) SaveStatus.SAVED else SaveStatus.UNSAVED,
                    snackbarMessage = if (ok) "Proyecto guardado correctamente." else "Error al guardar el proyecto."
                )
            }
        }
    }

    private fun scheduleAutoSave(context: Context) {
        val appContext = context.applicationContext
        val hasTarget = _uiState.value.currentBookUriString != null
        _uiState.update {
            it.copy(saveStatus = if (hasTarget) SaveStatus.UNSAVED else SaveStatus.DRAFT_ONLY)
        }
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(750)
            persistBookImmediate(appContext)
        }
    }

    private suspend fun persistBookImmediate(appContext: Context) {
        val current = _uiState.value
        repo(appContext).saveLocalDraftBackup(
            bookTitle = current.bookTitle,
            chapters = current.chapters,
            fontSizePt = current.fontSizePt,
            includeCover = current.includeCover,
            coverDataUri = current.coverDataUri
        )
        val uriStr = current.currentBookUriString ?: return
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        val ok = repo(appContext).saveProjectToDocument(
            uri = Uri.parse(uriStr),
            bookTitle = current.bookTitle,
            chapters = current.chapters,
            fontSizePt = current.fontSizePt,
            includeCover = current.includeCover,
            coverDataUri = current.coverDataUri
        )
        _uiState.update {
            it.copy(saveStatus = if (ok) SaveStatus.SAVED else SaveStatus.UNSAVED)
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
                _uiState.update { it.copy(exportingFormat = null, lastExportResult = result) }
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
                        result.file.inputStream().use { input -> input.copyTo(os) }
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            _uiState.update {
                it.copy(
                    lastExportResult = null,
                    snackbarMessage = if (ok) "Guardado: ${result.fileName}" else "No se pudo guardar el archivo."
                )
            }
        }
    }

    companion object {
        private const val MAX_UNDO_STEPS = 60
    }
}
