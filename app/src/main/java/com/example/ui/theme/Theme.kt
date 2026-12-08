package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val PlusJakartaSansFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal)
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal)
)

object BookPalette {
    val Background = Color(0xFFF8F9FB)
    val CardSurface = Color(0xFFFFFFFF)
    val TonalSurface = Color(0xFFF1F5F9)
    val EditorSurface = Color(0xFFFCFCFD)

    val InkPrimary = Color(0xFF0F172A)
    val HeaderNavy = Color(0xFF1E3A8A)
    val SlateText = Color(0xFF1E293B)
    val MutedText = Color(0xFF64748B)
    val SubtleInk = Color(0xFF94A3B8)
    val SubtleBorder = Color(0xFFE2E8F0)

    val AccentBlue = Color(0xFF1D4ED8)
    val AccentBlueSoft = Color(0xFFEFF6FF)
    val AccentBlueText = Color(0xFF1E40AF)

    val AccentIndigo = Color(0xFF4338CA)
    val AccentIndigoSoft = Color(0xFFEEF2FF)
    val AccentIndigoText = Color(0xFF3730A3)

    val AccentEmeraldSoft = Color(0xFFECFDF5)
    val AccentEmeraldText = Color(0xFF065F46)

    val AccentAmberSoft = Color(0xFFFFFBEB)
    val AccentAmberText = Color(0xFF92400E)

    val ExportRed = Color(0xFFDC2626)
    val ExportRedSoft = Color(0xFFFEF2F2)
    val ExportBlue = Color(0xFF2563EB)
    val ExportGreen = Color(0xFF15803D)
}

private val LightColors = lightColorScheme(
    primary = BookPalette.InkPrimary,
    onPrimary = Color.White,
    primaryContainer = BookPalette.AccentBlueSoft,
    onPrimaryContainer = BookPalette.AccentBlueText,
    secondary = BookPalette.HeaderNavy,
    onSecondary = Color.White,
    secondaryContainer = BookPalette.TonalSurface,
    onSecondaryContainer = BookPalette.SlateText,
    tertiary = BookPalette.AccentIndigo,
    onTertiary = Color.White,
    background = BookPalette.Background,
    onBackground = BookPalette.InkPrimary,
    surface = BookPalette.CardSurface,
    onSurface = BookPalette.InkPrimary,
    surfaceVariant = BookPalette.TonalSurface,
    onSurfaceVariant = BookPalette.MutedText,
    outline = BookPalette.SubtleBorder,
    error = BookPalette.ExportRed
)

val BookTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )
)

@Composable
fun GeneradorLibrosTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = BookTypography,
        content = content
    )
}
