package com.example.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.ExportFormat
import com.example.model.ExportResult
import com.example.ui.components.AccentSectionCard
import com.example.ui.components.ChapterCard
import com.example.ui.components.CoverSectionCard
import com.example.ui.components.FindReplaceCard
import com.example.ui.components.FontConfigCard
import com.example.ui.components.FullscreenChapterEditorScreen
import com.example.ui.components.ProjectManagementCard
import com.example.ui.components.PromptAutomationCard
import com.example.ui.theme.BookPalette

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    val saveProjectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.saveProjectToUri(context, uri)
    }

    val loadProjectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.loadProjectFromUri(context, uri)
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

    val fullscreenIndex = state.fullscreenChapterId?.let { fid ->
        state.chapters.indexOfFirst { it.id == fid }
    }?.takeIf { it >= 0 }

    if (fullscreenIndex != null) {
        val chapter = state.chapters[fullscreenIndex]
        FullscreenChapterEditorScreen(
            chapterIndex = fullscreenIndex,
            chapter = chapter,
            onTextChange = { viewModel.updateChapterText(chapter.id, it) },
            onInsertCursorImage = {
                pendingSingleImageChapterId = chapter.id
                singleImageLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onMarkA = { viewModel.setMarker(chapter.id, isMarkerA = true) },
            onMarkB = { viewModel.setMarker(chapter.id, isMarkerA = false) },
            onCopyAB = { viewModel.copyBetweenMarkers(context, chapter.id) },
            onClose = { viewModel.closeFullscreen() }
        )
        return
    }

    Scaffold(
        containerColor = BookPalette.Background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.header_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = BookPalette.HeaderNavy
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = BookPalette.Background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 900.dp),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 8.dp,
                    bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "project_card", contentType = "project_card") {
                    ProjectManagementCard(
                        bookTitle = state.bookTitle,
                        onBookTitleChange = viewModel::updateBookTitle,
                        onLoadProjectClick = {
                            loadProjectLauncher.launch(arrayOf("application/json", "*/*"))
                        },
                        onSaveProjectClick = {
                            saveProjectLauncher.launch(viewModel.getSuggestedFileName("json"))
                        }
                    )
                }

                item(key = "cover_card", contentType = "cover_card") {
                    CoverSectionCard(
                        includeCover = state.includeCover,
                        coverDataUri = state.coverDataUri,
                        onIncludeCoverChange = viewModel::toggleIncludeCover,
                        onPickCoverClick = {
                            coverPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                }

                item(key = "font_card", contentType = "font_card") {
                    FontConfigCard(
                        fontSizePt = state.fontSizePt,
                        estimatedPages = state.estimatedPages,
                        onFontSizeChange = viewModel::updateFontSize
                    )
                }

                item(key = "find_replace_card", contentType = "find_replace_card") {
                    FindReplaceCard(
                        findText = state.findText,
                        replaceText = state.replaceText,
                        matchCase = state.matchCase,
                        onFindTextChange = viewModel::updateFindText,
                        onReplaceTextChange = viewModel::updateReplaceText,
                        onMatchCaseChange = viewModel::toggleMatchCase,
                        onReplaceAllClick = viewModel::replaceAllInBook
                    )
                }

                item(key = "prompts_card", contentType = "prompts_card") {
                    PromptAutomationCard(
                        promptMode = state.promptMode,
                        onToggleDeletePrompts = viewModel::toggleDeletePrompts,
                        onToggleReplacePrompts = viewModel::toggleReplacePrompts
                    )
                }

                item(key = "chapters_header", contentType = "chapters_header") {
                    AccentSectionCard(accentColor = BookPalette.AccentGreen) {
                        Text(
                            text = stringResource(R.string.section_chapters_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(Color(0xFFF9FAFB), RoundedCornerShape(8.dp))
                                    .border(1.dp, Color(0xFFD1D5DB), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.label_batch_count),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BookPalette.MutedText
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                OutlinedTextField(
                                    value = state.batchCountText,
                                    onValueChange = viewModel::updateBatchCount,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .width(68.dp)
                                        .testTag("batch_count_input")
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                FilledTonalButton(
                                    onClick = viewModel::addMultipleChapters,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = BookPalette.AccentGreenSoft,
                                        contentColor = BookPalette.AccentGreenText
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("add_batch_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_add_batch), fontWeight = FontWeight.Bold)
                                }
                            }

                            FilledTonalButton(
                                onClick = viewModel::addChapterAtEnd,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = BookPalette.AccentBlueSoft,
                                    contentColor = BookPalette.AccentBlueText
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("add_chapter_end_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_add_end), fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFEFF6FF), RoundedCornerShape(8.dp))
                                .padding(12.dp)
                        ) {
                            Spacer(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(72.dp)
                                    .background(Color(0xFF60A5FA), RoundedCornerShape(2.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.banner_chapter_tips_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = BookPalette.SlateText
                                )
                                Text(
                                    text = "• ${stringResource(R.string.banner_chapter_tip_cursor)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BookPalette.MutedText
                                )
                                Text(
                                    text = "• ${stringResource(R.string.banner_chapter_tip_multi)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BookPalette.MutedText
                                )
                            }
                        }
                    }
                }

                itemsIndexed(
                    items = state.chapters,
                    key = { _, item -> item.id },
                    contentType = { _, _ -> "chapter_card" }
                ) { index, chapter ->
                    val chapterId = chapter.id
                    val onTextChange = remember(chapterId) { { tv: androidx.compose.ui.text.input.TextFieldValue -> viewModel.updateChapterText(chapterId, tv) } }
                    val onInsertCursor = remember(chapterId) {
                        {
                            pendingSingleImageChapterId = chapterId
                            singleImageLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    }
                    val onLoadMulti = remember(chapterId) {
                        {
                            pendingMultiImageChapterId = chapterId
                            multipleImagesLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    }
                    val onInsertTag = remember(chapterId) { { key: String -> viewModel.insertImageKeyTagAtCursor(chapterId, key) } }
                    val onFullscreen = remember(chapterId) { { viewModel.openFullscreen(chapterId) } }
                    val onAddAfter = remember(chapterId) { { viewModel.addChapterAfter(chapterId) } }
                    val onDelete = remember(chapterId) { { viewModel.requestDeleteChapter(chapterId) } }
                    val onMarkA = remember(chapterId) { { viewModel.setMarker(chapterId, isMarkerA = true) } }
                    val onMarkB = remember(chapterId) { { viewModel.setMarker(chapterId, isMarkerA = false) } }
                    val onCopyAB = remember(chapterId) { { viewModel.copyBetweenMarkers(context, chapterId) } }

                    ChapterCard(
                        chapterIndex = index,
                        chapter = chapter,
                        onTextChange = onTextChange,
                        onInsertCursorImage = onInsertCursor,
                        onLoadMultipleImages = onLoadMulti,
                        onInsertImageKeyTag = onInsertTag,
                        onFullscreenClick = onFullscreen,
                        onAddAfterClick = onAddAfter,
                        onDeleteClick = onDelete,
                        onMarkA = onMarkA,
                        onMarkB = onMarkB,
                        onCopyAB = onCopyAB
                    )
                }

                item(key = "export_buttons", contentType = "export_buttons") {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExportActionButton(
                            format = ExportFormat.PDF,
                            color = BookPalette.ExportRed,
                            isExporting = state.exportingFormat == ExportFormat.PDF,
                            enabled = state.exportingFormat == null,
                            onClick = { viewModel.exportBook(context, ExportFormat.PDF) },
                            modifier = Modifier
                                .weight(1f, fill = true)
                                .widthIn(min = 120.dp)
                                .testTag("export_pdf_button")
                        )
                        ExportActionButton(
                            format = ExportFormat.DOCX,
                            color = BookPalette.ExportBlue,
                            isExporting = state.exportingFormat == ExportFormat.DOCX,
                            enabled = state.exportingFormat == null,
                            onClick = { viewModel.exportBook(context, ExportFormat.DOCX) },
                            modifier = Modifier
                                .weight(1f, fill = true)
                                .widthIn(min = 120.dp)
                                .testTag("export_docx_button")
                        )
                        ExportActionButton(
                            format = ExportFormat.EPUB,
                            color = BookPalette.ExportGreen,
                            isExporting = state.exportingFormat == ExportFormat.EPUB,
                            enabled = state.exportingFormat == null,
                            onClick = { viewModel.exportBook(context, ExportFormat.EPUB) },
                            modifier = Modifier
                                .weight(1f, fill = true)
                                .widthIn(min = 120.dp)
                                .testTag("export_epub_button")
                        )
                    }
                }
            }
        }
    }

    if (state.pendingDeleteChapterId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteChapter,
            title = { Text(stringResource(R.string.dialog_delete_chapter_title)) },
            text = { Text(stringResource(R.string.dialog_delete_chapter_message)) },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmDeleteChapter,
                    modifier = Modifier.testTag("confirm_delete_chapter")
                ) {
                    Text(stringResource(R.string.action_delete), color = BookPalette.ExportRed)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeleteChapter) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val exportResult = state.lastExportResult
    if (exportResult != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissExportResult,
            title = { Text(stringResource(R.string.export_ready_title)) },
            text = {
                Text("${exportResult.fileName} (${exportResult.format.label})")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingSaveExportResult = exportResult
                        saveExportLauncher.launch(exportResult.fileName)
                    }
                ) {
                    Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_save_device))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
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
                        }
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_share_file))
                    }
                    TextButton(onClick = viewModel::dismissExportResult) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        )
    }
}

@Composable
private fun ExportActionButton(
    format: ExportFormat,
    color: Color,
    isExporting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (format) {
        ExportFormat.PDF -> Icons.Filled.PictureAsPdf
        ExportFormat.DOCX -> Icons.Filled.Description
        ExportFormat.EPUB -> Icons.Filled.AutoStories
    }

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Color.White,
            disabledContainerColor = color.copy(alpha = 0.6f),
            disabledContentColor = Color.White
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        modifier = modifier.heightIn(min = 52.dp)
    ) {
        if (isExporting) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.msg_processing), fontWeight = FontWeight.Bold)
        } else {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(format.label, fontWeight = FontWeight.Bold)
        }
    }
}
