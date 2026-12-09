package com.rose.assistant.schedule

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ScheduleTextTest {

    private val monday = LocalDate.of(2026, 12, 7)

    private fun lesson(n: Int, subject: String, time: String, room: String = "212") =
        ScheduleLesson(
            n = n,
            subject = subject,
            teacher = "Васильева А.П.",
            room = room,
            time = time,
            flags = emptyList(),
        )

    private fun schedule(vararg lessons: ScheduleLesson) = SchoolSchedule(
        generatedAt = "2026-12-07T10:00:00Z",
        days = listOf(
            ScheduleDay(
                date = monday.toString(),
                weekday = "понедельник",
                variant = "A",
                groups = mapOf("Ю-11" to lessons.toList()),
            ),
        ),
    )

    @Test
    fun `plural forms are russian`() {
        assertEquals("1 пара", ScheduleText.count(1))
        assertEquals("2 пары", ScheduleText.count(2))
        assertEquals("4 пары", ScheduleText.count(4))
        assertEquals("5 пар", ScheduleText.count(5))
        assertEquals("11 пар", ScheduleText.count(11))
        assertEquals("21 пара", ScheduleText.count(21))
    }

    @Test
    fun `time range understands dash and en dash`() {
        val plain = lesson(1, "Химия", "08:00-09:30")
        val enDash = lesson(2, "Физика", "09:50–11:20")
        assertEquals(LocalTime.of(8, 0), plain.start)
        assertEquals(LocalTime.of(9, 30), plain.end)
        assertEquals(LocalTime.of(9, 50), enDash.start)
        assertEquals(LocalTime.of(11, 20), enDash.end)
    }

    @Test
    fun `morning speaks first pair and room`() {
        val text = ScheduleText.morning(
            schedule(
                lesson(1, "Химия", "08:00-09:30", "212"),
                lesson(2, "Физкультура", "09:50-11:20", "с/з"),
            ),
            "Ю-11",
            monday,
        )
        assertEquals("Сегодня 2 пары, первая в 08:00, Химия, каб. 212.", text)
    }

    @Test
    fun `first pair handles empty day`() {
        val text = ScheduleText.first(schedule(), "Ю-11", monday, "Сегодня")
        assertEquals("Сегодня пар нет.", text)
    }

    @Test
    fun `now finds current lesson`() {
        val text = ScheduleText.now(
            schedule(lesson(1, "Химия", "08:00-09:30", "212")),
            "Ю-11",
            LocalTime.of(8, 30),
            monday,
        )
        assertEquals("Сейчас идёт 1 пара: Химия, каб. 212, до 09:30.", text)
    }

    @Test
    fun `missing day is honest`() {
        assertEquals(
            "На сегодня расписания нет.",
            ScheduleText.now(schedule(), "Ю-11", LocalTime.of(8, 0), monday.plusDays(1)),
        )
        assertEquals(
            "Завтра расписания пока нет.",
            ScheduleText.first(schedule(), "Ю-11", monday.plusDays(1), "Завтра"),
        )
    }
}
