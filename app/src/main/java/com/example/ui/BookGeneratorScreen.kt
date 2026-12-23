package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.runtime.saveable.rememberSaveable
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

private data class LinkedFolderPickResult(
    val uri: Uri,
    val grantedFlags: Int
)

private class OpenDocumentTreeWithFlagsContract : ActivityResultContract<Uri?, LinkedFolderPickResult?>() {
    private val delegate = ActivityResultContracts.OpenDocumentTree()

    override fun createIntent(context: Context, input: Uri?): Intent {
        return delegate.createIntent(context, input)
    }

    override fun parseResult(resultCode: Int, intent: Intent?): LinkedFolderPickResult? {
        val uri = delegate.parseResult(resultCode, intent) ?: return null
        return LinkedFolderPickResult(uri = uri, grantedFlags = intent?.flags ?: 0)
    }
}

@Composable
fun BookGeneratorScreen(
    viewModel: BookGeneratorViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activeEditorState by viewModel.activeEditorState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingSingleImageChapterId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingMultiImageChapterId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSaveExportResult by remember { mutableStateOf<ExportResult?>(null) }
    var showExportPickerDialog by rememberSaveable { mutableStateOf(false) }
    var showToolsDialog by rememberSaveable { mutableStateOf(false) }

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
        contract = OpenDocumentTreeWithFlagsContract()
    ) { picked ->
        if (picked != null) {
            viewModel.linkFolder(context, picked.uri, picked.grantedFlags)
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
                onRefreshClick = { viewModel.refreshLibrary(context, userInitiated = true) },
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
            val editor = activeEditorState
            if (editor == null) {
                LaunchedEffect(Unit) {
                    viewModel.closeChapterEditor(context)
                }
            } else {
                ChapterEditorScreen(
                    editorState = editor,
                    snackbarHostState = snackbarHostState,
                    onBackClick = { viewModel.closeChapterEditor(context) },
                    onUndoClick = { viewModel.undoChapterEdit(context, editor.chapterId) },
                    onRedoClick = { viewModel.redoChapterEdit(context, editor.chapterId) },
                    onToggleToolbar = viewModel::toggleEditorToolbar,
                    onTextChange = { tv -> viewModel.updateChapterText(context, editor.chapterId, tv) },
                    onSelectionChange = { range -> viewModel.updateActiveSelectionOnly(editor.chapterId, range) },
                    onApplyTransform = { transform ->
                        viewModel.applyChapterTransform(context, editor.chapterId, transform)
                    },
                    onInsertCursorImage = {
                        pendingSingleImageChapterId = editor.chapterId
                        singleImageLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onLoadMultipleImages = {
                        pendingMultiImageChapterId = editor.chapterId
                        multipleImagesLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onInsertExistingImageKey = { key ->
                        viewModel.insertImageKeyTagAtCursor(context, editor.chapterId, key)
                    },
                    onMarkA = { viewModel.setMarker(editor.chapterId, isMarkerA = true) },
                    onMarkB = { viewModel.setMarker(editor.chapterId, isMarkerA = false) },
                    onCopyAB = { viewModel.copyBetweenMarkers(context, editor.chapterId) },
                    onDeleteAB = { viewModel.deleteBetweenMarkers(context, editor.chapterId) },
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
            onCleanVisualJunkClick = { viewModel.cleanVisualJunkInBook(context) },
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
