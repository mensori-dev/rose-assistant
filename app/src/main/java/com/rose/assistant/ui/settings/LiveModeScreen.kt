package com.rose.assistant.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.components.RowDivider
import com.rose.assistant.ui.components.SectionCard
import com.rose.assistant.ui.components.SwitchRow

@Composable
fun LiveModeScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings

    SectionScaffold(title = "Живой режим", onBack = onBack) {
        Text(
            text = "Rose смотрит на экран после каждого шага и говорит, что видит. " +
                "Для картинок нужна модель с пометкой «видит фото».",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )

        SectionTitle("Шаги")
        SectionCard {
            SwitchRow(
                title = "Озвучивать каждый шаг",
                checked = settings.narrateSteps,
                onChange = { value -> vm.updateSettings { it.copy(narrateSteps = value) } },
                icon = Icons.Filled.Bolt,
            )
            RowDivider()
            SwitchRow(
                title = "Смотреть на экран",
                caption = "Зрение после каждого действия",
                checked = settings.liveVision,
                onChange = { value -> vm.updateSettings { it.copy(liveVision = value) } },
                icon = Icons.Filled.Visibility,
            )
        }

        SectionTitle("Модель для зрения")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip("Как основная", settings.visionModel.isBlank()) {
                vm.updateSettings { it.copy(visionModel = "") }
            }
            visionModelIds().forEach { id ->
                ChoiceChip(id, settings.visionModel == id) {
                    vm.updateSettings { it.copy(visionModel = id) }
                }
            }
        }
        Text(
            text = "Если модель не видит картинки, Rose скажет и перейдёт на текст.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )

        Spacer(Modifier.height(32.dp))
    }
}
