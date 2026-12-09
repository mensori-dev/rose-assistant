package com.rose.assistant.ui.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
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
import kotlin.math.sin

/**
 * Островок Rose: свёрнутая капсула на камере и раскрытая карточка мини-чата.
 * Обе живут в одном окне: пока пилюля, окно размером с пилюлю плюс хитбокс,
 * поэтому касания мимо проходят в приложение под ней нативно. На время
 * раскрытия окно становится полноэкранным, и всё расширение рисует Compose.
 */
@Composable
fun IslandScreen(ui: IslandUi, actions: IslandActions) {
    if (ui.open) {
        ExpandedIsland(ui, actions)
    } else {
        PillIsland(ui, actions)
    }
}

@Composable
private fun PillIsland(ui: IslandUi, actions: IslandActions) {
    val density = LocalDensity.current
    val hit = with(density) { ui.frame.hit.toDp() }
    val pulse = remember { Animatable(1f) }
    val breath by animateFloatAsState(
        targetValue = if (ui.status == RoseStatus.LISTENING || ui.status == RoseStatus.SPEAKING) {
            1f + ui.voiceLevel.coerceIn(0f, 1f) * 0.055f
        } else {
            1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pillBreath",
    )
    LaunchedEffect(ui.wakeTick) {
        if (ui.wakeTick > 0) {
            pulse.snapTo(0.84f)
            pulse.animateTo(1f, spring(dampingRatio = 0.40f, stiffness = 700f))
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { actions.onOpen() }
            .padding(hit),
    ) {
        Capsule(
            ui = ui,
            actions = actions,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val scale = breath * pulse.value
                scaleX = scale
                scaleY = scale
            },
        )
    }
}

@Composable
private fun Capsule(ui: IslandUi, actions: IslandActions, modifier: Modifier) {
    val settings = ui.settings
    val thinking = ui.status == RoseStatus.THINKING
    val live = ui.status == RoseStatus.LISTENING || ui.status == RoseStatus.SPEAKING
    val busy = ui.status != RoseStatus.IDLE || ui.notice.isNotBlank() || ui.taskActive
    val onCamera = settings.islandCameraHome
    val shape = RoundedCornerShape(percent = 50)
    val level by animateFloatAsState(
        targetValue = ui.voiceLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "eqLevel",
    )
    // Капсула на камере непрозрачная: дырка выреза должна в ней утонуть.
    val fill = if (onCamera) {
        Brush.verticalGradient(listOf(Color(0xFF15151A), Color(0xFF030304)))
    } else {
        Brush.verticalGradient(
            listOf(
                RoseSurface.copy(alpha = settings.islandOpacity),
                Color(0xFF09090B).copy(alpha = settings.islandOpacity),
            ),
        )
    }
    val rim = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (onCamera) 0.13f else 0.20f),
            Color.White.copy(alpha = 0.02f),
        ),
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, rim, shape),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Mascot(
                style = settings.islandStyle,
                size = mascotSize(settings.islandSize),
                emotion = ui.emotion,
                level = level,
                animate = settings.islandAnimate,
            )
            Spacer(Modifier.width(7.dp))
            when {
                thinking -> ThinkingDots(Modifier.size(width = 22.dp, height = 16.dp))
                live -> Equalizer(level, settings.islandAnimate, Modifier.size(width = 26.dp, height = 16.dp))
            }
            if (thinking || live) Spacer(Modifier.width(7.dp))
            AnimatedContent(
                targetState = ui.pillText,
                transitionSpec = {
                    (fadeIn(tween(160)) + slideInVertically { it / 3 }) togetherWith
                        (fadeOut(tween(110)) + slideOutVertically { -it / 3 })
                },
                modifier = Modifier.weight(1f),
                label = "pillText",
            ) { text ->
                Text(
                    text = text,
                    color = if (ui.notice.isNotBlank()) RoseAccentSoft else RoseInk,
                    fontSize = if (settings.islandSize == 0) 11.sp else 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (busy) {
                Spacer(Modifier.width(6.dp))
                RoundStop(26.dp) { actions.onStop() }
            }
        }
        if (thinking) {
            ThinkingRim(Modifier.matchParentSize())
        }
        if (ui.taskActive) {
            TaskLine(ui, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun Mascot(
    style: String,
    size: Dp,
    emotion: AvatarEmotion,
    level: Float,
    animate: Boolean,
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
            modifier = Modifier.size(size),
            update = { view ->
                when (view) {
                    is AvatarView -> view.setState(emotion, level, animate)
                    is MascotView -> view.setState(emotion, level, animate)
                }
            },
        )
    }
}

/** Эквалайзер из пяти полосок: высота от живой амплитуды микрофона. */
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
        val bars = 5
        val slot = size.width / bars
        val barWidth = slot * 0.44f
        for (index in 0 until bars) {
            val wave = 0.5f + 0.5f * sin(phase + index * 1.12f)
            val height = size.height * (0.16f + 0.84f * level * (0.30f + 0.70f * wave))
            drawRoundRect(
                color = if (index == 2) RoseAccentSoft else RoseAccent,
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

/** Переливание по контуру, как у Apple Intelligence, пока Rose думает. */
@Composable
private fun ThinkingRim(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "rim")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "rimAngle",
    )
    Canvas(modifier) {
        val stroke = 1.6.dp.toPx()
        val brush = Brush.sweepGradient(
            0f to RoseAccentSoft.copy(alpha = 0f),
            0.30f to RoseAccentSoft.copy(alpha = 0.06f),
            0.50f to RoseAccentSoft.copy(alpha = 0.95f),
            0.64f to RoseAccent.copy(alpha = 0.30f),
            1f to RoseAccentSoft.copy(alpha = 0f),
            center = center,
        )
        rotate(angle) {
            drawRoundRect(
                brush = brush,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius((size.height - stroke) / 2f),
                style = Stroke(width = stroke),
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

@Composable
private fun TaskLine(ui: IslandUi, modifier: Modifier) {
    val fraction = if (ui.taskMax > 0) ui.taskStep.toFloat() / ui.taskMax else 0f
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(Color.White.copy(alpha = 0.10f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(1.dp))
                .background(RoseAccent),
        )
    }
}

/**
 * Раскрытая карточка. Окно в этот момент полноэкранное, а карточка стартует
 * ровно из пилюли (позиция камеры) и пружиной дорастает до своего места.
 */
@Composable
private fun ExpandedIsland(ui: IslandUi, actions: IslandActions) {
    val settings = ui.settings
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val morph = remember { Animatable(if (settings.islandAnimate) 0f else 1f) }
    var draft by remember { mutableStateOf("") }

    LaunchedEffect(ui.closeRequested) {
        if (!ui.closeRequested) return@LaunchedEffect
        focus.clearFocus()
        if (settings.islandAnimate) {
            morph.animateTo(0f, spring(dampingRatio = 0.94f, stiffness = Spring.StiffnessMedium))
        } else {
            morph.snapTo(0f)
        }
        actions.onClosed()
    }

    LaunchedEffect(Unit) {
        if (settings.islandAnimate) {
            morph.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        } else {
            morph.snapTo(1f)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val progress = morph.value.coerceIn(0f, 1f)
        val cardWidth = minOf(panelWidth(settings.islandSize).dp, maxWidth - 24.dp)
        val pillTop = with(density) { ui.frame.pillTop.toDp() }
        val cutoutBottom = with(density) { ui.frame.cutoutBottom.toDp() }
        val cardTop = if (settings.islandCameraHome && ui.frame.cutoutBottom > 0) {
            cutoutBottom + 8.dp
        } else {
            pillTop + 6.dp
        }
        val cardMaxHeight = (maxHeight - cardTop - 14.dp).coerceAtLeast(120.dp)
        val cardLeft = (maxWidth - cardWidth) / 2
        val leftPx = with(density) { cardLeft.roundToPx() }
        val topPx = with(density) { cardTop.roundToPx() }
        val pillWidthPx = ui.frame.pillWidth.toFloat().coerceAtLeast(1f)
        val pillHeightPx = ui.frame.pillHeight.toFloat().coerceAtLeast(1f)
        // Скругление в процентах от меньшей стороны: в начале пути это капсула
        // (50%), в конце — карточка 10%. Так угол не «ломается» при масштабе.
        val shape = RoundedCornerShape(percent = (50f - 40f * progress).toInt().coerceIn(10, 50))
        val contentAlpha = ((progress - 0.48f) / 0.52f).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.34f * progress))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    if (!ui.closeRequested) actions.onClose()
                },
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx, topPx) }
                    .width(cardWidth)
                    .heightIn(max = cardMaxHeight)
                    .graphicsLayer {
                        val width = size.width.coerceAtLeast(1f)
                        val height = size.height.coerceAtLeast(1f)
                        val startX = (pillWidthPx / width).coerceIn(0.05f, 1f)
                        val startY = (pillHeightPx / height).coerceIn(0.05f, 1f)
                        scaleX = startX + (1f - startX) * progress
                        scaleY = startY + (1f - startY) * progress
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        translationX = ((ui.frame.pillLeft + pillWidthPx / 2f) - (leftPx + width / 2f)) * (1f - progress)
                        translationY = (ui.frame.pillTop - topPx) * (1f - progress)
                        alpha = 0.4f + 0.6f * progress
                    }
                    .clip(shape)
                    .background(Color(0xF40B0B0E))
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f)),
                        ),
                        shape = shape,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .graphicsLayer { alpha = contentAlpha },
                ) {
                    CardHeader(ui, actions)
                    ChatList(ui)
                    InputRow(
                        ui = ui,
                        draft = draft,
                        onDraft = { draft = it },
                        actions = actions,
                    )
                    if (ui.taskActive) {
                        TaskRow(ui)
                    }
                }
            }
        }
    }
}

