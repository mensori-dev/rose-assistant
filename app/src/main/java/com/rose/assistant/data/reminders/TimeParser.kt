package com.rose.assistant.data.reminders

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ClockTime(val hour: Int, val minute: Int)

data class ParsedTime(
    val at: Long,
    val repeat: String = ReminderRepeat.NONE,
    val task: String = "",
    /** Что было распознано как время, для честного эха. */
    val source: String = "",
)

/**
 * Разбор русских фраз про время без похода в модель: «через 10 минут»,
 * «завтра в 9:30», «в семь вечера», «каждый день в 8», «по будням в 7 утра».
 *
 * Если формулировка нестандартная и парсер промолчал, вызывающий код честно
 * просит повторить, а не отправляет фразу в API: напоминание должно ставиться
 * мгновенно и работать без интернета.
 */
object TimeParser {

    private const val DAY_MS = 24L * 60 * 60 * 1000

    private val TOKEN = Regex("\\S+")
    // Флаг U (UNICODE_CHARACTER_CLASS) здесь стоял зря и был ловушкой: десктопная
    // JVM его понимает, а Android компилирует регекспы через ICU и падает с
    // PatternSyntaxException на инициализации класса. Ошибка убивала процесс на
    // первой же команде про время. Но и без него \b не считает кириллицу словом
    // ни на JVM, ни на Android, поэтому границы заданы явными lookaround'ами.
    private const val WORD_START = "(?<![а-яёa-z0-9])"
    private const val WORD_END = "(?![а-яёa-z0-9])"

    private val DAY_WORD = Regex(
        WORD_START + "(сегодня|завтра|послезавтра)" + WORD_END,
        RegexOption.IGNORE_CASE,
    )
    private val REPEAT_DAILY = Regex(
        WORD_START + "(каждый день|ежедневно|каждое утро|каждый вечер|каждую ночь)" +
            WORD_END,
        RegexOption.IGNORE_CASE,
    )
    private val REPEAT_WEEKDAYS = Regex(
        WORD_START + "(по будням|по рабочим дням|каждый будний день)" + WORD_END,
        RegexOption.IGNORE_CASE,
    )
    private val STANDALONE_DAYPART = Regex(
        WORD_START + "(утром|днем|вечером|ночью|в обед)" + WORD_END,
        RegexOption.IGNORE_CASE,
    )
    private val MONTHS = mapOf(
        "января" to 1, "февраля" to 2, "марта" to 3, "апреля" to 4,
        "мая" to 5, "июня" to 6, "июля" to 7, "августа" to 8,
        "сентября" to 9, "октября" to 10, "ноября" to 11, "декабря" to 12,
    )
    private val DATE_WORD = Regex(
        WORD_START + "(\\d{1,2}|[а-я]+)\\s+(января|февраля|марта|апреля|мая|июня|" +
            "июля|августа|сентября|октября|ноября|декабря)" + WORD_END,
        RegexOption.IGNORE_CASE,
    )
    private val TRIGGER = Regex(
        "^\\s*(напомни(?:ть)?|напоминание|поставь напоминание|создай напоминание)" +
            WORD_END + "[\\s,:;-]*",
    )
    private val PREFIX_FILLERS = Regex("^\\s*(мне|пожалуйста|надо)" + WORD_END + "[\\s,:;-]*")

    private val NUMBER_WORDS = mapOf(
        "ноль" to 0,
        "один" to 1, "одну" to 1, "одна" to 1,
        "два" to 2, "две" to 2,
        "три" to 3, "четыре" to 4, "пять" to 5,
        "шесть" to 6, "семь" to 7, "восемь" to 8, "девять" to 9,
        "десять" to 10, "одиннадцать" to 11, "двенадцать" to 12,
        "тринадцать" to 13, "четырнадцать" to 14, "пятнадцать" to 15,
        "шестнадцать" to 16, "семнадцать" to 17, "восемнадцать" to 18,
        "девятнадцать" to 19,
        "двадцать" to 20, "тридцать" to 30, "сорок" to 40, "пятьдесят" to 50,
    )
    private val TENS = setOf(20, 30, 40, 50)
    private val DAYPARTS = setOf("утра", "дня", "вечера", "ночи")

    private data class Token(val text: String, val start: Int, val end: Int)

    private fun tokens(text: String): List<Token> =
        TOKEN.findAll(text).map { Token(it.value, it.range.first, it.range.last + 1) }.toList()

    private fun clean(token: String): String =
        token.trim(',', '.', ';', ':', '!', '?', '"', '«', '»', '(', ')')

