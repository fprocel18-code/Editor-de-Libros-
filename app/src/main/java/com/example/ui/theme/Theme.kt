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
    val Background = Color(0xFFF3F4F6)
    val CardSurface = Color(0xFFFFFFFF)
    val HeaderNavy = Color(0xFF1E3A8A)
    val AccentPurple = Color(0xFF8B5CF6)
    val AccentPurpleSoft = Color(0xFFF3E8FF)
    val AccentPurpleText = Color(0xFF6B21A8)
    val AccentBlue = Color(0xFF3B82F6)
    val AccentBlueSoft = Color(0xFFDBEAFE)
    val AccentBlueText = Color(0xFF1D4ED8)
    val AccentYellow = Color(0xFFEAB308)
    val AccentYellowBg = Color(0xFFFEFCE8)
    val AccentYellowBorder = Color(0xFFFEF08A)
    val AccentYellowText = Color(0xFFCA8A04)
    val AccentOrange = Color(0xFFF97316)
    val AccentOrangeSoft = Color(0xFFFFEDD5)
    val AccentOrangeText = Color(0xFF9A3412)
    val AccentIndigo = Color(0xFF6366F1)
    val AccentIndigoSoft = Color(0xFFEEF2FF)
    val AccentIndigoText = Color(0xFF3730A3)
    val AccentGreen = Color(0xFF22C55E)
    val AccentGreenSoft = Color(0xFFDCFCE7)
    val AccentGreenText = Color(0xFF166534)
    val AccentEmeraldSoft = Color(0xFFD1FAE5)
    val AccentEmeraldText = Color(0xFF065F46)
    val ExportRed = Color(0xFFDC2626)
    val ExportBlue = Color(0xFF2563EB)
    val ExportGreen = Color(0xFF16A34A)
    val SubtleBorder = Color(0xFFE5E7EB)
    val MutedText = Color(0xFF4B5563)
    val SlateText = Color(0xFF1F2937)
}

private val LightColors = lightColorScheme(
    primary = BookPalette.HeaderNavy,
    onPrimary = Color.White,
    primaryContainer = BookPalette.AccentBlueSoft,
    onPrimaryContainer = BookPalette.HeaderNavy,
    secondary = BookPalette.AccentIndigo,
    onSecondary = Color.White,
    secondaryContainer = BookPalette.AccentIndigoSoft,
    onSecondaryContainer = BookPalette.AccentIndigoText,
    tertiary = BookPalette.AccentPurple,
    onTertiary = Color.White,
    background = BookPalette.Background,
    onBackground = BookPalette.SlateText,
    surface = BookPalette.CardSurface,
    onSurface = BookPalette.SlateText,
    surfaceVariant = Color(0xFFF9FAFB),
    onSurfaceVariant = BookPalette.MutedText,
    outline = BookPalette.SubtleBorder,
    error = BookPalette.ExportRed
)

val BookTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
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
        fontSize = 16.sp,
        lineHeight = 22.sp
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
        fontWeight = FontWeight.Bold,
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
