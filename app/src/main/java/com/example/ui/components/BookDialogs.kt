package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ExportFormat
import com.example.model.ExportResult
import com.example.model.SaveStatus
import com.example.ui.theme.BookPalette
import com.example.util.rememberDataUriImageBitmap

@Composable
fun SaveStatusPill(
    status: SaveStatus,
    modifier: Modifier = Modifier
) {
    val (label, bgColor, textColor) = when (status) {
        SaveStatus.SAVED -> Triple(
            stringResource(R.string.save_status_saved),
            BookPalette.AccentEmeraldSoft,
            BookPalette.AccentEmeraldText
        )
        SaveStatus.SAVING -> Triple(
            stringResource(R.string.save_status_saving),
            BookPalette.AccentBlueSoft,
            BookPalette.AccentBlueText
        )
        SaveStatus.UNSAVED -> Triple(
            stringResource(R.string.save_status_unsaved),
            BookPalette.AccentAmberSoft,
            BookPalette.AccentAmberText
        )
        SaveStatus.DRAFT_ONLY -> Triple(
            stringResource(R.string.save_status_draft),
            BookPalette.TonalSurface,
            BookPalette.MutedText
        )
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (status == SaveStatus.SAVED) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
fun TextPromptDialog(
    title: String,
    label: String,
    initialValue: String,
    confirmText: String,
    allowEmpty: Boolean = false,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dialog_text_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text.trim()) },
                enabled = allowEmpty || text.trim().isNotEmpty(),
                modifier = Modifier.testTag("dialog_confirm_button")
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun ConfirmDeleteDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text(stringResource(R.string.action_delete), color = BookPalette.ExportRed, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun ExportBookDialog(
    exportingFormat: ExportFormat?,
    onSelectFormat: (ExportFormat) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (exportingFormat == null) onDismiss() },
        title = { Text(stringResource(R.string.export_choose_format), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExportFormatOptionRow(
                    format = ExportFormat.PDF,
                    subtitle = "Documento maquetado listo para imprimir o leer",
                    icon = Icons.Filled.PictureAsPdf,
                    accentColor = BookPalette.ExportRed,
                    isExporting = exportingFormat == ExportFormat.PDF,
                    enabled = exportingFormat == null,
                    onClick = { onSelectFormat(ExportFormat.PDF) },
                    modifier = Modifier.testTag("export_pdf_button")
                )
                ExportFormatOptionRow(
                    format = ExportFormat.DOCX,
                    subtitle = "Editable en Microsoft Word y Google Docs",
                    icon = Icons.Filled.Description,
                    accentColor = BookPalette.ExportBlue,
                    isExporting = exportingFormat == ExportFormat.DOCX,
                    enabled = exportingFormat == null,
                    onClick = { onSelectFormat(ExportFormat.DOCX) },
                    modifier = Modifier.testTag("export_docx_button")
                )
                ExportFormatOptionRow(
                    format = ExportFormat.EPUB,
                    subtitle = "Libro electrónico compatible con lectores eBook",
                    icon = Icons.Filled.AutoStories,
                    accentColor = BookPalette.ExportGreen,
                    isExporting = exportingFormat == ExportFormat.EPUB,
                    enabled = exportingFormat == null,
                    onClick = { onSelectFormat(ExportFormat.EPUB) },
                    modifier = Modifier.testTag("export_epub_button")
                )
            }
        },
        confirmButton = {
            if (exportingFormat == null) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun ExportFormatOptionRow(
    format: ExportFormat,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    isExporting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = BookPalette.CardSurface,
        border = BorderStroke(1.dp, BookPalette.SubtleBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(accentColor.copy(alpha = 0.1f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (isExporting) {
                    CircularProgressIndicator(
                        color = accentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isExporting) stringResource(R.string.msg_processing) else format.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = BookPalette.InkPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPalette.MutedText
                )
            }
        }
    }
}

@Composable
fun ExportReadyDialog(
    result: ExportResult,
    onSaveDevice: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_ready_title)) },
        text = { Text("${result.fileName} (${result.format.label})") },
        confirmButton = {
            Button(onClick = onSaveDevice) {
                Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_save_device))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_share_file))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
