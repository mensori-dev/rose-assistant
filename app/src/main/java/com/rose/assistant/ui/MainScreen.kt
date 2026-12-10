package com.rose.assistant.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.rose.assistant.RoseStatus
import com.rose.assistant.UiMessage
import com.rose.assistant.data.ActionCard
import com.rose.assistant.data.AttachmentKind
import com.rose.assistant.data.AttachmentStore
import com.rose.assistant.data.MAX_ATTACHMENTS
import com.rose.assistant.data.PendingAttachment
import com.rose.assistant.data.fileExtension
import com.rose.assistant.data.modelOption
import com.rose.assistant.ui.theme.RoseBackgroundBrush
import com.rose.assistant.ui.theme.RoseBlood
import com.rose.assistant.ui.theme.RoseBloodDeep
import com.rose.assistant.ui.theme.RoseBloodSoft
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.sin

/** Строка ленты: либо разделитель дня, либо сообщение со своими границами группы. */
private sealed interface ChatRow {
    data class Day(val key: String, val label: String) : ChatRow
    data class Msg(
        val message: UiMessage,
        val first: Boolean,
        val last: Boolean,
        val answered: Boolean,
    ) : ChatRow
}

private fun dayKey(at: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = at }
    return "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
}

private fun dayLabel(at: Long, now: Long): String {
    val today = dayKey(now)
    val yesterday = dayKey(now - 24 * 60 * 60 * 1000L)
    val key = dayKey(at)
    if (key == today) return "сегодня"
    if (key == yesterday) return "вчера"
    val sameYear = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.YEAR) ==
        Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
    val pattern = if (sameYear) "d MMMM" else "d MMMM yyyy"
    return SimpleDateFormat(pattern, Locale("ru")).format(Date(at))
}

/**
 * Собирает ленту в стиле тг: дни разделителями, подряд идущие сообщения одного
 * автора в группы. Двойная галочка ставится, только если после сообщения
 * человека действительно был ответ Rose.
 */
private fun buildChatRows(messages: List<UiMessage>, now: Long): List<ChatRow> {
    if (messages.isEmpty()) return emptyList()
    val answered = HashSet<Long>()
    var roseAfter = false
    for (index in messages.indices.reversed()) {
        val message = messages[index]
        if (!message.fromUser) {
            roseAfter = true
        } else if (roseAfter) {
            answered += message.id
        }
    }

    fun at(message: UiMessage): Long = if (message.createdAt > 0L) message.createdAt else now
    fun kind(message: UiMessage): String = message.kind ?: "text"
    fun sameGroup(a: UiMessage, b: UiMessage): Boolean =
        a.fromUser == b.fromUser && kind(a) == kind(b) && dayKey(at(a)) == dayKey(at(b))

    val rows = ArrayList<ChatRow>(messages.size + 4)
    var currentDay = ""
    messages.forEachIndexed { index, message ->
        val key = dayKey(at(message))
        if (key != currentDay) {
            currentDay = key
            rows += ChatRow.Day(key, dayLabel(at(message), now))
        }
        val previous = messages.getOrNull(index - 1)
        val next = messages.getOrNull(index + 1)
        rows += ChatRow.Msg(
            message = message,
            first = previous == null || !sameGroup(previous, message),
            last = next == null || !sameGroup(message, next),
            answered = answered.contains(message.id),
        )
    }
    return rows
}

