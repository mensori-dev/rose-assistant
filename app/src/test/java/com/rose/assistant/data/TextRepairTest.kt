package com.rose.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Битый текст можно вернуть, а нормальный трогать нельзя. */
class TextRepairTest {

    private fun broken(original: String): String =
        original.toByteArray(Charsets.UTF_8).toString(charset("IBM866"))

    @Test
    fun `битая кириллица восстанавливается`() {
        val original = "Ты — Rose, персональный цифровой ассистент"
        assertTrue(TextRepair.looksBroken(broken(original)))
        assertEquals(original, TextRepair.fix(broken(original)))
    }

    @Test
    fun `обычный текст не считается битым`() {
        assertFalse(TextRepair.looksBroken("Дома, на работе, в аптеке"))
        assertEquals(null, TextRepair.fix("Дома, на работе"))
    }
}
