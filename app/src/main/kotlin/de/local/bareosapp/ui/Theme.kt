package de.local.bareosapp.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFF8FCBF5), secondary = Color(0xFF9FD0C7))
    } else {
        lightColorScheme(primary = Color(0xFF0F5C8E), secondary = Color(0xFF2E6F66))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

object StatusColors {
    val ok = Color(0xFF2E7D32)
    val warning = Color(0xFFB26A00)
    val failed = Color(0xFFC62828)
    val running = Color(0xFF1565C0)
    val canceled = Color(0xFF757575)
}
