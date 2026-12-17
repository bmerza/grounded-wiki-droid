package com.groundedwiki.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF1F6A4A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8EFE4),
    onPrimaryContainer = Color(0xFF0D3A28),
    secondary = Color(0xFF4E6358),
    background = Color(0xFFF7F8F6),
    surface = Color(0xFFF7F8F6),
    surfaceVariant = Color(0xFFE7ECE8),
    onSurface = Color(0xFF18201C),
    onSurfaceVariant = Color(0xFF42504A),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FD7B5),
    onPrimary = Color(0xFF003827),
    primaryContainer = Color(0xFF0F5138),
    onPrimaryContainer = Color(0xFFD8EFE4),
    secondary = Color(0xFFB5CCBF),
    background = Color(0xFF101412),
    surface = Color(0xFF101412),
    surfaceVariant = Color(0xFF2B3531),
    onSurface = Color(0xFFE1E4E0),
    onSurfaceVariant = Color(0xFFBEC9C2),
    error = Color(0xFFFFB4AB),
)

@Composable
fun GroundedWikiTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
