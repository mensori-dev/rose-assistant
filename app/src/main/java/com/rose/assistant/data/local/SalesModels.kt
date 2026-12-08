package com.rose.assistant.data.local

object LeadStatus {
    const val NEW = "new"
    const val CONTACTED = "contacted"
    const val REPLIED = "replied"
    const val WORKING = "working"
    const val REFUSED = "refused"
    const val DEAD = "dead"
}

object Channels {
    const val WA = "wa"
    const val VK = "vk"
}

data class Lead(
    val id: Long,
    val name: String,
    val channel: String,
    val phone: String?,
    val vkRef: String?,
    val niche: String,
    val city: String,
    val address: String,
    val site: String,
    val status: String,
    val notes: String,
    val source: String,
    val lastOutAt: Long?,
    val lastInAt: Long?,
    val nextFollowUpAt: Long?,
    val createdAt: Long,
)

data class ChatMessageRow(
    val id: Long,
    val leadId: Long,
    val direction: String,
    val text: String,
    val channel: String,
    val createdAt: Long,
    val status: String,
)

data class Batch(
    val id: Long,
    val day: String,
    val createdAt: Long,
    val status: String,
)

data class BatchItem(
    val id: Long,
    val batchId: Long,
    val leadId: Long,
    val text: String,
    val status: String,
    val sentAt: Long?,
    val leadName: String,
    val leadPhone: String?,
    val leadChannel: String,
)

data class Approval(
    val id: Long,
    val leadId: Long,
    val draft: String,
    val reason: String,
    val createdAt: Long,
    val status: String,
    val leadName: String,
    val leadPhone: String?,
    val leadChannel: String,
)

data class PlannedMessage(val leadId: Long, val text: String)

data class ImportResult(val added: Int, val skipped: Int)

/** Строка журнала отправок: кого, когда и что написали. */
data class JournalRow(
    val createdAt: Long,
    val leadName: String,
    val channel: String,
    val text: String,
)

data class SalesCounts(
    val total: Int,
    val free: Int,
    val contacted: Int,
    val replied: Int,
    val working: Int,
    val refused: Int,
    val pendingApprovals: Int,
    val sentToday: Int,
    val repliesToday: Int,
)

data class FollowUp(val lead: Lead, val dueAt: Long)
