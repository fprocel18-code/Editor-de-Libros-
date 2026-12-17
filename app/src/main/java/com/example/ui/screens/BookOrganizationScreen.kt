package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.BookTextProcessor
import com.example.model.ChapterState
import com.example.ui.BookUiState
import com.example.ui.components.SaveStatusPill
import com.example.ui.components.TextPromptDialog
import com.example.ui.theme.BookPalette
import com.example.util.rememberDataUriImageBitmap
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookOrganizationScreen(
    state: BookUiState,
    snackbarHostState: SnackbarHostState,
    onBackToLibrary: () -> Unit,
    onRenameBookConfirm: (String) -> Unit,
    onSaveCopyClick: () -> Unit,
    onDuplicateBookClick: () -> Unit,
    onOpenExportDialog: () -> Unit,
    onOpenToolsDialog: () -> Unit,
    onToggleIncludeCover: (Boolean) -> Unit,
    onPickCoverClick: () -> Unit,
    onRemoveCoverClick: () -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onAddChapterClick: (String) -> Unit,
    onOpenChapterClick: (String) -> Unit,
    onRenameChapterConfirm: (String, String) -> Unit,
    onDuplicateChapterClick: (String) -> Unit,
    onAddChapterAfterClick: (String) -> Unit,
    onMoveChapterUpClick: (String) -> Unit,
    onMoveChapterDownClick: (String) -> Unit,
    onRequestDeleteChapter: (String) -> Unit
) {
    BackHandler(onBack = onBackToLibrary)

    var showBookMenu by remember { mutableStateOf(false) }
    var showRenameBookDialog by remember { mutableStateOf(false) }
    var showAddChapterDialog by remember { mutableStateOf(false) }
    var renameChapterTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    Scaffold(
        containerColor = BookPalette.Background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBackToLibrary,
                        modifier = Modifier.testTag("back_to_library_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = BookPalette.InkPrimary
                        )
                    }
                },
                title = {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showRenameBookDialog = true }
                            .padding(vertical = 2.dp, horizontal = 4.dp)
                    ) {
                        Text(
                            text = state.bookTitle.ifBlank { stringResource(R.string.hint_book_title) },
                            style = MaterialTheme.typography.titleMedium,
                            color = BookPalette.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        SaveStatusPill(status = state.saveStatus)
                    }
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { showBookMenu = true },
                            modifier = Modifier.testTag("book_overflow_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                                tint = BookPalette.InkPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = showBookMenu,
                            onDismissRequest = { showBookMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_export_book)) },
                                leadingIcon = { Icon(Icons.Filled.IosShare, contentDescription = null) },
                                onClick = {
                                    showBookMenu = false
                                    onOpenExportDialog()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_save_copy)) },
                                leadingIcon = { Icon(Icons.Filled.SaveAlt, contentDescription = null) },
                                onClick = {
                                    showBookMenu = false
                                    onSaveCopyClick()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_book_settings)) },
                                leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                                onClick = {
                                    showBookMenu = false
                                    onOpenToolsDialog()
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_rename_book)) },
                                leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
                                onClick = {
                                    showBookMenu = false
                                    showRenameBookDialog = true
                                }
                            )
                            if (state.currentBookUriString != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_duplicate_book)) },
                                    leadingIcon = { Icon(Icons.Filled.FileCopy, contentDescription = null) },
                                    onClick = {
                                        showBookMenu = false
                                        onDuplicateBookClick()
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BookPalette.Background)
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
                    .widthIn(max = 780.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 36.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "cover_section", contentType = "cover_section") {
                    CompactCoverCard(
                        includeCover = state.includeCover,
                        coverDataUri = state.coverDataUri,
                        onIncludeCoverChange = onToggleIncludeCover,
                        onPickCoverClick = onPickCoverClick,
                        onRemoveCoverClick = onRemoveCoverClick
                    )
                }

                item(key = "font_section", contentType = "font_section") {
                    CompactTypographyCard(
                        fontSizePt = state.fontSizePt,
                        estimatedPages = state.estimatedPages,
                        onFontSizeChange = onFontSizeChange
                    )
                }

                item(key = "chapters_header", contentType = "chapters_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${stringResource(R.string.section_chapters_title)} (${state.chapters.size})",
                            style = MaterialTheme.typography.titleLarge,
                            color = BookPalette.InkPrimary
                        )
                        FilledTonalButton(
                            onClick = { showAddChapterDialog = true },
                            modifier = Modifier.testTag("add_chapter_end_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_add_chapter))
                        }
                    }
                }

                itemsIndexed(
                    items = state.chapters,
                    key = { _, ch -> ch.id },
                    contentType = { _, _ -> "chapter_list_row" }
                ) { index, chapter ->
                    CompactChapterRow(
                        index = index,
                        totalCount = state.chapters.size,
                        chapter = chapter,
                        onOpenClick = { onOpenChapterClick(chapter.id) },
                        onRenameClick = {
                            val currentName = chapter.customTitle.ifBlank {
                                BookTextProcessor.extractFirstHeadingTitle(
                                    chapter.textValue.text,
                                    "Capítulo ${index + 1}"
                                )
                            }
                            renameChapterTarget = chapter.id to currentName
                        },
                        onDuplicateClick = { onDuplicateChapterClick(chapter.id) },
                        onAddAfterClick = { onAddChapterAfterClick(chapter.id) },
                        onMoveUpClick = { onMoveChapterUpClick(chapter.id) },
                        onMoveDownClick = { onMoveChapterDownClick(chapter.id) },
                        onDeleteClick = { onRequestDeleteChapter(chapter.id) }
                    )
                }
            }
        }
    }

    if (showRenameBookDialog) {
        TextPromptDialog(
            title = stringResource(R.string.action_rename_book),
            label = stringResource(R.string.hint_book_title),
            initialValue = state.bookTitle,
            confirmText = stringResource(R.string.action_confirm),
            onConfirm = { newTitle ->
                showRenameBookDialog = false
                onRenameBookConfirm(newTitle)
            },
            onDismiss = { showRenameBookDialog = false }
        )
    }

    if (showAddChapterDialog) {
        TextPromptDialog(
            title = stringResource(R.string.action_add_chapter),
            label = "Título del capítulo (opcional)",
            initialValue = "",
            confirmText = stringResource(R.string.action_add_chapter),
            allowEmpty = true,
            onConfirm = { title ->
                showAddChapterDialog = false
                onAddChapterClick(title)
            },
            onDismiss = { showAddChapterDialog = false }
        )
    }

    val renameCh = renameChapterTarget
    if (renameCh != null) {
        TextPromptDialog(
            title = stringResource(R.string.chapter_menu_rename),
            label = "Nombre del capítulo",
            initialValue = renameCh.second,
            confirmText = stringResource(R.string.action_confirm),
            allowEmpty = true,
            onConfirm = { title ->
                renameChapterTarget = null
                onRenameChapterConfirm(renameCh.first, title)
            },
            onDismiss = { renameChapterTarget = null }
        )
    }
}

