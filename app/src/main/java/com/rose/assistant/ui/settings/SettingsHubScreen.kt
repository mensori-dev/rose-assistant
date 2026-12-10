package com.rose.assistant.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.theme.RoseBackgroundBrush
import com.rose.assistant.ui.theme.RoseBlood
import com.rose.assistant.ui.theme.RoseBloodDeep

enum class SettingsSection {
    HUB,
    BRAIN,
    VOICE,
    CHARACTER,
    WAKE,
    LIVE,
    MEMORY,
    SCHEDULE,
    REMINDERS,
    SCENARIOS,
    EYES,
    PLACE,
    SELF,
    ISLAND,
    CODE,
    TROUBLE,
}

/** Хаб настроек: раздел открывается отдельным экраном, назад ведёт в хаб. */
@Composable
fun SettingsHubScreen(
    vm: RoseViewModel,
    onBack: () -> Unit,
    initialSection: SettingsSection = SettingsSection.HUB,
) {
    var section by remember { mutableStateOf(initialSection) }

    BackHandler(enabled = section != SettingsSection.HUB) {
        section = SettingsSection.HUB
    }

    AnimatedContent(
        targetState = section,
        transitionSpec = {
            fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
                fadeOut(tween(140, easing = FastOutSlowInEasing))
        },
        label = "settingsSection",
        modifier = Modifier.fillMaxSize(),
    ) { current ->
        val toHub = { section = SettingsSection.HUB }
        when (current) {
            SettingsSection.HUB -> HubBody(
                onBack = onBack,
                onOpen = { section = it },
            )
            SettingsSection.BRAIN -> BrainScreen(vm, onBack = toHub)
            SettingsSection.VOICE -> VoiceScreen(vm, onBack = toHub)
            SettingsSection.CHARACTER -> CharacterScreen(vm, onBack = toHub)
            SettingsSection.WAKE -> WakeScreen(vm, onBack = toHub)
            SettingsSection.LIVE -> LiveModeScreen(vm, onBack = toHub)
            SettingsSection.MEMORY -> MemoryScreen(vm, onBack = toHub)
            SettingsSection.SCHEDULE -> ScheduleScreen(vm, onBack = toHub)
            SettingsSection.REMINDERS -> RemindersScreen(vm, onBack = toHub)
            SettingsSection.SCENARIOS -> ScenariosScreen(vm, onBack = toHub)
            SettingsSection.EYES -> EyesScreen(vm, onBack = toHub)
            SettingsSection.PLACE -> PlaceScreen(vm, onBack = toHub)
            SettingsSection.SELF -> SelfScreen(vm, onBack = toHub)
            SettingsSection.ISLAND -> IslandScreen(vm, onBack = toHub)
            SettingsSection.CODE -> CodeScreen(vm, onBack = toHub)
            SettingsSection.TROUBLE -> TroubleScreen(vm, onBack = toHub)
        }
    }
}

private data class HubEntry(
    val title: String,
    val caption: String,
    val icon: ImageVector,
    val section: SettingsSection,
)

private val HUB_ENTRIES = listOf(
    HubEntry("Мозги", "модель и API", Icons.Filled.Psychology, SettingsSection.BRAIN),
    HubEntry("Голос", "Supertonic, Ирина, системный", Icons.Filled.RecordVoiceOver, SettingsSection.VOICE),
    HubEntry("Характер", "кто такая Rose", Icons.Filled.Favorite, SettingsSection.CHARACTER),
    HubEntry("Слово «Роуз»", "зов с любого экрана", Icons.Filled.GraphicEq, SettingsSection.WAKE),
    HubEntry("Живой режим", "комментарии шагов", Icons.Filled.Bolt, SettingsSection.LIVE),
    HubEntry("Память", "факты между сессиями", Icons.Filled.Memory, SettingsSection.MEMORY),
    HubEntry("Расписание", "пары ЧКТ и группа", Icons.Filled.CalendarMonth, SettingsSection.SCHEDULE),
    HubEntry("Напоминания", "будильники и таймеры", Icons.Filled.Notifications, SettingsSection.REMINDERS),
    HubEntry("Сценарии", "деловой обход", Icons.Filled.Autorenew, SettingsSection.SCENARIOS),
    HubEntry("Экран и руки", "доступность", Icons.Filled.Visibility, SettingsSection.EYES),
    HubEntry("Место", "дом, работа, рядом", Icons.Filled.LocationOn, SettingsSection.PLACE),
    HubEntry("О Rose", "канон и вкусы", Icons.Filled.Favorite, SettingsSection.SELF),
    HubEntry("Островок и аватар", "маскот поверх приложений", Icons.Filled.Wallpaper, SettingsSection.ISLAND),
    HubEntry("Код на телефоне", "GitHub и APK", Icons.Filled.Code, SettingsSection.CODE),
    HubEntry("Если сломалось", "отправить лог", Icons.Filled.BugReport, SettingsSection.TROUBLE),
)

@Composable
private fun HubBody(onBack: () -> Unit, onOpen: (SettingsSection) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RoseBackgroundBrush),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF17171A))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Назад",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Настройки",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            Text(
                text = "Всё, из чего собрана Rose: мозги, голос, характер и руки.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(bottom = 18.dp),
            )

            // Три группы вместо пятнадцати отдельных коробок: меньше шума, яснее.
            HubGroup(HUB_ENTRIES.subList(0, 6), onOpen)
            Spacer(Modifier.height(16.dp))
            HubGroup(HUB_ENTRIES.subList(6, 11), onOpen)
            Spacer(Modifier.height(16.dp))
            HubGroup(HUB_ENTRIES.subList(11, HUB_ENTRIES.size), onOpen)

            Spacer(Modifier.height(110.dp))
        }
    }
}

@Composable
private fun HubGroup(entries: List<HubEntry>, onOpen: (SettingsSection) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF101013)),
    ) {
        entries.forEachIndexed { index, entry ->
            HubRow(entry) { onOpen(entry.section) }
            if (index != entries.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 60.dp)
                        .height(1.dp)
                        .background(Color(0x12FFFFFF)),
                )
            }
        }
    }
}

@Composable
private fun HubRow(entry: HubEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color(0xFF1A1A1E)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = entry.caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.size(18.dp),
        )
    }
}
