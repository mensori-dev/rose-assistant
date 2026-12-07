package com.rose.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Приложения, в которых Rose работает руками: открыть, прочитать, напечатать,
 * отправить. Список закрытый нарочно: в чужие приложения она не лезет.
 */
enum class RoseApp(
    val packages: List<String>,
    val title: String,
    val aliases: List<String>,
) {
    WHATSAPP(
        packages = listOf("com.whatsapp", "com.whatsapp.w4b"),
        title = "WhatsApp",
        aliases = listOf("ватсап", "вотсап", "вацап", "whatsapp"),
    ),
    VK(
        packages = listOf("com.vkontakte.android", "com.vk.im", "com.vk.android.messages"),
        title = "ВКонтакте",
        aliases = listOf("вк", "вконтакте", "vk"),
    ),
    TELEGRAM(
        packages = listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        title = "Telegram",
        aliases = listOf("телеграм", "телеграмм", "telegram"),
    ),
    ;

    /** Ищет приложение по отдельному слову, чтобы «открой вкладку» не стало ВК. */
    companion object {
        fun byAlias(text: String): RoseApp? {
            val words = text
                .split(' ', ',', '.', '!', '?', ':', ';', '-', '—')
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
            return entries.firstOrNull { app -> app.aliases.any { alias -> alias in words } }
        }
    }
}

data class ScreenSnapshot(
    val packageName: String,
    val lines: List<String>,
) {
    fun text(limit: Int = 2500): String = lines.joinToString("\n").take(limit)
}

/**
 * Глаза и руки Rose. Служба доступности держится системой, а здесь лежит ссылка
 * на неё и все действия: прочитать экран, нажать по тексту, напечатать, отправить.
 * Все действия идут на главном потоке, потому что дерево окон чужое.
 */
object RoseEyes {

    const val NO_ACCESS =
        "Я пока не вижу экран. Зайди в Настройки → «Экран и руки» → " +
            "«Открыть настройки доступности» и включи Rose."

    const val NO_SCREEN =
        "Экран не читается: похоже, приложение ещё грузится или окно закрыто."

    const val NOT_ALLOWED =
        "Руками работаю только в WhatsApp, ВКонтакте и Telegram. Сюда не лезу."

    @Volatile
    private var connected: RoseAccessibilityService? = null

    fun attach(service: RoseAccessibilityService) {
        connected = service
    }

    fun detach(service: RoseAccessibilityService) {
        if (connected === service) connected = null
    }

    fun isConnected(): Boolean = connected != null

    /** Выдан ли доступ к экрану: проверяем системный список, а не только ссылку. */
    fun isEnabled(context: Context): Boolean {
        val expected = ComponentName(context, RoseAccessibilityService::class.java)
            .flattenToString()
        val raw = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return raw.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun openSettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Открывает приложение, если оно установлено. */
    suspend fun open(context: Context, app: RoseApp): Boolean = withContext(Dispatchers.Main) {
        val pm = context.packageManager
        val intent = app.packages.asSequence()
            .mapNotNull { runCatching { pm.getLaunchIntentForPackage(it) }.getOrNull() }
            .firstOrNull() ?: return@withContext false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.isSuccess
    }

    /** Читает то, что сейчас на экране, сверху вниз. */
    suspend fun read(): ScreenSnapshot? = onMain {
        val service = connected ?: return@onMain null
        val root = service.rootInActiveWindow ?: return@onMain null
        val lines = ArrayList<String>()
        walk(root, lines, 0)
        if (lines.isEmpty()) return@onMain null
        ScreenSnapshot(root.packageName?.toString().orEmpty(), lines)
    }

    /** Нажимает элемент, в тексте или описании которого есть [query]. */
    suspend fun tap(query: String): String = onMain {
        val service = connected ?: return@onMain NO_ACCESS
        val root = service.rootInActiveWindow ?: return@onMain NO_SCREEN
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return@onMain "Скажи, по какому тексту нажать."

        val found = ArrayList<AccessibilityNodeInfo>()
        find(root, found) { label(it).lowercase(Locale.ROOT).contains(needle) }
        if (found.isEmpty()) return@onMain "На экране не нашла «$query»."

        val target = found.firstOrNull { it.isClickable && it.isEnabled }
            ?: found.asSequence().mapNotNull { clickableParent(it) }.firstOrNull()
            ?: return@onMain "Нашла «${label(found.first())}», но она не нажимается."

        if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            "Нажала «${label(found.first())}»."
        } else {
            "Кнопка «${label(found.first())}» есть, а нажатие не прошло."
        }
    }

