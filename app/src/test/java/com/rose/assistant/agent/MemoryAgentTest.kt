package com.rose.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryAgentTest {

    private val agent = MemoryAgent()

    @Test
    fun `разбор ответа в объекте`() {
        val facts = agent.parse("""{"facts":["любит кофе без сахара","работает на кворке"]}""")
        assertEquals(listOf("любит кофе без сахара", "работает на кворке"), facts)
    }

    @Test
    fun `разбор мусора`() {
        assertTrue(agent.parse("нечего запоминать").isEmpty())
        assertTrue(agent.parse("{}").isEmpty())
    }

    @Test
    fun `секреты не запоминаются`() {
        val facts = agent.filter(
            listOf(
                "мой пароль от почты qwerty",
                "пин-код карты 4321",
                "токен бота лежит в заметках",
                "номер карты 2200123456789012",
                "работает на кворке",
            ),
            emptyList(),
        )
        assertEquals(listOf("работает на кворке"), facts)
    }

    @Test
    fun `длинные цифры не запоминаются`() {
        val facts = agent.filter(listOf("телефон 89261234567"), emptyList())
        assertTrue(facts.isEmpty())
    }

    @Test
    fun `повторы известного схлопываются`() {
        val facts = agent.filter(
            listOf("любит кофе без сахара", "Кофе без сахара"),
            listOf("любит кофе без сахара"),
        )
        assertTrue(facts.isEmpty())
    }

    @Test
    fun `не больше трёх фактов`() {
        val facts = agent.filter(
            listOf("любит кофе", "живёт в Липецке", "работает на кворке", "есть кот"),
            emptyList(),
        )
        assertEquals(3, facts.size)
        assertFalse(facts.any { it == "есть кот" })
    }
}
