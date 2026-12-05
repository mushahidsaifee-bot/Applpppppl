package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color

private val MasjidLightColorScheme =
  lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Ivory,
    primaryContainer = EmeraldRich,
    onPrimaryContainer = Ivory,
    secondary = WarmGold,
    onSecondary = ForestDark,
    secondaryContainer = Champagne,
    onSecondaryContainer = ForestDark,
    background = ForestDark,
    onBackground = Ivory,
    surface = Ivory,
    onSurface = Charcoal,
    surfaceVariant = Cream,
    onSurfaceVariant = Charcoal,
  )

private val MasjidDarkColorScheme =
  darkColorScheme(
    primary = WarmGold,
    onPrimary = ForestDark,
    primaryContainer = EmeraldDeep,
    onPrimaryContainer = Ivory,
    secondary = Champagne,
    onSecondary = ForestDark,
    background = ForestDark,
    onBackground = Ivory,
    surface = ForestDark,
    onSurface = Ivory,
    surfaceVariant = EmeraldDeep,
    onSurfaceVariant = Champagne,
  )

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) MasjidDarkColorScheme else MasjidLightColorScheme

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
