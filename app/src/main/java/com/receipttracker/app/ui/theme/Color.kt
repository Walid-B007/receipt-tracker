package com.receipttracker.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Every surface role is set on purpose: any role left out falls back to Material's lavender default.
internal val LightColors = lightColorScheme(
    primary = Color(0xFF0F766E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEFEA),
    onPrimaryContainer = Color(0xFF0B3F3B),
    inversePrimary = Color(0xFF6FD8CB),
    secondary = Color(0xFF3F635E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFE6E1),
    onSecondaryContainer = Color(0xFF12312D),
    tertiary = Color(0xFF8A5300),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCE9C4),
    onTertiaryContainer = Color(0xFF4A2B00),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFBE3E0),
    onErrorContainer = Color(0xFF5E1410),
    background = Color(0xFFF4F7F6),
    onBackground = Color(0xFF14201E),
    surface = Color(0xFFF4F7F6),
    onSurface = Color(0xFF14201E),
    surfaceVariant = Color(0xFFE3E9E7),
    onSurfaceVariant = Color(0xFF4B5A57),
    surfaceTint = Color(0xFF0F766E),
    inverseSurface = Color(0xFF26312F),
    inverseOnSurface = Color(0xFFEDF2F0),
    outline = Color(0xFF7A8A86),
    outlineVariant = Color(0xFFD3DCD9),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD9E0DE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFCFB),
    surfaceContainer = Color(0xFFEBF0EE),
    surfaceContainerHigh = Color(0xFFF7FAF9),
    surfaceContainerHighest = Color(0xFFDFE6E4)
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF6FD8CB),
    onPrimary = Color(0xFF00332E),
    primaryContainer = Color(0xFF12504A),
    onPrimaryContainer = Color(0xFFC6F3EC),
    inversePrimary = Color(0xFF0F766E),
    secondary = Color(0xFFB0CCC6),
    onSecondary = Color(0xFF1B3531),
    secondaryContainer = Color(0xFF2B4641),
    onSecondaryContainer = Color(0xFFCCE8E2),
    tertiary = Color(0xFFF0C076),
    onTertiary = Color(0xFF442B00),
    tertiaryContainer = Color(0xFF523A10),
    onTertiaryContainer = Color(0xFFFFE6BF),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF5C1F1B),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF0E1514),
    onBackground = Color(0xFFE4EAE8),
    surface = Color(0xFF0E1514),
    onSurface = Color(0xFFE4EAE8),
    surfaceVariant = Color(0xFF2B3634),
    onSurfaceVariant = Color(0xFFA9B7B3),
    surfaceTint = Color(0xFF6FD8CB),
    inverseSurface = Color(0xFFE4EAE8),
    inverseOnSurface = Color(0xFF26312F),
    outline = Color(0xFF7C8B87),
    outlineVariant = Color(0xFF34413E),
    surfaceBright = Color(0xFF343F3D),
    surfaceDim = Color(0xFF0E1514),
    surfaceContainerLowest = Color(0xFF0A100F),
    surfaceContainerLow = Color(0xFF141C1A),
    surfaceContainer = Color(0xFF18211F),
    surfaceContainerHigh = Color(0xFF212B29),
    surfaceContainerHighest = Color(0xFF2B3634)
)

/** Colours Material has no role for. Read through `MaterialTheme.appColors`. */
@Immutable
data class AppColors(
    val isDark: Boolean,
    val card: Color,
    /** The gradient behind every screen, from the top left to the bottom right. */
    val backdrop: List<Color>,
    /** The gradient of a [com.receipttracker.app.ui.components.HeroCard]. White text on it stays readable at both ends. */
    val hero: List<Color>,
    /** Transparent in dark mode, where a shadow would not show. */
    val shadow: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color
)

internal val LightAppColors = AppColors(
    isDark = false,
    card = Color(0xFFFFFFFF),
    backdrop = listOf(Color(0xFFFDF8EE), Color(0xFFEFF6F3), Color(0xFFDDEFEB)),
    hero = listOf(Color(0xFF0A4A45), Color(0xFF0F766E)),
    shadow = Color(0xFF0B3F3B),
    success = Color(0xFF17603A),
    successContainer = Color(0xFFDDF3E4),
    warning = Color(0xFF7A4A00),
    warningContainer = Color(0xFFFCEFD2)
)

internal val DarkAppColors = AppColors(
    isDark = true,
    card = Color(0xFF18211F),
    backdrop = listOf(Color(0xFF14181A), Color(0xFF0F1716), Color(0xFF0C2320)),
    hero = listOf(Color(0xFF0D3733), Color(0xFF12574F)),
    shadow = Color.Transparent,
    success = Color(0xFF8FDBAB),
    successContainer = Color(0xFF153826),
    warning = Color(0xFFF3C67F),
    warningContainer = Color(0xFF40300F)
)

/** For everything on a hero card, which is dark in both modes. */
internal val HeroColors = DarkColors.copy(
    primary = Color(0xFFA9F0E4),
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFD3E9E5),
    surfaceVariant = Color(0x38FFFFFF),
    outlineVariant = Color(0x33FFFFFF),
    error = Color(0xFFFFC9C2)
)
