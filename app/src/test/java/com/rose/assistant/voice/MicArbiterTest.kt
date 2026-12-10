package com.rose.assistant.voice

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Микрофон один на процесс: проверяем, что владельцы вытесняют друг друга,
 * чужое освобождение не сбивает состояние и слушатели получают переходы.
 */
class MicArbiterTest {

    private val seen = mutableListOf<MicArbiter.Owner>()
    private val listener: (MicArbiter.Owner) -> Unit = { seen += it }

    @Before
    fun setUp() {
        // Арбитр общий на процесс: начинаем с чистого состояния.
        listOf(
            MicArbiter.Owner.WAKE,
            MicArbiter.Owner.ASR,
            MicArbiter.Owner.TTS,
        ).forEach { MicArbiter.release(it) }
        seen.clear()
        MicArbiter.addListener(listener)
    }

    @After
    fun tearDown() {
        MicArbiter.removeListener(listener)
        listOf(
            MicArbiter.Owner.WAKE,
            MicArbiter.Owner.ASR,
            MicArbiter.Owner.TTS,
        ).forEach { MicArbiter.release(it) }
    }

    @Test
    fun `диктовка забирает микрофон у детектора`() {
        MicArbiter.acquire(MicArbiter.Owner.WAKE)
        MicArbiter.acquire(MicArbiter.Owner.ASR)
        assertEquals(MicArbiter.Owner.ASR, MicArbiter.owner)
        MicArbiter.release(MicArbiter.Owner.ASR)
        assertEquals(MicArbiter.Owner.NONE, MicArbiter.owner)
    }

    @Test
    fun `повторный захват тем же владельцем ничего не меняет`() {
        MicArbiter.acquire(MicArbiter.Owner.WAKE)
        MicArbiter.acquire(MicArbiter.Owner.WAKE)
        assertEquals(MicArbiter.Owner.WAKE, MicArbiter.owner)
        // Один переход WAKE, без второго уведомления на повторный захват.
        assertEquals(1, seen.count { it == MicArbiter.Owner.WAKE })
    }

    @Test
    fun `чужое освобождение не отбирает микрофон`() {
        MicArbiter.acquire(MicArbiter.Owner.TTS)
        MicArbiter.release(MicArbiter.Owner.ASR)
        assertEquals(MicArbiter.Owner.TTS, MicArbiter.owner)
    }

    @Test
    fun `освобождение зовёт слушателей с NONE`() {
        MicArbiter.acquire(MicArbiter.Owner.WAKE)
        MicArbiter.release(MicArbiter.Owner.WAKE)
        assertEquals(MicArbiter.Owner.NONE, seen.last())
    }

    @Test
    fun `сбой одного слушателя не ломает остальных`() {
        MicArbiter.addListener { throw IllegalStateException("сломан") }
        MicArbiter.acquire(MicArbiter.Owner.WAKE)
        assertTrue(seen.contains(MicArbiter.Owner.WAKE))
    }
}
