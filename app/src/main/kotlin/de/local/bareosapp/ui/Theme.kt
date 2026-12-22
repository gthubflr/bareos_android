package de.local.bareosapp.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFFDDB8FF), onPrimary = Color(0xFF42097A),
            primaryContainer = Color(0xFF5B2A93), onPrimaryContainer = Color(0xFFF1DBFF),
            secondary = Color(0xFFD2BFE6), onSecondary = Color(0xFF382A4A),
            secondaryContainer = Color(0xFF4F4061), onSecondaryContainer = Color(0xFFEEDCFF),
            tertiary = Color(0xFFF0B6D8), onTertiary = Color(0xFF4A1D3A),
            background = Color(0xFF151218), surface = Color(0xFF151218),
            surfaceVariant = Color(0xFF4A444F), onSurfaceVariant = Color(0xFFCDC3D1),
            surfaceContainer = Color(0xFF211E25), surfaceContainerHigh = Color(0xFF2C292F),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF7B1FA2), onPrimary = Color.White,
            primaryContainer = Color(0xFFF1DBFF), onPrimaryContainer = Color(0xFF2E0052),
            secondary = Color(0xFF6E5A80), onSecondary = Color.White,
            secondaryContainer = Color(0xFFF1DBFF), onSecondaryContainer = Color(0xFF271538),
            tertiary = Color(0xFF8E3F73), onTertiary = Color.White,
            background = Color(0xFFFFFBFF), surface = Color(0xFFFFFBFF),
            surfaceVariant = Color(0xFFEBDFEF), onSurfaceVariant = Color(0xFF4B4450),
            surfaceContainer = Color(0xFFF6EDF9), surfaceContainerHigh = Color(0xFFF0E7F3),
        )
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
