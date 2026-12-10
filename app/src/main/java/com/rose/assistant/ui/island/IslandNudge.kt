package com.rose.assistant.ui.island

/**
 * Тихий импульс островка: повод показать одну короткую мысль, когда человек
 * ни о чём не спрашивал. Это не уведомление и не сообщение в чат, а мягкое
 * «кстати» на 4–5 секунд, которое можно проигнорировать без последствий.
 *
 * id обязан включать конкретное событие (напоминание + его время), чтобы
 * одно и то же напоминание не всплывало дважды. reason нужен для кулдауна
 * между разными событиями одного типа.
 */
data class AmbientNudge(
    val id: String,
    val title: String,
    val topic: String = title,
    val priority: Int = 1,
    val ttlMs: Long = 4_600L,
    val reason: String = "reminder",
)

/**
 * Очередь уже показанных импульсов. Живёт в службе и переживает пересоздание
 * окна. Ничего не хранит на диске: после перезапуска службы повторный импульс
 * по тому же событию допустим, но в пределах одной сессии спама не будет.
 */
class IslandNudgeQueue(private val cooldownMs: Long = DEFAULT_COOLDOWN_MS) {

    private val shownIds = mutableMapOf<String, Long>()
    private val reasonAt = mutableMapOf<String, Long>()

    /**
     * true — импульс можно показывать. Решение сразу резервирует id и тип,
     * чтобы два тика подряд не поставили один и тот же баннер в очередь.
     */
    fun offer(nudge: AmbientNudge, now: Long = System.currentTimeMillis()): Boolean {
        if (nudge.id.isBlank() || nudge.title.isBlank()) return false
        prune(now)
        if (shownIds.containsKey(nudge.id)) return false
        val last = reasonAt[nudge.reason]
        if (last != null && now - last < cooldownMs) return false
        shownIds[nudge.id] = now
        reasonAt[nudge.reason] = now
        return true
    }

    /** Видели ли уже это событие: пригодится проверкам и тестам. */
    fun seen(id: String): Boolean = shownIds.containsKey(id)

    private fun prune(now: Long) {
        shownIds.entries.removeAll { now - it.value > KEEP_MS }
        reasonAt.entries.removeAll { now - it.value > KEEP_MS }
    }

    companion object {
        /** Один тип повода не чаще раза в 45 минут. */
        const val DEFAULT_COOLDOWN_MS = 45 * 60_000L

        /** Через неделю историю можно забыть: старые события уже неактуальны. */
        const val KEEP_MS = 7 * 24 * 60 * 60_000L
    }
}
