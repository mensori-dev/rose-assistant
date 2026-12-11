package com.rose.assistant.data.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class TimeParserTest {

    /** Понедельник, 7 декабря 2026, 10:00 — одна и та же точка для всех тестов. */
    private fun now(): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 7, 10, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun at(hour: Int, minute: Int, dayShift: Int = 0): Long =
        Calendar.getInstance().apply {
            timeInMillis = now()
            add(Calendar.DAY_OF_YEAR, dayShift)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun dateAt(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun `через десять минут`() {
        val parsed = TimeParser.parseReminder("напомни через 10 минут позвонить маме", now())
        assertNotNull(parsed)
        assertEquals(now() + 10 * 60_000L, parsed!!.at)
        assertEquals("позвонить маме", parsed.task)
        assertEquals(ReminderRepeat.NONE, parsed.repeat)
    }

    @Test
    fun `сегодняшнее время`() {
        val parsed = TimeParser.parseReminder("напомни в 15:00 отправить отчёт", now())
        assertNotNull(parsed)
        assertEquals(at(15, 0), parsed!!.at)
        assertEquals("отправить отчёт", parsed.task)
    }

    @Test
    fun `завтра в девять тридцать`() {
        val parsed = TimeParser.parseReminder("напомни завтра в 9:30 планёрка", now())
        assertNotNull(parsed)
        assertEquals(at(9, 30, dayShift = 1), parsed!!.at)
        assertEquals("планёрка", parsed.task)
    }

    @Test
    fun `каждый день в восемь`() {
        val parsed = TimeParser.parseReminder("напомни каждый день в 8:00 зарядка", now())
        assertNotNull(parsed)
        assertEquals(ReminderRepeat.DAILY, parsed!!.repeat)
        assertEquals(at(8, 0, dayShift = 1), parsed.at)
        assertEquals("зарядка", parsed.task)
    }

    @Test
    fun `по будням в семь утра`() {
        val parsed = TimeParser.parseReminder("напомни по будням в 7 утра зарядка", now())
        assertNotNull(parsed)
        assertEquals(ReminderRepeat.WEEKDAYS, parsed!!.repeat)
        assertEquals(at(7, 0, dayShift = 1), parsed.at)
    }

    @Test
    fun `девять вечера это двадцать один`() {
        val parsed = TimeParser.parseReminder("напомни в 9 вечера позвонить", now())
        assertNotNull(parsed)
        assertEquals(at(21, 0), parsed!!.at)
    }

    @Test
    fun `через полчаса`() {
        val parsed = TimeParser.parseReminder("напомни через полчаса чай", now())
        assertNotNull(parsed)
        assertEquals(now() + 30 * 60_000L, parsed!!.at)
        assertEquals("чай", parsed.task)
    }

    @Test
    fun `утром без точного времени`() {
        val parsed = TimeParser.parseReminder("напомни утром выпить таблетку", now())
        assertNotNull(parsed)
        assertEquals(at(9, 0, dayShift = 1), parsed!!.at)
        assertEquals("выпить таблетку", parsed.task)
    }

    @Test
    fun `время словами`() {
        val parsed = TimeParser.parseReminder("напомни в семь тридцать зарядка", now())
        assertNotNull(parsed)
        assertEquals(at(7, 30, dayShift = 1), parsed!!.at)
    }

    @Test
    fun `сегодняшнее прошедшее время не ставим`() {
        assertNull(TimeParser.parseReminder("напомни сегодня в 9:00 чай", now()))
    }

    @Test
    fun `дата в следующем году`() {
        val parsed = TimeParser.parseReminder("напомни 15 января в 10:00 встреча", now())
        assertNotNull(parsed)
        assertEquals(dateAt(2027, Calendar.JANUARY, 15, 10, 0), parsed!!.at)
        assertEquals("встреча", parsed.task)
    }

    @Test
    fun `дата в этом году`() {
        val parsed = TimeParser.parseReminder("напомни 10 декабря в 15:00 отчёт", now())
        assertNotNull(parsed)
        assertEquals(dateAt(2026, Calendar.DECEMBER, 10, 15, 0), parsed!!.at)
        assertEquals("отчёт", parsed.task)
    }

    @Test
    fun `будильник на семь тридцать`() {
        val clock = TimeParser.parseClock("поставь будильник на 7:30")
        assertNotNull(clock)
        assertEquals(7, clock!!.hour)
        assertEquals(30, clock.minute)
    }

    @Test
    fun `будильник на семь утра`() {
        val clock = TimeParser.parseClock("разбуди в семь утра")
        assertNotNull(clock)
        assertEquals(7, clock!!.hour)
        assertEquals(0, clock.minute)
    }

    @Test
    fun `таймер на два часа тридцать минут`() {
        assertEquals(9000, TimeParser.parseDuration("поставь таймер на 2 часа 30 минут"))
    }

    @Test
    fun `таймер на полчаса`() {
        assertEquals(1800, TimeParser.parseDuration("засеки полчаса"))
    }

    @Test
    fun `лишнее слово в начале не съедает две минуты`() {
        // Вчера: «минута таймер на две минуты» ставило минуту вместо двух.
        assertEquals(120, TimeParser.parseDuration("минута таймер на две минуты"))
    }

    @Test
    fun `две длительности складываются как одна`() {
        assertEquals(9000, TimeParser.parseDuration("2 часа 30 минут"))
    }

    @Test
    fun `заглавная первая буква не мешает`() {
        val parsed = TimeParser.parseReminder("Напомни завтра в 9:30 планёрка", now())
        assertNotNull(parsed)
        assertEquals(at(9, 30, dayShift = 1), parsed!!.at)
        assertEquals("планёрка", parsed.task)
    }
}
