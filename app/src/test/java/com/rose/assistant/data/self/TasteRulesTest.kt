package com.rose.assistant.data.self

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Вкус рождается из повторения и эмоции, а не из одного «неплохо». */
class TasteRulesTest {

    @Test
    fun `обожаю и не люблю распознаются`() {
        val like = TasteRules.candidates("Обожаю дождь и утреннюю тишину!")
        assertTrue(like.any { it.kind == "like" && it.emotional && it.theme.contains("дождь") })

        val dislike = TasteRules.candidates("Не люблю спешку.")
        assertTrue(dislike.any { it.kind == "dislike" && it.theme == "спешку" })
    }

    @Test
    fun `когда после запятой не мешает`() {
        val list = TasteRules.candidates("Мне нравится, когда идёт дождь.")
        assertTrue(list.any { it.theme == "идет дождь" })
    }

    @Test
    fun `секреты не становятся вкусом`() {
        assertTrue(TasteRules.candidates("Обожаю твой пароль от почты").isEmpty())
    }

    @Test
    fun `созревание вкуса по повторениям`() {
        assertTrue(TasteRules.ready(2, emotional = true))
        assertFalse(TasteRules.ready(2, emotional = false))
        assertTrue(TasteRules.ready(3, emotional = false))
    }

    @Test
    fun `похожие темы склеиваются`() {
        assertTrue(TasteRules.sameTheme("дождь", "дожди"))
        assertTrue(TasteRules.sameTheme("утренняя тишина", "утренняя тишина"))
        assertFalse(TasteRules.sameTheme("дождь", "музыка"))
    }

    @Test
    fun `старый вкус тускнеет через два месяца`() {
        val now = 100L * 24 * 60 * 60_000L
        assertTrue(TasteRules.faded(now - 61L * 24 * 60 * 60_000L, now))
        assertFalse(TasteRules.faded(now - 10L * 24 * 60 * 60_000L, now))
    }
}
