package com.rose.assistant.voice

import com.rose.assistant.CrashLog

/**
 * Один владелец микрофона на процесс.
 *
 * Раньше слух, диктовка и речь дёргали друг друга интентами `pause`/`resume`,
 * и в логе получалась гонка: `resume → paused → off`. Android отдаёт микрофон
 * только одному захватчику, поэтому вместо переписки состояний здесь одно
 * место, которое знает, кто сейчас говорит или слушает.
 *
 * Владельцы:
 * - WAKE — детектор слова «Роза»;
 * - ASR — распознавание речи человека;
 * - TTS — Rose озвучивает ответ.
 *
 * Правило простое: новый владелец вытесняет старого, а когда микрофон
 * освободился, слух возвращается сам. После речи Rose держим паузу, чтобы
 * детектор не услышал хвост собственного голоса.
 */
object MicArbiter {

    enum class Owner { NONE, WAKE, ASR, TTS }

    @Volatile
    var owner: Owner = Owner.NONE
        private set

    private val listeners = LinkedHashSet<(Owner) -> Unit>()

    /** Пауза после речи Rose: детектор не должен ловить её хвост. */
    const val AFTER_SPEECH_MS = 350L

    fun addListener(listener: (Owner) -> Unit) {
        synchronized(listeners) { listeners += listener }
    }

    fun removeListener(listener: (Owner) -> Unit) {
        synchronized(listeners) { listeners -= listener }
    }

    /**
     * Забрать микрофон. Тот же владелец повторно ничего не меняет: иначе
     * последовательные вызовы из одного места снова устраивали бы гонку.
     */
    fun acquire(next: Owner) {
        val previous: Owner
        synchronized(this) {
            if (owner == next) return
            previous = owner
            owner = next
            CrashLog.write("mic", "${previous.name} -> ${next.name}")
        }
        notifyListeners(next)
    }

    /** Отпустить микрофон, только если он всё ещё наш. */
    fun release(current: Owner) {
        synchronized(this) {
            if (owner != current) return
            owner = Owner.NONE
            CrashLog.write("mic", "${current.name} -> NONE")
        }
        notifyListeners(Owner.NONE)
    }

    /**
     * Слушатель не должен уронить весь арбитр: сбой одного владельца не
     * повод оставить остальных без микрофона.
     */
    private fun notifyListeners(next: Owner) {
        val snapshot = synchronized(listeners) { listeners.toList() }
        snapshot.forEach { listener ->
            runCatching { listener(next) }
                .onFailure { CrashLog.write("mic", "listener failed: $it") }
        }
    }
}
