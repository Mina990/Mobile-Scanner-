package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ClearScanDarkScheme = darkColorScheme(
  primary = OrangePrimary,
  onPrimary = Color.White,
  primaryContainer = OrangeContainerDark,
  onPrimaryContainer = OnOrangeContainerDark,
  secondary = TileBlue,
  onSecondary = Color.White,
  secondaryContainer = TileBlueBg,
  onSecondaryContainer = Color(0xFFBDE2FF),
  tertiary = TileEmerald,
  onTertiary = Color(0xFF002116),
  tertiaryContainer = TileEmeraldBg,
  onTertiaryContainer = Color(0xFFA8F2D6),
  background = ObsidianBg,
  onBackground = TextLight,
  surface = ObsidianSurface,
  onSurface = TextLight,
  surfaceVariant = ObsidianElevated,
  onSurfaceVariant = TextMuted,
  surfaceContainerLowest = ObsidianBg,
  surfaceContainerLow = ObsidianNav,
  surfaceContainer = ObsidianSurface,
  surfaceContainerHigh = ObsidianElevated,
  outline = ObsidianOutline,
  outlineVariant = ObsidianOutlineSoft,
  error = ErrorRed,
  onError = Color.White,
  errorContainer = ErrorBgDark,
  onErrorContainer = Color(0xFFFFD0D0),
)

private val ClearScanLightScheme = lightColorScheme(
  primary = Color(0xFFE66700),
  onPrimary = Color.White,
  primaryContainer = Color(0xFFFFE4CC),
  onPrimaryContainer = Color(0xFF4A1F00),
  secondary = Color(0xFF0F6EB8),
  onSecondary = Color.White,
  secondaryContainer = Color(0xFFD6EAFF),
  onSecondaryContainer = Color(0xFF002647),
  tertiary = Color(0xFF14875E),
  onTertiary = Color.White,
  tertiaryContainer = Color(0xFFCFF4E4),
  onTertiaryContainer = Color(0xFF063020),
  background = LightBg,
  onBackground = LightInk,
  surface = LightSurface,
  onSurface = LightInk,
  surfaceVariant = LightContainer,
  onSurfaceVariant = LightInkMuted,
  surfaceContainerLowest = LightSurface,
  surfaceContainerLow = Color(0xFFF8FAFC),
  surfaceContainer = LightContainer,
  surfaceContainerHigh = Color(0xFFE2E8F0),
  outline = LightOutline,
  outlineVariant = Color(0xFFE1E6ED),
  error = Color(0xFFB83232),
  onError = Color.White,
  errorContainer = Color(0xFFFDE0E0),
  onErrorContainer = Color(0xFF4A0A0A),
)

val ClearScanShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ClearScanTheme(
  darkTheme: Boolean = true,
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = if (darkTheme) ClearScanDarkScheme else ClearScanLightScheme,
    typography = ClearScanTypography,
    shapes = ClearScanShapes,
    content = content,
  )
}
