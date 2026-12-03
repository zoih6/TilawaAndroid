package com.tilawa.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.tilawa.android.data.ReadingTheme

private val PaperLightScheme = lightColorScheme(
    primary = MushafGreen,
    onPrimary = Color.White,
    primaryContainer = MushafGreenSoft,
    onPrimaryContainer = MushafGreenDark,
    secondary = MushafGold,
    onSecondary = Color.White,
    secondaryContainer = MushafGoldSoft,
    onSecondaryContainer = MushafGoldText,
    background = MushafPaperBg,
    onBackground = MushafInkPrimary,
    surface = MushafPaperSurface,
    onSurface = MushafInkPrimary,
    surfaceVariant = MushafPaperSurfaceVariant,
    onSurfaceVariant = MushafInkSecondary,
    outline = MushafPaperOutline,
    error = MistakeWrong,
    errorContainer = MistakeWrongBg
)

private val SepiaLightScheme = lightColorScheme(
    primary = MushafGreen,
    onPrimary = Color.White,
    primaryContainer = SepiaSurfaceVariant,
    onPrimaryContainer = MushafGreenDark,
    secondary = MushafGold,
    onSecondary = Color.White,
    secondaryContainer = MushafGoldSoft,
    onSecondaryContainer = MushafGoldText,
    background = SepiaBg,
    onBackground = SepiaInkPrimary,
    surface = SepiaSurface,
    onSurface = SepiaInkPrimary,
    surfaceVariant = SepiaSurfaceVariant,
    onSurfaceVariant = SepiaInkSecondary,
    outline = SepiaOutline,
    error = MistakeWrong,
    errorContainer = MistakeWrongBg
)

private val EmeraldDarkScheme = darkColorScheme(
    primary = NightGreen,
    onPrimary = NightBg,
    primaryContainer = NightGreenSoft,
    onPrimaryContainer = NightInkPrimary,
    secondary = MushafGold,
    onSecondary = NightBg,
    secondaryContainer = Color(0xFF3A2D11),
    onSecondaryContainer = Color(0xFFF7D788),
    background = NightBg,
    onBackground = NightInkPrimary,
    surface = NightSurface,
    onSurface = NightInkPrimary,
    surfaceVariant = NightSurfaceVariant,
    onSurfaceVariant = NightInkSecondary,
    outline = NightOutline,
    error = Color(0xFFF28B82),
    errorContainer = Color(0xFF471B18)
)

@Composable
fun TilawaTheme(
    readingTheme: ReadingTheme = ReadingTheme.PAPER_LIGHT,
    content: @Composable () -> Unit
) {
    val scheme = when (readingTheme) {
        ReadingTheme.PAPER_LIGHT -> PaperLightScheme
        ReadingTheme.MUSHAF_SEPIA -> SepiaLightScheme
        ReadingTheme.EMERALD_DARK -> EmeraldDarkScheme
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = scheme,
            typography = TilawaTypography,
            content = content
        )
    }
}
