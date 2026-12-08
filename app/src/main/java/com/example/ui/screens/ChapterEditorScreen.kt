package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.BookTextProcessor
import com.example.model.ChapterState
import com.example.model.SaveStatus
import com.example.ui.components.ChapterImagesDialog
import com.example.ui.components.SaveStatusPill
import com.example.ui.editor.BookMarkdownVisualTransformation
import com.example.ui.theme.BookPalette
import com.example.ui.theme.PlusJakartaSansFamily
import kotlin.math.roundToInt

@Composable
fun ChapterEditorScreen(
    chapterIndex: Int,
    chapter: ChapterState,
    fontSizePt: Int,
    saveStatus: SaveStatus,
    toolbarVisible: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    snackbarHostState: SnackbarHostState,
    onBackClick: () -> Unit,
    onUndoClick: () -> Unit,
    onRedoClick: () -> Unit,
    onToggleToolbar: () -> Unit,
    onTextChange: (TextFieldValue) -> Unit,
    onApplyTransform: ((TextFieldValue) -> TextFieldValue) -> Unit,
    onInsertCursorImage: () -> Unit,
    onLoadMultipleImages: () -> Unit,
    onInsertExistingImageKey: (String) -> Unit,
    onMarkA: () -> Unit,
    onMarkB: () -> Unit,
    onCopyAB: () -> Unit,
    onOpenToolsDialog: () -> Unit
) {
    BackHandler(onBack = onBackClick)

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showImagesDialog by remember { mutableStateOf(false) }
    var showStyleMenu by remember { mutableStateOf(false) }
    var showBlocksMenu by remember { mutableStateOf(false) }
    var showImagesMenu by remember { mutableStateOf(false) }
    var showMarkersMenu by remember { mutableStateOf(false) }

    val chapterTitle = remember(chapter.customTitle, chapter.textValue.text, chapterIndex) {
        chapter.customTitle.ifBlank {
            BookTextProcessor.extractFirstHeadingTitle(
                chapter.textValue.text,
                "Capítulo ${chapterIndex + 1}"
            )
        }
    }

    val editorFontSp = remember(fontSizePt) { (fontSizePt + 3).coerceIn(14, 24) }
    val visualTransformation = remember(fontSizePt) { BookMarkdownVisualTransformation(fontSizePt) }
    val thumbnails = remember(chapter.images) { chapter.uniqueImageThumbnails }

    Scaffold(
        containerColor = BookPalette.EditorSurface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.imePadding()
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Compact top editor header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BookPalette.CardSurface)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.testTag("exit_fullscreen_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = BookPalette.InkPrimary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chapterTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPalette.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    SaveStatusPill(status = saveStatus)
                }

                IconButton(
                    onClick = onUndoClick,
                    enabled = canUndo,
                    modifier = Modifier.testTag("editor_undo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = stringResource(R.string.cd_undo),
                        tint = if (canUndo) BookPalette.InkPrimary else BookPalette.SubtleInk
                    )
                }

                IconButton(
                    onClick = onRedoClick,
                    enabled = canRedo,
                    modifier = Modifier.testTag("editor_redo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Redo,
                        contentDescription = stringResource(R.string.cd_redo),
                        tint = if (canRedo) BookPalette.InkPrimary else BookPalette.SubtleInk
                    )
                }

                IconButton(
                    onClick = onToggleToolbar,
                    modifier = Modifier.testTag("editor_toggle_toolbar_button")
                ) {
                    Icon(
                        imageVector = if (toolbarVisible) {
                            Icons.Filled.KeyboardArrowUp
                        } else {
                            Icons.Filled.KeyboardArrowDown
                        },
                        contentDescription = stringResource(R.string.cd_toggle_toolbar),
                        tint = BookPalette.SlateText
                    )
                }

                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("editor_more_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options),
                            tint = BookPalette.InkPrimary
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.section_find_replace_title)) },
                            leadingIcon = { Icon(Icons.Filled.FindReplace, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenToolsDialog()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("${stringResource(R.string.label_loaded_images)} (${thumbnails.size})") },
                            leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                showImagesDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.editor_menu_autoformat)) },
                            leadingIcon = { Icon(Icons.Filled.AutoFixHigh, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                onApplyTransform { current ->
                                    val formatted = BookTextProcessor.applyAutoFormatToFullText(current.text)
                                    val safeCursor = current.selection.start.coerceIn(0, formatted.length)
                                    TextFieldValue(formatted, TextRange(safeCursor))
                                }
                            }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (toolbarVisible) {
                                        stringResource(R.string.editor_menu_hide_bars)
                                    } else {
                                        stringResource(R.string.editor_menu_show_bars)
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (toolbarVisible) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                onToggleToolbar()
                            }
                        )
                    }
                }
            }

            HorizontalDivider(color = BookPalette.SubtleBorder)

            // Collapsible compact formatting & tools strip
            AnimatedVisibility(visible = toolbarVisible) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BookPalette.Background)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Style dropdown (#, ##, ###, Normal)
                        Box {
                            ToolbarChip(
                                label = stringResource(R.string.editor_tool_style),
                                icon = Icons.Filled.Title,
                                onClick = { showStyleMenu = true },
                                modifier = Modifier.testTag("editor_style_menu_button")
                            )
                            DropdownMenu(
                                expanded = showStyleMenu,
                                onDismissRequest = { showStyleMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_style_h1), fontWeight = FontWeight.Bold) },
                                    onClick = {
                                        showStyleMenu = false
                                        onApplyTransform { BookTextProcessor.applyLinePrefixToCurrentLine(it, "# ") }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_style_h2), fontWeight = FontWeight.SemiBold) },
                                    onClick = {
                                        showStyleMenu = false
                                        onApplyTransform { BookTextProcessor.applyLinePrefixToCurrentLine(it, "## ") }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_style_h3)) },
                                    onClick = {
                                        showStyleMenu = false
                                        onApplyTransform { BookTextProcessor.applyLinePrefixToCurrentLine(it, "### ") }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_style_normal)) },
                                    onClick = {
                                        showStyleMenu = false
                                        onApplyTransform { BookTextProcessor.applyLinePrefixToCurrentLine(it, "") }
                                    }
                                )
                            }
                        }

                        ToolbarIconPill(
                            icon = Icons.Filled.FormatBold,
                            contentDescription = stringResource(R.string.cd_bold),
                            onClick = {
                                onApplyTransform { BookTextProcessor.wrapSelectionWithMarkers(it, "**") }
                            },
                            modifier = Modifier.testTag("editor_bold_button")
                        )

                        ToolbarIconPill(
                            icon = Icons.Filled.FormatItalic,
                            contentDescription = stringResource(R.string.cd_italic),
                            onClick = {
                                onApplyTransform { BookTextProcessor.wrapSelectionWithMarkers(it, "*") }
                            },
                            modifier = Modifier.testTag("editor_italic_button")
                        )

                        ToolbarIconPill(
                            icon = Icons.Filled.Code,
                            contentDescription = stringResource(R.string.cd_code),
                            onClick = {
                                onApplyTransform { BookTextProcessor.wrapSelectionWithMarkers(it, "`") }
                            },
                            modifier = Modifier.testTag("editor_code_button")
                        )

                        // Blocks dropdown (Lists, Quote, Table, HR)
                        Box {
                            ToolbarChip(
                                label = stringResource(R.string.editor_tool_blocks),
                                icon = Icons.Filled.ViewAgenda,
                                onClick = { showBlocksMenu = true },
                                modifier = Modifier.testTag("editor_blocks_menu_button")
                            )
                            DropdownMenu(
                                expanded = showBlocksMenu,
                                onDismissRequest = { showBlocksMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_block_bullet)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null) },
                                    onClick = {
                                        showBlocksMenu = false
                                        onApplyTransform { BookTextProcessor.applyLinePrefixToCurrentLine(it, "- ") }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_block_ordered)) },
                                    leadingIcon = { Icon(Icons.Filled.FormatListNumbered, contentDescription = null) },
                                    onClick = {
                                        showBlocksMenu = false
                                        onApplyTransform { BookTextProcessor.applyLinePrefixToCurrentLine(it, "1. ") }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_block_quote)) },
                                    leadingIcon = { Icon(Icons.Filled.FormatQuote, contentDescription = null) },
                                    onClick = {
                                        showBlocksMenu = false
                                        onApplyTransform { BookTextProcessor.applyLinePrefixToCurrentLine(it, "> ") }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_block_table)) },
                                    leadingIcon = { Icon(Icons.Filled.TableChart, contentDescription = null) },
                                    onClick = {
                                        showBlocksMenu = false
                                        onApplyTransform {
                                            BookTextProcessor.insertBlockSnippetAtCursor(
                                                it,
                                                "| Columna 1 | Columna 2 |\n| --- | --- |\n| Dato 1 | Dato 2 |"
                                            )
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_block_hr)) },
                                    leadingIcon = { Icon(Icons.Filled.HorizontalRule, contentDescription = null) },
                                    onClick = {
                                        showBlocksMenu = false
                                        onApplyTransform { BookTextProcessor.insertBlockSnippetAtCursor(it, "---") }
                                    }
                                )
                            }
                        }

                        // Images dropdown
                        Box {
                            val imgLabel = if (thumbnails.isEmpty()) {
                                stringResource(R.string.editor_tool_images)
                            } else {
                                "${stringResource(R.string.editor_tool_images)} (${thumbnails.size})"
                            }
                            ToolbarChip(
                                label = imgLabel,
                                icon = Icons.Filled.Image,
                                onClick = { showImagesMenu = true },
                                modifier = Modifier.testTag("editor_images_menu_button")
                            )
                            DropdownMenu(
                                expanded = showImagesMenu,
                                onDismissRequest = { showImagesMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_insert_cursor)) },
                                    leadingIcon = { Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null) },
                                    onClick = {
                                        showImagesMenu = false
                                        onInsertCursorImage()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_load_multiple)) },
                                    leadingIcon = { Icon(Icons.Filled.Collections, contentDescription = null) },
                                    onClick = {
                                        showImagesMenu = false
                                        onLoadMultipleImages()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("${stringResource(R.string.label_loaded_images)} (${thumbnails.size})") },
                                    leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                                    onClick = {
                                        showImagesMenu = false
                                        showImagesDialog = true
                                    }
                                )
                            }
                        }

                        // Quick Markers A/B dropdown
                        Box {
                            val markerLabel = when {
                                chapter.markerA != null && chapter.markerB != null ->
                                    "A:${chapter.markerA} B:${chapter.markerB}"
                                chapter.markerA != null -> "A:${chapter.markerA}"
                                chapter.markerB != null -> "B:${chapter.markerB}"
                                else -> stringResource(R.string.editor_tool_markers)
                            }
                            ToolbarChip(
                                label = markerLabel,
                                icon = Icons.Filled.Bookmark,
                                highlighted = chapter.markerA != null || chapter.markerB != null,
                                onClick = { showMarkersMenu = true },
                                modifier = Modifier.testTag("editor_markers_menu_button")
                            )
                            DropdownMenu(
                                expanded = showMarkersMenu,
                                onDismissRequest = { showMarkersMenu = false }
                            ) {
                                val aPos = chapter.markerA?.let { "Pos $it" } ?: "Sin definir"
                                val bPos = chapter.markerB?.let { "Pos $it" } ?: "Sin definir"
                                DropdownMenuItem(
                                    text = { Text("${stringResource(R.string.action_mark_a)} ($aPos)") },
                                    leadingIcon = { Icon(Icons.Filled.Place, contentDescription = null) },
                                    onClick = {
                                        showMarkersMenu = false
                                        onMarkA()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("${stringResource(R.string.action_mark_b)} ($bPos)") },
                                    leadingIcon = { Icon(Icons.Filled.Place, contentDescription = null) },
                                    onClick = {
                                        showMarkersMenu = false
                                        onMarkB()
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_copy_ab)) },
                                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        showMarkersMenu = false
                                        onCopyAB()
                                    }
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = BookPalette.SubtleBorder)
                }
            }

            // Spacious, distraction-free writing canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    if (chapter.textValue.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.hint_chapter_editor),
                            style = TextStyle(
                                fontFamily = PlusJakartaSansFamily,
                                fontSize = editorFontSp.sp,
                                lineHeight = (editorFontSp * 1.48f).roundToInt().sp,
                                color = BookPalette.SubtleInk
                            )
                        )
                    }
                    BasicTextField(
                        value = chapter.textValue,
                        onValueChange = onTextChange,
                        visualTransformation = visualTransformation,
                        textStyle = TextStyle(
                            fontFamily = PlusJakartaSansFamily,
                            fontSize = editorFontSp.sp,
                            lineHeight = (editorFontSp * 1.48f).roundToInt().sp,
                            color = BookPalette.InkPrimary
                        ),
                        cursorBrush = SolidColor(BookPalette.HeaderNavy),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("fullscreen_chapter_editor")
                    )
                }
            }
        }
    }

    if (showImagesDialog) {
        ChapterImagesDialog(
            thumbnails = thumbnails,
            onInsertCursorImage = onInsertCursorImage,
            onLoadMultipleImages = onLoadMultipleImages,
            onInsertExistingKey = onInsertExistingImageKey,
            onDismiss = { showImagesDialog = false }
        )
    }
}

@Composable
private fun ToolbarChip(
    label: String,
    icon: ImageVector,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (highlighted) BookPalette.AccentIndigoSoft else BookPalette.CardSurface,
        border = BorderStroke(
            1.dp,
            if (highlighted) BookPalette.AccentIndigo.copy(alpha = 0.35f) else BookPalette.SubtleBorder
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) BookPalette.AccentIndigoText else BookPalette.SlateText,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlighted) BookPalette.AccentIndigoText else BookPalette.SlateText,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ToolbarIconPill(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .size(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = BookPalette.CardSurface,
        border = BorderStroke(1.dp, BookPalette.SubtleBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = BookPalette.SlateText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
