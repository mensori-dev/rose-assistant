package com.rose.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val RoseBackgroundBrush: Brush = Brush.verticalGradient(
    listOf(
        Color(0xFF160F15),
        Color(0xFF0F0B10),
        Color(0xFF120C11),
    ),
)

private val RoseColorScheme = darkColorScheme(
    primary = Color(0xFFE86A8A),
    onPrimary = Color(0xFF2B0D16),
    primaryContainer = Color(0xFF4A1626),
    onPrimaryContainer = Color(0xFFFFD9E2),
    secondary = Color(0xFFC9A27A),
    onSecondary = Color(0xFF2B1D12),
    background = Color(0xFF0F0B10),
    onBackground = Color(0xFFF2E7EB),
    surface = Color(0xFF171018),
    onSurface = Color(0xFFF2E7EB),
    surfaceVariant = Color(0xFF241823),
    onSurfaceVariant = Color(0xFFCBB9C1),
    outline = Color(0xFF5A4350),
    error = Color(0xFFFF9E95),
)

@Composable
fun RoseTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = RoseColorScheme, content = content)
}
