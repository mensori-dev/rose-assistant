package com.rose.assistant.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.rose.assistant.CrashLog
import com.rose.assistant.RoseViewModel
import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.automation.InstalledApps
import com.rose.assistant.automation.RoseEyes
import com.rose.assistant.automation.Scenario
import com.rose.assistant.automation.ScenarioSchedule
import com.rose.assistant.data.ALL_MODEL_IDS
import com.rose.assistant.data.ISLAND_LIMIT
import com.rose.assistant.data.ISLAND_MINIMAL
import com.rose.assistant.data.ISLAND_ROSE
import com.rose.assistant.data.ModelOption
import com.rose.assistant.data.RECOMMENDED_MODELS
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.VOICE_PIPER
import com.rose.assistant.data.VOICE_SYSTEM
import com.rose.assistant.data.modelOption
import com.rose.assistant.ui.theme.RoseBackgroundBrush
import com.rose.assistant.voice.PiperEngine
import com.rose.assistant.voice.VoiceFiles
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    val onSave = vm::saveSettings
    var apiUrl by remember { mutableStateOf(settings.apiUrl) }
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var model by remember { mutableStateOf(settings.model) }
    var personality by remember { mutableStateOf(settings.personality) }
    var voiceName by remember { mutableStateOf(settings.voiceName) }
    var speechRate by remember { mutableStateOf(settings.speechRate) }
    var speechPitch by remember { mutableStateOf(settings.speechPitch) }
    var keyVisible by remember { mutableStateOf(false) }
    var ghVisible by remember { mutableStateOf(false) }
    var githubToken by remember { mutableStateOf(settings.githubToken) }
    var githubRepo by remember { mutableStateOf(settings.githubRepo) }
    var githubBranch by remember { mutableStateOf(settings.githubBranch) }
    var saved by remember { mutableStateOf(false) }
    var memoryDraft by remember { mutableStateOf("") }
    var showVoice by remember { mutableStateOf(false) }
    var showIsland by remember { mutableStateOf(false) }
    var showSystemVoices by remember { mutableStateOf(false) }
    var showModels by remember { mutableStateOf(false) }
    var showAllModels by remember { mutableStateOf(false) }
    var showWatchApps by remember { mutableStateOf(false) }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    val voices = rememberRuVoices()
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val anchors = remember { mutableMapOf<String, BringIntoViewRequester>() }
    fun anchor(title: String): BringIntoViewRequester =
        anchors.getOrPut(title) { BringIntoViewRequester() }
    val piperReady = VoiceFiles.piperInstalled(context)
    val supertonicReady = VoiceFiles.supertonicInstalled(context)
    val kwsReady = VoiceFiles.kwsInstalled(context)
    val urlBad = apiUrl.isNotBlank() && !apiUrl.trim().startsWith("https://")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RoseBackgroundBrush),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Назад",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "Настройки",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "Мозги" to "Мозги",
                    "Голос" to "Голос",
                    "Живой" to "Живой режим",
                    "Обход" to "Сценарии",
                    "Память" to "Память",
                    "Напоминания" to "Напоминания",
                    "Экран" to "Экран и руки",
                    "Островок" to "Островок и аватар",
                    "Код" to "Код на телефоне",
                ).forEach { (label, title) ->
                    PresetChip(label) {
                        if (title == "Голос") showVoice = true
                        if (title == "Островок и аватар") showIsland = true
                        scope.launch { anchor(title).bringIntoView() }
                    }
                }
            }

            SectionTitle("Мозги", Modifier.bringIntoViewRequester(anchor("Мозги")))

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

            SectionTitle("Характер")

            OutlinedTextField(
                value = personality,
                onValueChange = {
                    personality = it
                    saved = false
                },
                label = { Text("Кто такая Rose") },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )

            CollapsibleHeader(
                text = "Голос",
                open = showVoice,
                onToggle = { showVoice = !showVoice },
                modifier = Modifier.bringIntoViewRequester(anchor("Голос")),
            )
            if (showVoice) {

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
                            TextButton(onClick = vm::downloadSupertonicVoice) { Text("Скачать") }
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
                            TextButton(onClick = vm::downloadPiperVoice) { Text("Скачать") }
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

            TextButton(onClick = { showSystemVoices = !showSystemVoices }) {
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Скорость",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = speechRate,
                    onValueChange = {
                        speechRate = it
                        saved = false
                    },
                    valueRange = 0.7f..1.4f,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                )
                Text(
                    text = String.format(Locale.US, "%.1f×", speechRate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Тон",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = speechPitch,
                    onValueChange = {
                        speechPitch = it
                        saved = false
                    },
                    valueRange = 0.85f..1.3f,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                )
                Text(
                    text = String.format(Locale.US, "%.2f×", speechPitch),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = {
                    speechPitch = 1.12f
                    speechRate = 1.08f
                    saved = false
                },
            ) {
                Text("Пресет «молодая»: тон 1.12, скорость 1.08")
            }

            TextButton(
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
            }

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
            if (!kwsReady) {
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
                            "Модель слова, около 6 МБ"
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
                    text = "Модель готова. Скажи «Роуз», даже если экран выключен.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = 8.dp),
                )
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

            SectionTitle("Живой режим", Modifier.bringIntoViewRequester(anchor("Живой режим")))

            Text(
                text = "Rose смотрит на экран после каждого шага и говорит, что видит. " +
                    "Для картинок нужна модель с пометкой «видит фото».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
            SwitchLine(
                label = "Озвучивать каждый шаг",
                checked = settings.narrateSteps,
                onChange = { value ->
                    vm.updateSettings { it.copy(narrateSteps = value) }
                },
            )
            SwitchLine(
                label = "Смотреть на экран (зрение)",
                checked = settings.liveVision,
                onChange = { value ->
                    vm.updateSettings { it.copy(liveVision = value) }
                },
            )
            Text(
                text = "Модель для зрения",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 8.dp),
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
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
            )

            SectionTitle("Память", Modifier.bringIntoViewRequester(anchor("Память")))

            Text(
                text = "Факты, которые Rose помнит между сессиями. Она подмешивает их " +
                    "в ответы, но не пересказывает без вопроса.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
            val facts = remember(vm.memoryRevision) { vm.memoryFacts() }
            facts.forEach { fact ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = fact,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                    )
                    TextButton(onClick = { vm.removeMemoryFact(fact) }) { Text("×") }
                }
            }
            if (facts.isEmpty()) {
                Text(
                    text = "Пока пусто. Скажи «запомни: …» или добавь ниже.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = memoryDraft,
                    onValueChange = { memoryDraft = it },
                    label = { Text("Новый факт") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        if (memoryDraft.isNotBlank()) {
                            vm.addMemoryFact(memoryDraft)
                            memoryDraft = ""
                        }
                    },
                ) {
                    Text("Запомнить")
                }
            }
            if (facts.isNotEmpty()) {
                TextButton(onClick = vm::clearMemory) { Text("Очистить память") }
            }

            SectionTitle("Напоминания", Modifier.bringIntoViewRequester(anchor("Напоминания")))

            Text(
                text = "Скажи «напомни в 18:30 купить хлеб», «напомни через час …», " +
                    "«каждый день в 8:00 …», «разбуди в 7:00» или «таймер на 10 минут». " +
                    "Напоминание придёт уведомлением и голосом, даже когда Rose закрыта.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Проговаривать голосом",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = settings.readReminders,
                    onCheckedChange = { enabled ->
                        vm.updateSettings { it.copy(readReminders = enabled) }
                    },
                )
            }
            val reminders = remember(vm.reminderRevision) { vm.reminders() }
            if (reminders.isEmpty()) {
                Text(
                    text = "Пока пусто.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                )
            }
            reminders.forEach { reminder ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = reminder.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                        )
                        Text(
                            text = vm.reminderLabel(reminder),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
                        )
                    }
                    TextButton(onClick = { vm.deleteReminder(reminder.id) }) { Text("×") }
                }
            }
            if (reminders.isNotEmpty()) {
                TextButton(onClick = vm::deleteAllReminders) { Text("Убрать все") }
            }

            SectionTitle("Сценарии", Modifier.bringIntoViewRequester(anchor("Сценарии")))

            val scenarios = remember(vm.scenarioRevision) { vm.scenarios() }
            val business = scenarios.firstOrNull { it.type == "inbox" }
            if (business == null) {
                Text(
                    text = "Деловой обход заведётся сам при следующем запуске Rose.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier.padding(start = 8.dp),
                )
            } else {
                Text(
                    text = "Обход читает уведомления выбранных приложений и говорит, кто " +
                        "написал и кто ждёт ответа. Скажи «проверяй каждые 30 минут с 9 до 22» " +
                        "или «чек», если надо прямо сейчас.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Деловой обход",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = business.enabled,
                        onCheckedChange = { vm.setScenarioEnabled(business.id, it) },
                    )
                }
                Text(
                    text = "Интервал: ${business.intervalLabel()}, ${business.windowLabel()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(15, 30, 60, 120).forEach { minutes ->
                        val label = if (minutes % 60 == 0) "${minutes / 60} ч" else "$minutes мин"
                        PresetChip(if (business.intervalMinutes == minutes) "✓ $label" else label) {
                            vm.setScenarioSchedule(
                                business.id,
                                minutes,
                                business.windowStart,
                                business.windowEnd,
                            )
                        }
                    }
                }

                var windowStart by remember(business.id, business.windowStart) {
                    mutableStateOf(Scenario.formatMinutes(business.windowStart))
                }
                var windowEnd by remember(business.id, business.windowEnd) {
                    mutableStateOf(Scenario.formatMinutes(business.windowEnd))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = windowStart,
                        onValueChange = { windowStart = it },
                        label = { Text("с") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = windowEnd,
                        onValueChange = { windowEnd = it },
                        label = { Text("до") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val start = ScenarioSchedule.parseClock(windowStart)
                            val end = ScenarioSchedule.parseClock(windowEnd)
                            if (start != null && end != null) {
                                vm.setScenarioSchedule(
                                    business.id,
                                    business.intervalMinutes,
                                    start,
                                    end,
                                )
                            }
                        },
                    ) {
                        Text("Ок")
                    }
                }
                Text(
                    text = "Окно дня: ночью обход не шумит. 00:00 и 24:00 это круглосуточно.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Полный проход по экрану",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Открывает мессенджеры и Quark. Только когда телефон " +
                                "разблокирован, и тратит лимит модели.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
                    Switch(
                        checked = business.deepPass,
                        onCheckedChange = { vm.setScenarioDeepPass(business.id, it) },
                    )
                }
                Button(
                    onClick = { vm.runScenarioNow(business.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                ) {
                    Text("Запустить обход сейчас")
                }
                TextButton(onClick = { showWatchApps = true }) {
                    Text("Приложения, чьи уведомления читать")
                }
                val monitored = remember(vm.settings.monitorPackages) { vm.monitoredPackages() }
                val installed = remember { InstalledApps.all(context) }
                Text(
                    text = monitored.map { pkg ->
                        installed.firstOrNull { it.packageName == pkg }?.label ?: pkg
                    }.sorted().joinToString(", ").ifBlank { "Ничего не выбрано." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = 8.dp),
                )
                business.lastRunAt?.let { ranAt ->
                    Text(
                        text = "Последний раз: ${Scenario.formatTime(ranAt)}" +
                            (business.lastResult.takeIf { it.isNotBlank() }
                                ?.let { " · ${it.take(120)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                    )
                }

                if (showWatchApps) {
                    var selected by remember { mutableStateOf(vm.monitoredPackages()) }
                    val applications = remember {
                        InstalledApps.all(context).sortedBy { it.label.lowercase(Locale.ROOT) }
                    }
                    AlertDialog(
                        onDismissRequest = { showWatchApps = false },
                        title = { Text("Чьи уведомления читать") },
                        text = {
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 420.dp)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                applications.forEach { app ->
                                    val checked = app.packageName in selected
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selected = if (checked) {
                                                    selected - app.packageName
                                                } else {
                                                    selected + app.packageName
                                                }
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(checked = checked, onCheckedChange = null)
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(start = 8.dp),
                                        )
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    vm.setMonitorPackages(selected)
                                    showWatchApps = false
                                },
                            ) {
                                Text("Готово")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showWatchApps = false }) { Text("Отмена") }
                        },
                    )
                }
            }

            SectionTitle("Экран и руки", Modifier.bringIntoViewRequester(anchor("Экран и руки")))

            var eyesOn by remember { mutableStateOf(RoseEyes.isEnabled(context)) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                eyesOn = RoseEyes.isEnabled(context)
            }
            Text(
                text = if (eyesOn) {
                    "Доступ есть. Rose по команде открывает любое приложение, читает экран, " +
                        "нажимает, печатает, листает и отправляет. Сама, без команды, " +
                        "ничего не делает."
                } else {
                    "Сейчас Rose не видит экран. Без этого не работают «проверь ВК», " +
                        "«прочитай экран», «нажми …», «напиши в поле …», «пролистай 10»."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 8.dp),
            )
            Button(
                onClick = { RoseEyes.openSettings(context) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                Text(if (eyesOn) "Настройки доступности" else "Открыть настройки доступности")
            }
            Text(
                text = "В списке служб найди Rose и включи. Android предупредит, что она " +
                    "видит экран: так и есть, это и есть глаза.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
            )
            Text(
                text = "Своё название приложения: скажи «запомни: тикток это MargyT», " +
                    "потом просто «открой тикток». Список того, что Rose видит: " +
                    "«покажи приложения». Агент: «сделай на телефоне …», дальше она " +
                    "сама читает экран и делает шаги.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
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

            CollapsibleHeader(
                text = "Островок и аватар",
                open = showIsland,
                onToggle = { showIsland = !showIsland },
                modifier = Modifier.bringIntoViewRequester(anchor("Островок и аватар")),
            )
            if (showIsland) {

            var overlayOn by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                overlayOn = Settings.canDrawOverlays(context)
            }
            Text(
                text = "Пилюля с лицом Rose поверх любых приложений: статус, её ответ и " +
                    "поле команды. Тап по островку раскрывает ввод и микрофон, команда " +
                    "уходит в тот же чат, приложение открывать не надо.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
            SwitchLine(
                label = "Показывать островок",
                checked = settings.islandEnabled,
                onChange = vm::setIslandEnabled,
            )

            Text(
                text = "Маскот",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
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

            Text(
                text = "Размер",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Прозрачность",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = settings.islandOpacity.coerceIn(0.6f, 1f),
                    onValueChange = { value ->
                        vm.updateSettings { it.copy(islandOpacity = value) }
                    },
                    valueRange = 0.6f..1f,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                )
                Text(
                    text = "${(settings.islandOpacity * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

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
            TextButton(
                onClick = {
                    vm.updateSettings { it.copy(islandX = 0.35f, islandY = 0.05f) }
                },
            ) {
                Text("Сбросить позицию островка")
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

            Button(
                onClick = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                Text(
                    if (overlayOn) "Разрешение поверх окон есть" else "Разрешить поверх других окон",
                )
            }
            Text(
                text = "Без этого разрешения островок не покажется. После выдачи вернись " +
                    "в Rose: он поднимется сам.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
            )
            }

            SectionTitle("Код на телефоне", Modifier.bringIntoViewRequester(anchor("Код на телефоне")))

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
                        TextButton(onClick = vm::downloadAsrModel) { Text("Скачать") }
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
                            personality = personality,
                            voiceName = voiceName,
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
                    onSave(
                        settings.copy(
                            apiUrl = apiUrl,
                            apiKey = apiKey,
                            model = model,
                            personality = personality,
                            voiceName = voiceName,
                            speechRate = speechRate,
                            speechPitch = speechPitch,
                            githubToken = githubToken.trim(),
                            githubRepo = githubRepo.trim(),
                            githubBranch = githubBranch.trim().ifBlank { "main" },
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

            SectionTitle("Если что-то сломалось")

            Text(
                text = "Rose ведёт журнал на телефоне: озвучка, микрофон, падения. " +
                    "Если что-то не работает, отправь его, и я разберусь без кабеля.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
            TextButton(
                onClick = {
                    val log = CrashLog.readTail(context)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Rose: лог")
                        putExtra(Intent.EXTRA_TEXT, log.ifBlank { "Лог пуст." })
                    }
                    context.startActivity(Intent.createChooser(send, "Отправить лог"))
                },
            ) {
                Text("Отправить лог")
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SwitchLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun CollapsibleHeader(
    text: String,
    open: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text.uppercase() + if (open) "  ▾" else "  ▸",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        letterSpacing = 2.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .clickable(onClick = onToggle)
            .padding(top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        letterSpacing = 2.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier.padding(top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun VoiceRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(
                    width = 1.5.dp,
                    color = if (selected) Color(0xFFE86A8A) else MaterialTheme.colorScheme.outline,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE86A8A)),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ModelPickerRow(current: String, onClick: () -> Unit) {
    val option = modelOption(current)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Модель",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                )
                Text(
                    text = current.ifBlank { "не выбрана" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!option?.note.isNullOrBlank()) {
                    Text(
                        text = option?.note.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
            if (option?.vision == true) VisionBadge("видит фото")
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Выбрать",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE86A8A),
            )
        }
    }
}

@Composable
private fun ModelOptionRow(option: ModelOption, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color(0xFFE86A8A),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.id,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (option.note.isNotBlank()) {
                Text(
                    text = option.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                )
            }
        }
        when {
            option.blind -> VisionBadge("без фото")
            option.vision -> VisionBadge("видит фото")
        }
    }
}

@Composable
private fun VisionBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFFE86A8A).copy(alpha = 0.14f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFE86A8A),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

private data class ApiPreset(val label: String, val url: String, val model: String)

private val API_PRESETS = listOf(
    ApiPreset("OpenCode Go", "https://opencode.ai/inference/go/openai/v1", "deepseek-v4.1-flash"),
    ApiPreset("Z.ai · бесплатно", "https://api.z.ai/api/paas/v4", "glm-4.7-flash"),
    ApiPreset("AITUNNEL", "https://api.aitunnel.ru/v1", "gpt-4o-mini"),
    ApiPreset(
        "Cloudflare",
        "https://api.cloudflare.com/client/v4/accounts/ACCOUNT_ID/ai/v1",
        "@cf/zai-org/glm-4.7-flash",
    ),
)

private fun visionModelIds(): List<String> =
    ALL_MODEL_IDS
        .mapNotNull { modelOption(it) }
        .filter { it.vision }
        .map { it.id }
        .distinct()

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.primary
        },
        modifier = Modifier
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
            )
            .border(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = if (selected) 1f else 0.45f),
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun PresetChip(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun rememberRuVoices(): List<Pair<String, String>> {
    val context = LocalContext.current
    var voices by remember { mutableStateOf(listOf<Pair<String, String>>()) }

    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val list = runCatching {
                    engine?.voices
                        ?.toList()
                        .orEmpty()
                        .filter { it.locale.language == "ru" }
                        .map { voice -> voice.name to "${voice.locale.displayName} · ${voice.name}" }
                        .distinctBy { it.first }
                        .sortedBy { it.second }
                }.getOrDefault(emptyList())
                voices = list.take(14)
            }
        }
        onDispose {
            engine.shutdown()
        }
    }

    return voices
}