/** Круглая кнопка «вниз»: появляется, когда человек читает историю. */
@Composable
private fun DownToLatest(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color(0xFF1C1C22))
            .border(1.dp, Color(0x1AFFFFFF), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "↓",
            fontSize = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun MainScreen(
    status: RoseStatus,
    messages: List<UiMessage>,
    partial: String,
    banner: String?,
    pendingAttachments: List<PendingAttachment>,
    draft: String,
    onDraftChange: (String) -> Unit,
    level: Float,
    onMicTap: () -> Unit,
    onCancelListening: () -> Unit,
    onStopListening: () -> Unit,
    onStopAndSend: () -> Unit,
    onSendDraft: () -> Unit,
    onReact: (Long, String?) -> Unit,
    onOpenAction: (ActionCard) -> Unit,
    onAttachImages: (List<Uri>) -> Unit,
    onAttachFiles: (List<Uri>) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onClearAttachments: () -> Unit,
    model: String,
    onOpenModel: () -> Unit,
    onDismissBanner: () -> Unit,
    onPermissionDenied: () -> Unit,
) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onMicTap() else onPermissionDenied()
    }

    val imageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_ATTACHMENTS),
    ) { uris ->
        if (uris.isNotEmpty()) onAttachImages(uris)
    }
    val onPickImages: () -> Unit = {
        imageLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onAttachFiles(uris)
    }
    val onPickFiles: () -> Unit = {
        // Текст и код: PDF и бинарники сознательно не зовём, их всё равно не читаем.
        fileLauncher.launch(
            arrayOf(
                "text/*",
                "application/json",
                "application/xml",
                "application/javascript",
                "application/x-yaml",
                "application/x-sh",
                "application/octet-stream",
            ),
        )
    }

    val onMicClick: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) onMicTap() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    val listState = rememberLazyListState()
    val showTyping = status == RoseStatus.THINKING
    val now = remember(messages.size) { System.currentTimeMillis() }
    val rows = remember(messages, now) { buildChatRows(messages, now) }
    val itemCount = rows.size + if (showTyping) 1 else 0

    // У низа человек или ушёл читать историю: от этого зависит автоскролл.
    val atBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            last == null || last.index >= info.totalItemsCount - 2
        }
    }
    var followTail by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) followTail = !listState.canScrollForward
        }
    }
    var landed by remember { mutableStateOf(false) }
    LaunchedEffect(itemCount) {
        if (itemCount == 0) return@LaunchedEffect
        if (!landed) {
            // Первый показ: сразу к последнему сообщению, без анимации и рывка.
            listState.scrollToItem(itemCount - 1)
            landed = true
        } else if (followTail) {
            listState.animateScrollToItem(itemCount - 1)
        }
    }
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RoseBackgroundBrush),
    ) {
        // Мягкое рубиновое свечение сверху, когда Rose слушает или отвечает:
        // экран и островок читаются как одно живое существо.
        if (status != RoseStatus.IDLE) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(RoseBlood.copy(alpha = 0.12f), Color.Transparent),
                        ),
                    )
                    .align(Alignment.TopCenter),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp),
        ) {
            Header(
                status = status,
                level = level,
                model = model,
                lastReply = messages.lastOrNull { !it.fromUser }?.text.orEmpty(),
                onOpenModel = onOpenModel,
            )

            if (banner != null) {
                Banner(text = banner, onDismiss = onDismissBanner)
                Spacer(Modifier.height(6.dp))
            }

            if (messages.isEmpty() && !showTyping) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        RoseBloom(
                            status = status,
                            level = level,
                            modifier = Modifier.size(120.dp),
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = "Я Rose.",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.95f),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Спроси что угодно: подскажу, сделаю на телефоне, " +
                                "проверю обход.",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "скажи или напиши",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            letterSpacing = 1.5.sp,
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 6.dp),
                    ) {
                        items(
                            items = rows,
                            key = { row ->
                                when (row) {
                                    is ChatRow.Day -> "day-${row.key}"
                                    is ChatRow.Msg -> row.message.id
                                }
                            },
                        ) { row ->
                            when (row) {
                                is ChatRow.Day -> DayDivider(row.label)
                                is ChatRow.Msg -> MessageBubble(
                                    message = row.message,
                                    firstInGroup = row.first,
                                    lastInGroup = row.last,
                                    answered = row.answered,
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                                        placementSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    ),
                                    onReact = onReact,
                                    onOpenAction = onOpenAction,
                                )
                            }
                        }
                        if (showTyping) {
                            item(key = "typing") {
                                TypingBubble(modifier = Modifier.animateItem(fadeInSpec = tween(200)))
                            }
                        }
                    }

                    // Из глубины истории не дёргаем ленту, а предлагаем вернуться.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !atBottom && rows.isNotEmpty(),
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(120)),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 2.dp, bottom = 6.dp),
                    ) {
                        DownToLatest {
                            scope.launch {
                                listState.animateScrollToItem(itemCount - 1)
                            }
                        }
                    }
                }
            }

            Composer(
                draft = draft,
                onDraftChange = onDraftChange,
                canSend = (draft.isNotBlank() || pendingAttachments.isNotEmpty()) &&
                    status != RoseStatus.THINKING,
                status = status,
                partial = partial,
                pendingAttachments = pendingAttachments,
                level = level,
                onAttachImages = onPickImages,
                onAttachFiles = onPickFiles,
                onRemoveAttachment = onRemoveAttachment,
                onClearAttachments = onClearAttachments,
                onSend = onSendDraft,
                onMicClick = onMicClick,
                onCancelListening = onCancelListening,
                onStopListening = onStopListening,
                onStopAndSend = onStopAndSend,
            )
        }
    }
}

