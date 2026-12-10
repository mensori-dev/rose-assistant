package com.rose.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Женский род чинится только у Rose, чужие слова не трогаем. */
class ActionStyleTest {

    @Test
    fun `мужские формы о себе становятся женскими`() {
        assertEquals("Поняла, поставила таймер.", ActionStyle.feminize("Понял, поставил таймер."))
        assertEquals("я не поняла вопрос.", ActionStyle.feminize("я не понял вопрос."))
        assertEquals("сделала и записала.", ActionStyle.feminize("сделал и записал."))
        assertEquals("нашла, но забыла.", ActionStyle.feminize("нашёл, но забыл."))
    }

    @Test
    fun `чужие слова не ломаются`() {
        assertEquals("Понял-понял, это твой выбор.", ActionStyle.feminize("Понял-понял, это твой выбор."))
        assertEquals("Он сказал, что понял.", ActionStyle.feminize("Он сказал, что понял."))
        assertEquals("Понятия не имею.", ActionStyle.feminize("Понятия не имею."))
    }
}
