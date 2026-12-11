package com.rose.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.rose.assistant.RoseViewModel
import com.rose.assistant.automation.RoseEyes
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.RowDivider
import com.rose.assistant.ui.components.RowItem
import com.rose.assistant.ui.components.SectionCard
import kotlinx.coroutines.launch

@Composable
fun EyesScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = vm.settings
    var eyesOn by remember { mutableStateOf(RoseEyes.isEnabled(context)) }
    val scope = rememberCoroutineScope()
    var health by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    fun check() {
        checking = true
        scope.launch {
            health = RoseEyes.health(context)
            checking = false
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        eyesOn = RoseEyes.isEnabled(context)
        check()
    }
    LaunchedEffect(Unit) { check() }

    SectionScaffold(title = "Экран и руки", onBack = onBack) {
        SectionTitle("Доступ")

        SectionCard {
            RowItem(
                title = if (eyesOn) "Доступ есть" else "Доступа нет",
                caption = if (eyesOn) {
                    "Открывает приложения, читает экран, нажимает и печатает по команде"
                } else {
                    "Без него не работают «проверь ВК», «нажми», «пролистай»"
                },
                icon = Icons.Filled.Visibility,
                showChevron = false,
            )
            RowDivider()
            RowItem(
                title = "Самопроверка",
                caption = if (checking) "Проверяю…" else (health ?: "Не запускалась"),
                icon = Icons.Filled.CheckCircle,
                showChevron = false,
            )
        }

        Spacer(Modifier.height(12.dp))
        PrimaryButton(
            text = if (eyesOn) "Настройки доступности" else "Включить доступ к экрану",
            onClick = { RoseEyes.openSettings(context) },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Проверить ещё раз",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF17171B))
                .clickable { check() }
                .padding(vertical = 12.dp),
        )

        SectionTitle("Если Android ругается")
        Text(
            text = "Если система пишет «Сервис работает некорректно», открой " +
                "переключатель Rose и включи заново. Причину падения я пишу в журнал, " +
                "его можно отправить из раздела «Помощь».",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 4.dp, top = 2.dp),
        )
        Text(
            text = "В списке служб найди Rose и включи. Android предупредит, что она " +
                "видит экран: так и есть, это и есть глаза.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 4.dp, top = 6.dp),
        )
        Text(
            text = "Своё название приложения: скажи «запомни: тикток это MargyT», " +
                "потом просто «открой тикток». Список того, что Rose видит: " +
                "«покажи приложения». Агент: «сделай на телефоне …», дальше она " +
                "сама читает экран и делает шаги.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 4.dp, top = 6.dp),
        )

        SwitchLine(
            label = "Понимать живые команды",
            checked = settings.smartCommands,
            onChange = { value ->
                vm.updateSettings { it.copy(smartCommands = value) }
            },
        )
        Text(
            text = "Тогда можно сказать как человеку: «напиши маме в ватсапе, что " +
                "опаздываю», «что мне написали в телеге», «открой тикток и пролистай 5». " +
                "Опасное всё равно спросит «да» или «нет». Выключено — Rose понимает " +
                "только короткие команды вроде «открой ютуб».",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 8.dp, top = 2.dp),
        )

        Spacer(Modifier.height(32.dp))
    }
}
