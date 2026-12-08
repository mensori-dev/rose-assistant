package com.rose.assistant.data

data class ModelOption(
    val id: String,
    val note: String,
    val vision: Boolean = false,
    val blind: Boolean = false,
)

/**
 * Подписка OpenCode Go. Проверено 07.12.2026: отмеченные «vision» модели
 * прочитали тестовую картинку, время ответа замерено из терминала.
 *
 * 08.12: пометку «слепая» с deepseek сняли: в OpenCode та же модель картинки
 * видит, а значит тест 07.12 шёл через кривой запрос, а не через модель.
 * Если сервер всё-таки откажет по фото, ChatClient сам переспросит у зрячей.
 */
val RECOMMENDED_MODELS: List<ModelOption> = listOf(
    ModelOption("deepseek-v4.1-flash", "по умолчанию, быстрая, живая; фото пробует сама"),
    ModelOption("hy4-flash", "быстрая и лёгкая, без картинок", blind = true),
    ModelOption("hy4", "умнее, но чуть медленнее", vision = true),
    ModelOption("glm-5.3-flash", "лёгкая, отвечает быстро", vision = true),
    ModelOption("glm-5.4", "умнее, для сложных задач", vision = true),
    ModelOption("kimi-k3", "аккуратная, хорошо с текстом", vision = true),
    ModelOption("qwen3.8-flash", "быстрая, коротко по делу", vision = true),
    ModelOption("minimax-m3.1-flash", "быстрая, простая", vision = true),
    ModelOption("minimax-m4", "самая шустрая в тесте", vision = true),
    ModelOption("gemini-4-argon", "хорошо понимает картинки", vision = true),
    ModelOption("gpt-6-luna", "сильная, но медленнее", vision = true),
    ModelOption("claude-haiku-5-5", "быстрая и спокойная", vision = true),
)

/** Всё, что отдаёт подписка OpenCode Go. */
val ALL_MODEL_IDS: List<String> = listOf(
    "beam-contributor",
    "claude-haiku-5-5",
    "deepseek-v4-pro",
    "deepseek-v4.1-flash",
    "gemini-4-argon",
    "glm-5.3",
    "glm-5.3-flash",
    "glm-5.4",
    "gpt-5.6-luna",
    "gpt-6-luna",
    "grok-4.7",
    "hy4",
    "hy4-flash",
    "iceman-contributor-free",
    "kimi-k3",
    "kimi-k3.1-pro",
    "longcat-2.5",
    "mimo-v2.6-flash",
    "mimo-v2.6-pro",
    "minimax-m3",
    "minimax-m3.1-flash",
    "minimax-m4",
    "muse-spark-1.2-contributor",
    "muse-spark-1.3-contributor",
    "qwen3.7-plus",
    "qwen3.8-flash",
    "qwen3.8-max",
    "qwen4-max",
    "step-5",
    "subq-savant-1.4-free",
)

/** Описание известной модели по id, иначе null. */
fun modelOption(id: String): ModelOption? =
    RECOMMENDED_MODELS.firstOrNull { it.id == id }
        ?: when (id) {
            "deepseek-v4-pro" -> ModelOption(id, "умная, но без картинок", blind = true)
            "glm-5.3" -> ModelOption(id, "умная, но без картинок", blind = true)
            "grok-4.7" -> ModelOption(id, "сейчас недоступна на подписке")
            "gpt-5.6-luna-fast" -> ModelOption(id, "сейчас недоступна на подписке")
            else -> null
        }
