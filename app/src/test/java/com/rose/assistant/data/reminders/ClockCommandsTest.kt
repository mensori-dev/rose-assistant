package com.rose.assistant.data.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Разбор просьб про часы. Строки уже нормализованы, как в приложении:
 * нижний регистр и ё→е.
 */
class ClockCommandsTest {

    @Test
    fun `таймер на десять минут`() {
        val command = ClockCommands.parse("таймер на 10 минут")
        assertEquals(ClockCommand.Timer(600), command)
    }

    @Test
    fun `засеки полчаса`() {
        assertEquals(ClockCommand.Timer(1800), ClockCommands.parse("засеки полчаса"))
    }

    @Test
    fun `порядок слов бывает обратный`() {
        assertEquals(ClockCommand.Timer(120), ClockCommands.parse("две минуты таймер"))
    }

    @Test
    fun `разговор про видео с таймером не перехватывается`() {
        assertTrue(
            ClockCommands.parse("посмотрел видео про таймер на 10 минут") is ClockCommand.None,
        )
    }

    @Test
    fun `поставь таймер на два часа`() {
        assertEquals(ClockCommand.Timer(7200), ClockCommands.parse("поставь таймер на 2 часа"))
    }

    @Test
    fun `разбуди через двадцать минут это таймер`() {
        assertEquals(ClockCommand.Timer(1200), ClockCommands.parse("разбуди через 20 минут"))
    }

    @Test
    fun `будильник на семь тридцать`() {
        assertEquals(ClockCommand.Alarm(7, 30), ClockCommands.parse("разбуди в 7:30"))
    }

    @Test
    fun `поставь будильник на семь утра`() {
        assertEquals(ClockCommand.Alarm(7, 0), ClockCommands.parse("поставь будильник на 7 утра"))
    }

    @Test
    fun `будильник на семь вечера`() {
        assertEquals(ClockCommand.Alarm(19, 0), ClockCommands.parse("поставь будильник на 7 вечера"))
    }

    @Test
    fun `без времени просит уточнить`() {
        assertEquals(
            ClockCommand.MissingTime(ClockCommand.Kind.TIMER),
            ClockCommands.parse("поставь таймер"),
        )
        assertEquals(
            ClockCommand.MissingTime(ClockCommand.Kind.ALARM),
            ClockCommands.parse("разбуди"),
        )
    }

    @Test
    fun `отмена таймера и будильника`() {
        assertEquals(ClockCommand.TimerCancel, ClockCommands.parse("отмени таймер"))
        assertEquals(ClockCommand.AlarmCancel, ClockCommands.parse("выключи будильник"))
    }

    @Test
    fun `разговор про таймер не перехватывается`() {
        // Слово «таймер» есть, но это не просьба поставить.
        assertTrue(ClockCommands.parse("вчера смотрел видео про таймер") is ClockCommand.None)
        assertTrue(ClockCommands.parse("как думаешь, таймер вообще полезен") is ClockCommand.None)
        assertTrue(ClockCommands.parse("будильник опять не сработал") is ClockCommand.None)
    }

    @Test
    fun `напоминание это не часы`() {
        assertTrue(
            ClockCommands.parse("напомни через 20 минут позвонить") is ClockCommand.None,
        )
    }
}
