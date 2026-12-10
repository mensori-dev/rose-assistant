package com.rose.assistant.ui.island

import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.rose.assistant.RoseStatus
import com.rose.assistant.UiMessage
import com.rose.assistant.data.AttachmentKind
import com.rose.assistant.data.ISLAND_LIMIT
import com.rose.assistant.data.ISLAND_MINIMAL
import com.rose.assistant.data.ISLAND_ROSE
import com.rose.assistant.ui.AvatarEmotion
import com.rose.assistant.ui.AvatarView
import com.rose.assistant.ui.MascotView
import com.rose.assistant.ui.theme.RoseAccent
import com.rose.assistant.ui.theme.RoseAccentDeep
import com.rose.assistant.ui.theme.RoseAccentSoft
import com.rose.assistant.ui.theme.RoseInk
import com.rose.assistant.ui.theme.RoseMuted
import com.rose.assistant.ui.theme.RoseSurface
import com.rose.assistant.ui.theme.RoseSurfaceHigh
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.sin

/**
 * Островок Rose в духе Dynamic Island.
 *
 * Покой: чёрная пилюля на камере, аватар слева, живая точка справа, дырка
 * камеры растворяется в OLED-чёрном. Активность (слушает, думает, говорит):
 * пружиной вырастает широкий остров с эквалайзером и текстом. Тап: компактный
 * мини-чат сверху, примерно треть экрана. Тап мимо складывает всё обратно.
 */
@Composable
fun IslandScreen(ui: IslandUi, actions: IslandActions) {
    if (ui.open) {
        ExpandedIsland(ui, actions)
    } else {
        CompactIsland(ui, actions)
    }
}

/** Активна ли жизнь на острове: разговор, задача, уведомление, импульс или послесвечение. */
private fun islandActive(ui: IslandUi): Boolean =
    ui.status != RoseStatus.IDLE || ui.notice.isNotBlank() || ui.linger ||
        ui.taskActive || ui.nudge != null

/** Сколько последних сообщений живёт в ленте мини-чата. */
private const val RECENT_MESSAGES = 6

/** Прямоугольник в dp: вся геометрия острова в одной валюте. */
private data class Rect4(
    val left: Dp,
    val top: Dp,
    val width: Dp,
    val height: Dp,
) {
    val right: Dp get() = left + width
    val bottom: Dp get() = top + height
    val centerX: Dp get() = left + width / 2f
    val centerY: Dp get() = top + height / 2f
}

private fun lerpDp(from: Dp, to: Dp, fraction: Float): Dp = from + (to - from) * fraction

/** Что показывает центр компактного острова: от этого зависит и состав, и переход. */
private enum class IslandCenter { REST, LIVE, THINK, HOLD, NUDGE }

/** Правый слот: точка в покое, стоп/микрофон в активности и тихая точка в импульсе. */
private enum class IslandSlot { DOT, STOP, MIC, QUIET }

// --------------------------------------------------------------------------- компактный

/**
 * Компактный остров: узкая чёрная пилюля в покое и широкий активный остров
 * во время разговора. Одна композиция на оба состояния, поэтому морф
 * бесшовный в обе стороны: геометрию окна меняет только служба, по событию,
 * а форму дорисовывает пружина. Служба сжимает окно после onSettled.
 */
