package com.rose.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.SectionCard
import com.rose.assistant.data.VOICE_PIPER
import com.rose.assistant.data.VOICE_SYSTEM
import com.rose.assistant.voice.PiperEngine
import com.rose.assistant.voice.VoiceFiles
import java.util.Locale

@Composable
fun VoiceScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    var voiceName by remember { mutableStateOf(settings.voiceName) }
    var speechRate by remember { mutableStateOf(settings.speechRate) }
    var speechPitch by remember { mutableStateOf(settings.speechPitch) }
    var showSystemVoices by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val voices = rememberRuVoices()
    val context = LocalContext.current
    val piperReady = VoiceFiles.piperInstalled(context)
    val supertonicReady = VoiceFiles.supertonicInstalled(context)

    SectionScaffold(title = "Голос", onBack = onBack) {
        SectionTitle("Голос")

        if (PiperEngine.TEMPORARILY_DISABLED) {
            Text(
                text = "Живой голос временно выключен: первый синтез роняет приложение, " +
                    "чиню движок. Пока Rose говорит системным голосом.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
            )
        } else {
            VoiceRow(
                label = if (supertonicReady) {
                    "Rose, голос Supertonic"
                } else {
                    "Supertonic, не скачан"
                },
                selected = settings.voiceMode == VoiceFiles.VOICE_SUPERTONIC,
                onSelect = {
                    if (supertonicReady) vm.useSupertonicVoice() else vm.downloadSupertonicVoice()
                },
            )
            if (!supertonicReady) {
                val progress = vm.supertonicProgress
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (progress != null) {
                            "Скачиваю Supertonic: ${(progress * 100).toInt()}%"
                        } else {
                            "Новый русский голос, около 118 МБ. Живее Ирины."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (progress == null) {
                        TextButton(colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant), onClick = vm::downloadSupertonicVoice) { Text("Скачать") }
                    }
                }
                vm.supertonicError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }

            VoiceRow(
                label = if (piperReady) "Rose, живой голос (Ирина)" else "Ирина, не скачана",
                selected = settings.voiceMode == VOICE_PIPER,
                onSelect = {
                    if (piperReady) vm.usePiperVoice() else vm.downloadPiperVoice()
                },
            )
            if (!piperReady) {
                val progress = vm.voiceProgress
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (progress != null) {
                            "Скачиваю Ирину: ${(progress * 100).toInt()}%"
                        } else {
                            "Не скачана, весит около 60 МБ"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (progress == null) {
                        TextButton(colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant), onClick = vm::downloadPiperVoice) { Text("Скачать") }
                    }
                }
                vm.voiceError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }

        VoiceRow(
            label = "Системный Android",
            selected = settings.voiceMode == VOICE_SYSTEM,
            onSelect = vm::useSystemVoice,
        )

        TextButton(colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant), onClick = { showSystemVoices = !showSystemVoices }) {
            Text(if (showSystemVoices) "Скрыть системные голоса" else "Другие системные голоса")
        }
        if (showSystemVoices) {
            VoiceRow(
                label = "Системный голос по умолчанию",
                selected = voiceName.isBlank(),
                onSelect = {
                    voiceName = ""
                    saved = false
                },
            )
            voices.forEach { (name, label) ->
                VoiceRow(
                    label = label,
                    selected = voiceName == name,
                    onSelect = {
                        voiceName = name
                        saved = false
                    },
                )
            }
            if (voices.isEmpty()) {
                Text(
                    text = "Русские голоса не нашлись. Попробую ещё раз при следующем открытии.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        SectionCard {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Скорость",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f×", speechRate),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF17171B))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Slider(
                    value = speechRate,
                    onValueChange = {
                        speechRate = it
                        saved = false
                    },
                    valueRange = 0.7f..1.4f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFF4F4F6),
                        activeTrackColor = Color(0xFFF4F4F6),
                        inactiveTrackColor = Color(0xFF2A2A30),
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Тон",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = String.format(Locale.US, "%.2f×", speechPitch),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF17171B))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Slider(
                    value = speechPitch,
                    onValueChange = {
                        speechPitch = it
                        saved = false
                    },
                    valueRange = 0.85f..1.3f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFF4F4F6),
                        activeTrackColor = Color(0xFFF4F4F6),
                        inactiveTrackColor = Color(0xFF2A2A30),
                    ),
                )
            }
        }
        TextButton(colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant), 
            onClick = {
                speechPitch = 1.12f
                speechRate = 1.08f
                saved = false
            },
        ) {
            Text("Пресет «молодая»: тон 1.12, скорость 1.08")
        }

        TextButton(colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant), 
            onClick = {
                vm.previewVoice(
                    settings.copy(
                        voiceName = voiceName,
                        speechRate = speechRate,
                        speechPitch = speechPitch,
                    ),
                )
            },
        ) {
            Text(
                when (settings.voiceMode) {
                    VOICE_PIPER -> "Послушать Ирину"
                    VoiceFiles.VOICE_SUPERTONIC -> "Послушать Supertonic"
                    else -> "Послушать системный голос"
                },
            )
        }

        SectionTitle("Распознавание речи")

        SwitchLine(
            label = "Своё, без Google",
            checked = settings.offlineAsr,
            onChange = vm::setOfflineAsr,
        )
        if (!VoiceFiles.asrInstalled(context)) {
            val asrProgress = vm.asrProgress
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (asrProgress != null) {
                        "Скачиваю распознавание: ${(asrProgress * 100).toInt()}%"
                    } else {
                        "Модель около 22 МБ"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (asrProgress == null) {
                    TextButton(colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant), onClick = vm::downloadAsrModel) { Text("Скачать") }
                }
            }
            vm.asrError?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        } else {
            Text(
                text = "Работает на телефоне без интернета и без писков Google. " +
                    "После речи ждёт две секунды, потом текст падает в поле ввода.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (!settings.offlineAsr) {
            Text(
                text = "Сейчас слушает системный Google: он пикает на старте и может " +
                    "обрезать на полуслове. Включи «Своё», чтобы этого не было.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
            )
        }

        SectionTitle("Озвучка")

        SwitchLine(
            label = "Читать входящие вслух",
            checked = settings.readIncoming,
            onChange = vm::setReadIncoming,
        )
        SwitchLine(
            label = "Читать сводку вслух",
            checked = settings.readDigest,
            onChange = vm::setReadDigest,
        )
        SwitchLine(
            label = "Короткие фразы перед ответом",
            checked = settings.voiceGestures,
            onChange = vm::setVoiceGestures,
        )
        Text(
            text = "Пока Rose думает, она говорит «слушаю», «секунду» или «сейчас». " +
                "Это живые короткие фразы, а не пересказ ответа.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
        )
        SwitchLine(
            label = "Присылать утреннюю сводку",
            checked = settings.digestEnabled,
            onChange = vm::setDigestEnabled,
        )
        Text(
            text = "Сводка приходит сама в 9:00: партия, кому пора, напоминания " +
                "и заметки. Даже когда Rose закрыта.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 8.dp),
        )

        PrimaryButton(
            text = "Сохранить",
            onClick = {
                vm.saveSettings(
                    settings.copy(
                        voiceName = voiceName,
                        speechRate = speechRate,
                        speechPitch = speechPitch,
                    ),
                )
                saved = true
            },
            modifier = Modifier.padding(top = 16.dp),
        )

        if (saved) {
            Text(
                text = "Сохранено.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}
