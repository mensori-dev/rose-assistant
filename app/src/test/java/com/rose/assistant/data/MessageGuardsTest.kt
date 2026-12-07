package com.rose.assistant.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageGuardsTest {

    @Test
    fun `цена и сроки не проходят`() {
        assertTrue(MessageGuards.isUnsafe("Сайт будет стоить 50 000 ₽"))
        assertTrue(MessageGuards.isUnsafe("Срок: три дня"))
    }

    @Test
    fun `обещания и бесплатность не проходят`() {
        assertTrue(MessageGuards.isUnsafe("Сделаю бесплатно"))
        assertTrue(MessageGuards.isUnsafe("Подарю вам лендинг"))
        assertTrue(MessageGuards.isUnsafe("Обещаю, приеду завтра"))
        assertTrue(MessageGuards.isUnsafe("Позвоню вечером"))
    }

    @Test
    fun `обычный безопасный ответ проходит`() {
        assertFalse(MessageGuards.isUnsafe("Здравствуйте! Могу показать пример под ваш бизнес."))
        assertFalse(MessageGuards.isUnsafe("Подскажите, что нужно сделать?"))
    }
}