    /** Одна русская числительная («семь», «двадцать пять») или цифра. */
    fun parseNumber(raw: String): Int? {
        val text = raw.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return null
        text.toIntOrNull()?.let { return it }
        val parts = text.split(Regex("\\s+"))
        if (parts.size == 1) return NUMBER_WORDS[parts[0]]
        if (parts.size == 2) {
            val first = NUMBER_WORDS[parts[0]] ?: return null
            val second = NUMBER_WORDS[parts[1]] ?: return null
            if (first in TENS && second in 1..9) return first + second
        }
        return null
    }

    private fun isNumberToken(word: String): Boolean =
        word.toIntOrNull() != null || NUMBER_WORDS.containsKey(word)

    private fun unitSeconds(word: String): Int? = when {
        word == "полчаса" || word == "пол часа" -> 30 * 60
        word.startsWith("час") || word == "ч" -> 60 * 60
        word.startsWith("минут") || word == "мин" -> 60
        word.startsWith("секунд") || word == "сек" -> 1
        else -> null
    }

    /**
     * Читает длительность с позиции токена: «10 минут», «2 часа 30 минут»,
     * «полчаса», «час». Возвращает секунды и индекс последнего съеденного токена.
     */
    private fun scanDuration(toks: List<Token>, from: Int): Pair<Int, Int>? {
        var i = from
        var total = 0
        var found = false
        var last = from - 1
        while (i < toks.size) {
            val word = clean(toks[i].text).lowercase(Locale.ROOT)
            if (word == "и") {
                i++
                continue
            }
            if (word == "полчаса") {
                total += 30 * 60
                found = true
                last = i
                i++
                continue
            }
            if (word == "полтора" && i + 1 < toks.size &&
                unitSeconds(clean(toks[i + 1].text).lowercase(Locale.ROOT)) == 60 * 60
            ) {
                total += 90 * 60
                found = true
                last = i + 1
                i += 2
                continue
            }
            if (word == "пол" && i + 1 < toks.size &&
                unitSeconds(clean(toks[i + 1].text).lowercase(Locale.ROOT)) == 60 * 60
            ) {
                total += 30 * 60
                found = true
                last = i + 1
                i += 2
                continue
            }
            if (isNumberToken(word)) {
                val numbers = mutableListOf(word)
                var j = i + 1
                while (j < toks.size && numbers.size < 3) {
                    val next = clean(toks[j].text).lowercase(Locale.ROOT)
                    if (!isNumberToken(next)) break
                    numbers += next
                    j++
                }
                val amount = parseNumber(numbers.joinToString(" "))
                val unit = if (j < toks.size) {
                    unitSeconds(clean(toks[j].text).lowercase(Locale.ROOT))
                } else {
                    null
                }
                if (amount != null && unit != null) {
                    total += amount * unit
                    found = true
                    last = j
                    i = j + 1
                    continue
                }
                break
            }
            val unit = unitSeconds(word)
            if (unit != null) {
                total += unit
                found = true
                last = i
                i++
                continue
            }
            break
        }
        if (!found || total <= 0 || last < from) return null
        return total to last
    }

    /** Любая длительность в тексте: «таймер на 10 минут», «засеки полчаса». */
    fun parseDuration(raw: String): Int? {
        val toks = tokens(raw.lowercase(Locale.ROOT).replace('ё', 'е'))
        // Берём длительность, которая дотягивается дальше всех по тексту:
        // «минута таймер на две минуты» даёт две минуты, а «2 часа 30 минут»
        // остаётся двумя с половиной часами, а не тридцатью минутами.
        var bestEnd = -1
        var best = 0
        for (i in toks.indices) {
            val found = scanDuration(toks, i) ?: continue
            if (found.first <= 0) continue
            if (found.second > bestEnd || (found.second == bestEnd && found.first > best)) {
                bestEnd = found.second
                best = found.first
            }
        }
        return best.takeIf { it > 0 }
    }

    /** Часы и минуты для будильника: «в 7:30», «на 7 утра», «разбуди в семь». */
    fun parseClock(raw: String): ClockTime? {
        val text = raw.lowercase(Locale.ROOT).replace('ё', 'е')
        val toks = tokens(text)
        // Сначала формат с двоеточием: 7:30, 07.30.
        for ((index, token) in toks.withIndex()) {
            val match = Regex("^(\\d{1,2})[:.](\\d{2})$").find(clean(token.text))
            if (match != null) {
                val hour = match.groupValues[1].toIntOrNull() ?: continue
                val minute = match.groupValues[2].toIntOrNull() ?: continue
                val adjusted = adjustHour(hour, daypartNear(toks, index))
                if (adjusted != null && minute in 0..59) return ClockTime(adjusted, minute)
            }
        }
        // Потом «в <числа>»: «в семь тридцать», «на 7 утра».
        for (i in toks.indices) {
            val word = clean(toks[i].text).lowercase(Locale.ROOT)
            if (word != "в" && word != "на") continue
            val match = parseClockAfter(toks, i) ?: continue
            return ClockTime(match.hour, match.minute)
        }
        return null
    }

