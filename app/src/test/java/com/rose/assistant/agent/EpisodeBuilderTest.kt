package com.rose.assistant.agent

import com.rose.assistant.data.ChatRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class EpisodeBuilderTest {

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 9)

    private fun at(day: String, hour: Int): Long =
        LocalDate.parse(day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun row(id: Long, fromUser: Boolean, text: String, day: String, hour: Int) =
        ChatRow(
            id = id,
            fromUser = fromUser,
            text = text,
            createdAt = at(day, hour),
        )

    @Test
    fun `groups only past days`() {
        val rows = listOf(
            row(1, true, "Привет", "2026-12-07", 10),
            row(2, false, "Привет", "2026-12-07", 10),
            row(3, true, "Как дела", "2026-12-08", 12),
            row(4, true, "Сегодня", "2026-12-09", 9),
        )
        val grouped = EpisodeBuilder.group(rows, today = today, zone = zone)
        assertEquals(listOf("2026-12-07", "2026-12-08"), grouped.keys.toList())
        assertEquals(2, grouped["2026-12-07"]?.size)
    }

    @Test
    fun `fallback keeps what the person said`() {
        val rows = listOf(
            row(1, true, "Хочу лендинг для бара", "2026-12-08", 10),
            row(2, false, "Сделаю демо", "2026-12-08", 11),
            row(3, true, "Дедлайн пятница", "2026-12-08", 12),
        )
        val text = EpisodeBuilder.fallback(rows)
        assertTrue(text.orEmpty().contains("лендинг для бара"))
        assertTrue(text.orEmpty().contains("Дедлайн пятница"))
    }

    @Test
    fun `parse takes json summary`() {
        val text = EpisodeBuilder.parse("""{"summary":"Обсуждали лендинг и сроки."}""")
        assertEquals("Обсуждали лендинг и сроки.", text)
    }

    @Test
    fun `clean drops secrets`() {
        assertNull(EpisodeBuilder.clean("Пароль от почты 1234"))
        assertNull(EpisodeBuilder.clean("токен abc"))
        assertEquals("Обсуждали сайт.", EpisodeBuilder.clean("Обсуждали сайт."))
    }

    @Test
    fun `prompt asks for json and includes dialogue`() {
        val prompt = EpisodeBuilder.prompt(
            "2026-12-08",
            listOf(row(1, true, "Нужен сайт", "2026-12-08", 10)),
        )
        assertTrue(prompt.contains("2026-12-08"))
        assertTrue(prompt.contains("Нужен сайт"))
        assertTrue(prompt.contains("JSON"))
    }
}
