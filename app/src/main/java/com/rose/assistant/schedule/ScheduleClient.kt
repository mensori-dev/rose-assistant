package com.rose.assistant.schedule

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

data class ScheduleLesson(
    val n: Int,
    val subject: String,
    val teacher: String,
    val room: String,
    val time: String,
    val flags: List<String>,
) {
    val start: LocalTime? get() = parseTime(timeParts(time).first)
    val end: LocalTime? get() = parseTime(timeParts(time).second)
}

data class ScheduleDay(
    val date: String,
    val weekday: String,
    val variant: String,
    val groups: Map<String, List<ScheduleLesson>>,
) {
    fun lessons(group: String): List<ScheduleLesson> = groups[group].orEmpty()
}

data class SchoolSchedule(
    val generatedAt: String,
    val days: List<ScheduleDay>,
) {
    fun day(date: LocalDate): ScheduleDay? =
        days.firstOrNull { it.date == date.toString() }

    /** Все группы, которые встречаются хотя бы в один день. */
    fun groups(): List<String> =
        days.flatMap { it.groups.keys }.distinct().sorted()
}

data class ScheduleSnapshot(
    val schedule: SchoolSchedule,
    val fetchedAt: Long,
    /** Данные из кэша, потому что сеть не ответила. */
    val stale: Boolean,
)

/**
 * Расписание ЧКТ. Читает тот же публичный schedule.json, что и телеграм-бот:
 * без токена бота, без доступа к его базе. Копия лежит в файлах приложения,
 * поэтому «что сегодня» работает и без сети.
 */
class ScheduleClient(context: Context) {

    private val app = context.applicationContext
    private val cacheFile = File(app.filesDir, "schedule.json")

    suspend fun load(force: Boolean = false): ScheduleSnapshot? = withContext(Dispatchers.IO) {
        val cached = readCache()
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.fetchedAt < FRESH_MS) return@withContext cached

