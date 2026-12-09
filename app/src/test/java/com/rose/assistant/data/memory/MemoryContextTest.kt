package com.rose.assistant.data.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class MemoryContextTest {

    private val zone = ZoneId.of("UTC")

    private fun at(day: String, hour: Int = 12): Long =
        LocalDateTime.of(LocalDate.parse(day), java.time.LocalTime.of(hour, 0))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    @Test
    fun `gap counts full days`() {
        assertEquals(3L, MemoryContext.gapDays(at("2026-12-09"), at("2026-12-06")))
        assertEquals(0L, MemoryContext.gapDays(at("2026-12-09"), at("2026-12-09", 9)))
    }

    @Test
    fun `clock says how long the person was silent`() {
        val text = MemoryContext.clock(at("2026-12-09", 15), at("2026-12-06", 10))
        assertTrue(text.contains("Сейчас"))
        assertTrue(text.contains("3 дня назад"))
    }

    @Test
    fun `episodes go from old to new`() {
        val text = MemoryContext.episodes(
            listOf(
                Episode("2026-12-08", "Собирали партию.", 0),
                Episode("2026-12-07", "Обсуждали лендинг.", 0),
            ),
        )
        assertTrue(text.indexOf("7 декабря") < text.indexOf("8 декабря"))
        assertTrue(text.contains("Обсуждали лендинг."))
    }

    @Test
    fun `greeting depends on hour`() {
        assertEquals("Доброе утро.", GreetingBuilder.hello(8))
        assertEquals("Добрый день.", GreetingBuilder.hello(14))
        assertEquals("Добрый вечер.", GreetingBuilder.hello(21))
        assertEquals("Ты пропал на 3 дня.", GreetingBuilder.silence(3))
        assertEquals("Ты пропал на 2 дня.", GreetingBuilder.silence(2))
    }
}
