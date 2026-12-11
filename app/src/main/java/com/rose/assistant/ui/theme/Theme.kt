package com.rose.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.rose.assistant.R

/**
 * Чёрный OLED: фон по-настоящему чёрный, поверхности едва заметные.
 * Роза остаётся подписью Rose, а не цветом интерфейса.
 */
val RoseBackground = Color(0xFF000000)
val RoseSurface = Color(0xFF0E0E10)
val RoseSurfaceHigh = Color(0xFF161618)
val RoseInk = Color(0xFFF5F5F7)
val RoseMuted = Color(0xFF8E8E96)
val RoseHairline = Color(0x1AFFFFFF)
val RoseHairlineSoft = Color(0x0DFFFFFF)

/** Рубиновая подпись: глубина, основа, блик. */
val RoseAccent = Color(0xFFE11D48)
val RoseAccentDeep = Color(0xFF6B0F1E)
val RoseAccentSoft = Color(0xFFFF7A93)

val RoseBackgroundBrush: Brush = Brush.verticalGradient(
    listOf(
        Color(0xFF030303),
        RoseBackground,
        RoseBackground,
    ),
)

/**
 * Старые имена не ломаем: на них завязаны чат, островок и виджет. Меняется
 * только значение, поэтому Rose Blood теперь тот же рубин.
 */
val RoseBlood = RoseAccent
val RoseBloodDeep = RoseAccentDeep
val RoseBloodSoft = RoseAccentSoft
val RoseCopper = Color(0xFFFFB3C1)

private val RoseColorScheme = darkColorScheme(
    // Акцент интерфейса — белый. Рубин живёт только в константах RoseBlood,
    // поэтому ползунки, TextButton и Switch перестают краснеть сами собой.
    primary = Color(0xFFF4F4F6),
    onPrimary = Color(0xFF111114),
    primaryContainer = Color(0xFF1C1C21),
    onPrimaryContainer = Color(0xFFF5F5F7),
    secondary = Color(0xFFB9B9C0),
    onSecondary = Color(0xFF111114),
    background = RoseBackground,
    onBackground = RoseInk,
    surface = RoseSurface,
    onSurface = RoseInk,
    surfaceVariant = RoseSurfaceHigh,
    onSurfaceVariant = Color(0xFF9F9FA8),
    outline = Color(0xFF2A2A30),
    error = Color(0xFFFFB4AB),
)

/**
 * Inter: три веса, как в приложении, на которое мы смотрим. Один шрифт на всё:
 * чат, списки, настройки, островок и виджет.
 */
private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

private val Base = Typography()

private val RoseTypography = Typography(
    // Заголовок экрана: полужирный, но без плакатности. Она человек, а не раздел.
    titleLarge = Base.titleLarge.copy(
        fontFamily = Inter,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.6).sp,
    ),
    titleMedium = Base.titleMedium.copy(
        fontFamily = Inter,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
    ),
    bodyLarge = Base.bodyLarge.copy(
        fontFamily = Inter,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodyMedium = Base.bodyMedium.copy(
        fontFamily = Inter,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = Base.bodySmall.copy(
        fontFamily = Inter,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = Base.labelLarge.copy(
        fontFamily = Inter,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
    ),
    labelMedium = Base.labelMedium.copy(
        fontFamily = Inter,
        fontSize = 12.sp,
    ),
    labelSmall = Base.labelSmall.copy(
        fontFamily = Inter,
        fontSize = 11.sp,
        letterSpacing = 0.1.sp,
    ),
)

@Composable
fun RoseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RoseColorScheme,
        typography = RoseTypography,
        content = content,
    )
}