    private fun clockMatch(raw: String): ClockMatch? {
        val text = raw.lowercase(Locale.ROOT).replace('ё', 'е')
        val toks = tokens(text)
        for ((index, token) in toks.withIndex()) {
            val match = Regex("^(\\d{1,2})[:.](\\d{2})$").find(clean(token.text))
            if (match != null) {
                val hour = match.groupValues[1].toIntOrNull() ?: continue
                val minute = match.groupValues[2].toIntOrNull() ?: continue
                val daypart = daypartNear(toks, index)
                val adjusted = adjustHour(hour, daypart) ?: continue
                if (minute !in 0..59) continue
                var start = token.start
                if (index > 0) {
                    val before = clean(toks[index - 1].text).lowercase(Locale.ROOT)
                    if (before == "в" || before == "на") start = toks[index - 1].start
                }
                return ClockMatch(adjusted, minute, daypart, start, token.end)
            }
        }
        for (i in toks.indices) {
            val word = clean(toks[i].text).lowercase(Locale.ROOT)
            if (word != "в" && word != "на") continue
            val match = parseClockAfter(toks, i) ?: continue
            return match
        }
        return null
    }

    private data class ClockMatch(
        val hour: Int,
        val minute: Int,
        val daypart: String,
        val start: Int,
        val end: Int,
    )

    private fun parseClockAfter(
        toks: List<Token>,
        trigger: Int,
    ): ClockMatch? {
        var j = trigger + 1
        val numbers = mutableListOf<Int>()
        var consumedEnd = toks[trigger].end
        while (j < toks.size && numbers.size < 3) {
            val word = clean(toks[j].text).lowercase(Locale.ROOT)
            val value = NUMBER_WORDS[word] ?: word.toIntOrNull()
            if (value != null && value in 0..59) {
                numbers += value
                consumedEnd = toks[j].end
                j++
                continue
            }
            break
        }
        if (numbers.isEmpty()) return null
        // «в 7 часов» — слово «часов» после числа.
        if (j < toks.size && clean(toks[j].text).lowercase(Locale.ROOT).startsWith("час")) {
            consumedEnd = toks[j].end
            j++
        }
        var daypart = ""
        if (j < toks.size) {
            val word = clean(toks[j].text).lowercase(Locale.ROOT)
            if (word in DAYPARTS) {
                daypart = word
                consumedEnd = toks[j].end
            }
        }
        if (daypart.isBlank()) daypart = daypartNear(toks, trigger)
        val pair = hourAndMinute(numbers) ?: return null
        val hour = adjustHour(pair.first, daypart) ?: return null
        return ClockMatch(hour, pair.second, daypart, toks[trigger].start, consumedEnd)
    }

    private fun hourAndMinute(numbers: List<Int>): Pair<Int, Int>? {
        if (numbers.isEmpty()) return null
        if (numbers.size == 1) return numbers[0] to 0
        if (numbers.size == 2) {
            val first = numbers[0]
            val second = numbers[1]
            if (first in TENS && second in 1..9) {
                val combined = first + second
                return if (combined in 0..23) combined to 0 else null
            }
            return if (first in 0..23 && second in 0..59) first to second else null
        }
        val hour = parseNumber("${numbers[0]} ${numbers[1]}")
            ?: if (numbers[0] in TENS && numbers[1] in 1..9) numbers[0] + numbers[1] else null
        if (hour == null || hour !in 0..23 || numbers[2] !in 0..59) return null
        return hour to numbers[2]
    }

    private fun adjustHour(hour: Int, daypart: String): Int? {
        var result = hour
        if (daypart == "вечера" || daypart == "дня" || daypart == "ночи") {
            if (result in 1..11) result += 12
        } else if (daypart == "утра") {
            if (result == 12) result = 0
        }
        return result.takeIf { it in 0..23 }
    }

