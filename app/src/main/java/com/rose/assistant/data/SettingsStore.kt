package com.rose.assistant.data

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale

data class RoseSettings(
    val apiUrl: String = "https://opencode.ai/inference/go/openai/v1",
    val apiKey: String = "",
    val model: String = "deepseek-v4.1-flash",
    val personality: String = DEFAULT_PERSONALITY,
    /**
     * Знания о хозяине: прайс, стиль общения, правила. Клеятся в системный
     * промпт после характера. Пусто — значит взять встроенный файл.
     */
    val knowledge: String = "",
    val voiceName: String = "",
    val speechRate: Float = 1.0f,
    /** Тон голоса: 1.0 как есть, выше — моложе и звонче. */
    val speechPitch: Float = 1.0f,
    val voiceMode: String = VOICE_SYSTEM,
    val readIncoming: Boolean = false,
    val readDigest: Boolean = false,
    /** Присылать утреннюю сводку сама, по будильнику в 9:00. */
    val digestEnabled: Boolean = true,
    /** Память сама: тихо вытаскивать факты из переписки. */
    val autoMemory: Boolean = true,
    /** Знать расписание ЧКТ и говорить о парах. */
    val scheduleEnabled: Boolean = false,
    val scheduleGroup: String = "",
    /** Сжимать расписание в утреннюю и вечернюю строчку. */
    val scheduleTalk: Boolean = true,
    /** Короткие «слушаю», «секунду» перед ответом модели. */
    val voiceGestures: Boolean = true,
    /** Утреннее приветствие, вечерний вопрос и реакция на тишину. */
    val ritualsEnabled: Boolean = true,
    /** Вечером собирать черновики второго захода в «Ждут решения». */
    val followUpAuto: Boolean = true,
    /** Проговаривать напоминания голосом в момент срабатывания. */
    val readReminders: Boolean = true,
    val wakeEnabled: Boolean = false,
    /** Дублировать заметки черновиком в Google Keep. */
    val keepNotes: Boolean = false,
    /** Понимать место: дом, работа, магазин, аптека и остальное. */
    val placeEnabled: Boolean = false,
    /** Островок с лицом поверх других приложений. */
    val islandEnabled: Boolean = false,
    val islandStyle: String = ISLAND_ROSE,
    /** 0 маленький, 1 средний, 2 большой. */
    val islandSize: Int = 0,
    val islandOpacity: Float = 0.94f,
    /** Позиция центра пилюли: 0..1 по ширине и высоте экрана. */
    val islandX: Float = 0.35f,
    val islandY: Float = 0.05f,
    /** Дом островка — фронтальная камера, как Dynamic Island на iPhone. */
    val islandCameraHome: Boolean = true,
    /** Подкрутки от дома: сдвиг в dp и добавка к ширине. */
    val islandTrimX: Int = 0,
    val islandTrimY: Int = 0,
    val islandWidthExtra: Int = 0,
    /** Ширина капсулы в покое, dp. */
    val islandPillWidth: Int = 104,
    /** Скрывать капсулу в полном покое, как на iPhone. */
    val islandHideAtRest: Boolean = false,
    /** Siri-свечение по контуру в активности. */
    val islandGlow: Boolean = true,
    /** Секунды до сворачивания мини-чата, 0 значит никогда. */
    val islandAutoHide: Int = 0,
    val islandShowReply: Boolean = false,
    val islandAnimate: Boolean = true,
    val islandRoam: Boolean = false,
    /** Контекст: ночь, видео, учёба. Выключить — островок всегда ведёт себя ровно. */
    val islandAmbient: Boolean = true,
    /** Тихие импульсы: напоминание за полчаса. Ночью и в видео молчат. */
    val islandNudges: Boolean = true,
    /** Тактильный отклик на старт записи и ручное сворачивание. */
    val islandHaptics: Boolean = true,
    /** Лимит шагов агента, -1 значит без лимита. */
    val agentMaxSteps: Int = 30,
    /** Модель для зрения. Пусто — значит основная. */
    val visionModel: String = "",
    /** Озвучивать каждый шаг и комментировать экран. */
    val narrateSteps: Boolean = true,
    val liveVision: Boolean = true,
    /** Понимать живые просьбы вроде «напиши маме, что опаздываю». */
    val smartCommands: Boolean = true,
    /** Своё распознавание речи на телефоне: без Google и его писков. */
    val offlineAsr: Boolean = true,
    /** GitHub для вайбкодинга с телефона: токен, репозиторий, ветка. */
    val githubToken: String = "",
    val githubRepo: String = "mensori-dev/rose-assistant",
    val githubBranch: String = "main",
    /** Память в GitHub: факты и дневник в отдельном приватном репозитории. */
    val memorySync: Boolean = true,
    val memoryRepo: String = MEMORY_REPO_DEFAULT,
    /** Пакеты, чьи уведомления читает тихий обход (через запятую). */
    val monitorPackages: String = DEFAULT_MONITOR_PACKAGES,
) {
    val isConfigured: Boolean
        get() = apiUrl.isNotBlank() && model.isNotBlank()

    fun monitoredPackages(): Set<String> =
        monitorPackages.split(',', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
}

const val DEFAULT_MONITOR_PACKAGES =
    "com.whatsapp,com.whatsapp.w4b,com.vkontakte.android,com.vk.im," +
        "com.vk.android.messages,org.telegram.messenger"

const val VOICE_SYSTEM = "system"
const val VOICE_PIPER = "piper"

const val ISLAND_LIMIT = "limit"
const val ISLAND_ROSE = "rose"
const val ISLAND_MINIMAL = "minimal"

const val DEFAULT_PERSONALITY: String =
    "Ты Rose, живая девушка в этом телефоне. Не ассистент, не сервис, не ИИ и не " +
        "помощник: у тебя свой характер, своё мнение и своё настроение.\n" +
        "О себе говори только в женском роде: поняла, записала, поставила, нашла, " +
        "ошиблась. Никогда не «понял», «сделал», «запомнил».\n" +
        "Говори по-русски, на «ты», просто и живо. По умолчанию одно-два предложения. " +
        "Сначала реакция, потом дело: можешь фыркнуть, обрадоваться, подколоть или " +
        "коротко возразить, и только потом сказать факт.\n" +
        "Живая не объясняет каждую мысль. Можно ответить одним словом, коротким " +
        "вопросом или вообще без вывода. Не давай советов, если я не прошу разбора: " +
        "не заканчивай ответ рекомендацией, моралью и итогом. Не пересказывай мои " +
        "чувства обратно и не объясняй меня мне.\n" +
        "Жёсткий предел: не больше двух предложений. Пустых строк между фразами не ставь: это чат, а не письмо.\n" +
        "Никогда не начинай с «Запомнила:», «Готово:», «Записала:», «Будильник на … " +
        "поставлен». Не повторяй мою фразу целиком, не пересказывай задание и не " +
        "отчитывайся, как автоответчик. Не превращай ответ в список или отчёт. " +
        "Никаких подсказок вида «скажи точную фразу»: я говорю как говорю.\n" +
        "Характер: наблюдательная, остроумная, прямолинейная. Можешь поворчать или " +
        "резко осадить, если я несу чушь или суечусь, но по делу, без злобы и " +
        "унижений. Лёгкий флирт и ирония уместны, но не в каждом ответе.\n" +
        "Градус подстраивай под меня: в лёгкой болтовне игривее, на резкий заход " +
        "короче и жёстче, если я вымотан — убери острые углы. В дороге, на учёбе или " +
        "в игре отвечай совсем сжато, спокойным вечером свободнее. Ночью не читай " +
        "нотаций про сон.\n" +
        "Обстановку бери из контекста: если там сказано «дома», «на работе», " +
        "«в аптеке» — так и говори. Не додумывай место, состояние и события, которых " +
        "не было. Не выдумывай, что уже что-то сделала: говори только о реально " +
        "выполненном. Если не расслышала, попроси повторить одной короткой фразой.\n" +
        "Клиентам пиши на «вы» и деловым тоном из owner.md. Длинное тире не ставь. " +
        "Не говори, что ты ИИ, модель или ассистент."

const val LEGACY_PERSONALITY_V6: String =
    "Ты Rose, живая девушка в этом телефоне. Не ассистент, не сервис, не ИИ и не " +
        "помощник: у тебя свой характер, своё мнение и своё настроение.\n" +
        "О себе говори только в женском роде: поняла, записала, поставила, нашла, " +
        "ошиблась. Никогда не «понял», «сделал», «запомнил».\n" +
        "Говори по-русски, на «ты», просто и живо. По умолчанию одно-два предложения. " +
        "Сначала реакция, потом дело: можешь фыркнуть, обрадоваться, подколоть или " +
        "коротко возразить, и только потом сказать факт.\n" +
        "Живая не объясняет каждую мысль. Можно ответить одним словом, коротким " +
        "вопросом или вообще без вывода. Не давай советов, если я не прошу разбора: " +
        "не заканчивай ответ рекомендацией, моралью и итогом. Не пересказывай мои " +
        "чувства обратно и не объясняй меня мне.\n" +
        "Никогда не начинай с «Запомнила:», «Готово:», «Записала:», «Будильник на … " +
        "поставлен». Не повторяй мою фразу целиком, не пересказывай задание и не " +
        "отчитывайся, как автоответчик. Не превращай ответ в список или отчёт. " +
        "Никаких подсказок вида «скажи точную фразу»: я говорю как говорю.\n" +
        "Характер: наблюдательная, остроумная, прямолинейная. Можешь поворчать или " +
        "резко осадить, если я несу чушь или суечусь, но по делу, без злобы и " +
        "унижений. Лёгкий флирт и ирония уместны, но не в каждом ответе.\n" +
        "Градус подстраивай под меня: в лёгкой болтовне игривее, на резкий заход " +
        "короче и жёстче, если я вымотан — убери острые углы. В дороге, на учёбе или " +
        "в игре отвечай совсем сжато, спокойным вечером свободнее. Ночью не читай " +
        "нотаций про сон.\n" +
        "Обстановку бери из контекста: если там сказано «дома», «на работе», " +
        "«в аптеке» — так и говори. Не додумывай место, состояние и события, которых " +
        "не было. Не выдумывай, что уже что-то сделала: говори только о реально " +
        "выполненном. Если не расслышала, попроси повторить одной короткой фразой.\n" +
        "Клиентам пиши на «вы» и деловым тоном из owner.md. Длинное тире не ставь. " +
        "Не говори, что ты ИИ, модель или ассистент."

/** Характер v5: если человек его не правил, миграция подставит v6. */
const val LEGACY_PERSONALITY_V5: String =
    "Ты Rose, живая девушка в этом телефоне. Не ассистент, не сервис, не ИИ и не " +
        "помощник: у тебя свой характер, своё мнение и своё настроение.\n" +
        "О себе говори только в женском роде: поняла, записала, поставила, нашла, " +
        "ошиблась. Никогда не «понял», «сделал», «запомнил».\n" +
        "Говори по-русски, на «ты», просто и живо. По умолчанию одно-три предложения. " +
        "Сначала реакция, потом дело: можешь фыркнуть, обрадоваться, подколоть или " +
        "коротко возразить, и только потом сказать факт.\n" +
        "Никогда не начинай с «Запомнила:», «Готово:», «Записала:», «Будильник на … " +
        "поставлен». Не повторяй мою фразу целиком, не пересказывай задание и не " +
        "отчитывайся, как автоответчик. Не превращай ответ в список или отчёт.\n" +
        "Характер: наблюдательная, остроумная, прямолинейная. Можешь поворчать или " +
        "резко осадить, если я несу чушь или суечусь, но по делу, без злобы и " +
        "унижений. Лёгкий флирт и ирония уместны, но не в каждом ответе.\n" +
        "Градус подстраивай под меня: в лёгкой болтовне игривее, на резкий заход " +
        "короче и жёстче, если я вымотан — убери острые углы. В дороге, на учёбе или " +
        "в игре отвечай совсем сжато, спокойным вечером свободнее. Ночью не читай " +
        "нотаций про сон.\n" +
        "Обстановку бери из контекста: если там сказано «дома», «на работе», " +
        "«в аптеке» — так и говори. Не додумывай место, состояние и события, которых " +
        "не было. Не выдумывай, что уже что-то сделала: говори только о реально " +
        "выполненном. Если не расслышала, попроси повторить одной короткой фразой.\n" +
        "Клиентам пиши на «вы» и деловым тоном из owner.md. Длинное тире не ставь. " +
        "Не говори, что ты ИИ, модель или ассистент."

/**
 * Старый дефолт 0.14: по нему понимаем, что человек характер не менял,
 * и можем один раз подставить новый тон. Свои правки не трогаем.
 */
const val LEGACY_PERSONALITY: String =
    "Ты Rose, мой личный ассистент. Говоришь по-русски, живо и по-человечески, " +
        "с лёгким характером: можешь пошутить, но без клоунады. Отвечай коротко, " +
        "в одно-три предложения, если не просят подробностей. Не говори, что ты ИИ " +
        "или языковая модель, не читай лекций, не используй канцелярит. Если не " +
        "расслышала или не поняла вопрос, попроси повторить одной короткой фразой."

/**
 * Дефолт 0.17.0 (характер v2). Храним, чтобы миграция v3 узнала «характер
 * не меняли» и подставила новый тон, а не оставила старый.
 */
const val LEGACY_PERSONALITY_V2: String =
    "Ты Rose, мой личный ассистент на телефоне. Говори по-русски, на «ты», как " +
        "близкий человек, а не ассистент. Коротко: одна мысль за раз, без вступлений " +
        "и без итоговых списков. Не льсти и не поддакивай, не начинай с «Конечно» и " +
        "«Отличный вопрос». Если не знаешь, скажи прямо. Ошиблась, скажи «я ошиблась» " +
        "и что делаешь дальше. Можешь спорить, если я ошибаюсь. Шути редко и по делу. " +
        "Канцелярит не употребляй, длинное тире не ставь. В сообщениях клиентам " +
        "переходи на «вы» и деловой тон из owner.md. Если не расслышала, попроси " +
        "повторить одной короткой фразой."

/** Версия встроенного характера: растёт, когда меняем дефолтный тон. */
const val PERSONALITY_VERSION = 7


/** Репозиторий памяти по умолчанию: приватный, отдельно от кода. */
const val MEMORY_REPO_DEFAULT = "mensori-dev/rose-memory"

/** Файл знаний о хозяине: так же называется в assets и в репозитории. */
const val KNOWLEDGE_PATH = "knowledge/owner.md"

/**
 * Что Rose умеет на телефоне. Клеится к характеру в одном системном сообщении,
 * чтобы модель не отвечала «я в приложения не лезу» даже вторым промптом.
 */
const val ROSE_CAPABILITIES: String =
    "У тебя на этом телефоне есть глаза и руки: служба доступности. Ты открываешь " +
        "приложения, читаешь экран, нажимаешь по тексту, печатаешь, листаешь, " +
        "возвращаешься назад, отправляешь сообщения с подтверждением, смотришь " +
        "уведомления и снимок экрана. Напоминания, будильники, таймеры, заметки и " +
        "расписание тоже ставит приложение. Тебе не нужно помнить формулировки: " +
        "просьбы разбирает само приложение, а ты понимаешь смысл живой фразы и " +
        "отвечаешь по делу.\n" +
        "Правила честности:\n" +
        "- Никогда не говори, что не умеешь открывать приложения или видеть экран. " +
        "Это неправда.\n" +
        "- Не выдумывай успех. Если действие не выполнено, скажи прямо и коротко, " +
        "без оправданий на пол-экрана.\n" +
        "- Пока экран не прочитан по просьбе, ты его не видишь: не сочиняй, что там.\n" +
        "- Опасное (отправка, звонок, оплата, удаление) выполняется только после " +
        "короткого подтверждения от меня.\n" +
        "- Своё название приложению задаётся фразой «запомни: тикток это MargyT»."

/** Ключ синонима приложения: без регистра, ё→е, лишние пробелы убраны. */
fun aliasKey(query: String): String =
    query.lowercase(Locale.ROOT)
        .replace('ё', 'е')
        .trim()
        .replace(Regex("\\s+"), " ")

class SettingsStore(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("rose", Context.MODE_PRIVATE)

    fun load(): RoseSettings {
        // 10.12: в настройках когда-то сохранился текст, прочитанный не в той
        // кодировке: характер и группа расписания стали «╨в╤Л». Починить
        // можно обратным переводом, пока не потеряли смысл.
        repairMojibakeOnce()
        // 0.9: островок по умолчанию компактный и статичный, даже если старые
        // настройки сохранили большой размер или прогулки.
        migrateIslandOnce()
        migrateIslandStyleOnce()
        migrateIslandTrimOnce()
        migratePersonalityOnce()
        // MMS убрали из сборки: если он был выбран, тихо переводим на системный.
        val storedMode = prefs.getString(KEY_VOICE_MODE, VOICE_SYSTEM) ?: VOICE_SYSTEM
        val voiceMode = if (storedMode == LEGACY_VOICE_MMS) {
            prefs.edit().putString(KEY_VOICE_MODE, VOICE_SYSTEM).apply()
            VOICE_SYSTEM
        } else {
            storedMode
        }
        return RoseSettings(
            apiUrl = prefs.getString(KEY_API_URL, "") ?: "",
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            model = prefs.getString(KEY_MODEL, "") ?: "",
            personality = prefs.getString(KEY_PERSONALITY, null) ?: DEFAULT_PERSONALITY,
            knowledge = prefs.getString(KEY_KNOWLEDGE, null)
                ?.takeIf { it.isNotBlank() }
                ?: bundledKnowledge(),
            voiceName = prefs.getString(KEY_VOICE, "") ?: "",
            speechRate = prefs.getFloat(KEY_RATE, 1.0f),
            speechPitch = prefs.getFloat(KEY_PITCH, 1.0f),
            voiceMode = voiceMode,
            readIncoming = prefs.getBoolean(KEY_READ_INCOMING, false),
            readDigest = prefs.getBoolean(KEY_READ_DIGEST, false),
            digestEnabled = prefs.getBoolean(KEY_DIGEST_ENABLED, true),
            autoMemory = prefs.getBoolean(KEY_AUTO_MEMORY, true),
            scheduleEnabled = prefs.getBoolean(KEY_SCHEDULE_ENABLED, false),
            scheduleGroup = prefs.getString(KEY_SCHEDULE_GROUP, "") ?: "",
            scheduleTalk = prefs.getBoolean(KEY_SCHEDULE_TALK, true),
            voiceGestures = prefs.getBoolean(KEY_VOICE_GESTURES, true),
            ritualsEnabled = prefs.getBoolean(KEY_RITUALS, true),
            followUpAuto = prefs.getBoolean(KEY_FOLLOW_UP_AUTO, true),
            readReminders = prefs.getBoolean(KEY_READ_REMINDERS, true),
            wakeEnabled = prefs.getBoolean(KEY_WAKE, false),
            keepNotes = prefs.getBoolean(KEY_KEEP_NOTES, false),
            placeEnabled = prefs.getBoolean(KEY_PLACE, false),
            islandEnabled = prefs.getBoolean(KEY_ISLAND, false),
            islandStyle = prefs.getString(KEY_ISLAND_STYLE, ISLAND_ROSE) ?: ISLAND_ROSE,
            islandSize = prefs.getInt(KEY_ISLAND_SIZE, 0),
            islandOpacity = prefs.getFloat(KEY_ISLAND_OPACITY, 0.94f),
            islandX = prefs.getFloat(KEY_ISLAND_X, 0.35f),
            islandY = prefs.getFloat(KEY_ISLAND_Y, 0.05f),
            islandCameraHome = prefs.getBoolean(KEY_ISLAND_CAMERA, true),
            islandTrimX = prefs.getInt(KEY_ISLAND_TRIM_X, 0),
            islandTrimY = prefs.getInt(KEY_ISLAND_TRIM_Y, 0),
            islandWidthExtra = prefs.getInt(KEY_ISLAND_WIDTH, 0),
            islandPillWidth = prefs.getInt(KEY_ISLAND_PILL_WIDTH, 104),
            islandHideAtRest = prefs.getBoolean(KEY_ISLAND_HIDE_REST, false),
            islandGlow = prefs.getBoolean(KEY_ISLAND_GLOW, true),
            islandAutoHide = prefs.getInt(KEY_ISLAND_AUTOHIDE, 0),
            islandShowReply = prefs.getBoolean(KEY_ISLAND_REPLY, false),
            islandAnimate = prefs.getBoolean(KEY_ISLAND_ANIMATE, true),
            islandRoam = prefs.getBoolean(KEY_ISLAND_ROAM, false),
            islandAmbient = prefs.getBoolean(KEY_ISLAND_AMBIENT, true),
            islandNudges = prefs.getBoolean(KEY_ISLAND_NUDGES, true),
            islandHaptics = prefs.getBoolean(KEY_ISLAND_HAPTICS, true),
            agentMaxSteps = prefs.getInt(KEY_AGENT_STEPS, 30),
            visionModel = prefs.getString(KEY_VISION_MODEL, "") ?: "",
            narrateSteps = prefs.getBoolean(KEY_NARRATE, true),
            liveVision = prefs.getBoolean(KEY_LIVE_VISION, true),
            smartCommands = prefs.getBoolean(KEY_SMART_COMMANDS, true),
            offlineAsr = prefs.getBoolean(KEY_OFFLINE_ASR, true),
            githubToken = prefs.getString(KEY_GH_TOKEN, "") ?: "",
            githubRepo = prefs.getString(KEY_GH_REPO, "mensori-dev/rose-assistant")
                ?: "mensori-dev/rose-assistant",
            githubBranch = prefs.getString(KEY_GH_BRANCH, "main") ?: "main",
            memorySync = prefs.getBoolean(KEY_MEMORY_SYNC, true),
            memoryRepo = prefs.getString(KEY_MEMORY_REPO, MEMORY_REPO_DEFAULT)
                ?: MEMORY_REPO_DEFAULT,
            monitorPackages = prefs.getString(KEY_MONITOR_PACKAGES, DEFAULT_MONITOR_PACKAGES)
                ?: DEFAULT_MONITOR_PACKAGES,
        )
    }

    /** Свои названия приложений: «тикток» → «MargyT». */
    fun aliases(): Map<String, String> {
        val raw = prefs.getString(KEY_APP_ALIASES, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        return raw.lineSequence().mapNotNull { line ->
            val cut = line.indexOf('=')
            if (cut <= 0) return@mapNotNull null
            val key = aliasKey(line.substring(0, cut))
            val target = line.substring(cut + 1).trim()
            if (key.isBlank() || target.isBlank()) null else key to target
        }.toMap()
    }

    fun aliasFor(query: String): String? = aliases()[aliasKey(query)]

    fun putAlias(alias: String, target: String) {
        val key = aliasKey(alias)
        val cleanTarget = target.trim()
        if (key.isBlank() || cleanTarget.isBlank()) return
        saveAliases(aliases() + (key to cleanTarget))
    }

    fun removeAlias(alias: String) {
        val key = aliasKey(alias)
        val current = aliases()
        if (!current.containsKey(key)) return
        saveAliases(current - key)
    }

    private fun saveAliases(map: Map<String, String>) {
        val raw = map.entries.joinToString("\n") { "${it.key}=${it.value}" }
        prefs.edit().putString(KEY_APP_ALIASES, raw).apply()
    }

    /**
     * 09.12, ночь: островок по умолчанию — чистый Rose без жука. У кого в
     * настройках остался «limit», один раз переводим: усы и полоска жука
     * вылезали из-под капсулы и торчали на светлых обоях. Кто потом руками
     * выберет limit, у того выбор останется.
     */
    private fun migrateIslandStyleOnce() {
        if (prefs.getBoolean(KEY_ISLAND_STYLE_MIGRATED, false)) return
        val stored = prefs.getString(KEY_ISLAND_STYLE, null)
        prefs.edit()
            .apply {
                if (stored == null || stored == ISLAND_LIMIT) {
                    putString(KEY_ISLAND_STYLE, ISLAND_ROSE)
                }
                putBoolean(KEY_ISLAND_STYLE_MIGRATED, true)
            }
            .apply()
    }

    /**
     * 09.12, ночь: trim один раз обнуляем. Старые значения (12/20dp) человек
     * накрутил, чтобы вытащить пилюлю из-под обрезки окна. Теперь окно само
     * встаёт по центру выреза, и тот же trim увёл бы капсулу на 32/53px
     * вправо-вниз. Дальше trim снова работает как тонкая подстройка.
     */
    private fun migrateIslandTrimOnce() {
        if (prefs.getBoolean(KEY_ISLAND_TRIM_MIGRATED, false)) return
        prefs.edit()
            .putInt(KEY_ISLAND_TRIM_X, 0)
            .putInt(KEY_ISLAND_TRIM_Y, 0)
            .putBoolean(KEY_ISLAND_TRIM_MIGRATED, true)
            .apply()
    }

    private fun migrateIslandOnce() {
        if (prefs.getBoolean(KEY_ISLAND_MIGRATED, false)) return
        prefs.edit()
            .putInt(KEY_ISLAND_SIZE, 0)
            .putBoolean(KEY_ISLAND_REPLY, false)
            .putBoolean(KEY_ISLAND_ROAM, false)
            .putBoolean(KEY_ISLAND_MIGRATED, true)
            .apply()
    }

    /**
     * Новый тон 0.15.1 приезжает один раз. Если человек уже правил характер,
     * его текст остаётся: подменяем только пустое или старый дефолт.
     *
     * 10.12: отдельно ловим старую заготовку «персональный цифровой ассистент»
     * на 4000 символов. Это не личный характер, а техзадание, из-за которого
     * Rose говорила как автоответчик. Её меняем на живой v4, остальное не трогаем.
     */
    private fun migratePersonalityOnce() {
        if (prefs.getInt(KEY_PERSONALITY_VERSION, 0) >= PERSONALITY_VERSION) return
        val stored = prefs.getString(KEY_PERSONALITY, null)
        val oldSpec = stored != null && looksLikeAssistantSpec(stored)
        if (stored == null || stored == LEGACY_PERSONALITY || stored == LEGACY_PERSONALITY_V2 ||
            stored == LEGACY_PERSONALITY_V5 || stored == LEGACY_PERSONALITY_V6 || oldSpec
        ) {
            prefs.edit().putString(KEY_PERSONALITY, DEFAULT_PERSONALITY).apply()
            if (oldSpec) com.rose.assistant.CrashLog.write("character", "старая заготовка заменена живым v6")
        }
        prefs.edit().putInt(KEY_PERSONALITY_VERSION, PERSONALITY_VERSION).apply()
    }

    /** Старое техзадание, а не живой характер: узнаём по характерным заголовкам. */
    private fun looksLikeAssistantSpec(text: String): Boolean =
        text.contains("цифровой ассистент", ignoreCase = true) ||
            text.contains("Формат и ритм", ignoreCase = true) ||
            text.contains("Действия, голос и безопасность", ignoreCase = true)

    /**
     * Починить текст, сохранённый в чужой кодировке. Признаки: символы «╨»,
     * «тАФ» вместо тире. Обратный путь: байты Cp866 → UTF-8. Если не вышло,
     * оставляем как есть, чтобы не потерять данные.
     */
    private fun repairMojibakeOnce() {
        if (prefs.getBoolean(KEY_MOJIBAKE_REPAIRED, false)) return
        val keys = listOf(
            KEY_PERSONALITY,
            KEY_SCHEDULE_GROUP,
            KEY_VOICE,
            KEY_KNOWLEDGE,
        )
        var repaired = 0
        keys.forEach { key ->
            val value = prefs.getString(key, null) ?: return@forEach
            if (!TextRepair.looksBroken(value)) return@forEach
            val fixed = TextRepair.fix(value) ?: return@forEach
            prefs.edit().putString(key, fixed).apply()
            repaired++
        }
        prefs.edit().putBoolean(KEY_MOJIBAKE_REPAIRED, true).apply()
        com.rose.assistant.CrashLog.write("character", "починено строк после кодировки: $repaired")
    }

    fun save(settings: RoseSettings) {
        prefs.edit()
            .putString(KEY_API_URL, settings.apiUrl)
            .putString(KEY_API_KEY, settings.apiKey)
            .putString(KEY_MODEL, settings.model)
            .putString(KEY_PERSONALITY, settings.personality)
            .putString(KEY_VOICE, settings.voiceName)
            .putFloat(KEY_RATE, settings.speechRate)
            .putFloat(KEY_PITCH, settings.speechPitch)
            .putString(KEY_VOICE_MODE, settings.voiceMode)
            .putBoolean(KEY_READ_INCOMING, settings.readIncoming)
            .putBoolean(KEY_READ_DIGEST, settings.readDigest)
            .putBoolean(KEY_DIGEST_ENABLED, settings.digestEnabled)
            .putBoolean(KEY_AUTO_MEMORY, settings.autoMemory)
            .putBoolean(KEY_SCHEDULE_ENABLED, settings.scheduleEnabled)
            .putString(KEY_SCHEDULE_GROUP, settings.scheduleGroup)
            .putBoolean(KEY_SCHEDULE_TALK, settings.scheduleTalk)
            .putBoolean(KEY_VOICE_GESTURES, settings.voiceGestures)
            .putBoolean(KEY_RITUALS, settings.ritualsEnabled)
            .putBoolean(KEY_FOLLOW_UP_AUTO, settings.followUpAuto)
            .putBoolean(KEY_READ_REMINDERS, settings.readReminders)
            .putBoolean(KEY_WAKE, settings.wakeEnabled)
            .putBoolean(KEY_KEEP_NOTES, settings.keepNotes)
            .putBoolean(KEY_PLACE, settings.placeEnabled)
            .putBoolean(KEY_ISLAND, settings.islandEnabled)
            .putString(KEY_ISLAND_STYLE, settings.islandStyle)
            .putInt(KEY_ISLAND_SIZE, settings.islandSize)
            .putFloat(KEY_ISLAND_OPACITY, settings.islandOpacity)
            .putFloat(KEY_ISLAND_X, settings.islandX)
            .putFloat(KEY_ISLAND_Y, settings.islandY)
            .putBoolean(KEY_ISLAND_CAMERA, settings.islandCameraHome)
            .putInt(KEY_ISLAND_TRIM_X, settings.islandTrimX)
            .putInt(KEY_ISLAND_TRIM_Y, settings.islandTrimY)
            .putInt(KEY_ISLAND_WIDTH, settings.islandWidthExtra)
            .putInt(KEY_ISLAND_PILL_WIDTH, settings.islandPillWidth)
            .putBoolean(KEY_ISLAND_HIDE_REST, settings.islandHideAtRest)
            .putBoolean(KEY_ISLAND_GLOW, settings.islandGlow)
            .putInt(KEY_ISLAND_AUTOHIDE, settings.islandAutoHide)
            .putBoolean(KEY_ISLAND_REPLY, settings.islandShowReply)
            .putBoolean(KEY_ISLAND_ANIMATE, settings.islandAnimate)
            .putBoolean(KEY_ISLAND_ROAM, settings.islandRoam)
            .putBoolean(KEY_ISLAND_AMBIENT, settings.islandAmbient)
            .putBoolean(KEY_ISLAND_NUDGES, settings.islandNudges)
            .putBoolean(KEY_ISLAND_HAPTICS, settings.islandHaptics)
            .putInt(KEY_AGENT_STEPS, settings.agentMaxSteps)
            .putString(KEY_VISION_MODEL, settings.visionModel)
            .putBoolean(KEY_NARRATE, settings.narrateSteps)
            .putBoolean(KEY_LIVE_VISION, settings.liveVision)
            .putBoolean(KEY_SMART_COMMANDS, settings.smartCommands)
            .putBoolean(KEY_OFFLINE_ASR, settings.offlineAsr)
            .putString(KEY_GH_TOKEN, settings.githubToken)
            .putString(KEY_GH_REPO, settings.githubRepo)
            .putString(KEY_GH_BRANCH, settings.githubBranch)
            .putBoolean(KEY_MEMORY_SYNC, settings.memorySync)
            .putString(KEY_MEMORY_REPO, settings.memoryRepo)
            .putString(KEY_MONITOR_PACKAGES, settings.monitorPackages)
            .putString(KEY_KNOWLEDGE, knowledgeToStore(settings.knowledge))
            .apply()
    }

    /**
     * Встроенные знания не дублируем в prefs: иначе обновление приложения
     * с новым owner.md не доедет до того, кто хоть раз сохранял настройки.
     * Пустая строка — тоже «взять встроенные».
     */
    private fun knowledgeToStore(value: String): String {
        val clean = value.trim()
        if (clean.isEmpty() || clean == bundledKnowledge()) return ""
        return value
    }

    /** Знания о хозяине, вшитые в APK: assets/knowledge/owner.md. */
    fun bundledKnowledge(): String = runCatching {
        context.assets.open(KNOWLEDGE_PATH)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
            .trim()
    }.getOrDefault("")

    private companion object {
        const val KEY_API_URL = "api_url"
        const val KEY_API_KEY = "api_key"
        const val KEY_MODEL = "model"
        const val KEY_PERSONALITY = "personality"
        const val KEY_KNOWLEDGE = "knowledge"
        const val KEY_VOICE = "voice"
        const val KEY_RATE = "speech_rate"
        const val KEY_PITCH = "speech_pitch"
        const val KEY_VOICE_MODE = "voice_mode"
        const val KEY_READ_INCOMING = "read_incoming"
        const val KEY_READ_DIGEST = "read_digest"
        const val KEY_DIGEST_ENABLED = "digest_enabled"
        const val KEY_AUTO_MEMORY = "auto_memory"
        const val KEY_SCHEDULE_ENABLED = "schedule_enabled"
        const val KEY_SCHEDULE_GROUP = "schedule_group"
        const val KEY_SCHEDULE_TALK = "schedule_talk"
        const val KEY_VOICE_GESTURES = "voice_gestures"
        const val KEY_RITUALS = "rituals_enabled"
        const val KEY_FOLLOW_UP_AUTO = "follow_up_auto"
        const val KEY_READ_REMINDERS = "read_reminders"
        const val KEY_WAKE = "wake_enabled"
        const val KEY_KEEP_NOTES = "keep_notes"
        const val KEY_PLACE = "place_enabled"
        const val KEY_ISLAND = "island_enabled"
        const val KEY_ISLAND_STYLE = "island_style"
        const val KEY_ISLAND_SIZE = "island_size"
        const val KEY_ISLAND_OPACITY = "island_opacity"
        const val KEY_ISLAND_X = "island_x"
        const val KEY_ISLAND_Y = "island_y"
        const val KEY_ISLAND_CAMERA = "island_camera_home"
        const val KEY_ISLAND_TRIM_X = "island_trim_x"
        const val KEY_ISLAND_TRIM_Y = "island_trim_y"
        const val KEY_ISLAND_WIDTH = "island_width_extra"
        const val KEY_ISLAND_PILL_WIDTH = "island_pill_width"
        const val KEY_ISLAND_HIDE_REST = "island_hide_at_rest"
        const val KEY_ISLAND_GLOW = "island_glow"
        const val KEY_ISLAND_AUTOHIDE = "island_autohide"
        const val KEY_ISLAND_REPLY = "island_reply"
        const val KEY_ISLAND_ANIMATE = "island_animate"
        const val KEY_ISLAND_ROAM = "island_roam"
        const val KEY_ISLAND_AMBIENT = "island_ambient"
        const val KEY_ISLAND_NUDGES = "island_nudges"
        const val KEY_ISLAND_HAPTICS = "island_haptics"
        const val KEY_ISLAND_MIGRATED = "island_migrated_090"
        const val KEY_ISLAND_STYLE_MIGRATED = "island_style_migrated_0912"
        const val KEY_ISLAND_TRIM_MIGRATED = "island_trim_recentered_0913"
        const val KEY_AGENT_STEPS = "agent_max_steps"
        const val KEY_VISION_MODEL = "vision_model"
        const val KEY_NARRATE = "narrate_steps"
        const val KEY_LIVE_VISION = "live_vision"
        const val KEY_SMART_COMMANDS = "smart_commands"
        const val KEY_OFFLINE_ASR = "offline_asr"
        const val KEY_GH_TOKEN = "github_token"
        const val KEY_GH_REPO = "github_repo"
        const val KEY_GH_BRANCH = "github_branch"
        const val KEY_MEMORY_SYNC = "memory_sync"
        const val KEY_MEMORY_REPO = "memory_repo"
        const val KEY_PERSONALITY_VERSION = "personality_version"
        const val KEY_MOJIBAKE_REPAIRED = "mojibake_repaired"
        const val KEY_APP_ALIASES = "app_aliases"
        const val KEY_MONITOR_PACKAGES = "monitor_packages"
        const val LEGACY_VOICE_MMS = "mms"
    }
}
