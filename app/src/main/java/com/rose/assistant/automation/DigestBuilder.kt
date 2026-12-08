package com.rose.assistant.automation

import android.content.Context
import com.rose.assistant.data.SalesRepository
import com.rose.assistant.data.notes.NoteStore
import com.rose.assistant.data.reminders.ReminderStore
import java.util.Calendar

/**
 * Утренняя сводка одним текстом. Собирается из тех же данных, что видит
 * экран «Сегодня», поэтому сервис по будильнику и открытие приложения
 * говорят одно и то же.
 */
object DigestBuilder {

    data class Input(
        val hour: Int,
        val total: Int,
        val free: Int,
        val replied: Int,
        val pendingApprovals: Int,
        val batchTotal: Int,
        val batchSent: Int,
        val followUps: List<String>,
        val reminders: List<String>,
        val notes: Int,
    )

    fun collect(context: Context, now: Long = System.currentTimeMillis()): String {
        val repo = SalesRepository(context)
        val counts = repo.counts()
        val today = repo.todayKey()
        val batch = repo.latestBatch()?.takeIf { it.day == today }
        val items = batch?.let { repo.batchItems(it.id) }.orEmpty()
        val reminders = ReminderStore(context).upcoming(now).take(3).map { it.text }
        return build(
            Input(
                hour = Calendar.getInstance().apply { timeInMillis = now }
                    .get(Calendar.HOUR_OF_DAY),
                total = counts.total,
                free = counts.free,
                replied = counts.replied,
                pendingApprovals = counts.pendingApprovals,
                batchTotal = items.size,
                batchSent = items.count { it.status == "sent" },
                followUps = repo.followUps(now, 5).map { it.lead.name },
                reminders = reminders,
                notes = NoteStore(context).countOpen(),
            ),
        )
    }

    fun build(input: Input): String {
        val quiet = input.total == 0 && input.batchTotal == 0 &&
            input.pendingApprovals == 0 && input.followUps.isEmpty() &&
            input.reminders.isEmpty() && input.notes == 0
        if (quiet) return ""

        val lines = ArrayList<String>()
        lines += when {
            input.hour < 12 -> "Доброе утро."
            input.hour < 18 -> "Добрый день."
            else -> "Добрый вечер."
        }

        when {
            input.batchTotal > 0 -> {
                val left = (input.batchTotal - input.batchSent).coerceAtLeast(0)
                lines += if (left > 0) {
                    "Партия на сегодня: ${input.batchTotal}, отправить осталось $left."
                } else {
                    "Партия на сегодня разослана: ${input.batchSent}."
                }
            }

            input.free > 0 -> {
                lines += "Партия не собрана, свободных ${input.free}. Скажи «собери партию»."
            }
        }

        if (input.pendingApprovals > 0) {
            lines += "Ждут твоего решения: ${input.pendingApprovals}."
        }
        if (input.followUps.isNotEmpty()) {
            lines += "Пора второй заход: ${names(input.followUps)}."
        }
        if (input.reminders.isNotEmpty()) {
            lines += "Напоминания: ${input.reminders.take(2).joinToString("; ")}."
        }
        if (input.notes > 0) {
            lines += "В заметках ${input.notes} ${plural(input.notes, "дело", "дела", "дел")}."
        }
        if (lines.size == 1) {
            lines += "Пока тихо: свободных ${input.free}, ответили ${input.replied}."
        }
        return lines.joinToString(" ")
    }

    fun plural(count: Int, one: String, few: String, many: String): String {
        val mod100 = count % 100
        val mod10 = count % 10
        return when {
            mod100 in 11..14 -> many
            mod10 == 1 -> one
            mod10 in 2..4 -> few
            else -> many
        }
    }

    private fun names(list: List<String>): String {
        val head = list.take(3).joinToString(", ")
        return if (list.size > 3) "$head и ещё ${list.size - 3}" else head
    }
}

/** Одна отметка «сводка за сегодня уже была» на приложение и сервис. */
object DigestGate {

    private const val PREFS = "rose_chat"
    private const val KEY = "digest_day"

    fun wasSentToday(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY, "") == today()
    }

    fun markSent(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, today())
            .apply()
    }

    private fun today(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date())
}
