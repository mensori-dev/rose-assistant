package com.rose.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Секреты не должны попадать в память, остальное личное можно. */
class SecretGuardTest {

    @Test
    fun `пароли коды токены и карты ловятся`() {
        assertTrue(SecretGuard.hasSecret("мой пароль от почты qwerty"))
        assertTrue(SecretGuard.hasSecret("код из смс 1234"))
        assertTrue(SecretGuard.hasSecret("токен gh_abc"))
        assertTrue(SecretGuard.hasSecret("карта 4276 1234 5678 9012"))
        assertTrue(SecretGuard.hasSecret("cvv 123"))
    }

    @Test
    fun `обычное личное не считается секретом`() {
        assertFalse(SecretGuard.hasSecret("болел ангиной в ноябре"))
        assertFalse(SecretGuard.hasSecret("зарплата пришла 40 тысяч"))
        assertFalse(SecretGuard.hasSecret("поссорился с братом"))
    }

    @Test
    fun `из дневника выпадают только предложения с секретом`() {
        val text = "Гуляли в парке. Пароль от вайфая 12345678. Вечером смотрели фильм."
        val clean = SecretGuard.clean(text)
        assertTrue(clean.contains("Гуляли в парке"))
        assertTrue(clean.contains("смотрели фильм"))
        assertFalse(clean.contains("пароль"))
    }

    @Test
    fun `пустой текст остаётся пустым`() {
        assertEquals("", SecretGuard.clean(""))
    }
}
