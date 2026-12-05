package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ChapterState
import com.example.ui.theme.BookPalette
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.util.rememberDataUriImageBitmap

@Composable
fun ChapterCard(
    chapterIndex: Int,
    chapter: ChapterState,
    isEditing: Boolean,
    onActivateEdit: () -> Unit,
    onFinishEdit: () -> Unit,
    onTextChange: (TextFieldValue) -> Unit,
    onInsertCursorImage: () -> Unit,
    onLoadMultipleImages: () -> Unit,
    onInsertImageKeyTag: (String) -> Unit,
    onFullscreenClick: () -> Unit,
    onAddAfterClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onMarkA: () -> Unit,
    onMarkB: () -> Unit,
    onCopyAB: () -> Unit
) {
    val thumbnails = remember(chapter.images) { chapter.uniqueImageThumbnails }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFF9FAFB))
            .border(1.dp, BookPalette.SubtleBorder, RoundedCornerShape(10.dp))
            .padding(14.dp)
            .testTag("chapter_card_${chapterIndex + 1}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${stringResource(R.string.label_chapter_prefix)} ${chapterIndex + 1}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = BookPalette.SlateText
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (isEditing) {
                    ActionChipButton(
                        text = stringResource(R.string.action_done_editing),
                        icon = Icons.Filled.Check,
                        containerColor = BookPalette.AccentGreenSoft,
                        contentColor = BookPalette.AccentGreenText,
                        onClick = onFinishEdit,
                        minHeightDp = 36
                    )
                }
                SmallSquareActionIcon(
                    icon = Icons.Filled.Fullscreen,
                    contentDescription = stringResource(R.string.cd_fullscreen),
                    containerColor = Color(0xFFE5E7EB),
                    contentColor = BookPalette.SlateText,
                    onClick = onFullscreenClick,
                    modifier = Modifier.testTag("fullscreen_chapter_${chapterIndex + 1}")
                )
                SmallSquareActionIcon(
                    icon = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.cd_add_chapter_after),
                    containerColor = BookPalette.AccentBlueSoft,
                    contentColor = BookPalette.AccentBlueText,
                    onClick = onAddAfterClick,
                    modifier = Modifier.testTag("add_after_chapter_${chapterIndex + 1}")
                )
                SmallSquareActionIcon(
                    icon = Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.cd_delete_chapter),
                    containerColor = Color(0xFFFEE2E2),
                    contentColor = BookPalette.ExportRed,
                    onClick = onDeleteClick,
                    modifier = Modifier.testTag("delete_chapter_${chapterIndex + 1}")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionChipButton(
                text = stringResource(R.string.action_insert_cursor),
                icon = Icons.Filled.AddPhotoAlternate,
                containerColor = BookPalette.AccentEmeraldSoft,
                contentColor = BookPalette.AccentEmeraldText,
                onClick = onInsertCursorImage,
                minHeightDp = 42,
                modifier = Modifier
                    .weight(1f)
                    .testTag("insert_cursor_image_${chapterIndex + 1}")
            )
            ActionChipButton(
                text = stringResource(R.string.action_load_multiple),
                icon = Icons.Filled.Collections,
                containerColor = BookPalette.AccentIndigoSoft,
                contentColor = BookPalette.AccentIndigoText,
                onClick = onLoadMultipleImages,
                minHeightDp = 42,
                modifier = Modifier
                    .weight(1f)
                    .testTag("load_multiple_images_${chapterIndex + 1}")
            )
        }

        if (thumbnails.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            ChapterImagesStrip(
                thumbnails = thumbnails,
                onImageClick = onInsertImageKeyTag
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        QuickMarkersBar(
            markerA = chapter.markerA,
            markerB = chapter.markerB,
            onMarkA = onMarkA,
            onMarkB = onMarkB,
            onCopyAB = onCopyAB
        )

        Spacer(modifier = Modifier.height(10.dp))
        if (isEditing) {
            ActiveChapterEditorBox(
                value = chapter.textValue,
                onValueChange = onTextChange,
                placeholder = stringResource(R.string.hint_chapter_editor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .testTag("chapter_editor_${chapterIndex + 1}")
            )
        } else {
            InactiveChapterPreviewBox(
                text = chapter.textValue.text,
                placeholder = stringResource(R.string.hint_chapter_editor),
                onClick = onActivateEdit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .testTag("chapter_editor_${chapterIndex + 1}")
            )
        }
    }
}

@Composable
private fun SmallSquareActionIcon(
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun InactiveChapterPreviewBox(
    text: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewSlice = remember(text) {
        if (text.length > 700) text.substring(0, 700) else text
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFFD1D5DB), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        if (previewSlice.isEmpty()) {
            Text(
                text = placeholder,
                style = TextStyle(
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Color(0xFF9CA3AF)
                )
            )
        } else {
            Text(
                text = previewSlice,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = BookPalette.SlateText
                )
            )
        }
    }
}

