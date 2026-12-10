package com.rose.assistant.data.reminders

/**
 * Что человек просит со временем. Разбор отдельно от ViewModel, чтобы его
 * можно было покрыть тестами и не тащить в логику Android.
 *
 * Нормализация (нижний регистр, ё→е) уже сделана вызывающим кодом: сюда
 * приходит та же строка, что уходит в локальный разбор команд.
 */
sealed interface ClockCommand {

    /** «таймер на 10 минут», «засеки полчаса», «разбуди через 20 минут». */
    data class Timer(val seconds: Int) : ClockCommand

    /** «отмени таймер». */
    data object TimerCancel : ClockCommand

    /** «разбуди в 7:30», «поставь будильник на 7 утра». */
    data class Alarm(val hour: Int, val minute: Int) : ClockCommand

    /** «выключи будильник». */
    data object AlarmCancel : ClockCommand

    /** Просит поставить, но время не назвал. */
    data class MissingTime(val kind: Kind) : ClockCommand

    /** Это не про часы. */
    data object None : ClockCommand

    enum class Kind { TIMER, ALARM }
}

object ClockCommands {

    private val TIMER_START_VERBS = listOf(
        "поставь", "заведи", "запусти", "включи", "создай", "надо", "нужен", "нужно",
    )

    private val ALARM_START_VERBS = listOf(
        "поставь", "заведи", "включи", "создай", "установи", "разбуди", "надо", "нужен",
    )

    private val CANCEL_VERBS = listOf(
        "отмени", "убери", "выключи", "отключи", "останови", "сбрось",
    )

    /** Слова, по которым видно, что про таймер просто разговаривают. */
    private val TALK = listOf("видео", "видос", "фильм", "расскажи", "как работает", "про ")

    fun parse(body: String): ClockCommand {
        val text = body.trim().trim('!', '.', ',', ' ')
        if (text.isBlank()) return ClockCommand.None

        // Отмена важнее старта: «выключи будильник» не должно ставить новый.
        if (hasAny(text, CANCEL_VERBS)) {
            if (text.contains("таймер")) return ClockCommand.TimerCancel
            if (text.contains("будильник") || text.startsWith("разбуди")) {
                return ClockCommand.AlarmCancel
            }
        }

        val timerStart = text.startsWith("таймер") ||
            text.startsWith("засеки") ||
            text.startsWith("отсчитай") ||
            (text.contains("таймер") && hasAny(text, TIMER_START_VERBS)) ||
            // Порядок слов бывает любой: «две минуты таймер». Но болтовню про
            // таймер («видео про таймер на 10 минут») не перехватываем.
            (
                text.contains("таймер") &&
                    TimeParser.parseDuration(text) != null &&
                    !hasAny(text, TALK)
                )
        if (timerStart) {
            val seconds = TimeParser.parseDuration(text)
            return if (seconds != null && seconds > 0) {
                ClockCommand.Timer(seconds)
            } else {
                ClockCommand.MissingTime(ClockCommand.Kind.TIMER)
            }
        }

        val alarmStart = text.startsWith("разбуди") ||
            (text.contains("будильник") && hasAny(text, ALARM_START_VERBS))
        if (alarmStart) {
            // «разбуди через 20 минут» — это таймер, а не будильник на время.
            val clock = TimeParser.parseClock(text)
            if (clock != null) return ClockCommand.Alarm(clock.hour, clock.minute)
            val seconds = TimeParser.parseDuration(text)
            if (seconds != null && seconds > 0) return ClockCommand.Timer(seconds)
            return ClockCommand.MissingTime(ClockCommand.Kind.ALARM)
        }
        return ClockCommand.None
    }

    private fun hasAny(text: String, words: List<String>): Boolean =
        words.any { text.contains(it) }
}