    private fun daypartNear(toks: List<Token>, index: Int): String {
        for (offset in 1..2) {
            val next = toks.getOrNull(index + offset) ?: break
            val word = clean(next.text).lowercase(Locale.ROOT)
            if (word in DAYPARTS) return word
            if (!isNumberToken(word) && word != "час" && !word.startsWith("час")) break
        }
        val previous = toks.getOrNull(index - 1)
        if (previous != null) {
            val word = clean(previous.text).lowercase(Locale.ROOT)
            if (word in DAYPARTS) return word
        }
        return ""
    }

    /**
     * Главный вход: текст команды «напомни …» → время, повтор и чистая задача.
     * null значит время не распознано.
     */
    fun parseReminder(raw: String, now: Long = System.currentTimeMillis()): ParsedTime? {
        if (raw.isBlank()) return null
        val text = raw.lowercase(Locale.ROOT).replace('ё', 'е')
        val toks = tokens(text)
        val cuts = ArrayList<IntRange>()
        var repeat = ReminderRepeat.NONE
        var dayShift = 0
        var explicitDay = false

        REPEAT_DAILY.find(text)?.let {
            repeat = ReminderRepeat.DAILY
            cuts += it.range
        }
        REPEAT_WEEKDAYS.find(text)?.let {
            repeat = ReminderRepeat.WEEKDAYS
            cuts += it.range
        }
        DAY_WORD.find(text)?.let {
            dayShift = when (it.value.lowercase(Locale.ROOT)) {
                "завтра" -> 1
                "послезавтра" -> 2
                else -> 0
            }
            explicitDay = true
            cuts += it.range
        }
        var monthDay: Pair<Int, Int>? = null
        DATE_WORD.find(text)?.let { match ->
            val day = parseNumber(match.groupValues[1])
            val month = MONTHS[match.groupValues[2].lowercase(Locale.ROOT)]
            if (day != null && month != null && day in 1..31) {
                monthDay = day to month
                explicitDay = true
                cuts += match.range
            }
        }

        var at: Long? = null
        var source = ""

        // «через 10 минут», «через полчаса», «через час».
        for ((index, token) in toks.withIndex()) {
            val word = clean(token.text).lowercase(Locale.ROOT)
            if (word != "через" && word != "спустя") continue
            val duration = scanDuration(toks, index + 1) ?: continue
            val end = toks[duration.second].end
            at = now + duration.first * 1000L
            source = raw.substring(token.start, end)
            cuts += token.start until end
            break
        }

        var clock: ClockMatch? = null
        if (at == null) {
            clock = clockMatch(raw)
            if (clock != null) {
                val date = monthDay
                at = if (date != null) {
                    atDate(now, date.first, date.second, clock.hour, clock.minute) ?: return null
                } else {
                    atTime(now, dayShift, clock.hour, clock.minute)
                }
                source = raw.substring(clock.start, clock.end).trim()
                cuts += clock.start until clock.end
            }
        }
        // «утром», «вечером», «в обед» без точного времени.
        if (at == null) {
            val daypart = STANDALONE_DAYPART.find(text)
            if (daypart != null) {
                val hour = when (daypart.value.lowercase(Locale.ROOT)) {
                    "утром" -> 9
                    "днем" -> 14
                    "в обед" -> 13
                    "вечером" -> 19
                    else -> 22
                }
                val date = monthDay
                at = if (date != null) {
                    atDate(now, date.first, date.second, hour, 0) ?: return null
                } else {
                    atTime(now, dayShift, hour, 0)
                }
                source = daypart.value
                cuts += daypart.range
            }
        }
        // Дата без времени: «напомни 15 января» значит девять утра.
        if (at == null && monthDay != null) {
            val date = monthDay
            at = atDate(now, date.first, date.second, 9, 0) ?: return null
            source = "дата"
        }

        // «каждый день» без времени: по умолчанию девять утра.
        if (at == null && repeat != ReminderRepeat.NONE) {
            at = atTime(now, dayShift, 9, 0)
            source = "каждый день"
        }

        val time = at ?: return null

        val result = if (repeat != ReminderRepeat.NONE) {
            nextRepeat(time, repeat, now) ?: return null
        } else if (time <= now + 1000) {
            if (explicitDay) return null
            addDays(time, 1)
        } else {
            time
        }

        var task = removeRanges(raw, cuts)
        // Слова-обёртки ищем по нижнему регистру: на JVM без флага U кириллица
        // в регистронезависимом поиске не складывается, а полагаться на ICU
        // вслепую не хочется. Длина при lowercase для русского сохраняется.
        task = stripPrefix(TRIGGER, task)
        task = stripPrefix(PREFIX_FILLERS, task)
        task = task.replace(Regex("^\\s*о\\s+", RegexOption.IGNORE_CASE), "")
        task = task.replace(Regex("\\s+"), " ").trim().trim(':', ',', '-', ';', '.')
        if (task.isBlank()) task = "Напоминание"

        return ParsedTime(at = result, repeat = repeat, task = task, source = source)
    }