@Composable
private fun CompactIsland(ui: IslandUi, actions: IslandActions) {
    val settings = ui.settings
    val progress = remember { Animatable(if (islandActive(ui) && !ui.growOnLanding) 1f else 0f) }
    val appear = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        if (ui.growOnLanding) ui.growOnLanding = false
    }

    LaunchedEffect(islandActive(ui), ui.collapsing) {
        val target = if (ui.collapsing) 0f else if (islandActive(ui)) 1f else 0f
        if (!settings.islandAnimate) {
            progress.snapTo(target)
        } else if (target > progress.value) {
            progress.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        } else {
            progress.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.90f, stiffness = 520f),
            )
        }
        if (target == 0f && ui.collapsing) actions.onSettled()
    }
    LaunchedEffect(Unit) {
        if (settings.islandAnimate) {
            appear.animateTo(1f, tween(220))
        } else {
            appear.snapTo(1f)
        }
    }

    val p = progress.value.coerceIn(0f, 1f)
    val idle = !islandActive(ui) && !ui.collapsing
    // «Скрывать в покое»: капсула ужимается в точку и гаснет, но окно и
    // хитбокс остаются на месте, поэтому тап по зоне камеры всё равно работает.
    val hidden = settings.islandHideAtRest && idle
    val vanish by animateFloatAsState(
        targetValue = if (hidden) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 520f),
        label = "islandVanish",
    )
    val restWidth = settings.islandPillWidth.coerceIn(80, 160).dp
    val width = lerpDp(restWidth, 280.dp, p) * (1f - vanish)
    val height = lerpDp(34.dp, 68.dp, p) * (1f - vanish)
    val pad = lerpDp(10.dp, 14.dp, p)
    val contentAlpha = ((p - 0.40f) / 0.60f).coerceIn(0f, 1f) * appear.value
    val dotAlpha = ((0.50f - p) / 0.50f).coerceIn(0f, 1f) * appear.value
    val level by animateFloatAsState(
        targetValue = ui.voiceLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "eqLevel",
    )
    val shape = RoundedCornerShape(percent = 50)
    val opacity = settings.islandOpacity.coerceIn(0.6f, 1f)

    // Тактильность и пластика: короткий тап мягко сжимает капсулу, долгий
    // поднимает её и сразу даёт голос, свайп даёт тихий тик на пороге.
    val haptics = LocalHapticFeedback.current
    val hapticsOn = settings.islandHaptics
    val press = remember { Animatable(1f) }
    val gestures = rememberCoroutineScope()
    val softState = animateFloatAsState(
        targetValue = if (ui.lingerSoft) 0.55f else 1f,
        animationSpec = tween(650),
        label = "islandLingerSoft",
    )

    // Состав центра зависит от состояния, но сам переход ведёт AnimatedContent.
    // Импульс важнее остальных: он и есть единственная причина, почему остров
    // проснулся без команды.
    val center = when {
        ui.nudge != null -> IslandCenter.NUDGE
        !islandActive(ui) -> IslandCenter.REST
        ui.status == RoseStatus.LISTENING || ui.status == RoseStatus.SPEAKING -> IslandCenter.LIVE
        ui.status == RoseStatus.THINKING -> IslandCenter.THINK
        else -> IslandCenter.HOLD
    }

    // Siri-свечение: геометрия неподвижна, вращаются только матрицы шейдеров.
    // Медленный вихрь всегда, быстрый подмешивается по живости состояния.
    // Углы и дыхание держим как State и читаем в фазе отрисовки, иначе пилюля
    // пересобирается на каждом кадре анимации шейдера.
    val glowSkin = remember { SiriGlowSkin() }
    val glowSpin = rememberInfiniteTransition(label = "siriGlow")
    val slowAngle = glowSpin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart),
        label = "siriSlow",
    )
    val fastAngle = glowSpin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
        label = "siriFast",
    )
    val breathe = glowSpin.animateFloat(
        initialValue = 0.86f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(3000, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "siriBreathe",
    )
    val fastWeight by animateFloatAsState(
        targetValue = when {
            ui.nudge != null -> 0.42f
            ui.status == RoseStatus.LISTENING -> 1f
            ui.status == RoseStatus.SPEAKING -> 0.85f
            ui.status == RoseStatus.THINKING -> 0.5f
            ui.linger || ui.notice.isNotBlank() -> 0.3f
            else -> 0.12f
        },
        animationSpec = tween(700),
        label = "siriWeight",
    )
    // Яркость свечения умножается на контекст: ночью и в видео оно тише,
    // в учёбе остаётся обычным. Считается в композиции редко, не в кадре.
    val glowPulse = (when {
        ui.nudge != null -> 0.46f
        ui.status == RoseStatus.LISTENING -> 0.78f + 0.22f * level
        ui.status == RoseStatus.SPEAKING -> 0.62f + 0.34f * level
        ui.status == RoseStatus.THINKING -> 0.58f
        ui.linger || ui.notice.isNotBlank() -> 0.5f
        else -> 0.34f
    } * ui.behavior.glow).coerceIn(0f, 1f)
    val glowFade = appear.value * (1f - vanish)
    val glowVisible = settings.islandGlow && glowPulse * glowFade > 0.02f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        press.animateTo(0.965f, tween(90))
                        tryAwaitRelease()
                        press.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 700f))
                    },
                    onTap = {
                        actions.onTouch()
                        actions.onOpen()
                    },
                    onLongPress = {
                        // Долгий тап — не чат, а сразу разговор: быстрее. Отклик
                        // сильнее, чем у тапа, чтобы рука поняла это без взгляда.
                        if (hapticsOn) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        gestures.launch { press.animateTo(1.02f, tween(110)) }
                        actions.onTouch()
                        actions.onListen()
                    },
                )
            }
            .pointerInput(hapticsOn) {
                // Вниз — открыть чат, вверх — заглушить Rose и убрать подсказку.
                var down = 0f
                var up = 0f
                val threshold = 12.dp.toPx()
                detectVerticalDragGestures(
                    onDragStart = {
                        down = 0f
                        up = 0f
                        actions.onTouch()
                    },
                    onDragEnd = {
                        down = 0f
                        up = 0f
                    },
                    onDragCancel = {
                        down = 0f
                        up = 0f
                    },
                ) { change, dragAmount ->
                    change.consume()
                    if (dragAmount > 0f) {
                        down += dragAmount
                        up = 0f
                    } else {
                        up += -dragAmount
                        down = 0f
                    }
                    if (down > threshold) {
                        down = 0f
                        if (hapticsOn) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        actions.onOpen()
                    } else if (up > threshold) {
                        up = 0f
                        if (hapticsOn) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        // Свайп вверх это «помолчи»: речь и задача встают,
                        // подсказка уходит, пилюля возвращается в покой.
                        actions.onStop()
                    }
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            modifier = Modifier
                .offset(y = 5.dp)
                .width(width)
                .height(height)
                .graphicsLayer {
                    alpha = appear.value * opacity * (1f - vanish)
                    scaleX = press.value
                    scaleY = press.value
                }
                .siriGlow(
                    visible = glowVisible,
                    slowAngle = slowAngle,
                    fastAngle = fastAngle,
                    fastWeight = fastWeight,
                    pulse = glowPulse,
                    breathe = breathe,
                    soft = softState,
                    fade = glowFade,
                    skin = glowSkin,
                ),
            shape = shape,
            color = Color.Black,
            border = if (glowVisible) {
                null
            } else {
                BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
            },
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = pad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Аватар с мягкой подсветкой: в активности за ним рубиновый ореол.
                Box(contentAlignment = Alignment.Center) {
                    if (contentAlpha > 0.05f) {
                        Box(
                            Modifier
                                .size(lerpDp(30.dp, 46.dp, p))
                                .graphicsLayer { alpha = contentAlpha * 0.6f }
                                .drawBehind {
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            listOf(
                                                RoseAccent.copy(alpha = 0.55f),
                                                Color.Transparent,
                                            ),
                                        ),
                                    )
                                },
                        )
                    }
                    Mascot(
                        style = settings.islandStyle,
                        size = lerpDp(22.dp, 32.dp, p),
                        emotion = ui.emotion,
                        level = level,
                        animate = settings.islandAnimate,
                    )
                }
                AnimatedContent(
                    targetState = center,
                    transitionSpec = {
                        (fadeIn(tween(220)) + scaleIn(initialScale = 0.9f)) togetherWith
                            (fadeOut(tween(140)) + scaleOut(targetScale = 0.94f)) using
                            SizeTransform(clip = false)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = contentAlpha },
                    label = "islandCenter",
                ) { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        when (mode) {
                            IslandCenter.LIVE -> Equalizer(
                                level = level,
                                animate = settings.islandAnimate,
                                modifier = Modifier.size(width = 28.dp, height = 22.dp),
                            )
                            IslandCenter.THINK ->
                                ThinkingDots(Modifier.size(width = 24.dp, height = 13.dp))
                            IslandCenter.REST, IslandCenter.HOLD, IslandCenter.NUDGE -> Unit
                        }
                        if (mode != IslandCenter.REST && ui.pillText.isNotBlank()) {
                            PillText(ui = ui, mode = mode, text = ui.pillText, soft = softState)
                        }
                    }
                }
                Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                    // Ступеньку «точка ↔ кнопка» тоже съедает кроссфейд.
                    val slot = when {
                        ui.nudge != null -> IslandSlot.QUIET
                        p > 0.45f && (ui.status != RoseStatus.IDLE || ui.taskActive) -> IslandSlot.STOP
                        p > 0.45f -> IslandSlot.MIC
                        else -> IslandSlot.DOT
                    }
                    AnimatedContent(
                        targetState = slot,
                        transitionSpec = {
                            (fadeIn(tween(170)) + scaleIn(initialScale = 0.8f)) togetherWith
                                (fadeOut(tween(120)) + scaleOut(targetScale = 0.8f)) using
                                SizeTransform(clip = false)
                        },
                        label = "islandSlot",
                    ) { current ->
                        when (current) {
                            IslandSlot.DOT -> RestDot(
                                active = ui.taskActive,
                                modifier = Modifier
                                    .size(8.dp)
                                    .graphicsLayer { alpha = dotAlpha },
                            )
                            // Импульс не зовёт к стопу: он тихий, поэтому вместо
                            // кнопки живёт такая же спокойная искра, как в покое.
                            IslandSlot.QUIET -> RestDot(
                                active = true,
                                modifier = Modifier
                                    .size(8.dp)
                                    .graphicsLayer { alpha = contentAlpha * 0.9f },
                            )
                            IslandSlot.STOP -> Box(Modifier.graphicsLayer { alpha = contentAlpha }) {
                                RoundStop(32.dp) { actions.onStop() }
                            }
                            IslandSlot.MIC -> Box(Modifier.graphicsLayer { alpha = contentAlpha }) {
                                MicButton(32.dp) { actions.onMic() }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Текст центра компакта. Короткие статусы меняются кроссфейдом, длинные
 * реплики на паузе едут бегущей строкой, а живые партиалы и речь остаются
 * статичными: иначе строка дёргалась бы на каждом слове распознавания.
 * Мягкое затухание после ответа читается из [soft] в фазе отрисовки, поэтому
 * анимация альфы не пересобирает остров.
 */
@Composable
private fun RowScope.PillText(
    ui: IslandUi,
    mode: IslandCenter,
    text: String,
    soft: State<Float>,
) {
    val color = if (ui.notice.isNotBlank()) RoseAccentSoft else RoseInk
    val marquee = ui.settings.islandAnimate && (
        ui.notice.isNotBlank() ||
            (ui.status == RoseStatus.IDLE && ui.linger)
        )
    val common = Modifier
        .weight(1f)
        .graphicsLayer { alpha = soft.value }

    if (mode == IslandCenter.THINK) {
        AnimatedContent(
            targetState = text,
            transitionSpec = {
                fadeIn(tween(220)) togetherWith fadeOut(tween(160))
            },
            modifier = common,
            label = "islandThink",
        ) { phrase ->
            Text(
                text = phrase,
                color = color,
                fontSize = 14.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                textAlign = TextAlign.Center,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        return
    }

    // Импульс — спокойный двухстрочный заголовок, без бегущей строки:
    // читать его должны за пару секунд, а не ловить слова.
    val shown = if (mode == IslandCenter.NUDGE) IslandCopy.shorten(text, 46) else text
    val lines = if (marquee) 1 else 2
    Text(
        text = shown,
        color = color,
        fontSize = 14.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        maxLines = lines,
        textAlign = TextAlign.Center,
        softWrap = !marquee,
        overflow = if (marquee) TextOverflow.Clip else TextOverflow.Ellipsis,
        modifier = common
            .clipToBounds()
            .then(
                if (marquee) {
                    Modifier.basicMarquee(
                        initialDelayMillis = 900,
                        velocity = 26.dp,
                        repeatDelayMillis = 1_200,
                    )
                } else {
                    Modifier
                },
            ),
    )
}

/**
 * Один комплект шейдеров на весь остров. SweepGradient строится вокруг (0,0):
 * в кадре лишь поворачивается его матрица и переносится в центр капсулы,
 * поэтому форма контура вообще не участвует во вращении.
 */
private class SiriGlowSkin {
    val slowShader: SweepGradient = SweepGradient(0f, 0f, SIRI_GLOW_COLORS, SIRI_GLOW_STOPS)
    val fastShader: SweepGradient = SweepGradient(0f, 0f, SIRI_GLOW_COLORS, SIRI_GLOW_STOPS)
    val slowBrush = ShaderBrush(slowShader)
    val fastBrush = ShaderBrush(fastShader)
    val slowMatrix = Matrix()
    val fastMatrix = Matrix()
}

/** Круг замкнут: первый и последний стоп совпадают по цвету и альфе, шва нет. */
private val SIRI_GLOW_STOPS = floatArrayOf(0f, 0.2f, 0.42f, 0.62f, 0.82f, 1f)
private val SIRI_GLOW_COLORS = intArrayOf(
    0xCCE94560.toInt(),
    0xB3FFA8B8.toInt(),
    0x998B5CF6.toInt(),
    0xB3FFC6B4.toInt(),
    0x99FF8A65.toInt(),
    0xCCE94560.toInt(),
)

/** Вписанный в капсулу штрих: полуширина внутрь, чтобы антиалиасинг не резался. */
private data class GlowRing(
    val topLeft: Offset,
    val size: Size,
    val corner: CornerRadius,
)

private fun glowRing(width: Float, height: Float, stroke: Float): GlowRing {
    val inset = stroke / 2f
    return GlowRing(
        topLeft = Offset(inset, inset),
        size = Size((width - stroke).coerceAtLeast(0f), (height - stroke).coerceAtLeast(0f)),
        corner = CornerRadius(((height - stroke) / 2f).coerceAtLeast(0f)),
    )
}

private fun DrawScope.drawGlowRing(brush: Brush, ring: GlowRing, stroke: Float, alpha: Float) {
    if (alpha <= 0.001f) return
    drawRoundRect(
        brush = brush,
        topLeft = ring.topLeft,
        size = ring.size,
        cornerRadius = ring.corner,
        style = Stroke(width = stroke),
        alpha = alpha.coerceIn(0f, 1f),
    )
}

/**
 * Мягкое Siri-свечение: широкий ореол в три штриха плюс чёткая кромка.
 * Геометрия считается в drawWithCache (только при смене размера), а в кадре
 * меняется лишь матрица шейдера. Два вихря — медленный фон и быстрый,
 * вес которого приходит из состояния.
 */
private fun Modifier.siriGlow(
    visible: Boolean,
    slowAngle: State<Float>,
    fastAngle: State<Float>,
    fastWeight: Float,
    pulse: Float,
    breathe: State<Float>,
    /** Вторая фаза послесвечения: тихое затухание перед сворачиванием. */
    soft: State<Float>,
    fade: Float,
    skin: SiriGlowSkin,
): Modifier {
    if (!visible) return this
    return drawWithCache {
        val w = size.width
        val h = size.height
        // На пилюле 34dp ореол 11dp съел бы всю высоту, поэтому он привязан к size.
        val halo = min(h * 0.26f, 11.dp.toPx()).coerceAtLeast(4.dp.toPx())
        val rim = 1.8.dp.toPx()
        val outer = glowRing(w, h, halo)
        val middle = glowRing(w, h, halo * 0.62f)
        val inner = glowRing(w, h, halo * 0.4f)
        val edge = glowRing(w, h, rim)
        val cx = w / 2f
        val cy = h / 2f

        onDrawWithContent {
            drawContent()
            val i = (pulse * breathe.value * soft.value * fade).coerceIn(0f, 1f)
            if (i <= 0.01f || w <= 0f || h <= 0f) return@onDrawWithContent
            val f = fastWeight.coerceIn(0f, 1f)

            skin.slowMatrix.setRotate(slowAngle.value, 0f, 0f)
            skin.slowMatrix.postTranslate(cx, cy)
            skin.slowShader.setLocalMatrix(skin.slowMatrix)
            skin.fastMatrix.setRotate(fastAngle.value, 0f, 0f)
            skin.fastMatrix.postTranslate(cx, cy)
            skin.fastShader.setLocalMatrix(skin.fastMatrix)

            // Ореол мягко спадает от кромки наружу: три вложенных штриха.
            drawGlowRing(skin.slowBrush, outer, halo, 0.08f * i)
            drawGlowRing(skin.slowBrush, middle, halo * 0.62f, 0.12f * i)
            drawGlowRing(skin.slowBrush, inner, halo * 0.4f, 0.20f * i)
            drawGlowRing(skin.fastBrush, inner, halo * 0.4f, 0.10f * i * f)

            // Чёткий контур: медленный всегда, быстрый подмешивается по живости.
            drawGlowRing(skin.slowBrush, edge, rim, 0.55f * i * (1f - 0.55f * f))
            drawGlowRing(skin.fastBrush, edge, rim, 0.85f * i * f)
        }
    }
}

/** Живая точка в покое: медленно дышит, розовеет, когда фон занят задачей. */
@Composable
private fun RestDot(active: Boolean, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "restDot")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "restDotPhase",
    )
    Canvas(modifier) {
        val wave = 0.5f + 0.5f * sin(phase * 2f * Math.PI.toFloat())
        // Рубиновое неоновое свечение вокруг искры, как живой глазок.
        drawCircle(
            color = RoseAccent,
            alpha = (0.10f + 0.22f * wave).coerceIn(0f, 1f),
            radius = size.minDimension * (0.62f + 0.30f * wave),
        )
        drawCircle(
            color = if (active) RoseAccentSoft else RoseAccent,
            alpha = (0.55f + 0.45f * wave).coerceIn(0f, 1f),
            radius = size.minDimension * 0.34f,
        )
    }
}

/** Эквалайзер из семи полосок: высота от живой амплитуды микрофона. */
@Composable
private fun Equalizer(level: Float, animate: Boolean, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "eq")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "eqPhase",
    )
    Canvas(modifier) {
        if (!animate) {
            val h = size.height * (0.22f + 0.5f * level)
            drawRoundRect(
                color = RoseAccent.copy(alpha = 0.9f),
                topLeft = Offset(size.width * 0.35f, (size.height - h) / 2f),
                size = Size(size.width * 0.3f, h),
                cornerRadius = CornerRadius(size.width * 0.15f),
            )
            return@Canvas
        }
        val bars = 7
        val slot = size.width / bars
        val barWidth = slot * 0.52f
        for (index in 0 until bars) {
            val wave = 0.5f + 0.5f * sin(phase + index * 1.12f)
            val height = size.height * (0.16f + 0.84f * level * (0.30f + 0.70f * wave))
            drawRoundRect(
                color = if (index == 3) RoseAccentSoft else RoseAccent,
                alpha = (0.45f + 0.55f * wave).coerceIn(0f, 1f),
                topLeft = Offset(slot * index + (slot - barWidth) / 2f, (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

@Composable
private fun ThinkingDots(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "dotsPhase",
    )
    Canvas(modifier) {
        val radius = size.height * 0.13f
        val slot = size.width / 3f
        for (index in 0 until 3) {
            val t = (phase + index / 3f) % 1f
            val wave = 0.5f + 0.5f * sin(t * (2f * Math.PI).toFloat())
            drawCircle(
                color = RoseAccent.copy(alpha = (0.25f + 0.75f * wave).coerceIn(0f, 1f)),
                radius = radius,
                center = Offset(
                    slot * (index + 0.5f),
                    size.height / 2f - (wave - 0.5f) * size.height * 0.22f,
                ),
            )
        }
    }
}

@Composable
private fun RoundStop(size: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color(0xFF3B1018))
            .border(1.dp, RoseAccent.copy(alpha = 0.55f), RoundedCornerShape(percent = 50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size * 0.26f)
                .clip(RoundedCornerShape(1.5.dp))
                .background(RoseAccentSoft),
        )
    }
}

/** Кнопка микрофона для послесвечения: тапнуть и снова заговорить с Rose. */
@Composable
private fun MicButton(size: Dp = 26.dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(listOf(RoseSurfaceHigh, RoseSurface)))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "🎤", color = RoseInk, fontSize = if (size > 28.dp) 14.sp else 12.sp)
    }
}

// --------------------------------------------------------------------------- раскрытый

/**
 * Раскрытый остров: компактный верхний виджет мини-чата, примерно треть
 * экрана. Никакой простыни: высота фиксированная, камера накрыта чёрным
 * монолитом сверху, тап мимо складывает обратно без всякого скрима.
 */
@Composable
private fun ExpandedIsland(ui: IslandUi, actions: IslandActions) {
    val settings = ui.settings
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val hapticsOn = settings.islandHaptics

    // Ручное сворачивание должно чувствоваться рукой: один тихий тик, и только
    // потом карточка уходит. Никакой тактильности на тап внутри чата.
    fun requestClose() {
        if (ui.closeRequested) return
        if (hapticsOn) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        actions.onClose()
    }
    // Появление и уход ведёт AnimatedVisibility: fade + scale вокруг реальной
    // точки свёрнутого островка, а не центра экрана и не дырки камеры.
    val visible = remember { MutableTransitionState(false) }
    var landed by remember { mutableStateOf(false) }
    // Куда складывались: фиксируем на старте закрытия, чтобы статус не передумал
    // посреди пружины и «прокладка» не прыгнула между пилюлей и островом.
    var closeBusy by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) {
        visible.targetState = true
        snapshotFlow { visible.isIdle && visible.currentState }.first { it }
        landed = true
    }

    LaunchedEffect(ui.closeRequested) {
        if (!ui.closeRequested) return@LaunchedEffect
        closeBusy = islandActive(ui)
        focus.clearFocus()
        visible.targetState = false
        // onClosed строго после пружины: служба сжимает окно уже по факту.
        snapshotFlow { visible.isIdle && !visible.currentState }.first { it }
        actions.onClosed()
    }

    // «Прокладка»: чёрная капсула ровно на месте свёрнутого островка. На входе
    // гаснет под карточкой, на выходе проступает, поэтому переключение окна
    // в конце не мигает и карточка не «улетает» в камеру.
    val veil by animateFloatAsState(
        targetValue = if (landed && !ui.closeRequested) 0f else 1f,
        animationSpec = if (settings.islandAnimate) tween(240) else tween(0),
        label = "islandVeil",
    )

    // Тап мимо острова складывает его; фона нет — только прозрачный ловец.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Свайп вверх по карточке сворачивает её, как шторку на iPhone.
                var sum = 0f
                val threshold = (-12).dp.toPx()
                detectVerticalDragGestures(
                    onDragStart = { sum = 0f },
                    onDragEnd = { sum = 0f },
                    onDragCancel = { sum = 0f },
                ) { change, dragAmount ->
                    sum = if (dragAmount < 0f) sum + dragAmount else 0f
                    if (sum < threshold) {
                        sum = 0f
                        requestClose()
                    }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                requestClose()
            },
    ) {
        val frame = ui.frame
        val margin = IslandSpec.expandedMargin
        val cardWidth = maxWidth - margin * 2
        val cardHeight = IslandSpec.expandedHeights[settings.islandSize.coerceIn(0, 2)]
        val cardLeft = margin
        // Карточка строго под статус-баром: часы и батарея не перекрываются,
        // даже если окно по центру начинается от физической кромки экрана.
        val statusTop = with(density) { frame.statusBarTop.toDp() }
        val cardTop = (statusTop + IslandSpec.expandedTopGap).coerceIn(
            8.dp,
            (maxHeight - cardHeight - margin).coerceAtLeast(8.dp),
        )

        // Якорь: реальный центр свёрнутой капсулы с учётом trimX/trimY. Если
        // служба ещё не успела его снять, берём геометрию пилюли из кадра,
        // а не центр экрана — иначе карточка улетает в камеру.
        val pillW = settings.islandPillWidth.coerceIn(80, 160).dp
        val anchorCx = if (ui.anchorX >= 0) {
            with(density) { ui.anchorX.toDp() }
        } else {
            with(density) { (frame.pillLeft + frame.pillWidth / 2).toDp() }
        }
        val anchorTop = if (ui.anchorY >= 0) {
            with(density) { ui.anchorY.toDp() }
        } else {
            with(density) { frame.pillTop.toDp() }
        }
        // Куда сядет окно после закрытия: в активный остров, если Rose занят.
        val small = if (closeBusy ?: islandActive(ui)) {
            Rect4(anchorCx - 140.dp, anchorTop, 280.dp, 68.dp)
        } else {
            Rect4(anchorCx - pillW / 2, anchorTop, pillW, 34.dp)
        }

        // Пивот в нормализованных координатах карточки (0f..1f): центр пилюли
        // по X и её верх по Y. Ни пикселей выреза, ни центра экрана.
        val origin = TransformOrigin(
            pivotFractionX = ((anchorCx - cardLeft) / cardWidth).coerceIn(0f, 1f),
            pivotFractionY = ((anchorTop - cardTop) / cardHeight).coerceIn(0f, 1f),
        )

        val animate = settings.islandAnimate
        val enter = fadeIn(tween(if (animate) 200 else 0)) + scaleIn(
            animationSpec = if (animate) {
                spring(dampingRatio = 0.9f, stiffness = 380f)
            } else {
                tween(0)
            },
            initialScale = 0.62f,
            transformOrigin = origin,
        )
        val exit = fadeOut(tween(if (animate) 240 else 0)) + scaleOut(
            animationSpec = tween(if (animate) 240 else 0, easing = FastOutLinearInEasing),
            targetScale = 0.3f,
            transformOrigin = origin,
        )

        if (veil > 0.01f) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(small.left.roundToPx(), small.top.roundToPx()) }
                    .size(small.width, small.height)
                    .graphicsLayer { alpha = veil }
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.Black),
            )
        }

        AnimatedVisibility(
            visibleState = visible,
            modifier = Modifier
                .offset { IntOffset(cardLeft.roundToPx(), cardTop.roundToPx()) }
                .size(cardWidth, cardHeight),
            enter = enter,
            exit = exit,
        ) {
            val shape = RoundedCornerShape(IslandSpec.expandedCorner)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(Color(0xF508080A))
                    .border(
                        width = 1.dp,
                        brush = SolidColor(Color.White.copy(alpha = 0.18f)),
                        shape = shape,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { actions.onTouch() }
                    .padding(14.dp),
            ) {
                CardHeader(ui, actions)
                ChatList(ui)
                InputRow(
                    ui = ui,
                    draft = ui.draft,
                    onDraft = { ui.draft = it },
                    actions = actions,
                )
                if (ui.taskActive) {
                    TaskRow(ui)
                }
            }
        }
    }
}

