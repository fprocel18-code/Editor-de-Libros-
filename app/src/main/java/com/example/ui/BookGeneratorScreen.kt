package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.AppWorkspace
import com.example.model.ExportResult
import com.example.ui.components.BookToolsDialog
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.ExportBookDialog
import com.example.ui.components.ExportReadyDialog
import com.example.ui.screens.BookOrganizationScreen
import com.example.ui.screens.ChapterEditorScreen
import com.example.ui.screens.LibraryScreen

private class PersistableOpenDocumentTreeContract : ActivityResultContract<Uri?, Uri?>() {
    override fun createIntent(context: Context, input: Uri?): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            if (input != null) {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, input)
            }
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        return if (resultCode == Activity.RESULT_OK) intent?.data else null
    }
}

@Composable
fun BookGeneratorScreen(
    viewModel: BookGeneratorViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingSingleImageChapterId by remember { mutableStateOf<String?>(null) }
    var pendingMultiImageChapterId by remember { mutableStateOf<String?>(null) }
    var pendingSaveExportResult by remember { mutableStateOf<ExportResult?>(null) }
    var showExportPickerDialog by remember { mutableStateOf(false) }
    var showToolsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.initializeLibrary(context)
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(state.lastExportResult) {
        if (state.lastExportResult != null) {
            showExportPickerDialog = false
        }
    }

    val linkFolderLauncher = rememberLauncherForActivityResult(
        contract = PersistableOpenDocumentTreeContract()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.linkFolder(context, treeUri)
        }
    }

    val saveProjectCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.saveProjectCopyToUri(context, uri)
    }

    val loadProjectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.loadStandaloneProjectFromUri(context, uri)
    }

    val coverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.setCoverImageFromUri(context, uri)
    }

    val singleImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val chapterId = pendingSingleImageChapterId
        pendingSingleImageChapterId = null
        if (uri != null && chapterId != null) {
            viewModel.insertSingleImageAtCursor(context, chapterId, uri)
        }
    }

    val multipleImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        val chapterId = pendingMultiImageChapterId
        pendingMultiImageChapterId = null
        if (uris.isNotEmpty() && chapterId != null) {
            viewModel.loadMultipleImagesIntoChapter(context, chapterId, uris)
        }
    }

    val saveExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val result = pendingSaveExportResult
        pendingSaveExportResult = null
        if (uri != null && result != null) {
            viewModel.writeExportToUri(context, result, uri)
        }
    }

    when (state.workspace) {
        AppWorkspace.LIBRARY -> {
            LibraryScreen(
                state = state,
                snackbarHostState = snackbarHostState,
                onLinkFolderClick = { linkFolderLauncher.launch(null) },
                onUnlinkFolderClick = { viewModel.unlinkFolder(context) },
                onRefreshClick = { viewModel.refreshLibrary(context) },
                onOpenStandaloneJsonClick = {
                    loadProjectLauncher.launch(arrayOf("application/json", "*/*"))
                },
                onSearchQueryChange = viewModel::updateLibrarySearchQuery,
                onSortOptionChange = viewModel::updateLibrarySortOption,
                onToggleViewMode = { viewModel.toggleLibraryViewMode(context) },
                onCreateBookConfirm = { title -> viewModel.createNewBook(context, title) },
                onOpenBookClick = { item -> viewModel.openBookFromLibrary(context, item) },
                onRenameBookConfirm = { item, newTitle ->
                    viewModel.renameBookInLibrary(context, item, newTitle)
                },
                onDuplicateBookClick = { item -> viewModel.duplicateBookInLibrary(context, item) },
                onDeleteBookConfirm = { item -> viewModel.deleteBookInLibrary(context, item) }
            )
        }

        AppWorkspace.BOOK_ORGANIZATION -> {
            BookOrganizationScreen(
                state = state,
                snackbarHostState = snackbarHostState,
                onBackToLibrary = { viewModel.navigateBackToLibrary(context) },
                onRenameBookConfirm = { newTitle -> viewModel.renameActiveBook(context, newTitle) },
                onSaveCopyClick = {
                    saveProjectCopyLauncher.launch(viewModel.getSuggestedFileName("json"))
                },
                onDuplicateBookClick = { viewModel.duplicateActiveBook(context) },
                onOpenExportDialog = { showExportPickerDialog = true },
                onOpenToolsDialog = { showToolsDialog = true },
                onToggleIncludeCover = { enabled -> viewModel.toggleIncludeCover(context, enabled) },
                onPickCoverClick = {
                    coverPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onRemoveCoverClick = { viewModel.removeCoverImage(context) },
                onFontSizeChange = { pt -> viewModel.updateFontSize(context, pt) },
                onAddChapterClick = { title ->
                    viewModel.addChapterAtEnd(context, customTitle = title, openImmediately = false)
                },
                onOpenChapterClick = viewModel::openChapterEditor,
                onRenameChapterConfirm = { id, title -> viewModel.renameChapter(context, id, title) },
                onDuplicateChapterClick = { id -> viewModel.duplicateChapter(context, id) },
                onAddChapterAfterClick = { id -> viewModel.addChapterAfter(context, id) },
                onMoveChapterUpClick = { id -> viewModel.moveChapter(context, id, -1) },
                onMoveChapterDownClick = { id -> viewModel.moveChapter(context, id, 1) },
                onRequestDeleteChapter = viewModel::requestDeleteChapter
            )
        }

        AppWorkspace.CHAPTER_EDITOR -> {
            val activeIdx = state.activeChapterId?.let { cid ->
                state.chapters.indexOfFirst { it.id == cid }
            }?.takeIf { it >= 0 }

            if (activeIdx == null) {
                viewModel.closeChapterEditor(context)
            } else {
                val chapter = state.chapters[activeIdx]
                ChapterEditorScreen(
                    chapterIndex = activeIdx,
                    chapter = chapter,
                    fontSizePt = state.fontSizePt,
                    saveStatus = state.saveStatus,
                    toolbarVisible = state.editorToolbarVisible,
                    canUndo = state.canUndo,
                    canRedo = state.canRedo,
                    snackbarHostState = snackbarHostState,
                    onBackClick = { viewModel.closeChapterEditor(context) },
                    onUndoClick = { viewModel.undoChapterEdit(context, chapter.id) },
                    onRedoClick = { viewModel.redoChapterEdit(context, chapter.id) },
                    onToggleToolbar = viewModel::toggleEditorToolbar,
                    onTextChange = { tv -> viewModel.updateChapterText(context, chapter.id, tv) },
                    onApplyTransform = { transform ->
                        viewModel.applyChapterTransform(context, chapter.id, transform)
                    },
                    onInsertCursorImage = {
                        pendingSingleImageChapterId = chapter.id
                        singleImageLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onLoadMultipleImages = {
                        pendingMultiImageChapterId = chapter.id
                        multipleImagesLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onInsertExistingImageKey = { key ->
                        viewModel.insertImageKeyTagAtCursor(context, chapter.id, key)
                    },
                    onMarkA = { viewModel.setMarker(chapter.id, isMarkerA = true) },
                    onMarkB = { viewModel.setMarker(chapter.id, isMarkerA = false) },
                    onCopyAB = { viewModel.copyBetweenMarkers(context, chapter.id) },
                    onOpenToolsDialog = { showToolsDialog = true }
                )
            }
        }
    }

    if (state.pendingDeleteChapterId != null) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.dialog_delete_chapter_title),
            message = stringResource(R.string.dialog_delete_chapter_message),
            onConfirm = { viewModel.confirmDeleteChapter(context) },
            onDismiss = viewModel::dismissDeleteChapter
        )
    }

    if (showToolsDialog) {
        BookToolsDialog(
            findText = state.findText,
            replaceText = state.replaceText,
            matchCase = state.matchCase,
            batchCountText = state.batchCountText,
            showBatchSection = state.workspace == AppWorkspace.BOOK_ORGANIZATION,
            onFindTextChange = viewModel::updateFindText,
            onReplaceTextChange = viewModel::updateReplaceText,
            onMatchCaseChange = viewModel::toggleMatchCase,
            onReplaceAllClick = { viewModel.replaceAllInBook(context) },
            onBatchCountChange = viewModel::updateBatchCount,
            onAddBatchClick = { viewModel.addMultipleChapters(context) },
            onDismiss = { showToolsDialog = false }
        )
    }

    if (showExportPickerDialog) {
        ExportBookDialog(
            exportingFormat = state.exportingFormat,
            onSelectFormat = { format -> viewModel.exportBook(context, format) },
            onDismiss = { showExportPickerDialog = false }
        )
    }

    val exportResult = state.lastExportResult
    if (exportResult != null) {
        ExportReadyDialog(
            result = exportResult,
            onSaveDevice = {
                pendingSaveExportResult = exportResult
                saveExportLauncher.launch(exportResult.fileName)
            },
            onShare = {
                val authority = "${context.packageName}.fileprovider"
                val contentUri = FileProvider.getUriForFile(context, authority, exportResult.file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = exportResult.mimeType
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(
                    Intent.createChooser(shareIntent, exportResult.fileName)
                )
                viewModel.dismissExportResult()
            },
            onDismiss = viewModel::dismissExportResult
        )
    }
}
