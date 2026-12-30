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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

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
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = BiblitecaTypography,
    shapes = BiblitecaShapes,
    content = content,
  )
}
