package com.homeread.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2B5B6C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD2E7EE),
    onPrimaryContainer = Color(0xFF0A2B36),
    secondary = Color(0xFF7B5E42),
    onSecondary = Color.White,
    background = Color(0xFFFAF8F4),
    onBackground = Color(0xFF1F2328),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F2328),
    surfaceVariant = Color(0xFFF0ECE3),
    onSurfaceVariant = Color(0xFF5A564E),
    outline = Color(0xFFDCD6C9)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7DB8CC),
    onPrimary = Color(0xFF092A35),
    primaryContainer = Color(0xFF1C4351),
    onPrimaryContainer = Color(0xFFD2E7EE),
    secondary = Color(0xFFD4B494),
    onSecondary = Color(0xFF392716),
    background = Color(0xFF141619),
    onBackground = Color(0xFFE6E8EC),
    surface = Color(0xFF1C1F24),
    onSurface = Color(0xFFE6E8EC),
    surfaceVariant = Color(0xFF272B32),
    onSurfaceVariant = Color(0xFFA7AEBA),
    outline = Color(0xFF3A3F49)
)

@Composable
fun HomeReadTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.2f MB", bytes / mb)
        bytes >= kb -> String.format("%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}