        val fetched = fetch()
        if (fetched != null) {
            val parsed = parse(fetched)
            if (parsed != null) {
                writeCache(fetched)
                return@withContext ScheduleSnapshot(parsed, now, stale = false)
            }
        }
        cached?.copy(stale = true)
    }

    fun cached(): ScheduleSnapshot? = readCache()

    private fun readCache(): ScheduleSnapshot? {
        if (!cacheFile.isFile) return null
        return runCatching {
            val text = cacheFile.readText(Charsets.UTF_8)
            val parsed = parse(text) ?: return null
            ScheduleSnapshot(parsed, cacheFile.lastModified(), stale = false)
        }.getOrNull()
    }

    private fun writeCache(text: String) {
        runCatching {
            val tmp = File(cacheFile.parentFile, cacheFile.name + ".tmp")
            tmp.writeText(text, Charsets.UTF_8)
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(text, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun fetch(): String? {
        val url = URL(SCHEDULE_URL + "?t=" + System.currentTimeMillis())
        val connection = runCatching { url.openConnection() as HttpURLConnection }.getOrNull()
            ?: return null
        return try {
            connection.connectTimeout = 12_000
            connection.readTimeout = 15_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", "Rose/0.15 (personal assistant)")
            connection.setRequestProperty("Cache-Control", "no-cache")
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(text: String): SchoolSchedule? = runCatching {
        val root = JSONObject(text)
        val daysJson = root.optJSONArray("days") ?: JSONArray()
        val days = ArrayList<ScheduleDay>()
        for (index in 0 until daysJson.length()) {
            val day = daysJson.optJSONObject(index) ?: continue
            val groupsJson = day.optJSONObject("groups") ?: continue
            val groups = LinkedHashMap<String, List<ScheduleLesson>>()
            val keys = groupsJson.keys()
            while (keys.hasNext()) {
                val group = keys.next()
                val lessonsJson = groupsJson.optJSONArray(group) ?: continue
                val lessons = ArrayList<ScheduleLesson>()
                for (lessonIndex in 0 until lessonsJson.length()) {
                    val item = lessonsJson.optJSONObject(lessonIndex) ?: continue
                    val n = item.optInt("n", 0)
                    val subject = item.optString("subject").trim()
                    if (n <= 0 || subject.isBlank()) continue
                    val flags = ArrayList<String>()
                    item.optJSONArray("flags")?.let { array ->
                        for (flagIndex in 0 until array.length()) {
                            val flag = array.optString(flagIndex).trim()
                            if (flag.isNotBlank()) flags += flag
                        }
                    }
                    lessons += ScheduleLesson(
                        n = n,
                        subject = subject,
                        teacher = item.optString("teacher").trim(),
                        room = normalizeRoom(item.optString("room")),
                        time = item.optString("time").trim(),
                        flags = flags,
                    )
                }
                groups[group] = lessons
            }
            days += ScheduleDay(
                date = day.optString("date"),
                weekday = day.optString("weekday"),
                variant = day.optString("variant"),
                groups = groups,
            )
        }
        SchoolSchedule(
            generatedAt = root.optString("generatedAt"),
            days = days,
        )
    }.getOrNull()

    private companion object {
        const val SCHEDULE_URL = "https://mensori-dev.github.io/chkt/schedule.json"
        const val FRESH_MS = 20 * 60 * 1000L

        fun normalizeRoom(raw: String): String {
            val room = raw.trim()
            return if (room == "-" || room == "—" || room == "–") "" else room
        }
    }
}

/** Короткие человеческие фразы по расписанию, без похода в модель. */
object ScheduleText {

    /**
     * В расписании вуза отменённая пара приходит как предмет «Не проводится».
     * Такие строки не считаем парами вообще: иначе утренняя сводка звучит
     * как «первая в 08:00, Не проводится».
     */
    private val PLACEHOLDERS = setOf(
        "не проводится", "не проводятся", "нет", "—", "-", "",
    )

    private fun realLessons(day: ScheduleDay, group: String): List<ScheduleLesson> =
        day.lessons(group).filterNot { isPlaceholder(it) }

    private fun isPlaceholder(lesson: ScheduleLesson): Boolean =
        lesson.subject.trim().lowercase(Locale.getDefault()) in PLACEHOLDERS

    fun morning(schedule: SchoolSchedule, group: String, date: LocalDate): String? {
        val day = schedule.day(date) ?: return null
        val lessons = realLessons(day, group)
        if (lessons.isEmpty()) return "Сегодня пар нет."
        val first = lessons.first()
        return "Сегодня ${count(lessons.size)}, первая в ${start(first)}, " +
            first.subject + roomTail(first) + "."
    }

    fun fullDay(
        schedule: SchoolSchedule,
        group: String,
        date: LocalDate,
        label: String,
    ): String? {
        val day = schedule.day(date) ?: return null
        val lessons = realLessons(day, group)
        if (lessons.isEmpty()) return "$label пар нет."
        val lines = ArrayList<String>()
        lines += "$label ${count(lessons.size)}:"
        lessons.take(7).forEach { lesson ->
            lines += "${lesson.n}. ${lesson.time}, ${lesson.subject}" +
                roomTail(lesson) +
                (if (lesson.teacher.isNotBlank()) ", ${lesson.teacher}" else "")
        }
        if (lessons.size > 7) lines += "и ещё ${lessons.size - 7}."
        return lines.joinToString("\n")
    }

    fun first(schedule: SchoolSchedule, group: String, date: LocalDate, label: String): String {
        val day = schedule.day(date)
            ?: return "$label расписания пока нет."
        val lessons = realLessons(day, group)
        if (lessons.isEmpty()) return "$label пар нет."
        val first = lessons.first()
        return "Первая пара ${label.lowercase(Locale.getDefault())} в ${start(first)}, " +
            first.subject + roomTail(first) + "."
    }

    fun now(
        schedule: SchoolSchedule,
        group: String,
        now: LocalTime,
        date: LocalDate = LocalDate.now(),
    ): String {
        val day = schedule.day(date)
        if (day == null) return "На сегодня расписания нет."
        val lessons = realLessons(day, group)
        if (lessons.isEmpty()) return "Сегодня пар нет."

        val current = lessons.firstOrNull { lesson ->
            val from = lesson.start
            val to = lesson.end
            from != null && to != null && !now.isBefore(from) && now.isBefore(to)
        }
        if (current != null) {
            return "Сейчас идёт ${current.n} пара: ${current.subject}" +
                roomTail(current) + ", до ${end(current)}."
        }

        val next = lessons.firstOrNull { lesson -> lesson.start?.isAfter(now) == true }
        if (next != null) {
            return "Сейчас пар нет. Дальше ${next.n} пара в ${start(next)}, " +
                next.subject + roomTail(next) + "."
        }

        return "На сегодня пары закончились."
    }

    fun tomorrowLine(schedule: SchoolSchedule, group: String): String? {
        val tomorrow = LocalDate.now().plusDays(1)
        val day = schedule.day(tomorrow) ?: return null
        val lessons = realLessons(day, group)
        if (lessons.isEmpty()) return "Завтра пар нет."
        val first = lessons.first()
        return "Завтра ${count(lessons.size)}, первая в ${start(first)}, " +
            first.subject + roomTail(first) + "."
    }

    fun count(n: Int): String = "$n " + plural(n, "пара", "пары", "пар")

    fun start(lesson: ScheduleLesson): String = timeParts(lesson.time).first

    fun end(lesson: ScheduleLesson): String = timeParts(lesson.time).second

    fun roomTail(lesson: ScheduleLesson): String =
        if (lesson.room.isBlank()) "" else ", каб. ${lesson.room}"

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
}

private fun timeParts(raw: String): Pair<String, String> {
    val separator = raw.indexOfFirst { it == '-' || it == '–' || it == '—' }
    return if (separator < 0) {
        raw.trim() to ""
    } else {
        raw.substring(0, separator).trim() to raw.substring(separator + 1).trim()
    }
}

private fun parseTime(raw: String): LocalTime? =
    runCatching {
        val clean = raw.trim().replace('.', ':')
        val parts = clean.split(':')
        if (parts.size < 2) return null
        LocalTime.of(parts[0].toInt(), parts[1].toInt())
    }.getOrNull()