@Composable
private fun CardHeader(ui: IslandUi, actions: IslandActions) {
    val settings = ui.settings
    val busy = ui.status != RoseStatus.IDLE || ui.taskActive || ui.notice.isNotBlank()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Mascot(
            style = settings.islandStyle,
            size = 34.dp,
            emotion = ui.emotion,
            level = ui.voiceLevel,
            animate = settings.islandAnimate,
        )
        Column(Modifier.weight(1f).padding(start = 9.dp, end = 6.dp)) {
            Text(
                text = "ROSE",
                color = RoseAccent,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp,
            )
            AnimatedContent(
                targetState = ui.pillText,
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
        if (busy) {
            RoundStop(28.dp) { actions.onStop() }
            Spacer(Modifier.width(4.dp))
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(percent = 50))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { actions.onClose() },
            contentAlignment = Alignment.Center,
        ) {
            Text("×", color = RoseMuted, fontSize = 19.sp)
        }
    }
}

@Composable
private fun ColumnScope.ChatList(ui: IslandUi) {
    val listState = rememberLazyListState()
    LaunchedEffect(ui.messages.size) {
        if (ui.messages.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(ui.messages.lastIndex) }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (ui.messages.isEmpty()) {
            item {
                Text(
                    text = "Скажи или напиши что угодно. Роуз поймёт.",
                    color = RoseMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
        items(ui.messages) { message ->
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
    val text = message.text.ifBlank { if (message.image != null) "[фото]" else "…" }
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

private fun mascotSize(index: Int): Dp = when (index.coerceIn(0, 2)) {
    0 -> 24.dp
    1 -> 30.dp
    else -> 38.dp
}

private fun panelWidth(index: Int): Int = when (index.coerceIn(0, 2)) {
    0 -> 292
    1 -> 330
    else -> 372
}
