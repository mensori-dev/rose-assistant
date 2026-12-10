package com.rose.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import com.rose.assistant.CrashLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.resume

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

    const val BROKEN = "Не получилось: экран не отвечает."

    @Volatile
    private var connected: RoseAccessibilityService? = null

    /**
     * Приложение на переднем плане. Служба доступности кладёт сюда только имя
     * пакета, без истории и без записи в журнал: островку хватает ответа
     * «видео это или текст». Живёт в памяти до следующей смены окна.
     */
    @Volatile
    private var foregroundPackage: String? = null

    fun reportForeground(pkg: String?) {
        foregroundPackage = pkg
    }

    fun foreground(): String? = foregroundPackage

    fun attach(service: RoseAccessibilityService) {
        connected = service
    }

    fun detach(service: RoseAccessibilityService) {
        if (connected === service) {
            connected = null
            // Без службы контекст неизвестен: не держим старое приложение.
            foregroundPackage = null
        }
    }

    fun isConnected(): Boolean = connected != null

    /**
     * Что служба реально умеет: снимок экрана и жесты (свайпы). Это не
     * догадка, а флаги, которые система выдала по конфигу службы.
     */
    fun capabilitiesText(): String = runCatching {
        val service = connected ?: return@runCatching "служба не подключена"
        val info = service.serviceInfo ?: return@runCatching "служба без сведений"
        val caps = info.capabilities
        val shot = caps and AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT != 0
        val gestures = caps and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES != 0
        "снимок экрана: ${if (shot) "да" else "нет"}, " +
            "жесты: ${if (gestures) "да" else "нет"}"
    }.getOrElse { error -> "не удалось спросить службу: ${error.javaClass.simpleName}" }

    /**
     * Честно говорит, что мешает глазам прямо сейчас. null — всё в порядке.
     * Системный список и живое подключение это разные вещи: бывает, доступ
     * включён, а служба ещё не поднялась после обновления.
     */
    fun problemText(context: Context): String? = when {
        !isEnabled(context) -> NO_ACCESS
        !isConnected() ->
            "Доступ к экрану включён, но служба ещё не подключилась. Открой " +
                "«Экран и руки» и переключи Rose туда-обратно, потом повтори."
        else -> null
    }

    /** Самопроверка для экрана «Экран и руки»: что на самом деле работает. */
    suspend fun health(context: Context): String {
        if (!isEnabled(context)) {
            return "Доступ выключен в системе. Rose сейчас не видит экран."
        }
        if (!isConnected()) {
            return "Доступ включён, но служба не подключилась. Переключи Rose " +
                "в настройках доступности туда-обратно."
        }
        val screen = read()
            ?: return "Служба подключена, но экран не отдаёт текст. Открой любое " +
                "приложение и проверь ещё раз."
        val lines = screen.lines.filter { it.isNotBlank() }
        if (lines.isEmpty()) {
            return "Служба подключена, но на экране нет читаемого текста."
        }
        val app = screen.packageName.ifBlank { "неизвестное приложение" }
        val caps = capabilitiesText()
        val hint = if (caps.contains("жесты: нет")) {
            "\nСвайпов нет: служба поднялась со старым конфигом. " +
                "Выключи Rose в настройках доступности и включи заново."
        } else {
            ""
        }
        return "Всё работает. Вижу «$app», ${lines.size} строк текста. Умею: $caps.$hint"
    }

    /** Выдан ли доступ к экрану: проверяем системный список, а не только ссылку. */
    fun isEnabled(context: Context): Boolean {
        val expected = ComponentName(context, RoseAccessibilityService::class.java)
        // Android пишет в настройки короткую форму
        // (com.rose.assistant/.automation.RoseAccessibilityService), а
        // flattenToString даёт длинную. Раньше сравнение было только с длинной,
        // поэтому включённая служба считалась выключенной и Rose отказывалась
        // смотреть экран при живом подключении.
        val full = expected.flattenToString()
        val short = expected.flattenToShortString()
        val raw = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return raw.split(':').any { entry ->
            val clean = entry.trim()
            clean.equals(full, ignoreCase = true) ||
                clean.equals(short, ignoreCase = true) ||
                ComponentName.unflattenFromString(clean)?.let { parsed ->
                    parsed.packageName == expected.packageName &&
                        parsed.className == expected.className
                } == true
        }
    }

    fun openSettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Открывает приложение, если оно установлено. */
    suspend fun open(context: Context, app: RoseApp): Boolean = withContext(Dispatchers.Main) {
        app.packages.asSequence()
            .mapNotNull { pkg -> launchIntent(context, pkg) }
            .firstOrNull()?.let { intent -> start(context, intent) } ?: false
    }

    /** Открывает любое приложение по имени пакета. */
    suspend fun openPackage(context: Context, packageName: String): Boolean =
        withContext(Dispatchers.Main) {
            val intent = launchIntent(context, packageName) ?: return@withContext false
            start(context, intent)
        }

    /** Открывает адрес в браузере: для сайтов надёжнее, чем набирать URL руками. */
    suspend fun openUrl(context: Context, url: String): Boolean = withContext(Dispatchers.Main) {
        val clean = url.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            return@withContext false
        }
        start(context, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(clean)))
    }

    private fun launchIntent(context: Context, packageName: String): Intent? =
        runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()

    private fun start(context: Context, intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** Пакет приложения, которое сейчас на экране. */
    suspend fun currentPackage(): String? = onMain {
        connected?.rootInActiveWindow?.packageName?.toString()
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
        if (found.isEmpty()) {
            CrashLog.write("eyes", "tap: не нашла «$query» в ${root.packageName}")
            return@onMain "На экране не нашла «$query»."
        }

        val target = found.firstOrNull { it.isClickable && it.isEnabled }
            ?: found.asSequence().mapNotNull { clickableParent(it) }.firstOrNull()
            ?: run {
                CrashLog.write("eyes", "tap: «$query» не нажимается")
                return@onMain "Нашла «${label(found.first())}», но она не нажимается."
            }

        if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            "Нажала «${label(found.first())}»."
        } else {
            CrashLog.write("eyes", "tap: ACTION_CLICK отказал для «$query»")
            "Кнопка «${label(found.first())}» есть, а нажатие не прошло."
        }
    }

    /** Печатает текст в поле ввода: в фокусное, иначе в последнее на экране. */
    suspend fun type(text: String): String = onMain {
        val service = connected ?: return@onMain NO_ACCESS
        val root = service.rootInActiveWindow ?: return@onMain NO_SCREEN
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

    /** Листает экран свайпом: вниз — дальше по списку. */
    suspend fun scroll(down: Boolean): String = onMain {
        val service = connected ?: return@onMain NO_ACCESS
        val metrics = service.resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val fromY = metrics.heightPixels * if (down) 0.72f else 0.3f
        val toY = metrics.heightPixels * if (down) 0.3f else 0.72f
        val path = Path().apply {
            moveTo(x, fromY)
            lineTo(x, toY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 320))
            .build()
        if (service.dispatchGesture(gesture, null, null)) {
            if (down) "Листаю вниз." else "Листаю вверх."
        } else {
            CrashLog.write("eyes", "scroll: dispatchGesture false, canPerformGestures=" +
                service.serviceInfo.capabilities)
            BROKEN
        }
    }

    /** Снимок экрана для зрения модели. null, если система не дала (защищённое окно). */
    suspend fun screenshot(context: Context, maxSize: Int = 1000): File? = shotMutex.withLock {
        withContext(Dispatchers.Main) {
            val service = connected ?: run {
                CrashLog.write("eyes", "screenshot: служба не подключена")
                return@withContext null
            }
            suspendCancellableCoroutine { cont ->
                val executor = Executors.newSingleThreadExecutor()
                var resumed = false
                fun finish(file: File?) {
                    if (!resumed) {
                        resumed = true
                        if (cont.isActive) cont.resume(file)
                    }
                    runCatching { executor.shutdown() }
                }
                cont.invokeOnCancellation { runCatching { executor.shutdown() } }
                runCatching {
                    service.takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        executor,
                        object : AccessibilityService.TakeScreenshotCallback {
                            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                                // Раньше исключение здесь убивало поток executor'а,
                                // а с ним и весь процесс: это и было «вылетает на экране».
                                try {
                                    val buffer = result.hardwareBuffer
                                    val bitmap = try {
                                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                                            ?.copy(Bitmap.Config.ARGB_8888, false)
                                    } finally {
                                        runCatching { buffer.close() }
                                    }
                                    if (bitmap == null) {
                                        CrashLog.write("eyes", "screenshot: bitmap null")
                                        finish(null)
                                        return
                                    }
                                    val file = try {
                                        saveShot(context, bitmap, maxSize)
                                    } catch (t: Throwable) {
                                        CrashLog.write("eyes", "screenshot save: $t")
                                        runCatching { bitmap.recycle() }
                                        null
                                    }
                                    CrashLog.write(
                                        "eyes",
                                        "screenshot ok=${file?.length() ?: 0} max=$maxSize",
                                    )
                                    finish(file)
                                } catch (t: Throwable) {
                                    CrashLog.write("eyes", "screenshot callback: $t")
                                    finish(null)
                                }
                            }

                            override fun onFailure(errorCode: Int) {
                                CrashLog.write("eyes", "screenshot fail: $errorCode")
                                finish(null)
                            }
                        },
                    )
                }.onFailure {
                    CrashLog.write("eyes", "screenshot start: $it")
                    finish(null)
                }
            }
        }
    }

    /** Два снимка сразу не нужны: второй ждёт первый, иначе память удваивается. */
    private val shotMutex = Mutex()

    private fun saveShot(context: Context, source: Bitmap, maxSize: Int): File? = runCatching {
        val dir = File(context.cacheDir, "eyes").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        // Срезаем верхнюю полосу: там статусбар и сам островок Rose.
        val top = (source.height * 0.10f).toInt().coerceIn(0, source.height - 1)
        val cropped = if (top > 0) {
            Bitmap.createBitmap(source, 0, top, source.width, source.height - top)
        } else {
            source
        }
        val longest = maxOf(cropped.width, cropped.height)
        val scale = if (longest > maxSize) maxSize.toFloat() / longest else 1f
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                cropped,
                (cropped.width * scale).toInt().coerceAtLeast(1),
                (cropped.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            cropped
        }
        val file = File(dir, "shot.jpg")
        FileOutputStream(file).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
        }
        if (scaled !== cropped) scaled.recycle()
        if (cropped !== source) cropped.recycle()
        source.recycle()
        file
    }.getOrNull()

    // --- внутреннее ---

    private suspend fun <T> onMain(block: () -> T): T = withContext(Dispatchers.Main) {
        block()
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

/**
 * Одно установленное приложение: имя пакета и ярлык на иконке.
 */
data class InstalledApp(
    val packageName: String,
    val label: String,
)

/**
 * Поиск установленных приложений: по ярлыку, по пакету, по русскому или
 * латинскому написанию, с учётом своих синонимов. Список кэшируется до
 * перезапуска, его хватает на все команды.
 */
object InstalledApps {

    private var cache: List<InstalledApp>? = null

    private const val MIN_SCORE = 45
    private const val STRONG_SCORE = 85

    /** Приложение по имени. null, если ничего похожего нет. */
    fun find(context: Context, query: String): InstalledApp? =
        best(context, query, MIN_SCORE) ?: knownPackage(context, needles(query))

    /**
     * Уверенное совпадение для команды без глагола: «MargyT», «камера».
     * Слабые совпадения не берём, иначе обычная фраза откроет что попало.
     */
    fun strongMatch(context: Context, query: String): InstalledApp? =
        best(context, query, STRONG_SCORE) ?: knownPackage(context, needles(query))

    /** До трёх похожих названий, если приложение не нашлось. */
    fun suggest(context: Context, query: String, limit: Int = 3): List<InstalledApp> {
        val ns = needles(query)
        if (ns.isEmpty()) return emptyList()
        val apps = all(context)
        val scored = apps
            .map { it to score(it, ns) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
        val first = ns.first().firstOrNull()
        val byLetter = if (first == null) {
            emptyList()
        } else {
            apps.filter { normalize(it.label).startsWith(first) }
                .sortedBy { normalize(it.label) }
        }
        return (scored + byLetter)
            .distinctBy { it.packageName }
            .take(limit)
    }

    fun all(context: Context): List<InstalledApp> {
        cache?.let { return it }
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }
            .getOrDefault(emptyList())
        val apps = resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = runCatching { info.loadLabel(pm).toString() }.getOrNull() ?: pkg
            InstalledApp(pkg, label)
        }.distinctBy { it.packageName }
        cache = apps
        return apps
    }

    fun invalidate() {
        cache = null
    }

    private fun best(context: Context, query: String, minScore: Int): InstalledApp? {
        val ns = needles(query)
        if (ns.isEmpty()) return null
        val best = all(context)
            .map { it to score(it, ns) }
            .maxByOrNull { it.second }
            ?: return null
        return if (best.second >= minScore) best.first else null
    }

    private fun score(app: InstalledApp, ns: List<String>): Int {
        val label = normalize(app.label)
        val labelTr = translit(label)
        val pkg = normalize(app.packageName)
        var best = 0
        for (needle in ns) {
            if (needle.length < 2) continue
            // Совпадение по началу слова опасно для огрызков: «ро» открывало
            // «Роблокс» (ярлык «Роблокс» начинается с «ро»). Короткие запросы
            // сравниваем только целиком.
            val loose = needle.length >= 3
            val value = when {
                label == needle -> 100
                labelTr == needle -> 90
                loose && label.startsWith(needle) -> 85
                loose && labelTr.startsWith(needle) -> 75
                loose && label.contains(needle) -> 65
                loose && labelTr.contains(needle) -> 55
                pkg == needle -> 50
                loose && pkg.contains(needle) -> 45
                needle.length >= 4 && near(label, needle) -> 35
                else -> 0
            }
            if (value > best) best = value
        }
        return best
    }

    /** Варианты запроса: как есть, транслит, синонимы, русские падежи. */
    private fun needles(query: String): List<String> {
        val base = normalize(query)
        if (base.isBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        out += base
        out += translit(base)
        aliases[base]?.forEach { alias ->
            out += normalize(alias)
            out += translit(normalize(alias))
        }
        // Опечатка в названии: «ютюб» → «ютуб», «тикто» → «тикток».
        if (base.length >= 3) {
            aliases.forEach { (ru, latin) ->
                if (near(base, normalize(ru))) {
                    out += normalize(ru)
                    latin.forEach { alias ->
                        out += normalize(alias)
                        out += translit(normalize(alias))
                    }
                }
            }
        }
        // Сказал «youtube», а ярлык русский «Ютуб»: разворачиваем обратно.
        aliases.forEach { (ru, latin) ->
            if (latin.any { normalize(it) == base || translit(base) == normalize(it) }) {
                out += normalize(ru)
            }
        }
        // «посмотри в ватсапе» → «ватсап», «тиктоке» → «тикток».
        if (base.length >= 4 && base.last() in "аеиоуыюяйь") {
            out += base.dropLast(1)
            if (base.length >= 5) out += base.dropLast(2)
        }
        return out.filter { it.length >= 2 }
    }

    /** Известные пакеты на случай, если ярлык не совпал с названием. */
    private fun knownPackage(context: Context, ns: List<String>): InstalledApp? {
        for (needle in ns) {
            val entry = knownPackages.entries.firstOrNull { (key, _) ->
                key == needle || key.startsWith(needle) || needle.startsWith(key)
            } ?: continue
            for (pkg in entry.value) {
                val launch = runCatching {
                    context.packageManager.getLaunchIntentForPackage(pkg)
                }.getOrNull() ?: continue
                return InstalledApp(pkg, appLabel(context, pkg) ?: entry.key)
            }
        }
        return null
    }

    private fun appLabel(context: Context, pkg: String): String? = runCatching {
        val info = context.packageManager.getApplicationInfo(pkg, 0)
        context.packageManager.getApplicationLabel(info).toString()
    }.getOrNull()

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("[^а-яa-z0-9]"), "")

    /** Одна правка на опечатку: «ютюб» → «ютуб». */
    private fun near(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
                continue
            }
            if (++edits > 1) return false
            when {
                a.length > b.length -> i++
                b.length > a.length -> j++
                else -> {
                    i++
                    j++
                }
            }
        }
        return edits + (a.length - i) + (b.length - j) <= 1
    }

    private fun translit(value: String): String = buildString(value.length + 4) {
        for (ch in value) append(translitMap[ch] ?: ch)
    }

    private val translitMap = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
        'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i",
        'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
        'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
        'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
        'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "",
        'э' to "e", 'ю' to "yu", 'я' to "ya",
    )

    /** Русское название → латинская часть имени пакета или ярлыка. */
    private val aliases = mapOf(
        "ютуб" to listOf("youtube", "youtube music"),
        "тикток" to listOf("tiktok"),
        "инстаграм" to listOf("instagram"),
        "телеграм" to listOf("telegram"),
        "ватсап" to listOf("whatsapp"),
        "вотсап" to listOf("whatsapp"),
        "вацап" to listOf("whatsapp"),
        "вк" to listOf("vkontakte", "vk"),
        "гугл" to listOf("google"),
        "карты" to listOf("maps", "карты"),
        "камера" to listOf("camera", "камера"),
        "галерея" to listOf("photos", "gallery", "галерея"),
        "калькулятор" to listOf("calculator", "калькулятор"),
        "будильник" to listOf("clock", "будильник", "часы"),
        "настройки" to listOf("settings", "настройки"),
        "календарь" to listOf("calendar", "календарь"),
        "почта" to listOf("gmail", "почта"),
        "браузер" to listOf("chrome", "browser"),
        "музыка" to listOf("music", "музыка"),
        "дискорд" to listOf("discord"),
        "спотифай" to listOf("spotify"),
        "нетфликс" to listOf("netflix"),
        "озон" to listOf("ozon"),
        "вайлдберриз" to listOf("wildberries"),
        "сбер" to listOf("sberbank", "сбер"),
        "тинькофф" to listOf("tinkoff", "тинькофф"),
        "госуслуги" to listOf("gosuslugi", "госуслуги"),
        "яндекс" to listOf("yandex", "яндекс"),
        "такси" to listOf("такси", "yandexgo"),
        "погода" to listOf("weather", "погода"),
    )

    /** Пакеты, которые не всегда видно по ярлыку: моды, сборки, регионы. */
    private val knownPackages = mapOf(
        "tiktok" to listOf(
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.zhiliaoapp.musically.go",
            "com.ss.android.ugc.aweme",
        ),
        "youtube" to listOf("com.google.android.youtube"),
        "instagram" to listOf("com.instagram.android"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "telegram" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        "vkontakte" to listOf("com.vkontakte.android"),
        "spotify" to listOf("com.spotify.music"),
        "discord" to listOf("com.discord"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "ozon" to listOf("ru.ozon.app.android"),
        "wildberries" to listOf("com.wildberries.ru"),
        "gosuslugi" to listOf("ru.rostel"),
        "yandex" to listOf("ru.yandex.searchplugin"),
        "sberbank" to listOf("ru.sberbankmobile"),
        "tinkoff" to listOf("com.idamob.tinkoff.android"),
    )
}