/** Шапка мини-чата: аватар и статус слева, в середине дырка камеры, справа кнопки. */
@Composable
private fun CardHeader(ui: IslandUi, actions: IslandActions) {
    val settings = ui.settings
    val busy = ui.status != RoseStatus.IDLE || ui.taskActive || ui.notice.isNotBlank()
    val haptics = LocalHapticFeedback.current
    val hapticsOn = settings.islandHaptics
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Mascot(
            style = settings.islandStyle,
            size = 26.dp,
            emotion = ui.emotion,
            level = ui.voiceLevel,
            animate = settings.islandAnimate,
        )
        Column(
            Modifier
                .padding(start = 9.dp)
                .widthIn(max = 130.dp),
        ) {
            Text(
                text = "ROSE",
                color = RoseAccent,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp,
            )
            AnimatedContent(
                targetState = ui.pillText.ifBlank { "На связи" },
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                label = "cardText",
            ) { text ->
                Text(
                    text = text,
                    color = RoseInk,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (busy) {
            RoundStop(28.dp) { actions.onStop() }
            Spacer(Modifier.width(4.dp))
        }
        HeaderButton(symbol = "↗", size = 28.dp) { actions.onOpenApp() }
        Spacer(Modifier.width(4.dp))
        HeaderButton(symbol = "×", size = 28.dp) {
            if (hapticsOn) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.onClose()
        }
    }
}

@Composable
private fun HeaderButton(symbol: String, size: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            color = RoseInk,
            fontSize = if (symbol == "×") 18.sp else 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun ColumnScope.ChatList(ui: IslandUi) {
    val recent = ui.messages.takeLast(RECENT_MESSAGES)
    val topicItems = if (ui.chatTopic.isNotBlank()) 1 else 0
    val listState = rememberLazyListState()
    LaunchedEffect(recent.size, ui.chatTopic) {
        val total = recent.size + topicItems
        if (total > 0) {
            runCatching { listState.animateScrollToItem(total - 1) }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (ui.chatTopic.isNotBlank()) {
            item {
                Text(
                    text = ui.chatTopic,
                    color = RoseAccentSoft,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                )
            }
        }
        if (recent.isEmpty()) {
            item {
                Text(
                    text = "Скажи или напиши что угодно. Роуз поймёт.",
                    color = RoseMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
        items(recent) { message ->
            Bubble(message)
        }
    }
}

@Composable
private fun Bubble(message: UiMessage) {
    if (message.kind == "note") {
        Text(
            text = message.text,
            color = RoseMuted,
            fontSize = 10.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        )
        return
    }
    val text = message.text.ifBlank {
        when {
            message.image != null -> "[фото]"
            message.attachments.any { it.kind == AttachmentKind.TEXT } -> "[файл]"
            else -> "…"
        }
    }
    val bubbleShape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 250.dp)
                .clip(bubbleShape)
                .then(
                    if (message.fromUser) {
                        Modifier.background(Brush.linearGradient(listOf(RoseAccent, RoseAccentDeep)))
                    } else {
                        Modifier
                            .background(RoseSurfaceHigh)
                            .border(1.dp, Color.White.copy(alpha = 0.06f), bubbleShape)
                    },
                )
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Text(
                text = text,
                color = if (message.fromUser) Color(0xFFFFF2F4) else RoseInk,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun InputRow(
    ui: IslandUi,
    draft: String,
    onDraft: (String) -> Unit,
    actions: IslandActions,
) {
    val inputShape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(inputShape)
                .background(RoseSurface)
                .border(1.dp, Color.White.copy(alpha = 0.07f), inputShape)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            if (draft.isEmpty()) {
                Text("Напиши Rose…", color = RoseMuted, fontSize = 13.sp)
            }
            BasicTextField(
                value = draft,
                onValueChange = {
                    onDraft(it)
                    ui.typing = it.isNotBlank()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { ui.inputFocused = it.isFocused },
                textStyle = TextStyle(color = RoseInk, fontSize = 13.sp),
                cursorBrush = SolidColor(RoseAccent),
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        val clean = draft.trim()
                        if (clean.isNotEmpty() && actions.onSend(clean)) {
                            onDraft("")
                            ui.typing = false
                        }
                    },
                ),
            )
        }
        Spacer(Modifier.width(7.dp))
        CircleButton(
            symbol = "↑",
            enabled = draft.isNotBlank(),
            filled = true,
        ) {
            val clean = draft.trim()
            if (clean.isNotEmpty() && actions.onSend(clean)) {
                onDraft("")
                ui.typing = false
            }
        }
        Spacer(Modifier.width(6.dp))
        CircleButton(symbol = "🎤", enabled = true, filled = false) { actions.onMic() }
    }
}

@Composable
private fun CircleButton(
    symbol: String,
    enabled: Boolean,
    filled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(shape)
            .background(
                when {
                    filled && enabled -> Brush.linearGradient(listOf(RoseAccent, RoseAccentDeep))
                    else -> Brush.linearGradient(listOf(RoseSurfaceHigh, RoseSurface))
                },
            )
            .border(
                width = 1.dp,
                color = if (filled && enabled) Color.Transparent else Color.White.copy(alpha = 0.08f),
                shape = shape,
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            color = when {
                filled && enabled -> Color(0xFFFFF2F4)
                filled -> RoseMuted.copy(alpha = 0.5f)
                else -> RoseInk
            },
            fontSize = if (symbol == "↑") 17.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun TaskRow(ui: IslandUi) {
    val fraction = if (ui.taskMax > 0) ui.taskStep.toFloat() / ui.taskMax else 0f
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(RoseAccent),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (ui.taskMax > 0) "шаг ${ui.taskStep} из ${ui.taskMax}" else "шаг ${ui.taskStep}",
            color = RoseMuted,
            fontSize = 10.sp,
        )
    }
}

@Composable
private fun Mascot(
    style: String,
    size: Dp,
    emotion: AvatarEmotion,
    level: Float,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    key(style) {
        AndroidView(
            factory = { context ->
                when (style) {
                    ISLAND_ROSE -> AvatarView(context)
                    ISLAND_MINIMAL -> MascotView(context, ISLAND_MINIMAL)
                    else -> MascotView(context, ISLAND_LIMIT)
                }
            },
            modifier = modifier.size(size),
            update = { view ->
                when (view) {
                    is AvatarView -> view.setState(emotion, level, animate)
                    is MascotView -> view.setState(emotion, level, animate)
                }
            },
        )
    }
}
