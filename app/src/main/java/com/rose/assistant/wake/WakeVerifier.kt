package com.rose.assistant.wake

import android.content.Context
import android.os.SystemClock
import com.rose.assistant.CrashLog
import com.rose.assistant.voice.AsrEngine
import kotlin.math.sqrt

/**
 * Проверка имени по русской речи.
 *
 * Английский детектор слова не слышит русское «Роза», зато русская модель
 * распознавания слышит его уверенно. Чтобы не жечь батарею постоянным
 * распознаванием, модель запускается только когда в микрофоне была речь и
 * она закончилась: берём последние три секунды, распознаём и ищем имя.
 *
 * Работает в потоке слуха: пока идёт распознавание короткого окна, новые
 * сэмплы копятся в буфере AudioRecord.
 */
class WakeVerifier(private val context: Context) {

    private val frames = ArrayDeque<ShortArray>()
    private var speaking = false
    private var quietFrames = 0
    private var speechFrames = 0
    private var noiseFloor = 0.0
    private var lastCheckAt = 0L

    /**
     * Скормить очередной кусок микрофона. Возвращает распознанный текст,
     * когда фраза закончилась и её удалось разобрать.
     */
    fun feed(samples: ShortArray, count: Int): String? {
        if (count <= 0) return null
        val rms = rms(samples, count)
        if (noiseFloor <= 0.0) noiseFloor = rms
        val threshold = maxOf(SPEECH_MIN, noiseFloor * 2.2)
        val speech = rms > threshold
        if (!speech) noiseFloor = noiseFloor * 0.98 + rms * 0.02

        frames.addLast(samples.copyOf(count))
        var total = frames.sumOf { it.size }
        while (total > MAX_SAMPLES && frames.size > 1) {
            total -= frames.removeFirst().size
        }

        if (speech) {
            speaking = true
            quietFrames = 0
            speechFrames++
            return null
        }
        if (!speaking) return null
        quietFrames++
        if (quietFrames < QUIET_FRAMES) return null

        speaking = false
        val hadSpeech = speechFrames >= MIN_SPEECH_FRAMES
        speechFrames = 0
        if (!hadSpeech) {
            // Тихий шорох: буфер не выбрасываем, вдруг человек только начал.
            return null
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastCheckAt < CHECK_PAUSE_MS) return null
        lastCheckAt = now

        val audio = snapshot()
        val started = SystemClock.elapsedRealtime()
        val text = AsrEngine.transcribe(context, audio)
        val cost = SystemClock.elapsedRealtime() - started
        // Диагностика проверки: видно, сколько звука ушло, сколько заняло
        // распознавание и что именно оно услышало (включая пустоту).
        CrashLog.write(
            "wake",
            "check ${audio.size / 16}ms cost=${cost}ms «${text?.take(80).orEmpty()}»",
        )
        if (text.isNullOrBlank()) {
            // Пустота значит «не разобрала», а не «человек молчал». Буфер
            // оставляем: следующая попытка дополнит его и слово сложится.
            return null
        }
        // Разобрала речь: окно отработано, начинаем новое.
        frames.clear()
        return text
    }

    /** После срабатывания буфер не должен второй раз открыть чат тем же словом. */
    fun reset() {
        frames.clear()
        speaking = false
        quietFrames = 0
        speechFrames = 0
    }

    /** Снимок буфера без очистки: пустой разбор не должен терять звук. */
    private fun snapshot(): FloatArray {
        val total = frames.sumOf { it.size }
        val out = FloatArray(total)
        var offset = 0
        for (frame in frames) {
            for (index in frame.indices) {
                out[offset + index] = frame[index] / 32768f
            }
            offset += frame.size
        }
        return out
    }

    private fun rms(samples: ShortArray, count: Int): Double {
        var sum = 0.0
        for (index in 0 until count) {
            val value = samples[index].toDouble()
            sum += value * value
        }
        return sqrt(sum / count)
    }

    private companion object {
        /** Четыре секунды звука: две попытки позвать подряд тоже поместятся. */
        const val MAX_SAMPLES = 64_000
        /** Тишина 600 мс: «Ро-за» с маленькой паузой не режется пополам. */
        const val QUIET_FRAMES = 6
        /** Не меньше 300 мс речи, иначе это скрип двери, а не обращение. */
        const val MIN_SPEECH_FRAMES = 3
        /** Не чаще одной проверки в полсекунды: три попытки подряд не теряются. */
        const val CHECK_PAUSE_MS = 500L
        /** Нижний порог речи в единицах int16. */
        const val SPEECH_MIN = 280.0
    }
}
