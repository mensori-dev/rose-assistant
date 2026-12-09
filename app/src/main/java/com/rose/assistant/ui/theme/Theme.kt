package com.rose.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Глубокий чёрный OLED: фон не светится и не жрёт батарею. */
val RoseBackground = Color(0xFF09090B)
val RoseSurface = Color(0xFF141418)
val RoseSurfaceHigh = Color(0xFF1C1C22)
val RoseInk = Color(0xFFF5F5F7)
val RoseMuted = Color(0xFF9A9AA4)
val RoseHairline = Color(0x1AFFFFFF)
val RoseHairlineSoft = Color(0x0DFFFFFF)

/** Рубиновый акцент: только ключевые действия и свечения. */
val RoseAccent = Color(0xFFE94560)
val RoseAccentDeep = Color(0xFFB02A40)
val RoseAccentSoft = Color(0xFFFFA8B8)

val RoseBackgroundBrush: Brush = Brush.verticalGradient(
    listOf(
        Color(0xFF0B0B10),
        RoseBackground,
        Color(0xFF08080A),
    ),
)

/**
 * Старые имена пока живут, чтобы не ломать экраны, но ведут к новой
 * палитре. Новый код пользуется Rose* токенами выше.
 */
val RoseBlood = RoseAccent
val RoseBloodDeep = RoseAccentDeep
val RoseBloodSoft = RoseAccentSoft
val RoseCopper = Color(0xFFFFC5CE)

private val RoseColorScheme = darkColorScheme(
    primary = RoseAccent,
    onPrimary = Color(0xFFFFF1F3),
    primaryContainer = Color(0xFF3A1119),
    onPrimaryContainer = RoseAccentSoft,
    secondary = RoseAccentSoft,
    onSecondary = Color(0xFF30131A),
    background = RoseBackground,
    onBackground = RoseInk,
    surface = RoseSurface,
    onSurface = RoseInk,
    surfaceVariant = RoseSurfaceHigh,
    onSurfaceVariant = Color(0xFFB0B0BA),
    outline = Color(0xFF3A3A44),
    error = Color(0xFFFFB4AB),
)

private val BaseTypography = Typography()

private val RoseTypography = Typography(
    titleLarge = BaseTypography.titleLarge.copy(
        fontSize = 26.sp,
        lineHeight = 31.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
    ),
    titleMedium = BaseTypography.titleMedium.copy(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    bodyLarge = BaseTypography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = BaseTypography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = BaseTypography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = BaseTypography.labelLarge.copy(
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
    ),
    labelMedium = BaseTypography.labelMedium.copy(fontSize = 12.sp),
)

@Composable
fun RoseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RoseColorScheme,
        typography = RoseTypography,
        content = content,
    )
}
