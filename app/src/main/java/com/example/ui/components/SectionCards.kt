package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.PromptAutomationMode
import com.example.ui.theme.BookPalette
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.util.rememberDataUriImageBitmap
import kotlin.math.roundToInt

@Composable
fun AccentSectionCard(
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BookPalette.CardSurface)
            .border(1.dp, BookPalette.SubtleBorder, RoundedCornerShape(12.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(accentColor)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            content = content
        )
    }
}

@Composable
fun ActionChipButton(
    text: String,
    icon: ImageVector?,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeightDp: Int = 44
) {
    Row(
        modifier = modifier
            .heightIn(min = minHeightDp.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CompactTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    leadingIcon: ImageVector? = null,
    leadingTint: Color = BookPalette.HeaderNavy,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    borderColor: Color = Color(0xFFD1D5DB)
) {
    Column(modifier = modifier) {
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = BookPalette.SlateText,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(Color.White, RoundedCornerShape(8.dp))
                .border(1.dp, borderColor, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = leadingTint,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = TextStyle(
                            fontFamily = PlusJakartaSansFamily,
                            fontSize = 14.sp,
                            color = Color(0xFF9CA3AF)
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    keyboardOptions = keyboardOptions,
                    textStyle = TextStyle(
                        fontFamily = PlusJakartaSansFamily,
                        fontSize = 14.sp,
                        color = BookPalette.SlateText
                    ),
                    cursorBrush = SolidColor(BookPalette.HeaderNavy),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun ProjectManagementCard(
    bookTitle: String,
    onBookTitleChange: (String) -> Unit,
    onLoadProjectClick: () -> Unit,
    onSaveProjectClick: () -> Unit
) {
    AccentSectionCard(accentColor = BookPalette.AccentPurple) {
        Text(
            text = stringResource(R.string.section_project_title),
            style = MaterialTheme.typography.titleMedium,
            color = BookPalette.AccentPurpleText
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.section_project_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = BookPalette.MutedText
        )
        Spacer(modifier = Modifier.height(12.dp))
        CompactTextField(
            value = bookTitle,
            onValueChange = onBookTitleChange,
            placeholder = stringResource(R.string.hint_book_title),
            leadingIcon = Icons.AutoMirrored.Filled.MenuBook,
            leadingTint = BookPalette.AccentPurple,
            borderColor = Color(0xFFD8B4FE),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("book_title_input")
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            ActionChipButton(
                text = stringResource(R.string.action_load),
                icon = Icons.Filled.FolderOpen,
                containerColor = Color(0xFFE5E7EB),
                contentColor = BookPalette.SlateText,
                onClick = onLoadProjectClick,
                minHeightDp = 48,
                modifier = Modifier
                    .weight(1f)
                    .testTag("load_project_button")
            )
            ActionChipButton(
                text = stringResource(R.string.action_save),
                icon = Icons.Filled.Save,
                containerColor = BookPalette.AccentPurpleSoft,
                contentColor = BookPalette.AccentPurpleText,
                onClick = onSaveProjectClick,
                minHeightDp = 48,
                modifier = Modifier
                    .weight(1f)
                    .testTag("save_project_button")
            )
        }
    }
}

@Composable
fun CoverSectionCard(
    includeCover: Boolean,
    coverDataUri: String?,
    onIncludeCoverChange: (Boolean) -> Unit,
    onPickCoverClick: () -> Unit
) {
    val coverBitmap = if (includeCover && coverDataUri != null) {
        rememberDataUriImageBitmap(dataUri = coverDataUri, maxSizePx = 640)
    } else {
        null
    }

    AccentSectionCard(accentColor = BookPalette.AccentBlue) {
        Text(
            text = stringResource(R.string.section_cover_title),
            style = MaterialTheme.typography.titleLarge,
            color = BookPalette.SlateText
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onIncludeCoverChange(!includeCover) }
                .padding(vertical = 4.dp)
                .testTag("cover_checkbox_row")
        ) {
            Checkbox(
                checked = includeCover,
                onCheckedChange = onIncludeCoverChange,
                colors = CheckboxDefaults.colors(checkedColor = BookPalette.AccentBlue)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.label_include_cover),
                style = MaterialTheme.typography.bodyLarge
            )
        }

        AnimatedVisibility(visible = includeCover) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .background(Color(0xFFF9FAFB), RoundedCornerShape(10.dp))
                    .border(
                        BorderStroke(1.dp, Color(0xFFD1D5DB)),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ActionChipButton(
                    text = if (coverBitmap == null) {
                        stringResource(R.string.action_select_cover)
                    } else {
                        stringResource(R.string.action_change_cover)
                    },
                    icon = Icons.Filled.AddPhotoAlternate,
                    containerColor = BookPalette.AccentBlueSoft,
                    contentColor = BookPalette.AccentBlueText,
                    onClick = onPickCoverClick,
                    minHeightDp = 48,
                    modifier = Modifier.testTag("pick_cover_button")
                )

                if (coverBitmap != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = stringResource(R.string.cd_cover_preview),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, BookPalette.SubtleBorder, RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .padding(4.dp)
                    )
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                    Icon(
                        imageVector = Icons.Filled.Image,
                        contentDescription = null,
                        tint = Color(0xFF9CA3AF),
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun FontConfigCard(
    fontSizePt: Int,
    estimatedPages: Int,
    onFontSizeChange: (Int) -> Unit
) {
    AccentSectionCard(accentColor = BookPalette.AccentYellow) {
        Text(
            text = stringResource(R.string.section_font_title),
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.label_font_size),
                style = MaterialTheme.typography.bodyLarge,
                color = BookPalette.SlateText
            )
            Text(
                text = "$fontSizePt pt",
                style = MaterialTheme.typography.titleMedium,
                color = BookPalette.AccentBlueText,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = fontSizePt.toFloat(),
            onValueChange = { onFontSizeChange(it.roundToInt()) },
            valueRange = 8f..32f,
            steps = 23,
            colors = SliderDefaults.colors(
                thumbColor = BookPalette.AccentBlue,
                activeTrackColor = BookPalette.AccentBlue
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("font_size_slider")
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BookPalette.AccentYellowBg, RoundedCornerShape(10.dp))
                .border(1.dp, BookPalette.AccentYellowBorder, RoundedCornerShape(10.dp))
                .padding(vertical = 14.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.label_estimated_pages).uppercase(),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF854D0E),
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "~$estimatedPages",
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                color = BookPalette.AccentYellowText,
                modifier = Modifier.testTag("estimated_pages_text")
            )
        }
    }
}

@Composable
fun FindReplaceCard(
    findText: String,
    replaceText: String,
    matchCase: Boolean,
    onFindTextChange: (String) -> Unit,
    onReplaceTextChange: (String) -> Unit,
    onMatchCaseChange: (Boolean) -> Unit,
    onReplaceAllClick: () -> Unit
) {
    AccentSectionCard(accentColor = BookPalette.AccentOrange) {
        Text(
            text = stringResource(R.string.section_find_replace_title),
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.section_find_replace_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = BookPalette.MutedText
        )
        Spacer(modifier = Modifier.height(12.dp))
        CompactTextField(
            value = findText,
            onValueChange = onFindTextChange,
            label = stringResource(R.string.label_find_text),
            placeholder = stringResource(R.string.hint_find_text),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("find_text_input")
        )
        Spacer(modifier = Modifier.height(10.dp))
        CompactTextField(
            value = replaceText,
            onValueChange = onReplaceTextChange,
            label = stringResource(R.string.label_replace_text),
            placeholder = stringResource(R.string.hint_replace_text),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("replace_text_input")
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onMatchCaseChange(!matchCase) }
                .padding(vertical = 4.dp)
        ) {
            Checkbox(
                checked = matchCase,
                onCheckedChange = onMatchCaseChange,
                colors = CheckboxDefaults.colors(checkedColor = BookPalette.AccentOrange)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.label_match_case),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        ActionChipButton(
            text = stringResource(R.string.action_replace_all),
            icon = Icons.Filled.FindReplace,
            containerColor = BookPalette.AccentOrangeSoft,
            contentColor = BookPalette.AccentOrangeText,
            onClick = onReplaceAllClick,
            minHeightDp = 48,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("replace_all_button")
        )
    }
}

@Composable
fun PromptAutomationCard(
    promptMode: PromptAutomationMode,
    onToggleDeletePrompts: (Boolean) -> Unit,
    onToggleReplacePrompts: (Boolean) -> Unit
) {
    AccentSectionCard(accentColor = BookPalette.AccentIndigo) {
        Text(
            text = stringResource(R.string.section_prompts_title),
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onToggleDeletePrompts(promptMode != PromptAutomationMode.DELETE) }
                .padding(vertical = 4.dp)
                .testTag("delete_prompts_checkbox")
        ) {
            Checkbox(
                checked = promptMode == PromptAutomationMode.DELETE,
                onCheckedChange = onToggleDeletePrompts,
                colors = CheckboxDefaults.colors(checkedColor = BookPalette.AccentIndigo)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.label_delete_prompts),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onToggleReplacePrompts(promptMode != PromptAutomationMode.REPLACE) }
                .padding(vertical = 4.dp)
                .testTag("replace_prompts_checkbox")
        ) {
            Checkbox(
                checked = promptMode == PromptAutomationMode.REPLACE,
                onCheckedChange = onToggleReplacePrompts,
                colors = CheckboxDefaults.colors(checkedColor = BookPalette.AccentIndigo)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.label_replace_prompts),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
