package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Provides whether E-Ink display optimization mode is active across the entire Compose tree.
 * In E-Ink mode, UI chrome switches to crisp high-contrast monochrome and animations/effects
 * are disabled, while book covers and EPUB page content retain their original colors.
 */
val LocalEInkMode = staticCompositionLocalOf { false }

private val DarkColorScheme =
  darkColorScheme(
    primary = LiteraryTealPrimaryDark,
    onPrimary = OnLiteraryTealDark,
    primaryContainer = LiteraryTealContainerDark,
    onPrimaryContainer = OnLiteraryTealContainerDark,
    secondary = LiteraryTerracottaSecondaryDark,
    onSecondary = OnLiteraryTerracottaDark,
    secondaryContainer = LiteraryTerracottaContainerDark,
    onSecondaryContainer = OnLiteraryTerracottaContainerDark,
    tertiary = LiteraryGoldTertiaryDark,
    onTertiary = OnLiteraryGoldDark,
    tertiaryContainer = LiteraryGoldContainerDark,
    onTertiaryContainer = OnLiteraryGoldContainerDark,
    background = EspressoBackground,
    onBackground = OnEspressoBackground,
    surface = EspressoBackground,
    onSurface = OnEspressoBackground,
    surfaceVariant = SurfaceContainerHighDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = LiteraryTealPrimary,
    onPrimary = OnLiteraryTeal,
    primaryContainer = LiteraryTealContainer,
    onPrimaryContainer = OnLiteraryTealContainer,
    secondary = LiteraryTerracottaSecondary,
    onSecondary = OnLiteraryTerracotta,
    secondaryContainer = LiteraryTerracottaContainer,
    onSecondaryContainer = OnLiteraryTerracottaContainer,
    tertiary = LiteraryGoldTertiary,
    onTertiary = OnLiteraryGold,
    tertiaryContainer = LiteraryGoldContainer,
    onTertiaryContainer = OnLiteraryGoldContainer,
    background = ParchmentBackground,
    onBackground = OnParchmentBackground,
    surface = IvorySurface,
    onSurface = OnParchmentBackground,
    surfaceVariant = SurfaceContainerHighLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
  )

/** High-contrast pure monochrome palette tailored for E-Ink displays. */
val EInkColorScheme =
  lightColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE5E5E5),
    onPrimaryContainer = Color(0xFF000000),
    secondary = Color(0xFF1F1F1F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEBEBEB),
    onSecondaryContainer = Color(0xFF000000),
    tertiary = Color(0xFF000000),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEDEDED),
    onTertiaryContainer = Color(0xFF000000),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF262626),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF7F7F7),
    surfaceContainerHigh = Color(0xFFEEEEEE),
    surfaceContainerHighest = Color(0xFFE4E4E4),
    outline = Color(0xFF000000),
    outlineVariant = Color(0xFF1A1A1A),
    error = Color(0xFF000000),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFE5E5E5),
    onErrorContainer = Color(0xFF000000),
  )

val BiblitecaShapes =
  Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
  )

@Composable
fun BiblitecaTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = true,
  eInkMode: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      eInkMode -> EInkColorScheme
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  CompositionLocalProvider(LocalEInkMode provides eInkMode) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = BiblitecaTypography,
      shapes = BiblitecaShapes,
      content = content,
    )
  }
}
