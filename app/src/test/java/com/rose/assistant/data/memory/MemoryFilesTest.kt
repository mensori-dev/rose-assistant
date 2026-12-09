package com.rose.assistant.data.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryFilesTest {

    @Test
    fun `факты переживают запись и чтение`() {
        val markdown = MemoryFiles.renderFacts(
            listOf("зовут Андрей", "любит кофе без сахара"),
            updatedAt = 123456789L,
        )
        assertEquals(123456789L, MemoryFiles.updatedAt(markdown))
        assertEquals(
            listOf("зовут Андрей", "любит кофе без сахара"),
            MemoryFiles.parseFacts(markdown),
        )
    }

    @Test
    fun `чтение фактов не берёт заголовок и комментарий`() {
        val markdown = """
            <!-- updated: 1 -->
            # Факты

            - живёт в Чебоксарах
            без минуса
        """.trimIndent()
        assertEquals(
            listOf("живёт в Чебоксарах", "без минуса"),
            MemoryFiles.parseFacts(markdown),
        )
    }

    @Test
    fun `слияние не повторяет факты без регистра`() {
        val merged = MemoryFiles.mergeFacts(
            listOf("Зовут Андрей", "любит кофе"),
            listOf("зовут андрей", "работает на себя"),
        )
        assertEquals(listOf("Зовут Андрей", "любит кофе", "работает на себя"), merged)
    }

    @Test
    fun `резюме с датой читается обратно`() {
        val markdown = MemoryFiles.renderSummary("Разбирали лендинг для бара.", 999L)
        val parsed = MemoryFiles.parseSummary(markdown)
        assertEquals(999L, parsed?.first)
        assertEquals("Разбирали лендинг для бара.", parsed?.second)
    }

    @Test
    fun `дневник по дням пишется и читается`() {
        val markdown = MemoryFiles.renderEpisodes(
            "2026-12",
            listOf(
                Episode("2026-12-08", "Чинили голос Rose.", 0L),
                Episode("2026-12-09", "Собирали релиз 0.15.", 0L),
            ),
        )
        val parsed = MemoryFiles.parseEpisodes(markdown)
        assertEquals(2, parsed.size)
        assertEquals("2026-12-08", parsed[0].day)
        assertTrue(parsed[1].summary.contains("0.15"))
    }

    @Test
    fun `путь дневника по месяцу`() {
        assertEquals("memory/episodes/2026-12.md", MemoryFiles.episodesPath("2026-12"))
    }
}
