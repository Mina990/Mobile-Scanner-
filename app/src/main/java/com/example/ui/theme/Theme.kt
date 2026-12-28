package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
  primary = SlateTeal40,
  onPrimary = Color.White,
  primaryContainer = SlateTealContainerLight,
  onPrimaryContainer = OnSlateTealContainerLight,
  secondary = Amber40,
  onSecondary = Color.White,
  secondaryContainer = AmberContainerLight,
  onSecondaryContainer = OnAmberContainerLight,
  tertiary = StatusSuccess,
  onTertiary = Color.White,
  tertiaryContainer = StatusSuccessContainer,
  onTertiaryContainer = Color(0xFF0A3321),
  background = ArchivalPaper,
  onBackground = InkPrimary,
  surface = VellumWhite,
  onSurface = InkPrimary,
  surfaceVariant = PaperContainer,
  onSurfaceVariant = InkSecondary,
  surfaceContainerLowest = VellumWhite,
  surfaceContainerLow = Color(0xFFFBF9F5),
  surfaceContainer = PaperContainer,
  surfaceContainerHigh = PaperContainerHigh,
  outline = OutlineStone,
  outlineVariant = OutlineStoneVariant,
  error = StatusError,
  onError = Color.White,
  errorContainer = StatusErrorContainer,
  onErrorContainer = Color(0xFF410002),
)

private val DarkColorScheme = darkColorScheme(
  primary = Seafoam80,
  onPrimary = OnSeafoamDark,
  primaryContainer = SlateTealContainerDark,
  onPrimaryContainer = OnSlateTealContainerDark,
  secondary = Amber80,
  onSecondary = OnAmberDark,
  secondaryContainer = AmberContainerDark,
  onSecondaryContainer = OnAmberContainerDark,
  tertiary = Color(0xFF7FD9B0),
  onTertiary = Color(0xFF003824),
  tertiaryContainer = Color(0xFF134D36),
  onTertiaryContainer = Color(0xFFCFF6E4),
  background = DraftingCharcoal,
  onBackground = ChalkText,
  surface = DarkSurface,
  onSurface = ChalkText,
  surfaceVariant = DarkContainer,
  onSurfaceVariant = MutedChalk,
  surfaceContainerLowest = DraftingCharcoal,
  surfaceContainerLow = Color(0xFF131B1B),
  surfaceContainer = DarkContainer,
  surfaceContainerHigh = DarkContainerHigh,
  outline = DarkOutline,
  outlineVariant = Color(0xFF283535),
  error = StatusErrorDark,
  onError = Color(0xFF561313),
  errorContainer = StatusErrorContainerDark,
  onErrorContainer = Color(0xFFFAD8D7),
)

val ClearScanShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ClearScanTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = ClearScanTypography,
    shapes = ClearScanShapes,
    content = content,
  )
}