@Composable
private fun Header(
    status: RoseStatus,
    level: Float,
    model: String,
    lastReply: String,
    onOpenModel: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Color(0xFF141418)),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { ctx -> AvatarView(ctx) },
                update = { view ->
                    view.setState(
                        headerEmotion(status, lastReply),
                        if (status == RoseStatus.LISTENING || status == RoseStatus.SPEAKING) {
                            level
                        } else {
                            0f
                        },
                        animate = true,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.width(11.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Rose",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.96f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(
                    targetState = statusLabel(status),
                    label = "status",
                ) { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                }
                if (status == RoseStatus.LISTENING) {
                    Spacer(Modifier.width(8.dp))
                    LevelBars(level)
                }
            }
        }

        val option = modelOption(model)
        Text(
            text = buildString {
                append(model.ifBlank { "модель не выбрана" })
                if (option?.vision == true) append(" · видит фото")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            maxLines = 1,
            modifier = Modifier
                .widthIn(max = 130.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenModel)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun Composer(
    draft: String,
    onDraftChange: (String) -> Unit,
    canSend: Boolean,
    status: RoseStatus,
    partial: String,
    pendingAttachments: List<PendingAttachment>,
    level: Float,
    onAttachImages: () -> Unit,
    onAttachFiles: () -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onClearAttachments: () -> Unit,
    onSend: () -> Unit,
    onMicClick: () -> Unit,
    onCancelListening: () -> Unit,
    onStopListening: () -> Unit,
    onStopAndSend: () -> Unit,
) {
    var attachMenu by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
    ) {
        if (pendingAttachments.isNotEmpty()) {
            AttachmentStrip(
                attachments = pendingAttachments,
                onRemove = onRemoveAttachment,
                onClear = onClearAttachments,
            )
        }

        AnimatedVisibility(
            visible = partial.isNotBlank(),
            enter = fadeIn(tween(160)) + expandVertically(tween(180)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(140)),
        ) {
            Text(
                text = "«$partial»",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                maxLines = 2,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
            )
        }

        AnimatedContent(
            targetState = status == RoseStatus.LISTENING,
            transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(120)) },
            label = "composerMode",
        ) { listening ->
            if (listening) {
                ListeningPanel(
                    level = level,
                    onCancel = onCancelListening,
                    onStop = onStopListening,
                    onSend = onStopAndSend,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 8.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box {
                                IconButton(onClick = { attachMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Filled.AttachFile,
                                        contentDescription = "Приложить вложение",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            .copy(alpha = 0.8f),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                DropdownMenu(
                                    expanded = attachMenu,
                                    onDismissRequest = { attachMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Фото и снимки") },
                                        leadingIcon = {
                                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                                        },
                                        onClick = {
                                            attachMenu = false
                                            onAttachImages()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Текст и код") },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Description, contentDescription = null)
                                        },
                                        onClick = {
                                            attachMenu = false
                                            onAttachFiles()
                                        },
                                    )
                                }
                            }
                            BasicTextField(
                                value = draft,
                                onValueChange = onDraftChange,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(
                                    imeAction = ImeAction.Send,
                                    capitalization = KeyboardCapitalization.Sentences,
                                ),
                                keyboardActions = KeyboardActions(onSend = { onSend() }),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 12.dp),
                                decorationBox = { inner ->
                                    Box {
                                        if (draft.isBlank()) {
                                            Text(
                                                text = "Напиши Rose…",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    .copy(alpha = 0.55f),
                                            )
                                        }
                                        inner()
                                    }
                                },
                            )
                            MicButton(status = status, level = level, onClick = onMicClick)
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    SendButton(canSend = canSend, onClick = onSend)
                }
            }
        }
    }
}

