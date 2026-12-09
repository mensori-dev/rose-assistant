package com.rose.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CommandTextTest {

    @Test
    fun `срезает обращение Роуз`() {
        assertEquals(
            "напомни в 18:30 купить хлеб",
            CommandText.normalize("Роуз, напомни в 18:30 купить хлеб"),
        )
    }

    @Test
    fun `срезает вариант Роза и вежливое эй`() {
        assertEquals(
            "поставь будильник на 7 утра",
            CommandText.normalize("Эй Роза, поставь будильник на 7 утра"),
        )
    }

    @Test
    fun `срезает пожалуйста перед командой`() {
        assertEquals(
            "поставь будильник на 7",
            CommandText.normalize("Пожалуйста, поставь будильник на 7"),
        )
    }

    @Test
    fun `срезает обращение и пожалуйста вместе`() {
        assertEquals(
            "напомни через час позвонить маме",
            CommandText.normalize("Роуз, пожалуйста, напомни через час позвонить маме"),
        )
    }

    @Test
    fun `обычное слово не портит`() {
        assertEquals("розовый слон", CommandText.normalize("розовый слон"))
        assertEquals("нужно проверить", CommandText.normalize("нужно проверить"))
    }

    @Test
    fun `одно обращение даёт пустую строку`() {
        assertEquals("", CommandText.normalize("Роуз"))
    }
}
