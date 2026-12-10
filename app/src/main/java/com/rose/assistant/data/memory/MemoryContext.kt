package com.rose.assistant.data.memory

import com.rose.assistant.data.notes.Note
import com.rose.assistant.data.reminders.Reminder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Собирает то, что Rose должна помнить в этом ответе: время, разрыв,
 * факты, дневник, напоминания и заметки. Всё коротко, чтобы не раздувать промпт.
 */
object MemoryContext {

    private val RU = Locale.forLanguageTag("ru")
    private val zone = ZoneId.systemDefault()

    private fun clockFormat() = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", RU)
    private fun dayFormat() = DateTimeFormatter.ofPattern("d MMMM", RU)

    fun clock(now: Long, lastUserAt: Long?): String {
        val moment = Instant.ofEpochMilli(now).atZone(zone)
        val head = "Сейчас " + moment.format(clockFormat()) + "."
        val gap = gapDays(now, lastUserAt) ?: return "$head Это первый разговор."
        return when (gap) {
            0L -> "$head Последний раз человек писал сегодня."
            1L -> "$head Последний раз человек писал вчера."
            else -> "$head Последний раз человек писал $gap " +
                MemoryText.plural(gap, "день", "дня", "дней") + " назад."
        }
    }

    fun episodes(items: List<Episode>): String {
        if (items.isEmpty()) return ""
        val lines = items.sortedBy { it.day }.map { episode ->
            "- ${dayLabel(episode.day)}: ${episode.summary}"
        }
        return "Дневник прошлых дней:\n" + lines.joinToString("\n")
    }

    fun reminders(items: List<Reminder>): String {
        if (items.isEmpty()) return ""
        return "Ближайшие напоминания:\n" + items.take(4).joinToString("\n") { reminder ->
            "- ${reminder.label()}: ${reminder.text}"
        }
    }

    fun notes(items: List<Note>): String {
        if (items.isEmpty()) return ""
        return "Открытые заметки:\n" + items.take(4).joinToString("\n") { "- ${it.text}" }
    }

    /** Приложения, по которым видно, что человек в дороге. */
    private val TRAVEL = listOf(
        "apps.maps", "google.android.apps.maps", "yandex.maps", "yandex.navi",
        "2gis", "degrees.navi", "yandex.taxi", "yandex.go", "taxi", "transit",
        "citymapper", "waze",
    )

    /** Игры: там длинные ответы только мешают. */
    private val GAMES = listOf(
        "game", "com.mojang", "com.roblox", "com.mihoyo", "com.supercell",
        "com.epicgames", "com.tencent", "com.garena", "freefire", "com.activision",
        "com.ea.", "com.innersloth", "com.riotgames",
    )

    /**
     * Обстановка одним абзацем: время суток, дорога или игра, короткие реплики.
     * Нужна, чтобы Rose подстраивала градус и длину, а не читала лекции в дороге.
     */
    fun situation(
        now: Long,
        packageName: String?,
        recentUserChars: List<Int>,
        place: String? = null,
    ): String {
        val moment = Instant.ofEpochMilli(now).atZone(zone)
        val hour = moment.hour
        val parts = ArrayList<String>()
        parts += when (hour) {
            in 0..4 -> "глубокая ночь"
            in 5..11 -> "утро"
            in 12..17 -> "день"
            else -> "вечер"
        }
        val pack = packageName?.lowercase(Locale.ROOT)
        if (!place.isNullOrBlank()) {
            parts += "ты $place"
        }
        if (pack != null && TRAVEL.any { pack.contains(it) }) {
            parts += "человек, похоже, в дороге, отвечай совсем коротко"
        } else if (pack != null && GAMES.any { pack.contains(it) }) {
            parts += "человек в игре, не отвлекай простынями"
        }
        if (recentUserChars.size >= 2 && recentUserChars.all { it in 1..20 }) {
            parts += "последние реплики совсем короткие, возможно он занят или вымотан"
        }
        if (hour >= 23 || hour <= 4) {
            parts += "ночью не читай нотаций про сон"
        }
        return "Обстановка: " + parts.joinToString(", ") + "."
    }

    fun gapDays(now: Long, lastUserAt: Long?): Long? {
        if (lastUserAt == null || lastUserAt <= 0) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val then = Instant.ofEpochMilli(lastUserAt).atZone(zone).toLocalDate()
        return ChronoUnit.DAYS.between(then, today).coerceAtLeast(0)
    }

    fun shortDate(at: Long): String =
        Instant.ofEpochMilli(at).atZone(zone).format(dayFormat())

    fun dayLabel(day: String): String = runCatching {
        LocalDate.parse(day).format(dayFormat())
    }.getOrDefault(day)
}

/** Утреннее приветствие, вечерний вопрос и реакция на долгую тишину. */
object GreetingBuilder {

    fun hello(hour: Int): String = when {
        hour < 12 -> "Доброе утро."
        hour < 18 -> "Добрый день."
        else -> "Добрый вечер."
    }

    fun silence(days: Long): String? {
        if (days < 2) return null
        return "Ты пропал на $days " + MemoryText.plural(days, "день", "дня", "дней") + "."
    }
}

/** Русские окончания для чисел: 1 день, 2 дня, 5 дней. */
object MemoryText {
    fun plural(count: Long, one: String, few: String, many: String): String {
        val mod100 = (count % 100).toInt()
        val mod10 = (count % 10).toInt()
        return when {
            mod100 in 11..14 -> many
            mod10 == 1 -> one
            mod10 in 2..4 -> few
            else -> many
        }
    }
}
