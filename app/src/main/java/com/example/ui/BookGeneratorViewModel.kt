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
import com.example.domain.UndoRedoManager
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val libraryViewMode: LibraryViewMode = LibraryViewMode.LIST,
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
    // Chapter editor workspace metadata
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

/**
 * Isolated editor state observed only by ChapterEditorScreen so typing never triggers
 * BookUiState emissions, chapters list allocations, or BookOrganizationScreen recompositions.
 */
@Immutable
data class ActiveEditorUiState(
    val chapterId: String,
    val chapterIndex: Int,
    val customTitle: String,
    val resolvedTitle: String,
    val textValue: TextFieldValue,
    val images: Map<String, String>,
    val markerA: Int?,
    val markerB: Int?,
    val fontSizePt: Int,
    val saveStatus: SaveStatus,
    val toolbarVisible: Boolean,
    val canUndo: Boolean,
    val canRedo: Boolean
)

class BookGeneratorViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(BookUiState())
    val uiState: StateFlow<BookUiState> = _uiState.asStateFlow()

    private val _activeEditorState = MutableStateFlow<ActiveEditorUiState?>(null)
    val activeEditorState: StateFlow<ActiveEditorUiState?> = _activeEditorState.asStateFlow()

    private var repository: ProjectLibraryRepository? = null
    private var autoSaveJob: Job? = null
    private var refreshLibraryJob: Job? = null
    private var libraryInitialized = false

    private val undoRedoManager = UndoRedoManager()
    private val saveMutex = Mutex()
    private val chapterTrimmedLengths = HashMap<String, Int>()
    private var dirtyRevision: Long = 0L
    private var lastSavedRevision: Long = -1L
    private var lastSavedUriString: String? = null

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
        val appContext = context.applicationContext
        val repositoryRef = repo(appContext)
        val savedViewMode = repositoryRef.getSavedViewMode()
        val hasSavedFolder = repositoryRef.getSavedFolderUri() != null
        _uiState.update {
            it.copy(
                libraryViewMode = savedViewMode,
                isFolderLinked = hasSavedFolder
            )
        }
        refreshLibraryJob?.cancel()
        refreshLibraryJob = viewModelScope.launch {
            if (hasSavedFolder) {
                val cached = repositoryRef.loadCachedLibrarySnapshot()
                if (cached != null) {
                    _uiState.update {
                        it.copy(
                            isFolderLinked = true,
                            folderPermissionLost = false,
                            linkedFolderName = cached.folderName,
                            libraryBooks = cached.books,
                            isLoadingLibrary = true
                        )
                    }
                }
            }
            executeLibraryScan(
                appContext = appContext,
                userInitiated = false,
                justLinkedFolder = false,
                previousUris = emptySet()
            )
        }
    }

    fun refreshLibrary(
        context: Context,
        userInitiated: Boolean = false,
        justLinkedFolder: Boolean = false
    ) {
        val appContext = context.applicationContext
        val previousUris = if (userInitiated) {
            _uiState.value.libraryBooks.mapTo(HashSet()) { it.documentUriString }
        } else {
            emptySet()
        }
        refreshLibraryJob?.cancel()
        refreshLibraryJob = viewModelScope.launch {
            executeLibraryScan(
                appContext = appContext,
                userInitiated = userInitiated,
                justLinkedFolder = justLinkedFolder,
                previousUris = previousUris
            )
        }
    }

    private suspend fun executeLibraryScan(
        appContext: Context,
        userInitiated: Boolean,
        justLinkedFolder: Boolean,
        previousUris: Set<String>
    ) {
        _uiState.update { it.copy(isLoadingLibrary = true) }
        when (val result = repo(appContext).loadLibrary()) {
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
            is LibraryLoadResult.TransientError -> {
                _uiState.update {
                    it.copy(
                        isFolderLinked = true,
                        folderPermissionLost = false,
                        linkedFolderName = it.linkedFolderName ?: result.folderName,
                        isLoadingLibrary = false,
                        snackbarMessage = if (userInitiated) {
                            "No se pudo leer la carpeta temporalmente. Intenta actualizar de nuevo."
                        } else {
                            it.snackbarMessage
                        }
                    )
                }
            }
            is LibraryLoadResult.Ready -> {
                val feedback = when {
                    justLinkedFolder -> if (result.books.isEmpty()) {
                        "Carpeta vinculada. No se encontraron archivos .json todavía."
                    } else {
                        "Carpeta vinculada: ${result.books.size} libro(s) JSON encontrados."
                    }
                    userInitiated -> {
                        val addedCount = result.books.count { it.documentUriString !in previousUris }
                        when {
                            result.books.isEmpty() ->
                                "Carpeta escaneada: no se encontraron archivos .json."
                            addedCount > 0 ->
                                "Se incorporaron $addedCount libro(s) JSON nuevo(s). Total: ${result.books.size}."
                            else ->
                                "Biblioteca actualizada: ${result.books.size} libro(s) JSON al día."
                        }
                    }
                    else -> null
                }
                _uiState.update {
                    it.copy(
                        isFolderLinked = true,
                        folderPermissionLost = false,
                        linkedFolderName = result.folderName,
                        libraryBooks = result.books,
                        isLoadingLibrary = false,
                        snackbarMessage = feedback ?: it.snackbarMessage
                    )
                }
            }
        }
    }

    fun linkFolder(context: Context, treeUri: Uri, grantedFlags: Int = 0) {
        val appContext = context.applicationContext
        val ok = repo(appContext).linkFolder(treeUri, grantedFlags)
        if (ok) {
            val fallbackName = treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null }
            _uiState.update {
                it.copy(
                    isFolderLinked = true,
                    folderPermissionLost = false,
                    linkedFolderName = fallbackName ?: "Carpeta vinculada",
                    libraryBooks = emptyList(),
                    isLoadingLibrary = true
                )
            }
            refreshLibrary(appContext, userInitiated = false, justLinkedFolder = true)
        } else {
            _uiState.update { it.copy(snackbarMessage = "No se pudo obtener permiso permanente de la carpeta.") }
        }
    }

    fun unlinkFolder(context: Context) {
        refreshLibraryJob?.cancel()
        repo(context).unlinkFolder()
        _uiState.update {
            it.copy(
                isFolderLinked = false,
                folderPermissionLost = false,
                linkedFolderName = null,
                libraryBooks = emptyList(),
                isLoadingLibrary = false,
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

    private suspend fun openLoadedBook(loaded: LoadedProject, bookUriString: String?) {
        undoRedoManager.clearAll()
        _activeEditorState.value = null
        val (enrichedChapters, pages, lengthsMap) = withContext(Dispatchers.Default) {
            val lengths = HashMap<String, Int>(loaded.chapters.size)
            val enriched = loaded.chapters.map { ch ->
                val text = ch.textValue.text
                val trimmed = BookTextProcessor.trimmedLengthFast(text)
                lengths[ch.id] = trimmed
                val words = if (trimmed == 0) 0 else BookTextProcessor.countWordsFast(text)
                val cachedHeading = ch.customTitle.ifBlank {
                    BookTextProcessor.extractFirstHeadingTitle(text, "")
                }
                ch.copy(
                    cachedWordCount = words,
                    cachedResolvedTitle = cachedHeading
                )
            }
            val est = BookTextProcessor.calculateEstimatedPagesFromTrimmedLengths(
                trimmedLengths = lengths.values,
                fontSizePt = loaded.fontSizePt,
                includeCover = loaded.includeCover,
                coverDataUri = loaded.coverDataUri
            )
            Triple(enriched, est, lengths)
        }
        chapterTrimmedLengths.clear()
        chapterTrimmedLengths.putAll(lengthsMap)
        dirtyRevision = 0L
        lastSavedRevision = if (bookUriString != null) 0L else -1L
        lastSavedUriString = bookUriString

        _uiState.update {
            it.copy(
                workspace = AppWorkspace.BOOK_ORGANIZATION,
                currentBookUriString = bookUriString,
                bookTitle = loaded.title ?: "Sin título",
                chapters = enrichedChapters,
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
        syncActiveEditorIntoChapters()
        _activeEditorState.value = null
        val current = _uiState.value
        val appContext = context.applicationContext
        viewModelScope.launch {
            persistBookImmediate(appContext)
            undoRedoManager.clearAll()
            chapterTrimmedLengths.clear()
            ImageUtils.clearPreviewCache()
            dirtyRevision = 0L
            lastSavedRevision = -1L
            lastSavedUriString = null
            _uiState.update {
                it.copy(
                    workspace = AppWorkspace.LIBRARY,
                    activeChapterId = null,
                    currentBookUriString = null,
                    bookTitle = "",
                    chapters = listOf(ChapterState()),
                    includeCover = false,
                    coverDataUri = null,
                    estimatedPages = 1,
                    canUndo = false,
                    canRedo = false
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
        syncActiveEditorIntoChapters()
        val appContext = context.applicationContext
        val uriString = _uiState.value.currentBookUriString
        if (uriString == null) {
            _uiState.update { it.copy(bookTitle = cleanTitle) }
            scheduleAutoSave(appContext)
            return
        }
        viewModelScope.launch {
            val newUri = repo(appContext).renameBookDocument(Uri.parse(uriString), cleanTitle)
            dirtyRevision++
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
        syncActiveEditorIntoChapters()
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
            val pages = recalculatePagesFromCache(state, includeCover = enabled)
            state.copy(includeCover = enabled, estimatedPages = pages)
        }
        scheduleAutoSave(context)
    }

    fun setCoverImageFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                ImageUtils.uriToDataUri(appContext, uri, maxDimension = 960)
            }
            if (result != null) {
                _uiState.update { state ->
                    val dataUri = result.second
                    val pages = recalculatePagesFromCache(state, includeCover = true, coverDataUri = dataUri)
                    state.copy(
                        includeCover = true,
                        coverDataUri = dataUri,
                        estimatedPages = pages,
                        snackbarMessage = "Portada cargada correctamente."
                    )
                }
                scheduleAutoSave(appContext)
            } else {
                _uiState.update { it.copy(snackbarMessage = "No se pudo cargar la imagen de portada.") }
            }
        }
    }

    fun removeCoverImage(context: Context) {
        _uiState.update { state ->
            val pages = recalculatePagesFromCache(state, includeCover = false, coverDataUri = null)
            state.copy(includeCover = false, coverDataUri = null, estimatedPages = pages)
        }
        scheduleAutoSave(context)
    }

    fun updateFontSize(context: Context, fontSize: Int) {
        val clamped = fontSize.coerceIn(8, 32)
        _uiState.update { state ->
            val pages = recalculatePagesFromCache(state, fontSizePt = clamped)
            state.copy(fontSizePt = clamped, estimatedPages = pages)
        }
        _activeEditorState.update { it?.copy(fontSizePt = clamped) }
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
        syncActiveEditorIntoChapters()
        val current = _uiState.value
        if (current.findText.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Por favor, ingresa el texto que deseas buscar.") }
            return
        }
        viewModelScope.launch {
            val (syncedChapters, total, newLengths, pages) = withContext(Dispatchers.Default) {
                val (updatedChapters, matches) = BookTextProcessor.replaceAllInChapters(
                    chapters = current.chapters,
                    findText = current.findText,
                    replaceText = current.replaceText,
                    matchCase = current.matchCase
                )
                if (matches == 0) {
                    return@withContext QuadResult(current.chapters, 0, emptyMap<String, Int>(), current.estimatedPages)
                }
                val lengths = HashMap<String, Int>(updatedChapters.size)
                val synced = updatedChapters.mapIndexed { idx, updated ->
                    val prev = current.chapters[idx]
                    val finalChapter = if (updated.textValue.text != prev.textValue.text) {
                        undoRedoManager.recordEdit(updated.id, prev.textValue, updated.textValue)
                        val resolvedTitle = BookTextProcessor.resolveAutoChapterTitle(
                            previousText = prev.textValue.text,
                            newText = updated.textValue.text,
                            currentCustomTitle = updated.customTitle
                        )
                        val words = BookTextProcessor.countWordsFast(updated.textValue.text)
                        val cachedHeading = resolvedTitle.ifBlank {
                            BookTextProcessor.extractFirstHeadingTitle(updated.textValue.text, "")
                        }
                        updated.copy(
                            customTitle = resolvedTitle,
                            cachedWordCount = words,
                            cachedResolvedTitle = cachedHeading
                        )
                    } else {
                        updated
                    }
                    lengths[finalChapter.id] = BookTextProcessor.trimmedLengthFast(finalChapter.textValue.text)
                    finalChapter
                }
                val estPages = BookTextProcessor.calculateEstimatedPagesFromTrimmedLengths(
                    trimmedLengths = lengths.values,
                    fontSizePt = current.fontSizePt,
                    includeCover = current.includeCover,
                    coverDataUri = current.coverDataUri
                )
                QuadResult(synced, matches, lengths, estPages)
            }

            if (total > 0) {
                chapterTrimmedLengths.clear()
                chapterTrimmedLengths.putAll(newLengths)
                val activeId = _uiState.value.activeChapterId
                val updatedActive = activeId?.let { cid -> syncedChapters.firstOrNull { it.id == cid } }
                if (updatedActive != null) {
                    _activeEditorState.update { editor ->
                        editor?.copy(
                            customTitle = updatedActive.customTitle,
                            resolvedTitle = computeResolvedTitle(updatedActive, editor.chapterIndex),
                            textValue = updatedActive.textValue,
                            canUndo = undoRedoManager.canUndo(updatedActive.id),
                            canRedo = undoRedoManager.canRedo(updatedActive.id)
                        )
                    }
                }
                _uiState.update {
                    it.copy(
                        chapters = syncedChapters,
                        estimatedPages = pages,
                        canUndo = undoRedoManager.canUndo(activeId),
                        canRedo = undoRedoManager.canRedo(activeId),
                        snackbarMessage = "¡Éxito! Se realizaron $total reemplazos en todo el libro."
                    )
                }
                scheduleAutoSave(context)
            } else {
                _uiState.update { it.copy(snackbarMessage = "No se encontró el texto en ningún capítulo.") }
            }
        }
    }

    fun cleanVisualJunkInBook(context: Context) {
        syncActiveEditorIntoChapters()
        val current = _uiState.value
        val appContext = context.applicationContext
        viewModelScope.launch {
            val (syncedChapters, totalRemoved, newLengths, pages) = withContext(Dispatchers.Default) {
                val (cleanedChapters, total) = BookTextProcessor.cleanVisualJunkInChapters(current.chapters)
                if (total == 0) {
                    return@withContext QuadResult(current.chapters, 0, emptyMap<String, Int>(), current.estimatedPages)
                }
                val lengths = HashMap<String, Int>(cleanedChapters.size)
                val synced = cleanedChapters.mapIndexed { idx, updated ->
                    val prev = current.chapters[idx]
                    val finalChapter = if (updated.textValue.text != prev.textValue.text) {
                        undoRedoManager.recordEdit(updated.id, prev.textValue, updated.textValue)
                        val resolvedTitle = BookTextProcessor.resolveAutoChapterTitle(
                            previousText = prev.textValue.text,
                            newText = updated.textValue.text,
                            currentCustomTitle = updated.customTitle
                        )
                        val words = BookTextProcessor.countWordsFast(updated.textValue.text)
                        val cachedHeading = resolvedTitle.ifBlank {
                            BookTextProcessor.extractFirstHeadingTitle(updated.textValue.text, "")
                        }
                        updated.copy(
                            customTitle = resolvedTitle,
                            cachedWordCount = words,
                            cachedResolvedTitle = cachedHeading
                        )
                    } else {
                        updated
                    }
                    lengths[finalChapter.id] = BookTextProcessor.trimmedLengthFast(finalChapter.textValue.text)
                    finalChapter
                }
                val estPages = BookTextProcessor.calculateEstimatedPagesFromTrimmedLengths(
                    trimmedLengths = lengths.values,
                    fontSizePt = current.fontSizePt,
                    includeCover = current.includeCover,
                    coverDataUri = current.coverDataUri
                )
                QuadResult(synced, total, lengths, estPages)
            }

            if (totalRemoved > 0) {
                chapterTrimmedLengths.clear()
                chapterTrimmedLengths.putAll(newLengths)
                val activeId = _uiState.value.activeChapterId
                val updatedActive = activeId?.let { cid -> syncedChapters.firstOrNull { it.id == cid } }
                if (updatedActive != null) {
                    _activeEditorState.update { editor ->
                        editor?.copy(
                            customTitle = updatedActive.customTitle,
                            resolvedTitle = computeResolvedTitle(updatedActive, editor.chapterIndex),
                            textValue = updatedActive.textValue,
                            canUndo = undoRedoManager.canUndo(updatedActive.id),
                            canRedo = undoRedoManager.canRedo(updatedActive.id)
                        )
                    }
                }
                _uiState.update {
                    it.copy(
                        chapters = syncedChapters,
                        estimatedPages = pages,
                        canUndo = undoRedoManager.canUndo(activeId),
                        canRedo = undoRedoManager.canRedo(activeId),
                        snackbarMessage = "Limpieza completada: se eliminaron $totalRemoved elementos de basura visual."
                    )
                }
                scheduleAutoSave(appContext)
            } else {
                _uiState.update {
                    it.copy(snackbarMessage = "No se encontró basura visual en el libro.")
                }
            }
        }
    }

    private data class QuadResult<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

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
            for (ch in additions) chapterTrimmedLengths[ch.id] = 0
            val updated = state.chapters + additions
            state.copy(
                chapters = updated,
                snackbarMessage = "Se añadieron $capped capítulos."
            )
        }
        scheduleAutoSave(context)
    }

    fun addChapterAtEnd(context: Context, customTitle: String = "", openImmediately: Boolean = false) {
        val newChapter = ChapterState(customTitle = customTitle.trim())
        chapterTrimmedLengths[newChapter.id] = 0
        _uiState.update { state ->
            val updated = state.chapters + newChapter
            if (openImmediately) {
                _activeEditorState.value = buildEditorState(
                    chapter = newChapter,
                    index = updated.lastIndex,
                    fontSizePt = state.fontSizePt,
                    saveStatus = state.saveStatus,
                    toolbarVisible = state.editorToolbarVisible
                )
            }
            state.copy(
                chapters = updated,
                workspace = if (openImmediately) AppWorkspace.CHAPTER_EDITOR else state.workspace,
                activeChapterId = if (openImmediately) newChapter.id else state.activeChapterId,
                canUndo = false,
                canRedo = false
            )
        }
        scheduleAutoSave(context)
    }

    fun addChapterAfter(context: Context, chapterId: String) {
        val newChapter = ChapterState()
        chapterTrimmedLengths[newChapter.id] = 0
        _uiState.update { state ->
            val idx = state.chapters.indexOfFirst { it.id == chapterId }
            val mutable = state.chapters.toMutableList()
            if (idx >= 0) mutable.add(idx + 1, newChapter) else mutable.add(newChapter)
            state.copy(chapters = mutable)
        }
        scheduleAutoSave(context)
    }

    fun renameChapter(context: Context, chapterId: String, newTitle: String) {
        val clean = newTitle.trim()
        _uiState.update { state ->
            state.copy(
                chapters = state.chapters.map { ch ->
                    if (ch.id == chapterId) {
                        val cachedHeading = clean.ifBlank {
                            BookTextProcessor.extractFirstHeadingTitle(ch.textValue.text, "")
                        }
                        ch.copy(customTitle = clean, cachedResolvedTitle = cachedHeading)
                    } else {
                        ch
                    }
                }
            )
        }
        _activeEditorState.update { editor ->
            if (editor != null && editor.chapterId == chapterId) {
                val resolved = clean.ifBlank {
                    BookTextProcessor.extractFirstHeadingTitle(
                        editor.textValue.text,
                        "Capítulo ${editor.chapterIndex + 1}"
                    )
                }
                editor.copy(customTitle = clean, resolvedTitle = resolved)
            } else {
                editor
            }
        }
        scheduleAutoSave(context)
    }

    fun duplicateChapter(context: Context, chapterId: String) {
        syncActiveEditorIntoChapters()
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
            chapterTrimmedLengths[cloned.id] = chapterTrimmedLengths[original.id]
                ?: BookTextProcessor.trimmedLengthFast(cloned.textValue.text)
            val mutable = state.chapters.toMutableList()
            mutable.add(idx + 1, cloned)
            val pages = recalculatePagesFromCache(state)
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
            undoRedoManager.removeChapter(targetId)
            chapterTrimmedLengths.remove(targetId)
            val remaining = state.chapters.filterNot { it.id == targetId }
            val finalChapters = remaining.ifEmpty {
                val empty = ChapterState()
                chapterTrimmedLengths[empty.id] = 0
                listOf(empty)
            }
            val pages = BookTextProcessor.calculateEstimatedPagesFromTrimmedLengths(
                trimmedLengths = finalChapters.map {
                    chapterTrimmedLengths[it.id] ?: BookTextProcessor.trimmedLengthFast(it.textValue.text)
                },
                fontSizePt = state.fontSizePt,
                includeCover = state.includeCover,
                coverDataUri = state.coverDataUri
            )
            val stayingInEditor = state.workspace == AppWorkspace.CHAPTER_EDITOR && state.activeChapterId != targetId
            if (!stayingInEditor) {
                _activeEditorState.value = null
            }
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
        val state = _uiState.value
        val idx = state.chapters.indexOfFirst { it.id == chapterId }
        if (idx < 0) return
        val chapter = state.chapters[idx]
        _activeEditorState.value = buildEditorState(
            chapter = chapter,
            index = idx,
            fontSizePt = state.fontSizePt,
            saveStatus = state.saveStatus,
            toolbarVisible = state.editorToolbarVisible
        )
        _uiState.update {
            it.copy(
                workspace = AppWorkspace.CHAPTER_EDITOR,
                activeChapterId = chapterId,
                canUndo = undoRedoManager.canUndo(chapterId),
                canRedo = undoRedoManager.canRedo(chapterId)
            )
        }
    }

    fun closeChapterEditor(context: Context) {
        autoSaveJob?.cancel()
        syncActiveEditorIntoChapters()
        _activeEditorState.value = null
        val appContext = context.applicationContext
        if (_uiState.value.currentBookUriString != null) {
            viewModelScope.launch { persistBookImmediate(appContext) }
        } else {
            viewModelScope.launch {
                val snap = createSaveSnapshot()
                repo(appContext).saveLocalDraftBackup(
                    bookTitle = snap.bookTitle,
                    chapters = snap.chapters,
                    fontSizePt = snap.fontSizePt,
                    includeCover = snap.includeCover,
                    coverDataUri = snap.coverDataUri
                )
            }
        }
        _uiState.update {
            it.copy(
                workspace = AppWorkspace.BOOK_ORGANIZATION,
                activeChapterId = null
            )
        }
    }

    fun toggleEditorToolbar() {
        val next = !_uiState.value.editorToolbarVisible
        _uiState.update { it.copy(editorToolbarVisible = next) }
        _activeEditorState.update { it?.copy(toolbarVisible = next) }
    }

    /**
     * Selection-only cursor move inside the active editor: zero Undo push, zero auto-save,
     * zero list allocations.
     */
    fun updateActiveSelectionOnly(chapterId: String, selection: TextRange) {
        _activeEditorState.update { editor ->
            if (editor == null || editor.chapterId != chapterId) return@update editor
            if (editor.textValue.selection == selection) return@update editor
            val clamped = TextRange(
                selection.start.coerceIn(0, editor.textValue.text.length),
                selection.end.coerceIn(0, editor.textValue.text.length)
            )
            editor.copy(textValue = editor.textValue.copy(selection = clamped))
        }
    }

    /**
     * Fast-path text edit: updates ONLY `_activeEditorState` + `UndoRedoManager` so typing in
     * 100–1000 page books never triggers `chapters.map` or whole-book page scanning per keystroke.
     */
    fun updateChapterText(context: Context, chapterId: String, newValue: TextFieldValue) {
        val currentEditor = _activeEditorState.value
        if (currentEditor == null || currentEditor.chapterId != chapterId) {
            updateChapterTextFallback(context, chapterId, newValue)
            return
        }

        val previousValue = currentEditor.textValue
        val textChanged = newValue.text != previousValue.text
        if (!textChanged) {
            if (newValue.selection != previousValue.selection) {
                updateActiveSelectionOnly(chapterId, newValue.selection)
            }
            return
        }

        val mode = _uiState.value.promptMode
        val finalField = if (mode != PromptAutomationMode.NONE) {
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

        undoRedoManager.recordEdit(chapterId, previousValue, finalField)

        val updatedCustomTitle = BookTextProcessor.resolveAutoChapterTitle(
            previousText = previousValue.text,
            newText = finalField.text,
            currentCustomTitle = currentEditor.customTitle
        )
        val resolvedTitle = updatedCustomTitle.ifBlank {
            BookTextProcessor.extractFirstHeadingTitle(
                finalField.text,
                "Capítulo ${currentEditor.chapterIndex + 1}"
            )
        }
        val canUndo = undoRedoManager.canUndo(chapterId)
        val canRedo = undoRedoManager.canRedo(chapterId)

        _activeEditorState.value = currentEditor.copy(
            customTitle = updatedCustomTitle,
            resolvedTitle = resolvedTitle,
            textValue = finalField,
            canUndo = canUndo,
            canRedo = canRedo
        )

        scheduleAutoSave(context)
    }

    private fun updateChapterTextFallback(context: Context, chapterId: String, newValue: TextFieldValue) {
        var textDidChange = false
        _uiState.update { state ->
            val mode = state.promptMode
            val updatedChapters = state.chapters.map { chapter ->
                if (chapter.id != chapterId) {
                    chapter
                } else {
                    val previousValue = chapter.textValue
                    val textChanged = newValue.text != previousValue.text
                    if (!textChanged) {
                        chapter.copy(textValue = newValue)
                    } else {
                        textDidChange = true
                        val finalField = if (mode != PromptAutomationMode.NONE) {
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
                        undoRedoManager.recordEdit(chapterId, previousValue, finalField)
                        chapterTrimmedLengths[chapterId] = BookTextProcessor.trimmedLengthFast(finalField.text)
                        val updatedTitle = BookTextProcessor.resolveAutoChapterTitle(
                            previousText = previousValue.text,
                            newText = finalField.text,
                            currentCustomTitle = chapter.customTitle
                        )
                        chapter.copy(customTitle = updatedTitle, textValue = finalField)
                    }
                }
            }
            if (!textDidChange) {
                state.copy(chapters = updatedChapters)
            } else {
                state.copy(
                    chapters = updatedChapters,
                    estimatedPages = recalculatePagesFromCache(state),
                    canUndo = undoRedoManager.canUndo(state.activeChapterId),
                    canRedo = undoRedoManager.canRedo(state.activeChapterId)
                )
            }
        }
        if (textDidChange) {
            scheduleAutoSave(context)
        }
    }

    fun applyChapterTransform(
        context: Context,
        chapterId: String,
        transform: (TextFieldValue) -> TextFieldValue
    ) {
        val currentValue = _activeEditorState.value
            ?.takeIf { it.chapterId == chapterId }
            ?.textValue
            ?: _uiState.value.chapters.firstOrNull { it.id == chapterId }?.textValue
            ?: return
        val transformed = transform(currentValue)
        updateChapterText(context, chapterId, transformed)
    }

    fun undoChapterEdit(context: Context, chapterId: String) {
        val editor = _activeEditorState.value
        if (editor != null && editor.chapterId == chapterId) {
            val restored = undoRedoManager.undo(chapterId, editor.textValue) ?: return
            val resolvedCustom = BookTextProcessor.resolveAutoChapterTitle(
                previousText = editor.textValue.text,
                newText = restored.text,
                currentCustomTitle = editor.customTitle
            )
            val displayTitle = resolvedCustom.ifBlank {
                BookTextProcessor.extractFirstHeadingTitle(restored.text, "Capítulo ${editor.chapterIndex + 1}")
            }
            _activeEditorState.value = editor.copy(
                customTitle = resolvedCustom,
                resolvedTitle = displayTitle,
                textValue = restored,
                canUndo = undoRedoManager.canUndo(chapterId),
                canRedo = undoRedoManager.canRedo(chapterId)
            )
            scheduleAutoSave(context)
            return
        }

        val currentChapter = _uiState.value.chapters.firstOrNull { it.id == chapterId } ?: return
        val restored = undoRedoManager.undo(chapterId, currentChapter.textValue) ?: return
        _uiState.update { state ->
            val updated = state.chapters.map {
                if (it.id == chapterId) {
                    val resolvedTitle = BookTextProcessor.resolveAutoChapterTitle(
                        previousText = it.textValue.text,
                        newText = restored.text,
                        currentCustomTitle = it.customTitle
                    )
                    chapterTrimmedLengths[chapterId] = BookTextProcessor.trimmedLengthFast(restored.text)
                    it.copy(customTitle = resolvedTitle, textValue = restored)
                } else {
                    it
                }
            }
            state.copy(
                chapters = updated,
                estimatedPages = recalculatePagesFromCache(state),
                canUndo = undoRedoManager.canUndo(state.activeChapterId),
                canRedo = undoRedoManager.canRedo(state.activeChapterId)
            )
        }
        scheduleAutoSave(context)
    }

    fun redoChapterEdit(context: Context, chapterId: String) {
        val editor = _activeEditorState.value
        if (editor != null && editor.chapterId == chapterId) {
            val restored = undoRedoManager.redo(chapterId, editor.textValue) ?: return
            val resolvedCustom = BookTextProcessor.resolveAutoChapterTitle(
                previousText = editor.textValue.text,
                newText = restored.text,
                currentCustomTitle = editor.customTitle
            )
            val displayTitle = resolvedCustom.ifBlank {
                BookTextProcessor.extractFirstHeadingTitle(restored.text, "Capítulo ${editor.chapterIndex + 1}")
            }
            _activeEditorState.value = editor.copy(
                customTitle = resolvedCustom,
                resolvedTitle = displayTitle,
                textValue = restored,
                canUndo = undoRedoManager.canUndo(chapterId),
                canRedo = undoRedoManager.canRedo(chapterId)
            )
            scheduleAutoSave(context)
            return
        }

        val currentChapter = _uiState.value.chapters.firstOrNull { it.id == chapterId } ?: return
        val restored = undoRedoManager.redo(chapterId, currentChapter.textValue) ?: return
        _uiState.update { state ->
            val updated = state.chapters.map {
                if (it.id == chapterId) {
                    val resolvedTitle = BookTextProcessor.resolveAutoChapterTitle(
                        previousText = it.textValue.text,
                        newText = restored.text,
                        currentCustomTitle = it.customTitle
                    )
                    chapterTrimmedLengths[chapterId] = BookTextProcessor.trimmedLengthFast(restored.text)
                    it.copy(customTitle = resolvedTitle, textValue = restored)
                } else {
                    it
                }
            }
            state.copy(
                chapters = updated,
                estimatedPages = recalculatePagesFromCache(state),
                canUndo = undoRedoManager.canUndo(state.activeChapterId),
                canRedo = undoRedoManager.canRedo(state.activeChapterId)
            )
        }
        scheduleAutoSave(context)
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
            val imgId = "id_${System.currentTimeMillis()}"
            val imgTag = "\n[IMAGEN: $imgId]\n"

            val editor = _activeEditorState.value
            if (editor != null && editor.chapterId == chapterId) {
                val currentText = editor.textValue.text
                val startPos = min(editor.textValue.selection.start, editor.textValue.selection.end)
                    .coerceIn(0, currentText.length)
                val endPos = max(editor.textValue.selection.start, editor.textValue.selection.end)
                    .coerceIn(0, currentText.length)
                val newText = buildString(currentText.length + imgTag.length) {
                    append(currentText, 0, startPos)
                    append(imgTag)
                    append(currentText, endPos, currentText.length)
                }
                val newValue = TextFieldValue(newText, TextRange(startPos + imgTag.length))
                undoRedoManager.recordEdit(chapterId, editor.textValue, newValue)
                val newImages = LinkedHashMap(editor.images).apply { put(imgId, dataUri) }
                _activeEditorState.value = editor.copy(
                    textValue = newValue,
                    images = newImages,
                    canUndo = undoRedoManager.canUndo(chapterId),
                    canRedo = undoRedoManager.canRedo(chapterId)
                )
                syncActiveEditorIntoChapters()
                scheduleAutoSave(appContext)
                return@launch
            }

            _uiState.update { state ->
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
                        val newValue = TextFieldValue(newText, TextRange(startPos + imgTag.length))
                        undoRedoManager.recordEdit(chapterId, chapter.textValue, newValue)
                        chapterTrimmedLengths[chapterId] = BookTextProcessor.trimmedLengthFast(newText)
                        val newImages = LinkedHashMap(chapter.images).apply { put(imgId, dataUri) }
                        chapter.copy(textValue = newValue, images = newImages)
                    }
                }
                state.copy(
                    chapters = updatedChapters,
                    estimatedPages = recalculatePagesFromCache(state),
                    canUndo = undoRedoManager.canUndo(state.activeChapterId),
                    canRedo = undoRedoManager.canRedo(state.activeChapterId)
                )
            }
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
            val editor = _activeEditorState.value
            if (editor != null && editor.chapterId == chapterId) {
                val newImages = LinkedHashMap(editor.images)
                for ((rawName, dataUri) in loadedPairs) {
                    val fullName = rawName.lowercase()
                    val dotIdx = fullName.lastIndexOf('.')
                    val nameWithoutExt = if (dotIdx > 0) fullName.substring(0, dotIdx) else fullName
                    newImages[fullName] = dataUri
                    newImages[nameWithoutExt] = dataUri
                }
                _activeEditorState.value = editor.copy(images = newImages)
                syncActiveEditorIntoChapters()
                _uiState.update {
                    it.copy(snackbarMessage = "${loadedPairs.size} imagen(es) cargada(s) en el capítulo.")
                }
                scheduleAutoSave(appContext)
                return@launch
            }

            _uiState.update { state ->
                val updatedChapters = state.chapters.map { chapter ->
                    if (chapter.id != chapterId) {
                        chapter
                    } else {
                        val newImages = LinkedHashMap(chapter.images)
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
        val tag = if (imageKey.startsWith("id_")) "\n[IMAGEN: $imageKey]\n" else "\n[Insertar imagen: $imageKey]\n"
        val editor = _activeEditorState.value
        if (editor != null && editor.chapterId == chapterId) {
            val currentText = editor.textValue.text
            val startPos = min(editor.textValue.selection.start, editor.textValue.selection.end)
                .coerceIn(0, currentText.length)
            val endPos = max(editor.textValue.selection.start, editor.textValue.selection.end)
                .coerceIn(0, currentText.length)
            val newText = buildString(currentText.length + tag.length) {
                append(currentText, 0, startPos)
                append(tag)
                append(currentText, endPos, currentText.length)
            }
            val newValue = TextFieldValue(newText, TextRange(startPos + tag.length))
            undoRedoManager.recordEdit(chapterId, editor.textValue, newValue)
            _activeEditorState.value = editor.copy(
                textValue = newValue,
                canUndo = undoRedoManager.canUndo(chapterId),
                canRedo = undoRedoManager.canRedo(chapterId)
            )
            scheduleAutoSave(context)
            return
        }

        _uiState.update { state ->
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
                    val newValue = TextFieldValue(newText, TextRange(startPos + tag.length))
                    undoRedoManager.recordEdit(chapterId, chapter.textValue, newValue)
                    chapter.copy(textValue = newValue)
                }
            }
            state.copy(
                chapters = updatedChapters,
                canUndo = undoRedoManager.canUndo(state.activeChapterId),
                canRedo = undoRedoManager.canRedo(state.activeChapterId)
            )
        }
        scheduleAutoSave(context)
    }

    fun setMarker(chapterId: String, isMarkerA: Boolean) {
        val editor = _activeEditorState.value
        if (editor != null && editor.chapterId == chapterId) {
            val pos = editor.textValue.selection.start.coerceIn(0, editor.textValue.text.length)
            _activeEditorState.value = if (isMarkerA) editor.copy(markerA = pos) else editor.copy(markerB = pos)
            return
        }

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
        val editor = _activeEditorState.value?.takeIf { it.chapterId == chapterId }
        val (a, b, text) = if (editor != null) {
            Triple(editor.markerA, editor.markerB, editor.textValue.text)
        } else {
            val ch = _uiState.value.chapters.firstOrNull { it.id == chapterId } ?: return
            Triple(ch.markerA, ch.markerB, ch.textValue.text)
        }

        if (a == null || b == null) {
            _uiState.update {
                it.copy(snackbarMessage = "Por favor, establece tanto el Marcador A como el Marcador B antes de copiar.")
            }
            return
        }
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

    fun deleteBetweenMarkers(context: Context, chapterId: String) {
        val editor = _activeEditorState.value?.takeIf { it.chapterId == chapterId }
        val (a, b, previousValue) = if (editor != null) {
            Triple(editor.markerA, editor.markerB, editor.textValue)
        } else {
            val ch = _uiState.value.chapters.firstOrNull { it.id == chapterId } ?: return
            Triple(ch.markerA, ch.markerB, ch.textValue)
        }

        if (a == null || b == null) {
            _uiState.update {
                it.copy(snackbarMessage = "Por favor, establece tanto el Marcador A como el Marcador B antes de eliminar.")
            }
            return
        }

        val text = previousValue.text
        val start = min(a, b).coerceIn(0, text.length)
        val end = max(a, b).coerceIn(0, text.length)
        if (start >= end) {
            _uiState.update {
                it.copy(snackbarMessage = "El rango seleccionado entre los marcadores está vacío.")
            }
            return
        }

        val newText = buildString(text.length - (end - start)) {
            append(text, 0, start)
            append(text, end, text.length)
        }
        val newValue = TextFieldValue(text = newText, selection = TextRange(start))
        undoRedoManager.recordEdit(chapterId, previousValue, newValue)

        if (editor != null) {
            val updatedCustomTitle = BookTextProcessor.resolveAutoChapterTitle(
                previousText = text,
                newText = newText,
                currentCustomTitle = editor.customTitle
            )
            val resolvedTitle = updatedCustomTitle.ifBlank {
                BookTextProcessor.extractFirstHeadingTitle(
                    newText,
                    "Capítulo ${editor.chapterIndex + 1}"
                )
            }
            _activeEditorState.value = editor.copy(
                customTitle = updatedCustomTitle,
                resolvedTitle = resolvedTitle,
                textValue = newValue,
                markerA = null,
                markerB = null,
                canUndo = undoRedoManager.canUndo(chapterId),
                canRedo = undoRedoManager.canRedo(chapterId)
            )
        } else {
            _uiState.update { state ->
                val updatedChapters = state.chapters.map { chapter ->
                    if (chapter.id != chapterId) {
                        chapter
                    } else {
                        chapterTrimmedLengths[chapterId] = BookTextProcessor.trimmedLengthFast(newText)
                        val updatedCustomTitle = BookTextProcessor.resolveAutoChapterTitle(
                            previousText = text,
                            newText = newText,
                            currentCustomTitle = chapter.customTitle
                        )
                        val cachedHeading = updatedCustomTitle.ifBlank {
                            BookTextProcessor.extractFirstHeadingTitle(newText, "")
                        }
                        chapter.copy(
                            customTitle = updatedCustomTitle,
                            textValue = newValue,
                            markerA = null,
                            markerB = null,
                            cachedWordCount = BookTextProcessor.countWordsFast(newText),
                            cachedResolvedTitle = cachedHeading
                        )
                    }
                }
                state.copy(
                    chapters = updatedChapters,
                    estimatedPages = recalculatePagesFromCache(state),
                    canUndo = undoRedoManager.canUndo(state.activeChapterId),
                    canRedo = undoRedoManager.canRedo(state.activeChapterId)
                )
            }
        }

        _uiState.update {
            it.copy(snackbarMessage = "¡Fragmento eliminado! (Puedes usar Deshacer si lo necesitas).")
        }
        scheduleAutoSave(context)
    }

    // --- SAVING & EXPORTING ---

    fun getSuggestedFileName(extension: String): String {
        val base = BookTextProcessor.sanitizeBookFileName(_uiState.value.bookTitle)
        return "$base.$extension"
    }

    fun saveProjectCopyToUri(context: Context, uri: Uri) {
        syncActiveEditorIntoChapters()
        val snap = createSaveSnapshot()
        val appContext = context.applicationContext
        viewModelScope.launch {
            updateSaveStatusEverywhere(SaveStatus.SAVING)
            val ok = repo(appContext).saveProjectToDocument(
                uri = uri,
                bookTitle = snap.bookTitle,
                chapters = snap.chapters,
                fontSizePt = snap.fontSizePt,
                includeCover = snap.includeCover,
                coverDataUri = snap.coverDataUri
            )
            if (ok) {
                lastSavedRevision = snap.revision
            }
            _uiState.update {
                it.copy(
                    currentBookUriString = if (ok && it.currentBookUriString == null) uri.toString() else it.currentBookUriString,
                    saveStatus = if (ok) SaveStatus.SAVED else SaveStatus.UNSAVED,
                    snackbarMessage = if (ok) "Proyecto guardado correctamente." else "Error al guardar el proyecto."
                )
            }
            _activeEditorState.update { it?.copy(saveStatus = if (ok) SaveStatus.SAVED else SaveStatus.UNSAVED) }
        }
    }

    private fun scheduleAutoSave(context: Context) {
        dirtyRevision++
        val appContext = context.applicationContext
        val hasTarget = _uiState.value.currentBookUriString != null
        val targetStatus = if (hasTarget) SaveStatus.UNSAVED else SaveStatus.DRAFT_ONLY
        if (_uiState.value.saveStatus != targetStatus) {
            updateSaveStatusEverywhere(targetStatus)
        }
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(750)
            persistBookImmediate(appContext)
        }
    }

    private suspend fun persistBookImmediate(appContext: Context) {
        saveMutex.withLock {
            syncActiveEditorIntoChapters()
            val snap = createSaveSnapshot()
            if (snap.revision == lastSavedRevision && snap.uriString == lastSavedUriString) {
                return
            }

            repo(appContext).saveLocalDraftBackup(
                bookTitle = snap.bookTitle,
                chapters = snap.chapters,
                fontSizePt = snap.fontSizePt,
                includeCover = snap.includeCover,
                coverDataUri = snap.coverDataUri
            )

            val uriStr = snap.uriString
            if (uriStr == null) {
                lastSavedRevision = snap.revision
                lastSavedUriString = null
                return
            }

            updateSaveStatusEverywhere(SaveStatus.SAVING)
            val ok = repo(appContext).saveProjectToDocument(
                uri = Uri.parse(uriStr),
                bookTitle = snap.bookTitle,
                chapters = snap.chapters,
                fontSizePt = snap.fontSizePt,
                includeCover = snap.includeCover,
                coverDataUri = snap.coverDataUri
            )
            if (ok) {
                lastSavedRevision = snap.revision
                lastSavedUriString = uriStr
            }
            val finalStatus = if (ok) SaveStatus.SAVED else SaveStatus.UNSAVED
            updateSaveStatusEverywhere(finalStatus)
        }
    }

    fun exportBook(context: Context, format: ExportFormat) {
        syncActiveEditorIntoChapters()
        val current = _uiState.value
        val hasContent = current.chapters.any { BookTextProcessor.trimmedLengthFast(it.textValue.text) > 0 }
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

    // --- INTERNAL HELPERS ---

    private fun buildEditorState(
        chapter: ChapterState,
        index: Int,
        fontSizePt: Int,
        saveStatus: SaveStatus,
        toolbarVisible: Boolean
    ): ActiveEditorUiState {
        return ActiveEditorUiState(
            chapterId = chapter.id,
            chapterIndex = index,
            customTitle = chapter.customTitle,
            resolvedTitle = computeResolvedTitle(chapter, index),
            textValue = chapter.textValue,
            images = chapter.images,
            markerA = chapter.markerA,
            markerB = chapter.markerB,
            fontSizePt = fontSizePt,
            saveStatus = saveStatus,
            toolbarVisible = toolbarVisible,
            canUndo = undoRedoManager.canUndo(chapter.id),
            canRedo = undoRedoManager.canRedo(chapter.id)
        )
    }

    private fun computeResolvedTitle(chapter: ChapterState, index: Int): String {
        return chapter.customTitle.ifBlank {
            BookTextProcessor.extractFirstHeadingTitle(
                chapter.textValue.text,
                "Capítulo ${index + 1}"
            )
        }
    }

    private fun syncActiveEditorIntoChapters() {
        val editor = _activeEditorState.value ?: return
        val state = _uiState.value
        val idx = state.chapters.indexOfFirst { it.id == editor.chapterId }
        if (idx < 0) return

        val currentCh = state.chapters[idx]
        if (currentCh.textValue == editor.textValue &&
            currentCh.customTitle == editor.customTitle &&
            currentCh.markerA == editor.markerA &&
            currentCh.markerB == editor.markerB &&
            currentCh.images === editor.images
        ) {
            return
        }

        val text = editor.textValue.text
        val trimmed = BookTextProcessor.trimmedLengthFast(text)
        chapterTrimmedLengths[editor.chapterId] = trimmed
        val words = if (trimmed == 0) 0 else BookTextProcessor.countWordsFast(text)
        val cachedHeading = editor.customTitle.ifBlank {
            BookTextProcessor.extractFirstHeadingTitle(text, "")
        }
        val mutable = state.chapters.toMutableList()
        mutable[idx] = currentCh.copy(
            customTitle = editor.customTitle,
            textValue = editor.textValue,
            images = editor.images,
            markerA = editor.markerA,
            markerB = editor.markerB,
            cachedWordCount = words,
            cachedResolvedTitle = cachedHeading
        )
        val pages = recalculatePagesFromCache(state)
        _uiState.update {
            it.copy(
                chapters = mutable,
                estimatedPages = pages,
                canUndo = editor.canUndo,
                canRedo = editor.canRedo
            )
        }
    }

    private fun recalculatePagesFromCache(
        state: BookUiState,
        fontSizePt: Int = state.fontSizePt,
        includeCover: Boolean = state.includeCover,
        coverDataUri: String? = state.coverDataUri
    ): Int {
        return BookTextProcessor.calculateEstimatedPagesFromTrimmedLengths(
            trimmedLengths = chapterTrimmedLengths.values,
            fontSizePt = fontSizePt,
            includeCover = includeCover,
            coverDataUri = coverDataUri
        )
    }

    private fun updateSaveStatusEverywhere(status: SaveStatus) {
        _uiState.update { it.copy(saveStatus = status) }
        _activeEditorState.update { it?.copy(saveStatus = status) }
    }

    private data class SaveSnapshot(
        val uriString: String?,
        val bookTitle: String,
        val chapters: List<ChapterState>,
        val fontSizePt: Int,
        val includeCover: Boolean,
        val coverDataUri: String?,
        val revision: Long
    )

    private fun createSaveSnapshot(): SaveSnapshot {
        val s = _uiState.value
        return SaveSnapshot(
            uriString = s.currentBookUriString,
            bookTitle = s.bookTitle,
            chapters = s.chapters,
            fontSizePt = s.fontSizePt,
            includeCover = s.includeCover,
            coverDataUri = s.coverDataUri,
            revision = dirtyRevision
        )
    }
}