/**
 * Полка выбранных вложений: миниатюры декодируются с inSampleSize,
 * у каждого чипа есть крестик, справа — счётчик лимита и «Убрать все».
 */
@Composable
private fun AttachmentStrip(
    attachments: List<PendingAttachment>,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
) {
    Column(modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Вложения ${attachments.size} из $MAX_ATTACHMENTS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onClear,
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text("Убрать все", style = MaterialTheme.typography.labelSmall)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(attachments, key = { _, item -> item.path }) { index, item ->
                AttachmentChip(item = item, onRemove = { onRemove(index) })
            }
        }
    }
}

@Composable
private fun AttachmentChip(item: PendingAttachment, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.size(64.dp)) {
        if (item.kind == AttachmentKind.IMAGE) {
            val bitmap = remember(item.path) {
                AttachmentStore.decodeSampled(item.path, 160)
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape),
                )
            } else {
                FileChip(item.name)
            }
        } else {
            FileChip(item.name)
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(2.dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.68f))
                .clickable { onRemove() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Убрать ${item.name}",
                tint = Color.White,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@Composable
private fun FileChip(name: String) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                shape = shape,
            )
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = fileExtension(name).uppercase().ifBlank { "FILE" },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

/**
 * Панель слушания как в OpenCode: слева отмена, по центру дорожка точек,
 * которая дышит от громкости, справа стоп и отправка.
 */
@Composable
private fun ListeningPanel(
    level: Float,
    onCancel: () -> Unit,
    onStop: () -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            border = BorderStroke(
                width = 1.dp,
                color = RoseBloodSoft.copy(alpha = 0.55f),
            ),
            modifier = Modifier.weight(1f),
        ) {
            Row(
                modifier = Modifier.padding(start = 4.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Отменить диктовку",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "СЛУШАЮ",
                        style = MaterialTheme.typography.labelSmall,
                        color = RoseBloodSoft,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    VoiceWave(
                        level = level,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp),
                    )
                }
                IconButton(onClick = onStop) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = "Остановить и оставить текст",
                        tint = Color(0xFFFFF1F3),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        SendButton(canSend = true, onClick = onSend)
    }
}

/**
 * Дорожка точек: тихо — почти ровная линия, громко — живые волны.
 * Уровень сглаживаем, чтобы точки не дёргались от каждого кадра.
 */
@Composable
private fun VoiceWave(level: Float, modifier: Modifier = Modifier) {
    val smoothed by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 110, easing = LinearEasing),
        label = "waveLevel",
    )
    val clock by rememberInfiniteTransition(label = "wave").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(900, easing = LinearEasing)),
        label = "waveClock",
    )
    Canvas(modifier = modifier) {
        val count = 11
        val step = size.width / (count + 1)
        val centerY = size.height / 2f
        for (index in 0 until count) {
            val envelope = 1f - kotlin.math.abs(index - (count - 1) / 2f) / count
            val phase = sin(clock * 6.28f + index * 0.85f) * 0.5f + 0.5f
            val y = centerY + (phase - 0.5f) * smoothed * size.height * 0.7f
            val radius = (1.6f + 3.2f * smoothed * envelope).dp.toPx()
            drawCircle(
                color = if (index % 2 == 0) RoseBlood else RoseBloodSoft,
                radius = radius.coerceAtLeast(1.2f.dp.toPx()),
                center = Offset(step * (index + 1), y),
            )
        }
    }
}

