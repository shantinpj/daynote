package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class DayNoteExtraColors(
    val borderSubtle: Color,
    val primaryContainerBorder: Color,
    val aiContainer: Color,
    val aiContainerBorder: Color,
    val aiOnContainer: Color,
    val aiAccent: Color,
    val highBg: Color,
    val highFg: Color,
    val highDot: Color,
    val mediumBg: Color,
    val mediumFg: Color,
    val mediumDot: Color,
    val lowBg: Color,
    val lowFg: Color,
    val lowDot: Color,
    val successAccent: Color,
    val isDark: Boolean
)

private val LightExtraColors = DayNoteExtraColors(
    borderSubtle = SlateBorderLight,
    primaryContainerBorder = IndigoContainerBorderLight,
    aiContainer = TealContainerLight,
    aiContainerBorder = TealContainerBorderLight,
    aiOnContainer = TealOnContainerLight,
    aiAccent = TealAccentLight,
    highBg = PriorityHighBgLight,
    highFg = PriorityHighFgLight,
    highDot = PriorityHighDotLight,
    mediumBg = PriorityMediumBgLight,
    mediumFg = PriorityMediumFgLight,
    mediumDot = PriorityMediumDotLight,
    lowBg = PriorityLowBgLight,
    lowFg = PriorityLowFgLight,
    lowDot = PriorityLowDotLight,
    successAccent = Color(0xFF059669),
    isDark = false
)

private val DarkExtraColors = DayNoteExtraColors(
    borderSubtle = SlateBorderDark,
    primaryContainerBorder = IndigoContainerBorderDark,
    aiContainer = TealContainerDark,
    aiContainerBorder = TealContainerBorderDark,
    aiOnContainer = TealOnContainerDark,
    aiAccent = TealAccentDark,
    highBg = PriorityHighBgDark,
    highFg = PriorityHighFgDark,
    highDot = PriorityHighDotDark,
    mediumBg = PriorityMediumBgDark,
    mediumFg = PriorityMediumFgDark,
    mediumDot = PriorityMediumDotDark,
    lowBg = PriorityLowBgDark,
    lowFg = PriorityLowFgDark,
    lowDot = PriorityLowDotDark,
    successAccent = Color(0xFF34D399),
    isDark = true
)

val LocalDayNoteColors = staticCompositionLocalOf { LightExtraColors }

private val LightColorScheme = lightColorScheme(
    primary = IndigoPrimaryLight,
    onPrimary = IndigoOnPrimaryLight,
    primaryContainer = IndigoContainerLight,
    onPrimaryContainer = IndigoOnContainerLight,
    secondary = TealAccentLight,
    onSecondary = Color.White,
    secondaryContainer = TealContainerLight,
    onSecondaryContainer = TealOnContainerLight,
    background = SlateBackgroundLight,
    onBackground = SlateInkLight,
    surface = SlateSurfaceLight,
    onSurface = SlateInkLight,
    surfaceVariant = SlateSurfaceSubtleLight,
    onSurfaceVariant = SlateMutedLight,
    outline = SlateBorderLight,
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEF2F2),
    onErrorContainer = Color(0xFF991B1B)
)

private val DarkColorScheme = darkColorScheme(
    primary = IndigoPrimaryDark,
    onPrimary = IndigoOnPrimaryDark,
    primaryContainer = IndigoContainerDark,
    onPrimaryContainer = IndigoOnContainerDark,
    secondary = TealAccentDark,
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = TealContainerDark,
    onSecondaryContainer = TealOnContainerDark,
    background = SlateBackgroundDark,
    onBackground = SlateInkDark,
    surface = SlateSurfaceDark,
    onSurface = SlateInkDark,
    surfaceVariant = SlateSurfaceSubtleDark,
    onSurfaceVariant = SlateMutedDark,
    outline = SlateBorderDark,
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF450A0A),
    onErrorContainer = Color(0xFFFECACA)
)

private val DayNoteShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun DayNoteTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extraColors = if (darkTheme) DarkExtraColors else LightExtraColors

    CompositionLocalProvider(LocalDayNoteColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DayNoteTypography,
            shapes = DayNoteShapes,
            content = content
        )
    }
}

object DayNoteThemeExtras {
    val colors: DayNoteExtraColors
        @Composable
        get() = LocalDayNoteColors.current
}
