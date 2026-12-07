package com.rose.assistant.automation

import java.util.Locale

/**
 * Опасные действия: их Rose не делает без подтверждения. Список общий для
 * агента и для локальных команд, чтобы правила не расходились.
 */
object DangerousActions {

    private val WORDS = listOf(
        "отправ", "send", "оплат", "оплата", "pay", "куп", "buy", "заказ", "order",
        "оформ", "checkout", "подтверд", "confirm", "удал", "delete", "позвон", "call",
        "перевест", "transfer", "списать", "пополн", "подпис", "subscribe",
        "withdraw", "checkout",
    )

    /** Приложения, где агент не нажимает и не печатает сам. */
    private val PACKAGES = setOf(
        "ru.sberbankmobile",
        "com.idamob.tinkoff.android",
        "ru.alfabank.mobile.android",
        "ru.vtb24.mobilebanking.android",
        "com.android.vending",
        "ru.ozon.app.android",
        "com.wildberries.ru",
        "ru.rostel",
    )

    fun isDangerous(label: String): Boolean {
        val value = label.lowercase(Locale.ROOT)
        return WORDS.any { value.contains(it) }
    }

    fun isDangerousPackage(packageName: String): Boolean =
        packageName.lowercase(Locale.ROOT) in PACKAGES
}
