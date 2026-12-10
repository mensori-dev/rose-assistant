package com.rose.assistant.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Провал экранного прохода — не новость и не повод писать в чат каждые полчаса. */
class WatchNotesTest {

    @Test
    fun `провал чтения экрана не считается новостью`() {
        assertFalse(
            WatchNotes.isNews(
                "Экран не читается: приложение не отдаёт текст. Проверь доступность.",
            ),
        )
    }

    @Test
    fun `застревание и остановка не новость`() {
        assertFalse(WatchNotes.isNews("Застряла: экран не меняется пять шагов подряд. Остановилась."))
        assertFalse(WatchNotes.isNews("Остановилась: слишком много шагов. Проверь экран."))
    }

    @Test
    fun `нормальная заметка об экране это новость`() {
        assertTrue(
            WatchNotes.isNews("В чате три новых сообщения от мамы, ждёт ответа про поездку."),
        )
    }

    @Test
    fun `короткая заглушка не новость`() {
        assertFalse(WatchNotes.isNews("Пусто."))
        assertFalse(WatchNotes.isNews(null))
    }
}