    /** Печатает текст в поле ввода: в фокусное, иначе в последнее на экране. */
    suspend fun type(text: String): String = onMain {
        val service = connected ?: return@onMain NO_ACCESS
        val root = service.rootInActiveWindow ?: return@onMain NO_SCREEN
        if (!allowed(root)) return@onMain NOT_ALLOWED
        if (text.isBlank()) return@onMain "Нечего печатать."

        val fields = ArrayList<AccessibilityNodeInfo>()
        collectEditable(root, fields)
        val target = fields.firstOrNull { it.isFocused } ?: fields.lastOrNull()
            ?: return@onMain "На экране нет поля ввода."

        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text,
            )
        }
        if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            "Напечатала: $text"
        } else {
            "Поле нашла, а текст не вставился. Попробуй ещё раз, когда экран догрузится."
        }
    }

    /** Нажимает кнопку отправки в открытом чате. */
    suspend fun send(): String = onMain {
        val service = connected ?: return@onMain NO_ACCESS
        val root = service.rootInActiveWindow ?: return@onMain NO_SCREEN
        if (!allowed(root)) return@onMain NOT_ALLOWED

        val found = ArrayList<AccessibilityNodeInfo>()
        find(root, found) { node ->
            val text = label(node).lowercase(Locale.ROOT)
            text == "отправить" || text == "send" ||
                text == "отправить сообщение" || text == "send message" ||
                text.startsWith("отправить ") || text.startsWith("send ")
        }
        val target = found.firstOrNull { it.isClickable && it.isEnabled }
            ?: found.asSequence().mapNotNull { clickableParent(it) }.firstOrNull()
            ?: return@onMain "Кнопки отправки не вижу."

        if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            "Отправила."
        } else {
            "Кнопка отправки есть, а нажать не дало."
        }
    }

    suspend fun back(): String = onMain {
        val service = connected ?: return@onMain NO_ACCESS
        if (service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) {
            "Назад."
        } else {
            "Не получилось нажать «назад»."
        }
    }

    // --- внутреннее ---

    private suspend fun <T> onMain(block: () -> T): T = withContext(Dispatchers.Main) {
        block()
    }

    private fun allowed(root: AccessibilityNodeInfo): Boolean {
        val pkg = root.packageName?.toString().orEmpty()
        return RoseApp.entries.any { pkg in it.packages }
    }

    private fun walk(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 40 || out.size >= 200) return
        val text = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()
        val label = text?.takeIf { it.isNotEmpty() }
            ?: desc?.takeIf { it.isNotEmpty() }
        when {
            label != null -> {
                val line = if (node.isEditable) "поле: $label" else label
                if (out.lastOrNull() != line) out.add(line)
            }

            node.isEditable -> if (out.lastOrNull() != "поле ввода") out.add("поле ввода")
        }
        for (index in 0 until node.childCount) {
            val child = runCatching { node.getChild(index) }.getOrNull() ?: continue
            walk(child, out, depth + 1)
        }
    }

    private fun collectEditable(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (node == null || out.size >= 10) return
        if (node.isEditable) out.add(node)
        for (index in 0 until node.childCount) {
            collectEditable(runCatching { node.getChild(index) }.getOrNull(), out)
        }
    }

    private fun find(
        node: AccessibilityNodeInfo?,
        out: MutableList<AccessibilityNodeInfo>,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ) {
        if (node == null || out.size >= 10) return
        if (predicate(node)) out.add(node)
        for (index in 0 until node.childCount) {
            find(runCatching { node.getChild(index) }.getOrNull(), out, predicate)
        }
    }

    private fun clickableParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current = node.parent
        var hops = 0
        while (current != null && hops < 6) {
            if (current.isClickable && current.isEnabled) return current
            current = current.parent
            hops++
        }
        return null
    }

    private fun label(node: AccessibilityNodeInfo): String =
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: node.contentDescription?.toString()?.trim().orEmpty()
}
