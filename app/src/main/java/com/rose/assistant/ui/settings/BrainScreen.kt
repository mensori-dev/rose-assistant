package com.rose.assistant.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.data.ALL_MODEL_IDS
import com.rose.assistant.data.ModelOption
import com.rose.assistant.data.RECOMMENDED_MODELS
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.modelOption
import kotlinx.coroutines.launch

@Composable
fun BrainScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    var apiUrl by remember { mutableStateOf(settings.apiUrl) }
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var model by remember { mutableStateOf(settings.model) }
    var keyVisible by remember { mutableStateOf(false) }
    var showModels by remember { mutableStateOf(false) }
    var showAllModels by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val urlBad = apiUrl.isNotBlank() && !apiUrl.trim().startsWith("https://")

    SectionScaffold(title = "Мозги", onBack = onBack) {
        SectionTitle("Мозги")

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            API_PRESETS.forEach { preset ->
                PresetChip(label = preset.label) {
                    apiUrl = preset.url
                    model = preset.model
                    saved = false
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = apiUrl,
            onValueChange = {
                apiUrl = it
                saved = false
            },
            label = { Text("Адрес API") },
            placeholder = { Text("https://api.z.ai/api/paas/v4") },
            singleLine = true,
            isError = urlBad,
            supportingText = {
                when {
                    urlBad -> Text("Адрес должен начинаться с https://")
                    apiUrl.contains("ACCOUNT_ID") -> Text("Замени ACCOUNT_ID на свой Account ID из Cloudflare")
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = apiKey,
            onValueChange = {
                apiKey = it
                saved = false
            },
            label = { Text("Ключ API") },
            singleLine = true,
            visualTransformation = if (keyVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Next,
            ),
            trailingIcon = {
                IconButton(onClick = { keyVisible = !keyVisible }) {
                    Icon(
                        imageVector = if (keyVisible) {
                            Icons.Filled.VisibilityOff
                        } else {
                            Icons.Filled.Visibility
                        },
                        contentDescription = if (keyVisible) "Скрыть ключ" else "Показать ключ",
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(8.dp))

        ModelPickerRow(
            current = model,
            onClick = { showModels = true },
        )

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = model,
            onValueChange = {
                model = it
                saved = false
            },
            label = { Text("Модель") },
            placeholder = { Text("например: glm-4.7-flash") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )

        if (showModels) {
            AlertDialog(
                onDismissRequest = { showModels = false },
                title = { Text(if (showAllModels) "Все модели" else "Модели") },
                text = {
                    Column(Modifier.heightIn(max = 460.dp)) {
                        if (showAllModels) {
                            LazyColumn {
                                items(ALL_MODEL_IDS) { id ->
                                    val option = modelOption(id) ?: ModelOption(id, "")
                                    ModelOptionRow(
                                        option = option,
                                        selected = model == id,
                                        onSelect = {
                                            model = id
                                            saved = false
                                            showModels = false
                                        },
                                    )
                                }
                            }
                        } else {
                            LazyColumn {
                                items(RECOMMENDED_MODELS) { option ->
                                    ModelOptionRow(
                                        option = option,
                                        selected = model == option.id,
                                        onSelect = {
                                            model = option.id
                                            saved = false
                                            showModels = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAllModels = !showAllModels }) {
                        Text(
                            if (showAllModels) {
                                "Рекомендую"
                            } else {
                                "Все (${ALL_MODEL_IDS.size})"
                            },
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showModels = false }) { Text("Закрыть") }
                },
            )
        }

        SectionTitle("Проверка")

        Button(
            onClick = {
                if (apiUrl.isBlank() || model.isBlank()) {
                    testResult = "Заполни адрес API и модель."
                    return@Button
                }
                testing = true
                testResult = null
                scope.launch {
                    val draft = RoseSettings(
                        apiUrl = apiUrl.trim(),
                        apiKey = apiKey.trim(),
                        model = model.trim(),
                        personality = settings.personality,
                        voiceName = settings.voiceName,
                    )
                    try {
                        val reply = ChatClient().complete(
                            settings = draft,
                            history = listOf(
                                ChatMessage(
                                    role = "user",
                                    content = "Это проверка связи. Ответь одним коротким словом.",
                                ),
                            ),
                            sessionId = "ses_rose_settings_test",
                        )
                        testResult = "Связь есть. Rose ответила: $reply"
                    } catch (e: Exception) {
                        testResult = e.message ?: "Не получилось проверить связь."
                    } finally {
                        testing = false
                    }
                }
            },
            enabled = !testing,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Text(if (testing) "Проверяю…" else "Проверить связь")
        }

        if (testResult != null) {
            Text(
                text = testResult.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Button(
            onClick = {
                vm.saveSettings(
                    settings.copy(
                        apiUrl = apiUrl,
                        apiKey = apiKey,
                        model = model,
                    ),
                )
                saved = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
        ) {
            Text("Сохранить")
        }

        if (saved) {
            Text(
                text = "Сохранено. Можно возвращаться и говорить.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE86A8A),
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}
