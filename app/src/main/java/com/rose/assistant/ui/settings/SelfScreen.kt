package com.rose.assistant.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.data.self.SelfStore

/**
 * «О Rose»: ядро и вкусы. Ядро постоянное, вкусы растут сами и здесь видны
 * честно: что она решила сама, что закреплено, что уже тускнеет.
 */
@Composable
fun SelfScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val canon = remember { SelfStore(context).canon() }
    val tastes = remember(vm.tasteRevision) { vm.tastes() }
    val now = System.currentTimeMillis()

    SectionScaffold(title = "О Rose", onBack = onBack) {
        SectionTitle("Ядро")
        Text(
            text = canon.trim().ifBlank { "Канон не загрузился." },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(16.dp))
        SectionTitle("Вкусы")
        Text(
            text = "Они складываются сами из её реплик: повторение, эмоция, защита. " +
                "Один новый вкус за 48 часов, в живой вечер можно второй. " +
                "Старые тускнеют через два месяца без упоминаний.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        )

        if (tastes.isEmpty()) {
            Text(
                text = "Пока пусто. Она ещё ничего о себе не решила.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            tastes.forEach { taste ->
                val faded = !taste.pinned &&
                    now - taste.lastAt > 60L * 24 * 60 * 60_000L
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = (if (taste.kind == "like") "Любит: " else "Не любит: ") +
                                taste.theme,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (faded) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                        Text(
                            text = buildString {
                                append(if (taste.source == "owner") "ты сказал" else "сама решила")
                                if (taste.pinned) append(", закреплено")
                                if (faded) append(", давно не вспоминала")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                    TextButton(onClick = { vm.pinTaste(taste.id, !taste.pinned) }) {
                        Text(if (taste.pinned) "Открепить" else "Закрепить")
                    }
                    TextButton(onClick = { vm.removeTaste(taste.id) }) {
                        Text("Убрать")
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            text = "Канон правится в файле knowledge/rose.md и обновляется кнопкой " +
                "в «Характере». Вкусы живут только на телефоне и в памяти Rose; " +
                "пароли и коды сюда не попадают.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(32.dp))
    }
}
