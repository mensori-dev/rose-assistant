package com.rose.assistant.data.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Формат memory/threads.md: разбор, сборка и слияние без Android. */
class StoryThreadsTest {

    @Test
    fun `разбор и сборка сохраняют поля`() {
        val source = StoryThreadStore.render(
            listOf(
                StoryThread("ремонт на кухне", isOpen = true, returns = 1, note = "ждём мастера"),
                StoryThread("поиск работы", isOpen = false, returns = 2),
            ),
        )
        val parsed = StoryThreadStore.parse(source)
        assertEquals(2, parsed.size)
        assertEquals("ремонт на кухне", parsed[0].title)
        assertEquals(1, parsed[0].returns)
        assertTrue(parsed[0].isOpen)
        assertEquals("ждём мастера", parsed[0].note)
        assertFalse(parsed[1].isOpen)
    }

    @Test
    fun `нить с двумя возвратами закрыта`() {
        val parsed = StoryThreadStore.parse("- [open] тема | возвратов: 2")
        assertEquals(1, parsed.size)
        assertFalse(parsed.single().isOpen)
    }

    @Test
    fun `секреты и длинные цифры не попадают в сюжеты`() {
        val parsed = StoryThreadStore.parse(
            "- [open] пароль от почты | возвратов: 0\n" +
                "- [open] код 123456 | возвратов: 0\n" +
                "- [open] новая работа | возвратов: 0",
        )
        assertEquals(1, parsed.size)
        assertEquals("новая работа", parsed.single().title)
    }

    @Test
    fun `слияние берёт свежую запись и не теряет счётчик`() {
        val local = listOf(StoryThread("ремонт", isOpen = true, returns = 0, lastAt = 100))
        val remote = listOf(StoryThread("ремонт", isOpen = true, returns = 1, lastAt = 200))
        val merged = StoryThreadStore.merge(local, remote)
        assertEquals(1, merged.size)
        assertEquals(1, merged.single().returns)
    }

    @Test
    fun `чужие нити добавляются к своим`() {
        val local = listOf(StoryThread("ремонт", lastAt = 100))
        val remote = listOf(StoryThread("свадьба", lastAt = 200))
        val merged = StoryThreadStore.merge(local, remote)
        assertEquals(2, merged.size)
        assertEquals("свадьба", merged.first().title)
    }
}