    /** Срезает начало строки по совпадению, найденному в нижнем регистре. */
    private fun stripPrefix(pattern: Regex, text: String): String {
        val match = pattern.find(text.lowercase(Locale.ROOT)) ?: return text
        if (match.range.first != 0) return text
        return text.substring(match.range.last + 1)
    }

    private fun removeRanges(raw: String, ranges: List<IntRange>): String {
        if (ranges.isEmpty()) return raw
        val builder = StringBuilder(raw)
        ranges.sortedByDescending { it.first }.forEach { range ->
            val from = range.first.coerceIn(0, builder.length)
            val to = (range.last + 1).coerceIn(from, builder.length)
            builder.delete(from, to)
        }
        return builder.toString()
    }

    /**
     * Дата по дню и месяцу: этот год, если ещё не прошла, иначе следующий.
     * Прошедшее сегодняшнее время возвращает null: напоминание на сегодня
     * в 9 утра бессмысленно, пусть человек скажет «завтра».
     */
    private fun atDate(now: Long, day: Int, month: Int, hour: Int, minute: Int): Long? {
        val today = Calendar.getInstance().apply { timeInMillis = now }
        val candidate = Calendar.getInstance().apply {
            set(Calendar.YEAR, today.get(Calendar.YEAR))
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (candidate.get(Calendar.MONTH) != month - 1 ||
            candidate.get(Calendar.DAY_OF_MONTH) != day
        ) {
            return null
        }
        if (candidate.timeInMillis > now + 1000) return candidate.timeInMillis
        val sameDay = candidate.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            candidate.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
        if (sameDay) return null
        candidate.add(Calendar.YEAR, 1)
        return candidate.timeInMillis
    }

    private fun atTime(now: Long, dayShift: Int, hour: Int, minute: Int): Long =        Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, dayShift)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun addDays(at: Long, days: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = at
            add(Calendar.DAY_OF_YEAR, days)
        }.timeInMillis

    /** Следующее срабатывание по правилу повтора. */
    fun nextRepeat(at: Long, repeat: String, now: Long): Long? {
        if (repeat == ReminderRepeat.NONE) return at.takeIf { it > now + 1000 }
        val calendar = Calendar.getInstance().apply { timeInMillis = at }
        var guard = 0
        while (calendar.timeInMillis <= now + 1000 ||
            (repeat == ReminderRepeat.WEEKDAYS && isWeekend(calendar))
        ) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
            guard++
            if (guard > 400) return null
        }
        return calendar.timeInMillis
    }

    private fun isWeekend(calendar: Calendar): Boolean {
        val day = calendar.get(Calendar.DAY_OF_WEEK)
        return day == Calendar.SATURDAY || day == Calendar.SUNDAY
    }

    /** «сегодня в 18:30», «завтра в 09:00», «каждый день в 08:00». */
    fun describe(at: Long, repeat: String, now: Long = System.currentTimeMillis()): String {
        val calendar = Calendar.getInstance().apply { timeInMillis = at }
        val time = String.format(
            Locale.US,
            "%02d:%02d",
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE),
        )
        when (repeat) {
            ReminderRepeat.DAILY -> return "каждый день в $time"
            ReminderRepeat.WEEKDAYS -> return "по будням в $time"
        }
        val today = startOfDay(now)
        val target = startOfDay(at)
        val days = Math.round((target - today).toDouble() / DAY_MS).toInt()
        return when (days) {
            0 -> "сегодня в $time"
            1 -> "завтра в $time"
            2 -> "послезавтра в $time"
            -1 -> "вчера в $time"
            else -> SimpleDateFormat("d MMMM, HH:mm", Locale.getDefault()).format(Date(at))
        }
    }

    /** Коротко для будильника и таймера. */
    fun clockText(clock: ClockTime): String =
        String.format(Locale.US, "%02d:%02d", clock.hour, clock.minute)

    fun durationText(seconds: Int): String {
        if (seconds <= 0) return "0 секунд"
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val rest = seconds % 60
        val parts = ArrayList<String>()
        if (hours > 0) parts += "$hours ч"
        if (minutes > 0) parts += "$minutes мин"
        if (rest > 0 && hours == 0) parts += "$rest сек"
        return parts.joinToString(" ")
    }

    private fun startOfDay(millis: Long): Long =
        Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
}
