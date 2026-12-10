package com.rose.assistant.wake

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Имя должно ловиться в живой речи и не открывать чат на «рос», «раз» и
 * «коза». Ошибки распознавания в одну букву допускаем.
 */
class WakeWordsTest {

    @Test
    fun `точные формы имени`() {
        assertTrue(WakeWords.matches("Роза"))
        assertTrue(WakeWords.matches("роуз"))
        assertTrue(WakeWords.matches("Роза, ты тут?"))
        assertTrue(WakeWords.matches("эй роузи"))
        assertTrue(WakeWords.matches("роз"))
    }

    @Test
    fun `одна ошибка распознавания не мешает`() {
        assertTrue(WakeWords.matches("роса"))
        assertTrue(WakeWords.matches("роза."))
        assertTrue(WakeWords.matches("роус"))
    }

    @Test
    fun `чужие короткие слова не открывают чат`() {
        assertFalse(WakeWords.matches("рос"))
        assertFalse(WakeWords.matches("раз"))
        assertFalse(WakeWords.matches("рост"))
        assertFalse(WakeWords.matches("коза"))
        assertFalse(WakeWords.matches("мимоза"))
        assertFalse(WakeWords.matches("пора спать"))
        assertFalse(WakeWords.matches(""))
    }

    @Test
    fun `имя без просьбы отличается от фразы с просьбой`() {
        assertTrue(WakeWords.isOnlyName("Роза"))
        assertTrue(WakeWords.isOnlyName("роза!"))
        assertFalse(WakeWords.isOnlyName("Роза, поставь таймер"))
        assertFalse(WakeWords.isOnlyName("коза"))
    }

    @Test
    fun `расстояние считается по буквам`() {
        assertTrue(WakeWords.distance("роза", "роса") == 1)
        assertTrue(WakeWords.distance("роза", "роза") == 0)
        assertTrue(WakeWords.distance("", "роза") == 4)
    }
}
