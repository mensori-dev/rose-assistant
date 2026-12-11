package com.rose.assistant.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Вызов инструмента не должен попадать ни в ленту, ни в озвучку. */
class ReplyCleanerTest {

    @Test
    fun `сырой вызов вырезается целиком`() {
        val raw = "<tool_call>{\"name\": \"open_app\", \"arguments\": {\"app\": \"Часы\"}}</tool_call>"
        assertTrue(ReplyCleaner.hadCall(raw))
        assertEquals("", ReplyCleaner.clean(raw))
    }

    @Test
    fun `вызов внутри ответа оставляет только текст`() {
        val raw = "Сейчас открою.\n<tool_call>{\"name\":\"open_app\"}</tool_call>\nПроверяй."
        val clean = ReplyCleaner.clean(raw)
        assertTrue(clean.contains("Сейчас открою"))
        assertTrue(clean.contains("Проверяй"))
        assertFalse(clean.contains("tool_call"))
        assertFalse(clean.contains("open_app"))
    }

    @Test
    fun `незакрытый тег тоже вырезается`() {
        val raw = "Открываю Яндекс. <tool_call>{\"name\": \"open_app\", \"arg"
        val clean = ReplyCleaner.clean(raw)
        assertEquals("Открываю Яндекс.", clean)
    }

    @Test
    fun `вызов в блоке кода вырезается`() {
        val raw = "Готово.\n```json\n{\"name\": \"open_app\", \"arguments\": {}}\n```\nОткрыла."
        val clean = ReplyCleaner.clean(raw)
        assertFalse(clean.contains("open_app"))
        assertTrue(clean.contains("Готово"))
    }

    @Test
    fun `обычный json в разговоре не считается вызовом`() {
        val raw = "Пример ответа: {\"город\": \"Йошкар-Ола\", \"погода\": \"снег\"}"
        assertFalse(ReplyCleaner.hadCall(raw))
        assertEquals(raw, ReplyCleaner.clean(raw))
    }

    @Test
    fun `живой текст не портится`() {
        val raw = "Не нашла приложение часов. Открой его, и я поставлю таймер."
        assertEquals(raw, ReplyCleaner.clean(raw))
    }
}
