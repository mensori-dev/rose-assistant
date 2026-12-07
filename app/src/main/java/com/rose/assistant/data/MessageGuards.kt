package com.rose.assistant.data

/**
 * Общий стоп-лист для автоответов и первых сообщений: цена, сроки, обещания.
 * Раньше два списка жили порознь и расходились, а «бесплатно» и «приеду»
 * проходили мимо обоих.
 */
object MessageGuards {

    private val UNSAFE_MARKERS = listOf(
        "₽", "руб", "цен", "стоим", "срок", "оплат", "гарант", "скидк",
        "договор", "бесплат", "подар", "обеща", "позвон", "приеду", "приед", "встреч",
    )

    fun isUnsafe(text: String): Boolean {
        val lower = text.lowercase()
        return UNSAFE_MARKERS.any { lower.contains(it) }
    }
}
