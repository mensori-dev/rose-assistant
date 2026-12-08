package com.rose.assistant.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DigestBuilderTest {

    private fun input(
        hour: Int = 9,
        total: Int = 0,
        free: Int = 0,
        replied: Int = 0,
        approvals: Int = 0,
        batchTotal: Int = 0,
        batchSent: Int = 0,
        followUps: List<String> = emptyList(),
        reminders: List<String> = emptyList(),
        notes: Int = 0,
    ) = DigestBuilder.Input(
        hour = hour,
        total = total,
        free = free,
        replied = replied,
        pendingApprovals = approvals,
        batchTotal = batchTotal,
        batchSent = batchSent,
        followUps = followUps,
        reminders = reminders,
        notes = notes,
    )

    @Test
    fun `пусто значит молчим`() {
        assertEquals("", DigestBuilder.build(input()))
    }

    @Test
    fun `партия не собрана`() {
        val text = DigestBuilder.build(input(total = 20, free = 12))
        assertTrue(text.startsWith("Доброе утро."))
        assertTrue(text.contains("Партия не собрана, свободных 12"))
    }

    @Test
    fun `партия разослана`() {
        val text = DigestBuilder.build(input(batchTotal = 7, batchSent = 7))
        assertTrue(text.contains("Партия на сегодня разослана: 7"))
    }

    @Test
    fun `второй заход именами`() {
        val text = DigestBuilder.build(
            input(followUps = listOf("Ромашка", "Кофейня", "Автосервис", "Пекарня")),
        )
        assertTrue(text.contains("Пора второй заход: Ромашка, Кофейня, Автосервис и ещё 1"))
    }

    @Test
    fun `склонение заметок`() {
        assertEquals("дело", DigestBuilder.plural(1, "дело", "дела", "дел"))
        assertEquals("дела", DigestBuilder.plural(3, "дело", "дела", "дел"))
        assertEquals("дел", DigestBuilder.plural(11, "дело", "дела", "дел"))
        assertEquals("дел", DigestBuilder.plural(25, "дело", "дела", "дел"))
    }
}
