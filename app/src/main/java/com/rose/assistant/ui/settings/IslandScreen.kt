package com.rose.assistant.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.RowDivider
import com.rose.assistant.ui.components.SectionCard
import com.rose.assistant.ui.components.SwitchRow
import com.rose.assistant.data.ISLAND_LIMIT
import com.rose.assistant.data.ISLAND_MINIMAL
import com.rose.assistant.data.ISLAND_ROSE
import com.rose.assistant.ui.AvatarEmotion
import com.rose.assistant.ui.AvatarView
import com.rose.assistant.ui.MascotView
import kotlin.math.roundToInt

@Composable
fun IslandScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    val context = LocalContext.current
    var overlayOn by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        overlayOn = Settings.canDrawOverlays(context)
    }

    SectionScaffold(title = "Островок и аватар", onBack = onBack) {
        SectionCard {
            MascotPreview(
                style = settings.islandStyle,
                sizeIndex = settings.islandSize,
                opacity = settings.islandOpacity,
                animate = settings.islandAnimate,
            )
            Text(
                text = "Пилюля с лицом Rose поверх приложений, садится на вырез камеры. " +
                    "Тап раскрывает мини-чат, во время задачи снизу полоска шага и стоп.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(6.dp))
            SwitchRow(
                title = "Показывать островок",
                checked = settings.islandEnabled,
                onChange = vm::setIslandEnabled,
            )
            RowDivider()
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = "Маскот",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                VoiceRow(
                    label = "Лимитоед (жук)",
                    selected = settings.islandStyle == ISLAND_LIMIT,
                    onSelect = { vm.updateSettings { it.copy(islandStyle = ISLAND_LIMIT) } },
                )
                VoiceRow(
                    label = "Rose (готическое лицо)",
                    selected = settings.islandStyle == ISLAND_ROSE,
                    onSelect = { vm.updateSettings { it.copy(islandStyle = ISLAND_ROSE) } },
                )
                VoiceRow(
                    label = "Минимал (значок)",
                    selected = settings.islandStyle == ISLAND_MINIMAL,
                    onSelect = { vm.updateSettings { it.copy(islandStyle = ISLAND_MINIMAL) } },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Размер",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("S", settings.islandSize == 0) {
                        vm.updateSettings { it.copy(islandSize = 0) }
                    }
                    ChoiceChip("M", settings.islandSize == 1) {
                        vm.updateSettings { it.copy(islandSize = 1) }
                    }
                    ChoiceChip("L", settings.islandSize == 2) {
                        vm.updateSettings { it.copy(islandSize = 2) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Прозрачность",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(settings.islandOpacity * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF17171B))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Slider(
                    value = settings.islandOpacity.coerceIn(0.6f, 1f),
                    onValueChange = { value ->
                        vm.updateSettings { it.copy(islandOpacity = value) }
                    },
                    valueRange = 0.6f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFF4F4F6),
                        activeTrackColor = Color(0xFFF4F4F6),
                        inactiveTrackColor = Color(0xFF2A2A30),
                    ),
                )
            }
        }

        SectionCard {
        SwitchLine(
            label = "Дом — фронтальная камера",
            checked = settings.islandCameraHome,
            onChange = { value ->
                vm.updateSettings { it.copy(islandCameraHome = value) }
            },
        )
        Text(
            text = "Пилюля смотрит в системный вырез камеры (DisplayCutout) и накрывает " +
                "его с запасом 2–3 dp. Вокруг выреза есть невидимый хитбокс: тап " +
                "рядом с камерой тоже раскрывает островок. Ниже три тонкие подкрутки, " +
                "если на твоём экране села не идеально.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 8.dp, top = 2.dp),
        )

        TrimSlider(
            label = "Левее / правее",
            value = settings.islandTrimX.toFloat(),
            range = -60f..60f,
            suffix = "dp",
        ) { value -> vm.updateSettings { it.copy(islandTrimX = value.toInt()) } }

        TrimSlider(
            label = "Выше / ниже",
            value = settings.islandTrimY.toFloat(),
            range = 0f..72f,
            suffix = "dp",
        ) { value -> vm.updateSettings { it.copy(islandTrimY = value.toInt()) } }

        TrimSlider(
            label = "Ширина пилюли",
            value = settings.islandPillWidth.toFloat(),
            range = 80f..150f,
            suffix = "dp",
        ) { value -> vm.updateSettings { it.copy(islandPillWidth = value.toInt()) } }

        SwitchLine(
            label = "Скрывать в покое (как на iPhone)",
            checked = settings.islandHideAtRest,
            onChange = { value ->
                vm.updateSettings { it.copy(islandHideAtRest = value) }
            },
        )
        Text(
            text = "В полном покое капсула ужимается в точку и гаснет. Выезжает " +
                "на голос, ответ, уведомление и задачу; тап по зоне камеры всё " +
                "равно раскрывает чат.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 8.dp, top = 2.dp),
        )
        SwitchLine(
            label = "Siri-свечение по контуру",
            checked = settings.islandGlow,
            onChange = { value ->
                vm.updateSettings { it.copy(islandGlow = value) }
            },
        )

        if (!settings.islandCameraHome) {
            Text(
                text = "Своё место",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "По горизонтали",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = settings.islandX.coerceIn(0f, 1f),
                    onValueChange = { value ->
                        vm.updateSettings { it.copy(islandX = value) }
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "По вертикали",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = settings.islandY.coerceIn(0f, 1f),
                    onValueChange = { value ->
                        vm.updateSettings { it.copy(islandY = value) }
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                )
            }
        }

        Text(
            text = "Сворачивать чат",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip("Никогда", settings.islandAutoHide == 0) {
                vm.updateSettings { it.copy(islandAutoHide = 0) }
            }
            ChoiceChip("5 с", settings.islandAutoHide == 5) {
                vm.updateSettings { it.copy(islandAutoHide = 5) }
            }
            ChoiceChip("15 с", settings.islandAutoHide == 15) {
                vm.updateSettings { it.copy(islandAutoHide = 15) }
            }
            ChoiceChip("60 с", settings.islandAutoHide == 60) {
                vm.updateSettings { it.copy(islandAutoHide = 60) }
            }
        }

        SwitchLine(
            label = "Показывать последний ответ",
            checked = settings.islandShowReply,
            onChange = { value ->
                vm.updateSettings { it.copy(islandShowReply = value) }
            },
        )
        SwitchLine(
            label = "Анимация маскота",
            checked = settings.islandAnimate,
            onChange = { value ->
                vm.updateSettings { it.copy(islandAnimate = value) }
            },
        )
        SwitchLine(
            label = "Жук гуляет сам (выкл — стоит на месте)",
            checked = settings.islandRoam,
            onChange = { value ->
                vm.updateSettings { it.copy(islandRoam = value) }
            },
        )
        SwitchLine(
            label = "Тихий контекст (ночь, видео, учёба)",
            checked = settings.islandAmbient,
            onChange = { value ->
                vm.updateSettings { it.copy(islandAmbient = value) }
            },
        )
        SwitchLine(
            label = "Тихие импульсы (напоминание за полчаса)",
            checked = settings.islandNudges,
            onChange = { value ->
                vm.updateSettings { it.copy(islandNudges = value) }
            },
        )
        SwitchLine(
            label = "Тактильный отклик",
            checked = settings.islandHaptics,
            onChange = { value ->
                vm.updateSettings { it.copy(islandHaptics = value) }
            },
        )
        }
        TextButton(
            onClick = {
                vm.updateSettings {
                    it.copy(
                        islandCameraHome = true,
                        islandX = 0.35f,
                        islandY = 0.05f,
                        islandTrimX = 0,
                        islandTrimY = 0,
                        islandWidthExtra = 0,
                        islandPillWidth = 104,
                        islandHideAtRest = false,
                        islandGlow = true,
                        islandAmbient = true,
                        islandNudges = true,
                        islandHaptics = true,
                    )
                }
            },
        ) {
            Text("Вернуть как было")
        }

        Text(
            text = "Лимит шагов агента",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip("10", settings.agentMaxSteps == 10) {
                vm.updateSettings { it.copy(agentMaxSteps = 10) }
            }
            ChoiceChip("30", settings.agentMaxSteps == 30) {
                vm.updateSettings { it.copy(agentMaxSteps = 30) }
            }
            ChoiceChip("100", settings.agentMaxSteps == 100) {
                vm.updateSettings { it.copy(agentMaxSteps = 100) }
            }
            ChoiceChip("Без лимита", settings.agentMaxSteps == -1) {
                vm.updateSettings { it.copy(agentMaxSteps = -1) }
            }
        }
        Text(
            text = "Без лимита: сторож остановит, если экран не меняется пять шагов " +
                "подряд или три раза повторяется одно и то же действие.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        )

        PrimaryButton(
            text = if (overlayOn) "Разрешение поверх окон есть" else "Разрешить поверх других окон",
            onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            },
            modifier = Modifier.padding(top = 10.dp),
        )
        Text(
            text = "Без этого разрешения островок не покажется. После выдачи вернись " +
                "в Rose: он поднимется сам.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        )

        Spacer(Modifier.height(32.dp))
    }
}