@Composable
private fun ActiveChapterEditorBox(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val editorScrollState = rememberScrollState()
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(8.dp))
            .border(2.dp, BookPalette.AccentBlue, RoundedCornerShape(8.dp))
            .padding(12.dp)
    ) {
        if (value.text.isEmpty()) {
            Text(
                text = placeholder,
                style = TextStyle(
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Color(0xFF9CA3AF)
                )
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(
                fontFamily = JetBrainsMonoFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = BookPalette.SlateText
            ),
            cursorBrush = SolidColor(BookPalette.HeaderNavy),
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .verticalScroll(editorScrollState)
        )
    }
}

@Composable
private fun ChapterImagesStrip(
    thumbnails: List<Pair<String, String>>,
    onImageClick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(8.dp))
            .border(1.dp, Color(0xFFD1D5DB), RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        Text(
            text = stringResource(R.string.label_loaded_images),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = BookPalette.MutedText
        )
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = thumbnails,
                key = { (key, _) -> key }
            ) { (key, dataUri) ->
                val bmp = rememberDataUriImageBitmap(dataUri = dataUri, maxSizePx = 168)
                Column(
                    modifier = Modifier
                        .width(80.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, BookPalette.SubtleBorder, RoundedCornerShape(6.dp))
                        .background(Color(0xFFF9FAFB))
                        .clickable { onImageClick(key) }
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = key,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(Color(0xFFE5E7EB), RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Image,
                                contentDescription = key,
                                tint = Color(0xFF9CA3AF),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = key,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = BookPalette.MutedText
                    )
                }
            }
        }
    }
}

@Composable
fun QuickMarkersBar(
    markerA: Int?,
    markerB: Int?,
    onMarkA: () -> Unit,
    onMarkB: () -> Unit,
    onCopyAB: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BookPalette.AccentIndigoSoft, RoundedCornerShape(8.dp))
            .border(1.dp, Color(0xFFE0E7FF), RoundedCornerShape(8.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.label_quick_markers),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = BookPalette.AccentIndigoText
            )
            val aStatus = markerA?.let { "Pos $it" } ?: "[Vacío]"
            val bStatus = markerB?.let { "Pos $it" } ?: "[Vacío]"
            Text(
                text = "A: $aStatus | B: $bStatus",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = BookPalette.AccentIndigoText
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionChipButton(
                text = stringResource(R.string.action_mark_a),
                icon = Icons.Filled.Place,
                containerColor = Color(0xFFC7D2FE),
                contentColor = BookPalette.AccentIndigoText,
                onClick = onMarkA,
                minHeightDp = 36
            )
            ActionChipButton(
                text = stringResource(R.string.action_mark_b),
                icon = Icons.Filled.Place,
                containerColor = Color(0xFFC7D2FE),
                contentColor = BookPalette.AccentIndigoText,
                onClick = onMarkB,
                minHeightDp = 36
            )
            ActionChipButton(
                text = stringResource(R.string.action_copy_ab),
                icon = Icons.Filled.ContentCopy,
                containerColor = BookPalette.AccentGreenSoft,
                contentColor = BookPalette.AccentGreenText,
                onClick = onCopyAB,
                minHeightDp = 36
            )
        }
    }
}

@Composable
fun FullscreenChapterEditorScreen(
    chapterIndex: Int,
    chapter: ChapterState,
    onTextChange: (TextFieldValue) -> Unit,
    onInsertCursorImage: () -> Unit,
    onMarkA: () -> Unit,
    onMarkB: () -> Unit,
    onCopyAB: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        color = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${stringResource(R.string.label_chapter_prefix)} ${chapterIndex + 1}",
                    style = MaterialTheme.typography.titleLarge,
                    color = BookPalette.HeaderNavy,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ActionChipButton(
                        text = stringResource(R.string.action_insert_cursor),
                        icon = Icons.Filled.AddPhotoAlternate,
                        containerColor = BookPalette.AccentEmeraldSoft,
                        contentColor = BookPalette.AccentEmeraldText,
                        onClick = onInsertCursorImage,
                        minHeightDp = 40
                    )
                    IconButton(
                        onClick = onClose,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color(0xFFE5E7EB),
                            contentColor = BookPalette.SlateText
                        ),
                        modifier = Modifier.testTag("exit_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FullscreenExit,
                            contentDescription = stringResource(R.string.cd_exit_fullscreen)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            QuickMarkersBar(
                markerA = chapter.markerA,
                markerB = chapter.markerB,
                onMarkA = onMarkA,
                onMarkB = onMarkB,
                onCopyAB = onCopyAB
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = chapter.textValue,
                onValueChange = onTextChange,
                placeholder = { Text(stringResource(R.string.hint_chapter_editor)) },
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = BookPalette.SlateText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("fullscreen_chapter_editor")
            )
        }
    }
}
