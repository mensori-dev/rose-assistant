package com.rose.assistant.automation

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Типы сценариев: обход уведомлений, задача для агента, цепочка шагов. */
object ScenarioType {
    const val INBOX = "inbox"
    const val TASK = "task"
    const val CHAIN = "chain"
}

data class ScenarioStep(
    val kind: String,
    val value: String = "",
    val count: Int = 1,
    val down: Boolean = true,
)

/**
 * Сохранённая цепочка действий с расписанием. Хранится в SQLite, запускается
 * вручную, командой «чек» или будильником.
 */
data class Scenario(
    val id: Long = 0,
    val name: String,
    val type: String = ScenarioType.INBOX,
    val task: String = "",
    val steps: List<ScenarioStep> = emptyList(),
    val enabled: Boolean = false,
    val intervalMinutes: Int = DEFAULT_INTERVAL,
    val windowStart: Int = DEFAULT_WINDOW_START,
    val windowEnd: Int = DEFAULT_WINDOW_END,
    val deepPass: Boolean = false,
    val lastRunAt: Long? = null,
    val nextRunAt: Long? = null,
    val lastStatus: String = "",
    val lastResult: String = "",
    val createdAt: Long = System.currentTimeMillis(),
) {
    val allDay: Boolean
        get() = windowEnd <= windowStart || (windowStart <= 0 && windowEnd >= 24 * 60)

    fun windowLabel(): String =
        if (allDay) {
            "круглосуточно"
        } else {
            "${formatMinutes(windowStart)}–${formatMinutes(windowEnd)}"
        }

    fun intervalLabel(): String = intervalText(intervalMinutes)

    companion object {
        const val DEFAULT_INTERVAL = 30
        const val DEFAULT_WINDOW_START = 9 * 60
        const val DEFAULT_WINDOW_END = 22 * 60

        fun intervalText(minutes: Int): String = when {
            minutes <= 0 -> "вручную"
            minutes % 60 == 0 -> "${minutes / 60} ч"
            else -> "$minutes мин"
        }

        fun formatMinutes(minutesOfDay: Int): String {
            val clamped = minutesOfDay.coerceIn(0, 24 * 60)
            val h = (clamped / 60) % 24
            val m = clamped % 60
            return String.format(Locale.US, "%02d:%02d", h, m)
        }

        fun formatTime(millis: Long): String =
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))
    }
}

data class WatchEvent(
    val app: String,
    val who: String,
    val text: String,
    val at: Long,
)

/** Итог обхода: что пришло, кто ждёт ответа, кто молчит. */
data class WatchReport(
    val since: Long,
    val until: Long,
    val events: List<WatchEvent>,
    val waiting: List<String>,
    val silent: List<String>,
    val deepNote: String? = null,
) {
    /** Есть ли смысл писать в чат и слать уведомление. */
    val hasNews: Boolean get() = events.isNotEmpty() || !deepNote.isNullOrBlank()

    fun text(): String {
        val window = "${time(since)}–${time(until)}"
        val parts = ArrayList<String>()
        parts += if (events.isEmpty()) {
            "Обход $window. Новых сообщений не было."
        } else {
            val lines = events.take(6).joinToString("; ") {
                "${it.who} (${it.app}) «${shorten(it.text)}»"
            }
            "Обход $window. Писали: $lines."
        }
        if (waiting.isNotEmpty()) {
            parts += "Ждут ответа: ${waiting.size} (${nameList(waiting)})."
        }
        if (silent.isNotEmpty()) {
            parts += "Молчат после нашего сообщения: ${silent.size} (${nameList(silent)})."
        }
        deepNote?.takeIf { it.isNotBlank() }?.let { note ->
            parts += "Экран: ${shorten(note, 200)}"
        }
        parts += "По уведомлениям и базе лидов."
        return parts.joinToString("\n")
    }

    /** Короткая фраза для голоса. */
    fun voice(): String {
        val head = if (events.isEmpty()) {
            "Новых сообщений не было."
        } else {
            "Писали: " + events.take(4).map { it.who }.joinToString(", ") + "."
        }
        val tail = buildString {
            if (waiting.isNotEmpty()) {
                append(" Ждут ответа: ")
                append(waiting.size)
                append(".")
            }
            if (silent.isNotEmpty()) {
                append(" Молчат: ")
                append(silent.size)
                append(".")
            }
        }
        return head + tail
    }

    fun short(): String {
        if (events.isNotEmpty()) {
            return "Писали: ${events.take(3).joinToString(", ") { it.who }}."
        }
        if (!deepNote.isNullOrBlank()) return shorten(deepNote, 120)
        return "Новых сообщений нет."
    }

    fun payload(): String = JSONObject().apply {
        put("since", since)
        put("until", until)
        put(
            "events",
            JSONArray().apply {
                events.forEach { event ->
                    put(
                        JSONObject()
                            .put("app", event.app)
                            .put("who", event.who)
                            .put("text", event.text)
                            .put("at", event.at),
                    )
                }
            },
        )
        put("waiting", JSONArray(waiting))
        put("silent", JSONArray(silent))
        deepNote?.takeIf { it.isNotBlank() }?.let { put("deep", it) }
    }.toString()

    fun shortDate(): String = time(until)

    companion object {
        private fun nameList(names: List<String>): String =
            names.take(5).joinToString(", ") + if (names.size > 5) " и ещё ${names.size - 5}" else ""

        private fun shorten(text: String, limit: Int = 80): String {
            val clean = text.replace(Regex("\\s+"), " ").trim()
            return if (clean.length <= limit) clean else clean.take(limit - 1) + "…"
        }

        fun time(millis: Long): String =
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))
    }
}

