package com.rose.assistant.automation

import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.local.Lead

class BatchPlanner(private val client: ChatClient = ChatClient()) {

    suspend fun compose(settings: RoseSettings, lead: Lead, sessionId: String): String {
        val prompt = buildString {
            appendLine("Составь первое сообщение в WhatsApp местному бизнесу от разработчика сайтов.")
            appendLine("Компания: ${lead.name}")
            if (lead.niche.isNotBlank()) appendLine("Ниша: ${lead.niche}")
            if (lead.city.isNotBlank()) appendLine("Город: ${lead.city}")
            if (lead.address.isNotBlank()) appendLine("Адрес: ${lead.address}")
            if (lead.site.isNotBlank()) appendLine("Сайт: ${lead.site}")
            appendLine("Правила: по-русски, живо и по делу, два-три предложения, до 300 символов.")
            appendLine("Без цены, сроков, обещаний, слов «оплата», «предоплата», «гарантия», «скидка».")
            appendLine("Не пиши «у вас нет сайта» и не задавай анкетных вопросов.")
            appendLine("Предложи показать готовый пример под их бизнес.")
            appendLine("Без длинного тире и без эмодзи. Верни только текст сообщения.")
        }
        val reply = client.complete(settings, listOf(ChatMessage("user", prompt)), sessionId = sessionId)
        val clean = sanitize(reply)
        return if (forbidden(clean)) fallback(lead) else clean
    }

    fun fallback(lead: Lead): String {
        val city = lead.city.ifBlank { "вашем городе" }
        return "Здравствуйте! Я делаю сайты для местного бизнеса в $city. " +
            "Подготовил бы пример под ${lead.name}: короткая страница с ценами и записью. " +
            "Могу показать, как это выглядит, если интересно?"
    }

    private fun sanitize(text: String): String =
        text.trim()
            .trim('"')
            .replace(Regex("\\s+"), " ")
            .take(400)

    private fun forbidden(text: String): Boolean {
        val lower = text.lowercase()
        return listOf(
            "₽", "руб", "цена", "стоим", "срок", "оплат", "предоплат",
            "гарант", "скидк", "у вас нет сайта",
        ).any { lower.contains(it) }
    }
}
