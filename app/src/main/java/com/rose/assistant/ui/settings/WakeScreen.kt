package com.rose.assistant.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.RowDivider
import com.rose.assistant.ui.components.RowItem
import com.rose.assistant.ui.components.SectionCard
import com.rose.assistant.ui.components.SwitchRow
import com.rose.assistant.voice.VoiceFiles
import com.rose.assistant.wake.WakeWordService
import kotlinx.coroutines.delay

@Composable
fun WakeScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    val context = LocalContext.current
    val modelReady = VoiceFiles.asrInstalled(context)
    // Живой статус: пока экран открыт, раз в секунду спрашиваем службу, что
    // она слышит. Так видно правду, а не догадку.
    var listening by remember { mutableStateOf(WakeWordService.isRunning()) }
    var heard by remember { mutableStateOf(WakeWordService.lastHeard()) }
    var triggers by remember { mutableStateOf(WakeWordService.triggerCount()) }
    var blocked by remember { mutableStateOf(WakeWordService.blockedReason()) }
    LaunchedEffect(settings.wakeEnabled) {
        while (true) {
            listening = WakeWordService.isRunning()
            heard = WakeWordService.lastHeard()
            triggers = WakeWordService.triggerCount()
            blocked = WakeWordService.blockedReason()
            delay(1_000L)
        }
    }

    SectionScaffold(title = "Слово «Роуз»", onBack = onBack) {
        SectionTitle("Слух")

        SectionCard {
            SwitchRow(
                title = "Слышать меня с любого экрана",
                caption = if (modelReady) {
                    "Модель готова. Скажи «Роза», даже если экран выключен."
                } else {
                    "Модель распознавания, около 28 МБ"
                },
                checked = settings.wakeEnabled,
                onChange = vm::setWakeEnabled,
                icon = Icons.Filled.GraphicEq,
            )
            RowDivider()
            RowItem(
                title = if (listening) "Слушаю прямо сейчас" else "Слух выключен",
                caption = if (listening) {
                    heard.takeIf { it.isNotBlank() }
                        ?.let { "Последнее: «$it». Позвала $triggers раз." }
                        ?: "Позови «Роза»"
                } else {
                    blocked.takeIf { it.isNotBlank() }
                        ?.let { "Причина: $it. Открой Rose, и снова начну слушать." }
                        ?: "Открой Rose, и я снова начну слушать."
                },
                icon = Icons.Filled.Mic,
                showChevron = false,
                trailing = {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                if (listening && settings.wakeEnabled) {
                                    Color(0xFF34C759)
                                } else {
                                    Color(0xFF4A4A52)
                                },
                            ),
                    )
                },
            )
        }

        if (!modelReady) {
            Spacer(Modifier.height(10.dp))
            val progress = vm.wakeProgress
            SectionCard {
                RowItem(
                    title = if (progress != null) {
                        "Скачиваю модель: ${(progress * 100).toInt()}%"
                    } else {
                        "Модель не скачана"
                    },
                    caption = vm.wakeError ?: "Около 28 МБ, без неё слух не работает",
                    showChevron = false,
                    trailing = if (progress == null) {
                        {
                            TextButton(
                                onClick = vm::downloadWakeModel,
                                colors = androidx.compose.material3.ButtonDefaults
                                    .textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    ),
                            ) { Text("Скачать") }
                        }
                    } else {
                        null
                    },
                )
            }
        }

        SectionTitle("Расход")
        Text(
            text = "Микрофон работает в фоне, это несколько процентов батареи в день. " +
                "Чтобы чат открывался поверх других приложений, нужно разрешение.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
        )
        PrimaryButton(
            text = "Разрешить поверх окон",
            onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            },
        )

        Spacer(Modifier.height(32.dp))
    }
}