fun BookToolsDialog(
    findText: String,
    replaceText: String,
    matchCase: Boolean,
    batchCountText: String,
    showBatchSection: Boolean,
    onFindTextChange: (String) -> Unit,
    onReplaceTextChange: (String) -> Unit,
    onMatchCaseChange: (Boolean) -> Unit,
    onReplaceAllClick: () -> Unit,
    onCleanVisualJunkClick: () -> Unit,
    onBatchCountChange: (String) -> Unit,
    onAddBatchClick: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_book_settings), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.section_find_replace_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = BookPalette.InkPrimary
                )
                OutlinedTextField(
                    value = findText,
                    onValueChange = onFindTextChange,
                    label = { Text(stringResource(R.string.label_find_text)) },
                    placeholder = { Text(stringResource(R.string.hint_find_text)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("find_text_input")
                )
                OutlinedTextField(
                    value = replaceText,
                    onValueChange = onReplaceTextChange,
                    label = { Text(stringResource(R.string.label_replace_text)) },
                    placeholder = { Text(stringResource(R.string.hint_replace_text)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("replace_text_input")
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onMatchCaseChange(!matchCase) }
                ) {
                    Checkbox(checked = matchCase, onCheckedChange = onMatchCaseChange)
                    Text(stringResource(R.string.label_match_case), style = MaterialTheme.typography.bodyMedium)
                }
                Button(
                    onClick = onReplaceAllClick,
                    colors = ButtonDefaults.buttonColors(containerColor = BookPalette.HeaderNavy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("replace_all_button")
                ) {
                    Icon(Icons.Filled.FindReplace, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_replace_all))
                }

                HorizontalDivider(color = BookPalette.SubtleBorder)

                Text(
                    text = stringResource(R.string.section_clean_visual_junk_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = BookPalette.InkPrimary
                )
                Text(
                    text = stringResource(R.string.label_clean_visual_junk_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPalette.MutedText
                )
                OutlinedButton(
                    onClick = {
                        onCleanVisualJunkClick()
                        onDismiss()
                    },
                    border = BorderStroke(1.dp, BookPalette.ExportRed.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BookPalette.ExportRed),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("clean_visual_junk_button")
                ) {
                    Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_clean_visual_junk))
                }

                if (showBatchSection) {
                    HorizontalDivider(color = BookPalette.SubtleBorder)
                    Text(
                        text = stringResource(R.string.action_add_batch),
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPalette.InkPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = batchCountText,
                            onValueChange = onBatchCountChange,
                            label = { Text(stringResource(R.string.label_batch_count)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .width(100.dp)
                                .testTag("batch_count_input")
                        )
                        OutlinedButton(
                            onClick = {
                                onAddBatchClick()
                                onDismiss()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("add_batch_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_add_batch))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_confirm))
            }
        }
    )
}

@Composable
fun ChapterImagesDialog(
    thumbnails: List<Pair<String, String>>,
    onInsertCursorImage: () -> Unit,
    onLoadMultipleImages: () -> Unit,
    onInsertExistingKey: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.label_loaded_images), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onInsertCursorImage()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("En cursor", fontSize = 12.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onLoadMultipleImages()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Collections, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Múltiples", fontSize = 12.sp, maxLines = 1)
                    }
                }

                if (thumbnails.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                            .background(BookPalette.TonalSurface, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No hay imágenes cargadas en este capítulo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPalette.MutedText
                        )
                    }
                } else {
                    Text(
                        text = "Toca una imagen para insertar su etiqueta en el cursor:",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPalette.MutedText
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        items(thumbnails, key = { it.first }) { (key, dataUri) ->
                            val bmp = rememberDataUriImageBitmap(dataUri = dataUri, maxSizePx = 180)
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, BookPalette.SubtleBorder, RoundedCornerShape(8.dp))
                                    .clickable {
                                        onInsertExistingKey(key)
                                        onDismiss()
                                    }
                                    .padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = key,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .background(BookPalette.TonalSurface, RoundedCornerShape(6.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.Image, contentDescription = key, tint = BookPalette.SubtleInk)
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = key,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = BookPalette.SlateText
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
