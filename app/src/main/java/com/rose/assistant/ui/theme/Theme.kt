package com.rose.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val RoseBackgroundBrush: Brush = Brush.verticalGradient(
    listOf(
        Color(0xFF1A0B10),
        Color(0xFF0B0607),
        Color(0xFF13090C),
    ),
)

/** Кровавый алый: основной акцент. */
val RoseBlood = Color(0xFFD01F3C)
val RoseBloodDeep = Color(0xFF8E1029)
val RoseBloodSoft = Color(0xFFFF5C74)
val RoseCopper = Color(0xFFC9A27A)

private val RoseColorScheme = darkColorScheme(
    primary = RoseBlood,
    onPrimary = Color(0xFFFFECEF),
    primaryContainer = Color(0xFF4C0F1B),
    onPrimaryContainer = Color(0xFFFFD7DE),
    secondary = RoseCopper,
    onSecondary = Color(0xFF2B1D12),
    background = Color(0xFF0B0607),
    onBackground = Color(0xFFF4E6E9),
    surface = Color(0xFF150D0F),
    onSurface = Color(0xFFF4E6E9),
    surfaceVariant = Color(0xFF231317),
    onSurfaceVariant = Color(0xFFC9B2B8),
    outline = Color(0xFF5C3A42),
    error = Color(0xFFFFB4AB),
)

private val BaseTypography = Typography()

private val RoseTypography = Typography(
    titleLarge = BaseTypography.titleLarge.copy(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = BaseTypography.titleMedium.copy(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = BaseTypography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = BaseTypography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = BaseTypography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = BaseTypography.labelMedium.copy(fontSize = 13.sp),
)

@Composable
fun RoseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RoseColorScheme,
        typography = RoseTypography,
        content = content,
    )
}
