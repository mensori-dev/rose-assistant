package com.rose.assistant.api

/**
 * Модель иногда присылает вызов инструмента вместо ответа. У нас нативных
 * вызовов нет, поэтому такой блок обязан исчезнуть до ленты и до озвучки:
 * человек не должен слышать `<tool_call>{"name": ...}</tool_call>`.
 *
 * Чистим только то, что действительно похоже на вызов. Обычный текст с
 * угловыми скобками или JSON-примером в разговоре не трогаем.
 */
object ReplyCleaner {

    private val CALL_TAG = Regex(
        "(?is)<(tool_call|tool_calls|function_call)\\b[^>]*>.*?</\\1\\s*>",
    )

    /** Незакрытый тег: модель оборвалась на середине вызова. */
    private val DANGLING_TAG = Regex(
        "(?is)<(tool_call|tool_calls|function_call)\\b.*$",
    )

    private val FENCED_JSON = Regex(
        "(?is)```[a-z_]*\\s*[{]\\s*\"(?:name|tool|function)\"\\s*:.*?```",
    )

    /**
     * Голый JSON-вызов. Фигурные скобки только в классах `[{]` / `[}]`:
     * Android компилирует регекспы через ICU и падает на голой `}`,
     * хотя на JVM всё проходит. Именно на этом 11.12 приложение вылетало.
     */
    private val BARE_CALL = Regex(
        "(?is)^\\s*[{]\\s*\"(?:name|tool|function)\"\\s*:.*[}]\\s*$",
    )

    /** Был ли в ответе вызов инструмента. */
    fun hadCall(text: String): Boolean =
        CALL_TAG.containsMatchIn(text) ||
            DANGLING_TAG.containsMatchIn(text) ||
            FENCED_JSON.containsMatchIn(text) ||
            BARE_CALL.containsMatchIn(text.trim())

    /** Текст без вызовов. Может оказаться пустым: тогда ответа по сути нет. */
    fun clean(text: String): String {
        var clean = text
            .replace(CALL_TAG, " ")
            .replace(DANGLING_TAG, " ")
            .replace(FENCED_JSON, " ")
        if (BARE_CALL.matches(clean.trim())) clean = ""
        return clean
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }
}
