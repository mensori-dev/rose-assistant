package com.rose.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneUtilsTest {

    @Test
    fun `восьмёрка в начале превращается в семёрку`() {
        assertEquals("79991234567", PhoneUtils.normalize("8 (999) 123-45-67"))
    }

    @Test
    fun `десять цифр получают код страны`() {
        assertEquals("79991234567", PhoneUtils.normalize("999 123-45-67"))
    }

    @Test
    fun `номер с плюсом и скобками нормализуется`() {
        assertEquals("79991234567", PhoneUtils.normalize("+7 (999) 123-45-67"))
    }

    @Test
    fun `короткий набор не телефон`() {
        assertNull(PhoneUtils.normalize("12345"))
    }

    @Test
    fun `пустая строка не телефон`() {
        assertNull(PhoneUtils.normalize(""))
    }

    @Test
    fun `международный номер до пятнадцати цифр проходит`() {
        assertEquals("442071838750", PhoneUtils.normalize("+44 20 7183 8750"))
    }
}
