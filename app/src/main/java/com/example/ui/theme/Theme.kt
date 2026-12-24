package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val PyroDarkColorScheme =
  darkColorScheme(
    primary = SodiumGold,
    onPrimary = ObsidianBlack,
    secondary = StrontiumCrimson,
    onSecondary = IncandescentWhite,
    tertiary = CopperElectricBlue,
    background = ObsidianBlack,
    onBackground = IncandescentWhite,
    surface = ObsidianBlack,
    onSurface = IncandescentWhite,
  )

@Composable
fun PyroTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = PyroDarkColorScheme,
    typography = Typography,
    content = content,
  )
}
