package com.rose.assistant.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rose.assistant.UiMessage
import com.rose.assistant.data.ActionCard
import com.rose.assistant.data.AttachmentKind
import com.rose.assistant.data.AttachmentStore
import com.rose.assistant.ui.theme.RoseBlood
import com.rose.assistant.ui.theme.RoseBloodDeep
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Пузыри: её — тихий графит, свои — глубокий рубин. Никакого неона. */
private val IncomingBubble = Color(0xFF1D1D20)
private val OutgoingBubble = Color(0xFF4A121E)
private val OnOutgoing = Color(0xFFF7E9EC)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    message: UiMessage,
    modifier: Modifier = Modifier,
    firstInGroup: Boolean = true,
    lastInGroup: Boolean = true,
    answered: Boolean = false,
    onReact: (Long, String?) -> Unit = { _, _ -> },
    onOpenAction: (ActionCard) -> Unit = {},
) {
    if (message.kind == "note") {
        Text(
            text = message.text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            textAlign = TextAlign.Center,
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
        )
        return
    }
    if (!message.fromUser && message.kind == "report") {
        ReportBubble(message, modifier)
        return
    }
    if (!message.fromUser && message.kind == "action") {
        ActionBubble(message, onOpenAction, modifier)
        return
    }
    val fromUser = message.fromUser
    var pickerOpen by remember(message.id) { mutableStateOf(false) }
    // Внутри группы углы полные, хвостик остаётся только у последнего пузыря.
    val shape = RoundedCornerShape(
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomEnd = if (lastInGroup && fromUser) 5.dp else 16.dp,
        bottomStart = if (lastInGroup && !fromUser) 5.dp else 16.dp,
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = if (firstInGroup) 8.dp else 2.dp),
        horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (fromUser) Alignment.End else Alignment.Start) {
            if (pickerOpen) {
                ReactionPicker { emoji ->
                    pickerOpen = false
                    onReact(message.id, emoji)
                }
                Spacer(Modifier.height(4.dp))
            }

            // Свои сообщения — глубокий рубин, её — тихий графит. Без градиента
            // и без неона: цвет говорит, кто это, а не кричит.
            val backgroundModifier = if (fromUser) {
                Modifier.background(OutgoingBubble)
            } else {
                Modifier.background(IncomingBubble)
            }

            Box(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(shape)
                    .then(backgroundModifier)
                    .combinedClickable(
                        onClick = { pickerOpen = false },
                        onLongClick = { pickerOpen = !pickerOpen },
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Column {
                    val hasAttachments = message.attachments.isNotEmpty() ||
                        message.image != null
                    if (hasAttachments) {
                        AttachmentGallery(
                            message = message,
                            fromUser = fromUser,
                            textColor = if (fromUser) OnOutgoing else null,
                        )
                        if (message.text.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    if (message.text.isNotBlank()) {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (fromUser) {
                                OnOutgoing
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                    MessageMeta(
                        at = message.createdAt,
                        fromUser = fromUser,
                        answered = answered,
                    )
                }
            }

            message.reaction?.let { reaction ->
                Text(
                    text = reaction,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .padding(top = 3.dp, start = if (fromUser) 0.dp else 6.dp, end = if (fromUser) 6.dp else 0.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onReact(message.id, null) }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** Разделитель дней: тёмная пилюля по центру, как в тг. */
@Composable
fun DayDivider(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF161618))
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

/**
 * Время и галочки в правом нижнем углу пузыря. Одна галочка: отправлено.
 * Две: Rose уже ответила. Без выдуманного «прочитано», только факт.
 */
@Composable
private fun MessageMeta(at: Long, fromUser: Boolean, answered: Boolean) {
    if (at <= 0L) return
    val label = SimpleDateFormat("HH:mm", Locale("ru")).format(Date(at))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (fromUser) {
                OnOutgoing.copy(alpha = 0.62f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            },
        )
        if (fromUser) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = if (answered) "✓✓" else "✓",
                fontSize = 11.sp,
                color = OnOutgoing.copy(alpha = if (answered) 0.9f else 0.5f),
            )
        }
    }
}

/**
 * Карточка выполненного действия: тонкая рубиновая точка, подпись и переход
 * туда, где действие живёт. Не спрашивает разрешения, потому что действие
 * уже сделано: это след, а не предложение.
 */
@Composable
private fun ActionBubble(
    message: UiMessage,
    onOpen: (ActionCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val card = ActionCard.decode(message.payload) ?: return
    val kind = when (card.type) {
        "timer" -> "Таймер"
        "alarm" -> "Будильник"
        "note" -> "Заметка"
        "reminder" -> "Напоминание"
        else -> "Действие"
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onOpen(card) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Тонкая рубиновая черта вместо коробки: след Rose, а не кнопка.
            Box(
                Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(1.dp))
                    .background(RoseBlood),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = kind,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "›",
                fontSize = 22.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun AttachmentGallery(
    message: UiMessage,
    fromUser: Boolean,
    textColor: Color?,
) {
    val context = LocalContext.current
    val images = if (message.attachments.any { it.kind == AttachmentKind.IMAGE }) {
        message.attachments
            .filter { it.kind == AttachmentKind.IMAGE }
            .map { it.name to AttachmentStore.absolutePath(context, it) }
    } else {
        // Старые сообщения писали одно фото в image: показываем как раньше.
        message.image?.let { path -> listOf(File(path).name to path) }.orEmpty()
    }
    val files = message.attachments.filter { it.kind == AttachmentKind.TEXT }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (images.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.widthIn(max = 300.dp),
            ) {
                items(images, key = { it.second }) { (name, path) ->
                    val bitmap = remember(path) {
                        AttachmentStore.decodeSampled(path, 360)
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        FileTile(name, textColor, Modifier.size(96.dp))
                    }
                }
            }
        }
        files.forEach { item ->
            FileTile(item.name, textColor, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun FileTile(name: String, textColor: Color?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = if (textColor != null) 0.18f else 0.6f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "📄", fontSize = 15.sp)
        Spacer(Modifier.width(6.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            color = textColor ?: MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ReactionPicker(onPick: (String) -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.30f),
                RoundedCornerShape(16.dp),
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("вќ¤пёЏ", "рџ”Ґ", "рџЏ", "рџЊ№", "рџў").forEach { emoji ->
            Text(
                text = emoji,
                fontSize = 20.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onPick(emoji) }
                    .padding(horizontal = 7.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun TypingBubble(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
    ) {
        Row(
            modifier = Modifier
                .clip(
                    RoundedCornerShape(
                        topStart = 22.dp,
                        topEnd = 22.dp,
                        bottomEnd = 22.dp,
                        bottomStart = 8.dp,
                    ),
                )
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.30f),
                    RoundedCornerShape(
                        topStart = 22.dp,
                        topEnd = 22.dp,
                        bottomEnd = 22.dp,
                        bottomStart = 8.dp,
                    ),
                )
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val transition = rememberInfiniteTransition(label = "typing")
            repeat(3) { index ->
                val alpha by transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(
                            durationMillis = 450,
                            delayMillis = index * 150,
                            easing = LinearEasing,
                        ),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "dot$index",
                )
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(RoseBlood.copy(alpha = alpha)),
                )
            }
        }
    }
}

private data class ReportLine(val who: String, val app: String, val text: String)

private data class ReportView(
    val time: String,
    val events: List<ReportLine>,
    val waiting: List<String>,
    val silent: List<String>,
    val deep: String?,
)

private fun parseReport(message: UiMessage): ReportView {
    val payload = runCatching { JSONObject(message.payload.orEmpty()) }.getOrNull()
    val until = payload?.optLong("until", 0L) ?: 0L
    val time = if (until > 0) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(until))
    } else {
        ""
    }
    val events = ArrayList<ReportLine>()
    payload?.optJSONArray("events")?.let { array ->
        for (i in 0 until array.length()) {
            val json = array.optJSONObject(i) ?: continue
            events += ReportLine(
                who = json.optString("who").ifBlank { "Без имени" },
                app = json.optString("app"),
                text = json.optString("text"),
            )
        }
    }
    fun names(key: String): List<String> {
        val array = payload?.optJSONArray(key) ?: return emptyList()
        val result = ArrayList<String>()
        for (i in 0 until array.length()) {
            array.optString(i).takeIf { it.isNotBlank() }?.let { result += it }
        }
        return result
    }
    return ReportView(
        time = time,
        events = events,
        waiting = names("waiting"),
        silent = names("silent"),
        deep = payload?.optString("deep")?.takeIf { it.isNotBlank() && it != "null" },
    )
}

/** Карточка обхода: кто писал, кто ждёт ответа, кто молчит. */
@Composable
private fun ReportBubble(message: UiMessage, modifier: Modifier = Modifier) {
    val report = remember(message.id) { parseReport(message) }
    val shape = RoundedCornerShape(
        topStart = 22.dp,
        topEnd = 22.dp,
        bottomEnd = 22.dp,
        bottomStart = 8.dp,
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f), shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "ОБХОД",
                    style = MaterialTheme.typography.labelSmall,
                    color = RoseBlood,
                    letterSpacing = 2.sp,
                )
                if (report.time.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = report.time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (report.events.isNotEmpty()) {
                Text(
                    text = "Писали",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                report.events.take(4).forEach { event ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${event.who} · ${event.app}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "«${shorten(event.text, 70)}»",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (report.events.size > 4) {
                    Text(
                        text = "и ещё ${report.events.size - 4}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = "Новых сообщений не было",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (report.waiting.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Ждут ответа · ${report.waiting.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = report.waiting.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (report.silent.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Молчат · ${report.silent.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = report.silent.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            report.deep?.let { deep ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Экран: ${shorten(deep, 180)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "по уведомлениям и базе лидов",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

private fun shorten(text: String, limit: Int): String {
    val clean = text.replace(Regex("\\s+"), " ").trim()
    return if (clean.length <= limit) clean else clean.take(limit - 1) + "…"
}
