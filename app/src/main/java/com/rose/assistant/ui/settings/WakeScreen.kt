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
import com.rose.assistant.RoseViewModel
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
        SectionTitle("Слово «Роуз»")

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Слышать меня с любого экрана",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = settings.wakeEnabled,
                onCheckedChange = vm::setWakeEnabled,
            )
        }
        if (!modelReady) {
            val progress = vm.wakeProgress
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (progress != null) {
                        "Скачиваю модель: ${(progress * 100).toInt()}%"
                    } else {
                        "Модель распознавания, около 28 МБ"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (progress == null) {
                    TextButton(onClick = vm::downloadWakeModel) { Text("Скачать") }
                }
            }
            vm.wakeError?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        } else {
            Text(
                text = "Модель готова. Скажи «Роза», даже если экран выключен.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 8.dp),
            )
        }

        // Честный статус: человек должен видеть, слушает Rose или нет, а не
        // догадываться по тишине. После перезагрузки Android иногда не даёт
        // микрофон до первого открытия приложения, и об этом сказано прямо.
        if (settings.wakeEnabled && modelReady) {
            Text(
                text = if (listening) {
                    "Слушаю прямо сейчас."
                } else {
                    "Слух сейчас выключен" +
                        blocked.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty() +
                        ". Открой Rose, и я снова начну слушать."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (listening) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
            )
            if (heard.isNotBlank()) {
                Text(
                    text = "Последнее, что слышала: «$heard». Позвала: $triggers раз.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                )
            }
        }
        Text(
            text = "Микрофон работает в фоне, это несколько процентов батареи в день. " +
                "Чтобы чат открывался поверх других приложений, нужно разрешение.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        )
        TextButton(
            onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            },
        ) {
            Text("Разрешить поверх окон")
        }

        Spacer(Modifier.height(32.dp))
    }
}
