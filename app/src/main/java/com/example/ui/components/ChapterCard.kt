package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chapter_card_${chapterIndex + 1}"),
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFF9FAFB),
        border = BorderStroke(1.dp, BookPalette.SubtleBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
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
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onFullscreenClick,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color(0xFFE5E7EB),
                            contentColor = BookPalette.SlateText
                        ),
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("fullscreen_chapter_${chapterIndex + 1}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Fullscreen,
                            contentDescription = stringResource(R.string.cd_fullscreen)
                        )
                    }
                    IconButton(
                        onClick = onAddAfterClick,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = BookPalette.AccentBlueSoft,
                            contentColor = BookPalette.AccentBlueText
                        ),
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("add_after_chapter_${chapterIndex + 1}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(R.string.cd_add_chapter_after)
                        )
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color(0xFFFEE2E2),
                            contentColor = BookPalette.ExportRed
                        ),
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("delete_chapter_${chapterIndex + 1}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.cd_delete_chapter)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onInsertCursorImage,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = BookPalette.AccentEmeraldSoft,
                        contentColor = BookPalette.AccentEmeraldText
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("insert_cursor_image_${chapterIndex + 1}")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.action_insert_cursor),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onLoadMultipleImages,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = BookPalette.AccentIndigoSoft,
                        contentColor = BookPalette.AccentIndigoText
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("load_multiple_images_${chapterIndex + 1}")
                ) {
                    Icon(Icons.Filled.Collections, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.action_load_multiple),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
            LightweightChapterTextBox(
                value = chapter.textValue,
                onValueChange = onTextChange,
                placeholder = stringResource(R.string.hint_chapter_editor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .testTag("chapter_editor_${chapterIndex + 1}")
            )
        }
    }
}

@Composable
private fun LightweightChapterTextBox(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val editorScrollState = rememberScrollState()
    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(8.dp))
            .border(1.dp, Color(0xFFD1D5DB), RoundedCornerShape(8.dp))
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
            FilledTonalButton(
                onClick = onMarkA,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color(0xFFC7D2FE),
                    contentColor = BookPalette.AccentIndigoText
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.action_mark_a), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            FilledTonalButton(
                onClick = onMarkB,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color(0xFFC7D2FE),
                    contentColor = BookPalette.AccentIndigoText
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.action_mark_b), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            FilledTonalButton(
                onClick = onCopyAB,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = BookPalette.AccentGreenSoft,
                    contentColor = BookPalette.AccentGreenText
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.action_copy_ab), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onInsertCursorImage,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = BookPalette.AccentEmeraldSoft,
                            contentColor = BookPalette.AccentEmeraldText
                        )
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_insert_cursor), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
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
