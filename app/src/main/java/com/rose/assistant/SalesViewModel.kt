package com.rose.assistant

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rose.assistant.automation.BatchPlanner
import com.rose.assistant.automation.FollowUpScheduler
import com.rose.assistant.automation.FollowUpService
import com.rose.assistant.data.PhoneUtils
import com.rose.assistant.data.SalesRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.data.local.Approval
import com.rose.assistant.data.local.Batch
import com.rose.assistant.data.local.BatchItem
import com.rose.assistant.data.local.Channels
import com.rose.assistant.data.local.ChatMessageRow
import com.rose.assistant.data.local.FollowUp
import com.rose.assistant.data.local.JournalRow
import com.rose.assistant.data.local.Lead
import com.rose.assistant.data.local.LeadStatus
import com.rose.assistant.data.local.PlannedMessage
import com.rose.assistant.data.local.SalesCounts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class SalesViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SalesRepository(app)
    private val store = SettingsStore(app)
    private val planner = BatchPlanner()
    private val batchSession = "ses_rose_batch_" + UUID.randomUUID().toString().replace("-", "")
    private var searchJob: Job? = null

    var leads by mutableStateOf<List<Lead>>(emptyList())
        private set
    var filterStatus by mutableStateOf<String?>(null)
        private set
    var search by mutableStateOf("")
        private set

    var selectedLead by mutableStateOf<Lead?>(null)
        private set
    var selectedMessages by mutableStateOf<List<ChatMessageRow>>(emptyList())
        private set

    var batch by mutableStateOf<Batch?>(null)
        private set
    var items by mutableStateOf<List<BatchItem>>(emptyList())
        private set
    var generating by mutableStateOf(false)
        private set

    var counts by mutableStateOf(SalesCounts(0, 0, 0, 0, 0, 0, 0, 0, 0))
        private set
    var followUps by mutableStateOf<List<FollowUp>>(emptyList())
        private set
    var approvals by mutableStateOf<List<Approval>>(emptyList())
        private set

    /** Что сегодня ушло наружу: партия, автоответы, ручные отправки. */
    var journal by mutableStateOf<List<JournalRow>>(emptyList())
        private set

    /** День, за который собран последний снимок: партия «на сегодня» или вчерашняя. */
    var today by mutableStateOf("")
        private set

    /** Вечерний второй заход включён. */
    var followUpAuto by mutableStateOf(store.load().followUpAuto)
        private set

    val batchIsToday: Boolean
        get() = batch?.day == today

    val batchSent: Int
        get() = items.count { it.status == "sent" }

    var banner by mutableStateOf<String?>(null)
        private set

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch { refresh() }
    }

    private data class Snapshot(
        val leads: List<Lead>,
        val counts: SalesCounts,
        val followUps: List<FollowUp>,
        val approvals: List<Approval>,
        val batch: Batch?,
        val items: List<BatchItem>,
        val journal: List<JournalRow>,
        val today: String,
    )

    /** Всё чтение из базы уходит на IO: на главном потоке остаются только снимки состояния. */
    private suspend fun refresh() {
        val snapshot = withContext(Dispatchers.IO) {
            val batch = repo.latestBatch()
            Snapshot(
                leads = repo.listLeads(filterStatus, search),
                counts = repo.counts(),
                followUps = repo.followUps(),
                approvals = repo.pendingApprovals(),
                batch = batch,
                items = batch?.let { repo.batchItems(it.id) } ?: emptyList(),
                journal = repo.outboundToday(),
                today = repo.todayKey(),
            )
        }
        leads = snapshot.leads
        counts = snapshot.counts
        followUps = snapshot.followUps
        approvals = snapshot.approvals
        batch = snapshot.batch
        items = snapshot.items
        journal = snapshot.journal
        today = snapshot.today
        followUpAuto = store.load().followUpAuto
    }

    fun setFilter(status: String?) {
        filterStatus = status
        searchJob?.cancel()
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { repo.listLeads(filterStatus, search) }
            leads = list
        }
    }

    /** Поиск с задержкой: не дёргаем базу на каждый символ. */
    fun updateSearch(query: String) {
        search = query
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(250)
            val list = withContext(Dispatchers.IO) { repo.listLeads(filterStatus, search) }
            leads = list
        }
    }

    fun dismissBanner() {
        banner = null
    }

    fun openLead(lead: Lead) {
        selectedLead = lead
        selectedMessages = emptyList()
        viewModelScope.launch {
            val messages = withContext(Dispatchers.IO) { repo.messages(lead.id) }
            if (selectedLead?.id == lead.id) selectedMessages = messages
        }
    }

    fun closeLead() {
        selectedLead = null
        selectedMessages = emptyList()
    }

    fun setLeadStatus(lead: Lead, status: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repo.setStatus(lead.id, status)
                repo.lead(lead.id)
            }
            selectedLead = updated
            refresh()
        }
    }

    fun addLead(name: String, phone: String, city: String, niche: String) {
        if (name.isBlank()) {
            banner = "Имя компании обязательно."
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.insertLead(
                    name = name,
                    phone = PhoneUtils.normalize(phone),
                    city = city,
                    niche = niche,
                    notes = "",
                    source = "manual",
                )
            }
            refresh()
            banner = "Лид добавлен."
        }
    }

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { repo.importFrom(uri) }
                refresh()
                banner = "Импорт: добавлено ${result.added}, пропущено ${result.skipped}."
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось импортировать."
            }
        }
    }

    fun exportTo(uri: Uri) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repo.exportTo(uri) }
                banner = "База выгружена в файл."
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось выгрузить."
            }
        }
    }

    fun exportCsvTo(uri: Uri) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repo.exportCsvTo(uri) }
                banner = "Таблица выгружена. Открой её в Google Таблицах или Excel."
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось выгрузить таблицу."
            }
        }
    }

    /**
     * Журнал отправок одним текстовым файлом: дата · канал · имя · текст.
     * Так «кого уже contacted» видно глазами и его можно скинуть на компьютер.
     */
    fun exportJournalTo(uri: Uri) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val rows = repo.outboundJournal()
                    val stamp = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("ru"))
                    val lines = rows.asReversed().joinToString("\n") { row ->
                        val channel = when (row.channel) {
                            Channels.VK -> "ВК"
                            else -> "WhatsApp"
                        }
                        val text = row.text.replace('\n', ' ')
                        "${stamp.format(Date(row.createdAt))} · $channel · ${row.leadName} · $text"
                    }
                    val header = "Журнал отправок Rose · выгружено ${stamp.format(Date())}" +
                        " · записей: ${rows.size}"
                    val content = (header + "\n\n" + lines).trim() + "\n"
                    val output = getApplication<Application>().contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Файл не открылся.")
                    output.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                }
                banner = "Журнал выгружен: contacted-файл готов."
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось выгрузить журнал."
            }
        }
    }

    fun generateBatch() {
        if (generating) return
        generating = true
        banner = null
        viewModelScope.launch {
            try {
                val settings = store.load()
                if (!settings.isConfigured) {
                    banner = "Сначала заполни настройки API."
                    return@launch
                }
                val free = withContext(Dispatchers.IO) { repo.nextLeads("wa", 7) }
                if (free.isEmpty()) {
                    banner = "Свободных лидов нет. Импортируй базу или добавь вручную."
                    return@launch
                }
                // Один упавший запрос не должен уносить всю партию: подставляем заготовку.
                val planned = free.map { lead ->
                    val text = runCatching { planner.compose(settings, lead, batchSession) }
                        .getOrElse { planner.fallback(lead) }
                    lead.id to text
                }
                withContext(Dispatchers.IO) {
                    repo.createBatch(
                        day = repo.todayKey(),
                        messages = planned.map { PlannedMessage(it.first, it.second) },
                    )
                }
                refresh()
                banner = "Партия готова: ${planned.size} сообщений."
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось собрать партию."
            } finally {
                generating = false
            }
        }
    }

    fun openChat(item: BatchItem): Boolean {
        if (item.leadPhone.isNullOrBlank()) {
            banner = "У этого лида нет телефона."
            return false
        }
        return openWhatsapp(PhoneUtils.digits(item.leadPhone), Uri.encode(item.text))
    }

    fun openChatWith(phone: String?, text: String): Boolean {
        if (phone.isNullOrBlank()) {
            banner = "У этого лида нет телефона."
            return false
        }
        return openWhatsapp(PhoneUtils.digits(phone), Uri.encode(text))
    }

    private fun openWhatsapp(digits: String, encodedText: String): Boolean {
        if (digits.length < 10) {
            banner = "Телефон лида не похож на номер."
            return false
        }
        return try {
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://wa.me/$digits?text=$encodedText"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
            true
        } catch (e: Exception) {
            banner = "Не нашла WhatsApp на телефоне."
            false
        }
    }

    fun markItemSent(item: BatchItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.markOutbound(item.leadId, item.text, item.leadChannel)
                repo.updateBatchItem(item.id, "sent")
            }
            refresh()
            banner = "Отмечено: ${item.leadName}."
        }
    }

    fun skipItem(item: BatchItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.updateBatchItem(item.id, "skipped") }
            refresh()
        }
    }

    fun updateItemText(item: BatchItem, text: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.updateBatchItem(item.id, item.status, text) }
            refresh()
        }
    }

    fun approve(approval: Approval) {
        if (!openChatWith(approval.leadPhone, approval.draft)) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.markOutbound(approval.leadId, approval.draft, approval.leadChannel)
                repo.setApprovalStatus(approval.id, "sent")
            }
            refresh()
        }
    }

    fun dismissApproval(approval: Approval) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.setApprovalStatus(approval.id, "skipped")
                // Пропущенный второй заход не должен возвращаться завтра тем же утром.
                if (approval.reason == "Второй заход") repo.postponeFollowUp(approval.leadId)
            }
            refresh()
        }
    }

    fun markContacted(lead: Lead) {
        setLeadStatus(lead, LeadStatus.CONTACTED)
    }

    fun followUpDone(lead: Lead) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.markFollowedUp(lead.id) }
            refresh()
            banner = "Второй заход отложен на 3 дня: ${lead.name}."
        }
    }

    /** Переключатель в «Отчётах»: вечерние черновики сами или только по кнопке. */
    fun updateFollowUpAuto(enabled: Boolean) {
        followUpAuto = enabled
        store.save(store.load().copy(followUpAuto = enabled))
        FollowUpScheduler.ensureScheduled(getApplication())
        banner = if (enabled) {
            "Второй заход включён: в 18:30 черновики придут в «Ждут решения»."
        } else {
            "Второй заход выключен. Список молчунов остался в «Отчётах»."
        }
    }

    /** Кнопка «Собрать сейчас»: те же черновики, не дожидаясь 18:30. */
    fun generateFollowUpsNow() {
        try {
            ContextCompat.startForegroundService(
                getApplication(),
                Intent(getApplication(), FollowUpService::class.java).putExtra("manual", true),
            )
            banner = "Собираю второй заход…"
        } catch (e: Exception) {
            banner = "Не получилось запустить: ${e.message ?: "ошибка"}."
        }
    }
}
