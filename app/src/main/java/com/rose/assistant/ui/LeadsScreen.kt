package com.rose.assistant.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rose.assistant.SalesViewModel
import com.rose.assistant.data.local.ChatMessageRow
import com.rose.assistant.data.local.Lead
import com.rose.assistant.data.local.LeadStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val leadFilters = listOf(
    null to "Все",
    LeadStatus.NEW to "Новые",
    LeadStatus.CONTACTED to "Написали",
    LeadStatus.REPLIED to "Ответили",
    LeadStatus.WORKING to "В работе",
    LeadStatus.REFUSED to "Отказ",
)

@Composable
fun LeadsScreen(vm: SalesViewModel, onBack: () -> Unit = {}) {
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { vm.importFrom(it) }
    }
    val csvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        uri?.let { vm.exportCsvTo(it) }
    }

    val selected = vm.selectedLead
    BackHandler(enabled = selected != null) { vm.closeLead() }
    if (selected != null) {
        LeadDetailScreen(vm, selected, vm.selectedMessages)
        return
    }

    var addDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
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
            Text(
                text = "Лиды",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                Icon(Icons.Filled.FileUpload, contentDescription = "Импорт базы", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { csvLauncher.launch("rose-leads.csv") }) {
                Icon(
                    Icons.Filled.FileDownload,
                    contentDescription = "Экспорт таблицы",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { addDialog = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Добавить лида", tint = MaterialTheme.colorScheme.primary)
            }
        }

        if (vm.banner != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = vm.banner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    )
                    TextButton(onClick = vm::dismissBanner) { Text("Ок") }
                }
            }
        }

        Text(
            text = "свободно ${vm.counts.free} · написали ${vm.counts.contacted} · ответили ${vm.counts.replied} · ждут ${vm.counts.pendingApprovals}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 6.dp),
        )

        OutlinedTextField(
            value = vm.search,
            onValueChange = vm::updateSearch,
            placeholder = { Text("Поиск по названию, нише, городу") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            leadFilters.forEach { (status, label) ->
                LeadFilterChip(label = label, selected = vm.filterStatus == status) {
                    vm.setFilter(status)
                }
            }
        }

        if (vm.leads.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Пока пусто. Импортируй базу из 2ГИС или добавь лида вручную.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 110.dp),
            ) {
                items(vm.leads, key = { it.id }) { lead ->
                    LeadCard(lead) { vm.openLead(lead) }
                }
            }
        }
    }

    if (addDialog) {
        AddLeadDialog(
            onDismiss = { addDialog = false },
            onAdd = { name, phone, city, niche ->
                vm.addLead(name, phone, city, niche)
                addDialog = false
            },
        )
    }
}

@Composable
private fun LeadFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun LeadCard(lead: Lead, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = lead.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOf(lead.niche, lead.city, lead.phone.orEmpty())
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = channelLabel(lead.channel),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = leadStatusLabel(lead.status),
                    style = MaterialTheme.typography.labelSmall,
                    color = when (lead.status) {
                        LeadStatus.REPLIED, LeadStatus.WORKING -> Color(0xFF9CCC8F)
                        LeadStatus.REFUSED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun LeadDetailScreen(vm: SalesViewModel, lead: Lead, messages: List<ChatMessageRow>) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = vm::closeLead) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = lead.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        val meta = listOf(lead.niche, lead.city, lead.phone.orEmpty(), lead.site)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                LeadStatus.NEW to "новый",
                LeadStatus.CONTACTED to "написали",
                LeadStatus.REPLIED to "ответил",
                LeadStatus.WORKING to "в работе",
                LeadStatus.REFUSED to "отказ",
            ).forEach { (status, label) ->
                LeadFilterChip(label = label, selected = lead.status == status) {
                    vm.setLeadStatus(lead, status)
                }
            }
        }

        Button(
            onClick = { vm.openChatWith(lead.phone, "") },
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        ) {
            Text("Открыть чат в WhatsApp")
        }

        if (messages.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Переписки пока нет.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 110.dp),
            ) {
                items(messages, key = { it.id }) { message ->
                    LeadMessageBubble(message)
                }
            }
        }
    }
}

@Composable
private fun LeadMessageBubble(message: ChatMessageRow) {
    val fromUs = message.direction == "out"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (fromUs) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (fromUs) Alignment.End else Alignment.Start) {
            Text(
                text = formatTime(message.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (fromUs) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (fromUs) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun AddLeadDialog(onDismiss: () -> Unit, onAdd: (String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var niche by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый лид") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Компания") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Телефон") }, singleLine = true)
                OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("Город") }, singleLine = true)
                OutlinedTextField(value = niche, onValueChange = { niche = it }, label = { Text("Ниша") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(name, phone, city, niche) }) { Text("Добавить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

fun leadStatusLabel(status: String): String = when (status) {
    LeadStatus.NEW -> "новый"
    LeadStatus.CONTACTED -> "написали"
    LeadStatus.REPLIED -> "ответил"
    LeadStatus.WORKING -> "в работе"
    LeadStatus.REFUSED -> "отказ"
    LeadStatus.DEAD -> "мёртвый"
    else -> status
}

private fun channelLabel(channel: String): String = if (channel == "vk") "ВК" else "WA"

private fun formatTime(millis: Long): String =
    SimpleDateFormat("dd.MM HH:mm", Locale.forLanguageTag("ru")).format(Date(millis))
