package com.rose.assistant.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class ScenarioScheduleTest {

    private fun at(hour: Int, minute: Int, day: Int = 8): Long =
        Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun morningWaitsForWindow() {
        assertEquals(
            at(9, 0),
            ScenarioSchedule.nextRun(at(8, 0), 30, 9 * 60, 22 * 60),
        )
    }

    @Test
    fun alignedTimeMovesToNextSlot() {
        assertEquals(
            at(9, 30),
            ScenarioSchedule.nextRun(at(9, 0), 30, 9 * 60, 22 * 60),
        )
    }

    @Test
    fun eveningMovesToNextMorning() {
        assertEquals(
            at(9, 0, day = 9),
            ScenarioSchedule.nextRun(at(21, 50), 30, 9 * 60, 22 * 60),
        )
    }

    @Test
    fun allDayWrapsToMidnight() {
        assertEquals(
            at(0, 0, day = 9),
            ScenarioSchedule.nextRun(at(23, 50), 30, 0, 24 * 60),
        )
    }

    @Test
    fun hourIntervalUsesGrid() {
        assertEquals(
            at(10, 0),
            ScenarioSchedule.nextRun(at(9, 10), 60, 9 * 60, 22 * 60),
        )
    }

    @Test
    fun manualIntervalHasNoNextRun() {
        assertNull(ScenarioSchedule.nextRun(at(9, 0), 0, 9 * 60, 22 * 60))
    }

    @Test
    fun parseClockHandlesCommonForms() {
        assertEquals(540, ScenarioSchedule.parseClock("9:00"))
        assertEquals(1320, ScenarioSchedule.parseClock("22"))
        assertEquals(1440, ScenarioSchedule.parseClock("24:00"))
        assertNull(ScenarioSchedule.parseClock("поздно"))
    }
}