/**
 * Экранный проход возвращает либо полезную заметку, либо служебный провал
 * («экран не читается», «застряла»). Провал — не новость: иначе обход
 * каждые полчаса пишет в чат одно и то же и превращается в трещотку.
 */
object WatchNotes {

    private val FAILURES = listOf(
        "экран не читается", "застряла", "остановилась", "не смогла",
        "не получилось", "не удалось", "сначала заполни", "модель не возвращает",
        "не указано", "полный проход", "нет доступа", "экран пуст",
    )

    fun isNews(text: String?): Boolean {
        val clean = text?.trim().orEmpty()
        if (clean.length < 24) return false
        val lower = clean.lowercase(Locale.ROOT)
        return FAILURES.none { lower.startsWith(it) }
    }
}

/** Арифметика расписания: окно дня и шаг от его начала, без дрейфа. */
object ScenarioSchedule {

    const val MINUTE = 60_000L

    fun isInWindow(
        now: Long,
        windowStart: Int,
        windowEnd: Int,
    ): Boolean {
        if (windowEnd <= windowStart) return true
        val minutes = minutesOfDay(now)
        return minutes >= windowStart && minutes < windowEnd
    }

    fun nextRun(
        from: Long,
        intervalMinutes: Int,
        windowStart: Int,
        windowEnd: Int,
    ): Long? {
        if (intervalMinutes <= 0) return null
        val step = intervalMinutes.coerceIn(5, 24 * 60) * MINUTE
        val start = windowStart.coerceIn(0, 24 * 60)
        val end = if (windowEnd <= start) 24 * 60 else windowEnd.coerceIn(0, 24 * 60)
        val day = Calendar.getInstance().apply {
            timeInMillis = from
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        repeat(10) {
            val dayStart = day.timeInMillis
            val windowStartMs = dayStart + start * MINUTE
            val windowEndMs = dayStart + end * MINUTE
            val earliest = maxOf(from + 1000L, windowStartMs)
            val offset = earliest - windowStartMs
            val k = (offset + step - 1) / step
            val candidate = windowStartMs + k * step
            if (candidate < windowEndMs) return candidate
            day.add(Calendar.DAY_OF_YEAR, 1)
        }
        return null
    }

    fun minutesOfDay(millis: Long): Int {
        val calendar = Calendar.getInstance().apply { timeInMillis = millis }
        return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
    }

    /** Разбор «9:00», «09:30», «9» в минуты дня. */
    fun parseClock(raw: String): Int? {
        val text = raw.trim()
        val match = Regex("^(\\d{1,2})(?:[:.]?(\\d{2}))?$").find(text) ?: return null
        val h = match.groupValues[1].toIntOrNull() ?: return null
        val m = match.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0
        if (h !in 0..24 || m !in 0..59) return null
        return h * 60 + m
    }
}