/** Ползунок подкрутки островка: подпись, ползунок и значение в dp. */
@Composable
private fun TrimSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    suffix: String,
    onChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFFF4F4F6),
                activeTrackColor = Color(0xFFF4F4F6),
                inactiveTrackColor = Color(0xFF2A2A30),
            ),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        )
        Text(
            text = "${value.roundToInt()}$suffix",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Превью маскота: тот же View, что рисует островок поверх приложений. */
@Composable
private fun MascotPreview(
    style: String,
    sizeIndex: Int,
    opacity: Float,
    animate: Boolean,
) {
    val side: Dp = when (sizeIndex.coerceIn(0, 2)) {
        0 -> 64.dp
        1 -> 88.dp
        else -> 112.dp
    }
    val label = when (style) {
        ISLAND_ROSE -> "Rose, готическое лицо"
        ISLAND_MINIMAL -> "Минимал, значок"
        else -> "Лимитоед, жук"
    }
    val sizeLabel = when (sizeIndex.coerceIn(0, 2)) {
        0 -> "размер S"
        1 -> "размер M"
        else -> "размер L"
    }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            key(style) {
                AndroidView(
                    factory = { ctx ->
                        val view: View = if (style == ISLAND_ROSE) {
                            AvatarView(ctx).also {
                                it.setState(AvatarEmotion.NEUTRAL, 0f, animate)
                            }
                        } else {
                            MascotView(ctx, if (style == ISLAND_MINIMAL) ISLAND_MINIMAL else ISLAND_LIMIT)
                                .also { it.setState(AvatarEmotion.NEUTRAL, 0f, animate) }
                        }
                        view.alpha = opacity.coerceIn(0.5f, 1f)
                        view
                    },
                    modifier = Modifier.size(side),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = "Так выглядит",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "$sizeLabel · ${(opacity * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        }
    }
}
