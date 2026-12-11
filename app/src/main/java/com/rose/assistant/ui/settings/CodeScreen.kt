package com.rose.assistant.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.components.PrimaryButton

@Composable
fun CodeScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    var githubToken by remember { mutableStateOf(settings.githubToken) }
    var githubRepo by remember { mutableStateOf(settings.githubRepo) }
    var githubBranch by remember { mutableStateOf(settings.githubBranch) }
    var ghVisible by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    SectionScaffold(title = "Код на телефоне", onBack = onBack) {
        SectionTitle("Код на телефоне")

        Text(
            text = "Rose правит файлы в GitHub и запускает сборку APK в Actions. " +
                "Нужен токен с правами Contents и Actions (запись). " +
                "Задача ставится командой: «код добавь кнопку…».",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
        )
        OutlinedTextField(
            value = githubToken,
            onValueChange = {
                githubToken = it
                saved = false
            },
            label = { Text("Токен GitHub") },
            singleLine = true,
            visualTransformation = if (ghVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = { ghVisible = !ghVisible }) {
                    Icon(
                        imageVector = if (ghVisible) {
                            Icons.Filled.VisibilityOff
                        } else {
                            Icons.Filled.Visibility
                        },
                        contentDescription = if (ghVisible) "Скрыть" else "Показать",
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = githubRepo,
            onValueChange = {
                githubRepo = it
                saved = false
            },
            label = { Text("Репозиторий") },
            placeholder = { Text("mensori-dev/rose-assistant") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
        OutlinedTextField(
            value = githubBranch,
            onValueChange = {
                githubBranch = it
                saved = false
            },
            label = { Text("Ветка") },
            placeholder = { Text("main") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
        Text(
            text = "Команды: «собери приложение», «статус сборки», " +
                "«установи апк». Токен хранится только на телефоне.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        )

        PrimaryButton(
            text = "Сохранить",
            onClick = {
                vm.saveSettings(
                    settings.copy(
                        githubToken = githubToken.trim(),
                        githubRepo = githubRepo.trim(),
                        githubBranch = githubBranch.trim().ifBlank { "main" },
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
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}
