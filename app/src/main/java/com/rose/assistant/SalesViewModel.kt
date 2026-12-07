package com.rose.assistant

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rose.assistant.automation.BatchPlanner
import com.rose.assistant.data.SalesRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.data.local.Approval
import com.rose.assistant.data.local.Batch
import com.rose.assistant.data.local.BatchItem
import com.rose.assistant.data.local.ChatMessageRow
import com.rose.assistant.data.local.FollowUp
import com.rose.assistant.data.local.Lead
import com.rose.assistant.data.local.LeadStatus
import com.rose.assistant.data.local.PlannedMessage
import com.rose.assistant.data.local.SalesCounts
import kotlinx.coroutines.launch
import java.util.UUID

class SalesViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SalesRepository(app)
    private val store = SettingsStore(app)
    private val planner = BatchPlanner()
    private val batchSession = "ses_rose_batch_" + UUID.randomUUID().toString().replace("-", "")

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

    var banner by mutableStateOf<String?>(null)
        private set

    init {
        refreshAll()
    }

    fun refreshAll() {
        leads = repo.listLeads(filterStatus, search)
        counts = repo.counts()
        followUps = repo.followUps()
        approvals = repo.pendingApprovals()
        batch = repo.latestBatch()
        items = batch?.let { repo.batchItems(it.id) } ?: emptyList()
    }

    fun setFilter(status: String?) {
        filterStatus = status
        leads = repo.listLeads(filterStatus, search)
    }

    fun updateSearch(query: String) {
        search = query
        leads = repo.listLeads(filterStatus, search)
    }

    fun dismissBanner() {
        banner = null
    }

    fun openLead(lead: Lead) {
        selectedLead = lead
        selectedMessages = repo.messages(lead.id)
    }

    fun closeLead() {
        selectedLead = null
        selectedMessages = emptyList()
    }

    fun setLeadStatus(lead: Lead, status: String) {
        repo.setStatus(lead.id, status)
        selectedLead = repo.lead(lead.id)
        refreshAll()
    }

    fun addLead(name: String, phone: String, city: String, niche: String) {
        if (name.isBlank()) {
            banner = "Имя компании обязательно."
            return
        }
        var digits = phone.filter { it.isDigit() }
        if (digits.length == 11 && digits.startsWith("8")) digits = "7" + digits.drop(1)
        if (digits.length == 10) digits = "7$digits"
        val normalized = digits.takeIf { it.length in 11..15 }
        repo.insertLead(name = name, phone = normalized, city = city, niche = niche, notes = "", source = "manual")
        refreshAll()
        banner = "Лид добавлен."
    }

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            try {
                val result = repo.importFrom(uri)
                refreshAll()
                banner = "Импорт: добавлено ${result.added}, пропущено ${result.skipped}."
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось импортировать."
            }
        }
    }

    fun exportTo(uri: Uri) {
        viewModelScope.launch {
            try {
                repo.exportTo(uri)
                banner = "База выгружена в файл."
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось выгрузить."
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
                if (!settings.isConfigured || settings.apiKey.isBlank()) {
                    banner = "Сначала заполни настройки API."
                    return@launch
                }
                val free = repo.nextLeads("wa", 7)
                if (free.isEmpty()) {
                    banner = "Свободных лидов нет. Импортируй базу или добавь вручную."
                    return@launch
                }
                val planned = free.map { lead ->
                    lead to planner.compose(settings, lead, batchSession)
                }
                repo.createBatch(
                    day = repo.todayKey(),
                    messages = planned.map { PlannedMessage(it.first.id, it.second) },
                )
                refreshAll()
                banner = "Партия готова: ${planned.size} сообщений."
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось собрать партию."
            } finally {
                generating = false
            }
        }
    }

    fun openChat(item: BatchItem): Boolean {
        val phone = item.leadPhone?.filter { it.isDigit() } ?: return false
        val text = Uri.encode(item.text)
        return openWhatsapp(phone, text)
    }

    fun openChatWith(phone: String?, text: String): Boolean {
        val digits = phone?.filter { it.isDigit() } ?: return false
        return openWhatsapp(digits, Uri.encode(text))
    }

    private fun openWhatsapp(digits: String, encodedText: String): Boolean = try {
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

    fun markItemSent(item: BatchItem) {
        repo.markOutbound(item.leadId, item.text, item.leadChannel)
        repo.updateBatchItem(item.id, "sent")
        refreshAll()
        banner = "Отмечено: ${item.leadName}."
    }

    fun skipItem(item: BatchItem) {
        repo.updateBatchItem(item.id, "skipped")
        refreshAll()
    }

    fun updateItemText(item: BatchItem, text: String) {
        repo.updateBatchItem(item.id, item.status, text)
        refreshAll()
    }

    fun approve(approval: Approval): Boolean {
        val sent = openChatWith(approval.leadPhone, approval.draft)
        if (sent) {
            repo.markOutbound(approval.leadId, approval.draft, approval.leadChannel)
            repo.setApprovalStatus(approval.id, "sent")
            refreshAll()
        }
        return sent
    }

    fun dismissApproval(approval: Approval) {
        repo.setApprovalStatus(approval.id, "skipped")
        refreshAll()
    }

    fun markContacted(lead: Lead) {
        setLeadStatus(lead, LeadStatus.CONTACTED)
    }

    fun followUpDone(lead: Lead) {
        repo.markFollowedUp(lead.id)
        refreshAll()
        banner = "Второй заход отложен на 3 дня: ${lead.name}."
    }
}
