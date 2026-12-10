package com.rose.assistant.voice

import org.junit.Assert.assertTrue
import org.junit.Test

/** Грубая оценка слышимости: шум прижимает, чистая речь проходит. */
class VoiceQualityTest {

    @Test
    fun `чистая речь с фразой считается надёжной`() {
        val score = offlineConfidence("поставь таймер на десять минут", peak = 3000.0, floor = 40.0)
        assertTrue("score=$score", score > 0.8f)
    }

    @Test
    fun `тихая речь в шуме ненадёжна`() {
        val score = offlineConfidence("отправь", peak = 900.0, floor = 700.0)
        assertTrue("score=$score", score < 0.55f)
    }

    @Test
    fun `одно слово в тишине ещё проходит`() {
        val score = offlineConfidence("стоп", peak = 2500.0, floor = 30.0)
        assertTrue("score=$score", score > 0.7f)
    }

    @Test
    fun `пустая фраза не бывает надёжной`() {
        val score = offlineConfidence("", peak = 2500.0, floor = 30.0)
        assertTrue("score=$score", score < 0.5f)
    }
}
