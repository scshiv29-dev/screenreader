package com.readerh.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF3759C7), onPrimary = Color.White,
    primaryContainer = Color(0xFFE1E8FF), onPrimaryContainer = Color(0xFF142A6B),
    secondary = Color(0xFF53617D), secondaryContainer = Color(0xFFE5EAF4),
    surface = Color(0xFFF7F8FC), background = Color(0xFFF7F8FC),
    onSurface = Color(0xFF1A2234), onSurfaceVariant = Color(0xFF505B70),
    outline = Color(0xFF747E92), outlineVariant = Color(0xFFD9DFEB),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFB2C3FF), onPrimary = Color(0xFF183079),
    primaryContainer = Color(0xFF2A439D), onPrimaryContainer = Color(0xFFE1E8FF),
    secondary = Color(0xFFC0CAE0), secondaryContainer = Color(0xFF303B50),
    surface = Color(0xFF111722), background = Color(0xFF111722),
    onSurface = Color(0xFFE5EAF4), onSurfaceVariant = Color(0xFFB6C0D3),
    outline = Color(0xFF8C97AE), outlineVariant = Color(0xFF374256),
)

@Composable
fun ReaderTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
