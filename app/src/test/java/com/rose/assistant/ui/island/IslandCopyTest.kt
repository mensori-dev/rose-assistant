package com.rose.assistant.ui.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandCopyTest {

    @Test
    fun `думаю сменяется на смотрю глубже`() {
        assertEquals("Думаю…", IslandCopy.thinking(0))
        assertEquals("Думаю…", IslandCopy.thinking(2_499))
        assertEquals("Смотрю глубже…", IslandCopy.thinking(2_500))
        assertEquals("Смотрю глубже…", IslandCopy.thinking(6_999))
        assertEquals("Секунду…", IslandCopy.thinking(7_000))
    }

    @Test
    fun `короткий текст не трогаем`() {
        assertEquals("Слушаю…", IslandCopy.shorten("Слушаю…", 40))
    }

    @Test
    fun `длинный текст режется по границе слова`() {
        assertEquals("привет мир…", IslandCopy.shorten("привет мир как дела", 12))
    }

    @Test
    fun `переводы строк схлопываются в пробел`() {
        assertEquals("шаг 2 из 5", IslandCopy.oneLine("шаг 2\nиз    5"))
    }

    @Test
    fun `хвостовая пунктуация не дублируется перед многоточием`() {
        assertEquals("готово…", IslandCopy.shorten("готово, и правда готово", 9))
    }

    @Test
    fun `пустая строка остаётся пустой`() {
        assertEquals("", IslandCopy.shorten("   \n  ", 20))
    }

    @Test
    fun `импульс получает минуты`() {
        assertEquals("Через 20 мин: пара", IslandCopy.nudgeTitle("пара", 20))
        assertEquals("Скоро: пара", IslandCopy.nudgeTitle("пара", 1))
    }
}

class IslandNudgeQueueTest {

    @Test
    fun `одно событие показывается один раз`() {
        val queue = IslandNudgeQueue()
        val nudge = AmbientNudge(id = "reminder:1:100", title = "Скоро пара")
        assertTrue(queue.offer(nudge, 1_000L))
        assertFalse(queue.offer(nudge, 2_000L))
        assertTrue(queue.seen("reminder:1:100"))
    }

    @Test
    fun `повод ждёт кулдаун`() {
        val queue = IslandNudgeQueue(cooldownMs = 10_000L)
        assertTrue(queue.offer(AmbientNudge(id = "a", title = "a"), 1_000L))
        assertFalse(queue.offer(AmbientNudge(id = "b", title = "b"), 2_000L))
        assertTrue(queue.offer(AmbientNudge(id = "c", title = "c"), 12_000L))
    }

    @Test
    fun `разные поводы не мешают друг другу`() {
        val queue = IslandNudgeQueue()
        assertTrue(queue.offer(AmbientNudge(id = "a", title = "a", reason = "reminder"), 1_000L))
        assertTrue(queue.offer(AmbientNudge(id = "b", title = "b", reason = "lesson"), 2_000L))
    }

    @Test
    fun `пустой id не показываем`() {
        val queue = IslandNudgeQueue()
        assertFalse(queue.offer(AmbientNudge(id = "", title = "что-то"), 1_000L))
    }

    @Test
    fun `в час не больше двух реплик`() {
        val queue = IslandNudgeQueue(cooldownMs = 0L)
        assertTrue(queue.offer(AmbientNudge(id = "a", title = "a", reason = "r1"), 1_000L))
        assertTrue(queue.offer(AmbientNudge(id = "b", title = "b", reason = "r2"), 2_000L))
        assertFalse(queue.offer(AmbientNudge(id = "c", title = "c", reason = "r3"), 3_000L))
        assertEquals(2, queue.lastHour(3_000L))
    }

    @Test
    fun `через час лимит снова свободен`() {
        val queue = IslandNudgeQueue(cooldownMs = 0L)
        assertTrue(queue.offer(AmbientNudge(id = "a", title = "a", reason = "r1"), 1_000L))
        assertTrue(queue.offer(AmbientNudge(id = "b", title = "b", reason = "r2"), 2_000L))
        val later = 1_000L + IslandNudgeQueue.HOUR_MS + 1
        assertTrue(queue.offer(AmbientNudge(id = "c", title = "c", reason = "r3"), later))
    }
}