@Composable
private fun CompactCoverCard(
    includeCover: Boolean,
    coverDataUri: String?,
    onIncludeCoverChange: (Boolean) -> Unit,
    onPickCoverClick: () -> Unit,
    onRemoveCoverClick: () -> Unit
) {
    val coverBitmap = rememberDataUriImageBitmap(dataUri = coverDataUri, maxSizePx = 280)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = BookPalette.CardSurface,
        border = BorderStroke(1.dp, BookPalette.SubtleBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 60.dp, height = 84.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(BookPalette.TonalSurface)
                    .border(1.dp, BookPalette.SubtleBorder, RoundedCornerShape(8.dp))
                    .clickable(onClick = onPickCoverClick),
                contentAlignment = Alignment.Center
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = stringResource(R.string.cd_cover_preview),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Image,
                        contentDescription = stringResource(R.string.cd_cover_preview),
                        tint = BookPalette.SubtleInk,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.section_cover_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = BookPalette.InkPrimary
                        )
                        Text(
                            text = stringResource(R.string.label_include_cover),
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPalette.MutedText
                        )
                    }
                    Switch(
                        checked = includeCover,
                        onCheckedChange = onIncludeCoverChange,
                        modifier = Modifier.testTag("cover_switch")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onPickCoverClick,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("pick_cover_button")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (coverBitmap == null) {
                                stringResource(R.string.action_select_cover)
                            } else {
                                stringResource(R.string.action_change_cover)
                            },
                            fontSize = 12.sp
                        )
                    }
                    if (coverDataUri != null) {
                        TextButton(
                            onClick = onRemoveCoverClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.action_remove_cover),
                                fontSize = 12.sp,
                                color = BookPalette.ExportRed
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactTypographyCard(
    fontSizePt: Int,
    estimatedPages: Int,
    onFontSizeChange: (Int) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = BookPalette.CardSurface,
        border = BorderStroke(1.dp, BookPalette.SubtleBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.section_font_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPalette.InkPrimary
                    )
                    Text(
                        text = stringResource(R.string.label_font_hierarchy_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPalette.MutedText
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$fontSizePt pt",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPalette.HeaderNavy
                    )
                    Text(
                        text = "~$estimatedPages ${stringResource(R.string.label_estimated_pages)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPalette.MutedText,
                        modifier = Modifier.testTag("estimated_pages_text")
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Slider(
                value = fontSizePt.toFloat(),
                onValueChange = { onFontSizeChange(it.roundToInt()) },
                valueRange = 8f..32f,
                steps = 23,
                colors = SliderDefaults.colors(
                    thumbColor = BookPalette.HeaderNavy,
                    activeTrackColor = BookPalette.HeaderNavy
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("font_size_slider")
            )
        }
    }
}

@Composable
private fun CompactChapterRow(
    index: Int,
    totalCount: Int,
    chapter: ChapterState,
    onOpenClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onAddAfterClick: () -> Unit,
    onMoveUpClick: () -> Unit,
    onMoveDownClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val displayTitle = remember(chapter.id, chapter.customTitle, chapter.cachedResolvedTitle, index) {
        chapter.customTitle.ifBlank {
            val cached = chapter.cachedResolvedTitle
            when {
                cached == null -> BookTextProcessor.extractFirstHeadingTitle(
                    chapter.textValue.text,
                    "Capítulo ${index + 1}"
                )
                cached.isEmpty() -> "Capítulo ${index + 1}"
                else -> cached
            }
        }
    }
    val metaLine = remember(chapter.id, chapter.cachedWordCount, chapter.textValue.text.length, chapter.images.size) {
        val words = if (chapter.cachedWordCount >= 0) {
            chapter.cachedWordCount
        } else if (BookTextProcessor.trimmedLengthFast(chapter.textValue.text) == 0) {
            0
        } else {
            BookTextProcessor.countWordsFast(chapter.textValue.text)
        }
        if (words == 0) {
            ""
        } else {
            val imgCount = chapter.uniqueImageCount
            val wordsPart = if (words == 1) "1 palabra" else "$words palabras"
            if (imgCount > 0) "$wordsPart · $imgCount img" else wordsPart
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenClick)
            .testTag("chapter_row_${index + 1}"),
        shape = RoundedCornerShape(12.dp),
        color = BookPalette.CardSurface,
        border = BorderStroke(1.dp, BookPalette.SubtleBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(BookPalette.TonalSurface, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = BookPalette.HeaderNavy
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = BookPalette.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (metaLine.isEmpty()) {
                            stringResource(R.string.chapter_empty_preview)
                        } else {
                            metaLine
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPalette.MutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (chapter.markerA != null || chapter.markerB != null) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = "Marcadores activos",
                            tint = BookPalette.AccentIndigo,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("chapter_menu_${index + 1}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = BookPalette.MutedText
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chapter_menu_open)) },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chapter_menu_rename)) },
                        leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRenameClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chapter_menu_duplicate)) },
                        leadingIcon = { Icon(Icons.Filled.FileCopy, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDuplicateClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chapter_menu_add_after)) },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onAddAfterClick()
                        }
                    )
                    if (index > 0) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chapter_menu_move_up)) },
                            leadingIcon = { Icon(Icons.Filled.ArrowUpward, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMoveUpClick()
                            }
                        )
                    }
                    if (index < totalCount - 1) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chapter_menu_move_down)) },
                            leadingIcon = { Icon(Icons.Filled.ArrowDownward, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMoveDownClick()
                            }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete), color = BookPalette.ExportRed) },
                        leadingIcon = {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = BookPalette.ExportRed)
                        },
                        onClick = {
                            menuExpanded = false
                            onDeleteClick()
                        }
                    )
                }
            }
        }
    }
}