@Composable
private fun MicButton(status: RoseStatus, level: Float, onClick: () -> Unit) {
    val listening = status == RoseStatus.LISTENING
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "micPress",
    )
    val power = level.coerceIn(0f, 1f)
    val levelScale by animateFloatAsState(
        targetValue = 1f + power * 0.16f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
        label = "micLevel",
    )
    val scale = if (listening) levelScale else pressScale
    val gradient = if (listening) {
        Brush.linearGradient(listOf(RoseBloodSoft, RoseBlood))
    } else {
        Brush.linearGradient(listOf(Color(0xFF23232B), Color(0xFF17171D)))
    }
    val borderAlpha = if (listening) 0.35f + 0.5f * power else 0f

    Box(
        modifier = Modifier
            .scale(scale)
            .size(42.dp)
            .clip(CircleShape)
            .background(gradient)
            .border(
                width = 1.dp,
                color = RoseBloodSoft.copy(alpha = borderAlpha),
                shape = CircleShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (listening) Icons.Filled.Stop else Icons.Filled.Mic,
            contentDescription = if (listening) "Остановить и отправить" else "Говорить",
            tint = if (listening) Color(0xFFFFF1F3) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Живая шкала голоса: три столбика скачут от реальной громкости микрофона. */
@Composable
private fun LevelBars(level: Float) {
    val clock by rememberInfiniteTransition(label = "bars").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(900, easing = LinearEasing)),
        label = "barsClock",
    )
    val power = level.coerceIn(0f, 1f)
    Canvas(modifier = Modifier.size(width = 26.dp, height = 14.dp)) {
        val barWidth = size.width / 7f
        repeat(3) { index ->
            val phase = sin(clock * 6.28f + index * 2.1f) * 0.5f + 0.5f
            val height = (0.22f + 0.55f * power * phase + 0.12f * power) * size.height
            drawRoundRect(
                color = Color(0xFFFFA8B8).copy(alpha = 0.45f + 0.5f * power),
                topLeft = Offset(index * barWidth * 2f + barWidth * 0.35f, size.height - height),
                size = Size(barWidth * 0.9f, height),
                cornerRadius = CornerRadius(barWidth * 0.45f),
            )
        }
    }
}

@Composable
private fun SendButton(canSend: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "sendPress",
    )

    val background = if (canSend) {
        Brush.linearGradient(listOf(RoseBlood, RoseBloodDeep))
    } else {
        Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.surfaceVariant,
                MaterialTheme.colorScheme.surfaceVariant,
            ),
        )
    }

    Box(
        modifier = Modifier
            .scale(scale)
            .size(52.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = { if (canSend) onClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.ArrowUpward,
            contentDescription = "Отправить",
            tint = if (canSend) Color(0xFFFFF1F3) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun Banner(text: String, onDismiss: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Закрыть",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun statusLabel(status: RoseStatus): String = when (status) {
    RoseStatus.IDLE -> "на связи"
    RoseStatus.LISTENING -> "слушаю…"
    RoseStatus.THINKING -> "думаю…"
    RoseStatus.SPEAKING -> "говорю…"
}

private fun headerEmotion(status: RoseStatus, lastReply: String): AvatarEmotion = when (status) {
    RoseStatus.IDLE -> RoseFace.emotionOf(lastReply)
    RoseStatus.LISTENING -> AvatarEmotion.LISTENING
    RoseStatus.THINKING -> AvatarEmotion.THINKING
    RoseStatus.SPEAKING -> AvatarEmotion.TALKING
}
